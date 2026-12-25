package com.camarasc.phonelink

import kotlin.math.abs

/**
 * Pasa la hora de los cuadros al reloj del teléfono que conoce la PC.
 * Según el modelo, la cámara marca sus cuadros con un reloj que cuenta el tiempo dormido o con uno que no;
 * se reconoce cuál es porque un cuadro recién salido siempre es de hace un instante.
 */
class CaptureClock {
    private var offsetUs: Long? = null

    fun toPhoneClock(
        captureUs: Long,
        phoneClockUs: Long,
        sinceBootUs: Long,
    ): Long {
        val offset =
            offsetUs ?: (if (abs(sinceBootUs - captureUs) < abs(phoneClockUs - captureUs)) phoneClockUs - sinceBootUs else 0)
                .also { offsetUs = it }
        return captureUs + offset
    }
}
