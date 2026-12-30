package com.camarasc.link.app

import com.camarasc.contracts.AppState
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.Invitation
import com.camarasc.contracts.Pairing
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.Phone
import com.camarasc.contracts.Transport
import com.camarasc.link.adapters.LanAddresses
import com.camarasc.link.domain.Admission
import com.camarasc.link.domain.PairingDesk
import com.camarasc.link.domain.PhoneBook
import com.camarasc.link.ports.MediaSink
import com.camarasc.phonelink.PacketChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.Logger

/** Los teléfonos conectados, y lo que hay que decirles según el estado que reparte `control`. */
class LinkService(
    private val book: PhoneBook,
    private val desk: PairingDesk,
    private val fingerprint: String,
    private val port: Int,
    private val sink: MediaSink,
    private val log: Logger,
    private val report: (ControlMessage.LinkReport) -> Unit,
) {
    private val connections = ConcurrentHashMap<String, PhoneConnection>()
    private val sources = ConcurrentHashMap<String, Int>()
    private val nextSource = AtomicInteger(1)

    /** La última invitación con la que llegó cada teléfono. */
    private val codes = ConcurrentHashMap<String, String>()

    @Volatile private var state = AppState()

    /** Atiende a un teléfono hasta que se vaya. Si ya estaba conectado, esta conexión reemplaza a la anterior. */
    fun serve(
        accepted: Admission.Accepted,
        transport: Transport,
        channel: PacketChannel,
    ) {
        val id = accepted.phone.id
        accepted.code?.let { codes[id] = it }
        val connection = PhoneConnection(accepted.phone, sourceOf(id), transport, channel, sink, ::onPhoneChanged)
        connections.put(id, connection)?.close()
        log.info("Se conectó ${accepted.phone.name} por $transport")
        sendReport()
        connection.serve()
        connections.remove(id, connection)
        log.info("Se fue ${accepted.phone.name}")
        sendReport()
    }

    fun follow(next: AppState) {
        val previous = state
        state = next
        next.forgotten.filter(book::forget).forEach { connections.remove(it)?.close() }
        if (next.forgotten.isNotEmpty()) sendReport()
        applyCameras()
        val active = next.activePhone?.let(connections::get)
        if (next.activePhone != previous.activePhone || next.engine?.waitingKeyframe == true) active?.requestKeyframe()
    }

    /** El motor se abrió de nuevo y no recuerda nada. */
    fun introducePhones() =
        connections.values.forEach {
            it.introduceToEngine()
            it.requestKeyframe()
        }

    fun pingAll() = connections.values.forEach(PhoneConnection::ping)

    fun sendReport() = report(ControlMessage.LinkReport(phones(), pairing()))

    /** El texto que lleva a un teléfono a esta PC. */
    fun invitation(
        host: String,
        code: String,
    ) = PairingUri(host, port, fingerprint, code).toString()

    /** Un código aparte del que se ve en pantalla, para invitar a un teléfono en particular. */
    fun newCode(): String = desk.issue().code

    /** Las invitaciones de los teléfonos que están conectados ahora. */
    fun codesInUse(): Set<String> = connections.keys.mapNotNull(codes::get).toSet()

    private fun onPhoneChanged() {
        applyCameras()
        sendReport()
    }

    private fun applyCameras() {
        for ((id, connection) in connections) state.cameras[id]?.let(connection::apply)
    }

    private fun phones(): List<Phone> = book.all().map { connections[it.id]?.describe() ?: Phone(it.id, it.name, sourceOf(it.id)) }

    private fun pairing(): Pairing {
        val ticket = desk.shownTicket()
        val invitations = LanAddresses.list().map { Invitation(it.label, invitation(it.ip, ticket.code)) }
        return Pairing(ticket.expiresAtMs, invitations)
    }

    private fun sourceOf(id: String) = sources.computeIfAbsent(id) { nextSource.getAndIncrement() }
}
