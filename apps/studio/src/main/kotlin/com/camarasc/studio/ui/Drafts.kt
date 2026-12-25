package com.camarasc.studio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import com.camarasc.ui.Figure
import com.camarasc.ui.GlassSlider
import com.camarasc.ui.Tone

/**
 * Ajuste con su valor a la vista. Mientras se arrastra manda la mano y no el estado que va y viene de
 * `control`: así el botón nunca brinca hacia atrás.
 */
@Composable
fun Adjustment(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shown = (dragged ?: value).coerceIn(range)
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(label, fontSize = 14.sp, color = Tone.muted)
            Figure(format(shown), 15.sp)
        }
        GlassSlider(
            shown,
            onChange = {
                dragged = it
                onChange(it)
            },
            Modifier.semantics {
                contentDescription = label
                stateDescription = format(shown)
            },
            range = range,
            onFinished = { dragged = null },
        )
    }
}
