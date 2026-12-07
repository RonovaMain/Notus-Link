package dev.ronova.notus.link.net

import dev.ronova.notus.link.data.AssistantInfo
import dev.ronova.notus.link.data.ModelInfo
import dev.ronova.notus.link.data.Server
import dev.ronova.notus.link.data.ServerInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.CertificateException
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException

/** CERT = the server presented a certificate other than the pinned one (new certificate on the PC, or someone in between). */
enum class FailKind { OFFLINE, AUTH, FORBIDDEN, SERVER, CERT }

class LinkException(val kind: FailKind, message: String) : Exception(message)

data class Health(val state: String, val model: String?, val name: String, val tls: Boolean, val fp: String, val auth: Boolean)

/** A background job on the PC (POST /api/jobs): the part of the answer that arrived since the last poll. */
data class JobSnap(
    val status: String,
    val done: Boolean,
    val content: String,
    val reasoning: String,
    val c: Int,
    val r: Int,
    val error: String,
    val tokens: Int,
)

/** Talks to the gateway of Notus on the PC (see "Remote & API" in the desktop app). Plain HTTP or pinned TLS, JSON + SSE, no extra libraries. */
object NotusClient {

    /** "192.168.1.20" -> "http://192.168.1.20:8080"; keeps an explicit scheme / port; strips a trailing slash. */
    fun normalizeUrl(raw: String): String {
        var s = raw.trim().trimEnd('/')
        if (s.isEmpty()) return ""
        if (!s.contains("://")) s = "http://$s"
        val afterScheme = s.substringAfter("://")
        val hostPart = afterScheme.substringBefore('/')
        val hasPort = hostPart.substringAfterLast(']', hostPart).contains(':')
        if (!hasPort && s.startsWith("http://")) s = "$s:8080"
        return s
    }

    fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/').substringBeforeLast(':')

    fun portOf(url: String): Int {
        val hostPort = url.substringAfter("://").substringBefore('/')
        return hostPort.substringAfterLast(':', "").toIntOrNull() ?: if (url.startsWith("https://")) 443 else 80
    }

    private fun connection(url: String, fp: String, path: String): HttpURLConnection {
        val c = URL(url.trimEnd('/') + path).openConnection() as HttpURLConnection
        if (c is HttpsURLConnection) {
            if (fp.isEmpty()) throw LinkException(FailKind.CERT, "the certificate has not been confirmed yet")
            c.sslSocketFactory = Pinning.socketFactory(fp)
            c.hostnameVerifier = HostnameVerifier { _, _ -> true }          // identity = the pinned fingerprint, not a host name
        }
        c.useCaches = false
        return c
    }

    private fun open(server: Server, path: String, method: String, connectMs: Int, readMs: Int): HttpURLConnection {
        val c = connection(server.url, server.fp, path)
        c.requestMethod = method
        c.connectTimeout = connectMs
        c.readTimeout = readMs
        c.setRequestProperty("Accept", "application/json, text/event-stream")
        if (server.key.isNotBlank()) c.setRequestProperty("Authorization", "Bearer " + server.key.trim())
        return c
    }

