package com.frameboost.app.data.shizuku

/**
 * Defensive parser for `dumpsys SurfaceFlinger --list` layer extraction/ranking
 * (including Android 14 `RequestedLayerState{...}` wrappers) and
 * `dumpsys SurfaceFlinger --latency "<layer>"` frame-timing analysis.
 */
object SurfaceFlingerParser {

    /**
     * Parsed frame-rate and frame-time metrics from `dumpsys SurfaceFlinger --latency`.
     */
    data class LatencyMetrics(
        val refreshPeriodNs: Long,
        val refreshHz: Float,
        val fps: Float,
        val onePercentLowFps: Float,
        val frameTimesMs: List<Float>,
        val validFrameIntervalCount: Int,
        val latestTimestampNs: Long,
    )

    /**
     * Default window (~2 seconds) relative to the newest timestamp in the
     * SurfaceFlinger ring buffer used to compute live FPS and 1% low.
     */
    const val RECENT_RING_WINDOW_NS: Long = 2_000_000_000L

    private const val NS_PER_SECOND = 1_000_000_000.0
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val LAYER_STATE_ATTR_SUFFIX_REGEX = Regex("""\s+(?:parentId|relativeParentId|z|layerId)=""")

    private val IGNORED_LAYER_MARKERS = listOf(
        "activityrecord",
        "activityrecordinputsink",
        "snapshotstartingwindow",
        "splash screen",
        "letterbox",
        "background for",
        "bounds for",
        "rotation-leash",
        "animation-leash",
    )

    /**
     * Strips Android 14+ `RequestedLayerState{<layerName> parentId=...}` wrapper and
     * trailing metadata attributes so the returned name can be passed directly to
     * `dumpsys SurfaceFlinger --latency "<layer>"`.
     *
     * Older Android versions that emit bare layer names are returned trimmed as-is.
     */
    fun extractLayerName(rawLine: String): String {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return ""

        val body = if (trimmed.startsWith("RequestedLayerState{")) {
            val endBrace = trimmed.lastIndexOf('}')
            if (endBrace > "RequestedLayerState{".length) {
                trimmed.substring("RequestedLayerState{".length, endBrace).trim()
            } else {
                trimmed.removePrefix("RequestedLayerState{").trim()
            }
        } else {
            trimmed
        }

        val attrMatch = LAYER_STATE_ATTR_SUFFIX_REGEX.find(body)
        return if (attrMatch != null) {
            body.substring(0, attrMatch.range.first).trim()
        } else {
            body
        }
    }

    /**
     * Selects the highest-priority render layer for [packageName] from
     * `dumpsys SurfaceFlinger --list`.
     */
    fun selectBestLayer(layersOutput: String, packageName: String): String? =
        rankCandidateLayers(layersOutput, packageName).firstOrNull()

    /**
     * Returns all matching render layer names for [packageName] extracted cleanly
     * from `dumpsys SurfaceFlinger --list`, ordered from highest priority
     * (`SurfaceView` + `(BLAST)`) to fallback window layers.
     */
    fun rankCandidateLayers(
        layersOutput: String,
        packageName: String,
        maxCandidates: Int = 5,
    ): List<String> {
        val pkg = packageName.trim()
        if (pkg.isEmpty() || layersOutput.isBlank()) return emptyList()

        val packagePrefixMatchRegex = Regex(
            """(^|[\[\s/\-])${Regex.escape(pkg)}([/\]#\$\s]|$)""",
        )

        val scored = LinkedHashMap<String, Int>()
        for (rawLine in layersOutput.lineSequence()) {
            val layer = extractLayerName(rawLine)
            if (layer.isEmpty()) continue

            val lower = layer.lowercase()
            if (IGNORED_LAYER_MARKERS.any { lower.contains(it) }) continue
            if (!packagePrefixMatchRegex.containsMatchIn(layer)) continue

            val score = scoreLayer(layer, lower, pkg)
            val existing = scored[layer]
            if (existing == null || score > existing) {
                scored[layer] = score
            }
        }

        return scored.entries
            .sortedByDescending { it.value }
            .take(maxCandidates)
            .map { it.key }
    }

