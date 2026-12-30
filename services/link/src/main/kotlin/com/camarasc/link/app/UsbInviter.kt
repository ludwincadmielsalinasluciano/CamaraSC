package com.camarasc.link.app

import com.camarasc.link.ports.UsbPhones
import com.camarasc.phonelink.SavedComputer

/** Invita a los teléfonos conectados por cable: tener el cable ya demuestra que son de confianza. */
class UsbInviter(
    private val service: LinkService,
    private val port: Int,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var phones: UsbPhones? = null

    /** Con qué código se invitó la última vez a cada uno, por número de serie. */
    private val codes = mutableMapOf<String, String>()
    private var lastInvitationMs = 0L

    fun use(phones: UsbPhones) {
        this.phones = phones
    }

    fun onPlugged(serial: String) = invite(serial)

    /**
     * Un teléfono sin PC avisó que tiene la app abierta: lo olvidaron, el usuario había dicho que no, o la app se
     * instaló con el cable ya puesto. No dice cuál es, así que se invita a todos menos a los que ya están conectados:
     * a esos, otra invitación les cortaría la imagen.
     */
    @Synchronized
    fun onKnock() {
        if (nowMs() - lastInvitationMs < QUIET_MS) return
        val connected = service.codesInUse()
        phones
            ?.present
            .orEmpty()
            .filter { codes[it] !in connected }
            .forEach(::invite)
    }

    @Synchronized
    private fun invite(serial: String) {
        val code = service.newCode()
        codes[serial] = code
        phones?.invite(serial, port, service.invitation(SavedComputer.USB_HOST, code))
        lastInvitationMs = nowMs()
    }

    private companion object {
        /** Lo que tarda una invitación en llegar al teléfono y abrir la app. */
        const val QUIET_MS = 3_000L
    }
}
