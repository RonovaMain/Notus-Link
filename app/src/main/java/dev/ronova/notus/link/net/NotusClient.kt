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

enum class FailKind { OFFLINE, AUTH, FORBIDDEN, SERVER }

class LinkException(val kind: FailKind, message: String) : Exception(message)

data class Health(val state: String, val model: String?)

/** Talks to the gateway of Notus on the PC (see "Remote & API" in the desktop app). Plain HTTP + JSON + SSE, no extra libraries. */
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

    private fun open(server: Server, path: String, method: String, connectMs: Int, readMs: Int): HttpURLConnection {
        val c = URL(server.url.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = connectMs
        c.readTimeout = readMs
        c.useCaches = false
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

    /** /health needs no key: tells whether something that looks like Notus answers at this address. */
    suspend fun health(url: String, connectMs: Int = 3000, readMs: Int = 4000): Health = withContext(Dispatchers.IO) {
        guard {
            val c = URL(url.trimEnd('/') + "/health").openConnection() as HttpURLConnection
            c.connectTimeout = connectMs
            c.readTimeout = readMs
            c.useCaches = false
            try {
                if (c.responseCode != 200) throw LinkException(FailKind.SERVER, "HTTP " + c.responseCode)
                val o = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                if (o.optString("status") != "ok") throw LinkException(FailKind.SERVER, "not a Notus server")
                Health(o.optString("state"), if (o.isNull("model")) null else o.optString("model"))
            } finally {
                c.disconnect()
            }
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
            ModelInfo(m.optString("id"), m.optString("name"), m.optBoolean("loaded"), m.optBoolean("vision"))
        }
        val asst = o.optJSONArray("assistants")
        val assistants = if (asst == null) emptyList() else (0 until asst.length()).map {
            val a = asst.getJSONObject(it)
            AssistantInfo(a.optString("id"), a.optString("name"), a.optString("system_prompt"), a.optDouble("temperature", -1.0), a.optString("think", "inherit"))
        }
        return ServerInfo(
            state = o.optString("state", "unloaded"),
            loaded = if (o.isNull("loaded")) null else o.optString("loaded"),
            models = models,
            assistants = assistants,
            imageSide = o.optInt("image_side", 768),
            version = o.optString("version"),
            allowSwitch = o.optBoolean("allow_switch", true),
        )
    }

    /** Loads (or switches to) a model on the PC. Can take minutes on old hardware. */
    suspend fun load(server: Server, modelName: String) {
        post(server, "/api/load", JSONObject().put("model", modelName))
    }

    suspend fun unload(server: Server) {
        post(server, "/api/unload", JSONObject())
    }

    private suspend fun post(server: Server, path: String, body: JSONObject) = withContext(Dispatchers.IO) {
        guard {
            val c = open(server, path, "POST", 4000, 20 * 60 * 1000)
            try {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
                if (c.responseCode !in 200..299) throw failFrom(c)
                c.inputStream.use { it.readBytes() }
            } finally {
                c.disconnect()
            }
        }
        Unit
    }

    /**
     * Streams a chat completion. [onDelta] gets (answer text, reasoning text) pieces on a background thread.
     * Cancelling the calling coroutine closes the connection, which also stops the generation on the PC.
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
