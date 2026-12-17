package com.frameboost.app.util

import android.os.Build
import android.provider.Settings
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.SystemPromptType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure JVM unit tests verifying:
 * 1. `res/values/strings.xml` preserves Stage 1 keys, formats Stage 3 report/prompt strings
 *    cleanly, and contains zero deceptive "boost", "turbo boost", "RAM cleaner",
 *    "10x speed", or "CPU overclock" claims (outside the `FrameBoost` app name).
 * 2. [PermissionIntentFactory] maps every [RequiredPermission] and [SystemPromptType] to
 *    accurate Android settings actions, URIs, and extras across API levels, and handles
 *    launch fallback cleanly.
 */
class StringsHonestyAndIntentTest {

    @Test
    fun `strings xml preserves stage 1 keys and includes stage 3 honest strings`() {
        val strings = parseStringsXml()

        val requiredKeys = listOf(
            // Stage 1 keys
            "app_name",
            "overlay_fgs_subtype_desc",
            "notification_channel_overlay_name",
            "notification_channel_overlay_desc",
            "notification_channel_session_name",
            "notification_channel_session_desc",
            "notification_overlay_title",
            "notification_overlay_text",
            "notification_action_stop_overlay",
            "permission_overlay_title",
            "permission_overlay_rationale",
            "permission_write_settings_title",
            "permission_write_settings_rationale",
            "permission_dnd_title",
            "permission_dnd_rationale",
            "permission_notifications_title",
            "permission_notifications_rationale",
            "permission_shizuku_title",
            "permission_shizuku_rationale",
            // Stage 3 keys
            "permission_action_open_settings",
            "permission_settings_unavailable",
            "opt_ram_freed_measured",
            "opt_ram_no_additional_freed",
            "opt_ram_trim_skipped",
            "opt_ram_summary_before_after",
            "opt_processes_trimmed_count",
            "opt_processes_trimmed_none",
            "opt_cache_cleared_kb",
            "opt_cache_already_clean",
            "storage_health_free",
            "storage_low_warning",
            "opt_reversible_saved_and_restored",
            "opt_reversible_saved_pending",
            "opt_dnd_applied",
            "opt_dnd_skipped_permission",
            "opt_dnd_skipped_profile",
            "opt_dnd_failed",
            "opt_brightness_applied",
            "opt_brightness_skipped_permission",
            "opt_brightness_skipped_profile",
            "opt_brightness_failed",
            "opt_keep_screen_on_active",
            "opt_restore_completed",
            "opt_restore_no_pending",
            "opt_restore_skipped_permissions",
            "opt_restore_partial_error",
            "prompt_battery_saver_title",
            "prompt_battery_saver_message",
            "prompt_battery_saver_action",
            "prompt_background_sync_title",
            "prompt_background_sync_message",
            "prompt_background_sync_action",
            "prompt_low_storage_title",
            "prompt_low_storage_message",
            "prompt_low_storage_action",
        )

        assertEquals("FPS +", strings["app_name"])
        for (key in requiredKeys) {
            val value = strings[key]
            assertNotNull("Missing required string resource '$key'", value)
            assertTrue("String resource '$key' must not be blank", value!!.isNotBlank())
        }
    }

    @Test
    fun `strings xml contains no deceptive boost or overclock claims`() {
        val strings = parseStringsXml()

        val violations = strings.entries.mapNotNull { (key, value) ->
            findDeceptivePhrase(value)?.let { match -> "$key='$value' (matched '$match')" }
        }

        assertTrue(
            "Found forbidden deceptive phrases in strings.xml: $violations",
            violations.isEmpty(),
        )
    }

    @Test
    fun `honesty detector flags fake boost wording while allowing FPS + brand`() {
        assertNull(findDeceptivePhrase("Cleared 512 KB from FPS + cache"))
        assertNull(findDeceptivePhrase("FPS + HUD Active"))

        assertNotNull(findDeceptivePhrase("Tap to Boost FPS now"))
        assertNotNull(findDeceptivePhrase("Turbo Boost enabled"))
        assertNotNull(findDeceptivePhrase("1-Tap RAM Cleaner"))
        assertNotNull(findDeceptivePhrase("Get 10x Speed instantly"))
        assertNotNull(findDeceptivePhrase("CPU Overclock active"))
    }

