package com.camarasc.control.domain

import com.camarasc.contracts.AppState
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.EngineStatus
import com.camarasc.contracts.OutputSettings
import com.camarasc.contracts.Pairing
import com.camarasc.contracts.Phone
import com.camarasc.contracts.ServiceStatus
import com.camarasc.contracts.ViewSettings
import kotlinx.serialization.Serializable

/** Lo que eligió el usuario. Es lo único que se guarda en disco. */
@Serializable
data class UserChoices(
    val output: OutputSettings = OutputSettings(),
    val view: ViewSettings = ViewSettings(),
    /** Tal como lo pidió, aunque el teléfono de hoy no llegue a tanto. */
    val cameras: Map<String, CameraSettings> = emptyMap(),
    val phone: String? = null,
)

/** Todo lo que sabe `control`: lo elegido por el usuario y lo que informan los servicios. */
data class ControlState(
    val choices: UserChoices = UserChoices(),
    val phones: List<Phone> = emptyList(),
    val pairing: Pairing? = null,
    val engine: EngineStatus? = null,
    val services: List<ServiceStatus> = emptyList(),
    val forgotten: Set<String> = emptySet(),
    val closing: Boolean = false,
) {
    fun toAppState() =
        AppState(
            closing = closing,
            output = choices.output,
            view = choices.view,
            activePhone = activePhone(),
            phones = phones,
            cameras = phones.associate { it.id to cameraOf(it) },
            forgotten = forgotten,
            pairing = pairing,
            engine = engine,
            services = services,
        )

    /** El elegido. Si no está conectado, el primero que sí lo esté, para que siempre salga algo. */
    private fun activePhone(): String? {
        val chosen = phones.find { it.id == choices.phone }
        if (chosen?.connected == true) return chosen.id
        return (phones.find { it.connected } ?: chosen)?.id
    }

    private fun cameraOf(phone: Phone): CameraSettings {
        val asked = choices.cameras[phone.id] ?: CameraSettings()
        return phone.capabilities?.let(asked::fittedTo) ?: asked
    }
}