    /**
     * Parses `dumpsys SurfaceFlinger --latency "<layer>"` output.
     *
     * Expects line 1 to be the display refresh period in nanoseconds followed by
     * 3-column timestamp rows (`desiredPresentTime`, `actualPresentTime`, `frameReadyTime`).
     * Filters empty `0` and pending-fence `Long.MAX_VALUE` (`9223372036854775807`) timestamps,
     * restricts analysis to frames within [recentWindowNs] (~2 s) of the newest frame in the
     * ring buffer, discards idle gaps > 250 ms via [FrameMetricsCalculator], and returns `null`
     * if fewer than 2 valid active intervals exist.
     */
    fun parseLatency(
        latencyOutput: String,
        maxFrameTimes: Int = FrameMetricsCalculator.DEFAULT_MAX_FRAME_TIMES,
        recentWindowNs: Long = RECENT_RING_WINDOW_NS,
    ): LatencyMetrics? {
        if (latencyOutput.isBlank()) return null

        val nonBlankLines = latencyOutput
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (nonBlankLines.size < 4) return null

        val refreshPeriodNs = nonBlankLines[0].toLongOrNull()?.takeIf { it > 0L } ?: return null
        val validActualPresentNs = ArrayList<Long>(nonBlankLines.size - 1)

        for (i in 1 until nonBlankLines.size) {
            val parts = nonBlankLines[i].split(WHITESPACE_REGEX)
            if (parts.size < 3) continue

            val desiredNs = parts[0].toLongOrNull() ?: continue
            val actualNs = parts[1].toLongOrNull() ?: continue
            val readyNs = parts[2].toLongOrNull() ?: continue

            if (desiredNs == Long.MAX_VALUE || readyNs == Long.MAX_VALUE) continue
            if (actualNs <= 0L || actualNs == Long.MAX_VALUE) continue

            validActualPresentNs.add(actualNs)
        }

        if (validActualPresentNs.size <= FrameMetricsCalculator.MIN_VALID_INTERVALS) {
            return null
        }

        val latestNs = validActualPresentNs.max()
        val recentTimestamps = if (recentWindowNs > 0L) {
            val cutoff = latestNs - recentWindowNs
            validActualPresentNs.filter { it >= cutoff }
        } else {
            validActualPresentNs
        }

        val stats = FrameMetricsCalculator.computeFromTimestampsNs(
            timestampsNs = recentTimestamps,
            maxFrameTimes = maxFrameTimes,
        ) ?: return null

        return LatencyMetrics(
            refreshPeriodNs = refreshPeriodNs,
            refreshHz = (NS_PER_SECOND / refreshPeriodNs).toFloat(),
            fps = stats.fps,
            onePercentLowFps = stats.onePercentLowFps,
            frameTimesMs = stats.frameTimesMs,
            validFrameIntervalCount = stats.validIntervalCount,
            latestTimestampNs = stats.latestTimestampNs,
        )
    }

    private fun scoreLayer(layer: String, lowerLayer: String, pkg: String): Int {
        val baseScore = when {
            layer.startsWith("SurfaceView[$pkg") -> 400
            layer.startsWith("SurfaceView - $pkg") -> 350
            lowerLayer.contains("surfaceview") -> 300
            layer.startsWith("$pkg/") -> 200
            layer.contains("$pkg/") -> 150
            else -> 100
        }
        val blastBonus = if (lowerLayer.contains("(blast)") || lowerLayer.contains("blast")) 50 else 0
        val primaryInstanceBonus = if (layer.endsWith("#0")) 5 else 0
        return baseScore + blastBonus + primaryInstanceBonus
    }
}
