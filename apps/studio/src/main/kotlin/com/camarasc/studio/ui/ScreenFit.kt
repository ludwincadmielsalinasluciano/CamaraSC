package com.camarasc.studio.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlin.math.floor
import kotlin.math.min

private const val DESIGN_WIDTH = 1040f
private const val DESIGN_HEIGHT = 640f
private const val LARGE_WIDTH = 1600f
private const val LARGE_HEIGHT = 900f
private const val MIN_SCALE = 0.7f
private const val MAX_SCALE = 2.4f
private const val STEPS = 100f
private const val ROUNDING = 0.001f

/** Por debajo del tamaño de diseño todo se encoge a la vez; en un monitor grande crece, para leerse a la misma distancia. */
fun stageScale(
    width: Float,
    height: Float,
): Float {
    val shrink = min(width / DESIGN_WIDTH, height / DESIGN_HEIGHT)
    val grow = min(width / LARGE_WIDTH, height / LARGE_HEIGHT)
    val scale = if (shrink < 1f) shrink.coerceAtLeast(MIN_SCALE) else grow.coerceIn(1f, MAX_SCALE)
    // Pasos de 1 %: al arrastrar el borde de la ventana el tamaño de letra no tiembla.
    return floor(scale * STEPS + ROUNDING) / STEPS
}

@Composable
fun FittedScreen(
    modifier: Modifier,
    content: @Composable () -> Unit,
) = BoxWithConstraints(modifier) {
    val screen = LocalDensity.current
    val scale = stageScale(maxWidth.value, maxHeight.value)
    val fitted = remember(screen, scale) { Density(screen.density * scale, screen.fontScale) }
    CompositionLocalProvider(LocalDensity provides fitted, content = content)
}
