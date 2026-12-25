package com.camarasc.fakephone

import com.camarasc.contracts.AudioConfig
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.VideoConfig
import com.camarasc.contracts.putShort
import com.camarasc.phonelink.PhoneSession
import java.util.concurrent.locks.LockSupport
import kotlin.math.PI
import kotlin.math.sin

private const val US_PER_S = 1_000_000L
private const val NS_PER_US = 1_000L

/** Marca el paso: cada vuelta dura lo justo aunque la anterior se haya tardado un poco más. */
internal class Metronome {
    private var due = PhoneSession.clockUs()

    fun await(periodUs: Long) {
        val now = PhoneSession.clockUs()
        due = maxOf(due + periodUs, now - periodUs)
        if (due > now) LockSupport.parkNanos((due - now) * NS_PER_US)
    }
}

/** El video de la cámara simulada, repetido sin fin. */
internal class VideoStream {
    private var clip: Clip? = null
    private var listener: PhoneSession? = null
    private var position = 0

    @Volatile private var keyframeWanted = false

    /** El clip empieza en un cuadro completo: basta con volver al principio. */
    fun requestKeyframe() {
        keyframeWanted = true
    }

    fun sendNext(
        session: PhoneSession,
        settings: CameraSettings,
    ) {
        val current = clip?.takeIf { it.fits(settings) } ?: Clip.record(settings).also { clip = it }
        if (session !== listener || keyframeWanted) position = 0
        if (position == 0) session.send(VideoConfig(settings.codec, 0, settings.width, settings.height, current.parameters))
        listener = session
        keyframeWanted = false
        val frame = current.frames[position]
        session.sendVideo(frame.bytes, PhoneSession.clockUs(), frame.keyframe)
        position = (position + 1) % current.frames.size
    }
}

/** Un tono de La (440 Hz) en lugar del micrófono. */
internal class ToneStream {
    private var sample = 0L
    private var listener: PhoneSession? = null

    fun sendNext(session: PhoneSession) {
        if (session !== listener) session.send(AudioConfig(SAMPLE_RATE, channels = 1))
        listener = session
        val chunk = ByteArray(CHUNK_SAMPLES * Short.SIZE_BYTES)
        repeat(CHUNK_SAMPLES) { i ->
            val wave = sin(2 * PI * TONE_HZ * sample++ / SAMPLE_RATE)
            chunk.putShort(i * Short.SIZE_BYTES, (wave * LOUDNESS).toInt())
        }
        session.sendAudio(chunk, PhoneSession.clockUs() - PERIOD_US)
    }

    companion object {
        private const val SAMPLE_RATE = 48_000
        private const val CHUNK_SAMPLES = 480
        private const val TONE_HZ = 440
        private const val LOUDNESS = 8_000
        const val PERIOD_US = CHUNK_SAMPLES * US_PER_S / SAMPLE_RATE
    }
}

internal fun CameraSettings.framePeriodUs() = US_PER_S / fps
