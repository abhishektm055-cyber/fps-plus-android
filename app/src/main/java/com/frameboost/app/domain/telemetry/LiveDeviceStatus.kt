package com.frameboost.app.domain.telemetry

import com.frameboost.app.domain.model.ThermalLevel

/**
 * Lightweight live device metrics rendered on Home while visible.
 */
data class LiveDeviceStatus(
    val availableRamMb: Int = 0,
    val totalRamMb: Int = 0,
    val batteryPercent: Int? = null,
    val batteryTempCelsius: Float? = null,
    val rawThermalStatus: Int? = null,
    val thermalLevel: ThermalLevel = ThermalLevel.UNAVAILABLE,
    val displayWidthPx: Int? = null,
    val displayHeightPx: Int? = null,
    val displayDensityDpi: Int? = null,
    val isDisplayScaledOverride: Boolean = false,
) {
    val usedRamMb: Int
        get() = (totalRamMb - availableRamMb).coerceAtLeast(0)

    val availRamPercent: Int
        get() = if (totalRamMb > 0) ((availableRamMb * 100f) / totalRamMb).toInt().coerceIn(0, 100) else 0

    val displayLabel: String
        get() = if (displayWidthPx != null && displayHeightPx != null) {
            if (displayDensityDpi != null) {
                "${displayWidthPx}x${displayHeightPx} @ ${displayDensityDpi} dpi"
            } else {
                "${displayWidthPx}x${displayHeightPx}"
            }
        } else {
            "unavailable"
        }
}

/**
 * Injectable reader for live device RAM, battery, thermal, and display metrics.
 */
fun interface LiveDeviceStatusReader {
    suspend fun readStatus(): LiveDeviceStatus
}
