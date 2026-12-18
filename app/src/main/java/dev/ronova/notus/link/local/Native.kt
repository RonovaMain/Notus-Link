package dev.ronova.notus.link.local

import android.content.Context
import android.content.res.AssetManager
import java.io.File

/** Receives the answer piece by piece (raw UTF-8 bytes); return false to stop. Called from native code. */
fun interface TokenSink {
    fun onPiece(bytes: ByteArray): Boolean
}

/** llama.cpp. All calls except [nativeAbort] must come from one thread. */
object LlamaNative {
    private var ready = false

    fun init(context: Context) {
        if (ready) return
        System.loadLibrary("notus_llama")
        nativeInit(context.applicationInfo.nativeLibraryDir.toByteArray())
        ready = true
    }

    fun abort(value: Boolean) {
        if (ready) nativeAbort(value)
    }

    private external fun nativeInit(libDir: ByteArray)
    external fun nativeLoad(path: ByteArray, nCtx: Int, threads: Int): Long
    external fun nativeFree(handle: Long)
    private external fun nativeAbort(value: Boolean)
    external fun nativeGenerate(
        handle: Long, roles: Array<ByteArray>, contents: Array<ByteArray>,
        temperature: Float, topP: Float, maxTokens: Int, think: Int, sink: TokenSink,
    ): Int
}

/** whisper.cpp, in the build that matches this processor. */
object WhisperNative {
    private var ready = false

    fun init() {
        if (ready) return
        val cpu = try {
            File("/proc/cpuinfo").readText()
        } catch (e: Exception) {
            ""
        }
        val fast = "asimddp" in cpu && "asimdhp" in cpu
        System.loadLibrary(if (fast) "notus_whisper_fast" else "notus_whisper")
        ready = true
    }

    external fun nativeLoad(path: ByteArray): Long
    external fun nativeLoadAsset(assets: AssetManager, path: ByteArray): Long
    external fun nativeFree(handle: Long)
    external fun nativeTranscribe(handle: Long, samples: FloatArray, language: ByteArray, threads: Int): ByteArray?
}

fun engineThreads(): Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 6)
