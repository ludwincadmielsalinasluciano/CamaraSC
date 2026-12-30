package com.camarasc.studio.domain

import com.camarasc.contracts.AppState
import com.camarasc.contracts.CameraDescription
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.Phone
import com.camarasc.contracts.PhoneIssue
import com.camarasc.contracts.Thermal
import com.camarasc.contracts.Transport
import com.camarasc.contracts.WhiteBalance
import java.util.Locale
import kotlin.math.roundToInt

private const val US_PER_S = 1_000_000.0
private const val LONG_SHUTTER_S = 0.3
private const val FAR_M = 10
private const val CM_PER_M = 100
private const val INFINITY_DIOPTERS = 0.01f

/** Qué está pasando, en una frase. */
fun AppState?.headline(): String {
    if (this == null) return "Abriendo…"
    val phone = activeOne?.takeIf { it.connected } ?: return "Sin teléfono"
    val issue = phone.status?.issue
    return when {
        issue != null -> issue.explain(phone.name, cameras[phone.id] ?: CameraSettings())
        (engine?.fps ?: 0.0) > 0 -> "Al aire"
        else -> "Esperando video de ${phone.name}"
    }
}

private fun PhoneIssue.explain(
    phone: String,
    asked: CameraSettings,
): String =
    when (this) {
        PhoneIssue.CAMERA_TAKEN -> "Otra app está usando la cámara de $phone"
        PhoneIssue.CAMERA_FAILED -> "La cámara de $phone no responde"
        PhoneIssue.ENCODER_FAILED -> "$phone no pudo con ${asked.height}p a ${asked.fps}: elige menos"
        PhoneIssue.TOO_SLOW -> "Al aire, pero $phone no alcanza ${asked.height}p a ${asked.fps}: elige menos resolución"
        PhoneIssue.MICROPHONE_FAILED -> "Al aire, pero el micrófono de $phone no responde"
    }

fun Phone.connectionLabel(): String =
    when {
        !connected -> "Desconectado"
        transport == Transport.USB -> "Conectado por USB"
        else -> "Conectado por WiFi"
    }

/** Batería y temperatura; nada si el teléfono no lo ha dicho. */
fun Phone.healthLabel(): String {
    val health = status?.takeIf { connected } ?: return ""
    val battery = "${health.batteryPercent} %" + if (health.charging) ", cargando" else ""
    val heat =
        when (health.thermal) {
            Thermal.NORMAL -> ""
            Thermal.WARM -> " · tibio"
            Thermal.HOT -> " · muy caliente"
        }
    return battery + heat
}

fun WhiteBalance.label(): String =
    when (this) {
        WhiteBalance.AUTO -> "Automático"
        WhiteBalance.DAYLIGHT -> "Sol"
        WhiteBalance.CLOUDY -> "Nublado"
        WhiteBalance.SHADE -> "Sombra"
        WhiteBalance.FLUORESCENT -> "Fluorescente"
        WhiteBalance.INCANDESCENT -> "Foco cálido"
    }

/** Como en las cámaras: 1/60 s, y con decimales solo las exposiciones largas. */
fun shutterLabel(shutterUs: Long): String {
    val seconds = shutterUs / US_PER_S
    return if (seconds >= LONG_SHUTTER_S) "%.1f s".format(Locale.ROOT, seconds) else "1/${(1 / seconds).roundToInt()} s"
}

fun zoomLabel(zoom: Float): String = "%.1f×".format(Locale.ROOT, zoom)

fun CameraDescription.compensationLabel(steps: Int): String = "%+.1f EV".format(Locale.ROOT, steps * compensationStep)

/** De dioptrías a la distancia que se entiende: 2 dioptrías son 50 cm. */
fun focusLabel(diopters: Float): String {
    val meters = 1 / diopters.coerceAtLeast(INFINITY_DIOPTERS)
    return when {
        meters >= FAR_M -> "Lejos"
        meters >= 1 -> "%.1f m".format(Locale.ROOT, meters)
        else -> "${(meters * CM_PER_M).roundToInt()} cm"
    }
}
