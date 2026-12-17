package com.frameboost.app.domain.repository

import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SuperBoostModePreference
import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for global [AppSettings] preferences.
 */
interface SettingsRepository {

    /**
     * Observes the live [AppSettings] stream.
     */
    fun observeSettings(): Flow<AppSettings>

    /**
     * Returns the current [AppSettings] snapshot.
     */
    suspend fun getSettings(): AppSettings

    /**
     * Updates the battery thermal warning/protection threshold in degrees Celsius.
     */
    suspend fun setThermalThresholdCelsius(thresholdCelsius: Float)

    /**
     * Updates whether thermal protection lowers brightness when temperature exceeds threshold.
     */
    suspend fun setAutoLowerBrightnessOnThermal(enabled: Boolean)

    /**
     * Updates whether the floating telemetry overlay feature is enabled globally.
     */
    suspend fun setOverlayEnabled(enabled: Boolean)

    /**
     * Updates whether the floating overlay starts expanded instead of compact.
     */
    suspend fun setOverlayExpandedByDefault(expanded: Boolean)

    /**
     * Marks onboarding completion state.
     */
    suspend fun setOnboardingCompleted(completed: Boolean)

    /**
     * Enables or disables optional Shizuku privileged controls.
     */
    suspend fun setAdvancedModeEnabled(enabled: Boolean)

    /**
     * Updates the fallback animation scale applied when presets defer to app defaults.
     */
    suspend fun setDefaultAnimationScale(scale: Float)

    /**
     * Enables or disables periodic Super Boost background cleanup while gaming.
     */
    suspend fun setSuperBoostEnabled(enabled: Boolean) {}

    /**
     * Sets the Super Boost cleanup interval in seconds (`30`, `60`, or `120`).
     */
    suspend fun setSuperBoostIntervalSeconds(seconds: Int) {}

    /**
     * Sets the available RAM threshold percentage above which Super Boost skips cleanup cycles.
     */
    suspend fun setSuperBoostAvailRamThresholdPercent(percent: Int) {}

    /**
     * Records whether the one-time Shizuku deep `force-stop` warning has been acknowledged.
     */
    suspend fun setSuperBoostDeepModeWarningShown(shown: Boolean) {}

    /**
     * Updates the user-editable set of protected packages excluded from Super Boost cleanup.
     */
    suspend fun setSuperBoostProtectedPackages(packages: Set<String>) {}

    /**
     * Updates the default profile assigned to newly added or unconfigured games.
     */
    suspend fun setDefaultProfile(profile: PerformanceProfile) {}

    /**
     * Updates Super Boost execution mode preference (Auto / Standard / Deep).
     */
    suspend fun setSuperBoostModePreference(mode: SuperBoostModePreference) {}

    /**
     * Requests resetting the floating overlay window back to its default top-left coordinates.
     */
    suspend fun requestOverlayPositionReset() {}

    /**
     * Updates visibility of individual live telemetry rows in the floating overlay HUD.
     */
    suspend fun setOverlayMetricVisibility(
        showFps: Boolean? = null,
        showOnePercentLow: Boolean? = null,
        showFrameTime: Boolean? = null,
        showRam: Boolean? = null,
        showCpu: Boolean? = null,
        showGpu: Boolean? = null,
        showBatteryTemp: Boolean? = null,
        showThermalStatus: Boolean? = null,
    ) {}

    /**
     * Resets all user preferences back to [AppSettings] defaults.
     */
    suspend fun resetToDefaults() {}
}
