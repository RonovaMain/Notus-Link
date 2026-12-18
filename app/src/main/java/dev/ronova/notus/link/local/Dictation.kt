package dev.ronova.notus.link.local

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class VoiceState { IDLE, RECORDING, FINISHING }

private const val RATE = 16_000
private const val FRAME = RATE / 10           // 100 ms

/**
 * Records the microphone and cuts the speech at pauses; every piece is recognised right away, so the text
 * appears while the person is still talking.
 */
class Dictation(private val scope: CoroutineScope) {
    var state by mutableStateOf(VoiceState.IDLE)
        private set
    var level by mutableStateOf(0f)
        private set
    var seconds by mutableStateOf(0)
        private set

    @Volatile private var stopFlag = false
    @Volatile private var session = 0
    @Volatile private var recordFailed = false

    fun start(
        transcribe: suspend (FloatArray) -> String,
        onText: (String) -> Unit,
        onError: (Throwable) -> Unit,
        onNothing: () -> Unit = {},
    ) {
        if (state != VoiceState.IDLE) return
        val my = ++session
        stopFlag = false
        recordFailed = false
        seconds = 0
        state = VoiceState.RECORDING
        val pieces = Channel<FloatArray>(Channel.UNLIMITED)
        scope.launch {
            var heard = false
            try {
                for (piece in pieces) {
                    if (my != session) break
                    val text = transcribe(piece)
                    if (my == session && text.isNotBlank()) {
                        heard = true
                        onText(text)
                    }
                }
                // everything was processed but nothing came out: say so instead of silently going back to idle
                if (my == session && !heard && !recordFailed) onNothing()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stopFlag = true
                if (my == session) onError(e)
            } finally {
                if (my == session) state = VoiceState.IDLE
            }
        }
        scope.launch(Dispatchers.IO) {
            try {
                record(my, pieces)
            } catch (e: Exception) {
                recordFailed = true
                onError(e)
            } finally {
                if (my == session && state == VoiceState.RECORDING) state = VoiceState.FINISHING
                pieces.close()
            }
        }
    }

    /** Stop listening; what was said is still recognised. */
    fun stop() {
        stopFlag = true
    }

    /** Stop and throw away what has not been recognised yet. */
    fun cancel() {
        stopFlag = true
        session++
        state = VoiceState.IDLE
    }

    @SuppressLint("MissingPermission")          // the screen asks for it before calling start()
    private fun record(my: Int, out: SendChannel<FloatArray>) {
        val minSize = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, max(minSize, FRAME * 8),
        )
        check(rec.state == AudioRecord.STATE_INITIALIZED) { "microphone unavailable" }
        val frame = ShortArray(FRAME)
        val preroll = ArrayDeque<FloatArray>()      // a little sound from before the voice was detected
        val piece = ArrayList<FloatArray>()
        val fallback = ArrayList<FloatArray>()      // used if the voice was too quiet to ever be detected
        var noise = 0.02f
        var loudest = 0f
        var silent = 0
        var frames = 0
        var sent = false

        fun flush() {
            if (piece.isEmpty()) return
            out.trySend(join(piece))
            piece.clear()
            sent = true
        }

        try {
            rec.startRecording()
            while (!stopFlag && my == session) {
                val n = rec.read(frame, 0, frame.size)
                if (n <= 0) break
                val f = FloatArray(n) { frame[it] / 32768f }
                var sum = 0f
                for (v in f) sum += v * v
                val rms = sqrt(sum / n)
                loudest = max(loudest, rms)
                noise = min(noise * 1.03f, max(rms, 0.002f))
                val voice = rms > max(noise * 3f, 0.01f)
                level = (rms * 12f).coerceIn(0f, 1f)
                seconds = ++frames / 10
                if (!sent && fallback.size < 300) fallback.add(f)
                if (voice) {
                    if (piece.isEmpty()) {
                        piece.addAll(preroll)
                        preroll.clear()
                    }
                    piece.add(f)
                    silent = 0
                } else if (piece.isNotEmpty()) {
                    piece.add(f)
                    silent++
                } else {
                    preroll.addLast(f)
                    if (preroll.size > 3) preroll.removeFirst()
                }
                if (silent >= 8 || piece.size >= 250) {      // 0.8 s pause, or 25 s without one
                    flush()
                    silent = 0
                }
            }
            if (my == session) {
                flush()
                if (!sent && fallback.size > 8 && loudest > 0.004f) out.trySend(join(fallback))
            }
        } finally {
            level = 0f
            rec.release()
        }
    }

    /**
     * Whisper needs at least a second of sound, so short words are padded with silence. A quiet recording is also
     * made louder first: phones record speech at very different levels and whisper recognises quiet sound badly.
     */
    private fun join(parts: List<FloatArray>): FloatArray {
        val total = parts.sumOf { it.size }
        val all = FloatArray(max(total, RATE * 11 / 10))
        var at = 0
        var peak = 0f
        for (p in parts) {
            p.copyInto(all, at)
            at += p.size
            for (v in p) peak = max(peak, kotlin.math.abs(v))
        }
        if (peak in 0.001f..0.4f) {
            val gain = min(0.7f / peak, 30f)
            for (i in 0 until total) all[i] *= gain
        }
        return all
    }
}
