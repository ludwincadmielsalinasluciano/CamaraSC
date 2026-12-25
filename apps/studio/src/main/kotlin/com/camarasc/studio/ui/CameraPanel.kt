package com.camarasc.studio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.camarasc.contracts.CameraDescription
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.Capabilities
import com.camarasc.contracts.VideoCodec
import com.camarasc.studio.domain.compensationLabel
import com.camarasc.studio.domain.focusLabel
import com.camarasc.studio.domain.label
import com.camarasc.studio.domain.shutterLabel
import com.camarasc.studio.domain.zoomLabel
import com.camarasc.ui.Panel
import com.camarasc.ui.Picker
import com.camarasc.ui.SwitchRow
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val usualFps = listOf(24, 25, 30, 50, 60)

/** Los controles de la cámara del teléfono. Solo aparecen los que ese teléfono tiene. */
@Composable
fun CameraPanel(
    capabilities: Capabilities,
    settings: CameraSettings,
    onChange: (CameraSettings) -> Unit,
) {
    val camera = capabilities.cameras.find { it.id == settings.cameraId } ?: return
    Panel(Modifier.fillMaxWidth(), title = "Cámara") {
        Picker("Lente", capabilities.cameras, camera, CameraDescription::name) { onChange(settings.copy(cameraId = it.id)) }
        VideoRow(capabilities, camera, settings, onChange)
        if (camera.maxZoom > camera.minZoom) {
            Adjustment("Acercamiento", settings.zoom, camera.minZoom..camera.maxZoom, ::zoomLabel) { onChange(settings.copy(zoom = it)) }
        }
        if (camera.torch) SwitchRow("Luz", settings.torch) { onChange(settings.copy(torch = it)) }
        if (camera.stabilization) SwitchRow("Estabilizar", settings.stabilization) { onChange(settings.copy(stabilization = it)) }
        if (capabilities.microphone) {
            SwitchRow("Micrófono del teléfono", settings.microphone) { onChange(settings.copy(microphone = it)) }
        }
    }
    Panel(Modifier.fillMaxWidth(), title = "Imagen") {
        Exposure(camera, settings, onChange)
        Focus(camera, settings, onChange)
        Picker(
            "Balance de blancos",
            camera.whiteBalances,
            settings.whiteBalance,
            { it.label() },
        ) { onChange(settings.copy(whiteBalance = it)) }
    }
}

@Composable
private fun VideoRow(
    capabilities: Capabilities,
    camera: CameraDescription,
    settings: CameraSettings,
    onChange: (CameraSettings) -> Unit,
) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    val size = camera.sizes.find { it.height == settings.height }
    val speeds = usualFps.filter { it <= (size?.maxFps ?: 0) }
    Picker("Resolución", camera.sizes, size, { "${it.height}p" }, Modifier.weight(1f)) {
        onChange(settings.copy(width = it.width, height = it.height))
    }
    Picker("Cuadros/s", speeds, settings.fps, { "$it" }, Modifier.weight(1f)) { onChange(settings.copy(fps = it)) }
    if (capabilities.codecs.size > 1) {
        Picker("Formato", capabilities.codecs, settings.codec, { if (it == VideoCodec.HEVC) "HEVC" else "H.264" }, Modifier.weight(1f)) {
            onChange(settings.copy(codec = it))
        }
    }
}

@Composable
private fun Exposure(
    camera: CameraDescription,
    settings: CameraSettings,
    onChange: (CameraSettings) -> Unit,
) {
    if (camera.hasManualExposure) {
        SwitchRow("Exposición automática", settings.autoExposure) { onChange(settings.copy(autoExposure = it)) }
    }
    if (settings.autoExposure) {
        val limits = camera.minCompensation.toFloat()..camera.maxCompensation.toFloat()
        val value = settings.exposureCompensation.toFloat()
        Adjustment("Brillo", value, limits, { camera.compensationLabel(it.roundToInt()) }) {
            onChange(settings.copy(exposureCompensation = it.roundToInt()))
        }
        return
    }
    // Escala logarítmica, como las paradas de una cámara: si no, todo lo útil queda en una orilla.
    val shutter = ln(camera.minShutterUs.toFloat())..ln(camera.maxShutterUs.toFloat())
    Adjustment("ISO", ln(settings.iso.toFloat()), ln(camera.minIso.toFloat())..ln(camera.maxIso.toFloat()), { "${exp(it).roundToInt()}" }) {
        onChange(settings.copy(iso = exp(it).roundToInt()))
    }
    Adjustment("Obturador", ln(settings.shutterUs.toFloat()), shutter, { shutterLabel(exp(it).roundToLong()) }) {
        onChange(settings.copy(shutterUs = exp(it).roundToLong()))
    }
}

@Composable
private fun Focus(
    camera: CameraDescription,
    settings: CameraSettings,
    onChange: (CameraSettings) -> Unit,
) {
    if (!camera.hasManualFocus) return
    SwitchRow("Enfoque automático", settings.autoFocus) { onChange(settings.copy(autoFocus = it)) }
    if (settings.autoFocus) return
    Adjustment("Distancia de enfoque", settings.focusDistance, 0f..camera.maxFocusDistance, ::focusLabel) {
        onChange(settings.copy(focusDistance = it))
    }
}
