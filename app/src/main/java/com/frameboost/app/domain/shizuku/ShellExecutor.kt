package com.frameboost.app.domain.shizuku

/**
 * Privileged shell execution contract backed by Shizuku UserService.
 */
interface ShellExecutor {

    /**
     * Executes [command] with an optional [timeoutMs] and returns a [ShellCommandResult].
     */
    suspend fun execute(
        command: String,
        timeoutMs: Long = 5_000L,
    ): ShellCommandResult

    /**
     * Arms the out-of-process UserService auto-revert timer so display size and density
     * roll back to [originalSize] / [originalDensity] after [delayMs], even if the app crashes.
     */
    suspend fun scheduleDisplayRevert(
        originalSize: String,
        originalDensity: Int,
        delayMs: Long,
    ): Boolean

    /**
     * Cancels any armed out-of-process display auto-revert timer.
     */
    suspend fun cancelDisplayRevert(): Boolean
}
