package com.frameboost.app.data.shizuku

import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.telemetry.FrameRateSample
import com.frameboost.app.domain.telemetry.FrameRateSource
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Privileged [FrameRateSource] backed by Shizuku shell commands.
 *
 * Never caches SurfaceFlinger layer names across polls: re-resolves candidate
 * layers from `dumpsys SurfaceFlinger --list` on every unthrottled poll, probes
 * `dumpsys SurfaceFlinger --latency "<layer>"` across matching candidates preferring
 * the layer with the most recent frames inside the ~2 s ring buffer, and falls
 * back to `dumpsys gfxinfo <pkg> framestats`.
 *
 * When a poll fails while a good sample existed < 3 seconds ago, emits that sample
 * marked `isStale = true` (`"stale"`), then transitions cleanly to unavailable with
 * an explicit `unavailableReason`.
 */
@Singleton
class ShizukuFrameRateSource internal constructor(
    private val shizukuGateway: ShizukuGateway,
    private val shellExecutor: ShellExecutor,
    private val dispatchers: DispatcherProvider,
    private val minPollIntervalMs: Long,
    private val staleGraceMs: Long,
    private val clockMillis: () -> Long,
) : FrameRateSource {

    @Inject
    constructor(
        shizukuGateway: ShizukuGateway,
        shellExecutor: ShellExecutor,
        dispatchers: DispatcherProvider,
    ) : this(
        shizukuGateway = shizukuGateway,
        shellExecutor = shellExecutor,
        dispatchers = dispatchers,
        minPollIntervalMs = DEFAULT_MIN_POLL_INTERVAL_MS,
        staleGraceMs = DEFAULT_STALE_GRACE_MS,
        clockMillis = System::currentTimeMillis,
    )

    override val isPrivileged: Boolean = true

    private val pollMutex = Mutex()
    private var lastPollAtMillis: Long = Long.MIN_VALUE
    private var lastRequestedPackage: String? = null
    private var cachedPollSample: FrameRateSample? = null
    private var lastGoodSample: FrameRateSample? = null
    private var lastGoodAtMillis: Long = Long.MIN_VALUE

    override suspend fun sampleFrameRate(targetPackage: String?): FrameRateSample =
        withContext(dispatchers.io) {
            pollMutex.withLock {
                val normalizedTarget = targetPackage?.trim()?.takeIf { it.isNotEmpty() }

                if (shizukuGateway.connectionState.value != ShizukuConnectionState.GRANTED) {
                    resetCacheLocked()
                    return@withLock unavailableSample(
                        foregroundPackage = normalizedTarget,
                        targetLayer = null,
                        reason = REASON_SHIZUKU_ERROR,
                        sampledAtMillis = clockMillis(),
                    )
                }

                val now = clockMillis()
                val recent = cachedPollSample
                val withinThrottleWindow = minPollIntervalMs > 0L &&
                    recent != null &&
                    lastPollAtMillis != Long.MIN_VALUE &&
                    (now - lastPollAtMillis) in 0L until minPollIntervalMs &&
                    (
                        normalizedTarget == null ||
                            normalizedTarget == lastRequestedPackage ||
                            normalizedTarget == recent.foregroundPackage
                        )

                if (withinThrottleWindow) {
                    return@withLock recent!!
                }

                val rawSample = pollUncached(normalizedTarget)
                val pollDoneAt = clockMillis()

                val finalSample = if (rawSample.isAvailable) {
                    lastGoodSample = rawSample
                    lastGoodAtMillis = pollDoneAt
                    rawSample
                } else {
                    resolveStaleOrUnavailable(
                        failedSample = rawSample,
                        requestedPackage = normalizedTarget,
                        nowMillis = pollDoneAt,
                    )
                }

                cachedPollSample = finalSample
                lastPollAtMillis = pollDoneAt
                lastRequestedPackage = normalizedTarget
                finalSample
            }
        }

    private fun resolveStaleOrUnavailable(
        failedSample: FrameRateSample,
        requestedPackage: String?,
        nowMillis: Long,
    ): FrameRateSample {
        val prevGood = lastGoodSample
        val ageMs = if (lastGoodAtMillis != Long.MIN_VALUE) nowMillis - lastGoodAtMillis else Long.MAX_VALUE
        val targetMatches = requestedPackage == null || prevGood?.foregroundPackage == requestedPackage
        val foregroundMatches = failedSample.foregroundPackage == null ||
            prevGood?.foregroundPackage == failedSample.foregroundPackage

        if (prevGood != null && ageMs in 0L until staleGraceMs && targetMatches && foregroundMatches) {
            val reason = failedSample.unavailableReason ?: REASON_LAYER_NO_TIMESTAMPS
            return prevGood.copy(
                isStale = true,
                sourceLabel = "${prevGood.sourceLabel} (stale)",
                unavailableReason = reason,
                detail = "stale ($reason)",
                sampledAtMillis = nowMillis,
            )
        }

        lastGoodSample = null
        lastGoodAtMillis = Long.MIN_VALUE
        return failedSample
    }

    private fun resetCacheLocked() {
        cachedPollSample = null
        lastPollAtMillis = Long.MIN_VALUE
        lastRequestedPackage = null
        lastGoodSample = null
        lastGoodAtMillis = Long.MIN_VALUE
    }

    private suspend fun pollUncached(requestedPackage: String?): FrameRateSample {
        val resolvedPackage = requestedPackage ?: resolveForegroundPackage()
        if (resolvedPackage == null) {
            return unavailableSample(
                foregroundPackage = null,
                targetLayer = null,
                reason = REASON_NO_FOREGROUND_PACKAGE,
                sampledAtMillis = clockMillis(),
            )
        }

        val layersResult = shellExecutor.execute(CMD_SURFACE_FLINGER_LIST)
        if (!layersResult.isSuccess) {
            return tryGfxInfoFallback(
                resolvedPackage = resolvedPackage,
                targetLayer = null,
                primaryFailureReason = REASON_SHIZUKU_ERROR,
            )
        }

        val candidates = SurfaceFlingerParser.rankCandidateLayers(
            layersOutput = layersResult.stdout,
            packageName = resolvedPackage,
        )

        if (candidates.isEmpty()) {
            return tryGfxInfoFallback(
                resolvedPackage = resolvedPackage,
                targetLayer = null,
                primaryFailureReason = REASON_NO_LAYER_FOUND,
            )
        }

        var bestCandidateLayer: String? = null
        var bestCandidateMetrics: SurfaceFlingerParser.LatencyMetrics? = null
        var sawShellError = false
        var sawUnparseableLatency = false

        for (candidate in candidates) {
            val latencyResult = shellExecutor.execute(buildSurfaceFlingerLatencyCommand(candidate))
            if (!latencyResult.isSuccess) {
                sawShellError = true
                continue
            }
            val parsed = SurfaceFlingerParser.parseLatency(latencyResult.stdout)
            if (parsed != null) {
                if (bestCandidateMetrics == null ||
                    parsed.latestTimestampNs > bestCandidateMetrics.latestTimestampNs
                ) {
                    bestCandidateMetrics = parsed
                    bestCandidateLayer = candidate
                }
            } else if (looksLikeParseFailure(latencyResult.stdout)) {
                sawUnparseableLatency = true
            }
        }

        if (bestCandidateMetrics != null && bestCandidateLayer != null) {
            return FrameRateSample(
                fps = bestCandidateMetrics.fps,
                onePercentLowFps = bestCandidateMetrics.onePercentLowFps,
                frameTimesMs = bestCandidateMetrics.frameTimesMs,
                foregroundPackage = resolvedPackage,
                targetLayer = bestCandidateLayer,
                sourceLabel = SOURCE_SURFACE_FLINGER,
                isAvailable = true,
                detail = "SurfaceFlinger: $bestCandidateLayer",
                sampledAtMillis = clockMillis(),
                isStale = false,
                unavailableReason = null,
            )
        }

        val failureReason = when {
            sawUnparseableLatency -> REASON_PARSE_FAILURE
            sawShellError -> REASON_SHIZUKU_ERROR
            else -> REASON_LAYER_NO_TIMESTAMPS
        }

        return tryGfxInfoFallback(
            resolvedPackage = resolvedPackage,
            targetLayer = candidates.first(),
            primaryFailureReason = failureReason,
        )
    }

    private suspend fun tryGfxInfoFallback(
        resolvedPackage: String,
        targetLayer: String?,
        primaryFailureReason: String,
    ): FrameRateSample {
        if (SAFE_PACKAGE_REGEX.matches(resolvedPackage)) {
            val gfxResult = shellExecutor.execute(buildGfxInfoCommand(resolvedPackage))
            if (gfxResult.isSuccess) {
                GfxInfoFramestatsParser.parse(gfxResult.stdout)?.let { metrics ->
                    return FrameRateSample(
                        fps = metrics.fps,
                        onePercentLowFps = metrics.onePercentLowFps,
                        frameTimesMs = metrics.frameTimesMs,
                        foregroundPackage = resolvedPackage,
                        targetLayer = targetLayer,
                        sourceLabel = SOURCE_GFXINFO,
                        isAvailable = true,
                        detail = "gfxinfo framestats: $resolvedPackage",
                        sampledAtMillis = clockMillis(),
                        isStale = false,
                        unavailableReason = null,
                    )
                }
            }
        }

        return unavailableSample(
            foregroundPackage = resolvedPackage,
            targetLayer = targetLayer,
            reason = primaryFailureReason,
            sampledAtMillis = clockMillis(),
        )
    }

    private fun looksLikeParseFailure(stdout: String): Boolean {
        val nonBlank = stdout.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (nonBlank.isEmpty()) return true
        val firstLineIsNumeric = nonBlank[0].toLongOrNull() != null
        return !firstLineIsNumeric
    }

    private suspend fun resolveForegroundPackage(): String? {
        val activityResult = shellExecutor.execute(CMD_ACTIVITY_ACTIVITIES)
        if (activityResult.isSuccess) {
            ForegroundPackageParser.parseFromActivityActivities(activityResult.stdout)
                ?.let { return it }
        }

        val windowResult = shellExecutor.execute(CMD_WINDOW_WINDOWS)
        if (windowResult.isSuccess) {
            ForegroundPackageParser.parseFromWindowWindows(windowResult.stdout)
                ?.let { return it }
        }

        return null
    }

    private fun unavailableSample(
        foregroundPackage: String?,
        targetLayer: String?,
        reason: String,
        sampledAtMillis: Long,
    ): FrameRateSample = FrameRateSample(
        fps = null,
        onePercentLowFps = null,
        frameTimesMs = emptyList(),
        foregroundPackage = foregroundPackage,
        targetLayer = targetLayer,
        sourceLabel = SOURCE_UNAVAILABLE,
        isAvailable = false,
        detail = DETAIL_UNAVAILABLE,
        sampledAtMillis = sampledAtMillis,
        isStale = false,
        unavailableReason = reason,
    )

    companion object {
        const val DEFAULT_MIN_POLL_INTERVAL_MS: Long = 500L
        const val DEFAULT_STALE_GRACE_MS: Long = 3_000L

        const val SOURCE_SURFACE_FLINGER: String = "SurfaceFlinger"
        const val SOURCE_GFXINFO: String = "gfxinfo framestats"
        const val SOURCE_UNAVAILABLE: String = "unavailable"
        const val DETAIL_UNAVAILABLE: String = "unavailable"

        const val REASON_NO_FOREGROUND_PACKAGE: String = "no foreground package"
        const val REASON_NO_LAYER_FOUND: String = "no layer found"
        const val REASON_LAYER_NO_TIMESTAMPS: String = "layer found but no timestamps"
        const val REASON_PARSE_FAILURE: String = "parse failure"
        const val REASON_SHIZUKU_ERROR: String = "Shizuku error"

        const val CMD_ACTIVITY_ACTIVITIES: String = "dumpsys activity activities"
        const val CMD_WINDOW_WINDOWS: String = "dumpsys window windows"
        const val CMD_SURFACE_FLINGER_LIST: String = "dumpsys SurfaceFlinger --list"

        private val SAFE_PACKAGE_REGEX = Regex("^[a-zA-Z0-9_.]+$")

        internal fun buildSurfaceFlingerLatencyCommand(layer: String): String {
            val escaped = layer
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("$", "\\$")
                .replace("`", "\\`")
            return "dumpsys SurfaceFlinger --latency \"$escaped\""
        }

        internal fun buildGfxInfoCommand(packageName: String): String =
            "dumpsys gfxinfo $packageName framestats"
    }
}
