package com.camarasc.phonelink

private const val FULL_TURN = 360
private const val QUARTER_TURN = 90
private const val HALF_QUARTER = 45

/** Grados que hay que pasarse de la mitad para cambiar: evita que la imagen brinque con el teléfono inclinado. */
private const val MARGIN = 15

/** Cuánto girar la imagen, en el sentido del reloj, para verla derecha. */
fun uprightRotation(
    sensorDegrees: Int,
    deviceDegrees: Int,
    facesUser: Boolean,
): Int = (sensorDegrees + if (facesUser) -deviceDegrees else deviceDegrees).mod(FULL_TURN)

/** El cuarto de vuelta más cercano a [degrees], pero sin soltar [current] hasta que el giro sea claro. */
fun steadyQuarter(
    degrees: Int,
    current: Int,
): Int {
    val distance = (degrees - current).mod(FULL_TURN).let { minOf(it, FULL_TURN - it) }
    if (distance < HALF_QUARTER + MARGIN) return current
    return ((degrees + HALF_QUARTER) / QUARTER_TURN * QUARTER_TURN).mod(FULL_TURN)
}
