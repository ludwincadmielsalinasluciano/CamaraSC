package com.camarasc.studio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

private const val QUIET_MODULES = 3

/** El código con el que un teléfono encuentra esta PC. Siempre oscuro sobre blanco: así lo leen todos. */
@Composable
fun QrCode(
    text: String,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(text) { encode(text) }
    Canvas(modifier) {
        val module = size.minDimension / matrix.width
        drawRoundRect(Color.White, cornerRadius = CornerRadius(module * 2))
        for (row in 0 until matrix.height) {
            for (column in 0 until matrix.width) {
                // Un pelo más grande, para que no se vean rayas entre cuadritos.
                if (matrix[column, row]) drawRect(Color.Black, Offset(column * module, row * module), Size(module + 0.5f, module + 0.5f))
            }
        }
    }
}

private fun encode(text: String): BitMatrix {
    val hints = mapOf(EncodeHintType.MARGIN to QUIET_MODULES, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L)
    return QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
}
