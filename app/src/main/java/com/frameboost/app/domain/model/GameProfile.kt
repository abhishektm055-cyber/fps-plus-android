package com.frameboost.app.domain.model

/**
 * Immutable per-game configuration combining a base [PerformanceProfile] preset
 * with optional per-game overrides.
 *
 * Any `null` override defers to the selected [profile] default (or global app
 * setting for overlay and fallback animation scale).
 */
data class GameProfile(
    val packageName: String,
    val displayName: String,
    val profile: PerformanceProfile = PerformanceProfile.BALANCED,
    val isUserAdded: Boolean = false,
    val isPinned: Boolean = false,
    val brightnessOverride: Int? = null,
    val enableDndOverride: Boolean? = null,
    val keepScreenOnOverride: Boolean? = null,
    val killBackgroundAppsOverride: Boolean? = null,
    val autoOverlayOverride: Boolean? = null,
    val animationScaleOverride: Float? = null,
    val resolutionScalePercentOverride: Int? = null,
    val usePerformanceGameModeOverride: Boolean? = null,
    val superBoostOverride: Boolean? = null,
    val lastPlayedAtMillis: Long? = null,
    val updatedAtMillis: Long = 0L,
) {
    /**
     * Resolves whether Do Not Disturb should be active for this game.
     */
    fun effectiveEnableDnd(): Boolean = enableDndOverride ?: profile.enableDnd

    /**
     * Resolves whether the screen should be kept awake during this game.
     */
    fun effectiveKeepScreenOn(): Boolean = keepScreenOnOverride ?: profile.keepScreenOn

    /**
     * Resolves whether best-effort background app trimming runs before launching this game.
     */
    fun effectiveKillBackgroundApps(): Boolean =
        killBackgroundAppsOverride ?: profile.killBackgroundProcesses

    /**
     * Resolves target screen brightness in `0..255`, or `null` if system brightness should remain untouched.
     */
    fun effectiveBrightness(): Int? =
        (brightnessOverride ?: profile.defaultBrightnessLevel)
            ?.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)

    /**
     * Resolves the animation scale using precedence:
     * per-game override -> preset default -> global [defaultScale].
     */
    fun effectiveAnimationScale(defaultScale: Float): Float =
        (animationScaleOverride ?: profile.defaultAnimationScale ?: defaultScale)
            .coerceAtLeast(0.0f)

    /**
     * Resolves whether the floating telemetry overlay should auto-start for this game.
     */
    fun effectiveAutoOverlay(globalOverlayEnabled: Boolean): Boolean =
        autoOverlayOverride ?: globalOverlayEnabled

    /**
     * Resolves the optional Shizuku resolution scale override in `50..100`, or `null` if unchanged.
     */
    fun effectiveResolutionScalePercent(): Int? =
        resolutionScalePercentOverride
            ?.coerceIn(MIN_RESOLUTION_SCALE_PERCENT, MAX_RESOLUTION_SCALE_PERCENT)

    /**
     * Resolves whether Android 12+ performance GameMode should be requested when supported.
     */
    fun effectiveUsePerformanceGameMode(): Boolean =
        usePerformanceGameModeOverride ?: profile.preferPerformanceGameMode

    /**
     * Resolves whether Super Boost periodic background cleanup is enabled for this game.
     */
    fun effectiveSuperBoost(globalSuperBoostEnabled: Boolean): Boolean =
        superBoostOverride ?: globalSuperBoostEnabled

    /**
     * Returns `true` if any per-game override differs from profile/global defaults.
     */
    fun hasCustomOverrides(): Boolean =
        brightnessOverride != null ||
            enableDndOverride != null ||
            keepScreenOnOverride != null ||
            killBackgroundAppsOverride != null ||
            autoOverlayOverride != null ||
            animationScaleOverride != null ||
            resolutionScalePercentOverride != null ||
            usePerformanceGameModeOverride != null ||
            superBoostOverride != null

    companion object {
        const val MIN_BRIGHTNESS: Int = 0
        const val MAX_BRIGHTNESS: Int = 255
        const val MIN_RESOLUTION_SCALE_PERCENT: Int = 50
        const val MAX_RESOLUTION_SCALE_PERCENT: Int = 100
    }
}
