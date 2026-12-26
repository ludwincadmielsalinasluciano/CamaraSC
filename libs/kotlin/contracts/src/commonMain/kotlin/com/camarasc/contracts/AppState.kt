package com.camarasc.contracts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Fit {
    /** Llena la salida y recorta lo que sobra. */
    @SerialName("fill")
    FILL,

    /** Muestra todo y deja fondo negro. */
    @SerialName("contain")
    CONTAIN,
}

@Serializable
enum class Transport {
    @SerialName("usb")
    USB,

    @SerialName("wifi")
    WIFI,
}

@Serializable
enum class Thermal {
    @SerialName("normal")
    NORMAL,

    @SerialName("warm")
    WARM,

    @SerialName("hot")
    HOT,
}

@Serializable
data class OutputSettings(
    val width: Int = 1920,
    val height: Int = 1080,
)

/** Cómo se acomoda la imagen antes de salir. */
@Serializable
data class ViewSettings(
    val mirror: Boolean = false,
    val rotation: Int = 0,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    /** De fábrica se ve la toma completa: con el teléfono de pie, llenar una salida horizontal deja solo un tercio. */
    val fit: Fit = Fit.CONTAIN,
)

@Serializable
data class PhoneStatus(
    val batteryPercent: Int = 0,
    val charging: Boolean = false,
    val thermal: Thermal = Thermal.NORMAL,
    val fps: Float = 0f,
    val bitrateKbps: Int = 0,
    val droppedFrames: Int = 0,
)

@Serializable
data class Phone(
    val id: String,
    val name: String,
    /** Número con el que `link` marca su video. */
    val source: Int,
    val connected: Boolean = false,
    val transport: Transport? = null,
    val capabilities: Capabilities? = null,
    val status: PhoneStatus? = null,
)

/** Un camino por el que un teléfono nuevo puede llegar: el texto del código QR. */
@Serializable
data class Invitation(
    val label: String,
    val uri: String,
)

@Serializable
data class Pairing(
    val expiresAtMs: Long,
    val invitations: List<Invitation> = emptyList(),
)

@Serializable
data class EngineStatus(
    val fps: Double = 0.0,
    val workMs: Double = 0.0,
    val latencyMs: Double = 0.0,
    val dropped: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val decoder: String = "",
    val waitingKeyframe: Boolean = false,
    val obsInUse: Boolean = false,
    val virtualCameraInUse: Boolean = false,
)

@Serializable
data class ServiceStatus(
    val name: String,
    val running: Boolean,
    val restarts: Int = 0,
)

/** El estado completo que `control` reparte cada vez que algo cambia. */
@Serializable
data class AppState(
    val closing: Boolean = false,
    val output: OutputSettings = OutputSettings(),
    val view: ViewSettings = ViewSettings(),
    /** El teléfono que sale al aire. */
    val activePhone: String? = null,
    val phones: List<Phone> = emptyList(),
    /** Lo que el usuario pidió a cada cámara, por teléfono. */
    val cameras: Map<String, CameraSettings> = emptyMap(),
    /** Teléfonos que `link` debe olvidar. */
    val forgotten: Set<String> = emptySet(),
    val pairing: Pairing? = null,
    val engine: EngineStatus? = null,
    val services: List<ServiceStatus> = emptyList(),
) {
    val activeOne: Phone? get() = phones.find { it.id == activePhone }
}
