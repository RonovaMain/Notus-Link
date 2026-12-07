package dev.ronova.notus.link.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

/**
 * A Notus server on the PC (the "Remote & API" side of the desktop app).
 * [fp] is the pinned SHA-256 fingerprint of its TLS certificate (lowercase hex); an https server is only trusted
 * if its certificate matches. An http server (older Notus, or encryption off) has no fingerprint.
 */
data class Server(val id: String, val name: String, val url: String, val key: String, val fp: String = "") {
    val encrypted: Boolean get() = url.startsWith("https://") && fp.isNotEmpty()

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("url", url).put("key", key).put("fp", fp)

    companion object {
        fun fromJson(o: JSONObject) = Server(o.getString("id"), o.optString("name"), o.optString("url"), o.optString("key"), o.optString("fp"))
    }
}

/** kind = "image" (data = JPEG data URL) or "text" (data = file contents). */
data class Attachment(val name: String, val kind: String, val data: String) {
    val isImage: Boolean get() = kind == "image"

    fun toJson(): JSONObject = JSONObject().put("name", name).put("kind", kind).put("data", data)

    companion object {
        fun fromJson(o: JSONObject) = Attachment(o.optString("name"), o.optString("kind", "text"), o.optString("data"))
    }
}

data class Message(
    val id: String,
    val role: String,                       // "user" | "assistant"
    val content: String,
    val reasoning: String = "",
    val error: String = "",
    val stats: String = "",
    val time: Long = System.currentTimeMillis(),
    val attachments: List<Attachment> = emptyList(),
) {
    fun toJson(): JSONObject {
        val o = JSONObject().put("id", id).put("role", role).put("content", content).put("time", time)
        if (reasoning.isNotEmpty()) o.put("reasoning", reasoning)
        if (error.isNotEmpty()) o.put("error", error)
        if (stats.isNotEmpty()) o.put("stats", stats)
        if (attachments.isNotEmpty()) o.put("attachments", JSONArray().also { a -> attachments.forEach { a.put(it.toJson()) } })
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Message {
            val atts = o.optJSONArray("attachments")
            val list = if (atts == null) emptyList() else (0 until atts.length()).map { Attachment.fromJson(atts.getJSONObject(it)) }
            return Message(
                id = o.optString("id").ifEmpty { newId() },
                role = o.optString("role", "user"),
                content = o.optString("content"),
                reasoning = o.optString("reasoning"),
                error = o.optString("error"),
                stats = o.optString("stats"),
                time = o.optLong("time", System.currentTimeMillis()),
                attachments = list,
            )
        }
    }
}

data class Chat(val id: String, val title: String, val updated: Long, val messages: List<Message>) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("updated", updated)
        .put("messages", JSONArray().also { a -> messages.forEach { a.put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject): Chat {
            val arr = o.optJSONArray("messages")
            val msgs = if (arr == null) emptyList() else (0 until arr.length()).map { Message.fromJson(arr.getJSONObject(it)) }
            return Chat(o.getString("id"), o.optString("title"), o.optLong("updated"), msgs)
        }
    }
}

/** What the chat list needs without opening every chat file. */
data class ChatMeta(val id: String, val title: String, val updated: Long, val count: Int, val preview: String) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("updated", updated).put("count", count).put("preview", preview)

    companion object {
        fun fromJson(o: JSONObject) = ChatMeta(o.getString("id"), o.optString("title"), o.optLong("updated"), o.optInt("count"), o.optString("preview"))
    }
}

// ---- what the Notus server reports at /api/info ----------------------------------------------------
data class ModelInfo(val id: String, val name: String, val loaded: Boolean, val vision: Boolean, val size: Long = 0, val ctx: Int = 0)

data class AssistantInfo(val id: String, val name: String, val systemPrompt: String, val temperature: Double, val think: String)

data class ServerInfo(
    val state: String,
    val loaded: String?,
    val models: List<ModelInfo>,
    val assistants: List<AssistantInfo>,
    val imageSide: Int,
    val version: String,
    val allowSwitch: Boolean,
    val name: String = "",
    val features: List<String> = emptyList(),   // what the Notus on the PC supports: jobs, stop, discovery, tls
    val generating: Boolean = false,            // an answer is being generated on the PC right now
    val ctx: Int = 0,
    val hardware: String = "",                  // "AMD FX-6300 · GTX 1050 Ti 4 GB · 16 GB RAM"
    val encrypted: Boolean = false,             // this very connection is TLS
) {
    val supportsJobs: Boolean get() = "jobs" in features
}

/** A generation that runs on the PC as a background job; kept so the answer can still be fetched after a restart. */
data class PendingJob(val chatId: String, val msgId: String, val jobId: String, val serverId: String, val started: Long) {
    fun toJson(): JSONObject = JSONObject().put("chat", chatId).put("msg", msgId).put("job", jobId).put("server", serverId).put("t", started)

    companion object {
        fun fromJson(o: JSONObject) = PendingJob(o.getString("chat"), o.getString("msg"), o.getString("job"), o.getString("server"), o.optLong("t"))
    }
}
