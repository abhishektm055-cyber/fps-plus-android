package com.frameboost.app.domain.model

/**
 * Result of attempting to read a single Linux sysfs telemetry node.
 */
enum class SysfsAccessStatus {
    READABLE,
    PERMISSION_DENIED,
    NOT_FOUND,
    UNPARSEABLE,
}

/**
 * Diagnostic record for a single sysfs path probed during hardware inspection.
 */
data class SysfsPathProbe(
    val path: String,
    val status: SysfsAccessStatus,
    val sampleValue: String? = null,
)

/**
 * Raw per-core CPU frequency and governor readings from `cpufreq` sysfs nodes.
 */
data class CpuCoreReading(
    val coreIndex: Int,
    val scalingCurFreqKhz: Long?,
    val cpuInfoMaxFreqKhz: Long?,
    val governor: String?,
)

/**
 * Aggregated CPU cluster summary grouped by [maxFreqMhz] and ordered ascending.
 */
data class CpuClusterSummary(
    val clusterIndex: Int,
    val maxFreqMhz: Int,
    val coreIndices: List<Int>,
    val currentFreqsMhz: List<Int?>,
    val avgCurrentFreqMhz: Int?,
    val governor: String?,
)

/**
 * Best-effort GPU utilization and clock telemetry.
 *
 * When no GPU sysfs load node is accessible or parseable, [isAvailable] is `false`
 * and [loadPercent] is strictly `null` (never fabricated).
 */
data class GpuTelemetry(
    val loadPercent: Float?,
    val clockMhz: Int?,
    val sourcePath: String?,
    val isAvailable: Boolean,
)

/**
 * Android Game Mode reported by `android.app.GameManager` on API 31+.
 */
enum class GameModeType {
    UNSUPPORTED,
    STANDARD,
    PERFORMANCE,
    BATTERY,
    CUSTOM,
    UNAVAILABLE_API_BELOW_31,
}

/**
 * Status of the platform `GameManager` mode query.
 */
data class GameModeStatus(
    val mode: GameModeType,
    val apiSupported: Boolean,
    val detail: String,
)

/**
 * Complete hardware telemetry snapshot captured for diagnostics and Stage 4 monitoring.
 */
data class HardwareProbeSnapshot(
    val clusters: List<CpuClusterSummary>,
    val totalCoresDetected: Int,
    val readableCoreCount: Int,
    val gpu: GpuTelemetry,
    val gameMode: GameModeStatus,
    val sysfsProbes: List<SysfsPathProbe>,
    val capturedAtMillis: Long,
)
