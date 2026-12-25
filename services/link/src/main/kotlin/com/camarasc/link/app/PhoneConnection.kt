package com.camarasc.link.app

import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.Capabilities
import com.camarasc.contracts.PacketHeader
import com.camarasc.contracts.PacketType
import com.camarasc.contracts.Phone
import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.PhoneStatus
import com.camarasc.contracts.Transport
import com.camarasc.contracts.getLong
import com.camarasc.contracts.putLong
import com.camarasc.contracts.putShort
import com.camarasc.link.domain.ClockEstimator
import com.camarasc.link.domain.KnownPhone
import com.camarasc.link.ports.MediaSink
import com.camarasc.phonelink.OutgoingPacket
import com.camarasc.phonelink.PacketChannel
import com.camarasc.phonelink.ReceivedPacket
import java.io.Closeable
import java.io.IOException
import kotlin.math.abs

/** Un teléfono ya aceptado: pasa su video al motor y le manda lo que pide el usuario. */
class PhoneConnection(
    private val known: KnownPhone,
    private val source: Int,
    private val transport: Transport,
    private val channel: PacketChannel,
    private val sink: MediaSink,
    private val onChange: () -> Unit,
) : Closeable {
    private val clock = ClockEstimator()
    private var clockSentUs: Long? = null

    /** Lo que el motor debe saber antes de entender el video de este teléfono. */
    private val introduction = mutableMapOf<PacketType, ByteArray>()

    @Volatile private var capabilities: Capabilities? = null

    @Volatile private var status: PhoneStatus? = null

    @Volatile private var applied: CameraSettings? = null

    @Volatile private var lastKeyframeRequest = 0L

    fun describe() = Phone(known.id, known.name, source, connected = true, transport, capabilities, status)

    /** Se bloquea hasta que el teléfono se vaya. */
    fun serve() {
        try {
            while (true) handle(channel.receive())
        } catch (_: IOException) {
            // Se desconectó.
        } finally {
            close()
            sendToEngine(PacketType.SOURCE_GONE, ByteArray(0))
        }
    }

    fun apply(settings: CameraSettings) {
        if (capabilities == null || settings == applied) return
        applied = settings
        trySend(PhoneMessage.ApplyCamera(settings))
    }

    fun requestKeyframe() {
        val now = pcClockUs()
        if (now - lastKeyframeRequest < KEYFRAME_EVERY_US) return
        lastKeyframeRequest = now
        trySend(PhoneMessage.RequestKeyframe)
    }

    fun ping() = attempt { channel.send(OutgoingPacket(PacketType.PING, ByteArray(0), pcClockUs())) }

    fun introduceToEngine() = synchronized(introduction) { introduction.values.toList() }.forEach { sink.send(it, it.size) }

    override fun close() = attempt { channel.close() }

    private fun handle(packet: ReceivedPacket) {
        when (packet.header.type) {
            PacketType.VIDEO_FRAME, PacketType.AUDIO_CHUNK -> forward(packet)
            PacketType.VIDEO_CONFIG, PacketType.AUDIO_CONFIG -> {
                forward(packet)
                remember(packet.header.type!!, packet.bytes.copyOf(packet.totalBytes))
            }
            PacketType.PONG -> adjustClock(packet)
            PacketType.JSON -> handle(packet.message())
            else -> Unit
        }
    }

    private fun handle(message: PhoneMessage?) {
        when (message) {
            is PhoneMessage.Describe -> {
                capabilities = message.capabilities
                applied = null // La app se reinició: hay que repetirle los ajustes.
            }
            is PhoneMessage.Status -> status = message.status
            else -> return
        }
        onChange()
    }

    private fun forward(packet: ReceivedPacket) {
        packet.bytes.putShort(SOURCE_AT, source)
        sink.send(packet.bytes, packet.totalBytes)
    }

    private fun adjustClock(packet: ReceivedPacket) {
        if (packet.header.length < Long.SIZE_BYTES) return
        val offset = clock.add(packet.header.timeUs, packet.bytes.getLong(PacketHeader.BYTES), pcClockUs())
        if (clockSentUs?.let { abs(it - offset) < CLOCK_STEP_US } == true) return
        clockSentUs = offset
        remember(PacketType.CLOCK, sendToEngine(PacketType.CLOCK, ByteArray(Long.SIZE_BYTES).also { it.putLong(0, offset) }))
    }

    private fun sendToEngine(
        type: PacketType,
        payload: ByteArray,
    ): ByteArray {
        val bytes = ByteArray(PacketHeader.BYTES + payload.size)
        PacketHeader(type, payload.size, source = source).writeTo(bytes)
        payload.copyInto(bytes, PacketHeader.BYTES)
        sink.send(bytes, bytes.size)
        return bytes
    }

    private fun remember(
        type: PacketType,
        bytes: ByteArray,
    ) = synchronized(introduction) { introduction[type] = bytes }

    private fun trySend(message: PhoneMessage) = attempt { channel.send(message) }

    private fun attempt(action: () -> Unit) {
        try {
            action()
        } catch (_: IOException) {
            // Quien está leyendo se da cuenta y termina.
        }
    }

    companion object {
        private const val SOURCE_AT = 2
        private const val KEYFRAME_EVERY_US = 400_000L
        private const val CLOCK_STEP_US = 500L
        private const val NS_PER_US = 1_000

        /** El mismo reloj que usan el motor y OBS. */
        fun pcClockUs(): Long = System.nanoTime() / NS_PER_US
    }
}
