package com.camarasc.phonelink

import com.camarasc.contracts.AudioConfig
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.PacketType
import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.Rejection
import com.camarasc.contracts.VideoConfig
import com.camarasc.contracts.putLong
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/** Dónde está la PC y cómo reconocerla. */
data class Computer(
    val host: String,
    val port: Int,
    val pin: String,
)

sealed interface SessionEnd {
    data class Rejected(
        val reason: Rejection,
    ) : SessionEnd

    /** Ahí hay una PC, pero no es la que este teléfono conoce. */
    data object Stranger : SessionEnd

    /** Se cortó, o no se pudo conectar. */
    data class Lost(
        val problem: String,
    ) : SessionEnd
}

/** Una conexión del teléfono con la PC, desde que se presenta hasta que se corta. */
class PhoneSession(
    private val computer: Computer,
    private val hello: PhoneMessage.Hello,
    private val listener: Listener,
) : Closeable {
    interface Listener {
        fun onWelcome(welcome: PhoneMessage.Welcome)

        fun onCamera(settings: CameraSettings)

        fun onKeyframeWanted()

        /** La red no alcanza, o ya se calmó. */
        fun onBitrate(kbps: Int)
    }

    private val lock = ReentrantLock()
    private val arrived = lock.newCondition()
    private val backlog = Backlog()
    private val governor = BitrateGovernor(CameraSettings().effectiveBitrateKbps())

    @Volatile private var open = true

    @Volatile private var channel: PacketChannel? = null

    val droppedFrames get() = lock.withLock { backlog.droppedFrames }

    /** Se bloquea mientras dure la conexión. */
    fun run(): SessionEnd =
        try {
            val socket = PinnedTls.connect(computer.host, computer.port, computer.pin)
            PacketChannel(socket).use { connected ->
                channel = connected
                connected.send(hello)
                when (val answer = connected.receive().message()) {
                    is PhoneMessage.Welcome -> {
                        socket.soTimeout = SILENCE_TIMEOUT_MS
                        converse(connected, answer)
                    }
                    is PhoneMessage.Rejected -> SessionEnd.Rejected(answer.reason)
                    else -> SessionEnd.Rejected(Rejection.VERSION)
                }
            }
        } catch (_: StrangerException) {
            SessionEnd.Stranger
        } catch (problem: IOException) {
            SessionEnd.Lost(problem.message ?: problem.javaClass.simpleName)
        } finally {
            close()
        }

    fun send(message: PhoneMessage) = enqueue(message.toPacket())

    fun send(config: VideoConfig) = enqueue(OutgoingPacket(PacketType.VIDEO_CONFIG, config.encode()))

    fun send(config: AudioConfig) = enqueue(OutgoingPacket(PacketType.AUDIO_CONFIG, config.encode()))

    fun sendAudio(
        samples: ByteArray,
        timeUs: Long,
    ) = enqueue(OutgoingPacket(PacketType.AUDIO_CHUNK, samples, timeUs))

    fun sendVideo(
        frame: ByteArray,
        timeUs: Long,
        keyframe: Boolean,
    ) {
        val outcome = enqueue(OutgoingPacket(PacketType.VIDEO_FRAME, frame, timeUs, keyframe))
        val changed =
            when (outcome) {
                Outcome.OVERFLOWED -> governor.onOverflow(timeUs)
                Outcome.QUEUED -> governor.onCalm(timeUs)
                Outcome.DROPPED -> false
            }
        if (changed) listener.onBitrate(governor.currentKbps)
        if (outcome == Outcome.OVERFLOWED) listener.onKeyframeWanted()
    }

    override fun close() {
        open = false
        lock.withLock { arrived.signalAll() }
        channel?.close()
    }

    private fun converse(
        connected: PacketChannel,
        welcome: PhoneMessage.Welcome,
    ): SessionEnd {
        listener.onWelcome(welcome)
        thread(name = "camarasc-envio") { sendPending(connected) }
        while (open) receiveOne(connected)
        return SessionEnd.Lost("Se cerró la conexión")
    }

    private fun receiveOne(connected: PacketChannel) {
        val packet = connected.receive()
        if (packet.header.type == PacketType.PING) return answerPing(packet.header.timeUs)
        when (val message = packet.message()) {
            is PhoneMessage.ApplyCamera -> {
                governor.retarget(message.settings.effectiveBitrateKbps())
                listener.onCamera(message.settings)
            }
            is PhoneMessage.RequestKeyframe -> listener.onKeyframeWanted()
            else -> Unit
        }
    }

    private fun answerPing(askedAtUs: Long) {
        val now = ByteArray(Long.SIZE_BYTES).also { it.putLong(0, clockUs()) }
        lock.withLock {
            backlog.addFirst(OutgoingPacket(PacketType.PONG, now, askedAtUs))
            arrived.signal()
        }
    }

    private fun enqueue(packet: OutgoingPacket): Outcome =
        lock.withLock {
            backlog.add(packet).also { arrived.signal() }
        }

    private fun sendPending(connected: PacketChannel) {
        try {
            while (open) connected.send(waitForPacket() ?: return)
        } catch (_: IOException) {
            connected.close() // Quien está leyendo se entera y termina la sesión.
        }
    }

    private fun waitForPacket(): OutgoingPacket? =
        lock.withLock {
            while (open && backlog.isEmpty) arrived.await()
            if (open) backlog.next() else null
        }

    companion object {
        private const val SILENCE_TIMEOUT_MS = 5_000
        private const val NS_PER_US = 1_000

        /** El reloj con el que el teléfono marca su video y su audio. */
        fun clockUs(): Long = System.nanoTime() / NS_PER_US
    }
}
