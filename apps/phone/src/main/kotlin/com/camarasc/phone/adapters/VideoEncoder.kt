package com.camarasc.phone.adapters

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.VideoCodec
import java.io.Closeable
import java.nio.ByteBuffer

/** Qué video se comprime. Si cambia, hace falta un compresor nuevo. */
data class VideoPlan(
    val codec: VideoCodec,
    val width: Int,
    val height: Int,
    val fps: Int,
) {
    companion object {
        fun of(settings: CameraSettings) = VideoPlan(settings.codec, settings.width, settings.height, settings.fps)
    }
}

/** El compresor de video del teléfono. La cámara dibuja en [surface] y los cuadros salen por [listener]. */
class VideoEncoder(
    val plan: VideoPlan,
    bitrateKbps: Int,
    private val listener: Listener,
) : Closeable {
    interface Listener {
        /** Lo que hace falta para empezar a descomprimir. Siempre llega antes que el primer cuadro. */
        fun onParameters(
            encoder: VideoEncoder,
            parameters: ByteArray,
        )

        fun onFrame(
            encoder: VideoEncoder,
            frame: ByteArray,
            captureUs: Long,
            keyframe: Boolean,
        )

        /** Falló y ya no dará más cuadros: hace falta otro. */
        fun onFailure(encoder: VideoEncoder)
    }

    private val codec = MediaCodec.createEncoderByType(plan.codec.mimeType)
    private val thread = HandlerThread("compresor").apply { start() }
    val surface: Surface = start(bitrateKbps)

    fun setBitrate(kbps: Int) = tune(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, kbps * BITS_PER_KILOBIT)

    fun requestKeyframe() = tune(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)

    override fun close() {
        try {
            codec.stop()
        } catch (problem: IllegalStateException) {
            Log.w(TAG, "El compresor ya estaba detenido", problem)
        }
        codec.release()
        surface.release()
        thread.quitSafely()
    }

    /** Si no arranca, no deja nada abierto: puede que se intente muchas veces. */
    private fun start(bitrateKbps: Int): Surface {
        var started = false
        try {
            configure(bitrateKbps)
            val input = codec.createInputSurface()
            codec.start()
            started = true
            return input
        } finally {
            if (!started) {
                codec.release()
                thread.quitSafely()
            }
        }
    }

    private fun tune(
        key: String,
        value: Int,
    ) {
        try {
            codec.setParameters(Bundle().apply { putInt(key, value) })
        } catch (problem: IllegalStateException) {
            Log.w(TAG, "El compresor no aceptó $key", problem)
        }
    }

    /** La velocidad de más es solo una petición, pero algún chip puede negarse a ella: entonces va la justa. */
    private fun configure(bitrateKbps: Int) =
        try {
            configure(bitrateKbps, FAST_RATE)
        } catch (problem: IllegalStateException) {
            configureCalmly(bitrateKbps, problem)
        } catch (problem: IllegalArgumentException) {
            configureCalmly(bitrateKbps, problem)
        }

    private fun configureCalmly(
        bitrateKbps: Int,
        problem: RuntimeException,
    ) {
        Log.w(TAG, "El compresor no aceptó ir más rápido", problem)
        codec.reset()
        configure(bitrateKbps, plan.fps)
    }

    private fun configure(
        bitrateKbps: Int,
        rate: Int,
    ) {
        codec.setCallback(Output(), Handler(thread.looper))
        codec.configure(format(bitrateKbps, rate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    }

    /**
     * Con el ritmo justo el chip trabaja despacio para ahorrar y cada cuadro espera de más. En el Galaxy A34, pedirle
     * [rate] más alto quitó 19 ms en 1080p. En 4K HEVC era peor: daba 20 cuadros con 0.9 s de retraso, y así da los 30.
     */
    private fun format(
        bitrateKbps: Int,
        rate: Int,
    ) = MediaFormat.createVideoFormat(plan.codec.mimeType, plan.width, plan.height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, bitrateKbps * BITS_PER_KILOBIT)
        if (wantsSteadyBitrate()) setInteger(MediaFormat.KEY_BITRATE_MODE, BITRATE_MODE_CBR)
        setInteger(MediaFormat.KEY_FRAME_RATE, plan.fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, KEYFRAME_EVERY_S)
        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        setInteger(MediaFormat.KEY_PRIORITY, 0) // Tiempo real.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        setInteger(MediaFormat.KEY_LATENCY, 1)
        setInteger(MediaFormat.KEY_OPERATING_RATE, maxOf(plan.fps, rate))
    }

    /**
     * Un caudal parejo evita atascos en el WiFi, pero no todos los chips lo ofrecen en todos los formatos. En 4K cuesta
     * demasiado trabajo: en el Galaxy A34 suma entre 45 y 80 ms.
     */
    private fun wantsSteadyBitrate() =
        plan.height <= LARGEST_STEADY_HEIGHT &&
            codec.codecInfo
                .getCapabilitiesForType(plan.codec.mimeType)
                .encoderCapabilities
                ?.isBitrateModeSupported(BITRATE_MODE_CBR) == true

    private inner class Output : MediaCodec.Callback() {
        override fun onOutputBufferAvailable(
            codec: MediaCodec,
            index: Int,
            info: MediaCodec.BufferInfo,
        ) {
            try {
                codec.getOutputBuffer(index)?.let { deliver(it.bytes(info), info) }
                codec.releaseOutputBuffer(index, false)
            } catch (problem: IllegalStateException) {
                Log.w(TAG, "El compresor se cerró a medio cuadro", problem)
            }
        }

        private fun deliver(
            bytes: ByteArray,
            info: MediaCodec.BufferInfo,
        ) {
            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) return listener.onParameters(this@VideoEncoder, bytes)
            if (bytes.isEmpty()) return
            listener.onFrame(this@VideoEncoder, bytes, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0)
        }

        override fun onError(
            codec: MediaCodec,
            problem: MediaCodec.CodecException,
        ) {
            Log.e(TAG, "Falló el compresor", problem)
            listener.onFailure(this@VideoEncoder)
        }

        override fun onInputBufferAvailable(
            codec: MediaCodec,
            index: Int,
        ) = Unit

        override fun onOutputFormatChanged(
            codec: MediaCodec,
            format: MediaFormat,
        ) = Unit
    }

    private fun ByteBuffer.bytes(info: MediaCodec.BufferInfo): ByteArray {
        position(info.offset)
        return ByteArray(info.size).also(::get)
    }

    private companion object {
        const val TAG = "CamaraSC"
        const val KEYFRAME_EVERY_S = 2
        const val FAST_RATE = 240
        const val LARGEST_STEADY_HEIGHT = 1440
        const val BITS_PER_KILOBIT = 1_000
    }
}
