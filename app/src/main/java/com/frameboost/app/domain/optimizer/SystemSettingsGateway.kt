package com.frameboost.app.domain.optimizer

import com.frameboost.app.domain.model.BrightnessState

/**
 * Gateway for checking `WRITE_SETTINGS` access and reading, applying, or
 * restoring system screen brightness.
 */
interface SystemSettingsGateway {

    /**
     * Returns `true` when FrameBoost currently holds `Settings.System.canWrite` access.
     */
    fun hasWriteSettingsPermission(): Boolean

    /**
     * Captures the current system brightness mode and level, or `null` if unavailable.
     */
    suspend fun getCurrentBrightness(): BrightnessState?

    /**
     * Applies manual brightness [level] (`0..255`), returning `true` if successfully written.
     */
    suspend fun applyBrightness(level: Int): Boolean

    /**
     * Restores the previously captured [state] (mode and brightness level).
     */
    suspend fun restoreBrightness(state: BrightnessState): Boolean
}
