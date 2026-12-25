package com.camarasc.studio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.camarasc.contracts.Fit
import com.camarasc.contracts.OutputSettings
import com.camarasc.contracts.ViewSettings
import com.camarasc.studio.domain.zoomLabel
import com.camarasc.ui.Panel
import com.camarasc.ui.Picker
import com.camarasc.ui.QuietButton
import com.camarasc.ui.SwitchRow

private const val QUARTER_TURN = 90
private const val FULL_TURN = 360
private const val MAX_ZOOM = 8f

private enum class Shape(
    val label: String,
    val output: OutputSettings,
) {
    FULL_HD("1080p horizontal", OutputSettings(1920, 1080)),
    HD("720p horizontal", OutputSettings(1280, 720)),
    UHD("4K horizontal", OutputSettings(3840, 2160)),
    VERTICAL("1080p vertical", OutputSettings(1080, 1920)),
    SQUARE("Cuadrado", OutputSettings(1080, 1080)),
}

/** Cómo se acomoda la imagen antes de salir. No toca la cámara del teléfono. */
@Composable
fun FramingPanel(
    view: ViewSettings,
    output: OutputSettings,
    onView: (ViewSettings) -> Unit,
    onOutput: (OutputSettings) -> Unit,
) = Panel(Modifier.fillMaxWidth(), title = "Encuadre") {
    Picker("Salida", Shape.entries, Shape.entries.find { it.output == output }, Shape::label) { onOutput(it.output) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        QuietButton("Girar", { onView(view.copy(rotation = (view.rotation + QUARTER_TURN) % FULL_TURN)) }, Modifier.weight(1f))
        QuietButton("Restablecer", { onView(ViewSettings()) }, Modifier.weight(1f), enabled = view != ViewSettings())
    }
    SwitchRow("Espejo", view.mirror) { onView(view.copy(mirror = it)) }
    SwitchRow("Llenar la pantalla", view.fit == Fit.FILL, hint = "Recorta lo que sobra en vez de dejar franjas negras.") {
        onView(view.copy(fit = if (it) Fit.FILL else Fit.CONTAIN))
    }
    Adjustment("Acercar", view.zoom, 1f..MAX_ZOOM, ::zoomLabel) { onView(view.copy(zoom = it)) }
}
