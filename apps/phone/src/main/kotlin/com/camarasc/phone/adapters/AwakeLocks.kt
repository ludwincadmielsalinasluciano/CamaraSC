package com.camarasc.phone.adapters

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager

/** Mientras se transmite, ni el WiFi ni el procesador se duermen aunque se apague la pantalla. */
class AwakeLocks(
    context: Context,
) {
    private val wifi = createWifiLock(context)
    private val processor =
        context
            .getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CamaraSC:transmision")
            .apply { setReferenceCounted(false) }

    // Se suelta en release(); el límite es por si la app muriera sin llamarlo.
    @SuppressLint("WakelockTimeout")
    fun acquire() {
        wifi.acquire()
        processor.acquire(LONGEST_SHOW_MS)
    }

    fun release() {
        if (wifi.isHeld) wifi.release()
        if (processor.isHeld) processor.release()
    }

    private fun createWifiLock(context: Context): WifiManager.WifiLock {
        val manager = context.applicationContext.getSystemService(WifiManager::class.java)
        val mode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
        return manager.createWifiLock(mode, "CamaraSC:transmision").apply { setReferenceCounted(false) }
    }

    private companion object {
        const val LONGEST_SHOW_MS = 12 * 60 * 60 * 1000L
    }
}
