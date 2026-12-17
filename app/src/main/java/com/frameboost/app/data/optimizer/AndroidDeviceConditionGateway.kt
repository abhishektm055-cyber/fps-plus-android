package com.frameboost.app.data.optimizer

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Read-only Android implementation of [DeviceConditionGateway] inspecting
 * Battery Saver, master auto-sync, overlay permission, and notification access.
 */
@Singleton
class AndroidDeviceConditionGateway @Inject constructor(
    @ApplicationContext private val context: Context,
) : DeviceConditionGateway {

    override fun isBatterySaverEnabled(): Boolean =
        try {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }

    override fun isMasterSyncEnabled(): Boolean =
        try {
            ContentResolver.getMasterSyncAutomatically()
        } catch (_: Exception) {
            false
        }

    override fun hasOverlayPermission(): Boolean =
        try {
            Settings.canDrawOverlays(context)
        } catch (_: Exception) {
            false
        }

    override fun hasPostNotificationsPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }
}
