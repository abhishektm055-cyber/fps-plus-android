package com.frameboost.app.domain.superboost

/**
 * Execution mechanism used by a Super Boost background cleanup cycle.
 */
enum class SuperBoostMode(val label: String) {
    STANDARD("Standard (ActivityManager)"),
    DEEP("Deep (Shizuku force-stop)"),
}

/**
 * User-visible third-party app metadata for the editable protected-packages picker.
 */
data class InstalledAppSummary(
    val packageName: String,
    val label: String,
    val isProtectedByDefaultRole: Boolean = false,
)

/**
 * Lightweight descriptor of an installed package evaluated by [AppEligibilityFilter].
 */
data class AppCandidate(
    val packageName: String,
    val isUserInstalled: Boolean,
    val isPersistent: Boolean = false,
)

/**
 * Dynamic OS roles and active-media state excluded from background termination.
 */
data class SystemProtectedRoles(
    val defaultLauncher: String? = null,
    val enabledImes: Set<String> = emptySet(),
    val defaultDialer: String? = null,
    val defaultSms: String? = null,
    val isInCall: Boolean = false,
    val activeAudioPackages: Set<String> = emptySet(),
)

/**
 * Measured outcome of a single Super Boost cleanup cycle.
 *
 * [ramFreedMb] is strictly `ramAfterMb - ramBeforeMb` and can be negative or zero.
 */
data class SuperBoostCycleRecord(
    val cycleNumber: Int,
    val timestampMillis: Long,
    val mode: SuperBoostMode,
    val appsStoppedCount: Int,
    val stoppedPackages: List<String> = emptyList(),
    val skippedRestartedTooOftenCount: Int = 0,
    val restartedTooOftenPackages: List<String> = emptyList(),
    val ramBeforeMb: Int,
    val ramAfterMb: Int,
    val ramFreedMb: Int,
    val availRamPercentBefore: Float,
    val skippedReason: String? = null,
)

/**
 * Live observable status and cumulative session totals for Super Boost.
 */
data class SuperBoostState(
    val enabled: Boolean = false,
    val isLoopActive: Boolean = false,
    val effectiveMode: SuperBoostMode = SuperBoostMode.STANDARD,
    val configuredIntervalSeconds: Int = 60,
    val activeIntervalSeconds: Int = 60,
    val cyclesRun: Int = 0,
    val totalAppsStopped: Int = 0,
    val totalMbFreed: Int = 0,
    val lastMbFreed: Int? = null,
    val lastCycleRecord: SuperBoostCycleRecord? = null,
    val skippedRestartedTooOftenCount: Int = 0,
    val restartedTooOftenPackages: Set<String> = emptySet(),
    val littleToGain: Boolean = false,
    val shizukuDisconnectedFallback: Boolean = false,
    val lastCycleSkippedReason: String? = null,
    val targetGamePackage: String? = null,
    val statusMessage: String = "Off",
)
