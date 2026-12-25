package com.camarasc.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Title(
    text: String,
    modifier: Modifier = Modifier,
) = Text(text, modifier.semantics { heading() }, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Tone.critical)

@Composable
fun Hint(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Tone.muted,
) = Text(text, modifier, fontSize = 13.sp, lineHeight = 18.sp, color = color)

/** Número o medida: tipografía técnica, para que las cifras no bailen al cambiar. */
@Composable
fun Figure(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Tone.critical,
    weight: FontWeight = FontWeight.SemiBold,
) = Text(text, modifier, fontSize = size, fontFamily = StageNumberFont, fontWeight = weight, color = color, maxLines = 1)

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.stagePanel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (title != null) Title(title)
        content()
    }
}

/** Aviso dentro de una pantalla: el color dice qué clase de aviso es. */
fun Modifier.notice(accent: Color): Modifier =
    glassBody(lerp(StagePalette.PanelRaised, accent, 0.12f), 12.dp, opacity = 1f, rim = lerp(Tone.line, accent, 0.55f))

/** Lucecita de estado. Solo brilla si dice algo: gris es apagado. */
@Composable
fun Dot(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val glow = if (color == Tone.line || color == Tone.muted) 0f else 0.5f
    Box(modifier.size(10.dp).outerGlow(color, 5.dp) { glow }.background(color, CircleShape))
}
