package dev.ronova.notus.link.local

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ronova.notus.link.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** Everything that runs on the phone itself: the model files, the text engine and speech recognition. */
class LocalAi(private val context: Context, private val scope: CoroutineScope, private val prefs: Prefs) {
    val store = ModelStore(context)
    val dictation = Dictation(scope)

    // each engine lives on its own thread: they are not thread-safe
    private val llamaThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val whisperThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    var models by mutableStateOf(store.list(false))
        private set
    var speechModels by mutableStateOf(store.speechList())
        private set
    var downloads by mutableStateOf<List<Download>>(emptyList())
        private set
    var importing by mutableStateOf<Float?>(null)
        private set
    var whisperModel by mutableStateOf(prefs.whisperModel)
        private set
    var voiceLanguage by mutableStateOf(prefs.voiceLanguage)
        private set

    /** File name of the last download that did not finish. */
    var failedDownload by mutableStateOf<String?>(null)

    /** File name of the model that is in memory right now ("" = none). */
    var loaded by mutableStateOf("")
        private set
    var loading by mutableStateOf(false)
        private set

    /** Set by the view model: a new text model appeared on the phone. */
    var onModelAdded: (String) -> Unit = {}

    private var llamaHandle = 0L           // only touched on llamaThread
    private var llamaKey = ""
    private var whisperHandle = 0L         // only touched on whisperThread
    private var whisperKey = ""
    private var polling = false

    fun refresh() {
        models = store.list(false)
        speechModels = store.speechList()
        if (speechModels.none { it.name == whisperModel }) selectSpeech(speechModels.firstOrNull()?.name ?: "")
    }

    fun selectSpeech(name: String) {
        whisperModel = name
        prefs.whisperModel = name
    }

    fun setLanguage(code: String) {
        voiceLanguage = code
        prefs.voiceLanguage = code
    }

    fun download(url: String, name: String) {
        if (downloads.any { it.name == name }) return
        val id = try {
            store.startDownload(url, name)
        } catch (e: Exception) {
            failedDownload = name
            return
        }
        prefs.saveDownloads(prefs.downloads() + (id to name))
        downloads = downloads + Download(id, name, -1f)
        watchDownloads()
    }

    fun cancelDownload(id: Long) {
        store.cancel(id)
        prefs.saveDownloads(prefs.downloads() - id)
        downloads = downloads.filterNot { it.id == id }
    }

    private fun watchDownloads() {
        if (polling) return
        polling = true
        scope.launch {
            try {
                while (prefs.downloads().isNotEmpty()) {
                    val active = prefs.downloads()
                    val now = withContext(Dispatchers.IO) { active.mapNotNull { (id, name) -> store.poll(id, name) } }
                    val current = prefs.downloads()          // a cancelled download is already gone from here
                    val finished = active.filterKeys { id -> id in current && now.none { it.id == id } }
                    val kept = current.filterKeys { it !in finished.keys }
                    prefs.saveDownloads(kept)
                    downloads = now.filter { it.id in kept.keys }
                    if (finished.isNotEmpty()) {
                        refresh()
                        finished.values.firstOrNull { store.file(it) == null }?.let { failedDownload = it }
                        finished.values.filter { store.file(it) != null }.forEach(::added)
                    }
                    delay(700)
                }
            } finally {
                polling = false
                downloads = emptyList()
            }
        }
    }

    /** A speech model the person has just added is meant to be used, so it replaces the built-in one. */
    private fun added(name: String) {
        if (isSpeechModel(name)) selectSpeech(name) else onModelAdded(name)
    }

    fun import(uri: Uri, onError: (String) -> Unit) {
        if (importing != null) return
        importing = 0f
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) { store.importFile(uri) { importing = it } }
                refresh()
                added(name)
            } catch (e: Exception) {
                onError(e.message ?: "")
            } finally {
                importing = null
            }
        }
    }

    fun delete(name: String) {
        if (name == loaded) unload()
        if (name == whisperModel) releaseSpeech()
        store.delete(name)
        refresh()
    }

    /**
     * Loads [name] if needed and lets the model answer; blocks the engine thread until it is done.
     * Returns the number of tokens, or a negative code (-1 too long, -2 engine error, -3 cannot load).
     */
    suspend fun generate(
        name: String, nCtx: Int, roles: List<String>, contents: List<String>,
        temperature: Float, topP: Float, maxTokens: Int, think: Int, sink: TokenSink,
    ): Int = withContext(llamaThread) {
        LlamaNative.init(context)
        val key = "$name|$nCtx"
        if (llamaKey != key) {
            freeLlama()
            val file = store.file(name) ?: return@withContext -3
            loading = true
            try {
                llamaHandle = LlamaNative.nativeLoad(file.absolutePath.toByteArray(), nCtx, engineThreads())
            } finally {
                loading = false
            }
            if (llamaHandle == 0L) return@withContext -3
            llamaKey = key
            loaded = name
        }
        LlamaNative.nativeGenerate(
            llamaHandle,
            roles.map { it.toByteArray() }.toTypedArray(),
            contents.map { it.toByteArray() }.toTypedArray(),
            temperature, topP, maxTokens, think, sink,
        )
    }

    private fun freeLlama() {
        if (llamaHandle != 0L) LlamaNative.nativeFree(llamaHandle)
        llamaHandle = 0L
        llamaKey = ""
        loaded = ""
    }

    fun unload() {
        scope.launch(llamaThread) { freeLlama() }
    }

    suspend fun transcribe(samples: FloatArray): String = withContext(whisperThread) {
        WhisperNative.init()
        val name = whisperModel
        if (whisperKey != name) {
            freeWhisper()
            whisperHandle = if (name == BUILT_IN_SPEECH) {
                WhisperNative.nativeLoadAsset(context.assets, store.builtInPath.toByteArray())
            } else {
                val file = store.file(name) ?: error("no speech model")
                WhisperNative.nativeLoad(file.absolutePath.toByteArray())
            }
            check(whisperHandle != 0L) { "cannot load $name" }
            whisperKey = name
        }
        val bytes = WhisperNative.nativeTranscribe(whisperHandle, samples, voiceLanguage.toByteArray(), engineThreads())
            ?: error("recognition failed")
        val text = String(bytes, Charsets.UTF_8).trim()
        // noise is sometimes written as "[BLANK_AUDIO]" or "(music)"
        if (text.matches(Regex("""^[\[(].*[\])]$"""))) "" else text
    }

    private fun freeWhisper() {
        if (whisperHandle != 0L) WhisperNative.nativeFree(whisperHandle)
        whisperHandle = 0L
        whisperKey = ""
    }

    private fun releaseSpeech() {
        scope.launch(whisperThread) { freeWhisper() }
    }

    fun close() {
        dictation.cancel()
        LlamaNative.abort(true)
        llamaThread.executor.execute { freeLlama() }
        whisperThread.executor.execute { freeWhisper() }
        llamaThread.close()                 // queued work (the two releases) still runs
        whisperThread.close()
    }

    init {
        refresh()
        if (prefs.downloads().isNotEmpty()) watchDownloads()
    }
}
