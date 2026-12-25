package com.camarasc.studio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarasc.contracts.Invitation
import com.camarasc.contracts.Pairing
import com.camarasc.contracts.Phone
import com.camarasc.studio.domain.connectionLabel
import com.camarasc.studio.domain.healthLabel
import com.camarasc.ui.Dot
import com.camarasc.ui.Hint
import com.camarasc.ui.MainButton
import com.camarasc.ui.Panel
import com.camarasc.ui.Picker
import com.camarasc.ui.QuietButton
import com.camarasc.ui.Title
import com.camarasc.ui.Tone

@Composable
fun PhonesPanel(
    phones: List<Phone>,
    active: String?,
    onSelect: (String) -> Unit,
    onForget: (String) -> Unit,
) = Panel(Modifier.fillMaxWidth(), title = "Teléfonos") {
    if (phones.isEmpty()) Hint("Todavía no hay ninguno emparejado.")
    phones.forEach { PhoneRow(it, it.id == active, onSelect, onForget) }
}

@Composable
private fun PhoneRow(
    phone: Phone,
    active: Boolean,
    onSelect: (String) -> Unit,
    onForget: (String) -> Unit,
) {
    var confirming by remember(phone.id) { mutableStateOf(false) }
    val onAir = active && phone.connected
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Dot(if (onAir) Tone.live else Tone.line)
            Column(Modifier.weight(1f)) {
                Text(phone.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Tone.critical)
                Hint(listOf(phone.connectionLabel(), phone.healthLabel()).filter(String::isNotEmpty).joinToString(" · "))
            }
            if (phone.connected && !active) QuietButton("Poner al aire", { onSelect(phone.id) })
            if (!confirming) QuietButton("Olvidar", { confirming = true })
        }
        if (confirming) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Hint("Tendrás que emparejarlo otra vez.", Modifier.weight(1f))
                QuietButton("Cancelar", { confirming = false })
                MainButton("Olvidar", { onForget(phone.id) }, danger = true)
            }
        }
    }
}

/** Cómo conectar un teléfono nuevo. */
@Composable
fun InvitationCard(
    pairing: Pairing?,
    modifier: Modifier = Modifier,
) {
    var label by remember { mutableStateOf<String?>(null) }
    val networks = pairing?.invitations.orEmpty()
    val chosen = networks.find { it.label == label } ?: networks.firstOrNull()
    Row(modifier.padding(8.dp), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
        if (chosen != null) QrCode(chosen.uri, Modifier.size(230.dp))
        Column(Modifier.widthIn(max = 360.dp), Arrangement.spacedBy(12.dp)) {
            Title("Conecta tu teléfono")
            Hint("1. Instala CamaraSC en tu Android y ábrela.")
            if (chosen == null) {
                Hint("2. Conéctalo con el cable USB y acepta en el teléfono. Esta PC no está en ninguna red, así que por WiFi no se puede.")
            } else {
                Hint("2. Apunta su cámara a este código. Los dos deben estar en la misma red WiFi.")
                Hint("O conéctalo con el cable USB, con la depuración USB activada, y acepta en el teléfono.")
            }
            if (networks.size > 1) Picker("Red", networks, chosen, Invitation::label) { label = it.label }
        }
    }
}
