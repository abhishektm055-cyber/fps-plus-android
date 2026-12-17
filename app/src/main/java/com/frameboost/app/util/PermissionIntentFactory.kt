package com.frameboost.app.util

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.SystemPromptType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stateless helper for constructing Android permission and system-settings
 * [Intent]s and launching them safely with a fallback to App Details.
 *
 * Pure [IntentSpec] and action-mapping helpers live on the companion object so
 * routing logic can be verified in pure JVM unit tests without Robolectric.
 */
@Singleton
class PermissionIntentFactory @Inject constructor() {

    /**
     * Pure JVM-testable description of an Android settings [Intent].
     */
    data class IntentSpec(
        val action: String,
        val dataUri: String? = null,
        val stringExtras: Map<String, String> = emptyMap(),
    )

    fun notificationPolicyAccessIntent(): Intent =
        notificationPolicyAccessSpec().toIntent()

    fun writeSettingsIntent(packageName: String): Intent =
        writeSettingsSpec(packageName).toIntent()

    fun overlayPermissionIntent(packageName: String): Intent =
        overlayPermissionSpec(packageName).toIntent()

    fun appNotificationSettingsIntent(
        packageName: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Intent = appNotificationSettingsSpec(packageName, sdkInt).toIntent()

    fun batterySaverSettingsIntent(): Intent =
        batterySaverSettingsSpec().toIntent()

    fun syncSettingsIntent(): Intent =
        syncSettingsSpec().toIntent()

    fun internalStorageSettingsIntent(): Intent =
        internalStorageSettingsSpec().toIntent()

    fun appDetailsSettingsIntent(packageName: String): Intent =
        appDetailsSettingsSpec(packageName).toIntent()

    /**
     * Builds the system settings [Intent] required to grant [permission] for [packageName].
     */
    fun intentForPermission(
        permission: RequiredPermission,
        packageName: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Intent = intentSpecForPermission(permission, packageName, sdkInt).toIntent()

    /**
     * Builds the manual settings [Intent] corresponding to an advisory [SystemPromptType].
     */
    fun intentForPrompt(promptType: SystemPromptType): Intent? =
        intentSpecForPrompt(promptType)?.toIntent()

    /**
     * Launches [intent] safely with [Intent.FLAG_ACTIVITY_NEW_TASK], falling back to
     * [appDetailsSettingsIntent] for `context.packageName` if the primary settings screen
     * is unavailable or blocked. Returns `false` if both attempts fail.
     */
    fun openSafely(context: Context, intent: Intent): Boolean =
        startSettingsActivity(
            context = context,
            intent = intent,
            fallbackPackage = context.packageName,
        )

    /**
     * Launches [intent] safely with [Intent.FLAG_ACTIVITY_NEW_TASK], falling back to
     * [appDetailsSettingsIntent] for [fallbackPackage] on [ActivityNotFoundException]
     * or [SecurityException]. Returns `false` if even the fallback fails.
     */
    fun startSettingsActivity(
        context: Context,
        intent: Intent,
        fallbackPackage: String = context.packageName,
    ): Boolean {
        val launchIntent = Intent(intent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val safeFallbackPackage = fallbackPackage.ifBlank { context.packageName }
        return launchWithFallback(
            primary = { context.startActivity(launchIntent) },
            fallback = {
                val fallbackIntent = appDetailsSettingsIntent(safeFallbackPackage).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
            },
        )
    }

    private fun IntentSpec.toIntent(): Intent =
        Intent(action).apply {
            dataUri?.let { data = Uri.parse(it) }
            for ((key, value) in stringExtras) {
                putExtra(key, value)
            }
        }

    companion object {

        fun packageUriString(packageName: String): String = "package:$packageName"

        fun notificationPolicyAccessSpec(): IntentSpec = IntentSpec(
            action = Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
        )

        fun writeSettingsSpec(packageName: String): IntentSpec = IntentSpec(
            action = Settings.ACTION_MANAGE_WRITE_SETTINGS,
            dataUri = packageUriString(packageName),
        )

        fun overlayPermissionSpec(packageName: String): IntentSpec = IntentSpec(
            action = Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            dataUri = packageUriString(packageName),
        )

        @SuppressLint("InlinedApi")
        fun appNotificationSettingsSpec(
            packageName: String,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): IntentSpec = if (sdkInt >= Build.VERSION_CODES.O) {
            IntentSpec(
                action = Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                stringExtras = mapOf(Settings.EXTRA_APP_PACKAGE to packageName),
            )
        } else {
            appDetailsSettingsSpec(packageName)
        }

        fun batterySaverSettingsSpec(): IntentSpec = IntentSpec(
            action = Settings.ACTION_BATTERY_SAVER_SETTINGS,
        )

        fun syncSettingsSpec(): IntentSpec = IntentSpec(
            action = Settings.ACTION_SYNC_SETTINGS,
        )

        fun internalStorageSettingsSpec(): IntentSpec = IntentSpec(
            action = Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
        )

        fun appDetailsSettingsSpec(packageName: String): IntentSpec = IntentSpec(
            action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            dataUri = packageUriString(packageName),
        )

        /**
         * Pure JVM-testable descriptor for the settings screen associated with [permission].
         */
        fun intentSpecForPermission(
            permission: RequiredPermission,
            packageName: String,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): IntentSpec = when (permission) {
            RequiredPermission.NOTIFICATION_POLICY_DND -> notificationPolicyAccessSpec()
            RequiredPermission.WRITE_SETTINGS_BRIGHTNESS -> writeSettingsSpec(packageName)
            RequiredPermission.OVERLAY_SYSTEM_ALERT_WINDOW -> overlayPermissionSpec(packageName)
            RequiredPermission.POST_NOTIFICATIONS -> appNotificationSettingsSpec(packageName, sdkInt)
        }

        /**
         * Pure JVM-testable descriptor for the settings screen associated with [promptType].
         */
        fun intentSpecForPrompt(promptType: SystemPromptType): IntentSpec? = when (promptType) {
            SystemPromptType.BATTERY_SAVER_ACTIVE -> batterySaverSettingsSpec()
            SystemPromptType.BACKGROUND_SYNC_ACTIVE -> syncSettingsSpec()
            SystemPromptType.LOW_STORAGE_WARNING -> internalStorageSettingsSpec()
        }

        fun actionForPermission(
            permission: RequiredPermission,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): String = intentSpecForPermission(
            permission = permission,
            packageName = "",
            sdkInt = sdkInt,
        ).action

        fun uriForPermission(
            permission: RequiredPermission,
            packageName: String,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): String? = intentSpecForPermission(
            permission = permission,
            packageName = packageName,
            sdkInt = sdkInt,
        ).dataUri

        fun extrasForPermission(
            permission: RequiredPermission,
            packageName: String,
            sdkInt: Int = Build.VERSION.SDK_INT,
        ): Map<String, String> = intentSpecForPermission(
            permission = permission,
            packageName = packageName,
            sdkInt = sdkInt,
        ).stringExtras

        fun actionForPrompt(promptType: SystemPromptType): String? =
            intentSpecForPrompt(promptType)?.action

        internal inline fun launchWithFallback(
            primary: () -> Unit,
            fallback: () -> Unit,
        ): Boolean {
            val primarySucceeded = try {
                primary()
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
            if (primarySucceeded) {
                return true
            }
            return try {
                fallback()
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }
}
