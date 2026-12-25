package com.camarasc.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SwitchRow(
    text: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, fontSize = 15.sp, color = if (enabled) Tone.text else Tone.muted)
            if (hint != null) Hint(hint)
        }
        Switch(on, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun <T> Picker(
    label: String,
    options: List<T>,
    selected: T?,
    name: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    // `null` puede ser una opción más, como la salida predeterminada.
    val current = options.indexOfFirst { it == selected }
    Column(modifier) {
        Hint(label)
        Box(Modifier.padding(top = 4.dp)) {
            PickerKey(if (current >= 0) name(options[current]) else "Elegir…", enabled) { open = true }
            PickerMenu(open, options.map(name), current, onClose = { open = false }) { onPick(options[it]) }
        }
    }
}

@Composable
private fun PickerKey(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .glassKey(source, Tone.touch, false, enabled, 12.dp)
            .clickable(source, null, enabled = enabled, role = Role.DropdownList, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val ink = if (enabled) Tone.text else StagePalette.OffText
        Text(text, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
        Text("▾", color = Tone.muted)
    }
}

@Composable
private fun PickerMenu(
    open: Boolean,
    names: List<String>,
    current: Int,
    onClose: () -> Unit,
    onPick: (Int) -> Unit,
) {
    // Opaco: debajo hay más texto.
    DropdownMenu(
        open,
        onDismissRequest = onClose,
        modifier = Modifier.widthIn(min = 220.dp),
        shape = RoundedCornerShape(16.dp),
        containerColor = StagePalette.PanelRaised,
        border = BorderStroke(1.dp, Tone.line),
    ) {
        if (names.isEmpty()) DropdownMenuItem(text = { Text("No hay ninguno", color = Tone.muted) }, onClick = onClose)
        names.forEachIndexed { i, name ->
            DropdownMenuItem(
                text = { Text(name, color = if (i == current) Tone.touch else Tone.text) },
                onClick = {
                    onClose()
                    onPick(i)
                },
            )
        }
    }
}

/** Deslizador fino, con el recorrido hundido y un botón de cristal. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    onFinished: (() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectKeyboardFocus()
    val lift by animateFloatAsState(if ((hovered || focused) && enabled) 1f else 0f, tween(if (hovered) 90 else 240))
    val tone = if (enabled) Tone.touch else StagePalette.OffText
    val slider = remember(range) { SliderState(value = value, trackRange = range) }
    slider.value = value
    androidx.compose.material3.Slider(
        state = slider,
        onValueChange = onChange,
        modifier = modifier.height(36.dp).hoverable(source),
        enabled = enabled,
        onValueChangeFinished = onFinished,
        interactionSource = source,
        thumb = {
            Box(
                Modifier
                    .size(width = 26.dp, height = 18.dp)
                    .outerGlow(tone, 9.dp) { 0.9f * lift }
                    .glassBody(
                        lerp(lerp(tone, Color.White, 0.55f), Color.White, 0.5f * lift),
                        9.dp,
                        lit = true,
                        rim = if (focused) Tone.critical else tone,
                    ),
            )
        },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                val r = CornerRadius(size.height / 2f)
                drawRoundRect(Tone.well, cornerRadius = r)
                drawRoundRect(Tone.line, cornerRadius = r, style = Stroke(1.dp.toPx()))
                drawRoundRect(
                    tone.copy(alpha = 0.7f + 0.3f * lift),
                    size = Size(size.width * state.coercedValueAsFraction, size.height),
                    cornerRadius = r,
                )
            }
        },
    )
}
