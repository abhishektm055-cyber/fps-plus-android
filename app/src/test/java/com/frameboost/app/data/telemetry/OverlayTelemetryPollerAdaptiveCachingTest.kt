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
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayTelemetryPollerAdaptiveCachingTest {

    @Test
    fun `throttles cpu gpu and thermal ram readers while propagating hadDisplayOverride`() = runTest {
        var nowMs = 1_000L
        var cpuCalls = 0
        var gpuCalls = 0
        var thermalCalls = 0
        var availRamCalls = 0
        var totalRamCalls = 0
        var displayOverride = true
        var settingsCalls = 0

        val hardwareGateway = object : HardwareTelemetryGateway {
            override suspend fun probeHardware(): HardwareProbeSnapshot =
                HardwareProbeSnapshot(
                    clusters = emptyList(),
                    totalCoresDetected = 8,
                    readableCoreCount = 0,
                    gpu = GpuTelemetry(42f, 600, "/sys/fake", isAvailable = true),
                    gameMode = GameModeStatus(GameModeType.STANDARD, apiSupported = true, detail = "standard"),
                    sysfsProbes = emptyList(),
                    capturedAtMillis = nowMs,
                )

            override suspend fun readCpuClusters(): List<CpuClusterSummary> {
                cpuCalls += 1
                return emptyList()
            }

            override suspend fun readGpuTelemetry(): GpuTelemetry {
                gpuCalls += 1
                return GpuTelemetry(
                    loadPercent = 42f,
                    clockMhz = 600,
                    sourcePath = "/sys/fake",
                    isAvailable = true,
                )
            }

            override fun readGameModeStatus(): GameModeStatus =
                GameModeStatus(GameModeType.STANDARD, apiSupported = true, detail = "standard")
        }

        val frameRateSource = object : FrameRateSource {
            override val isPrivileged: Boolean = true
            override suspend fun sampleFrameRate(targetPackage: String?): FrameRateSample =
                FrameRateSample(
                    fps = 59.5f,
                    onePercentLowFps = 52.0f,
                    frameTimesMs = listOf(16.7f, 16.8f),
                    foregroundPackage = "com.supercell.clashroyale",
                    targetLayer = "SurfaceView",
                    sourceLabel = "SurfaceFlinger latency",
                    isAvailable = true,
                    detail = "ok",
                    sampledAtMillis = nowMs,
                )
        }

        val settingsRepo = object : SettingsRepository {
            private val flow = MutableStateFlow(AppSettings())
            override fun observeSettings(): Flow<AppSettings> = flow.asStateFlow()
            override suspend fun getSettings(): AppSettings {
                settingsCalls += 1
                return flow.value
            }

            override suspend fun setThermalThresholdCelsius(thresholdCelsius: Float) {}
            override suspend fun setAutoLowerBrightnessOnThermal(enabled: Boolean) {}
            override suspend fun setOverlayEnabled(enabled: Boolean) {}
            override suspend fun setOverlayExpandedByDefault(expanded: Boolean) {}
            override suspend fun setOnboardingCompleted(completed: Boolean) {}
            override suspend fun setAdvancedModeEnabled(enabled: Boolean) {}
            override suspend fun setDefaultAnimationScale(scale: Float) {}
        }

        val tempExportsDir: File = Files.createTempDirectory("fb_poller_test").toFile()
        try {
            val poller = OverlayTelemetryPoller(
                selfPackageName = "com.frameboost.app",
                foregroundResolver = ForegroundPackageResolver { "com.supercell.clashroyale" },
                frameRateSource = frameRateSource,
                hardwareTelemetryGateway = hardwareGateway,
                displayReader = {
                    ActiveDisplayInfo(
                        widthPx = if (displayOverride) 864 else 1080,
                        heightPx = if (displayOverride) 1926 else 2408,
                        densityDpi = if (displayOverride) 360 else 450,
                        isOverride = displayOverride,
                    )
                },
                thermalReader = {
                    thermalCalls += 1
                    BatteryAndThermalInfo(
                        batteryPercent = 80,
                        batteryTempCelsius = 35.0f,
                        rawThermalStatus = 0,
                        thermalLevel = ThermalLevel.NONE,
                    )
                },
                settingsRepository = settingsRepo,
                csvLogger = SessionCsvLogger(exportsDir = tempExportsDir, clockMillis = { nowMs }),
                clockMillis = { nowMs },
                availRamReader = {
                    availRamCalls += 1
                    3_200
                },
                totalRamReader = {
                    totalRamCalls += 1
                    8_192
                },
            )

            // t = 1_000ms: initial poll populates all caches
            val r1 = poller.pollOnce(trackedGamePackage = "com.supercell.clashroyale", loggingEnabled = false)
            assertEquals(1, cpuCalls)
            assertEquals(1, gpuCalls)
            assertEquals(1, thermalCalls)
            assertEquals(1, availRamCalls)
            assertEquals(1, totalRamCalls)
            assertEquals(1, settingsCalls)
            assertTrue(r1.hadDisplayOverride == true)

            // t = 2_000ms (+1s): within 2s CPU/GPU, 3s Thermal/RAM, and 5s settings intervals
            nowMs = 2_000L
            displayOverride = false
            val r2 = poller.pollOnce(trackedGamePackage = "com.supercell.clashroyale", loggingEnabled = false)
            assertEquals(1, cpuCalls)
            assertEquals(1, gpuCalls)
            assertEquals(1, thermalCalls)
            assertEquals(1, availRamCalls)
            assertEquals(1, totalRamCalls)
            assertEquals(1, settingsCalls)
            assertFalse(r2.hadDisplayOverride == true)

            // t = 3_000ms (+2s since t=1s): CPU/GPU refreshes, Thermal/RAM still cached
            nowMs = 3_000L
            poller.pollOnce(trackedGamePackage = "com.supercell.clashroyale", loggingEnabled = false)
            assertEquals(2, cpuCalls)
            assertEquals(2, gpuCalls)
            assertEquals(1, thermalCalls)
            assertEquals(1, availRamCalls)
            assertEquals(1, totalRamCalls)

            // t = 4_000ms (+3s since t=1s): Thermal/RAM refreshes; totalRamReader stays cached at 1 call
            nowMs = 4_000L
            poller.pollOnce(trackedGamePackage = "com.supercell.clashroyale", loggingEnabled = false)
            assertEquals(2, cpuCalls)
            assertEquals(2, gpuCalls)
            assertEquals(2, thermalCalls)
            assertEquals(2, availRamCalls)
            assertEquals(1, totalRamCalls)
            assertEquals(1, settingsCalls)

            // t = 6_000ms (+5s since t=1s): Settings refreshes
            nowMs = 6_000L
            poller.pollOnce(trackedGamePackage = "com.supercell.clashroyale", loggingEnabled = false)
            assertEquals(2, settingsCalls)
        } finally {
            tempExportsDir.deleteRecursively()
        }
    }
}
