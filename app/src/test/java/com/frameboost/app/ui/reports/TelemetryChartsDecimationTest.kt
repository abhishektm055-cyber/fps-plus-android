package com.frameboost.app.ui.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryChartsDecimationTest {

    @Test
    fun `returns samples unchanged when within render budget`() {
        val input = listOf(58f, 59f, 60f, 57f)
        assertEquals(input, decimateSamplesForChart(input, maxRenderPoints = 60))
        assertEquals(emptyList<Float>(), decimateSamplesForChart(emptyList(), maxRenderPoints = 60))
    }

    @Test
    fun `downsamples oversized dataset to budget while keeping endpoints`() {
        val input = (0 until 500).map { it.toFloat() }
        val decimated = decimateSamplesForChart(input, maxRenderPoints = 60)

        assertEquals(60, decimated.size)
        assertEquals(0f, decimated.first())
        assertEquals(499f, decimated.last())
        assertTrue(decimated.zipWithNext().all { (a, b) -> b > a })
    }
}
