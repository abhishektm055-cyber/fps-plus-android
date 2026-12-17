package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.model.ActiveOptimizationSession
import com.frameboost.app.domain.model.OverlayTelemetrySnapshot
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.model.ThermalLevel
import kotlin.math.roundToInt

/**
 * Pure, stateful accumulator that aggregates 1-second [OverlayTelemetrySnapshot] samples
 * into an honest [SessionReport] when an overlay or optimized gaming session ends.
 *
 * Never fabricates missing FPS or GPU metrics: when no valid samples exist, [fpsAvailableSamplesCount]
 * is `0` and optional fields remain `null` (or empty series).
 */
class ActiveSessionTelemetryAccumulator(
    private val maxSeriesPoints: Int = DEFAULT_MAX_SERIES_POINTS,
) {
    private var packageName: String? = null
    private var gameName: String? = null
    private var profileUsed: PerformanceProfile = PerformanceProfile.BALANCED
    private var startedAtMillis: Long = 0L
    private var lastSampledAtMillis: Long = 0L

    private val fpsSamples = ArrayList<Float>()
    private val lowFpsSamples = ArrayList<Float>()
    private val frameTimeSamples = ArrayList<Float>()
    private val tempSamples = ArrayList<Float>()
    private val gpuLoadSamples = ArrayList<Float>()
    private val ramUsedSamplesMb = ArrayList<Int>()

    private var batteryStartPercent: Int? = null
    private var batteryEndPercent: Int? = null
    private var ramFreedBeforeLaunchMb: Int = 0
    private var thermalThrottled: Boolean = false
    private var displayResolutionLabel: String? = null
    private var displayScaleLabel: String? = null

    private var sbUsed: Boolean = false
    private var sbCyclesRun: Int = 0
    private var sbAppsStopped: Int = 0
    private var sbMbFreedTotal: Int = 0

    private var totalNonSelfSamples: Int = 0

    fun reset() {
        packageName = null
        gameName = null
        profileUsed = PerformanceProfile.BALANCED
        startedAtMillis = 0L
        lastSampledAtMillis = 0L
        fpsSamples.clear()
        lowFpsSamples.clear()
        frameTimeSamples.clear()
        tempSamples.clear()
        gpuLoadSamples.clear()
        ramUsedSamplesMb.clear()
        batteryStartPercent = null
        batteryEndPercent = null
        ramFreedBeforeLaunchMb = 0
        thermalThrottled = false
        displayResolutionLabel = null
        displayScaleLabel = null
        sbUsed = false
        sbCyclesRun = 0
        sbAppsStopped = 0
        sbMbFreedTotal = 0
        totalNonSelfSamples = 0
    }

    fun recordSample(
        snapshot: OverlayTelemetrySnapshot,
        resolvedGameName: String?,
        activeOptimizationSession: ActiveOptimizationSession?,
        isScaledOverride: Boolean?,
        thermalThresholdCelsius: Float,
    ) {
        if (snapshot.skippedSelfMeasurement) return
        val pkg = snapshot.foregroundPackage?.takeIf { it.isNotBlank() } ?: return

        val now = snapshot.sampledAtMillis
        if (packageName == null) {
            packageName = pkg
            gameName = resolvedGameName?.takeIf { it.isNotBlank() } ?: pkg
            startedAtMillis = now
        } else if (packageName == pkg && resolvedGameName != null && gameName == packageName) {
            gameName = resolvedGameName
        }

        if (activeOptimizationSession != null && activeOptimizationSession.packageName == pkg) {
            profileUsed = activeOptimizationSession.profile
            ramFreedBeforeLaunchMb = activeOptimizationSession.optimizationReport.ramFreedMb
        }

        lastSampledAtMillis = maxOf(lastSampledAtMillis, now)
        totalNonSelfSamples += 1

        if (snapshot.fps != null && snapshot.fps.isFinite() && snapshot.fps > 0f && !snapshot.isFpsStale) {
            fpsSamples += snapshot.fps
            snapshot.onePercentLowFps?.takeIf { it.isFinite() && it > 0f }?.let { lowFpsSamples += it }
            snapshot.latestFrameTimeMs?.takeIf { it.isFinite() && it > 0f }?.let { frameTimeSamples += it }
        }

        snapshot.batteryTempCelsius?.takeIf { it.isFinite() }?.let { temp ->
            tempSamples += temp
            if (temp >= thermalThresholdCelsius) {
                thermalThrottled = true
            }
        }
        if (snapshot.thermalLevel == ThermalLevel.SEVERE ||
            snapshot.thermalLevel == ThermalLevel.CRITICAL ||
            snapshot.thermalLevel == ThermalLevel.EMERGENCY
        ) {
            thermalThrottled = true
        }

        snapshot.gpuLoadPercent
            ?.takeIf { it.isFinite() && it in 0f..100f }
            ?.let { gpuLoadSamples += it }

        val totalRam = snapshot.totalRamMb
        val availRam = snapshot.availRamMb
        if (totalRam != null && availRam != null && totalRam >= availRam) {
            ramUsedSamplesMb += (totalRam - availRam).coerceAtLeast(0)
        }

        snapshot.batteryPercent?.let { pct ->
            if (batteryStartPercent == null) batteryStartPercent = pct
            batteryEndPercent = pct
        }

        if (snapshot.displayResolutionLabel != "unavailable") {
            displayResolutionLabel = snapshot.displayDensityDpi?.let { dpi ->
                "${snapshot.displayResolutionLabel}@${dpi}dpi"
            } ?: snapshot.displayResolutionLabel
        }
        if (isScaledOverride != null) {
            displayScaleLabel = if (isScaledOverride) "0.8x" else "1.0x"
        }

        val sb = snapshot.superBoost
        if (sb.enabled || sb.cyclesRun > 0) {
            sbUsed = true
            sbCyclesRun = maxOf(sbCyclesRun, sb.cyclesRun)
            sbAppsStopped = maxOf(sbAppsStopped, sb.totalAppsStopped)
            sbMbFreedTotal = sb.totalMbFreed
        }
    }

    /**
     * Produces a [SessionReport] if meaningful non-self telemetry was captured, else `null`.
     */
    fun buildReport(endedAtMillis: Long): SessionReport? {
        val pkg = packageName ?: return null
        val safeEnd = maxOf(endedAtMillis, lastSampledAtMillis, startedAtMillis)
        val durationMs = (safeEnd - startedAtMillis).coerceAtLeast(0L)
        if (totalNonSelfSamples < MIN_SAMPLES_TO_PERSIST && durationMs < MIN_DURATION_MS_TO_PERSIST) {
            return null
        }

        val avgFps = if (fpsSamples.isNotEmpty()) fpsSamples.average().toFloat() else 0f
        val avgLow = if (lowFpsSamples.isNotEmpty()) lowFpsSamples.average().toFloat() else 0f
        val minFps = fpsSamples.minOrNull()
        val maxFps = fpsSamples.maxOrNull()

        val minTemp = tempSamples.minOrNull() ?: 0f
        val maxTemp = tempSamples.maxOrNull() ?: 0f

        val batStart = batteryStartPercent ?: 0
        val batEnd = batteryEndPercent ?: batStart
        val batDrain = (batStart - batEnd).coerceAtLeast(0)

        val avgRamUsed = if (ramUsedSamplesMb.isNotEmpty()) ramUsedSamplesMb.average().roundToInt() else 0
        val peakRamUsed = ramUsedSamplesMb.maxOrNull() ?: 0

        val avgGpu = if (gpuLoadSamples.isNotEmpty()) gpuLoadSamples.average().toFloat() else null
        val peakGpu = gpuLoadSamples.maxOrNull()

        return SessionReport(
            packageName = pkg,
            gameName = gameName ?: pkg,
            profileUsed = profileUsed,
            startedAtMillis = startedAtMillis,
            endedAtMillis = safeEnd,
            avgFps = avgFps,
            onePercentLowFps = avgLow,
            minTempCelsius = minTemp,
            maxTempCelsius = maxTemp,
            batteryStartPercent = batStart,
            batteryEndPercent = batEnd,
            batteryDrainPercent = batDrain,
            avgRamUsedMb = avgRamUsed,
            peakRamUsedMb = peakRamUsed,
            ramFreedBeforeLaunchMb = ramFreedBeforeLaunchMb,
            thermalThrottled = thermalThrottled,
            fpsSamples = downsample(fpsSamples, maxSeriesPoints),
            tempSamplesCelsius = downsample(tempSamples, maxSeriesPoints),
            minFps = minFps,
            maxFps = maxFps,
            frameTimeSamplesMs = downsample(frameTimeSamples, maxSeriesPoints),
            gpuLoadSamplesPercent = downsample(gpuLoadSamples, maxSeriesPoints),
            avgGpuLoadPercent = avgGpu,
            peakGpuLoadPercent = peakGpu,
            displayResolutionLabel = displayResolutionLabel,
            displayScaleLabel = displayScaleLabel,
            superBoostUsed = sbUsed,
            superBoostCyclesRun = sbCyclesRun,
            superBoostAppsStopped = sbAppsStopped,
            superBoostMbFreedTotal = sbMbFreedTotal,
            fpsAvailableSamplesCount = fpsSamples.size,
        )
    }

    private fun downsample(values: List<Float>, maxPoints: Int): List<Float> {
        if (values.size <= maxPoints || maxPoints <= 0) return values.toList()
        val step = values.size.toDouble() / maxPoints.toDouble()
        val sampled = ArrayList<Float>(maxPoints)
        for (i in 0 until maxPoints) {
            val idx = (i * step).toInt().coerceIn(0, values.lastIndex)
            sampled += values[idx]
        }
        return sampled
    }

    companion object {
        const val DEFAULT_MAX_SERIES_POINTS: Int = 360
        const val MIN_SAMPLES_TO_PERSIST: Int = 2
        const val MIN_DURATION_MS_TO_PERSIST: Long = 3_000L
    }
}
