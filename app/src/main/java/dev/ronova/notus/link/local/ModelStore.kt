package dev.ronova.notus.link.local

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

/** A model that can be downloaded with one tap. */
data class CatalogModel(val title: String, val file: String, val url: String, val sizeMb: Int)

object Catalog {
    private const val HF = "https://huggingface.co"
    private const val WHISPER = "$HF/ggerganov/whisper.cpp/resolve/main"

    private fun qwen(size: String, mb: Int) = CatalogModel(
        "Qwen3.5 $size", "Qwen3.5-$size-Q4_K_M.gguf",
        "$HF/unsloth/Qwen3.5-$size-GGUF/resolve/main/Qwen3.5-$size-Q4_K_M.gguf", mb,
    )

    private fun whisper(title: String, file: String, mb: Int) = CatalogModel(title, file, "$WHISPER/$file", mb)

    val llm = listOf(qwen("0.8B", 530), qwen("2B", 1300), qwen("4B", 2700))
    val speech = listOf(
        whisper("Whisper Tiny", "ggml-tiny.bin", 75),
        whisper("Whisper Base", "ggml-base.bin", 142),
        whisper("Whisper Small (q5)", "ggml-small-q5_1.bin", 181),
        whisper("Whisper Large v3 Turbo (q5)", "ggml-large-v3-turbo-q5_0.bin", 547),
    )
}

/** [builtIn] models live inside the APK and cannot be deleted. */
data class LocalModel(val name: String, val size: Long, val builtIn: Boolean = false)

/** Selection key of the speech model that comes with the app. */
const val BUILT_IN_SPEECH = "built-in"

/** [progress] is 0..1, or -1 while the size is unknown. */
data class Download(val id: Long, val name: String, val progress: Float)

fun isSpeechModel(name: String) = name.endsWith(".bin")

class ModelStore(private val context: Context) {
    private val dir: File get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }
    private val dm get() = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    val totalRam: Long by lazy {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        info.totalMem
    }

    /** File name of the speech model inside the APK, or null if the app was built without one. */
    val builtInFile: String? by lazy { context.assets.list("whisper")?.firstOrNull { it.endsWith(".bin") } }

    val builtInPath: String get() = "whisper/$builtInFile"

    private fun builtInSpeech(): LocalModel? {
        if (builtInFile == null) return null
        val size = try {
            context.assets.openFd(builtInPath).use { it.length }
        } catch (e: IOException) {
            0L
        }
        return LocalModel(BUILT_IN_SPEECH, size, builtIn = true)
    }

    fun speechList(): List<LocalModel> = listOfNotNull(builtInSpeech()) + list(true)

    fun file(name: String): File? = File(dir, name).takeIf { name.isNotEmpty() && it.isFile }

    fun list(speech: Boolean): List<LocalModel> =
        dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(if (speech) ".bin" else ".gguf") }
            .sortedBy { it.name.lowercase() }
            .map { LocalModel(it.name, it.length()) }

    fun delete(name: String) {
        File(dir, name).delete()
    }

    fun nameFromUrl(url: String): String? {
        val name = Uri.parse(url.trim()).lastPathSegment?.substringAfterLast('/') ?: return null
        val ok = url.trim().startsWith("https://") && (name.endsWith(".gguf") || name.endsWith(".bin"))
        return if (ok) name else null
    }

    /** The system downloader keeps going in the background and resumes after a lost connection. */
    fun startDownload(url: String, name: String): Long {
        File(dir, "$name.part").delete()
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationUri(Uri.fromFile(File(dir, "$name.part")))
        return dm.enqueue(request)
    }

    fun cancel(id: Long) {
        dm.remove(id)
    }

    /** Returns the progress of a download, or null when it is over (finished files get their final name). */
    fun poll(id: Long, name: String): Download? {
        var progress = -1f
        var status = DownloadManager.STATUS_FAILED
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (c.moveToFirst()) {
                status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                if (total > 0) progress = done.toFloat() / total
            }
        }
        if (status == DownloadManager.STATUS_SUCCESSFUL) {
            File(dir, "$name.part").renameTo(File(dir, name))
        }
        if (status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED) {
            dm.remove(id)
            return null
        }
        return Download(id, name, progress)
    }

    /** Copies a model the person picked into the app; the kind is told by the file header. */
    fun importFile(uri: Uri, onProgress: (Float) -> Unit): String {
        var name = "model"
        var size = 0L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0) ?: name
                size = c.getLong(1)
            }
        }
        name = name.substringAfterLast('/')
        val part = File(dir, "import.part")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException(name)
            input.use { src ->
                part.outputStream().use { out ->
                    val buf = ByteArray(1 shl 20)
                    var done = 0L
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (size > 0) onProgress(done.toFloat() / size)
                    }
                }
            }
            val magic = ByteArray(4).also { b -> part.inputStream().use { it.read(b) } }
            val ext = when (String(magic, Charsets.US_ASCII)) {
                "GGUF" -> ".gguf"
                "lmgg" -> ".bin"           // ggml file of whisper.cpp
                else -> throw IOException("not a GGUF or Whisper model")
            }
            val target = File(dir, if (name.endsWith(ext)) name else name + ext)
            if (!part.renameTo(target)) throw IOException(name)
            return target.name
        } finally {
            part.delete()
        }
    }
}
