package com.camarasc.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser

// El monograma SC de la casa (Salinas Cadmiel), en una cuadrícula de 100 x 100 y centrado en (50, 65).
private const val MONOGRAM =
    "M50.1,54.75L38.98,54.75A6.41,6.41 0 0 0 38.98,67.56L42.57,67.56A1.28,1.28 0 0 1 42.57,70.12L33.7,70.12" +
        "L31.45,75.25L42.57,75.25A6.41,6.41 0 0 0 42.57,62.44L38.98,62.44A1.28,1.28 0 0 1 38.98,59.88L47.85,59.88Z" +
        "M68.55,54.75L61.69,54.75A10.25,10.25 0 0 0 51.44,65A10.25,10.25 0 0 0 61.69,75.25L68.55,75.25L66.3,70.12" +
        "L61.69,70.12A5.12,5.12 0 0 1 56.56,65A5.12,5.12 0 0 1 61.69,59.88L66.3,59.88Z"
private val monogram by lazy { PathParser().parsePathString(MONOGRAM).toPath() }

/** Más chico que esto, las letras ya no se leen y queda solo el objetivo. */
private const val SMALLEST_WITH_LETTERS = 28f

/** Azul: el color de CamaraSC entre los programas de la casa. */
val BrandColor = Color(0xFF3D8BFF)

/** Logo de la app sin la placa: un objetivo con el monograma SC dentro y la luz de "al aire". */
fun DrawScope.drawBrand(body: Color = BrandColor) {
    scale(size.minDimension / 100f, Offset.Zero) {
        drawCircle(body, radius = 36f, center = Offset(50f, 52f), style = Stroke(8.5f))
        drawCircle(body, radius = 6.5f, center = Offset(85f, 15f))
        if (this@drawBrand.size.minDimension > SMALLEST_WITH_LETTERS) {
            translate(top = -13f) { drawPath(monogram, StagePalette.TextCritical) }
        } else {
            drawCircle(StagePalette.TextCritical, radius = 15f, center = Offset(50f, 52f))
        }
    }
}
