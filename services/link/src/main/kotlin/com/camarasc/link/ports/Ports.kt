package com.camarasc.link.ports

import com.camarasc.link.domain.KnownPhone

interface PhoneStore {
    fun load(): List<KnownPhone>

    fun save(phones: List<KnownPhone>)
}

/** A dónde va el video y el audio de los teléfonos. */
interface MediaSink {
    /** Manda un paquete completo: cabecera y contenido en [bytes], hasta [length]. Si nadie escucha, se pierde. */
    fun send(
        bytes: ByteArray,
        length: Int,
    )
}

/** Los teléfonos conectados por cable. */
interface UsbPhones {
    /** Los números de serie de los que están conectados ahora. */
    val present: Set<String>

    /** Hace que el teléfono llegue a la PC por el cable y le abre la app con [invitation]. */
    fun invite(
        serial: String,
        port: Int,
        invitation: String,
    )
}
