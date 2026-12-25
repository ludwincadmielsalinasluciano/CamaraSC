package com.camarasc.control.domain

/** Cuánto esperar antes de volver a abrir un servicio que se cayó. */
class RestartPolicy {
    var restarts = 0
        private set
    private var failuresInARow = 0

    fun delayAfterRunning(ranForMs: Long): Long {
        if (ranForMs >= HEALTHY_MS) failuresInARow = 0
        val delay = delaysMs[failuresInARow.coerceAtMost(delaysMs.lastIndex)]
        failuresInARow++
        restarts++
        return delay
    }

    private companion object {
        const val HEALTHY_MS = 30_000L
        val delaysMs = listOf(200L, 1_000L, 2_000L, 5_000L, 10_000L)
    }
}
