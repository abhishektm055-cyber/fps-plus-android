package com.frameboost.app.data.telemetry

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.frameboost.app.domain.model.ThermalLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshot of battery charge/temperature and platform thermal status.
 */
data class BatteryAndThermalInfo(
    val batteryPercent: Int?,
    val batteryTempCelsius: Float?,
    val rawThermalStatus: Int?,
    val thermalLevel: ThermalLevel,
)

/**
 * Reads live battery percentage, battery temperature (`EXTRA_TEMPERATURE / 10f`),
 * and `PowerManager.currentThermalStatus` on Android 10 (API 29+).
 */
@Singleton
class ThermalAndBatteryReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun read(): BatteryAndThermalInfo {
        val batteryIntent = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }

        val batteryPercent = batteryIntent?.let { intent ->
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                ((level * 100f) / scale).toInt().coerceIn(0, 100)
            } else {
                null
            }
        }

        val batteryTempCelsius = batteryIntent?.let { intent ->
            val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            if (tenths != Int.MIN_VALUE && tenths > -500 && tenths < 1500) {
                tenths / 10.0f
            } else {
                null
            }
        }

        val rawThermalStatus = readRawThermalStatus()
        val thermalLevel = mapThermalStatus(rawThermalStatus)

        return BatteryAndThermalInfo(
            batteryPercent = batteryPercent,
            batteryTempCelsius = batteryTempCelsius,
            rawThermalStatus = rawThermalStatus,
            thermalLevel = thermalLevel,
        )
    }

    private fun readRawThermalStatus(): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return null
        }
        val powerManager = try {
            context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        } catch (_: Exception) {
            null
        } ?: return null

        return try {
            powerManager.currentThermalStatus
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val RAW_THERMAL_NONE = 0
        const val RAW_THERMAL_LIGHT = 1
        const val RAW_THERMAL_MODERATE = 2
        const val RAW_THERMAL_SEVERE = 3
        const val RAW_THERMAL_CRITICAL = 4
        const val RAW_THERMAL_EMERGENCY = 5
        const val RAW_THERMAL_SHUTDOWN = 6

        /**
         * Maps raw `PowerManager.getCurrentThermalStatus()` integer (`0..6`) to [ThermalLevel].
         */
        fun mapThermalStatus(status: Int?): ThermalLevel = when (status) {
            RAW_THERMAL_NONE -> ThermalLevel.NONE
            RAW_THERMAL_LIGHT -> ThermalLevel.LIGHT
            RAW_THERMAL_MODERATE -> ThermalLevel.MODERATE
            RAW_THERMAL_SEVERE -> ThermalLevel.SEVERE
            RAW_THERMAL_CRITICAL -> ThermalLevel.CRITICAL
            RAW_THERMAL_EMERGENCY -> ThermalLevel.EMERGENCY
            RAW_THERMAL_SHUTDOWN -> ThermalLevel.SHUTDOWN
            else -> ThermalLevel.UNAVAILABLE
        }

        /**
         * Evaluates whether thermal guard should trigger. Triggers ONLY when battery
         * temperature reaches [thresholdCelsius] OR the raw HAL integer [rawThermalStatus]
         * truly reports severe throttling (`>= 3`), never from a mismatched display label.
         */
        fun shouldTriggerThermalGuard(
            batteryTempCelsius: Float?,
            thresholdCelsius: Float,
            rawThermalStatus: Int?,
        ): Boolean {
            val tempExceeded = batteryTempCelsius?.let { !it.isNaN() && it >= thresholdCelsius } ?: false
            val rawSevere = rawThermalStatus != null && rawThermalStatus >= RAW_THERMAL_SEVERE
            return tempExceeded || rawSevere
        }
    }
}
