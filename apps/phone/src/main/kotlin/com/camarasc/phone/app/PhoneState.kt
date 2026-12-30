package com.camarasc.phone.app

import android.util.Size
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.PhoneIssue

enum class Connection {
    /** Todavía no conoce ninguna PC: busca un código QR. */
    UNPAIRED,
    SEARCHING,
    CONNECTED,
}

/** Todo lo que la pantalla necesita saber. */
data class PhoneState(
    val connection: Connection = Connection.UNPAIRED,
    val computerName: String = "",
    val byCable: Boolean = false,
    val settings: CameraSettings = CameraSettings(),
    val fps: Int = 0,
    /** Por qué la PC no lo dejó entrar, en palabras para el usuario. */
    val problem: String? = null,
    /** Lo que ahora mismo no funciona de la cámara, el video o el micrófono. */
    val issues: Set<PhoneIssue> = emptySet(),
    /** Una PC desconocida que pide usar esta cámara. La respuesta es del usuario. */
    val offer: PairingUri? = null,
    /** El usuario no quiso la PC del cable. No se le vuelve a preguntar hasta que lo pida o regrese a la app. */
    val cableDeclined: Boolean = false,
    /** El usuario la detuvo, o llevaba rato sin hacer falta. */
    val stopped: Boolean = false,
) {
    /** Lo más grave de lo que pasa: los motivos están en ese orden. */
    val issue: PhoneIssue? get() = issues.minOrNull()

    /** Tamaño de la imagen en la pantalla. Android solo garantiza hasta 1080p junto con la que se comprime. */
    val previewSize: Size
        get() = minOf(Size(settings.width, settings.height), largestPreview, compareBy { it.height })

    private companion object {
        val largestPreview = Size(1920, 1080)
    }
}
