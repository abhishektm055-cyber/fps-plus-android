package com.frameboost.app.domain.model

import com.frameboost.app.domain.superboost.SuperBoostState

/**
 * Normalized thermal severity mapped from Android `PowerManager.getCurrentThermalStatus()`
 * on API 29+ (`0=Normal`, `1=Light`, `2=Moderate`, `3=Severe`, `4=Critical`,
 * `5=Emergency`, `6=Shutdown`, `UNAVAILABLE` on API 24-28).
 */
enum class ThermalLevel(val label: String) {
    NONE("Normal"),
    LIGHT("Light"),
    MODERATE("Moderate"),
    SEVERE("Severe"),
    CRITICAL("Critical"),
    EMERGENCY("Emergency"),
    SHUTDOWN("Shutdown"),
    UNAVAILABLE("N/A (<API 29)"),
}

/**
 * Snapshot of live device and frame-rate metrics displayed by the overlay HUD
 * and optionally logged to CSV every 2 seconds.
 */
data class OverlayTelemetrySnapshot(
    val foregroundPackage: String? = null,
    val skippedSelfMeasurement: Boolean = false,
    val fps: Float? = null,
    val onePercentLowFps: Float? = null,
    val latestFrameTimeMs: Float? = null,
    val isFpsStale: Boolean = false,
    val fpsSourceLabel: String = "unavailable",
    val unavailableReason: String? = null,
    val targetLayer: String? = null,
    val displayResolutionLabel: String = "unavailable",
    val displayDensityDpi: Int? = null,
    val gpuLoadPercent: Float? = null,
    val gpuClockMhz: Int? = null,
    val cpuClusters: List<CpuClusterSummary> = emptyList(),
    val batteryPercent: Int? = null,
    val batteryTempCelsius: Float? = null,
    val rawThermalStatus: Int? = null,
    val thermalLevel: ThermalLevel = ThermalLevel.UNAVAILABLE,
    val thermalThresholdExceeded: Boolean = false,
    val availRamMb: Int? = null,
    val totalRamMb: Int? = null,
    val superBoost: SuperBoostState = SuperBoostState(),
    val sampledAtMillis: Long = 0L,
)

/**
 * Visibility configuration controlling which metric rows appear in the floating HUD.
 */
data class OverlayMetricVisibility(
    val showFps: Boolean = true,
    val showOnePercentLow: Boolean = true,
    val showFrameTime: Boolean = true,
    val showRam: Boolean = true,
    val showCpu: Boolean = true,
    val showGpu: Boolean = true,
    val showBatteryTemp: Boolean = true,
    val showThermalStatus: Boolean = true,
)

/**
 * Observable runtime status of `PerformanceOverlayService`.
 */
data class OverlayServiceState(
    val isRunning: Boolean = false,
    val isLoggingSession: Boolean = false,
    val activeCsvPath: String? = null,
    val loggedRowCount: Int = 0,
    val latestTelemetry: OverlayTelemetrySnapshot? = null,
    val superBoost: SuperBoostState = SuperBoostState(),
    val metricVisibility: OverlayMetricVisibility = OverlayMetricVisibility(),
    val lastError: String? = null,
)
