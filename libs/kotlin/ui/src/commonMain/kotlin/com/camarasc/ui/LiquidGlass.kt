package com.camarasc.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

// Cristal líquido (Liquid Glass) de la casa: translúcido, con brillo en el borde.

/** Negro carbón con tres luces apenas perceptibles: la pantalla no debe iluminar un escenario oscuro. */
private fun DrawScope.drawStageAmbient(area: Size = size) {
    drawRect(StagePalette.Canvas, size = area)
    val reach = maxOf(area.width, area.height)

    fun light(
        color: Color,
        x: Float,
        y: Float,
        radius: Float,
        alpha: Float,
    ) = drawRect(
        Brush.radialGradient(
            listOf(1f, 0.62f, 0.30f, 0.09f, 0f).map { color.copy(alpha = alpha * it) },
            center = Offset(area.width * x, area.height * y),
            radius = (reach * radius).coerceAtLeast(1f),
        ),
        size = area,
    )
    light(StagePalette.Track.Keys, 0.04f, -0.04f, 0.52f, 0.050f)
    light(StagePalette.Track.Bass, 0.98f, 0.06f, 0.50f, 0.065f)
    light(StagePalette.Click, 0.62f, 1.12f, 0.46f, 0.025f)
}

/** Fondo de la ventana. */
fun Modifier.stageAmbient(): Modifier = drawBehind { drawStageAmbient() }

// ------------------------------------------------------------------ Brillo del borde

/** Reflejo que recorre el borde: fuerte arriba a la izquierda, casi nada en medio, vuelve abajo a la derecha. */
private fun rimLight(
    size: Size,
    strength: Float,
) = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.62f * strength),
    0.26f to Color.White.copy(alpha = 0.16f * strength),
    0.52f to Color.White.copy(alpha = 0.03f * strength),
    0.80f to Color.White.copy(alpha = 0.10f * strength),
    1f to Color.White.copy(alpha = 0.38f * strength),
    start = Offset.Zero,
    end = Offset(size.width, size.height),
)

/** Borde de cristal: línea base siempre visible, reflejo encima y un segundo filo interior (grosor). */
private fun DrawScope.drawGlassRim(
    radius: Float,
    base: Color,
    light: Brush,
    width: Float,
) {
    val half = width / 2f
    val corner = CornerRadius((radius - half).coerceAtLeast(0f))
    val box = Size(size.width - width, size.height - width)
    if (box.minDimension <= 0f) return
    drawRoundRect(base, Offset(half, half), box, corner, style = Stroke(width))
    drawRoundRect(light, Offset(half, half), box, corner, style = Stroke(width))
    val inset = width * 1.5f
    drawRoundRect(
        light,
        Offset(inset, inset),
        Size(size.width - inset * 2, size.height - inset * 2),
        CornerRadius((radius - inset).coerceAtLeast(0f)),
        alpha = 0.22f,
        style = Stroke(width),
    )
}

// ------------------------------------------------------------------ Dibujo guardado

/**
 * Dibuja [block] una sola vez y lo guarda como imagen. Los medidores redibujan la pantalla unas 20
 * veces por segundo: repetir una imagen cuesta mucho menos que volver a trazar cada degradado.
 */
internal fun CacheDrawScope.snapshot(
    area: Size = size,
    block: DrawScope.() -> Unit,
): ImageBitmap {
    val image = ImageBitmap(ceil(area.width).toInt().coerceAtLeast(1), ceil(area.height).toInt().coerceAtLeast(1))
    CanvasDrawScope().draw(this, layoutDirection, Canvas(image), area, block)
    return image.freeze()
}

/** Lo más grande que se guarda como imagen, en pixeles. Un panel entero ocuparía demasiada memoria. */
private const val SNAPSHOT_LIMIT = 260_000f

// ------------------------------------------------------------------ Cristal ligero

/**
 * Cuerpo de un botón o tarjeta de cristal. Con [lit] es una pieza encendida: color sólido con el
 * reflejo de la luz arriba, como una tecla retroiluminada.
 */
fun Modifier.glassBody(
    fill: Color,
    radius: Dp,
    lit: Boolean = false,
    opacity: Float = 0.88f,
    rim: Color = StagePalette.ControlBorder,
): Modifier =
    drawWithCache {
        val r = radius.toPx().coerceAtMost(size.minDimension / 2f)
        val body =
            if (lit) {
                Brush.verticalGradient(listOf(lerp(fill, Color.White, 0.30f), fill, lerp(fill, Color.Black, 0.10f)))
            } else {
                Brush.verticalGradient(
                    listOf(lerp(fill, Color.White, 0.09f), fill, lerp(fill, Color.Black, 0.14f)).map { it.copy(alpha = opacity) },
                )
            }
        val light = rimLight(size, if (lit) 1f else 0.72f)
        val draw: DrawScope.() -> Unit = {
            drawRoundRect(body, cornerRadius = CornerRadius(r))
            drawGlassRim(r, rim, light, 1.dp.toPx())
        }
        val image = if (size.width * size.height in 1f..SNAPSHOT_LIMIT) snapshot(block = draw) else null
        onDrawBehind { if (image != null) drawImage(image) else draw() }
    }

/** Panel fijo (no se pulsa) para agrupar contenido. */
fun Modifier.stagePanel(radius: Dp = 18.dp): Modifier =
    drawWithCache {
        val body =
            Brush.verticalGradient(
                listOf(StagePalette.PanelRaised.copy(alpha = 0.72f), StagePalette.Panel.copy(alpha = 0.78f)),
            )
        val light = rimLight(size, 0.42f)
        val r = radius.toPx().coerceAtMost(size.minDimension / 2f)
        onDrawBehind {
            drawRoundRect(body, cornerRadius = CornerRadius(r))
            drawGlassRim(r, StagePalette.Hairline, light, 1.dp.toPx())
        }
    }

/**
 * Resplandor alrededor de una pieza encendida o bajo el cursor. Es la suma de unos pocos trazos, sin
 * desenfoque: cuesta casi nada aunque haya varias a la vez.
 */
fun Modifier.outerGlow(
    color: Color,
    radius: Dp,
    strength: () -> Float,
): Modifier =
    drawBehind {
        val s = strength().coerceIn(0f, 1f)
        if (s < 0.01f) return@drawBehind
        val rings = 5
        val step = 10.dp.toPx() / rings
        for (i in 1..rings) {
            val out = step * (i - 0.5f)
            val fade = 1f - (i - 1f) / rings
            drawRoundRect(
                color.copy(alpha = 0.34f * s * fade * fade),
                Offset(-out, -out),
                Size(size.width + out * 2f, size.height + out * 2f),
                CornerRadius(radius.toPx() + out),
                style = Stroke(step),
            )
        }
    }
