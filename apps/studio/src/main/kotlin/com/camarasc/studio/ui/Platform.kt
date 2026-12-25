package com.camarasc.studio.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import com.camarasc.ui.StagePalette
import com.camarasc.ui.drawBrand
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT

/** El logo sobre su placa negra, para la ventana y la bandeja del sistema. */
object BrandPainter : Painter() {
    private const val SIDE = 256f
    private const val CORNER = 0.22f
    override val intrinsicSize = Size(SIDE, SIDE)

    override fun DrawScope.onDraw() {
        drawRoundRect(StagePalette.Canvas, cornerRadius = CornerRadius(size.minDimension * CORNER))
        drawBrand()
    }
}

private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20

/** Pone oscura la barra de título de Windows, para que no sea lo más brillante de la pantalla. */
fun darkenTitleBar(window: Long) {
    Arena.ofConfined().use { arena ->
        val function = SymbolLookup.libraryLookup("dwmapi.dll", arena).find("DwmSetWindowAttribute")
        if (function.isEmpty) return
        val shape = FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT)
        val yes = arena.allocateFrom(JAVA_INT, 1)
        Linker
            .nativeLinker()
            .downcallHandle(function.get(), shape)
            .invokeWithArguments(MemorySegment.ofAddress(window), DWMWA_USE_IMMERSIVE_DARK_MODE, yes, Int.SIZE_BYTES)
    }
}
