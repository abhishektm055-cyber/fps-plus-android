package com.frameboost.app.shizuku;

import android.os.Bundle;

/**
 * Privileged Shizuku UserService interface running in a separate process
 * outside the FrameBoost app process.
 */
interface IShizukuShellService {
    /**
     * Executes a shell command via `sh -c <command>` with a bounded timeout and
     * returns a Bundle containing `exitCode`, `stdout`, `stderr`, `timedOut`,
     * and optional `errorMessage`.
     */
    Bundle executeCommand(String command, long timeoutMs) = 0;

    /**
     * Schedules an automatic display resolution and density revert after [delayMs]
     * inside the Shizuku UserService process so rollback occurs even if FrameBoost crashes.
     */
    void scheduleDisplayRevert(String originalSize, int originalDensity, long delayMs) = 1;

    /**
     * Cancels any pending scheduled display revert inside the UserService process.
     */
    void cancelDisplayRevert() = 2;

    /**
     * Returns true if a display revert task is currently scheduled and pending.
     */
    boolean isDisplayRevertPending() = 3;

    /**
     * Shuts down the UserService executor and exits the UserService process.
     * Transaction ID 16777115 = FIRST_CALL_TRANSACTION (1) + 16777114 matches
     * rikka.shizuku.ShizukuApiConstants.USER_SERVICE_TRANSACTION_destroy.
     */
    void destroy() = 16777114;
}