    @Test
    fun `stage 3 format strings render expected measured values cleanly`() {
        val strings = parseStringsXml()

        assertEquals(
            "Measured RAM freed: 128 MB (1200 MB -> 1328 MB free)",
            String.format(Locale.US, strings.getValue("opt_ram_freed_measured"), 128, 1200, 1328),
        )
        assertEquals(
            "Requested background trim for 4 eligible apps",
            String.format(Locale.US, strings.getValue("opt_processes_trimmed_count"), 4),
        )
        assertEquals(
            "Cleared 256 KB from FPS + cache",
            String.format(Locale.US, strings.getValue("opt_cache_cleared_kb"), 256L),
        )
        assertEquals(
            "Storage free: 18.5% (12.4 GB free)",
            String.format(Locale.US, strings.getValue("storage_health_free"), 18.5f, "12.4 GB"),
        )
        assertEquals(
            "Low storage warning (<15% free)",
            strings.getValue("storage_low_warning"),
        )
        assertEquals(
            "Only 11.2% free storage remains. Low free space can slow flash I/O and shader caching—consider freeing space before launching heavy games.",
            String.format(Locale.US, strings.getValue("prompt_low_storage_message"), 11.2f),
        )
    }

    @Test
    fun `intentForPermission specs cover all required permissions across API levels`() {
        val pkg = "com.frameboost.app"

        val dndSpec = PermissionIntentFactory.intentSpecForPermission(
            permission = RequiredPermission.NOTIFICATION_POLICY_DND,
            packageName = pkg,
            sdkInt = Build.VERSION_CODES.TIRAMISU,
        )
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, dndSpec.action)
        assertNull(dndSpec.dataUri)
        assertTrue(dndSpec.stringExtras.isEmpty())

