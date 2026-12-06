package dev.ronova.notus.link

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ronova.notus.link.data.AssistantInfo
import dev.ronova.notus.link.data.Attachment
import dev.ronova.notus.link.data.Chat
import dev.ronova.notus.link.data.ChatMeta
import dev.ronova.notus.link.data.ChatStore
import dev.ronova.notus.link.data.GenPrefs
import dev.ronova.notus.link.data.Message
import dev.ronova.notus.link.data.Prefs
import dev.ronova.notus.link.data.Server
import dev.ronova.notus.link.data.ServerInfo
import dev.ronova.notus.link.data.newId
import dev.ronova.notus.link.net.Discovery
import dev.ronova.notus.link.net.FailKind
import dev.ronova.notus.link.net.Found
import dev.ronova.notus.link.net.LinkException
import dev.ronova.notus.link.net.NotusClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class ConnState { NONE, CHECKING, ONLINE, OFFLINE, AUTH }

/** Result of "Test connection" in the server dialog. */
data class TestResult(val ok: Boolean, val text: String)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val store = ChatStore(app)
    private val res = app.resources

    // ---- look ----------------------------------------------------------------------------------------
    var themeKey by mutableStateOf(prefs.theme)
        private set
    var accentKey by mutableStateOf(prefs.accent)
        private set

    fun setTheme(theme: String, accent: String) {
        themeKey = theme
        accentKey = accent
        prefs.theme = theme
        prefs.accent = accent
    }

    fun setAccent(accent: String) {
        accentKey = accent
        prefs.accent = accent
    }

    // ---- servers & connection --------------------------------------------------------------------------
    var servers by mutableStateOf(prefs.servers())
        private set
    var activeServerId by mutableStateOf(prefs.activeServerId)
        private set
    var connState by mutableStateOf(ConnState.NONE)
        private set
    var info by mutableStateOf<ServerInfo?>(null)
        private set
    var connError by mutableStateOf("")
        private set
    var loadingModel by mutableStateOf(false)
        private set
    private var checkJob: Job? = null

    val activeServer: Server? get() = servers.firstOrNull { it.id == activeServerId } ?: servers.firstOrNull()

    init {
        if (servers.isNotEmpty() && servers.none { it.id == activeServerId }) {
            activeServerId = servers.first().id
            prefs.activeServerId = activeServerId
        }
    }

    fun refreshConnection() {
        val s = activeServer
        if (s == null) {
            connState = ConnState.NONE
            info = null
            return
        }
        if (checkJob?.isActive == true) return
        checkJob = viewModelScope.launch {
            if (connState != ConnState.ONLINE) connState = ConnState.CHECKING
            try {
                val i = NotusClient.info(s)
                info = i
                connError = ""
                connState = ConnState.ONLINE
                pickModel(i)
            } catch (e: LinkException) {
                connError = e.message ?: ""
                connState = if (e.kind == FailKind.AUTH) ConnState.AUTH else ConnState.OFFLINE
                if (e.kind == FailKind.OFFLINE) info = null
            }
        }
    }

    /** Keep the chosen model if the server still has it, otherwise take the loaded one (or the first). */
    private fun pickModel(i: ServerInfo) {
        val names = i.models.map { it.name }
        if (gen.model.isEmpty() || gen.model !in names) {
            val m = i.loaded?.takeIf { it in names } ?: names.firstOrNull() ?: ""
            if (m != gen.model) updateGen(gen.copy(model = m))
        }
    }

    fun selectServer(id: String) {
        activeServerId = id
        prefs.activeServerId = id
        info = null
        connState = ConnState.NONE
        checkJob?.cancel()
        checkJob = null
        refreshConnection()
    }

    fun saveServer(server: Server) {
        val list = servers.toMutableList()
        val i = list.indexOfFirst { it.id == server.id }
        if (i >= 0) list[i] = server else list.add(server)
        servers = list
        prefs.saveServers(list)
        if (i < 0 || server.id == activeServerId) selectServer(server.id)       // a new server becomes the active one
    }

    fun deleteServer(id: String) {
        val list = servers.filterNot { it.id == id }
        servers = list
        prefs.saveServers(list)
        if (activeServerId == id) {
            val next = list.firstOrNull()?.id ?: ""
            activeServerId = next
            prefs.activeServerId = next
            info = null
            connState = ConnState.NONE
            if (next.isNotEmpty()) refreshConnection()
        }
    }

    suspend fun testServer(url: String, key: String): TestResult {
        val s = Server("test", "", NotusClient.normalizeUrl(url), key)
        return try {
            val i = NotusClient.info(s)
            TestResult(true, res.getString(R.string.test_ok, i.version.ifEmpty { "?" }))
        } catch (e: LinkException) {
            TestResult(false, res.getString(R.string.test_fail, failText(e)))
        }
    }

    private fun failText(e: LinkException): String = when (e.kind) {
        FailKind.AUTH -> res.getString(R.string.err_auth)
        else -> e.message ?: ""
    }

    // ---- Wi-Fi scan -------------------------------------------------------------------------------------
    var scanning by mutableStateOf(false)
        private set
    var scanResults by mutableStateOf<List<Found>>(emptyList())
        private set
    var scanDone by mutableStateOf(false)
        private set
    var scanNoNetwork by mutableStateOf(false)
        private set
    private var scanJob: Job? = null

    fun startScan(port: Int) {
        scanJob?.cancel()
        scanResults = emptyList()
        scanDone = false
        scanNoNetwork = Discovery.subnets().isEmpty()
        if (scanNoNetwork) {
            scanDone = true
            return
        }
        scanning = true
        scanJob = viewModelScope.launch {
            try {
                Discovery.scan(port) { f -> scanResults = (scanResults + f).distinctBy { it.url }.sortedBy { it.url } }
            } finally {
                scanning = false
                scanDone = true
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanning = false
    }

    // ---- generation settings ---------------------------------------------------------------------------
    var gen by mutableStateOf(prefs.gen())
        private set

    fun updateGen(g: GenPrefs) {
        gen = g
        prefs.saveGen(g)
    }

    fun loadModel(name: String) {
        val s = activeServer ?: return
        if (loadingModel) return
        updateGen(gen.copy(model = name))
        loadingModel = true
        viewModelScope.launch {
            try {
                NotusClient.load(s, name)
            } catch (e: LinkException) {
                connError = failText(e)
            } finally {
                loadingModel = false
            }
            checkJob = null
            refreshConnection()
        }
    }

    fun unloadModel() {
        val s = activeServer ?: return
        viewModelScope.launch {
            try {
                NotusClient.unload(s)
            } catch (e: LinkException) {
                connError = failText(e)
            }
            checkJob = null
            refreshConnection()
        }
    }

    // ---- chats (stored on the phone) ---------------------------------------------------------------------
    var chats by mutableStateOf<List<ChatMeta>>(store.list())
        private set
    var currentChat by mutableStateOf<Chat?>(null)
        private set
    var search by mutableStateOf("")
        private set

    private fun reloadList() {
        chats = if (search.isBlank()) store.list() else store.search(search)
    }

    @JvmName("updateSearch")
    fun setSearch(q: String) {
        search = q
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { if (q.isBlank()) store.list() else store.search(q) }
            if (search == q) chats = found
        }
    }

    fun newChat() {
        currentChat = Chat(newId(), "", System.currentTimeMillis(), emptyList())
    }

    fun openChat(id: String) {
        currentChat = store.load(id)
    }

    fun closeChat() {
        currentChat = null
        reloadList()
    }

    fun deleteChat(id: String) {
        store.delete(id)
        if (currentChat?.id == id && !generating) currentChat = null
        reloadList()
    }

    fun deleteAllChats() {
        stop()
        store.deleteAll()
        currentChat = null
        reloadList()
    }

    fun renameChat(id: String, title: String) {
        val c = if (currentChat?.id == id) currentChat else store.load(id)
        if (c != null) commit(c.copy(title = title.trim().take(80)))
    }

    /** Text export of a chat for the system share sheet. */
    fun exportText(chat: Chat): String {
        val sb = StringBuilder("# ").append(chat.title.ifEmpty { res.getString(R.string.new_chat) }).append("\n\n")
        for (m in chat.messages) {
            sb.append("**").append(if (m.role == "user") res.getString(R.string.you) else "Notus").append(":**\n\n")
            for (a in m.attachments) sb.append("[").append(a.name).append("]\n")
            sb.append(m.content.ifEmpty { m.error }).append("\n\n")
        }
        return sb.toString().trim()
    }

    private fun commit(chat: Chat) {
        if (currentChat?.id == chat.id) currentChat = chat
        store.save(chat)
        reloadList()
    }

    // ---- sending ---------------------------------------------------------------------------------------------
    var generating by mutableStateOf(false)
        private set
    var streaming by mutableStateOf<Message?>(null)
        private set
    var streamingChatId by mutableStateOf("")
        private set
    private var genJob: Job? = null
    private var stopRequested = false

    fun send(text: String, attachments: List<Attachment>) {
        val chat = currentChat ?: return
        val clean = text.trim()
        if (generating || (clean.isEmpty() && attachments.isEmpty())) return
        val userMsg = Message(newId(), "user", clean, attachments = attachments)
        var updated = chat.copy(messages = chat.messages + userMsg, updated = System.currentTimeMillis())
        if (chat.messages.isEmpty()) {
            val title = clean.ifEmpty { attachments.firstOrNull()?.name ?: "" }.lineSequence().firstOrNull().orEmpty().take(40)
            updated = updated.copy(title = title)
        }
        commit(updated)
        generate()
    }

    /** Re-asks the model: drops the last answer (or error) and generates again from the same history. */
    fun regenerate() {
        val chat = currentChat ?: return
        if (generating) return
        var msgs = chat.messages
        while (msgs.isNotEmpty() && msgs.last().role == "assistant") msgs = msgs.dropLast(1)
        if (msgs.isEmpty() || msgs.last().role != "user") return
        commit(chat.copy(messages = msgs, updated = System.currentTimeMillis()))
        generate()
    }

    fun stop() {
        stopRequested = true
        genJob?.cancel()
    }

    private fun assistantOverride(i: ServerInfo?): AssistantInfo? = i?.assistants?.firstOrNull { it.id == gen.assistantId }

    private fun buildMessages(chat: Chat, system: String): JSONArray {
        val arr = JSONArray()
        if (system.isNotBlank()) arr.put(JSONObject().put("role", "system").put("content", system))
        val lastUser = chat.messages.indexOfLast { it.role == "user" }
        chat.messages.forEachIndexed { idx, m ->
            if (m.error.isNotEmpty() && m.content.isEmpty()) return@forEachIndexed
            val files = m.attachments.filter { !it.isImage }.joinToString("\n\n") { f ->
                var fence = "```"
                while (f.data.contains(fence)) fence += "`"
                "[Attached file: " + f.name + "]\n" + fence + "\n" + f.data + "\n" + fence
            }
            var text = listOf(files, m.content).filter { it.isNotEmpty() }.joinToString("\n\n")
            val images = m.attachments.filter { it.isImage }
            if (m.role == "user" && images.isNotEmpty()) {
                if (idx == lastUser) {
                    val parts = JSONArray().put(JSONObject().put("type", "text").put("text", text.ifEmpty { "Describe the image." }))
                    images.forEach { im ->
                        parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", im.data)))
                    }
                    arr.put(JSONObject().put("role", "user").put("content", parts))
                    return@forEachIndexed
                }
                text += "\n[image attached here]"
            }
            arr.put(JSONObject().put("role", m.role).put("content", text))
        }
        return arr
    }

    private fun generate() {
        val chat = currentChat ?: return
        val server = activeServer
        if (server == null) {
            commit(chat.copy(messages = chat.messages + Message(newId(), "assistant", "", error = res.getString(R.string.no_active_server))))
            return
        }
        val g = gen
        val a = assistantOverride(info)
        val system = if (a != null && a.systemPrompt.isNotBlank()) a.systemPrompt else g.system
        val temp = if (a != null && a.temperature >= 0) a.temperature.toFloat() else g.temperature
        val think = if (a != null && a.think != "inherit" && a.think.isNotEmpty()) a.think else g.think
        val body = JSONObject()
            .put("model", g.model)
            .put("messages", buildMessages(chat, system))
            .put("stream", true)
            .put("temperature", temp.toDouble())
            .put("top_p", g.topP.toDouble())
            .put("max_tokens", g.maxTokens)
        if (think == "on" || think == "off") body.put("chat_template_kwargs", JSONObject().put("enable_thinking", think == "on"))

        generating = true
        stopRequested = false
        streamingChatId = chat.id
        val msgId = newId()
        val t0 = System.currentTimeMillis()
        streaming = Message(msgId, "assistant", "", time = t0)
        genJob = viewModelScope.launch {
            val content = StringBuilder()
            val reasoning = StringBuilder()
            var pieces = 0
            var lastUi = 0L
            var error = ""
            try {
                NotusClient.chat(server, body) { c, r ->
                    content.append(c)
                    reasoning.append(r)
                    if (c.isNotEmpty()) pieces++
                    val now = SystemClock.uptimeMillis()
                    if (now - lastUi > 60) {
                        lastUi = now
                        streaming = Message(msgId, "assistant", content.toString(), reasoning.toString(), time = t0)
                    }
                }
            } catch (e: CancellationException) {
                // stopped by the user: keep what has arrived so far
            } catch (e: LinkException) {
                if (!stopRequested) {
                    error = when (e.kind) {
                        FailKind.OFFLINE -> res.getString(R.string.err_offline, e.message ?: "")
                        FailKind.AUTH -> res.getString(R.string.err_auth)
                        FailKind.FORBIDDEN -> res.getString(R.string.err_forbidden, e.message ?: "")
                        FailKind.SERVER -> res.getString(R.string.err_server, e.message ?: "")
                    }
                }
            }
            finish(chat.id, msgId, t0, content.toString(), reasoning.toString(), pieces, error)
        }
    }

    private fun finish(chatId: String, msgId: String, t0: Long, rawContent: String, rawReasoning: String, pieces: Int, error: String) {
        var content = rawContent
        var reasoning = rawReasoning
        // some models write <think>…</think> into the answer text instead of the reasoning channel
        val m = Regex("<think>([\\s\\S]*?)(</think>|\$)").find(content)
        if (m != null) {
            reasoning = (if (reasoning.isEmpty()) "" else reasoning + "\n") + m.groupValues[1].trim()
            content = content.replace(m.value, "").trim()
        }
        val secs = ((System.currentTimeMillis() - t0) / 1000.0).coerceAtLeast(0.1)
        val stats = if (pieces > 0) "%.1f %s/s · %d %s".format(pieces / secs, res.getString(R.string.tok), pieces, res.getString(R.string.tok)) else ""
        var err = error
        if (content.isEmpty() && reasoning.isEmpty() && err.isEmpty() && !stopRequested) err = res.getString(R.string.answer_empty)
        if (content.isNotEmpty() || reasoning.isNotEmpty() || err.isNotEmpty()) {
            val base = if (currentChat?.id == chatId) currentChat else store.load(chatId)
            if (base != null) {
                val msg = Message(msgId, "assistant", content, reasoning, err, stats, time = t0)
                commit(base.copy(messages = base.messages + msg, updated = System.currentTimeMillis()))
            }
        }
        streaming = null
        streamingChatId = ""
        generating = false
        genJob = null
        checkJob = null
        refreshConnection()                  // the loaded model may have changed
    }
}
