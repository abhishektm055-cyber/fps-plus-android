package com.frameboost.app.domain.model

/**
 * Runtime or special Android permissions that gate specific FrameBoost
 * optimizations or overlay features.
 */
enum class RequiredPermission {
    NOTIFICATION_POLICY_DND,
    WRITE_SETTINGS_BRIGHTNESS,
    OVERLAY_SYSTEM_ALERT_WINDOW,
    POST_NOTIFICATIONS,
}

/**
 * Advisory system conditions detected prior to or during optimization that
 * FrameBoost surfaces honestly without silently mutating system settings.
 */
enum class SystemPromptType {
    BATTERY_SAVER_ACTIVE,
    BACKGROUND_SYNC_ACTIVE,
    LOW_STORAGE_WARNING,
}

/**
 * Honest user-facing advisory prompt explaining a detected system condition
 * and the manual settings action the user may choose to take.
 */
data class SystemPrompt(
    val type: SystemPromptType,
    val title: String,
    val message: String,
    val actionLabel: String,
)

/**
 * Snapshot of internal app-usable storage capacity and low-storage health.
 *
 * [isLowStorage] is `true` when [freePercent] is strictly below `15.0f`.
 */
data class StorageHealth(
    val totalBytes: Long,
    val availableBytes: Long,
    val freePercent: Float,
    val isLowStorage: Boolean,
) {
    companion object {
        const val LOW_STORAGE_THRESHOLD_PERCENT: Float = 15.0f

        /**
         * Builds a [StorageHealth] from byte counts, computing [freePercent] and
         * flagging [isLowStorage] when [freePercent] is under `15.0f`.
         */
        fun fromBytes(totalBytes: Long, availableBytes: Long): StorageHealth {
            if (totalBytes <= 0L) {
                return StorageHealth(
                    totalBytes = 0L,
                    availableBytes = 0L,
                    freePercent = 0.0f,
                    isLowStorage = false,
                )
            }
            val safeAvailable = availableBytes.coerceIn(0L, totalBytes)
            val freePercent = ((safeAvailable.toDouble() / totalBytes.toDouble()) * 100.0).toFloat()
            return StorageHealth(
                totalBytes = totalBytes,
                availableBytes = safeAvailable,
                freePercent = freePercent,
                isLowStorage = freePercent < LOW_STORAGE_THRESHOLD_PERCENT,
            )
        }
    }
}

/**
 * Captured Android display brightness mode and level (`0..255`).
 */
data class BrightnessState(
    val mode: Int,
    val level: Int,
)

/**
 * Honest execution result for an individual reversible optimization step.
 */
enum class TweakOutcome {
    APPLIED,
    SKIPPED_PERMISSION_DENIED,
    SKIPPED_BY_PROFILE,
    FAILED,
    NOT_APPLICABLE,
}

/**
 * Complete, honest summary of pre-launch device optimization outcomes and
 * measured before/after metrics for a single game launch attempt.
 */
data class OptimizationReport(
    val sessionId: String,
    val packageName: String,
    val gameName: String,
    val profileUsed: PerformanceProfile,
    val ramBeforeMb: Int,
    val ramAfterMb: Int,
    val ramFreedMb: Int,
    val processesTrimmedCount: Int,
    val ownCacheClearedKb: Long,
    val storageHealth: StorageHealth,
    val dndOutcome: TweakOutcome,
    val brightnessOutcome: TweakOutcome,
    val keepScreenOnRequested: Boolean,
    val missingPermissions: List<RequiredPermission>,
    val userPrompts: List<SystemPrompt>,
    val executedAtMillis: Long,
)

/**
 * Pre-launch device readiness summary covering storage, system throttles/sync,
 * permission status, and honest advisory prompts.
 */
data class PreLaunchConditions(
    val storageHealth: StorageHealth,
    val batterySaverActive: Boolean,
    val backgroundSyncActive: Boolean,
    val hasDndAccess: Boolean,
    val hasWriteSettingsAccess: Boolean,
    val hasOverlayAccess: Boolean,
    val hasPostNotificationsAccess: Boolean,
    val prompts: List<SystemPrompt>,
)

/**
 * Result returned by privileged/advanced state rollback hooks (e.g. Shizuku).
 */
data class AdvancedRestoreOutcome(
    val animationScalesRestored: Boolean = false,
    val displayRestored: Boolean = false,
    val gameModeRestored: Boolean = false,
    val errors: List<String> = emptyList(),
)

/**
 * Consolidated outcome of restoring standard and advanced reversible device settings.
 */
data class RestoreResult(
    val hadPendingSnapshot: Boolean,
    val restoredBrightness: Boolean,
    val restoredDnd: Boolean,
    val advancedOutcome: AdvancedRestoreOutcome,
    val skippedPermissions: List<RequiredPermission>,
    val remainingErrors: List<String>,
)

/**
 * End-to-end outcome of optimizing the device and launching the target game.
 */
data class LaunchGameResult(
    val optimizationReport: OptimizationReport,
    val gameLaunched: Boolean,
    val launchError: String? = null,
)

/**
 * Live state describing the currently active optimized gaming session.
 */
data class ActiveOptimizationSession(
    val sessionId: String,
    val packageName: String,
    val gameName: String,
    val profile: PerformanceProfile,
    val keepScreenOnRequested: Boolean,
    val startedAtMillis: Long,
    val optimizationReport: OptimizationReport,
)
