package com.camarasc.link.app

import com.camarasc.link.ports.UsbPhones

/** Al conectar un teléfono por cable, lo empareja solo: tener el cable ya demuestra que es de confianza. */
class UsbInviter(
    private val service: LinkService,
    private val port: Int,
) {
    @Volatile private var phones: UsbPhones? = null

    fun use(phones: UsbPhones) {
        this.phones = phones
    }

    fun onPlugged(serial: String) {
        phones?.invite(serial, port, service.invitation("127.0.0.1"))
    }
}
