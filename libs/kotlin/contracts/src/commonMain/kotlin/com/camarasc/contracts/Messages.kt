package com.camarasc.contracts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Quién se conecta a `control`. */
@Serializable
enum class Role {
    @SerialName("engine")
    ENGINE,

    @SerialName("link")
    LINK,

    @SerialName("studio")
    STUDIO,
}

/** Mensajes entre los servicios. Contrato: contracts/control-api.md */
@Serializable
sealed interface ControlMessage {
    @Serializable
    @SerialName("hello")
    data class Hello(
        val role: Role,
        val version: Int = CONTROL_API_VERSION,
    ) : ControlMessage

    @Serializable
    @SerialName("state")
    data class State(
        val revision: Long,
        val state: AppState,
    ) : ControlMessage

    @Serializable
    @SerialName("report.link")
    data class LinkReport(
        val phones: List<Phone>,
        val pairing: Pairing? = null,
    ) : ControlMessage

    @Serializable
    @SerialName("report.engine")
    data class EngineReport(
        val engine: EngineStatus,
    ) : ControlMessage

    @Serializable
    @SerialName("view.set")
    data class SetView(
        val view: ViewSettings,
    ) : ControlMessage

    @Serializable
    @SerialName("output.set")
    data class SetOutput(
        val output: OutputSettings,
    ) : ControlMessage

    @Serializable
    @SerialName("camera.set")
    data class SetCamera(
        val phoneId: String,
        val settings: CameraSettings,
    ) : ControlMessage

    @Serializable
    @SerialName("source.select")
    data class SelectSource(
        val phoneId: String,
    ) : ControlMessage

    @Serializable
    @SerialName("phone.forget")
    data class ForgetPhone(
        val phoneId: String,
    ) : ControlMessage

    @Serializable
    @SerialName("shutdown")
    data object Shutdown : ControlMessage
}

@Serializable
enum class Rejection {
    @SerialName("code-expired")
    CODE_EXPIRED,

    @SerialName("not-paired")
    NOT_PAIRED,

    @SerialName("version")
    VERSION,
}

/** Mensajes entre el teléfono y la PC. Contrato: contracts/phone-link.md */
@Serializable
sealed interface PhoneMessage {
    @Serializable
    @SerialName("hello")
    data class Hello(
        val deviceId: String,
        val deviceName: String,
        val appVersion: String,
        val protocol: Int = PHONE_LINK_VERSION,
        /** Código de un solo uso, si es la primera vez. */
        val code: String? = null,
        /** Clave que recibió al emparejarse, si ya se conocen. */
        val key: String? = null,
    ) : PhoneMessage

    /** Un teléfono sin PC avisa por el cable que tiene la app abierta. La invitación le llega por `adb`. */
    @Serializable
    @SerialName("knock")
    data object Knock : PhoneMessage

    @Serializable
    @SerialName("welcome")
    data class Welcome(
        val computerName: String,
        /** Solo cuando se acaba de emparejar. */
        val key: String? = null,
        /** Otras direcciones de la PC, para la próxima vez: hoy puede ser por cable y mañana por WiFi. */
        val addresses: List<String> = emptyList(),
    ) : PhoneMessage

    @Serializable
    @SerialName("rejected")
    data class Rejected(
        val reason: Rejection,
    ) : PhoneMessage

    @Serializable
    @SerialName("capabilities")
    data class Describe(
        val capabilities: Capabilities,
    ) : PhoneMessage

    @Serializable
    @SerialName("camera.apply")
    data class ApplyCamera(
        val settings: CameraSettings,
    ) : PhoneMessage

    @Serializable
    @SerialName("phone.status")
    data class Status(
        val status: PhoneStatus,
    ) : PhoneMessage

    @Serializable
    @SerialName("keyframe.request")
    data object RequestKeyframe : PhoneMessage
}

const val CONTROL_API_VERSION = 1
const val PHONE_LINK_VERSION = 1

/** Donde la PC espera a los teléfonos, por cable y por WiFi. */
const val PHONE_LINK_PORT = 9960

private val contractJson =
    Json {
        classDiscriminator = "type"
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        explicitNulls = false
    }

fun ControlMessage.toJson(): String = contractJson.encodeToString(ControlMessage.serializer(), this)

fun PhoneMessage.toJson(): String = contractJson.encodeToString(PhoneMessage.serializer(), this)

/** Nulo si no se entiende: puede ser de una versión más nueva, o venir roto. */
fun parseControlMessage(json: String): ControlMessage? = parse { contractJson.decodeFromString(ControlMessage.serializer(), json) }

fun parsePhoneMessage(json: String): PhoneMessage? = parse { contractJson.decodeFromString(PhoneMessage.serializer(), json) }

private inline fun <T> parse(decode: () -> T): T? =
    try {
        decode()
    } catch (_: SerializationException) {
        null
    }
