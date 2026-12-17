package com.frameboost.app.data.shizuku

/**
 * Defensive fallback parser for `dumpsys gfxinfo <pkg> framestats` CSV
 * `---PROFILEDATA---` blocks.
 */
object GfxInfoFramestatsParser {

    /**
     * Parsed frame-rate and frame-time metrics from `dumpsys gfxinfo <pkg> framestats`.
     */
    data class FramestatsMetrics(
        val fps: Float,
        val onePercentLowFps: Float,
        val frameTimesMs: List<Float>,
        val validFrameIntervalCount: Int,
    )

    private const val PROFILE_DATA_MARKER = "---PROFILEDATA---"
    private const val DEFAULT_FLAGS_COL = 0
    private const val DEFAULT_INTENDED_VSYNC_COL = 1
    private const val DEFAULT_FRAME_COMPLETED_COL = 13

    /**
     * Parses `dumpsys gfxinfo <pkg> framestats` output across one or more
     * `---PROFILEDATA---` blocks. Filters rows with `Flags == 0` and valid
     * `IntendedVsync` / `FrameCompleted` timestamps, selects the richest window block,
     * and returns `null` if fewer than 2 valid frame intervals exist.
     */
    fun parse(
        gfxInfoOutput: String,
        maxFrameTimes: Int = FrameMetricsCalculator.DEFAULT_MAX_FRAME_TIMES,
    ): FramestatsMetrics? {
        if (gfxInfoOutput.isBlank()) return null

        val completedBlocks = mutableListOf<List<Long>>()
        var inProfileBlock = false
        var flagsCol = DEFAULT_FLAGS_COL
        var intendedCol = DEFAULT_INTENDED_VSYNC_COL
        var completedCol = DEFAULT_FRAME_COMPLETED_COL
        var currentTimestamps = mutableListOf<Long>()

        for (rawLine in gfxInfoOutput.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line == PROFILE_DATA_MARKER) {
                if (currentTimestamps.isNotEmpty()) {
                    completedBlocks.add(currentTimestamps)
                    currentTimestamps = mutableListOf()
                }
                inProfileBlock = true
                flagsCol = DEFAULT_FLAGS_COL
                intendedCol = DEFAULT_INTENDED_VSYNC_COL
                completedCol = DEFAULT_FRAME_COMPLETED_COL
                continue
            }

            if (!inProfileBlock) continue

            if (line.startsWith("Flags,")) {
                if (currentTimestamps.isNotEmpty()) {
                    completedBlocks.add(currentTimestamps)
                    currentTimestamps = mutableListOf()
                }
                val headers = line.split(',').map { it.trim() }
                flagsCol = headers.indexOf("Flags").takeIf { it >= 0 } ?: DEFAULT_FLAGS_COL
                intendedCol = headers.indexOf("IntendedVsync").takeIf { it >= 0 }
                    ?: DEFAULT_INTENDED_VSYNC_COL
                completedCol = headers.indexOf("FrameCompleted").takeIf { it >= 0 }
                    ?: DEFAULT_FRAME_COMPLETED_COL
                continue
            }

            if (!line.contains(',')) {
                if (currentTimestamps.isNotEmpty()) {
                    completedBlocks.add(currentTimestamps)
                    currentTimestamps = mutableListOf()
                }
                inProfileBlock = false
                continue
            }

            val cols = line.split(',')
            val requiredMinCols = maxOf(flagsCol, intendedCol, completedCol) + 1
            if (cols.size < requiredMinCols) continue

            val flags = cols[flagsCol].trim().toLongOrNull() ?: continue
            if (flags != 0L) continue

            val intendedVsync = cols[intendedCol].trim().toLongOrNull() ?: continue
            val frameCompleted = cols[completedCol].trim().toLongOrNull() ?: continue

            if (intendedVsync <= 0L || intendedVsync == Long.MAX_VALUE) continue
            if (frameCompleted <= 0L || frameCompleted == Long.MAX_VALUE) continue
            if (frameCompleted < intendedVsync) continue

            currentTimestamps.add(frameCompleted)
        }

        if (currentTimestamps.isNotEmpty()) {
            completedBlocks.add(currentTimestamps)
        }

        val bestStats = completedBlocks
            .mapNotNull { timestamps ->
                FrameMetricsCalculator.computeFromTimestampsNs(
                    timestampsNs = timestamps,
                    maxFrameTimes = maxFrameTimes,
                )
            }
            .maxByOrNull { it.validIntervalCount }
            ?: return null

        return FramestatsMetrics(
            fps = bestStats.fps,
            onePercentLowFps = bestStats.onePercentLowFps,
            frameTimesMs = bestStats.frameTimesMs,
            validFrameIntervalCount = bestStats.validIntervalCount,
        )
    }
}
