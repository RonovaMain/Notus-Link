package dev.ronova.notus.link

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ronova.notus.link.data.AssistantInfo
import dev.ronova.notus.link.data.Attachment
import dev.ronova.notus.link.data.Chat
import dev.ronova.notus.link.data.ChatMeta
import dev.ronova.notus.link.data.ChatStore
import dev.ronova.notus.link.data.GenPrefs
import dev.ronova.notus.link.data.Message
import dev.ronova.notus.link.data.PendingJob
import dev.ronova.notus.link.data.Prefs
import dev.ronova.notus.link.data.Server
import dev.ronova.notus.link.data.ServerInfo
import dev.ronova.notus.link.data.newId
import dev.ronova.notus.link.local.LlamaNative
import dev.ronova.notus.link.local.LocalAi
import dev.ronova.notus.link.net.Discovery
import dev.ronova.notus.link.net.FailKind
import dev.ronova.notus.link.net.Found
import dev.ronova.notus.link.net.LinkException
import dev.ronova.notus.link.net.NotusClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

enum class ConnState { NONE, CHECKING, ONLINE, OFFLINE, AUTH, CERT }

/** Result of "Test connection" in the server dialog. */
data class TestResult(val ok: Boolean, val text: String)

/**
 * Asks the person to confirm a server before it is saved. [fp] is the TLS certificate fingerprint that will be pinned
 * (empty = plain http, no encryption). [fromQr] = the data came from the QR code / link of Notus itself, so the
 * fingerprint is already trustworthy; otherwise the person should compare it with the one shown in Notus on the PC.
 */
data class TrustPrompt(val id: String, val name: String, val url: String, val key: String, val fp: String, val fromQr: Boolean)

