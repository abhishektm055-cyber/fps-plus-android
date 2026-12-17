package com.frameboost.app.domain.model

/**
 * Snapshot of original device settings captured BEFORE FrameBoost modifies any
 * system or Shizuku-managed state, enabling deterministic rollback after session
 * exit, process death, or crash recovery.
 */
data class ReversibleStateSnapshot(
    val sessionId: String,
    val packageName: String,
    val capturedAtMillis: Long,
    val restorePending: Boolean,
    val originalBrightnessMode: Int? = null,
    val originalBrightness: Int? = null,
    val brightnessModified: Boolean = false,
    val originalDndFilter: Int? = null,
    val dndModified: Boolean = false,
    val originalWindowAnimationScale: Float? = null,
    val originalTransitionAnimationScale: Float? = null,
    val originalAnimatorDurationScale: Float? = null,
    val animationScalesModified: Boolean = false,
    val originalResolution: String? = null,
    val originalDensity: Int? = null,
    val displayModified: Boolean = false,
    val originalGameMode: Int? = null,
    val gameModeModified: Boolean = false,
) {
    /**
     * Returns `true` if at least one reversible system state flag is marked as modified.
     */
    fun hasAnyModifiedState(): Boolean =
        brightnessModified ||
            dndModified ||
            animationScalesModified ||
            displayModified ||
            gameModeModified
}
