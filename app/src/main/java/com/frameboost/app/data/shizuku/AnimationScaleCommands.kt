package com.frameboost.app.data.shizuku

import java.util.Locale

/**
 * Shell command builders and output parser for Android global animation scales.
 */
object AnimationScaleCommands {

    const val MIN_SCALE: Float = 0.0f
    const val MAX_SCALE: Float = 2.0f
    const val DEFAULT_SCALE: Float = 1.0f

    const val KEY_WINDOW_ANIMATION_SCALE = "window_animation_scale"
    const val KEY_TRANSITION_ANIMATION_SCALE = "transition_animation_scale"
    const val KEY_ANIMATOR_DURATION_SCALE = "animator_duration_scale"

    /**
     * Parses stdout from `settings get global <animation_scale_key>`.
     * Android returns `"null"` when a key has never been explicitly written; this defaults to `1.0f`.
     */
    fun parseScaleOutput(raw: String): Float {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) {
            return DEFAULT_SCALE
        }
        val parsed = trimmed.toFloatOrNull() ?: return DEFAULT_SCALE
        if (parsed.isNaN() || parsed.isInfinite()) {
            return DEFAULT_SCALE
        }
        return parsed.coerceIn(MIN_SCALE, MAX_SCALE)
    }

    /**
     * Returns the ordered shell commands to read window, transition, and animator scales.
     */
    fun buildReadCommands(): List<String> = listOf(
        "settings get global $KEY_WINDOW_ANIMATION_SCALE",
        "settings get global $KEY_TRANSITION_ANIMATION_SCALE",
        "settings get global $KEY_ANIMATOR_DURATION_SCALE",
    )

    /**
     * Builds a single shell command setting all three global animation scales to [scale].
     */
    fun buildApplyCommand(scale: Float): String {
        val formatted = formatScale(scale)
        return "settings put global $KEY_WINDOW_ANIMATION_SCALE $formatted && " +
            "settings put global $KEY_TRANSITION_ANIMATION_SCALE $formatted && " +
            "settings put global $KEY_ANIMATOR_DURATION_SCALE $formatted"
    }

    /**
     * Builds a single shell command restoring the three animation scales independently.
     */
    fun buildRestoreCommand(
        windowScale: Float,
        transitionScale: Float,
        animatorScale: Float,
    ): String {
        val w = formatScale(windowScale)
        val t = formatScale(transitionScale)
        val a = formatScale(animatorScale)
        return "settings put global $KEY_WINDOW_ANIMATION_SCALE $w && " +
            "settings put global $KEY_TRANSITION_ANIMATION_SCALE $t && " +
            "settings put global $KEY_ANIMATOR_DURATION_SCALE $a"
    }

    private fun formatScale(scale: Float): String {
        val safe = if (scale.isNaN() || scale.isInfinite()) {
            DEFAULT_SCALE
        } else {
            scale.coerceIn(MIN_SCALE, MAX_SCALE)
        }
        return String.format(Locale.US, "%.2f", safe)
            .trimEnd('0')
            .let { if (it.endsWith('.')) "${it}0" else it }
    }
}
