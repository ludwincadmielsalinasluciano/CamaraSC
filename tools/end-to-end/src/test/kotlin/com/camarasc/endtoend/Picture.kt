package com.camarasc.endtoend

import com.camarasc.framebus.SharedFrame
import kotlin.math.abs

private const val BYTE_MASK = 0xFF
private const val TOLERANCE = 12

/** Colores en BT.709, rango de video: los que entiende OBS. */
enum class Corner(
    val y: Int,
    val u: Int,
    val v: Int,
) {
    RED(63, 102, 240),
    LIME(173, 42, 26),
    BLUE(32, 240, 118),
    WHITE(235, 128, 128),
}

/** Los colores de las cuatro esquinas de una imagen NV12, de izquierda a derecha y de arriba a abajo. Nulo: ninguno conocido. */
fun SharedFrame.corners(): List<Corner?> = listOf(1 to 1, 7 to 1, 1 to 7, 7 to 7).map { (x, y) -> colorAt(width * x / 8, height * y / 8) }

private fun SharedFrame.colorAt(
    x: Int,
    y: Int,
): Corner? {
    val chroma = width * height + y / 2 * width + x / 2 * 2
    val color = listOf(y * width + x, chroma, chroma + 1).map { data[it].toInt() and BYTE_MASK }
    return Corner.entries.find { corner -> listOf(corner.y, corner.u, corner.v).zip(color).all { (a, b) -> abs(a - b) <= TOLERANCE } }
}
