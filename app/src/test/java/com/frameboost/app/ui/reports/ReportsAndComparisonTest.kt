package com.frameboost.app.ui.reports

import com.frameboost.app.data.telemetry.SessionReportCsvExporter
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsAndComparisonTest {

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `ReportsViewModel filters by game or search and tracks compare pair selection`() = runTest {
        val d = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(d)
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = d
            override val io: CoroutineDispatcher = d
            override val default: CoroutineDispatcher = d
        }
        val r1 = sampleReport(id = 1L, pkg = "com.clash", name = "Clash Royale", scale = "1.0x", started = 1_000L)
        val r2 = sampleReport(id = 2L, pkg = "com.clash", name = "Clash Royale", scale = "0.8x", started = 2_000L)
        val r3 = sampleReport(id = 3L, pkg = "com.rocket", name = "Rocket 2D", scale = "1.0x", started = 3_000L)

        val repo = FakeReportRepo(listOf(r1, r2, r3))
        val vm = ReportsViewModel(repo, SessionReportCsvExporter(), dispatchers)
        runCurrent()

        assertEquals(listOf(3L, 2L, 1L), vm.uiState.value.visibleReports.map { it.id })
        vm.onSelectGameFilter("com.clash")
        assertEquals(listOf(2L, 1L), vm.uiState.value.visibleReports.map { it.id })
        vm.onSearchQueryChanged("0.8x")
        assertEquals(listOf(2L), vm.uiState.value.visibleReports.map { it.id })

        vm.onSelectGameFilter(null)
        vm.onSearchQueryChanged("")
        vm.toggleCompareMode()
        vm.toggleSessionForCompare(1L)
        vm.toggleSessionForCompare(2L)
        assertEquals(listOf(1L, 2L), vm.uiState.value.selectedForCompareIds)
    }

    @Test
    fun `SessionComparisonMetrics computes deltas when present and emits warnings on mismatches or missing telemetry`() {
        val baseline = sampleReport(
            id = 1L,
            pkg = "com.clash",
            name = "Clash Royale",
            scale = "1.0x",
            started = 0L,
            ended = 60_000L,
            avgFps = 54.0f,
            low1 = 42.0f,
            avgGpu = 86.0f,
            frameTimes = listOf(18.0f, 22.0f),
        )
        val scaled = sampleReport(
            id = 2L,
            pkg = "com.clash",
            name = "Clash Royale",
            scale = "0.8x",
            started = 0L,
            ended = 180_000L,
            avgFps = 59.5f,
            low1 = 51.0f,
            avgGpu = 61.0f,
            frameTimes = listOf(16.7f, 16.9f),
        )

        val metrics = SessionComparisonMetrics.compute(baseline, scaled)
        assertEquals(5.5f, metrics.avgFpsDelta!!, 0.01f)
        assertEquals(9.0f, metrics.onePercentLowDelta!!, 0.01f)
        assertEquals(-25.0f, metrics.avgGpuLoadDeltaPercent!!, 0.01f)
        assertTrue(metrics.conditionWarnings.any { it.contains("display scale") })
        assertTrue(metrics.conditionWarnings.any { it.contains("lengths differ") })

        val unavailableFps = scaled.copy(fpsAvailableSamplesCount = 0, fpsSamples = emptyList(), avgGpuLoadPercent = null)
        val missingMetrics = SessionComparisonMetrics.compute(baseline, unavailableFps)
        assertNull(missingMetrics.avgFpsDelta)
        assertNull(missingMetrics.onePercentLowDelta)
        assertNull(missingMetrics.avgGpuLoadDeltaPercent)
        assertTrue(missingMetrics.conditionWarnings.any { it.contains("FPS telemetry is unavailable") })
    }

    @Test
    fun `SessionComparisonMetrics keeps displayed duration delta consistent with truncated seconds`() {
        // Displayed as 15s vs 14s; raw millisecond diff is 1800ms, but displayed delta must be -1s
        val runA = sampleReport(id = 1L, pkg = "com.clash", name = "Clash Royale", scale = "1.0x", started = 0L, ended = 15_900L)
        val runB = sampleReport(id = 2L, pkg = "com.clash", name = "Clash Royale", scale = "1.0x", started = 0L, ended = 14_100L)

        val metrics = SessionComparisonMetrics.compute(runA, runB)
        assertEquals(-1L, metrics.durationDeltaSeconds)
        assertEquals("-1s", SessionComparisonMetrics.formatSignedDurationDelta(metrics.durationDeltaSeconds))
        assertTrue(metrics.conditionWarnings.any { it.contains("under 30s") })
    }

    private fun sampleReport(
        id: Long,
        pkg: String,
        name: String,
        scale: String,
        started: Long,
        ended: Long = started + 60_000L,
        avgFps: Float = 59f,
        low1: Float = 50f,
        avgGpu: Float? = 60f,
        frameTimes: List<Float> = listOf(16.6f, 17.0f),
    ) = SessionReport(
        id = id,
        packageName = pkg,
        gameName = name,
        profileUsed = PerformanceProfile.BALANCED,
        startedAtMillis = started,
        endedAtMillis = ended,
        avgFps = avgFps,
        onePercentLowFps = low1,
        minTempCelsius = 31.0f,
        maxTempCelsius = 33.5f,
        batteryStartPercent = 80,
        batteryEndPercent = 79,
        batteryDrainPercent = 1,
        avgRamUsedMb = 4200,
        peakRamUsedMb = 4400,
        ramFreedBeforeLaunchMb = 100,
        thermalThrottled = false,
        frameTimeSamplesMs = frameTimes,
        avgGpuLoadPercent = avgGpu,
        displayScaleLabel = scale,
        fpsAvailableSamplesCount = 60,
    )

    private class FakeReportRepo(initial: List<SessionReport>) : SessionReportRepository {
        private val flow = MutableStateFlow(initial)
        override fun observeAllReports(): Flow<List<SessionReport>> = flow.asStateFlow()
        override fun observeReportsForGame(packageName: String) = flow.map { l -> l.filter { it.packageName == packageName } }
        override fun observeLatestReport() = flow.map { it.maxByOrNull { r -> r.startedAtMillis } }
        override suspend fun getReportById(id: Long) = flow.value.firstOrNull { it.id == id }
        override suspend fun insertReport(report: SessionReport) = report.id
        override suspend fun deleteReport(id: Long) { flow.value = flow.value.filterNot { it.id == id } }
        override suspend fun clearAllReports() { flow.value = emptyList() }
    }
}
