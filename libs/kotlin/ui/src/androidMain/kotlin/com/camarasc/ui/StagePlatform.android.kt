package com.camarasc.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontFamily

actual val StageUiFont: FontFamily = FontFamily.Default
actual val StageNumberFont: FontFamily = FontFamily.Default

internal actual fun ImageBitmap.freeze(): ImageBitmap = also { it.prepareToDraw() }
