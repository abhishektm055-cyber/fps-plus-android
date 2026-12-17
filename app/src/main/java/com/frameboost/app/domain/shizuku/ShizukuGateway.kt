package com.frameboost.app.domain.shizuku

import kotlinx.coroutines.flow.StateFlow

/**
 * Observes and manages connection and permission state for the Shizuku service.
 */
interface ShizukuGateway {

    /**
     * Live connection and permission state for Shizuku.
     */
    val connectionState: StateFlow<ShizukuConnectionState>

    /**
     * Re-evaluates Shizuku installation, binder availability, and permission status.
     */
    fun refreshState(): ShizukuConnectionState

    /**
     * Requests Shizuku runtime permission when the binder is alive and permission is needed.
     * Returns `true` if a permission request was dispatched or permission is already granted.
     */
    fun requestPermission(): Boolean

    /**
     * Launches the installed Shizuku app if present on the device.
     */
    fun openShizukuApp(): Boolean

    /**
     * Unbinds and stops the auxiliary Shizuku shell UserService when no longer needed
     * (e.g., overlay stopped and no pending display auto-revert), reclaiming daemon memory.
     */
    fun releaseShellServiceIfIdle() {}
}
