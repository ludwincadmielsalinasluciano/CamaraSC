package com.camarasc.studio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarasc.contracts.EngineStatus
import com.camarasc.studio.app.SetupState
import com.camarasc.ui.Dot
import com.camarasc.ui.Hint
import com.camarasc.ui.Panel
import com.camarasc.ui.QuietButton
import com.camarasc.ui.Tone

/** A dónde está saliendo la imagen y cómo activar cada salida. */
@Composable
fun OutputsPanel(
    engine: EngineStatus?,
    setup: SetupState,
    onInstallObs: () -> Unit,
    onInstallCamera: () -> Unit,
) = Panel(Modifier.fillMaxWidth(), title = "Salidas") {
    OutputRow("OBS", "Fuente «Teléfono (CamaraSC)»", engine?.obsInUse == true, setup.obsPlugin, setup.working, onInstallObs)
    OutputRow(
        "Cámara virtual",
        "Para Zoom, Meet, Teams y otros",
        engine?.virtualCameraInUse == true,
        setup.virtualCamera,
        setup.working,
        onInstallCamera,
    )
    setup.result?.let { Hint(it.message, color = if (it.done) Tone.live else Tone.next) }
}

@Composable
private fun OutputRow(
    name: String,
    purpose: String,
    inUse: Boolean,
    installed: Boolean,
    working: Boolean,
    onInstall: () -> Unit,
) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Dot(if (inUse) Tone.live else Tone.line)
    Column(Modifier.weight(1f)) {
        Text(name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Tone.critical)
        Hint(
            when {
                inUse -> "En uso"
                installed -> "$purpose. Lista, sin usar."
                else -> purpose
            },
        )
    }
    QuietButton(if (installed) "Reinstalar" else "Instalar", onInstall, enabled = !working)
}
