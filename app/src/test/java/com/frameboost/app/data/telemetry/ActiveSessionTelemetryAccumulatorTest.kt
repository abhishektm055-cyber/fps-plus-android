package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.model.ActiveOptimizationSession
import com.frameboost.app.domain.model.OptimizationReport
import com.frameboost.app.domain.model.OverlayTelemetrySnapshot
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.ThermalLevel
import com.frameboost.app.domain.model.TweakOutcome
import com.frameboost.app.domain.superboost.SuperBoostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveSessionTelemetryAccumulatorTest {

    @Test
    fun `accumulates real telemetry and Super Boost totals into honest SessionReport`() {
        val accumulator = ActiveSessionTelemetryAccumulator()
        val session = ActiveOptimizationSession(
            sessionId = "s1",
            packageName = "com.supercell.clashroyale",
            gameName = "Clash Royale",
            profile = PerformanceProfile.MAX_PERFORMANCE,
            keepScreenOnRequested = true,
            startedAtMillis = 1_000L,
            optimizationReport = OptimizationReport(
                sessionId = "s1",
                packageName = "com.supercell.clashroyale",
                gameName = "Clash Royale",
                profileUsed = PerformanceProfile.MAX_PERFORMANCE,
                ramBeforeMb = 2500,
                ramAfterMb = 2640,
                ramFreedMb = 140,
                processesTrimmedCount = 3,
                ownCacheClearedKb = 100L,
                storageHealth = StorageHealth.fromBytes(100_000L, 40_000L),
                dndOutcome = TweakOutcome.APPLIED,
                brightnessOutcome = TweakOutcome.APPLIED,
                keepScreenOnRequested = true,
                missingPermissions = emptyList(),
                userPrompts = emptyList(),
                executedAtMillis = 1_000L,
            ),
        )

        accumulator.recordSample(
            snapshot = OverlayTelemetrySnapshot(
                foregroundPackage = "com.supercell.clashroyale",
                fps = 58.0f,
                onePercentLowFps = 48.0f,
                latestFrameTimeMs = 17.2f,
                displayResolutionLabel = "864x1926",
                displayDensityDpi = 360,
                gpuLoadPercent = 65.0f,
                batteryPercent = 82,
                batteryTempCelsius = 32.0f,
                thermalLevel = ThermalLevel.LIGHT,
                availRamMb = 2600,
                totalRamMb = 7400,
                superBoost = SuperBoostState(
                    enabled = true,
                    cyclesRun = 1,
                    totalAppsStopped = 2,
                    totalMbFreed = 95,
                ),
                sampledAtMillis = 2_000L,
            ),
            resolvedGameName = "Clash Royale",
            activeOptimizationSession = session,
            isScaledOverride = true,
            thermalThresholdCelsius = 42.0f,
        )
        accumulator.recordSample(
            snapshot = OverlayTelemetrySnapshot(
                foregroundPackage = "com.supercell.clashroyale",
                fps = 60.0f,
                onePercentLowFps = 52.0f,
                latestFrameTimeMs = 16.6f,
                displayResolutionLabel = "864x1926",
                displayDensityDpi = 360,
                gpuLoadPercent = 75.0f,
                batteryPercent = 80,
                batteryTempCelsius = 34.0f,
                thermalLevel = ThermalLevel.MODERATE,
                availRamMb = 2400,
                totalRamMb = 7400,
                superBoost = SuperBoostState(
                    enabled = true,
                    cyclesRun = 2,
                    totalAppsStopped = 4,
                    totalMbFreed = 135,
                ),
                sampledAtMillis = 6_000L,
            ),
            resolvedGameName = "Clash Royale",
            activeOptimizationSession = session,
            isScaledOverride = true,
            thermalThresholdCelsius = 42.0f,
        )

        val report = accumulator.buildReport(endedAtMillis = 8_000L)
        assertNotNull(report)
        report!!
        assertTrue(report.hasFpsData)
        assertEquals(2, report.fpsAvailableSamplesCount)
        assertEquals(59.0f, report.avgFps, 0.01f)
        assertEquals(50.0f, report.onePercentLowFps, 0.01f)
        assertEquals(58.0f, report.minFps!!, 0.01f)
        assertEquals(60.0f, report.maxFps!!, 0.01f)
        assertEquals(70.0f, report.avgGpuLoadPercent!!, 0.01f)
        assertEquals(75.0f, report.peakGpuLoadPercent!!, 0.01f)
        assertEquals(140, report.ramFreedBeforeLaunchMb)
        assertEquals("0.8x", report.displayScaleLabel)
        assertEquals("864x1926@360dpi", report.displayResolutionLabel)
        assertTrue(report.superBoostUsed)
        assertEquals(2, report.superBoostCyclesRun)
        assertEquals(4, report.superBoostAppsStopped)
        assertEquals(135, report.superBoostMbFreedTotal)
        assertEquals(2, report.batteryDrainPercent)
    }

    @Test
    fun `missing FPS and GPU telemetry stays honestly marked unavailable`() {
        val accumulator = ActiveSessionTelemetryAccumulator()
        repeat(3) { idx ->
            accumulator.recordSample(
                snapshot = OverlayTelemetrySnapshot(
                    foregroundPackage = "com.game.nogpu",
                    fps = null,
                    onePercentLowFps = null,
                    gpuLoadPercent = null,
                    batteryTempCelsius = 33.0f,
                    availRamMb = 2000,
                    totalRamMb = 4000,
                    sampledAtMillis = 1_000L + idx * 1_000L,
                ),
                resolvedGameName = "No Shizuku Game",
                activeOptimizationSession = null,
                isScaledOverride = false,
                thermalThresholdCelsius = 42.0f,
            )
        }

        val report = accumulator.buildReport(5_000L)
        assertNotNull(report)
        report!!
        assertFalse(report.hasFpsData)
        assertEquals(0, report.fpsAvailableSamplesCount)
        assertNull(report.minFps)
        assertNull(report.maxFps)
        assertNull(report.avgGpuLoadPercent)
        assertEquals("1.0x", report.displayScaleLabel)
    }

    @Test
    fun `rejects out-of-range raw GPU load readings instead of clamping or fabricating`() {
        val accumulator = ActiveSessionTelemetryAccumulator()
        listOf(-5.0f, 108.0f).forEachIndexed { idx, rawGpu ->
            accumulator.recordSample(
                snapshot = OverlayTelemetrySnapshot(
                    foregroundPackage = "com.game.badgpu",
                    gpuLoadPercent = rawGpu,
                    batteryTempCelsius = 32.0f,
                    availRamMb = 2000,
                    totalRamMb = 4000,
                    sampledAtMillis = 1_000L + idx * 1_500L,
                ),
                resolvedGameName = "Bad GPU Sysfs",
                activeOptimizationSession = null,
                isScaledOverride = false,
                thermalThresholdCelsius = 42.0f,
            )
        }
        val report = accumulator.buildReport(5_000L)
        assertNotNull(report)
        report!!
        assertEquals(emptyList<Float>(), report.gpuLoadSamplesPercent)
        assertNull(report.avgGpuLoadPercent)
        assertNull(report.peakGpuLoadPercent)
    }

    @Test
    fun `ignores skipped self measurement and returns null when too short`() {
        val accumulator = ActiveSessionTelemetryAccumulator()
        accumulator.recordSample(
            snapshot = OverlayTelemetrySnapshot(
                foregroundPackage = "com.frameboost.app",
                skippedSelfMeasurement = true,
                fps = 60f,
                sampledAtMillis = 1_000L,
            ),
            resolvedGameName = null,
            activeOptimizationSession = null,
            isScaledOverride = null,
            thermalThresholdCelsius = 42.0f,
        )
        assertNull(accumulator.buildReport(1_500L))
    }
}
