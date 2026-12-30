package com.camarasc.phonelink

import com.camarasc.contracts.PhoneMessage
import java.io.IOException

/**
 * Un teléfono sin PC toca a la puerta por el cable, para que la PC lo invite. Todavía no sabe con quién habla: por eso
 * no dice nada de sí mismo y no acepta nada por aquí. La invitación llega aparte, por `adb`, y el usuario decide.
 */
object CableBell {
    /** Falso si del otro lado del cable no hay nadie. */
    fun ring(port: Int): Boolean =
        try {
            PacketChannel(PinnedTls.connectToAnyone(SavedComputer.USB_HOST, port)).use {
                it.send(PhoneMessage.Knock)
                it.receive()
            }
            true
        } catch (_: IOException) {
            false
        }
}
