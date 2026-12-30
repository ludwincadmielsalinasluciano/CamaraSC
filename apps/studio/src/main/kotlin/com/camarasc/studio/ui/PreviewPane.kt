package com.camarasc.studio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.camarasc.studio.ports.PreviewFrame
import com.camarasc.studio.ports.PreviewSource
import com.camarasc.ui.StagePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import java.io.Closeable

private const val WAIT_MS = 100
private const val BYTES_PER_PIXEL = 4

/** La imagen que está saliendo, en vivo. Arrastrarla mueve el encuadre. */
@Composable
fun PreviewPane(
    openSource: () -> PreviewSource,
    /** Cuánto se movió la mano, en fracciones de la imagen dibujada. */
    onDrag: (right: Float, down: Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val live = remember { LiveImage() }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            live.use {
                openSource().use { source ->
                    while (isActive) source.next(WAIT_MS)?.let { live.show(it.toImage()) }
                }
            }
        }
    }
    val drag by rememberUpdatedState(onDrag)
    val dragEnd by rememberUpdatedState(onDragEnd)
    Canvas(
        modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).pointerInput(Unit) {
            detectDragGestures(onDragEnd = { dragEnd() }, onDragCancel = { dragEnd() }) { change, moved ->
                change.consume()
                val picture = live.shape.fittedIn(size.toSize())
                drag(moved.x / picture.width, moved.y / picture.height)
            }
        },
    ) {
        drawRect(StagePalette.MeterBlack)
        with(live) { draw() }
    }
}

/**
 * La imagen más reciente. Cada una ocupa 2 MB fuera de la memoria de Java, 30 veces por segundo: se cierra en cuanto
 * llega otra, porque esperar al recolector junta cientos. El candado evita cerrar una que se está dibujando.
 */
private class LiveImage : Closeable {
    private var image: Image? = null

    /** Las medidas de la última imagen. */
    @Volatile var shape = Size(1f, 1f)
        private set

    /** Leerlo al dibujar hace que la pantalla se dibuje otra vez cuando cambia. */
    private var shown by mutableIntStateOf(0)

    fun show(fresh: Image) {
        shape = Size(fresh.width.toFloat(), fresh.height.toFloat())
        replace(fresh)
        shown++
    }

    fun DrawScope.draw() {
        if (shown > 0) synchronized(this@LiveImage) { image?.let { drawFitted(it) } }
    }

    override fun close() = replace(null)

    @Synchronized
    private fun replace(fresh: Image?) {
        image?.close()
        image = fresh
    }
}

private fun PreviewFrame.toImage(): Image =
    Image.makeRaster(ImageInfo.makeN32(width, height, ColorAlphaType.OPAQUE), pixels, width * BYTES_PER_PIXEL)

/** Lo más grande que cabe en [area] sin deformarse. */
private fun Size.fittedIn(area: Size): Size = this * minOf(area.width / width, area.height / height)

/** Completa y centrada, sin deformarla. */
private fun DrawScope.drawFitted(image: Image) {
    val (width, height) = Size(image.width.toFloat(), image.height.toFloat()).fittedIn(size)
    val target = Rect.makeXYWH((size.width - width) / 2, (size.height - height) / 2, width, height)
    val whole = Rect.makeWH(image.width.toFloat(), image.height.toFloat())
    drawIntoCanvas { it.skiaCanvas.drawImageRect(image, whole, target, SamplingMode.LINEAR, null, true) }
}
