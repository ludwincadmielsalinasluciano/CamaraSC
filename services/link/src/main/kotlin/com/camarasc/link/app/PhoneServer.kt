package com.camarasc.link.app

import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.Rejection
import com.camarasc.contracts.Transport
import com.camarasc.link.domain.Admission
import com.camarasc.link.domain.PhoneBook
import com.camarasc.phonelink.PacketChannel
import java.io.Closeable
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Semaphore
import java.util.logging.Logger
import kotlin.concurrent.thread

/** Recibe teléfonos: comprueba quién es cada uno antes de dejarlo pasar. */
class PhoneServer(
    private val server: ServerSocket,
    private val book: PhoneBook,
    private val computerName: String,
    private val addresses: () -> List<String>,
    private val log: Logger,
    /** Un teléfono sin PC avisó por el cable que tiene la app abierta. */
    private val onKnock: () -> Unit,
    /** Atiende a un teléfono aceptado hasta que se vaya. */
    private val onAccepted: (Admission.Accepted, Transport, PacketChannel) -> Unit,
) : Closeable {
    /** Quien todavía no se identifica ocupa un lugar; así nadie puede llenar la PC de conexiones. */
    private val strangers = Semaphore(MAX_STRANGERS)

    fun start() {
        thread(name = "phone-server", isDaemon = true) {
            while (!server.isClosed) acceptOne()
        }
    }

    override fun close() = server.close()

    private fun acceptOne() {
        val socket =
            try {
                server.accept()
            } catch (_: IOException) {
                return
            }
        if (!strangers.tryAcquire()) return socket.close()
        thread(name = "phone", isDaemon = true) { receive(socket) }
    }

    private fun receive(socket: Socket) {
        try {
            socket.use {
                val accepted = identify(socket) ?: return
                val transport = if (socket.inetAddress.isLoopbackAddress) Transport.USB else Transport.WIFI
                onAccepted(accepted.first, transport, accepted.second)
            }
        } catch (problem: IOException) {
            log.info("Se cortó una conexión: ${problem.message}")
        }
    }

    private fun identify(socket: Socket): Pair<Admission.Accepted, PacketChannel>? {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = HELLO_TIMEOUT_MS
            val channel = PacketChannel(socket)
            val first = channel.receive(MAX_HELLO_BYTES).message()
            if (first is PhoneMessage.Knock) return answerKnock(socket, channel)
            return when (val answer = (first as? PhoneMessage.Hello)?.let(book::admit) ?: Admission.Refused(Rejection.VERSION)) {
                is Admission.Accepted -> {
                    channel.send(PhoneMessage.Welcome(computerName, answer.newKey, addresses()))
                    socket.soTimeout = SILENCE_TIMEOUT_MS
                    answer to channel
                }
                is Admission.Refused -> {
                    log.info("Se rechazó un teléfono: ${answer.reason}")
                    channel.send(PhoneMessage.Rejected(answer.reason))
                    null
                }
            }
        } finally {
            strangers.release()
        }
    }

    /** Por WiFi no se contesta con una invitación: ahí hace falta el código QR. */
    private fun answerKnock(
        socket: Socket,
        channel: PacketChannel,
    ): Nothing? {
        channel.send(PhoneMessage.Rejected(Rejection.NOT_PAIRED))
        if (socket.inetAddress.isLoopbackAddress) onKnock()
        return null
    }

    private companion object {
        const val MAX_STRANGERS = 8
        const val MAX_HELLO_BYTES = 16 * 1024
        const val HELLO_TIMEOUT_MS = 8_000
        const val SILENCE_TIMEOUT_MS = 5_000
    }
}
