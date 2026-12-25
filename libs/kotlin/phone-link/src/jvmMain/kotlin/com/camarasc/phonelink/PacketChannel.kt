package com.camarasc.phonelink

import com.camarasc.contracts.PacketHeader
import com.camarasc.contracts.PacketType
import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.parsePhoneMessage
import com.camarasc.contracts.toJson
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.Socket

/** Un paquete recién leído. Sus bytes se reutilizan: solo valen hasta la siguiente lectura. */
class ReceivedPacket(
    val header: PacketHeader,
    /** La cabecera y, después, el contenido. */
    val bytes: ByteArray,
) {
    val totalBytes get() = PacketHeader.BYTES + header.length

    fun payload(): ByteArray = bytes.copyOfRange(PacketHeader.BYTES, totalBytes)

    fun message(): PhoneMessage? = if (header.type == PacketType.JSON) parsePhoneMessage(payload().decodeToString()) else null
}

/** Manda y recibe paquetes del contrato por una conexión. Un hilo lee; cualquiera escribe. */
class PacketChannel(
    private val socket: Socket,
) : Closeable {
    private val input = DataInputStream(socket.getInputStream().buffered(BUFFER_BYTES))
    private val output = socket.getOutputStream()
    private var received = ByteArray(BUFFER_BYTES)
    private var sending = ByteArray(BUFFER_BYTES)

    /** Se bloquea hasta que llegue un paquete. Falla si pasa de [maxPayload] o si se corta la conexión. */
    @Throws(IOException::class)
    fun receive(maxPayload: Int = PacketHeader.MAX_PAYLOAD_BYTES): ReceivedPacket {
        input.readFully(received, 0, PacketHeader.BYTES)
        val header = PacketHeader.read(received)
        if (header == null || header.length > maxPayload) throw IOException("Paquete con un tamaño imposible")
        received = received.grownTo(PacketHeader.BYTES + header.length)
        input.readFully(received, PacketHeader.BYTES, header.length)
        return ReceivedPacket(header, received)
    }

    @Throws(IOException::class)
    fun send(packet: OutgoingPacket) =
        synchronized(output) {
            sending = sending.grownTo(PacketHeader.BYTES + packet.payload.size)
            PacketHeader(packet.type, packet.payload.size, packet.timeUs, packet.keyframe).writeTo(sending)
            packet.payload.copyInto(sending, PacketHeader.BYTES)
            output.write(sending, 0, PacketHeader.BYTES + packet.payload.size)
            output.flush()
        }

    @Throws(IOException::class)
    fun send(message: PhoneMessage) = send(message.toPacket())

    override fun close() = socket.close()

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
    }
}

fun PhoneMessage.toPacket() = OutgoingPacket(PacketType.JSON, toJson().encodeToByteArray())

private fun ByteArray.grownTo(size: Int): ByteArray = if (this.size >= size) this else copyOf(maxOf(size, this.size * 2))