    private fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: LinkException) {
        throw e
    } catch (e: JSONException) {
        throw LinkException(FailKind.SERVER, "unexpected answer (" + (e.message ?: "JSON") + ")")
    } catch (e: SSLHandshakeException) {
        if (e.cause is CertificateException || (e.message ?: "").contains("pinned")) {
            throw LinkException(FailKind.CERT, "the certificate of the server is not the one that was confirmed")
        }
        throw LinkException(FailKind.OFFLINE, e.message ?: "TLS handshake failed")
    } catch (e: IOException) {
        throw LinkException(FailKind.OFFLINE, e.message ?: e.javaClass.simpleName)
    }

    private fun failFrom(c: HttpURLConnection): LinkException {
        val code = c.responseCode
        val text = try {
            (c.errorStream ?: c.inputStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        } catch (e: IOException) {
            ""
        }
        var msg = ""
        try {
            val o = JSONObject(text)
            val err = o.optJSONObject("error")
            msg = if (err != null) err.optString("message") else o.optString("error")
        } catch (e: JSONException) {
            // not JSON
        }
        if (msg.isBlank()) msg = "HTTP $code"
        return when (code) {
            401 -> LinkException(FailKind.AUTH, msg)
            403 -> LinkException(FailKind.FORBIDDEN, msg)
            else -> LinkException(FailKind.SERVER, msg)
        }
    }

    /** /health needs no key: tells whether something that looks like Notus answers, and whether it offers TLS. */
    suspend fun health(url: String, fp: String = "", connectMs: Int = 3000, readMs: Int = 4000): Health = withContext(Dispatchers.IO) {
        guard {
            val c = connection(url, fp, "/health")
            c.connectTimeout = connectMs
            c.readTimeout = readMs
            try {
                if (c.responseCode != 200) throw LinkException(FailKind.SERVER, "HTTP " + c.responseCode)
                val o = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                if (o.optString("status") != "ok") throw LinkException(FailKind.SERVER, "not a Notus server")
                Health(
                    state = o.optString("state"),
                    model = if (o.isNull("model")) null else o.optString("model"),
                    name = o.optString("name"),
                    tls = o.optBoolean("tls", false),
                    fp = o.optString("fp").lowercase(),
                    auth = o.optBoolean("auth", false),
                )
            } finally {
                c.disconnect()
            }
        }
    }

    /** Reads the certificate fingerprint of host:port without sending anything (see [Pinning.probe]). */
    suspend fun probeFingerprint(host: String, port: Int): String = withContext(Dispatchers.IO) {
        try {
            Pinning.probe(host, port).ifEmpty { throw LinkException(FailKind.SERVER, "no certificate") }
        } catch (e: LinkException) {
            throw e
        } catch (e: IOException) {
            throw LinkException(FailKind.OFFLINE, e.message ?: "TLS handshake failed")
        }
    }

    suspend fun info(server: Server): ServerInfo = withContext(Dispatchers.IO) {
        guard {
            val c = open(server, "/api/info", "GET", 4000, 8000)
            try {
                if (c.responseCode != 200) throw failFrom(c)
                parseInfo(JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }))
            } finally {
                c.disconnect()
            }
        }
    }

    private fun parseInfo(o: JSONObject): ServerInfo {
        val ms = o.optJSONArray("models")
        val models = if (ms == null) emptyList() else (0 until ms.length()).map {
            val m = ms.getJSONObject(it)
            ModelInfo(m.optString("id"), m.optString("name"), m.optBoolean("loaded"), m.optBoolean("vision"), m.optLong("size"), m.optInt("ctx"))
        }
        val asst = o.optJSONArray("assistants")
        val assistants = if (asst == null) emptyList() else (0 until asst.length()).map {
            val a = asst.getJSONObject(it)
            AssistantInfo(a.optString("id"), a.optString("name"), a.optString("system_prompt"), a.optDouble("temperature", -1.0), a.optString("think", "inherit"))
        }
        val feats = o.optJSONArray("features")
        val features = if (feats == null) emptyList() else (0 until feats.length()).map { feats.optString(it) }
        val hw = o.optJSONObject("hardware")
        var hardware = ""
        if (hw != null) {
            val parts = ArrayList<String>()
            hw.optString("cpu").takeIf { it.isNotBlank() }?.let { parts.add(it) }
            hw.optString("gpu").takeIf { it.isNotBlank() }?.let { g ->
                val v = hw.optInt("vram_mb")
                parts.add(if (v > 0) g + " " + Math.round(v / 1024.0) + " GB" else g)
            }
            val ram = hw.optInt("ram_mb")
            if (ram > 0) parts.add(Math.round(ram / 1024.0).toString() + " GB RAM")
            hardware = parts.joinToString(" · ")
        }
        return ServerInfo(
            state = o.optString("state", "unloaded"),
            loaded = if (o.isNull("loaded")) null else o.optString("loaded"),
            models = models,
            assistants = assistants,
            imageSide = o.optInt("image_side", 768),
            version = o.optString("version"),
            allowSwitch = o.optBoolean("allow_switch", true),
            name = o.optString("name"),
            features = features,
            generating = o.optBoolean("generating", false),
            ctx = o.optInt("ctx"),
            hardware = hardware,
            encrypted = o.optBoolean("encrypted", false),
        )
    }

    /** Loads (or switches to) a model on the PC. Can take minutes on old hardware. */
    suspend fun load(server: Server, modelName: String) {
        post(server, "/api/load", JSONObject().put("model", modelName), 20 * 60 * 1000)
    }

    suspend fun unload(server: Server) {
        post(server, "/api/unload", JSONObject(), 30_000)
    }

    /** Stops every answer that is being generated on the PC (also ones started from another device). */
    suspend fun stopAll(server: Server) {
        post(server, "/api/stop", JSONObject(), 10_000)
    }

    private suspend fun post(server: Server, path: String, body: JSONObject, readMs: Int): String = withContext(Dispatchers.IO) {
        guard {
            val c = open(server, path, "POST", 4000, readMs)
            try {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
                if (c.responseCode !in 200..299) throw failFrom(c)
                c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                c.disconnect()
            }
        }
    }

    // ---- background jobs: the PC keeps generating even if the phone sleeps or loses Wi-Fi --------------------------
    suspend fun submitJob(server: Server, body: JSONObject): String {
        val text = post(server, "/api/jobs", body, 20_000)
        return try {
            JSONObject(text).getString("id")
        } catch (e: JSONException) {
            throw LinkException(FailKind.SERVER, "unexpected answer to the job request")
        }
    }

    /** Long poll: returns as soon as new text arrived (or after [waitSec] seconds). */
    suspend fun pollJob(server: Server, jobId: String, c: Int, r: Int, waitSec: Int): JobSnap = withContext(Dispatchers.IO) {
        guard {
            val conn = open(server, "/api/jobs/$jobId?c=$c&r=$r&wait=$waitSec", "GET", 5000, (waitSec + 15) * 1000)
            try {
                if (conn.responseCode != 200) throw failFrom(conn)
                val o = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                JobSnap(
                    status = o.optString("status"),
                    done = o.optBoolean("done"),
                    content = o.optString("content"),
                    reasoning = o.optString("reasoning"),
                    c = o.optInt("c"),
                    r = o.optInt("r"),
                    error = o.optString("error"),
                    tokens = o.optInt("tokens"),
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun cancelJob(server: Server, jobId: String) {
        post(server, "/api/jobs/$jobId/cancel", JSONObject(), 10_000)
    }

    /**
     * Streams a chat completion (for Notus versions without background jobs). [onDelta] gets (answer text, reasoning text)
     * pieces on a background thread. Cancelling the calling coroutine closes the connection, which also stops the
     * generation on the PC.
     */
    suspend fun chat(server: Server, body: JSONObject, onDelta: (String, String) -> Unit) = withContext(Dispatchers.IO) {
        val c = open(server, "/v1/chat/completions", "POST", 8000, 60 * 60 * 1000)
        try {
            coroutineScope {
                val watcher = launch {
                    try {
                        awaitCancellation()
                    } finally {
                        try { c.disconnect() } catch (e: Exception) { /* already closed */ }
                    }
                }
                try {
                    guard { stream(c, body, onDelta) }
                } finally {
                    watcher.cancel()
                }
            }
        } finally {
            try { c.disconnect() } catch (e: Exception) { /* already closed */ }
        }
    }

    private fun stream(c: HttpURLConnection, body: JSONObject, onDelta: (String, String) -> Unit) {
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setFixedLengthStreamingMode(bytes.size)
        c.outputStream.use { it.write(bytes) }
        if (c.responseCode !in 200..299) throw failFrom(c)
        BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8)).use { r ->
            while (true) {
                val line = r.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val d = line.substring(5).trim()
                if (d.isEmpty() || d == "[DONE]") continue
                val o = try {
                    JSONObject(d)
                } catch (e: JSONException) {
                    continue
                }
                val err = o.optJSONObject("error")
                if (err != null) throw LinkException(FailKind.SERVER, err.optString("message", "error"))
                val delta = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
                val content = if (delta.isNull("content")) "" else delta.optString("content")
                val reasoning = if (delta.isNull("reasoning_content")) "" else delta.optString("reasoning_content")
                if (content.isNotEmpty() || reasoning.isNotEmpty()) onDelta(content, reasoning)
            }
        }
    }
}
