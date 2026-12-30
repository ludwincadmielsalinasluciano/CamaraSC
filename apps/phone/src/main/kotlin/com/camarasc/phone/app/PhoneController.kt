package com.camarasc.phone.app

import android.content.Context
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.PhoneIssue
import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.Rejection
import com.camarasc.phone.adapters.CameraCatalog
import com.camarasc.phone.adapters.ComputerStore
import com.camarasc.phone.adapters.PhoneSensors
import com.camarasc.phone.adapters.VideoPlan
import com.camarasc.phonelink.PhoneSession
import com.camarasc.phonelink.SavedComputer
import com.camarasc.phonelink.SpeedWatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Une la cámara con la PC y lleva el estado que ve la pantalla. Los cambios pasan por un solo hilo ([onLoop]) y
 * siempre terminan en [arrange].
 */
class PhoneController(
    context: Context,
) : ComputerLink.Events,
    CapturePipeline.Events {
    private val loop = Handler(HandlerThread("telefono").apply { start() }.looper)
    private val store = ComputerStore(context)
    private val manager = context.getSystemService(CameraManager::class.java)
    private val catalog = CameraCatalog(manager)
    private val pipeline = CapturePipeline(manager, catalog, ::onLoop, this)
    private val sensors: PhoneSensors = PhoneSensors(context, ::followTurn)
    private val screen = MutableStateFlow(PhoneState())
    val state: StateFlow<PhoneState> = screen

    private var link: ComputerLink? = null

    @Volatile private var preview: Surface? = null
    private var session: PhoneSession? = null
    private var unusedTicks = 0
    private val speed = SpeedWatch()

    /** La PC ya dijo cómo quiere la cámara. */
    private var instructed = false

    /** Se llama con los permisos ya concedidos. Llamarla otra vez no hace nada. */
    fun start() {
        screen.update { it.copy(stopped = false) }
        onLoop {
            if (link != null) return@onLoop
            unusedTicks = 0
            sensors.start()
            showSaved(store.computer)
            link = ComputerLink(store, this)
            loop.postDelayed(statusTick, STATUS_EVERY_MS)
            arrange()
        }
    }

    fun stop() = onLoop(::shutDown)

    private fun shutDown() {
        link?.close()
        link = null
        loop.removeCallbacks(statusTick)
        sensors.stop()
        endSession()
        arrange()
        screen.update { it.copy(stopped = true) }
    }

    /** Dónde dibujar la imagen en la pantalla del teléfono; nulo cuando la app no se ve. */
    fun showOn(surface: Surface?) =
        onLoop {
            preview = surface
            if (surface == null) screen.update { it.copy(cableDeclined = false) }
            arrange()
        }

    /** Una invitación que el usuario escaneó, o que acaba de aceptar. */
    fun accept(invitation: PairingUri) =
        onLoop {
            val computer = store.computer?.invitedAgain(invitation) ?: SavedComputer.from(invitation)
            store.computer = computer
            showSaved(computer)
            link?.restart()
            arrange()
        }

    /**
     * Una invitación que llegó de fuera: por el cable, o de otra app de este teléfono. Si no es la PC de siempre
     * se pregunta, porque aceptarla es darle la cámara y el micrófono. Si vuelve la de siempre, la pregunta que hubiera
     * de otra ya no viene al caso.
     */
    fun offer(invitation: PairingUri) {
        val known = store.computer?.pin == invitation.pin
        screen.update { it.copy(offer = invitation.takeUnless { known }) }
        if (known) accept(invitation)
    }

    fun answerOffer(accepted: Boolean) {
        val invitation = screen.value.offer ?: return
        screen.update { it.copy(offer = null, cableDeclined = !accepted) }
        if (accepted) accept(invitation)
    }

    /** El usuario cambió de opinión: que la PC del cable lo vuelva a invitar. */
    fun askCable() =
        onLoop {
            screen.update { it.copy(cableDeclined = false) }
            link?.restart()
        }

    fun forgetComputer() =
        onLoop {
            store.computer = null
            showSaved(null)
            // Quiere otra PC: que la del cable no se le ofrezca enseguida.
            screen.update { it.copy(cableDeclined = true) }
            link?.restart()
            endSession()
            arrange()
        }

    override val media =
        object : PhoneSession.Listener {
            override fun onWelcome(welcome: PhoneMessage.Welcome) = Unit

            override fun onCamera(settings: CameraSettings) =
                onLoop {
                    instructed = true
                    val next = settings.fittedTo(catalog.capabilities)
                    if (!next.isSameVideoAs(screen.value.settings)) speed.reset()
                    screen.update { it.copy(settings = next, problem = null) }
                    arrange()
                }

            override fun onKeyframeWanted() = onLoop { pipeline.requestKeyframe() }

            override fun onBitrate(kbps: Int) = onLoop { pipeline.setBitrate(kbps) }
        }

    override fun onConnected(
        session: PhoneSession,
        computer: SavedComputer,
        byCable: Boolean,
    ) = onLoop {
        this.session = session
        screen.update { it.copy(connection = Connection.CONNECTED, computerName = computer.name, byCable = byCable, problem = null) }
        session.send(PhoneMessage.Describe(catalog.capabilities))
    }

    override fun onDisconnected() =
        onLoop {
            endSession()
            // Puede que se haya desconectado porque el usuario quiso otra PC: entonces ya no hay a quién buscar.
            showSaved(store.computer)
            screen.update { it.copy(fps = 0) }
            arrange()
        }

    override fun onRejected(reason: Rejection) =
        onLoop {
            showSaved(null)
            screen.update { it.copy(problem = explain(reason)) }
            arrange()
        }

    override fun onNotFound(metStranger: Boolean) =
        screen.update { if (it.connection == Connection.SEARCHING) it.copy(problem = STRANGER.takeIf { metStranger }) else it }

    override val wantsInvitation: Boolean
        get() = screen.value.let { preview != null && it.connection == Connection.UNPAIRED && it.offer == null && !it.cableDeclined }

    override fun onScanned(invitation: PairingUri) = accept(invitation)

    override fun onTrouble(
        issue: PhoneIssue,
        present: Boolean,
    ) {
        screen.update { it.copy(issues = if (present) it.issues + issue else it.issues - issue) }
        if (issue != PhoneIssue.ENCODER_FAILED) return
        loop.removeCallbacks(retryEncoder)
        if (present) loop.postDelayed(retryEncoder, ENCODER_RETRY_MS)
    }

    private val retryEncoder = Runnable(::arrange)

    private fun onLoop(action: () -> Unit) {
        loop.post(action)
    }

    private fun showSaved(computer: SavedComputer?) =
        screen.update {
            val connection = if (computer == null) Connection.UNPAIRED else Connection.SEARCHING
            it.copy(connection = connection, computerName = computer?.name.orEmpty(), problem = null)
        }

    private fun endSession() {
        session = null
        instructed = false
        pipeline.takeOutput()
        loop.removeCallbacks(retryEncoder)
        speed.reset()
        screen.update { it.copy(issues = it.issues - sendingIssues) }
    }

    private fun followTurn() = onLoop { pipeline.turnTo(sensors.orientation) }

    private fun arrange() {
        val now = screen.value
        pipeline.arrange(
            Wanted(
                settings = now.settings.fittedTo(catalog.capabilities),
                preview = preview,
                scanning = now.connection == Connection.UNPAIRED && preview != null,
                listener = session.takeIf { instructed && link != null },
            ),
        )
    }

    private val statusTick =
        object : Runnable {
            override fun run() {
                if (stopIfUnused()) return
                sendStatus()
                loop.postDelayed(this, STATUS_EVERY_MS)
            }
        }

    /** Sin PC y sin nadie mirando la pantalla, seguir encendido solo gasta batería. */
    private fun stopIfUnused(): Boolean {
        unusedTicks = if (session == null && preview == null) unusedTicks + 1 else 0
        if (unusedTicks < UNUSED_LIMIT_TICKS) return false
        shutDown()
        return true
    }

    private fun sendStatus() {
        val connected = session ?: return
        val output = pipeline.takeOutput()
        screen.update { it.copy(fps = output.frames) }
        watchSpeed(output.frames)
        // Se informa cada segundo: los bits que salieron son ya los bits por segundo.
        val kbps = output.bytes * Byte.SIZE_BITS / BITS_PER_KILOBIT
        val status =
            sensors.status().copy(
                fps = output.frames.toFloat(),
                bitrateKbps = kbps,
                droppedFrames = connected.droppedFrames,
                issue = screen.value.issue,
            )
        connected.send(PhoneMessage.Status(status))
    }

    /** Con la cámara o el compresor detenidos no hay velocidad que medir. */
    private fun watchSpeed(fps: Int) {
        val measurable = pipeline.isSending && fps > 0
        if (!measurable) speed.reset()
        onTrouble(PhoneIssue.TOO_SLOW, present = measurable && speed.isSlow(fps, screen.value.settings.fps))
    }

    /** Si no lo es, lo rápido o lento que iba el anterior ya no dice nada. */
    private fun CameraSettings.isSameVideoAs(other: CameraSettings) =
        cameraId == other.cameraId && VideoPlan.of(this) == VideoPlan.of(other)

    private fun explain(reason: Rejection) =
        when (reason) {
            Rejection.CODE_EXPIRED -> "Ese código ya no sirve. Escanea el que se ve ahora en la PC."
            Rejection.NOT_PAIRED -> "La PC ya no reconoce este teléfono. Escanea su código otra vez."
            Rejection.VERSION -> "La app y el programa de la PC son de versiones distintas. Actualiza los dos."
        }

    private companion object {
        const val STATUS_EVERY_MS = 1_000L
        const val UNUSED_LIMIT_TICKS = 120
        const val BITS_PER_KILOBIT = 1_000
        const val ENCODER_RETRY_MS = 2_000L
        const val STRANGER =
            "Contesta una PC, pero no es la que este teléfono recuerda. Si es la tuya, toca «Usar otra PC» y conéctala otra vez."

        /** Lo que solo puede fallar mientras se le manda video a la PC. */
        val sendingIssues = setOf(PhoneIssue.ENCODER_FAILED, PhoneIssue.TOO_SLOW, PhoneIssue.MICROPHONE_FAILED)
    }
}
