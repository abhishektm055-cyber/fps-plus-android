package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionReportCsvExporterTest {

    @Test
    fun `history csv escapes special characters and prints unavailable for missing telemetry`() {
        val report = SessionReport(
            id = 7L,
            packageName = "com.test.rpg",
            gameName = "Quest, \"Redux\"",
            profileUsed = PerformanceProfile.BALANCED,
            startedAtMillis = 1_700_000_000_000L,
            endedAtMillis = 1_700_000_060_000L,
            avgFps = 0f,
            onePercentLowFps = 0f,
            minTempCelsius = 31.0f,
            maxTempCelsius = 33.5f,
            batteryStartPercent = 80,
            batteryEndPercent = 79,
            batteryDrainPercent = 1,
            avgRamUsedMb = 3100,
            peakRamUsedMb = 3300,
            ramFreedBeforeLaunchMb = 90,
            thermalThrottled = false,
            avgGpuLoadPercent = null,
            fpsAvailableSamplesCount = 0,
        )

        val csv = SessionReportCsvExporter.formatHistoryCsv(listOf(report))
        assertTrue(csv.contains("\"Quest, \"\"Redux\"\"\""))
        assertTrue(csv.contains(",unavailable,unavailable,unavailable,unavailable,"))
        assertTrue(csv.contains(",BALANCED,"))
    }

    @Test
    fun `single session csv includes time series sample rows`() {
        val report = SessionReport(
            id = 9L,
            packageName = "com.supercell.clashroyale",
            gameName = "Clash Royale",
            profileUsed = PerformanceProfile.MAX_PERFORMANCE,
            startedAtMillis = 1_000L,
            endedAtMillis = 4_000L,
            avgFps = 59.0f,
            onePercentLowFps = 50.0f,
            minTempCelsius = 32.0f,
            maxTempCelsius = 33.0f,
            batteryStartPercent = 85,
            batteryEndPercent = 84,
            batteryDrainPercent = 1,
            avgRamUsedMb = 4000,
            peakRamUsedMb = 4200,
            ramFreedBeforeLaunchMb = 120,
            thermalThrottled = false,
            fpsSamples = listOf(58.5f, 59.5f),
            frameTimeSamplesMs = listOf(17.1f, 16.8f),
            tempSamplesCelsius = listOf(32.0f, 33.0f),
            gpuLoadSamplesPercent = listOf(55.0f, 61.0f),
            avgGpuLoadPercent = 58.0f,
            fpsAvailableSamplesCount = 2,
        )

        val csv = SessionReportCsvExporter.formatSingleSessionCsv(report)
        assertTrue(csv.contains("sample_index,fps,frame_time_ms,temp_c,gpu_load_pct"))
        assertTrue(csv.contains("0,58.50,17.10,32.00,55.00"))
        assertTrue(csv.contains("1,59.50,16.80,33.00,61.00"))
    }
}
