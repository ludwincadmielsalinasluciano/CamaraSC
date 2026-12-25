package com.camarasc.link.domain

/**
 * Cuánto se adelanta el reloj de la PC al del teléfono.
 * De las últimas preguntas confía en la que volvió más rápido: es la que menos esperó en el camino.
 */
class ClockEstimator {
    private data class Sample(
        val roundTripUs: Long,
        val offsetUs: Long,
    )

    private val samples = ArrayDeque<Sample>()

    /** Entrega la diferencia, en microsegundos, después de tomar en cuenta esta respuesta. */
    fun add(
        askedAtUs: Long,
        phoneTimeUs: Long,
        answeredAtUs: Long,
    ): Long {
        val roundTrip = answeredAtUs - askedAtUs
        samples.addLast(Sample(roundTrip, askedAtUs + roundTrip / 2 - phoneTimeUs))
        if (samples.size > WINDOW) samples.removeFirst()
        return samples.minBy { it.roundTripUs }.offsetUs
    }

    private companion object {
        const val WINDOW = 20
    }
}
