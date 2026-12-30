package com.camarasc.phonelink

/**
 * Nota cuando el teléfono no alcanza los cuadros por segundo pedidos. Se le pregunta una vez por segundo. Perder uno de
 * cada veinte apenas se ve, pero significa que los cuadros hacen fila: en el Galaxy A34 suma 200 ms de retraso.
 */
class SpeedWatch {
    private val lastSeconds = ArrayDeque<Int>()
    private var slow = false

    /** Los peores y los mejores segundos no cuentan: un tropiezo, como girar el teléfono, no es ir lento. */
    fun isSlow(
        fps: Int,
        wanted: Int,
    ): Boolean {
        lastSeconds += fps
        if (lastSeconds.size > WINDOW_S) lastSeconds.removeFirst()
        if (lastSeconds.size == WINDOW_S) {
            val usual = lastSeconds.sorted().subList(IGNORED, WINDOW_S - IGNORED).average()
            slow = usual < wanted * if (slow) RECOVERED else ENOUGH
        }
        return slow
    }

    fun reset() {
        lastSeconds.clear()
        slow = false
    }

    private companion object {
        const val WINDOW_S = 10
        const val IGNORED = 2
        const val ENOUGH = 0.97
        const val RECOVERED = 0.985
    }
}
