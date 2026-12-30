package com.camarasc.phone.app

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.PhoneIssue
import com.camarasc.contracts.VideoConfig
import com.camarasc.phone.adapters.CameraCatalog
import com.camarasc.phone.adapters.CameraRig
import com.camarasc.phone.adapters.Microphone
import com.camarasc.phone.adapters.QrReader
import com.camarasc.phone.adapters.VideoEncoder
import com.camarasc.phone.adapters.VideoPlan
import com.camarasc.phonelink.CaptureClock
import com.camarasc.phonelink.PhoneSession
import com.camarasc.phonelink.uprightRotation
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Qué debe estar encendido ahora. */
class Wanted(
    /** Ya ajustados a lo que este teléfono puede. */
    val settings: CameraSettings,
    /** Dónde dibujar en la pantalla del teléfono; nulo si la app no se ve. */
    val preview: Surface?,
    val scanning: Boolean,
    /** A quién mandarle el video y el sonido; nulo si a nadie. */
    val listener: PhoneSession?,
)

class VideoOutput(
    val frames: Int,
    val bytes: Int,
)

/**
 * Cámara, compresor, micrófono y lector de códigos. [arrange] deja encendido justo lo que hace falta.
 * Se usa siempre desde el hilo de [onLoop].
 */
class CapturePipeline(
    manager: CameraManager,
    private val catalog: CameraCatalog,
    private val onLoop: (() -> Unit) -> Unit,
    private val events: Events,
) : VideoEncoder.Listener {
    interface Events {
        fun onScanned(invitation: PairingUri)

        /** [issue] acaba de empezar o de terminar. Con el compresor fallando hay que volver a llamar a [arrange]. */
        fun onTrouble(
            issue: PhoneIssue,
            present: Boolean,
        )
    }

    private val rig = CameraRig(manager, catalog, ::onCameraTrouble)
    private var cameraId = ""
    private var deviceDegrees = 0
    private var qrReader: QrReader? = null
    private var microphone: Microphone? = null
    private var videoParameters: ByteArray? = null
    private val framesSent = AtomicInteger()
    private val bytesSent = AtomicInteger()

    @Volatile private var captureClock = CaptureClock()

    @Volatile private var encoder: VideoEncoder? = null

    /** El que falló: aunque sirva para lo que se pide, hay que cambiarlo. */
    private var broken: VideoEncoder? = null

    val isSending get() = encoder != null

    @Volatile private var listener: PhoneSession? = null

    fun arrange(wanted: Wanted) {
        listener = wanted.listener
        cameraId = wanted.settings.cameraId
        if (wanted.scanning && qrReader == null) qrReader = QrReader(events::onScanned)
        val retiredReader = qrReader.takeUnless { wanted.scanning }?.also { qrReader = null }
        val retiredEncoder = replaceEncoder(wanted.settings.takeIf { wanted.listener != null })
        rig.use(wanted.settings, listOfNotNull(wanted.preview, qrReader?.surface, encoder?.surface)) {
            retiredReader?.close()
            retiredEncoder?.close()
        }
        arrangeMicrophone(wanted = encoder != null && wanted.settings.microphone)
    }

    fun requestKeyframe() = encoder?.requestKeyframe()

    fun setBitrate(kbps: Int) = encoder?.setBitrate(kbps)

    /** El teléfono se giró: la PC endereza la imagen, y el compresor sigue igual. */
    fun turnTo(degrees: Int) {
        deviceDegrees = degrees
        describeVideo()
    }

    /** El video que salió del compresor desde la última pregunta. */
    fun takeOutput() = VideoOutput(framesSent.getAndSet(0), bytesSent.getAndSet(0))

    override fun onParameters(
        encoder: VideoEncoder,
        parameters: ByteArray,
    ) = onLoop {
        if (encoder !== this.encoder) return@onLoop
        videoParameters = parameters
        events.onTrouble(PhoneIssue.ENCODER_FAILED, present = false)
        describeVideo()
        encoder.requestKeyframe()
    }

    override fun onFrame(
        encoder: VideoEncoder,
        frame: ByteArray,
        captureUs: Long,
        keyframe: Boolean,
    ) {
        if (encoder !== this.encoder) return // Ya hay otro compresor: este cuadro confundiría a la PC.
        val sinceBootUs = SystemClock.elapsedRealtimeNanos() / NS_PER_US
        listener?.sendVideo(frame, captureClock.toPhoneClock(captureUs, PhoneSession.clockUs(), sinceBootUs), keyframe)
        framesSent.incrementAndGet()
        bytesSent.addAndGet(frame.size)
    }

    override fun onFailure(encoder: VideoEncoder) =
        onLoop {
            if (encoder !== this.encoder) return@onLoop
            broken = encoder
            events.onTrouble(PhoneIssue.ENCODER_FAILED, present = true)
        }

    private fun onCameraTrouble(issue: PhoneIssue?) =
        listOf(PhoneIssue.CAMERA_TAKEN, PhoneIssue.CAMERA_FAILED).forEach { events.onTrouble(it, present = it == issue) }

    /** Deja el compresor que piden [settings] y entrega el anterior, que la cámara todavía puede estar usando. */
    private fun replaceEncoder(settings: CameraSettings?): VideoEncoder? {
        val previous = encoder
        val healthy = previous.takeIf { it !== broken }
        if (settings != null && healthy?.plan == VideoPlan.of(settings)) {
            healthy.setBitrate(settings.effectiveBitrateKbps())
            return null
        }
        videoParameters = null
        captureClock = CaptureClock()
        broken = null
        encoder = settings?.let(::openEncoder)
        return previous
    }

    private fun openEncoder(settings: CameraSettings): VideoEncoder? {
        val plan = VideoPlan.of(settings)
        val problem =
            try {
                return VideoEncoder(plan, settings.effectiveBitrateKbps(), this)
            } catch (failure: IOException) {
                failure
            } catch (failure: IllegalStateException) {
                failure
            } catch (failure: IllegalArgumentException) {
                failure
            }
        Log.e("CamaraSC", "El compresor no abrió con $plan", problem)
        events.onTrouble(PhoneIssue.ENCODER_FAILED, present = true)
        return null
    }

    private fun arrangeMicrophone(wanted: Boolean) {
        if (wanted == (microphone != null)) return
        microphone?.close()
        microphone = null
        if (!wanted) return events.onTrouble(PhoneIssue.MICROPHONE_FAILED, present = false)
        listener?.send(Microphone.config)
        microphone =
            Microphone(
                onSamples = { samples, timeUs -> listener?.sendAudio(samples, timeUs) },
                onTrouble = { events.onTrouble(PhoneIssue.MICROPHONE_FAILED, it) },
            )
    }

    private fun describeVideo() {
        val parameters = videoParameters ?: return
        val plan = encoder?.plan ?: return
        val traits = catalog.characteristics(cameraId)
        val rotation =
            uprightRotation(
                sensorDegrees = traits.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0,
                deviceDegrees = deviceDegrees,
                facesUser = traits.get(CameraCharacteristics.LENS_FACING) == CameraMetadata.LENS_FACING_FRONT,
            )
        listener?.send(VideoConfig(plan.codec, rotation, plan.width, plan.height, parameters))
    }

    private companion object {
        const val NS_PER_US = 1_000L
    }
}
