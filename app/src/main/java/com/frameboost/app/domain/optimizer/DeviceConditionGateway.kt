package com.frameboost.app.domain.optimizer

/**
 * Read-only gateway inspecting system conditions and overlay/notification permissions
 * without silently mutating user-controlled system toggles.
 */
interface DeviceConditionGateway {

    /**
     * Returns `true` when Android system Battery Saver mode is currently active.
     */
    fun isBatterySaverEnabled(): Boolean

    /**
     * Returns `true` when Android master auto-sync is enabled.
     */
    fun isMasterSyncEnabled(): Boolean

    /**
     * Returns `true` when `SYSTEM_ALERT_WINDOW` draw-over-other-apps permission is granted.
     */
    fun hasOverlayPermission(): Boolean

    /**
     * Returns `true` when `POST_NOTIFICATIONS` is granted (or not required on the OS level).
     */
    fun hasPostNotificationsPermission(): Boolean
}