/** How long the phone keeps trying to reach the PC for a running background job before giving up. */
private const val RECONNECT_LIMIT_MS = 30 * 60 * 1000L

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val appContext: Application = app
    private val prefs = Prefs(app)
    private val store = ChatStore(app)
    private val res = app.resources

    /** Set by the activity: a finished answer only raises a notification while the app is not on screen. */
    var appVisible: Boolean = false

    /** A chat the person asked to open from a notification. */
    var openChatRequest by mutableStateOf<String?>(null)

    // ---- on this phone ---------------------------------------------------------------------------------
    val local = LocalAi(app, viewModelScope, prefs)

    /** The message being written; kept here so that dictation can add to it. */
    var draft by mutableStateOf(TextFieldValue(""))

    fun useLocal(name: String) {
        updateGen(gen.copy(local = true, localModel = name))
    }

    fun useRemote(model: String) {
        updateGen(gen.copy(local = false, model = model))
    }

    fun startDictation(onError: (String) -> Unit) {
        local.dictation.start(
            transcribe = { local.transcribe(it) },
            onText = { said ->
                val old = draft.text.trimEnd()
                val text = if (old.isEmpty()) said else "$old $said"
                draft = TextFieldValue(text, TextRange(text.length))
            },
            onError = { e -> viewModelScope.launch { onError(res.getString(R.string.err_voice, e.message ?: "")) } },
            onNothing = { onError(res.getString(R.string.voice_nothing)) },
        )
    }

    private fun clearDraft() {
        local.dictation.cancel()
        draft = TextFieldValue("")
    }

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
                connState = when (e.kind) {
                    FailKind.AUTH -> ConnState.AUTH
                    FailKind.CERT -> ConnState.CERT
                    else -> ConnState.OFFLINE
                }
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

    private fun failText(e: LinkException): String = when (e.kind) {
        FailKind.AUTH -> res.getString(R.string.err_auth)
        FailKind.CERT -> res.getString(R.string.err_cert)
        else -> e.message ?: ""
    }

    suspend fun testServer(url: String, key: String, fp: String): TestResult {
        val clean = NotusClient.normalizeUrl(url)
        val s = Server("test", "", clean, key, fp)
        return try {
            val i = NotusClient.info(s)
            TestResult(true, res.getString(R.string.test_ok, i.version.ifEmpty { "?" }))
        } catch (e: LinkException) {
            TestResult(false, res.getString(R.string.test_fail, failText(e)))
        }
    }

    // ---- adding a server safely: encryption first --------------------------------------------------------
    var trustPrompt by mutableStateOf<TrustPrompt?>(null)
        private set

    fun confirmTrust() {
        val p = trustPrompt ?: return
        trustPrompt = null
        saveServer(Server(p.id, p.name, p.url, p.key, p.fp))
    }

    fun dismissTrust() {
        trustPrompt = null
    }

    /**
     * Adds or edits a server. For an address without https the PC is asked whether it offers TLS; if so the
     * certificate fingerprint is read and the person must confirm it (see [TrustPrompt]) before anything is saved.
     * [onResult] gets null on success (a confirmation dialog may follow) or a message to show.
     */
    fun addServer(id: String?, name: String, rawUrl: String, key: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val url = NotusClient.normalizeUrl(rawUrl)
            if (url.isEmpty()) {
                onResult(res.getString(R.string.err_address))
                return@launch
            }
            val sid = id ?: newId()
            val shown = name.trim().ifEmpty { NotusClient.hostOf(url) }
            val cleanKey = key.trim()
            val existing = servers.firstOrNull { it.id == sid }
            try {
                if (url.startsWith("https://")) {
                    if (existing != null && existing.url == url && existing.fp.isNotEmpty()) {          // nothing to re-confirm
                        saveServer(Server(sid, shown, url, cleanKey, existing.fp))
                        onResult(null)
                        return@launch
                    }
                    val fp = NotusClient.probeFingerprint(NotusClient.hostOf(url), NotusClient.portOf(url))
                    trustPrompt = TrustPrompt(sid, shown, url, cleanKey, fp, false)
                    onResult(null)
                    return@launch
                }
                val host = NotusClient.hostOf(url)
                val port = NotusClient.portOf(url)
                val health = try {
                    NotusClient.health(url)
                } catch (e: LinkException) {
                    null
                }
                if (health == null || health.tls) {
                    // Notus 0.6.5+ speaks TLS on the same port; with "accept only encrypted connections" plain /health is refused
                    try {
                        val fp = NotusClient.probeFingerprint(host, port)
                        trustPrompt = TrustPrompt(sid, shown, "https://$host:$port", cleanKey, fp, false)
                        onResult(null)
                        return@launch
                    } catch (e: LinkException) {
                        if (health == null) {
                            onResult(res.getString(R.string.err_unreachable, e.message ?: ""))
                            return@launch
                        }
                    }
                }
                // an older Notus without TLS: plain http, shown as "not encrypted" in the list
                trustPrompt = TrustPrompt(sid, shown, url, cleanKey, "", false)
                onResult(null)
            } catch (e: LinkException) {
                onResult(res.getString(R.string.err_unreachable, failText(e)))
            }
        }
    }

    /**
     * notuslink://connect?host=…&port=…&key=…&name=…&fp=…  (the QR code of Notus, or a link opened from anywhere).
     * With a fingerprint the server can be pinned right away; without one the normal check runs first.
     * Returns false if the text is not a Notus Link address.
     */
    fun handleLink(text: String): Boolean {
        val uri = try {
            Uri.parse(text.trim())
        } catch (e: Exception) {
            return false
        }
        if (uri.scheme != "notuslink" || uri.host != "connect") return false
        val host = uri.getQueryParameter("host")?.trim().orEmpty()
        if (host.isEmpty()) return false
        val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 8080
        val key = uri.getQueryParameter("key").orEmpty()
        val name = uri.getQueryParameter("name").orEmpty().ifEmpty { host }
        val fp = uri.getQueryParameter("fp").orEmpty().lowercase().filter { it in "0123456789abcdef" }
        if (fp.length == 64) {
            val url = "https://$host:$port"
            val existing = servers.firstOrNull { it.url == url }
            trustPrompt = TrustPrompt(existing?.id ?: newId(), name, url, key, fp, true)
        } else {
            addServer(null, name, "$host:$port", key) { err -> linkError = err }
        }
        return true
    }

    var linkError by mutableStateOf<String?>(null)

    // ---- finding servers in the network ----------------------------------------------------------------------
    var scanning by mutableStateOf(false)
        private set
    var scanResults by mutableStateOf<List<Found>>(emptyList())
        private set
    var scanDone by mutableStateOf(false)
        private set
    var scanNoNetwork by mutableStateOf(false)
        private set
    private var scanJob: Job? = null

    private fun addFound(f: Found) {
        scanResults = (scanResults + f).distinctBy { it.url }.sortedBy { it.url }
    }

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
                Discovery.udp({ f -> addFound(f) })                     // Notus 0.6.4+: answers a broadcast, any port
                if (scanResults.isEmpty()) Discovery.scan(port) { f -> addFound(f) }     // older Notus: ask every address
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

    /** Stops every answer that is being generated on the PC, also one started from another device. */
    fun stopRemote() {
        val s = activeServer ?: return
        viewModelScope.launch {
            try {
                NotusClient.stopAll(s)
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
        clearDraft()
        currentChat = Chat(newId(), "", System.currentTimeMillis(), emptyList())
    }

    fun openChat(id: String) {
        if (currentChat?.id != id) clearDraft()
        currentChat = store.load(id)
    }

    fun closeChat() {
        currentChat = null
        reloadList()
    }

    fun deleteChat(id: String) {
        if (generating && streamingChatId == id) stop()
        store.delete(id)
        if (currentChat?.id == id) currentChat = null
        reloadList()
    }

    fun deleteAllChats() {
        stop()
        prefs.savePendingJob(null)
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

    /** The phone lost the PC while a background job runs; the PC keeps generating and the phone keeps asking. */
    var reconnecting by mutableStateOf(false)
        private set
    private var genJob: Job? = null
    private var stopRequested = false

    val asksForNotifications: Boolean get() = !prefs.askedNotifications

    fun notificationsAsked() {
        prefs.askedNotifications = true
    }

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
        LlamaNative.abort(true)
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

    private fun describe(e: LinkException): String = when (e.kind) {
        FailKind.OFFLINE -> res.getString(R.string.err_offline, e.message ?: "")
        FailKind.AUTH -> res.getString(R.string.err_auth)
        FailKind.FORBIDDEN -> res.getString(R.string.err_forbidden, e.message ?: "")
        FailKind.SERVER -> res.getString(R.string.err_server, e.message ?: "")
        FailKind.CERT -> res.getString(R.string.err_cert)
    }

    private fun generate() {
        val chat = currentChat ?: return
        if (gen.local) {
            generateLocal(chat)
            return
        }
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
        // Notus 0.6.4+: the PC generates in the background and the phone fetches the text, so a sleeping phone or a Wi-Fi gap loses nothing
        val useJob = info?.supportsJobs == true
        runGeneration(chat.id, server, body, newId(), System.currentTimeMillis(), useJob, null)
    }

    /**
     * Streams the answer into [streaming] and stores it in the chat when done. With [useJob] the request is a background
     * job on the PC ([resumeJobId] != null = pick up a job that was started before the app was closed).
     */
    private fun runGeneration(chatId: String, server: Server, body: JSONObject?, msgId: String, t0: Long, useJob: Boolean, resumeJobId: String?) {
        generating = true
        stopRequested = false
        reconnecting = false
        streamingChatId = chatId
        streaming = Message(msgId, "assistant", "", time = t0)
        GenerationService.start(appContext, res.getString(R.string.working_notification, server.name))
        genJob = viewModelScope.launch {
            val content = StringBuilder()
            val reasoning = StringBuilder()
            var pieces = 0
            var lastUi = 0L
            var error = ""
            var activeJob: String? = null
            try {
                if (useJob) {
                    val id = resumeJobId ?: NotusClient.submitJob(server, requireNotNull(body)).also { created ->
                        prefs.savePendingJob(PendingJob(chatId, msgId, created, server.id, t0))
                    }
                    activeJob = id
                    var c = 0
                    var r = 0
                    var offlineSince = 0L
                    while (true) {
                        val snap = try {
                            NotusClient.pollJob(server, id, c, r, 25)
                        } catch (e: LinkException) {
                            if (e.kind != FailKind.OFFLINE) throw e
                            val now = SystemClock.elapsedRealtime()
                            if (offlineSince == 0L) offlineSince = now
                            if (now - offlineSince > RECONNECT_LIMIT_MS) throw e
                            reconnecting = true
                            delay(3000)
                            continue
                        }
                        offlineSince = 0L
                        reconnecting = false
                        content.append(snap.content)
                        reasoning.append(snap.reasoning)
                        c = snap.c
                        r = snap.r
                        pieces = snap.tokens
                        streaming = Message(msgId, "assistant", content.toString(), reasoning.toString(), time = t0)
                        if (snap.done) {
                            if (snap.status == "error") error = snap.error.ifEmpty { "error" }
                            break
                        }
                    }
                } else {
                    NotusClient.chat(server, requireNotNull(body)) { c, r ->
                        content.append(c)
                        reasoning.append(r)
                        if (c.isNotEmpty()) pieces++
                        val now = SystemClock.uptimeMillis()
                        if (now - lastUi > 60) {
                            lastUi = now
                            streaming = Message(msgId, "assistant", content.toString(), reasoning.toString(), time = t0)
                        }
                    }
                }
            } catch (e: CancellationException) {
                // stopped by the user: keep what has arrived so far, and tell the PC to stop too
                val id = activeJob
                if (id != null) {
                    withContext(NonCancellable) {
                        try {
                            NotusClient.cancelJob(server, id)
                        } catch (x: LinkException) {
                            // the PC is not reachable: the job ends by itself
                        }
                    }
                }
            } catch (e: LinkException) {
                if (!stopRequested) error = describe(e)
            }
            reconnecting = false
            finish(chatId, msgId, t0, content.toString(), reasoning.toString(), pieces, error)
        }
    }

    /** The same answer flow as for the PC, but the model runs on this phone. */
    private fun generateLocal(chat: Chat) {
        val g = gen
        if (local.store.file(g.localModel) == null) {
            commit(chat.copy(messages = chat.messages + Message(newId(), "assistant", "", error = res.getString(R.string.no_local_model))))
            return
        }
        val roles = mutableListOf<String>()
        val texts = mutableListOf<String>()
        if (g.system.isNotBlank()) {
            roles.add("system")
            texts.add(g.system)
        }
        for (m in chat.messages) {
            if (m.error.isNotEmpty() && m.content.isEmpty()) continue
            val files = m.attachments.filter { !it.isImage }.joinToString("\n\n") { "[Attached file: ${it.name}]\n${it.data}" }
            roles.add(m.role)
            texts.add(listOf(files, m.content).filter { it.isNotEmpty() }.joinToString("\n\n"))
        }
        val msgId = newId()
        val t0 = System.currentTimeMillis()
        generating = true
        stopRequested = false
        streamingChatId = chat.id
        streaming = Message(msgId, "assistant", "", time = t0)
        LlamaNative.abort(false)
        GenerationService.start(appContext, res.getString(R.string.working_local))
        genJob = viewModelScope.launch {
            val bytes = ByteArrayOutputStream()
            var pieces = 0
            var firstAt = 0L
            var lastUi = 0L
            var error = ""
            try {
                val think = when (g.think) { "on" -> 1; "off" -> 2; else -> 0 }
                val code = local.generate(g.localModel, g.localCtx, roles, texts, g.temperature, g.topP, g.maxTokens, think) { piece ->
                    bytes.write(piece, 0, piece.size)
                    pieces++
                    if (firstAt == 0L) firstAt = System.currentTimeMillis()
                    val now = SystemClock.uptimeMillis()
                    if (now - lastUi > 80) {
                        lastUi = now
                        val (reasoning, content) = splitThinking(bytes.toString("UTF-8").trimEnd('\uFFFD'))
                        streaming = Message(msgId, "assistant", content, reasoning, time = t0)
                    }
                    !stopRequested
                }
                error = when (code) {
                    -1 -> res.getString(R.string.err_too_long)
                    -3 -> res.getString(R.string.err_model_load)
                    -2 -> res.getString(R.string.err_engine, "decode")
                    else -> ""
                }
            } catch (e: CancellationException) {
                // stopped by the person: keep what has arrived
            } catch (e: Exception) {
                error = res.getString(R.string.err_engine, e.message ?: "")
            } catch (e: UnsatisfiedLinkError) {
                error = res.getString(R.string.err_engine, e.message ?: "")
            }
            val (reasoning, content) = splitThinking(bytes.toString("UTF-8"))
            finish(chat.id, msgId, t0, content, reasoning, pieces, error, if (firstAt > 0) firstAt else t0)
        }
    }

    /** "<think>…</think>answer" -> (thinking, answer), also while the closing tag has not arrived yet. */
    private fun splitThinking(text: String): Pair<String, String> {
        val t = text.trimStart()
        val end = t.indexOf("</think>")
        val opened = t.startsWith("<think>")
        return when {
            end >= 0 -> t.substring(if (opened) 7 else 0, end).trim() to t.substring(end + 8).trimStart()
            opened -> t.substring(7).trim() to ""
            else -> "" to t
        }
    }

    private fun finish(chatId: String, msgId: String, t0: Long, rawContent: String, rawReasoning: String, pieces: Int, error: String, speedFrom: Long = t0) {
        var content = rawContent
        var reasoning = rawReasoning
        // some models write <think>…</think> into the answer text instead of the reasoning channel
        val m = Regex("<think>([\\s\\S]*?)(</think>|\$)").find(content)
        if (m != null) {
            reasoning = (if (reasoning.isEmpty()) "" else reasoning + "\n") + m.groupValues[1].trim()
            content = content.replace(m.value, "").trim()
        }
        val secs = ((System.currentTimeMillis() - speedFrom) / 1000.0).coerceAtLeast(0.1)
        val stats = if (pieces > 0) "%.1f %s/s · %d %s".format(pieces / secs, res.getString(R.string.tok), pieces, res.getString(R.string.tok)) else ""
        var err = error
        if (content.isEmpty() && reasoning.isEmpty() && err.isEmpty() && !stopRequested) err = res.getString(R.string.answer_empty)
        var title = ""
        if (content.isNotEmpty() || reasoning.isNotEmpty() || err.isNotEmpty()) {
            val base = if (currentChat?.id == chatId) currentChat else store.load(chatId)
            if (base != null) {
                val msg = Message(msgId, "assistant", content, reasoning, err, stats, time = t0)
                commit(base.copy(messages = base.messages + msg, updated = System.currentTimeMillis()))
                title = base.title.ifEmpty { res.getString(R.string.new_chat) }
            }
        }
        prefs.savePendingJob(null)
        streaming = null
        streamingChatId = ""
        generating = false
        genJob = null
        checkJob = null
        GenerationService.stop(appContext)
        // the answer arrived while the app was not on screen: say so
        if (!appVisible && title.isNotEmpty() && !stopRequested) {
            val preview = (if (content.isNotEmpty()) content else err).replace('\n', ' ').take(160)
            Notifier.answerReady(appContext, chatId, title, preview)
        }
        refreshConnection()                  // the loaded model may have changed
    }

    /** The app was closed (or killed) while a background job was running on the PC: fetch its result now. */
    private fun resumePending() {
        val p = prefs.pendingJob() ?: return
        val server = servers.firstOrNull { it.id == p.serverId }
        val chat = store.load(p.chatId)
        if (server == null || chat == null || chat.messages.any { it.id == p.msgId }) {
            prefs.savePendingJob(null)
            return
        }
        runGeneration(p.chatId, server, null, p.msgId, p.started, true, p.jobId)
    }

    init {
        if (servers.isNotEmpty() && servers.none { it.id == activeServerId }) {
            activeServerId = servers.first().id
            prefs.activeServerId = activeServerId
        }
        local.onModelAdded = { name ->
            // the first model on a phone without a PC is selected at once
            if (gen.localModel.isEmpty() || local.store.file(gen.localModel) == null) {
                updateGen(gen.copy(localModel = name, local = gen.local || servers.isEmpty()))
            }
        }
        resumePending()
    }

    override fun onCleared() {
        local.close()
    }
}
