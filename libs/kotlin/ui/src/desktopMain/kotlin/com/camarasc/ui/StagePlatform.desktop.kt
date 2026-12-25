package com.camarasc.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import org.jetbrains.skia.FontMgr

/** Primera familia instalada de la lista, con sus pesos; si no hay ninguna, [fallback]. */
@OptIn(ExperimentalTextApi::class)
private fun installedFamily(
    vararg names: String,
    fallback: FontFamily,
): FontFamily {
    val name =
        names.firstOrNull { runCatching { FontMgr.default.matchFamily(it).count() > 0 }.getOrDefault(false) }
            ?: return fallback
    val weights = listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
    return FontFamily(weights.map { SystemFont(name, it) })
}

actual val StageUiFont: FontFamily by lazy {
    installedFamily("Segoe UI Variable Text", "Segoe UI", fallback = FontFamily.Default)
}

// Bahnschrift (DIN) viene con Windows 10 y 11: no hace falta incluir ni descargar fuentes.
actual val StageNumberFont: FontFamily by lazy {
    installedFamily("Bahnschrift", "Segoe UI", fallback = FontFamily.Monospace)
}

internal actual fun ImageBitmap.freeze(): ImageBitmap = also { it.asSkiaBitmap().setImmutable() }
