package com.camarasc.phonelink

/** Baja la calidad cuando la red no alcanza y la sube poco a poco cuando se calma. */
class BitrateGovernor(
    targetKbps: Int,
) {
    var currentKbps = targetKbps
        private set
    private var targetKbps = targetKbps
    private var lastChangeUs = 0L

    fun retarget(kbps: Int) {
        targetKbps = kbps
        currentKbps = kbps
    }

    /** Verdadero si hay que aplicar una calidad nueva. */
    fun onOverflow(nowUs: Long): Boolean = change(nowUs, (currentKbps * DOWN_PERCENT / WHOLE).coerceAtLeast(minOf(MIN_KBPS, targetKbps)))

    fun onCalm(nowUs: Long): Boolean {
        if (nowUs - lastChangeUs < CALM_US) return false
        return change(nowUs, (currentKbps * UP_PERCENT / WHOLE).coerceAtMost(targetKbps))
    }

    private fun change(
        nowUs: Long,
        kbps: Int,
    ): Boolean {
        lastChangeUs = nowUs
        return (kbps != currentKbps).also { currentKbps = kbps }
    }

    private companion object {
        const val MIN_KBPS = 1_000
        const val WHOLE = 100
        const val DOWN_PERCENT = 70
        const val UP_PERCENT = 115
        const val CALM_US = 5_000_000L
    }
}
