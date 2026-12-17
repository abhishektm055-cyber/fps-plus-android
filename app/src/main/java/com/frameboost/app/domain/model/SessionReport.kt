package com.frameboost.app.domain.model

/**
 * Immutable telemetry summary captured for a completed gaming session.
 */
data class SessionReport(
    val id: Long = 0L,
    val packageName: String,
    val gameName: String,
    val profileUsed: PerformanceProfile,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val avgFps: Float,
    val onePercentLowFps: Float,
    val minTempCelsius: Float,
    val maxTempCelsius: Float,
    val batteryStartPercent: Int,
    val batteryEndPercent: Int,
    val batteryDrainPercent: Int,
    val avgRamUsedMb: Int,
    val peakRamUsedMb: Int,
    val ramFreedBeforeLaunchMb: Int,
    val thermalThrottled: Boolean,
    val fpsSamples: List<Float> = emptyList(),
    val tempSamplesCelsius: List<Float> = emptyList(),
    val minFps: Float? = null,
    val maxFps: Float? = null,
    val frameTimeSamplesMs: List<Float> = emptyList(),
    val gpuLoadSamplesPercent: List<Float> = emptyList(),
    val avgGpuLoadPercent: Float? = null,
    val peakGpuLoadPercent: Float? = null,
    val displayResolutionLabel: String? = null,
    val displayScaleLabel: String? = null,
    val superBoostUsed: Boolean = false,
    val superBoostCyclesRun: Int = 0,
    val superBoostAppsStopped: Int = 0,
    val superBoostMbFreedTotal: Int = 0,
    val fpsAvailableSamplesCount: Int = fpsSamples.size,
) {
    /**
     * Non-negative session duration in milliseconds.
     */
    val durationMillis: Long
        get() = (endedAtMillis - startedAtMillis).coerceAtLeast(0L)

    /**
     * Returns `true` when real FPS telemetry samples were captured during the session.
     */
    val hasFpsData: Boolean
        get() = fpsAvailableSamplesCount > 0 || fpsSamples.isNotEmpty()
}
