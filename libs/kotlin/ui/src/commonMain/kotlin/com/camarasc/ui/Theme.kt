package com.camarasc.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Qué color de [StagePalette] toca en cada cosa de esta app: verde = al aire, cian = elegido o
 * encendido, ámbar = un paso que falta, rojo = alerta. Lo apagado no lleva color.
 */
object Tone {
    val raised = StagePalette.Control
    val well = StagePalette.Well
    val line = StagePalette.ControlBorder
    val critical = StagePalette.TextCritical
    val text = StagePalette.Text
    val muted = StagePalette.TextSecondary
    val touch = StagePalette.Active
    val live = StagePalette.Playing
    val next = StagePalette.Next
    val alert = StagePalette.Alert
}

private val colors =
    darkColorScheme(
        primary = StagePalette.Active,
        onPrimary = StagePalette.Canvas,
        primaryContainer = Color(0xFF0B3A44),
        onPrimaryContainer = Color(0xFFC4F8FF),
        secondary = StagePalette.Active,
        onSecondary = StagePalette.Canvas,
        secondaryContainer = StagePalette.Control,
        onSecondaryContainer = StagePalette.Text,
        background = StagePalette.Canvas,
        onBackground = StagePalette.Text,
        surface = StagePalette.Panel,
        onSurface = StagePalette.Text,
        surfaceVariant = StagePalette.PanelRaised,
        onSurfaceVariant = StagePalette.TextSecondary,
        outline = StagePalette.ControlBorder,
        outlineVariant = StagePalette.Hairline,
        surfaceContainerLowest = StagePalette.Well,
        surfaceContainerLow = StagePalette.Panel,
        surfaceContainer = StagePalette.PanelRaised,
        surfaceContainerHigh = StagePalette.PanelRaised,
        surfaceContainerHighest = StagePalette.Control,
        error = StagePalette.Alert,
        onError = StagePalette.Canvas,
    )

private val shapes =
    Shapes(
        extraSmall = RoundedCornerShape(12.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(18.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )

private fun typography(): Typography {
    fun TextStyle.house() = copy(fontFamily = StageUiFont, letterSpacing = 0.sp)
    return with(Typography()) {
        copy(
            bodyLarge = bodyLarge.house(),
            bodyMedium = bodyMedium.house(),
            bodySmall = bodySmall.house(),
            labelLarge = labelLarge.house(),
            labelMedium = labelMedium.house(),
        )
    }
}

@Composable
fun CamaraTheme(content: @Composable () -> Unit) {
    val type = remember { typography() }
    MaterialTheme(colorScheme = colors, shapes = shapes, typography = type) {
        // Sin un Surface de Material alrededor, el texto sin color saldría negro sobre fondo oscuro.
        CompositionLocalProvider(LocalContentColor provides Tone.text, LocalTextStyle provides type.bodyLarge, content = content)
    }
}