        val writeSettingsSpec = PermissionIntentFactory.intentSpecForPermission(
            permission = RequiredPermission.WRITE_SETTINGS_BRIGHTNESS,
            packageName = pkg,
            sdkInt = Build.VERSION_CODES.TIRAMISU,
        )
        assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, writeSettingsSpec.action)
        assertEquals("package:$pkg", writeSettingsSpec.dataUri)
        assertTrue(writeSettingsSpec.stringExtras.isEmpty())

        val overlaySpec = PermissionIntentFactory.intentSpecForPermission(
            permission = RequiredPermission.OVERLAY_SYSTEM_ALERT_WINDOW,
            packageName = pkg,
            sdkInt = Build.VERSION_CODES.TIRAMISU,
        )
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, overlaySpec.action)
        assertEquals("package:$pkg", overlaySpec.dataUri)
        assertTrue(overlaySpec.stringExtras.isEmpty())

        val notifApi26Spec = PermissionIntentFactory.intentSpecForPermission(
            permission = RequiredPermission.POST_NOTIFICATIONS,
            packageName = pkg,
            sdkInt = Build.VERSION_CODES.O,
        )
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, notifApi26Spec.action)
        assertNull(notifApi26Spec.dataUri)
        assertEquals(mapOf(Settings.EXTRA_APP_PACKAGE to pkg), notifApi26Spec.stringExtras)

        val notifLegacySpec = PermissionIntentFactory.intentSpecForPermission(
            permission = RequiredPermission.POST_NOTIFICATIONS,
            packageName = pkg,
            sdkInt = Build.VERSION_CODES.N_MR1,
        )
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, notifLegacySpec.action)
        assertEquals("package:$pkg", notifLegacySpec.dataUri)
        assertTrue(notifLegacySpec.stringExtras.isEmpty())

        // Verify convenience action/uri/extras helpers agree with intentSpecForPermission
        for (permission in RequiredPermission.entries) {
            for (sdk in listOf(Build.VERSION_CODES.N, Build.VERSION_CODES.O, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
                val spec = PermissionIntentFactory.intentSpecForPermission(permission, pkg, sdk)
                assertEquals(spec.action, PermissionIntentFactory.actionForPermission(permission, sdk))
                assertEquals(spec.dataUri, PermissionIntentFactory.uriForPermission(permission, pkg, sdk))
                assertEquals(spec.stringExtras, PermissionIntentFactory.extrasForPermission(permission, pkg, sdk))
            }
        }
    }

    @Test
    fun `intentForPrompt specs map every system prompt type accurately`() {
        val mappedActions = SystemPromptType.entries.associateWith { prompt ->
            PermissionIntentFactory.actionForPrompt(prompt)
        }

        assertEquals(
            Settings.ACTION_BATTERY_SAVER_SETTINGS,
            mappedActions[SystemPromptType.BATTERY_SAVER_ACTIVE],
        )
        assertEquals(
            Settings.ACTION_SYNC_SETTINGS,
            mappedActions[SystemPromptType.BACKGROUND_SYNC_ACTIVE],
        )
        assertEquals(
            Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            mappedActions[SystemPromptType.LOW_STORAGE_WARNING],
        )

        for (prompt in SystemPromptType.entries) {
            val spec = PermissionIntentFactory.intentSpecForPrompt(prompt)
            assertNotNull("Expected non-null IntentSpec for $prompt", spec)
            assertNull(spec!!.dataUri)
            assertTrue(spec.stringExtras.isEmpty())
        }
    }

    @Test
    fun `named settings specs and launch fallback handle primary and error paths`() {
        val pkg = "com.frameboost.app"
        assertEquals(
            Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
            PermissionIntentFactory.notificationPolicyAccessSpec().action,
        )
        assertEquals(
            PermissionIntentFactory.IntentSpec(
                action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                dataUri = "package:$pkg",
            ),
            PermissionIntentFactory.appDetailsSettingsSpec(pkg),
        )
        assertEquals(
            Settings.ACTION_BATTERY_SAVER_SETTINGS,
            PermissionIntentFactory.batterySaverSettingsSpec().action,
        )
        assertEquals(
            Settings.ACTION_SYNC_SETTINGS,
            PermissionIntentFactory.syncSettingsSpec().action,
        )
        assertEquals(
            Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            PermissionIntentFactory.internalStorageSettingsSpec().action,
        )

        // Injectable singleton can be instantiated directly with zero dependencies
        assertNotNull(PermissionIntentFactory())

        // Primary succeeds -> fallback is never invoked
        var fallbackCalls = 0
        assertTrue(
            PermissionIntentFactory.launchWithFallback(
                primary = {},
                fallback = { fallbackCalls += 1 },
            ),
        )
        assertEquals(0, fallbackCalls)

        // Primary blocked with SecurityException -> fallback succeeds
        var fallbackAfterFailureCalls = 0
        assertTrue(
            PermissionIntentFactory.launchWithFallback(
                primary = { throw SecurityException("Restricted OEM settings") },
                fallback = { fallbackAfterFailureCalls += 1 },
            ),
        )
        assertEquals(1, fallbackAfterFailureCalls)

        // Both primary and fallback fail -> returns false cleanly
        assertFalse(
            PermissionIntentFactory.launchWithFallback(
                primary = { throw SecurityException("Primary blocked") },
                fallback = { throw SecurityException("Fallback blocked") },
            ),
        )
    }

    private fun parseStringsXml(): Map<String, String> {
        val file = locateStringsXml()
        val factory = DocumentBuilderFactory.newInstance()
        val document = factory.newDocumentBuilder().parse(file)
        document.documentElement.normalize()

        val nodes = document.getElementsByTagName("string")
        val result = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as? Element ?: continue
            val name = element.getAttribute("name")
            assertTrue("Found <string> without a name attribute", name.isNotBlank())
            assertFalse("Duplicate <string> resource '$name'", result.containsKey(name))
            result[name] = element.textContent
        }
        return result
    }

    private fun locateStringsXml(): File {
        val directCandidates = listOf(
            File("src/main/res/values/strings.xml"),
            File("app/src/main/res/values/strings.xml"),
        )
        directCandidates.firstOrNull { it.isFile }?.let { return it }

        val startDir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        return generateSequence(startDir) { it.parentFile }
            .take(6)
            .flatMap { dir ->
                sequenceOf(
                    File(dir, "src/main/res/values/strings.xml"),
                    File(dir, "app/src/main/res/values/strings.xml"),
                )
            }
            .firstOrNull { it.isFile }
            ?: error("Could not locate app/src/main/res/values/strings.xml from $startDir")
    }

    private fun findDeceptivePhrase(rawText: String): String? {
        val withoutAppBrand = rawText
            .replace("FPS +", "", ignoreCase = true)
            .replace("FrameBoost", "", ignoreCase = true)
            .replace("Super Boost", "", ignoreCase = false)
        for (pattern in FORBIDDEN_PHRASE_PATTERNS) {
            val match = pattern.find(withoutAppBrand)
            if (match != null) {
                return match.value
            }
        }
        return null
    }

    private companion object {
        val FORBIDDEN_PHRASE_PATTERNS = listOf(
            Regex("\\bturbo\\s+boost\\b", RegexOption.IGNORE_CASE),
            Regex("\\bram\\s+cleaner\\b", RegexOption.IGNORE_CASE),
            Regex("\\b10x\\s+speed\\b", RegexOption.IGNORE_CASE),
            Regex("\\bcpu\\s+overclock\\b", RegexOption.IGNORE_CASE),
            Regex("\\boverclock(ing|ed)?\\b", RegexOption.IGNORE_CASE),
            Regex("\\bboost(er|ing|ed|s)?\\b", RegexOption.IGNORE_CASE),
        )
    }
}
