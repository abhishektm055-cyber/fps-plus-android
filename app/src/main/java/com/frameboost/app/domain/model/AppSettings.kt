package com.frameboost.app.domain.model

/**
 * User preference for Super Boost cleanup execution mode.
 */
enum class SuperBoostModePreference(val label: String) {
    AUTO("Auto (Deep when Shizuku granted)"),
    STANDARD("Standard (ActivityManager)"),
    DEEP("Deep (Shizuku force-stop)"),
}

/**
 * Global application preferences controlling thermal safeguards, overlay defaults,
 * onboarding progress, and privileged-mode behavior.
 */
data class AppSettings(
    val thermalThresholdCelsius: Float = 42.0f,
    val autoLowerBrightnessOnThermal: Boolean = true,
    val overlayEnabled: Boolean = true,
    val overlayExpandedByDefault: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val advancedModeEnabled: Boolean = false,
    val defaultAnimationScale: Float = 0.5f,
    val autoRevertResolutionSeconds: Int = 15,
    val superBoostEnabled: Boolean = false,
    val superBoostIntervalSeconds: Int = 60,
    val superBoostAvailRamThresholdPercent: Int = 35,
    val superBoostDeepModeWarningShown: Boolean = false,
    val superBoostProtectedPackages: Set<String> = DEFAULT_PROTECTED_PACKAGES,
    val defaultProfile: PerformanceProfile = PerformanceProfile.BALANCED,
    val superBoostModePreference: SuperBoostModePreference = SuperBoostModePreference.AUTO,
    val overlayPositionResetCount: Int = 0,
    val overlayShowFps: Boolean = true,
    val overlayShowOnePercentLow: Boolean = true,
    val overlayShowFrameTime: Boolean = true,
    val overlayShowRam: Boolean = true,
    val overlayShowCpu: Boolean = true,
    val overlayShowGpu: Boolean = true,
    val overlayShowBatteryTemp: Boolean = true,
    val overlayShowThermalStatus: Boolean = true,
) {
    companion object {
        val SUPER_BOOST_ALLOWED_INTERVALS_SECONDS: List<Int> = listOf(30, 60, 120)

        /**
         * Sensible system-role defaults (dialer, SMS, clock/alarm). User-chosen apps such as
         * messaging or banking are intentionally NOT pre-assumed and are managed via the picker.
         */
        val DEFAULT_PROTECTED_PACKAGES: Set<String> = setOf(
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.android.dialer",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.google.android.deskclock",
            "com.sec.android.app.clockpackage",
            "com.android.deskclock",
        )
    }
}
