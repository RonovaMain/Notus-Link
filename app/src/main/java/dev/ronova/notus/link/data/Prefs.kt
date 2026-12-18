package dev.ronova.notus.link.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Sampling / prompt settings the phone sends with every request (the web chat of Notus has the same set). */
data class GenPrefs(
    val model: String = "",
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val maxTokens: Int = 1024,
    val think: String = "auto",        // auto | on | off
    val system: String = "",
    val assistantId: String = "",
    val local: Boolean = false,        // answer on this phone instead of the PC
    val localModel: String = "",       // file name of the GGUF model on the phone
    val localCtx: Int = 4096,
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("notus_link", Context.MODE_PRIVATE)

    var theme: String
        get() = sp.getString("theme", "notus") ?: "notus"
        set(v) { sp.edit().putString("theme", v).apply() }

    var accent: String
        get() = sp.getString("accent", "sky") ?: "sky"
        set(v) { sp.edit().putString("accent", v).apply() }

    var activeServerId: String
        get() = sp.getString("active_server", "") ?: ""
        set(v) { sp.edit().putString("active_server", v).apply() }

    fun servers(): List<Server> {
        val raw = sp.getString("servers", "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Server.fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveServers(list: List<Server>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        sp.edit().putString("servers", arr.toString()).apply()
    }

    fun pendingJob(): PendingJob? {
        val raw = sp.getString("pending_job", "") ?: ""
        if (raw.isEmpty()) return null
        return try {
            PendingJob.fromJson(JSONObject(raw))
        } catch (e: Exception) {
            null
        }
    }

    fun savePendingJob(j: PendingJob?) {
        sp.edit().putString("pending_job", j?.toJson()?.toString() ?: "").apply()
    }

    var whisperModel: String
        get() = sp.getString("whisper_model", "") ?: ""
        set(v) { sp.edit().putString("whisper_model", v).apply() }

    var voiceLanguage: String
        get() = sp.getString("voice_lang", "auto") ?: "auto"
        set(v) { sp.edit().putString("voice_lang", v).apply() }

    /** Running downloads of models: DownloadManager id -> file name. */
    fun downloads(): Map<Long, String> = try {
        val o = JSONObject(sp.getString("downloads", "{}") ?: "{}")
        o.keys().asSequence().associate { it.toLong() to o.getString(it) }
    } catch (e: Exception) {
        emptyMap()
    }

    fun saveDownloads(map: Map<Long, String>) {
        val o = JSONObject()
        map.forEach { (id, name) -> o.put(id.toString(), name) }
        sp.edit().putString("downloads", o.toString()).apply()
    }

    var askedNotifications: Boolean
        get() = sp.getBoolean("asked_notifications", false)
        set(v) { sp.edit().putBoolean("asked_notifications", v).apply() }

    fun gen(): GenPrefs = GenPrefs(
        model = sp.getString("g_model", "") ?: "",
        temperature = sp.getFloat("g_temp", 0.7f),
        topP = sp.getFloat("g_top_p", 0.9f),
        maxTokens = sp.getInt("g_max", 1024),
        think = sp.getString("g_think", "auto") ?: "auto",
        system = sp.getString("g_system", "") ?: "",
        assistantId = sp.getString("g_assistant", "") ?: "",
        local = sp.getBoolean("g_local", false),
        localModel = sp.getString("g_local_model", "") ?: "",
        localCtx = sp.getInt("g_local_ctx", 4096),
    )

    fun saveGen(g: GenPrefs) {
        sp.edit()
            .putString("g_model", g.model).putFloat("g_temp", g.temperature).putFloat("g_top_p", g.topP)
            .putInt("g_max", g.maxTokens).putString("g_think", g.think).putString("g_system", g.system)
            .putString("g_assistant", g.assistantId)
            .putBoolean("g_local", g.local).putString("g_local_model", g.localModel).putInt("g_local_ctx", g.localCtx)
            .apply()
    }
}
