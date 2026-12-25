package com.camarasc.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Foco del teclado. Tras un clic o un toque no se marca: ahí el borde blanco solo estorbaría. */
@Composable
internal fun MutableInteractionSource.collectKeyboardFocus(): State<Boolean> {
    val focused = collectIsFocusedAsState()
    val input = LocalInputModeManager.current
    return remember(this, input) { derivedStateOf { focused.value && input.inputMode == InputMode.Keyboard } }
}

/** Se ilumina rápido al llegar el cursor y se apaga despacio al irse. */
@Composable
private fun hoverLift(hovered: Boolean) = animateFloatAsState(if (hovered) 1f else 0f, tween(if (hovered) 90 else 240))

/**
 * Cuerpo de una tecla de cristal. Apagada es gris oscuro con el borde marcado, y con [edge] solo el
 * borde lleva color; encendida se llena de [accent]. Bajo el cursor se ilumina y al pulsarla cede.
 */
internal fun Modifier.glassKey(
    source: MutableInteractionSource,
    accent: Color,
    on: Boolean,
    enabled: Boolean,
    radius: Dp,
    edge: Color? = null,
) = composed {
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectKeyboardFocus()
    val lift by hoverLift(hovered && enabled)
    val sink by animateFloatAsState(if (pressed) 0.95f else 1f, if (pressed) tween(40) else spring(dampingRatio = 0.45f, stiffness = 520f))
    val lit = on && enabled
    val body = keyBody(accent, on, lit, lift)
    val rim = if (on) accent else edge ?: Tone.line
    // Cede al pulsarla sin crear una capa propia: hay decenas de teclas en pantalla.
    drawWithContent { if (sink == 1f) drawContent() else scale(sink) { this@drawWithContent.drawContent() } }
        .outerGlow(if (on) accent else edge ?: Tone.touch, radius) { if (lit) 0.45f + 0.35f * lift else 0.30f * lift }
        .glassBody(body, radius, lit = lit, rim = if (focused) Tone.critical else rim)
}

private fun keyBody(
    accent: Color,
    on: Boolean,
    lit: Boolean,
    lift: Float,
) = when {
    lit -> lerp(accent, Color.White, 0.16f * lift)
    on -> lerp(Tone.raised, accent, 0.20f)
    else -> lerp(Tone.raised, StagePalette.ControlHover, lift)
}

/** Color del texto de una tecla según su estado. */
private fun keyInk(
    accent: Color,
    on: Boolean,
    enabled: Boolean,
    idle: Color = Tone.text,
) = when {
    !enabled -> StagePalette.OffText
    on -> StagePalette.inkOn(accent)
    else -> idle
}

@Composable
private fun LabelKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    accent: Color?,
    height: Dp,
    size: TextUnit,
) {
    val source = remember { MutableInteractionSource() }
    val on = accent != null && enabled
    Box(
        modifier
            .heightIn(min = height)
            .glassKey(source, accent ?: Tone.touch, on, enabled, 12.dp)
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = size, fontWeight = FontWeight.SemiBold, color = keyInk(accent ?: Tone.touch, on, enabled), maxLines = 1) }
}

/** Acción principal. [danger] es para lo que borra o para; [playing], para lo que está al aire. */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    playing: Boolean = false,
) = LabelKey(
    text,
    onClick,
    modifier,
    enabled,
    if (danger) {
        Tone.alert
    } else if (playing) {
        Tone.live
    } else {
        Tone.touch
    },
    44.dp,
    15.sp,
)

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = LabelKey(text, onClick, modifier, enabled, null, 40.dp, 14.sp)

/** Botón cuadrado con estado: silencio, solo, bloqueo. */
@Composable
fun StateKey(
    text: String,
    on: Boolean,
    color: Color,
    description: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier.size(44.dp),
    onChange: (Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .glassKey(source, color, on, enabled, 10.dp)
            .toggleable(on, source, null, enabled, Role.Switch, onChange)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = keyInk(color, on, enabled)) }
}

/** Una opción entre varias. La elegida se llena de su color; las demás solo lo llevan en el borde. */
@Composable
fun Choice(
    text: String,
    selected: Boolean,
    color: Color = Tone.touch,
    onClick: () -> Unit,
) = OptionKey(selected, onClick, Modifier.heightIn(min = 40.dp), color) { ink ->
    Text(
        text,
        Modifier.padding(horizontal = 14.dp),
        fontSize = 14.sp,
        color = ink,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
    )
}

@Composable
fun OptionKey(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    color: Color = Tone.touch,
    content: @Composable (ink: Color) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .glassKey(source, color, selected, true, 12.dp, edge = if (color == Tone.touch) null else color.copy(alpha = 0.60f))
            .selectable(selected, source, null, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content(keyInk(color, selected, true, Tone.muted)) }
}
