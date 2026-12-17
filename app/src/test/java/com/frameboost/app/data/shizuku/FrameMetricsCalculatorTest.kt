package com.frameboost.app.data.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [FrameMetricsCalculator] active-rendering-burst 1% low and FPS math.
 */
class FrameMetricsCalculatorTest {

    @Test
    fun `continuous 60 fps produces ~60 avg and ~60 1 percent low`() {
        val timestamps = buildSeries(startNs = 1_000_000_000L, stepNs = 16_666_667L, count = 61)
        val stats = FrameMetricsCalculator.computeFromTimestampsNs(timestamps)

        assertNotNull(stats)
        assertEquals(60.0f, stats!!.fps, 0.2f)
        assertEquals(60.0f, stats.onePercentLowFps, 0.2f)
        assertEquals(60, stats.validIntervalCount)
    }

    @Test
    fun `steady 30 fps produces ~30 avg and ~30 1 percent low`() {
        val timestamps = buildSeries(startNs = 2_000_000_000L, stepNs = 33_333_333L, count = 31)
        val stats = FrameMetricsCalculator.computeFromTimestampsNs(timestamps)

        assertNotNull(stats)
        assertEquals(30.0f, stats!!.fps, 0.2f)
        assertEquals(30.0f, stats.onePercentLowFps, 0.2f)
        assertEquals(30, stats.validIntervalCount)
    }

    @Test
    fun `stutter spike within active burst lowers 1 percent low while keeping avg high`() {
        val timestamps = ArrayList<Long>(101)
        var ts = 3_000_000_000L
        timestamps.add(ts)
        for (i in 1..99) {
            ts += 16_666_667L
            timestamps.add(ts)
        }
        // Single 66.667ms hitch (<= 250ms, so part of active rendering burst)
        ts += 66_666_667L
        timestamps.add(ts)

        val stats = FrameMetricsCalculator.computeFromTimestampsNs(timestamps, maxFrameTimes = 100)
        assertNotNull(stats)
        assertEquals(100, stats!!.validIntervalCount)
        assertEquals(15.0f, stats.onePercentLowFps, 0.2f)
        assertTrue(stats.fps > 55.0f)
    }

    @Test
    fun `idle gap over 250ms is discarded so 1 percent low reflects active rendering bursts only`() {
        val timestamps = ArrayList<Long>()
        var ts = 4_000_000_000L
        timestamps.add(ts)
        // Burst 1: 30 intervals at 60 fps
        for (i in 1..30) {
            ts += 16_666_667L
            timestamps.add(ts)
        }
        // 400ms idle pause (> 250ms threshold) -> must be discarded
        ts += 400_000_000L
        timestamps.add(ts)
        // Burst 2: 30 intervals at 60 fps
        for (i in 1..30) {
            ts += 16_666_667L
            timestamps.add(ts)
        }

        val stats = FrameMetricsCalculator.computeFromTimestampsNs(timestamps, maxFrameTimes = 60)
        assertNotNull(stats)
        assertEquals(60, stats!!.validIntervalCount)
        assertEquals(60.0f, stats.fps, 0.2f)
        assertEquals(60.0f, stats.onePercentLowFps, 0.2f)
    }

    @Test
    fun `returns null when gaps leave fewer than 2 active intervals`() {
        val timestamps = listOf(
            1_000_000_000L,
            1_016_666_667L,
            1_400_000_000L, // > 250ms gap
        )
        assertNull(FrameMetricsCalculator.computeFromTimestampsNs(timestamps))
    }

    private fun buildSeries(startNs: Long, stepNs: Long, count: Int): List<Long> =
        List(count) { idx -> startNs + idx * stepNs }
}
