package com.frameboost.app.domain.model

/**
 * Built-in gaming profile presets with honest, device-safe defaults backed by
 * standard Android and optional Shizuku capabilities.
 *
 * @property displayName Human-readable preset label shown in the UI.
 * @property summary Short explanation of what the preset prioritizes.
 * @property defaultBrightnessLevel Optional screen brightness (`0..255`), or `null` to preserve system brightness.
 * @property enableDnd Whether Do Not Disturb should be enabled during a game session by default.
 * @property keepScreenOn Whether the display should remain awake during gameplay by default.
 * @property killBackgroundProcesses Whether best-effort background process cleanup runs before launch.
 * @property defaultAnimationScale Optional system animation scale override, or `null` to use app settings default.
 * @property preferPerformanceGameMode Whether Android 12+ GameMode performance hint is preferred via Shizuku.
 */
enum class PerformanceProfile(
    val displayName: String,
    val summary: String,
    val defaultBrightnessLevel: Int?,
    val enableDnd: Boolean,
    val keepScreenOn: Boolean,
    val killBackgroundProcesses: Boolean,
    val defaultAnimationScale: Float?,
    val preferPerformanceGameMode: Boolean,
) {
    BATTERY_SAVER(
        displayName = "Battery Saver",
        summary = "Lowers display brightness and avoids aggressive background work to reduce heat and battery drain.",
        defaultBrightnessLevel = 102,
        enableDnd = false,
        keepScreenOn = false,
        killBackgroundProcesses = false,
        defaultAnimationScale = null,
        preferPerformanceGameMode = false,
    ),
    BALANCED(
        displayName = "Balanced",
        summary = "Silences distractions and keeps the screen awake while respecting your current brightness.",
        defaultBrightnessLevel = null,
        enableDnd = true,
        keepScreenOn = true,
        killBackgroundProcesses = false,
        defaultAnimationScale = null,
        preferPerformanceGameMode = false,
    ),
    MAX_PERFORMANCE(
        displayName = "Max Performance",
        summary = "Enables DND, clears eligible background processes, trims animations, and requests performance GameMode.",
        defaultBrightnessLevel = null,
        enableDnd = true,
        keepScreenOn = true,
        killBackgroundProcesses = true,
        defaultAnimationScale = 0.0f,
        preferPerformanceGameMode = true,
    ),
}
