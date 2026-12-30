package com.camarasc.phone.ui

import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.camarasc.contracts.PhoneIssue
import com.camarasc.phone.app.Connection
import com.camarasc.phone.app.PhoneState
import com.camarasc.ui.Dot
import com.camarasc.ui.Figure
import com.camarasc.ui.Hint
import com.camarasc.ui.MainButton
import com.camarasc.ui.Panel
import com.camarasc.ui.QuietButton
import com.camarasc.ui.StagePalette
import com.camarasc.ui.Tone
import com.camarasc.ui.drawBrand
import com.camarasc.ui.stageAmbient

@Composable
fun PhoneScreen(
    state: PhoneState,
    onSurface: (Surface?) -> Unit,
    onForget: () -> Unit,
    onAnswer: (Boolean) -> Unit,
    onCable: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CameraView(state.previewSize, onSurface, Modifier.align(Alignment.Center))
        if (state.connection == Connection.UNPAIRED) ScanFrame(Modifier.align(Alignment.Center))
        Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(14.dp)) {
            if (state.offer != null) return@Box OfferPanel(onAnswer)
            when (state.connection) {
                Connection.UNPAIRED -> ScanPanel(state, onCable)
                Connection.SEARCHING -> SearchingPanel(state, onForget)
                Connection.CONNECTED -> LivePanel(state, onForget)
            }
        }
    }
}

/** La imagen de la cámara. El teléfono siempre se dibuja de pie: la PC endereza la suya por su cuenta. */
@Composable
private fun CameraView(
    size: Size,
    onSurface: (Surface?) -> Unit,
    modifier: Modifier,
) {
    val report = rememberUpdatedState(onSurface)
    AndroidView(
        factory = { context ->
            SurfaceView(context).apply {
                holder.addCallback(
                    object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = Unit

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int,
                        ) = report.value(holder.surface)

                        override fun surfaceDestroyed(holder: SurfaceHolder) = report.value(null)
                    },
                )
            }
        },
        update = { it.holder.setFixedSize(size.width, size.height) },
        modifier = modifier.fillMaxWidth().aspectRatio(size.height / size.width.toFloat()),
    )
}

@Composable
private fun ScanFrame(modifier: Modifier) =
    Canvas(modifier.padding(bottom = 90.dp).size(240.dp)) {
        val corner = CornerRadius(28.dp.toPx())
        drawRoundRect(StagePalette.TextCritical.copy(alpha = 0.85f), cornerRadius = corner, style = Stroke(3.dp.toPx()))
    }

@Composable
private fun ScanPanel(
    state: PhoneState,
    onCable: () -> Unit,
) = Panel(Modifier.fillMaxWidth(), title = "Conecta tu PC") {
    Problems(state)
    Hint("Abre CamaraSC en la PC y apunta la cámara a su código QR.")
    if (state.cableDeclined) return@Panel QuietButton("Conectar por el cable", onCable, Modifier.fillMaxWidth())
    Hint("Con el cable USB no hace falta: aquí mismo te pedirá permiso. Necesita la depuración USB activada.")
}

@Composable
private fun OfferPanel(onAnswer: (Boolean) -> Unit) =
    Panel(Modifier.fillMaxWidth(), title = "Una PC quiere usar esta cámara") {
        Hint("Acepta solo si acabas de conectar este teléfono a tu PC con CamaraSC abierto. Verá la cámara y oirá el micrófono.")
        MainButton("Permitir", { onAnswer(true) }, Modifier.fillMaxWidth())
        QuietButton("No", { onAnswer(false) }, Modifier.fillMaxWidth())
    }

@Composable
private fun SearchingPanel(
    state: PhoneState,
    onForget: () -> Unit,
) = Panel(Modifier.fillMaxWidth()) {
    StatusRow(Tone.next, if (state.computerName.isEmpty()) "Conectando…" else "Buscando a ${state.computerName}…")
    Problems(state)
    Hint("Abre CamaraSC en la PC. Los dos deben estar en la misma red WiFi o unidos por el cable.")
    QuietButton("Usar otra PC", onForget)
}

@Composable
private fun LivePanel(
    state: PhoneState,
    onForget: () -> Unit,
) = Panel(Modifier.fillMaxWidth()) {
    StatusRow(Tone.live, "Conectado a ${state.computerName}", if (state.byCable) "USB" else "WiFi")
    Problems(state)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Figure("${state.settings.height}p · ${state.fps} fps", 16.sp, color = Tone.muted)
        QuietButton("Usar otra PC", onForget)
    }
}

/** Lo que el usuario debe saber, si hay algo. */
@Composable
private fun Problems(state: PhoneState) = listOfNotNull(state.problem, state.issue?.explain(state)).forEach { Hint(it, color = Tone.next) }

private fun PhoneIssue.explain(state: PhoneState): String =
    when (this) {
        PhoneIssue.CAMERA_TAKEN -> "Otra app está usando la cámara. La imagen vuelve sola cuando la cierres."
        PhoneIssue.CAMERA_FAILED -> "La cámara no responde. Se sigue intentando; si no vuelve, reinicia el teléfono."
        PhoneIssue.ENCODER_FAILED -> "Este teléfono no pudo con ${state.settings.height}p a ${state.settings.fps}. Elige menos en la PC."
        PhoneIssue.TOO_SLOW -> "Solo da ${state.fps} de ${state.settings.fps} cuadros por segundo. Elige menos resolución en la PC."
        PhoneIssue.MICROPHONE_FAILED -> "El micrófono no responde: no hay sonido. Se sigue intentando."
    }

@Composable
private fun StatusRow(
    color: Color,
    text: String,
    detail: String = "",
) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Dot(color)
    Text(text, Modifier.weight(1f), color = Tone.critical, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    if (detail.isNotEmpty()) Figure(detail, 14.sp, color = Tone.muted)
}

@Composable
fun PermissionScreen(
    onAsk: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .stageAmbient()
            .safeDrawingPadding()
            .padding(24.dp),
        Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(96.dp)) { drawBrand() }
        Text(
            "CamaraSC usa la cámara y el micrófono de este teléfono",
            fontSize = 20.sp,
            textAlign = TextAlign.Center,
            color = Tone.critical,
        )
        Hint("La imagen y el sonido van solo a tu PC, cifrados. No se guardan ni se mandan a ningún otro lado.")
        MainButton("Permitir", onAsk, Modifier.fillMaxWidth())
        QuietButton("Abrir los ajustes del teléfono", onOpenSettings, Modifier.fillMaxWidth())
    }
}
