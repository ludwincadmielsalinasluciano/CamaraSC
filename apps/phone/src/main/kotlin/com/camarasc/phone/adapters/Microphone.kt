package com.camarasc.phone.adapters

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.util.Log
import com.camarasc.contracts.AudioConfig
import java.io.Closeable
import kotlin.concurrent.thread

/** El micrófono del teléfono, en trozos de 10 ms con la hora en que se oyeron. */
class Microphone(
    private val onSamples: (samples: ByteArray, timeUs: Long) -> Unit,
    /** Verdadero si dejó de oír, falso cuando vuelve. Mientras tanto se sigue intentando. */
    private val onTrouble: (Boolean) -> Unit,
) : Closeable {
    @Volatile private var open = true
    private val worker = thread(name = "microfono", priority = Thread.MAX_PRIORITY) { keepRecording() }

    override fun close() {
        open = false
        worker.interrupt()
        worker.join(CLOSE_TIMEOUT_MS)
    }

    private fun keepRecording() {
        try {
            while (open) {
                record()
                if (!open) return
                onTrouble(true)
                Thread.sleep(RETRY_MS)
            }
        } catch (_: InterruptedException) {
            // Se está cerrando.
        }
    }

    // Quien lo abre ya comprobó el permiso.
    @SuppressLint("MissingPermission")
    private fun record() {
        val smallest = AudioRecord.getMinBufferSize(config.sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder =
            AudioRecord(
                MediaRecorder.AudioSource.CAMCORDER,
                config.sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(smallest, CHUNK_BYTES * SPARE_CHUNKS),
            )
        try {
            if (recorder.state == AudioRecord.STATE_INITIALIZED) listen(recorder)
        } catch (problem: IllegalStateException) {
            Log.w("CamaraSC", "El micrófono no se dejó usar", problem)
        } finally {
            recorder.release()
        }
    }

    private fun listen(recorder: AudioRecord) {
        recorder.startRecording()
        val clock = AudioTimestamp()
        var framesRead = 0L
        while (open) {
            val chunk = ByteArray(CHUNK_BYTES)
            if (recorder.read(chunk, 0, chunk.size) != chunk.size) break
            if (framesRead == 0L) onTrouble(false)
            onSamples(chunk, timeOf(framesRead, recorder, clock))
            framesRead += CHUNK_FRAMES
        }
        recorder.stop()
    }

    /** A qué hora se oyó la muestra número [frame]. */
    private fun timeOf(
        frame: Long,
        recorder: AudioRecord,
        clock: AudioTimestamp,
    ): Long {
        if (recorder.getTimestamp(clock, AudioTimestamp.TIMEBASE_MONOTONIC) != AudioRecord.SUCCESS) {
            return System.nanoTime() / NS_PER_US - CHUNK_US
        }
        return clock.nanoTime / NS_PER_US + (frame - clock.framePosition) * US_PER_S / config.sampleRate
    }

    companion object {
        val config = AudioConfig(sampleRate = 48_000, channels = 1)
        private const val CHUNK_FRAMES = 480
        private const val CHUNK_BYTES = CHUNK_FRAMES * Short.SIZE_BYTES
        private const val CHUNK_US = 10_000L
        private const val SPARE_CHUNKS = 8
        private const val US_PER_S = 1_000_000L
        private const val NS_PER_US = 1_000L
        private const val CLOSE_TIMEOUT_MS = 500L
        private const val RETRY_MS = 1_000L
    }
}
