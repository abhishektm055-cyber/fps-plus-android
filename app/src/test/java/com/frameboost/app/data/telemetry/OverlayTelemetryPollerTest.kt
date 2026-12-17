package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.CpuClusterSummary
import com.frameboost.app.domain.model.GameModeStatus
import com.frameboost.app.domain.model.GameModeType
import com.frameboost.app.domain.model.GpuTelemetry
import com.frameboost.app.domain.model.HardwareProbeSnapshot
import com.frameboost.app.domain.model.ThermalLevel
import com.frameboost.app.domain.optimizer.HardwareTelemetryGateway
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.telemetry.FrameRateSample
import com.frameboost.app.domain.telemetry.FrameRateSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure JVM tests for [OverlayTelemetryPoller] covering self-measurement skip,
 * real telemetry capture, 2s CSV cadence, and target-game exit auto-stop.
 */
class OverlayTelemetryPollerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `skips FrameRateSource when FrameBoost itself is in foreground and does not pollute CSV`() =
        runTest {
            var nowMs = 1_000_000L
            var foregroundPkg: String? = "com.frameboost.app"
            val csvLogger = SessionCsvLogger(tempFolder.newFolder("exports")) { nowMs }
            val fpsSource = CountingFrameRateSource(
                sample = FrameRateSample(
                    fps = 58.5f,
                    onePercentLowFps = 50.0f,
                    frameTimesMs = listOf(17.1f),
                    foregroundPackage = "com.test.game",
                    targetLayer = "SurfaceView[com.test.game/Main]#0",
                    sourceLabel = "SurfaceFlinger",
                    isAvailable = true,
                    detail = "SurfaceFlinger",
                    sampledAtMillis = nowMs,
                ),
            )
            val poller = createPoller(
                foregroundProvider = { foregroundPkg },
                frameRateSource = fpsSource,
                csvLogger = csvLogger,
                clockMillis = { nowMs },
            )

            // Poll while FrameBoost itself is foreground
            val selfResult = poller.pollOnce(trackedGamePackage = null, loggingEnabled = true)
            assertTrue(selfResult.snapshot.skippedSelfMeasurement)
            assertNull(selfResult.snapshot.fps)
            assertEquals("skipped (self)", selfResult.snapshot.fpsSourceLabel)
            assertEquals(0, fpsSource.calls)
            assertFalse(selfResult.csvRowAppended)
            assertEquals(0, csvLogger.rowCount())

            // Switch to real game
            nowMs += 1_000L
            foregroundPkg = "com.test.game"
            val gameResult = poller.pollOnce(trackedGamePackage = null, loggingEnabled = true)
            assertFalse(gameResult.snapshot.skippedSelfMeasurement)
            assertEquals(58.5f, gameResult.snapshot.fps!!, 0.01f)
            assertEquals("SurfaceFlinger", gameResult.snapshot.fpsSourceLabel)
            assertEquals("864x1926", gameResult.snapshot.displayResolutionLabel)
            assertEquals(360, gameResult.snapshot.displayDensityDpi)
            assertEquals(1, fpsSource.calls)
            assertTrue(gameResult.csvRowAppended)
            assertEquals(1, csvLogger.rowCount())

            csvLogger.stopSession()
        }

    @Test
    fun `auto stops cleanly after tracked game exits for grace period`() = runTest {
        var nowMs = 2_000_000L
        var foregroundPkg: String? = "com.test.game"
        val csvLogger = SessionCsvLogger(tempFolder.newFolder("exports2")) { nowMs }
        val fpsSource = CountingFrameRateSource(
            sample = FrameRateSample(
                fps = 60.0f,
                onePercentLowFps = 54.0f,
                frameTimesMs = listOf(16.6f),
                foregroundPackage = null,
                targetLayer = null,
                sourceLabel = "SurfaceFlinger",
                isAvailable = true,
                detail = "ok",
                sampledAtMillis = nowMs,
            ),
        )
        val poller = createPoller(
            foregroundProvider = { foregroundPkg },
            frameRateSource = fpsSource,
            csvLogger = csvLogger,
            clockMillis = { nowMs },
        )

        // Saw target game
        assertFalse(poller.pollOnce("com.test.game", false).shouldStopForGameExit)

        // Exited to launcher for 4 polls -> still within grace period
        foregroundPkg = "com.sec.android.app.launcher"
        repeat(OverlayTelemetryPoller.GAME_EXIT_GRACE_POLLS - 1) {
            nowMs += 1_000L
            assertFalse(poller.pollOnce("com.test.game", false).shouldStopForGameExit)
        }

        // 5th consecutive poll off-game -> triggers clean stop
        nowMs += 1_000L
        assertTrue(poller.pollOnce("com.test.game", false).shouldStopForGameExit)
    }

    private fun createPoller(
        foregroundProvider: () -> String?,
        frameRateSource: FrameRateSource,
        csvLogger: SessionCsvLogger,
        clockMillis: () -> Long,
    ): OverlayTelemetryPoller = OverlayTelemetryPoller(
        selfPackageName = "com.frameboost.app",
        foregroundResolver = ForegroundPackageResolver { foregroundProvider() },
        frameRateSource = frameRateSource,
        hardwareTelemetryGateway = object : HardwareTelemetryGateway {
            override suspend fun probeHardware() = HardwareProbeSnapshot(
                clusters = readCpuClusters(),
                totalCoresDetected = 8,
                readableCoreCount = 8,
                gpu = readGpuTelemetry(),
                gameMode = readGameModeStatus(),
                sysfsProbes = emptyList(),
                capturedAtMillis = clockMillis(),
            )

            override suspend fun readCpuClusters() = listOf(
                CpuClusterSummary(
                    clusterIndex = 0,
                    maxFreqMhz = 2000,
                    coreIndices = listOf(0, 1, 2, 3, 4, 5),
                    currentFreqsMhz = List(6) { 1400 },
                    avgCurrentFreqMhz = 1400,
                    governor = "energy_aware",
                ),
            )

            override suspend fun readGpuTelemetry() = GpuTelemetry(
                loadPercent = null,
                clockMhz = 572,
                sourcePath = null,
                isAvailable = false,
            )

            override fun readGameModeStatus() = GameModeStatus(
                mode = GameModeType.STANDARD,
                apiSupported = true,
                detail = "Standard",
            )
        },
        displayReader = {
            ActiveDisplayInfo(
                widthPx = 864,
                heightPx = 1926,
                densityDpi = 360,
                isOverride = true,
            )
        },
        thermalReader = {
            BatteryAndThermalInfo(
                batteryPercent = 82,
                batteryTempCelsius = 39.4f,
                rawThermalStatus = 1,
                thermalLevel = ThermalLevel.LIGHT,
            )
        },
        settingsRepository = object : SettingsRepository {
            private val flow = MutableStateFlow(AppSettings())
            override fun observeSettings(): Flow<AppSettings> = flow.asStateFlow()
            override suspend fun getSettings(): AppSettings = flow.value
            override suspend fun setThermalThresholdCelsius(thresholdCelsius: Float) {}
            override suspend fun setAutoLowerBrightnessOnThermal(enabled: Boolean) {}
            override suspend fun setOverlayEnabled(enabled: Boolean) {}
            override suspend fun setOverlayExpandedByDefault(expanded: Boolean) {}
            override suspend fun setOnboardingCompleted(completed: Boolean) {}
            override suspend fun setAdvancedModeEnabled(enabled: Boolean) {}
            override suspend fun setDefaultAnimationScale(scale: Float) {}
        },
        csvLogger = csvLogger,
        clockMillis = clockMillis,
    )

    private class CountingFrameRateSource(
        private val sample: FrameRateSample,
    ) : FrameRateSource {
        override val isPrivileged: Boolean = true
        var calls: Int = 0
            private set

        override suspend fun sampleFrameRate(targetPackage: String?): FrameRateSample {
            calls += 1
            return sample.copy(foregroundPackage = targetPackage ?: sample.foregroundPackage)
        }
    }
}
