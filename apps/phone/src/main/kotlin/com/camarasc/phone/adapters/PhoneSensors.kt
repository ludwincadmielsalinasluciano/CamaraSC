package com.camarasc.phone.adapters

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.view.OrientationEventListener
import com.camarasc.contracts.PhoneStatus
import com.camarasc.contracts.Thermal
import com.camarasc.phonelink.steadyQuarter

/** Batería, temperatura y en qué posición está el teléfono. */
class PhoneSensors(
    context: Context,
    private val onTurned: () -> Unit,
) {
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    /** De pie = 0; los grados crecen en el sentido del reloj. */
    @Volatile var orientation = 0
        private set

    private val turns =
        object : OrientationEventListener(context) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return // Acostado sobre la mesa: se queda como estaba.
                val steady = steadyQuarter(degrees, orientation)
                if (steady == orientation) return
                orientation = steady
                onTurned()
            }
        }

    fun start() = turns.enable()

    fun stop() = turns.disable()

    fun status() =
        PhoneStatus(
            batteryPercent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
            charging = battery.isCharging,
            thermal = thermal(),
        )

    private fun thermal(): Thermal {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return Thermal.NORMAL
        return when (power.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE, PowerManager.THERMAL_STATUS_LIGHT -> Thermal.NORMAL
            PowerManager.THERMAL_STATUS_MODERATE -> Thermal.WARM
            else -> Thermal.HOT
        }
    }
}
