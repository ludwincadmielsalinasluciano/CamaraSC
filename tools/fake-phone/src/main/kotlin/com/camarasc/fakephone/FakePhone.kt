package com.camarasc.fakephone

import com.camarasc.contracts.CameraDescription
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.Capabilities
import com.camarasc.contracts.CaptureSize
import com.camarasc.contracts.Facing
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.PhoneStatus
import com.camarasc.contracts.VideoCodec
import com.camarasc.contracts.WhiteBalance
import com.camarasc.phonelink.Computer
import com.camarasc.phonelink.PhoneSession
import com.camarasc.phonelink.SavedComputer
import com.camarasc.phonelink.SessionEnd
import kotlin.concurrent.thread

/** Un teléfono de mentira: usa la misma conexión que la app de Android, con video y tono generados aquí. */
class FakePhone(
    invitation: PairingUri,
    private val name: String = "Teléfono simulado",
) : AutoCloseable {
    /** La PC emparejada, con la clave que haya dado. */
    @Volatile var computer = SavedComputer.from(invitation)
        private set

    /** Lo último que la PC pidió a la cámara. Nulo si no hay conexión. */
    @Volatile var camera: CameraSettings? = null
        private set

    @Volatile var lastEnd: SessionEnd? = null
        private set

    @Volatile private var open = true

    @Volatile private var session: PhoneSession? = null
    private val video = VideoStream()
    private val tone = ToneStream()
    private val events =
        object : PhoneSession.Listener {
            override fun onWelcome(welcome: PhoneMessage.Welcome) {
                computer = computer.after(welcome, SavedComputer.USB_HOST)
                session?.send(PhoneMessage.Describe(capabilities))
                session?.send(PhoneMessage.Status(PhoneStatus(batteryPercent = 82, charging = true)))
            }

            override fun onCamera(settings: CameraSettings) {
                camera = settings.fittedTo(capabilities)
            }

            override fun onKeyframeWanted() = video.requestKeyframe()

            override fun onBitrate(kbps: Int) = Unit
        }

    // Al final: estos hilos usan todo lo de arriba en cuanto arrancan.
    private val workers =
        listOf(
            thread(name = "conexion") { keepConnected() },
            thread(name = "video") { stream { current, settings -> settings.framePeriodUs().also { video.sendNext(current, settings) } } },
            thread(name = "audio") { stream { current, _ -> ToneStream.PERIOD_US.also { tone.sendNext(current) } } },
        )

    override fun close() {
        open = false
        session?.close()
        workers.forEach(Thread::join)
    }

    private fun keepConnected() {
        while (open) {
            val hello = PhoneMessage.Hello("simulado", name, "0.0.0", code = computer.code, key = computer.key)
            // Todo pasa dentro de esta PC: así Windows no pregunta por el firewall.
            val current = PhoneSession(Computer(SavedComputer.USB_HOST, computer.port, computer.pin), hello, events)
            session = current
            lastEnd = current.run()
            camera = null
            Thread.sleep(RETRY_MS)
        }
    }

    /** Repite [send] mientras la PC esté pidiendo imagen. Devuelve cuánto esperar hasta la siguiente. */
    private fun stream(send: (PhoneSession, CameraSettings) -> Long) {
        val metronome = Metronome()
        while (open) {
            val current = session
            val settings = camera
            metronome.await(if (current == null || settings == null) IDLE_US else send(current, settings))
        }
    }

    private companion object {
        const val RETRY_MS = 500L
        const val IDLE_US = 20_000L
        val sizes = listOf(CaptureSize(3840, 2160, 60), CaptureSize(1920, 1080, 60), CaptureSize(1280, 720, 60))
        val back =
            CameraDescription(
                id = "0",
                name = "Trasera",
                sizes = sizes,
                maxZoom = 8f,
                maxFocusDistance = 10f,
                minIso = 50,
                maxIso = 3200,
                minShutterUs = 100,
                maxShutterUs = 100_000,
                minCompensation = -20,
                maxCompensation = 20,
                compensationStep = 0.1f,
                whiteBalances = WhiteBalance.entries,
                torch = true,
                stabilization = true,
            )
        val front =
            back.copy(id = "1", name = "Frontal", facing = Facing.FRONT, sizes = sizes.drop(1), maxZoom = 1f, torch = false)
        val capabilities = Capabilities(listOf(back, front), VideoCodec.entries, microphone = true)
    }
}
