package com.camarasc.studio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarasc.contracts.AppState
import com.camarasc.contracts.ViewSettings
import com.camarasc.studio.app.StudioModel
import com.camarasc.studio.domain.headline
import com.camarasc.studio.domain.movedBy
import com.camarasc.studio.ports.PreviewSource
import com.camarasc.ui.CamaraTheme
import com.camarasc.ui.Choice
import com.camarasc.ui.Dot
import com.camarasc.ui.Figure
import com.camarasc.ui.QuietButton
import com.camarasc.ui.Tone
import com.camarasc.ui.drawBrand
import com.camarasc.ui.stageAmbient
import com.camarasc.ui.stagePanel
import kotlin.math.roundToInt

private enum class Section(
    val label: String,
) {
    CAMERA("Cámara"),
    FRAMING("Encuadre"),
    CONNECTIONS("Conexiones"),
}

@Composable
fun StudioScreen(
    model: StudioModel,
    visible: Boolean,
    openPreview: () -> PreviewSource,
    onQuit: () -> Unit,
) = CamaraTheme {
    val state by model.state.collectAsState()
    // Al llegar el teléfono nuevo, la invitación se quita sola.
    var inviting by remember(state?.phones?.count { it.connected }) { mutableStateOf(false) }
    FittedScreen(Modifier.fillMaxSize().stageAmbient()) {
        Column(Modifier.fillMaxSize().padding(14.dp), Arrangement.spacedBy(14.dp)) {
            StatusBar(state, onQuit)
            Row(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) {
                Stage(state, model, visible, inviting, openPreview, Modifier.weight(1f).fillMaxHeight())
                Controls(state ?: AppState(), model, inviting, { inviting = it }, Modifier.width(400.dp).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun StatusBar(
    state: AppState?,
    onQuit: () -> Unit,
) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    val engine = state?.engine?.takeIf { it.fps > 0 }
    Canvas(Modifier.size(34.dp)) { drawBrand() }
    Text("CamaraSC", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Tone.critical)
    Dot(if (engine != null) Tone.live else Tone.line)
    Text(state.headline(), Modifier.weight(1f), fontSize = 15.sp, color = Tone.text)
    if (engine != null) {
        Figure("${engine.width}×${engine.height}", 15.sp, color = Tone.muted)
        Figure("${engine.fps.roundToInt()} fps", 15.sp, color = Tone.muted)
        Figure("${engine.latencyMs.roundToInt()} ms", 15.sp, color = Tone.muted)
    }
    QuietButton("Salir", onQuit)
}

/** La imagen en vivo o, si no hay ningún teléfono, cómo conectar uno. */
@Composable
private fun Stage(
    state: AppState?,
    model: StudioModel,
    visible: Boolean,
    inviting: Boolean,
    openPreview: () -> PreviewSource,
    modifier: Modifier,
) = Box(modifier.stagePanel().padding(10.dp), Alignment.Center) {
    val connected = state?.phones.orEmpty().any { it.connected }
    // Mientras se arrastra manda la mano: el estado que regresa de `control` llega tarde y se perderían pasos.
    var dragged by remember { mutableStateOf<ViewSettings?>(null) }
    when {
        state == null -> Text("Abriendo los servicios…", color = Tone.muted)
        !connected || inviting -> InvitationCard(state.pairing)
        // Escondida junto al reloj no se dibuja nada: el motor deja de copiar la vista previa.
        visible ->
            PreviewPane(
                openPreview,
                onDrag = { right, down ->
                    val moved = (dragged ?: state.view).movedBy(right, down, state.engine)
                    dragged = moved
                    model.change(moved)
                },
                onDragEnd = { dragged = null },
            )
    }
}

@Composable
private fun Controls(
    state: AppState,
    model: StudioModel,
    inviting: Boolean,
    onInvite: (Boolean) -> Unit,
    modifier: Modifier,
) = Column(modifier, Arrangement.spacedBy(12.dp)) {
    var chosen by remember { mutableStateOf(Section.CAMERA) }
    val phone = state.activeOne?.takeIf { it.connected }
    val section = if (phone?.capabilities == null && chosen == Section.CAMERA) Section.CONNECTIONS else chosen
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Section.entries.forEach { Choice(it.label, it == section) { chosen = it } }
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        when (section) {
            Section.CAMERA -> {
                val capabilities = phone?.capabilities ?: return@Column
                val settings = state.cameras[phone.id] ?: return@Column
                CameraPanel(capabilities, settings) { model.change(phone.id, it) }
            }
            Section.FRAMING -> FramingPanel(state.view, state.output, model::change, model::change)
            Section.CONNECTIONS -> Connections(state, model, inviting, onInvite)
        }
    }
}

@Composable
private fun Connections(
    state: AppState,
    model: StudioModel,
    inviting: Boolean,
    onInvite: (Boolean) -> Unit,
) {
    val setup by model.setupState.collectAsState()
    PhonesPanel(state.phones, state.activePhone, model::select, model::forget)
    // Sin ningún teléfono conectado, el código ya está a la vista.
    if (state.phones.any { it.connected }) {
        val label = if (inviting) "Volver a la imagen" else "Conectar otro teléfono"
        QuietButton(label, { onInvite(!inviting) }, Modifier.fillMaxWidth())
    }
    OutputsPanel(state.engine, setup, model::installObsPlugin, model::installVirtualCamera)
}
