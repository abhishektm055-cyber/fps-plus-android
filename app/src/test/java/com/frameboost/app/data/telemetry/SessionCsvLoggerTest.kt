package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.model.OverlayTelemetrySnapshot
import com.frameboost.app.domain.model.ThermalLevel
import com.frameboost.app.domain.superboost.SuperBoostCycleRecord
import com.frameboost.app.domain.superboost.SuperBoostMode
import com.frameboost.app.domain.superboost.SuperBoostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure JVM tests for [SessionCsvLogger].
 */
class SessionCsvLoggerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `startSession writes header and appendIfDue enforces 2 second cadence`() {
        var nowMs = 1_700_000_000_000L
        val logger = SessionCsvLogger(
            exportsDir = tempFolder.newFolder("exports"),
            clockMillis = { nowMs },
        )

        val file = logger.startSession()
        assertNotNull(file)
        assertTrue(logger.isLogging())

        val firstWritten = logger.appendIfDue(
            sampleSnapshot(
                pkg = "com.game.alpha",
                fps = 59.4f,
                low = 51.2f,
                res = "1080x2408",
                dpi = 450,
                temp = 37.5f,
                rawThermal = 1,
                thermalLevel = ThermalLevel.LIGHT,
                source = "SurfaceFlinger",
                reason = null,
                layer = "SurfaceView[com.game.alpha/Main]@0(BLAST)#10",
                sampledAt = nowMs,
            ),
        )
        assertTrue(firstWritten)
        assertEquals(1, logger.rowCount())

        // 1 second later -> must be skipped by 2-second cadence
        nowMs += 1_000L
        val tooSoon = logger.appendIfDue(
            sampleSnapshot(
                pkg = "com.game.alpha",
                fps = 58.0f,
                low = 50.0f,
                res = "1080x2408",
                dpi = 450,
                temp = 37.8f,
                rawThermal = 1,
                thermalLevel = ThermalLevel.LIGHT,
                source = "SurfaceFlinger",
                reason = null,
                layer = "SurfaceView[com.game.alpha/Main]@0(BLAST)#10",
                sampledAt = nowMs,
            ),
        )
        assertFalse(tooSoon)
        assertEquals(1, logger.rowCount())

        // 2 seconds after first -> must write 0.8x row
        nowMs += 1_000L
        val secondWritten = logger.appendIfDue(
            sampleSnapshot(
                pkg = "com.game.alpha",
                fps = 60.0f,
                low = 55.5f,
                res = "864x1926",
                dpi = 360,
                temp = 38.2f,
                rawThermal = 2,
                thermalLevel = ThermalLevel.MODERATE,
                source = "SurfaceFlinger",
                reason = null,
                layer = "SurfaceView[com.game.alpha/Main]@0(BLAST)#10",
                sampledAt = nowMs,
            ),
        )
        assertTrue(secondWritten)
        assertEquals(2, logger.rowCount())

        logger.stopSession()
        assertFalse(logger.isLogging())

        val lines = file!!.readLines()
        assertEquals(3, lines.size)
        assertEquals(SessionCsvLogger.CSV_HEADER, lines[0])
        assertTrue(
            lines[1].endsWith(
                ",com.game.alpha,59.4,51.2,1080x2408@450dpi,37.5,1,Light,SurfaceFlinger,,SurfaceView[com.game.alpha/Main]@0(BLAST)#10,0,0,0,unavailable",
            ),
        )
        assertTrue(
            lines[2].endsWith(
                ",com.game.alpha,60.0,55.5,864x1926@360dpi,38.2,2,Moderate,SurfaceFlinger,,SurfaceView[com.game.alpha/Main]@0(BLAST)#10,0,0,0,unavailable",
            ),
        )
    }

    @Test
    fun `formatCsvRow falls back to unavailable and logs unavailable_reason when metrics are missing`() {
        val row = SessionCsvLogger.formatCsvRow(
            snapshot = OverlayTelemetrySnapshot(
                foregroundPackage = null,
                fps = null,
                onePercentLowFps = null,
                fpsSourceLabel = "unavailable",
                unavailableReason = "no layer found",
                targetLayer = null,
                displayResolutionLabel = "unavailable",
                displayDensityDpi = null,
                batteryTempCelsius = null,
                rawThermalStatus = null,
                thermalLevel = ThermalLevel.UNAVAILABLE,
            ),
            timestampMillis = 1_700_000_000_000L,
        )
        assertTrue(
            row.endsWith(
                ",unavailable,unavailable,unavailable,unavailable,unavailable,unavailable,N/A (<API 29),unavailable,no layer found,,0,0,0,unavailable",
            ),
        )
    }

    @Test
    fun `formatCsvRow includes super boost cycle metrics including negative measured delta`() {
        val row = SessionCsvLogger.formatCsvRow(
            snapshot = OverlayTelemetrySnapshot(
                foregroundPackage = "com.supercell.clashroyale",
                fps = 59.9f,
                onePercentLowFps = 54.0f,
                fpsSourceLabel = "SurfaceFlinger",
                displayResolutionLabel = "1080x2408",
                displayDensityDpi = 450,
                batteryTempCelsius = 35.0f,
                rawThermalStatus = 0,
                thermalLevel = ThermalLevel.NONE,
                availRamMb = 1420,
                superBoost = SuperBoostState(
                    enabled = true,
                    cyclesRun = 3,
                    lastCycleRecord = SuperBoostCycleRecord(
                        cycleNumber = 3,
                        timestampMillis = 1_700_000_000_000L,
                        mode = SuperBoostMode.DEEP,
                        appsStoppedCount = 4,
                        ramBeforeMb = 1432,
                        ramAfterMb = 1420,
                        ramFreedMb = -12,
                        availRamPercentBefore = 35.8f,
                    ),
                ),
            ),
            timestampMillis = 1_700_000_000_000L,
        )
        assertTrue(
            row.endsWith(
                ",com.supercell.clashroyale,59.9,54.0,1080x2408@450dpi,35.0,0,Normal,SurfaceFlinger,,,3,4,-12,1420",
            ),
        )
    }

    private fun sampleSnapshot(
        pkg: String,
        fps: Float,
        low: Float,
        res: String,
        dpi: Int,
        temp: Float,
        rawThermal: Int?,
        thermalLevel: ThermalLevel,
        source: String,
        reason: String?,
        layer: String?,
        sampledAt: Long,
    ): OverlayTelemetrySnapshot = OverlayTelemetrySnapshot(
        foregroundPackage = pkg,
        fps = fps,
        onePercentLowFps = low,
        fpsSourceLabel = source,
        unavailableReason = reason,
        targetLayer = layer,
        displayResolutionLabel = res,
        displayDensityDpi = dpi,
        batteryTempCelsius = temp,
        rawThermalStatus = rawThermal,
        thermalLevel = thermalLevel,
        sampledAtMillis = sampledAt,
    )
}
