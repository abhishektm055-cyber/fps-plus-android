package com.frameboost.app.data.shizuku

import kotlin.math.ceil

/**
 * Shared frame-interval statistics computed from ordered presentation or
 * completion timestamps in nanoseconds.
 */
internal data class ComputedFrameStats(
    val fps: Float,
    val onePercentLowFps: Float,
    val frameTimesMs: List<Float>,
    val validIntervalCount: Int,
    val latestTimestampNs: Long,
)

internal object FrameMetricsCalculator {

    /**
     * Maximum gap between consecutive rendered frames considered part of an
     * active rendering burst; larger gaps (> 250 ms) indicate idle pauses and
     * are discarded before computing FPS and 1% low FPS.
     */
    const val MAX_ACTIVE_FRAME_GAP_NS: Long = 250_000_000L
    const val MIN_VALID_INTERVALS: Int = 2
    const val DEFAULT_MAX_FRAME_TIMES: Int = 60

    private const val NS_PER_MS = 1_000_000.0
    private const val MS_PER_SECOND = 1_000.0
    private const val ONE_PERCENT_FRACTION = 0.01

    /**
     * Converts ordered nanosecond timestamps into positive active-burst frame intervals
     * (discarding gaps exceeding [MAX_ACTIVE_FRAME_GAP_NS] = 250 ms) and derives average FPS,
     * 1% low FPS, and the most recent [maxFrameTimes] frame intervals in milliseconds.
     *
     * Returns `null` if fewer than [MIN_VALID_INTERVALS] active intervals exist.
     */
    fun computeFromTimestampsNs(
        timestampsNs: List<Long>,
        maxFrameTimes: Int = DEFAULT_MAX_FRAME_TIMES,
    ): ComputedFrameStats? {
        if (timestampsNs.size <= MIN_VALID_INTERVALS) return null

        val sorted = timestampsNs.sorted()
        val intervalsMs = ArrayList<Double>(sorted.size - 1)
        for (i in 1 until sorted.size) {
            val deltaNs = sorted[i] - sorted[i - 1]
            if (deltaNs in 1L..MAX_ACTIVE_FRAME_GAP_NS) {
                intervalsMs.add(deltaNs / NS_PER_MS)
            }
        }

        if (intervalsMs.size < MIN_VALID_INTERVALS) return null

        val avgMs = intervalsMs.average()
        if (avgMs <= 0.0 || avgMs.isNaN() || avgMs.isInfinite()) return null

        val fps = (MS_PER_SECOND / avgMs).toFloat()

        val worstCount = ceil(intervalsMs.size * ONE_PERCENT_FRACTION)
            .toInt()
            .coerceAtLeast(1)
        val worstAvgMs = intervalsMs
            .sortedDescending()
            .take(worstCount)
            .average()
        val onePercentLowFps = if (worstAvgMs > 0.0 && !worstAvgMs.isNaN() && !worstAvgMs.isInfinite()) {
            (MS_PER_SECOND / worstAvgMs).toFloat()
        } else {
            fps
        }

        val recentFrameTimes = if (maxFrameTimes <= 0) {
            emptyList()
        } else {
            intervalsMs.takeLast(maxFrameTimes).map { it.toFloat() }
        }

        return ComputedFrameStats(
            fps = fps,
            onePercentLowFps = onePercentLowFps,
            frameTimesMs = recentFrameTimes,
            validIntervalCount = intervalsMs.size,
            latestTimestampNs = sorted.last(),
        )
    }
}
