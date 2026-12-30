package com.camarasc.phonelink

import com.camarasc.contracts.Facing
import kotlin.math.abs

/** Lo que distingue a una cámara del teléfono de otra, según Android. */
data class Lens(
    val cameraId: String,
    val facing: Facing,
    val focalLengthMm: Float,
    val aperture: Float,
    val sensorWidthMm: Float,
    val pixelsAcross: Int,
) {
    private val pixelMm get() = sensorWidthMm / pixelsAcross

    fun isSameGlassAs(other: Lens) =
        facing == other.facing &&
            focalLengthMm == other.focalLengthMm &&
            aperture == other.aperture &&
            abs(pixelMm - other.pixelMm) < pixelMm * TOLERANCE

    private companion object {
        const val TOLERANCE = 0.01f
    }
}

/**
 * Un solo lente puede aparecer dos veces, completo y recortado. En el Galaxy A34 el recortado es otra "Frontal" que
 * además sale casi negra. Se deja el que ve más, en el lugar del primero.
 */
fun List<Lens>.withoutRepeatedGlass(): List<Lens> =
    fold(emptyList()) { kept, lens ->
        val twin = kept.find(lens::isSameGlassAs) ?: return@fold kept + lens
        if (lens.sensorWidthMm > twin.sensorWidthMm) kept.map { if (it === twin) lens else it } else kept
    }
