package com.camarasc.phonelink

import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.PhoneMessage
import kotlinx.serialization.Serializable

/** La PC con la que el teléfono está emparejado, o la que lo acaba de invitar. */
@Serializable
data class SavedComputer(
    val pin: String,
    val port: Int,
    /** Por dónde se le ha encontrado, lo más reciente primero. */
    val hosts: List<String>,
    val name: String = "",
    /** Clave que dio la PC. Nula mientras no se complete el emparejamiento. */
    val key: String? = null,
    /** Código de un solo uso de la invitación. */
    val code: String? = null,
) {
    /** Primero el cable: si no está conectado, falla al instante y no se pierde tiempo. */
    fun hostsToTry(): List<String> = (listOf(USB_HOST) + hosts).distinct()

    fun after(
        welcome: PhoneMessage.Welcome,
        host: String,
    ) = copy(
        name = welcome.computerName,
        key = welcome.key ?: key,
        code = null,
        hosts = (listOf(host) + welcome.addresses + hosts).filter { it != USB_HOST }.distinct().take(MAX_HOSTS),
    )

    /** La misma PC puede invitar otra vez, por ejemplo al conectar el cable: la clave que ya se tiene sigue sirviendo. */
    fun invitedAgain(invitation: PairingUri): SavedComputer {
        if (invitation.pin != pin) return from(invitation)
        return copy(port = invitation.port, code = invitation.code, hosts = (listOf(invitation.host) + hosts).distinct())
    }

    companion object {
        const val USB_HOST = "127.0.0.1"
        private const val MAX_HOSTS = 4

        fun from(invitation: PairingUri) = SavedComputer(invitation.pin, invitation.port, listOf(invitation.host), code = invitation.code)
    }
}
