package com.frameboost.app.domain.telemetry

/**
 * Snapshot of measured frame-rate and frame-pacing telemetry for a foreground
 * application or game layer.
 *
 * When a fresh poll fails while a good reading existed less than 3 seconds ago,
 * [isAvailable] remains `true` with [isStale] = `true` and [unavailableReason]
 * explaining the fallback. Once stale age exceeds 3 seconds (or no prior reading
 * existed), [isAvailable] is `false`, [fps] and [onePercentLowFps] are strictly
 * `null`, [frameTimesMs] is empty, and [unavailableReason] identifies the cause.
 */
data class FrameRateSample(
    val fps: Float?,
    val onePercentLowFps: Float?,
    val frameTimesMs: List<Float>,
    val foregroundPackage: String?,
    val targetLayer: String?,
    val sourceLabel: String,
    val isAvailable: Boolean,
    val detail: String,
    val sampledAtMillis: Long,
    val isStale: Boolean = false,
    val unavailableReason: String? = null,
)

/**
 * Abstraction for sampling real frame-rate metrics from a target or foreground app.
 */
interface FrameRateSource {
    val isPrivileged: Boolean

    suspend fun sampleFrameRate(targetPackage: String? = null): FrameRateSample
}
