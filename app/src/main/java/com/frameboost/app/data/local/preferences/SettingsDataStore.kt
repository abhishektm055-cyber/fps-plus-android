package com.frameboost.app.data.local.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SuperBoostModePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages global [AppSettings] persistence in Jetpack Preferences [DataStore].
 *
 * Accepts an injected [DataStore] so production code can use the application
 * context store while unit tests pass temporary [PreferenceDataStoreFactory] instances.
 */
@Singleton
class SettingsDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    /**
     * Cold stream of [AppSettings] that recovers from storage [IOException]s
     * by emitting [AppSettings] defaults and clamps numeric settings within bounds.
     */
    val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map(::mapPreferences)
        .distinctUntilChanged()

    /**
     * Reads the current [AppSettings] snapshot from [DataStore].
     */
    suspend fun getSettings(): AppSettings = settingsFlow.first()

    /**
     * Persists the thermal threshold in degrees Celsius, clamped to
     * [[MIN_THERMAL_THRESHOLD_CELSIUS], [MAX_THERMAL_THRESHOLD_CELSIUS]].
     */
    suspend fun setThermalThresholdCelsius(thresholdCelsius: Float) {
        val clamped = clampFloat(
            value = thresholdCelsius,
            min = MIN_THERMAL_THRESHOLD_CELSIUS,
            max = MAX_THERMAL_THRESHOLD_CELSIUS,
            fallback = DEFAULT_SETTINGS.thermalThresholdCelsius,
        )
        dataStore.edit { preferences ->
            preferences[Keys.THERMAL_THRESHOLD_CELSIUS] = clamped
        }
    }

    /**
     * Persists whether thermal protection lowers brightness automatically.
     */
    suspend fun setAutoLowerBrightnessOnThermal(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.AUTO_LOWER_BRIGHTNESS_ON_THERMAL] = enabled
        }
    }

    /**
     * Persists whether the floating telemetry overlay is globally enabled.
     */
    suspend fun setOverlayEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.OVERLAY_ENABLED] = enabled
        }
    }

    /**
     * Persists whether the floating overlay opens in its expanded layout by default.
     */
    suspend fun setOverlayExpandedByDefault(expanded: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.OVERLAY_EXPANDED_BY_DEFAULT] = expanded
        }
    }

    /**
     * Persists onboarding completion state.
     */
    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    /**
     * Persists whether optional Shizuku privileged controls are enabled.
     */
    suspend fun setAdvancedModeEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ADVANCED_MODE_ENABLED] = enabled
        }
    }

    /**
     * Persists the default fallback animation scale, clamped to
     * [[MIN_ANIMATION_SCALE], [MAX_ANIMATION_SCALE]].
     */
    suspend fun setDefaultAnimationScale(scale: Float) {
        val clamped = clampFloat(
            value = scale,
            min = MIN_ANIMATION_SCALE,
            max = MAX_ANIMATION_SCALE,
            fallback = DEFAULT_SETTINGS.defaultAnimationScale,
        )
        dataStore.edit { preferences ->
            preferences[Keys.DEFAULT_ANIMATION_SCALE] = clamped
        }
    }

    /**
     * Persists the auto-revert timeout for display resolution changes in seconds,
     * clamped to [[MIN_AUTO_REVERT_RESOLUTION_SECONDS], [MAX_AUTO_REVERT_RESOLUTION_SECONDS]].
     */
    suspend fun setAutoRevertResolutionSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(
            MIN_AUTO_REVERT_RESOLUTION_SECONDS,
            MAX_AUTO_REVERT_RESOLUTION_SECONDS,
        )
        dataStore.edit { preferences ->
            preferences[Keys.AUTO_REVERT_RESOLUTION_SECONDS] = clamped
        }
    }

    suspend fun setSuperBoostEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SUPER_BOOST_ENABLED] = enabled
        }
    }

    suspend fun setSuperBoostIntervalSeconds(seconds: Int) {
        val normalized = normalizeSuperBoostInterval(seconds)
        dataStore.edit { preferences ->
            preferences[Keys.SUPER_BOOST_INTERVAL_SECONDS] = normalized
        }
    }

    suspend fun setSuperBoostAvailRamThresholdPercent(percent: Int) {
        val clamped = percent.coerceIn(
            MIN_SUPER_BOOST_RAM_THRESHOLD_PERCENT,
            MAX_SUPER_BOOST_RAM_THRESHOLD_PERCENT,
        )
        dataStore.edit { preferences ->
            preferences[Keys.SUPER_BOOST_AVAIL_RAM_THRESHOLD_PERCENT] = clamped
        }
    }

    suspend fun setSuperBoostDeepModeWarningShown(shown: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SUPER_BOOST_DEEP_MODE_WARNING_SHOWN] = shown
        }
    }

    suspend fun setSuperBoostProtectedPackages(packages: Set<String>) {
        dataStore.edit { preferences ->
            preferences[Keys.SUPER_BOOST_PROTECTED_PACKAGES] = packages.toSet()
            preferences[Keys.SUPER_BOOST_PROTECTED_SEEDED] = true
        }
    }

    suspend fun setDefaultProfile(profile: PerformanceProfile) {
        dataStore.edit { preferences ->
            preferences[Keys.DEFAULT_PROFILE] = profile.name
        }
    }

    suspend fun setSuperBoostModePreference(mode: SuperBoostModePreference) {
        dataStore.edit { preferences ->
            preferences[Keys.SUPER_BOOST_MODE_PREFERENCE] = mode.name
        }
    }

    suspend fun requestOverlayPositionReset() {
        dataStore.edit { preferences ->
            val current = preferences[Keys.OVERLAY_POSITION_RESET_COUNT] ?: 0
            preferences[Keys.OVERLAY_POSITION_RESET_COUNT] = current + 1
        }
    }

    suspend fun setOverlayMetricVisibility(
        showFps: Boolean? = null,
        showOnePercentLow: Boolean? = null,
        showFrameTime: Boolean? = null,
        showRam: Boolean? = null,
        showCpu: Boolean? = null,
        showGpu: Boolean? = null,
        showBatteryTemp: Boolean? = null,
        showThermalStatus: Boolean? = null,
    ) {
        dataStore.edit { preferences ->
            showFps?.let { preferences[Keys.OVERLAY_SHOW_FPS] = it }
            showOnePercentLow?.let { preferences[Keys.OVERLAY_SHOW_ONE_PERCENT_LOW] = it }
            showFrameTime?.let { preferences[Keys.OVERLAY_SHOW_FRAME_TIME] = it }
            showRam?.let { preferences[Keys.OVERLAY_SHOW_RAM] = it }
            showCpu?.let { preferences[Keys.OVERLAY_SHOW_CPU] = it }
            showGpu?.let { preferences[Keys.OVERLAY_SHOW_GPU] = it }
            showBatteryTemp?.let { preferences[Keys.OVERLAY_SHOW_BATTERY_TEMP] = it }
            showThermalStatus?.let { preferences[Keys.OVERLAY_SHOW_THERMAL_STATUS] = it }
        }
    }

    suspend fun resetToDefaults() {
        dataStore.edit { preferences ->
            val keepOnboarding = preferences[Keys.ONBOARDING_COMPLETED] ?: false
            preferences.clear()
            preferences[Keys.ONBOARDING_COMPLETED] = keepOnboarding
        }
    }

    private fun mapPreferences(preferences: Preferences): AppSettings {
        val protectedSeeded = preferences[Keys.SUPER_BOOST_PROTECTED_SEEDED] == true
        val protectedPackages = if (protectedSeeded) {
            preferences[Keys.SUPER_BOOST_PROTECTED_PACKAGES] ?: emptySet()
        } else {
            DEFAULT_SETTINGS.superBoostProtectedPackages
        }
        val defaultProfile = preferences[Keys.DEFAULT_PROFILE]?.let { raw ->
            PerformanceProfile.entries.firstOrNull { it.name == raw }
        } ?: DEFAULT_SETTINGS.defaultProfile
        val sbModePref = preferences[Keys.SUPER_BOOST_MODE_PREFERENCE]?.let { raw ->
            SuperBoostModePreference.entries.firstOrNull { it.name == raw }
        } ?: DEFAULT_SETTINGS.superBoostModePreference

        return AppSettings(
            thermalThresholdCelsius = clampFloat(
                value = preferences[Keys.THERMAL_THRESHOLD_CELSIUS]
                    ?: DEFAULT_SETTINGS.thermalThresholdCelsius,
                min = MIN_THERMAL_THRESHOLD_CELSIUS,
                max = MAX_THERMAL_THRESHOLD_CELSIUS,
                fallback = DEFAULT_SETTINGS.thermalThresholdCelsius,
            ),
            autoLowerBrightnessOnThermal = preferences[Keys.AUTO_LOWER_BRIGHTNESS_ON_THERMAL]
                ?: DEFAULT_SETTINGS.autoLowerBrightnessOnThermal,
            overlayEnabled = preferences[Keys.OVERLAY_ENABLED]
                ?: DEFAULT_SETTINGS.overlayEnabled,
            overlayExpandedByDefault = preferences[Keys.OVERLAY_EXPANDED_BY_DEFAULT]
                ?: DEFAULT_SETTINGS.overlayExpandedByDefault,
            onboardingCompleted = preferences[Keys.ONBOARDING_COMPLETED]
                ?: DEFAULT_SETTINGS.onboardingCompleted,
            advancedModeEnabled = preferences[Keys.ADVANCED_MODE_ENABLED]
                ?: DEFAULT_SETTINGS.advancedModeEnabled,
            defaultAnimationScale = clampFloat(
                value = preferences[Keys.DEFAULT_ANIMATION_SCALE]
                    ?: DEFAULT_SETTINGS.defaultAnimationScale,
                min = MIN_ANIMATION_SCALE,
                max = MAX_ANIMATION_SCALE,
                fallback = DEFAULT_SETTINGS.defaultAnimationScale,
            ),
            autoRevertResolutionSeconds = (
                preferences[Keys.AUTO_REVERT_RESOLUTION_SECONDS]
                    ?: DEFAULT_SETTINGS.autoRevertResolutionSeconds
                ).coerceIn(
                MIN_AUTO_REVERT_RESOLUTION_SECONDS,
                MAX_AUTO_REVERT_RESOLUTION_SECONDS,
            ),
            superBoostEnabled = preferences[Keys.SUPER_BOOST_ENABLED]
                ?: DEFAULT_SETTINGS.superBoostEnabled,
            superBoostIntervalSeconds = normalizeSuperBoostInterval(
                preferences[Keys.SUPER_BOOST_INTERVAL_SECONDS]
                    ?: DEFAULT_SETTINGS.superBoostIntervalSeconds,
            ),
            superBoostAvailRamThresholdPercent = (
                preferences[Keys.SUPER_BOOST_AVAIL_RAM_THRESHOLD_PERCENT]
                    ?: DEFAULT_SETTINGS.superBoostAvailRamThresholdPercent
                ).coerceIn(
                MIN_SUPER_BOOST_RAM_THRESHOLD_PERCENT,
                MAX_SUPER_BOOST_RAM_THRESHOLD_PERCENT,
            ),
            superBoostDeepModeWarningShown = preferences[Keys.SUPER_BOOST_DEEP_MODE_WARNING_SHOWN]
                ?: DEFAULT_SETTINGS.superBoostDeepModeWarningShown,
            superBoostProtectedPackages = protectedPackages,
            defaultProfile = defaultProfile,
            superBoostModePreference = sbModePref,
            overlayPositionResetCount = preferences[Keys.OVERLAY_POSITION_RESET_COUNT]
                ?: DEFAULT_SETTINGS.overlayPositionResetCount,
            overlayShowFps = preferences[Keys.OVERLAY_SHOW_FPS]
                ?: DEFAULT_SETTINGS.overlayShowFps,
            overlayShowOnePercentLow = preferences[Keys.OVERLAY_SHOW_ONE_PERCENT_LOW]
                ?: DEFAULT_SETTINGS.overlayShowOnePercentLow,
            overlayShowFrameTime = preferences[Keys.OVERLAY_SHOW_FRAME_TIME]
                ?: DEFAULT_SETTINGS.overlayShowFrameTime,
            overlayShowRam = preferences[Keys.OVERLAY_SHOW_RAM]
                ?: DEFAULT_SETTINGS.overlayShowRam,
            overlayShowCpu = preferences[Keys.OVERLAY_SHOW_CPU]
                ?: DEFAULT_SETTINGS.overlayShowCpu,
            overlayShowGpu = preferences[Keys.OVERLAY_SHOW_GPU]
                ?: DEFAULT_SETTINGS.overlayShowGpu,
            overlayShowBatteryTemp = preferences[Keys.OVERLAY_SHOW_BATTERY_TEMP]
                ?: DEFAULT_SETTINGS.overlayShowBatteryTemp,
            overlayShowThermalStatus = preferences[Keys.OVERLAY_SHOW_THERMAL_STATUS]
                ?: DEFAULT_SETTINGS.overlayShowThermalStatus,
        )
    }

    private fun normalizeSuperBoostInterval(seconds: Int): Int = when {
        seconds <= 30 -> 30
        seconds <= 60 -> 60
        else -> 120
    }

    private fun clampFloat(
        value: Float,
        min: Float,
        max: Float,
        fallback: Float,
    ): Float = if (value.isNaN()) fallback else value.coerceIn(min, max)

    internal object Keys {
        val THERMAL_THRESHOLD_CELSIUS = floatPreferencesKey("thermal_threshold_celsius")
        val AUTO_LOWER_BRIGHTNESS_ON_THERMAL =
            booleanPreferencesKey("auto_lower_brightness_on_thermal")
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val OVERLAY_EXPANDED_BY_DEFAULT =
            booleanPreferencesKey("overlay_expanded_by_default")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val ADVANCED_MODE_ENABLED = booleanPreferencesKey("advanced_mode_enabled")
        val DEFAULT_ANIMATION_SCALE = floatPreferencesKey("default_animation_scale")
        val AUTO_REVERT_RESOLUTION_SECONDS =
            intPreferencesKey("auto_revert_resolution_seconds")
        val SUPER_BOOST_ENABLED =
            booleanPreferencesKey("super_boost_enabled")
        val SUPER_BOOST_INTERVAL_SECONDS =
            intPreferencesKey("super_boost_interval_seconds")
        val SUPER_BOOST_AVAIL_RAM_THRESHOLD_PERCENT =
            intPreferencesKey("super_boost_avail_ram_threshold_percent")
        val SUPER_BOOST_DEEP_MODE_WARNING_SHOWN =
            booleanPreferencesKey("super_boost_deep_mode_warning_shown")
        val SUPER_BOOST_PROTECTED_PACKAGES =
            stringSetPreferencesKey("super_boost_protected_packages")
        val SUPER_BOOST_PROTECTED_SEEDED =
            booleanPreferencesKey("super_boost_protected_seeded")
        val DEFAULT_PROFILE =
            stringPreferencesKey("default_profile")
        val SUPER_BOOST_MODE_PREFERENCE =
            stringPreferencesKey("super_boost_mode_preference")
        val OVERLAY_POSITION_RESET_COUNT =
            intPreferencesKey("overlay_position_reset_count")
        val OVERLAY_SHOW_FPS =
            booleanPreferencesKey("overlay_show_fps")
        val OVERLAY_SHOW_ONE_PERCENT_LOW =
            booleanPreferencesKey("overlay_show_one_percent_low")
        val OVERLAY_SHOW_FRAME_TIME =
            booleanPreferencesKey("overlay_show_frame_time")
        val OVERLAY_SHOW_RAM =
            booleanPreferencesKey("overlay_show_ram")
        val OVERLAY_SHOW_CPU =
            booleanPreferencesKey("overlay_show_cpu")
        val OVERLAY_SHOW_GPU =
            booleanPreferencesKey("overlay_show_gpu")
        val OVERLAY_SHOW_BATTERY_TEMP =
            booleanPreferencesKey("overlay_show_battery_temp")
        val OVERLAY_SHOW_THERMAL_STATUS =
            booleanPreferencesKey("overlay_show_thermal_status")
    }

    companion object {
        const val MIN_THERMAL_THRESHOLD_CELSIUS = 30.0f
        const val MAX_THERMAL_THRESHOLD_CELSIUS = 55.0f
        const val MIN_ANIMATION_SCALE = 0.0f
        const val MAX_ANIMATION_SCALE = 1.0f
        const val MIN_AUTO_REVERT_RESOLUTION_SECONDS = 5
        const val MAX_AUTO_REVERT_RESOLUTION_SECONDS = 60
        const val MIN_SUPER_BOOST_RAM_THRESHOLD_PERCENT = 5
        const val MAX_SUPER_BOOST_RAM_THRESHOLD_PERCENT = 90

        private val DEFAULT_SETTINGS = AppSettings()
    }
}
