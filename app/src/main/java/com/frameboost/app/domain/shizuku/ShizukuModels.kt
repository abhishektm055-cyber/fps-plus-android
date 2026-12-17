package com.frameboost.app.domain.shizuku

/**
 * Current lifecycle and authorization status of the optional Shizuku privileged bridge.
 */
enum class ShizukuConnectionState {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_NEEDED,
    GRANTED,
}

/**
 * Outcome of executing a shell command through the Shizuku UserService.
 */
data class ShellCommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
    val errorMessage: String? = null,
) {
    val isSuccess: Boolean
        get() = !timedOut && errorMessage == null && exitCode == 0
}

/**
 * Physical and active override display resolution and density read via `wm size` and `wm density`.
 */
data class DisplayMetricsInfo(
    val physicalWidth: Int,
    val physicalHeight: Int,
    val physicalDensity: Int,
    val activeWidth: Int,
    val activeHeight: Int,
    val activeDensity: Int,
    val hasOverrideSize: Boolean,
    val hasOverrideDensity: Boolean,
)

/**
 * Computed safe resolution and density target for a requested display scale factor.
 */
data class DisplayScaleTarget(
    val scaleFactor: Float,
    val width: Int,
    val height: Int,
    val density: Int,
    val clampedToMinShortSide: Boolean,
)

/**
 * Active confirmation state while a Shizuku display scale change is awaiting user confirmation
 * before the 15-second automatic rollback fires.
 */
data class PendingDisplayConfirm(
    val target: DisplayScaleTarget,
    val originalSizeArg: String,
    val originalDensityArg: Int,
    val totalSeconds: Int = 15,
    val secondsRemaining: Int = 15,
)

/**
 * Honest outcome of invoking `cmd game mode <mode> <package>` via Shizuku.
 */
data class GameModeCommandOutcome(
    val requestedMode: String,
    val packageName: String,
    val succeeded: Boolean,
    val rawOutput: String,
    val honestNote: String,
)
