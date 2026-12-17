package com.frameboost.app.data.local.preferences

import android.annotation.SuppressLint
import android.content.SharedPreferences
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Crash-safe local persistence contract for [ReversibleStateSnapshot].
 *
 * All writes must commit synchronously to disk before any reversible system
 * or Shizuku tweak is applied so rollback remains deterministic after crashes
 * or process death.
 */
interface ReversibleStateStorage {

    /**
     * Observes the latest persisted [ReversibleStateSnapshot], or `null` when none exists.
     */
    fun observeSnapshot(): Flow<ReversibleStateSnapshot?>

    /**
     * Returns the persisted snapshot only when [ReversibleStateSnapshot.restorePending] is `true`.
     */
    fun getPendingSnapshot(): ReversibleStateSnapshot?

    /**
     * Persists [snapshot] synchronously before any reversible setting change is applied.
     */
    fun saveSnapshot(snapshot: ReversibleStateSnapshot)

    /**
     * Atomically reads the current persisted snapshot, applies [transform],
     * and commits the result synchronously while preserving already-captured
     * original values for the active session.
     */
    fun updateSnapshot(transform: (ReversibleStateSnapshot) -> ReversibleStateSnapshot)

    /**
     * Clears pending restore state (`restorePending = false` and modified flags cleared)
     * and commits synchronously.
     */
    fun markRestored()
}

/**
 * [ReversibleStateStorage] backed by dedicated [SharedPreferences] (`"frameboost_reversible_state"`).
 *
 * Uses synchronous [SharedPreferences.Editor.commit] under an internal lock rather than
 * asynchronous `apply()` so captured original settings are flushed to disk before a tweak executes.
 */
@Singleton
class SharedPreferencesReversibleStateStorage @Inject constructor(
    @Named(PREFS_NAME)
    private val sharedPreferences: SharedPreferences,
) : ReversibleStateStorage {

    private val lock = Any()
    private val snapshotStateFlow = MutableStateFlow(synchronized(lock) { readSnapshotLocked() })

    override fun observeSnapshot(): Flow<ReversibleStateSnapshot?> =
        snapshotStateFlow.asStateFlow()

    override fun getPendingSnapshot(): ReversibleStateSnapshot? = synchronized(lock) {
        val current = readSnapshotLocked()
        snapshotStateFlow.value = current
        current?.takeIf { it.restorePending }
    }

    override fun saveSnapshot(snapshot: ReversibleStateSnapshot) {
        synchronized(lock) {
            commitSnapshotLocked(snapshot)
            snapshotStateFlow.value = snapshot
        }
    }

    override fun updateSnapshot(transform: (ReversibleStateSnapshot) -> ReversibleStateSnapshot) {
        synchronized(lock) {
            val current = readSnapshotLocked()
            if (current == null) {
                snapshotStateFlow.value = null
                return
            }
            val candidate = transform(current)
            val updated = if (candidate.sessionId == current.sessionId) {
                mergeCapturedOriginals(current = current, updated = candidate)
            } else {
                candidate
            }
            commitSnapshotLocked(updated)
            snapshotStateFlow.value = updated
        }
    }

    override fun markRestored() {
        synchronized(lock) {
            val current = readSnapshotLocked()
            if (current == null) {
                snapshotStateFlow.value = null
                return
            }
            val restored = current.copy(
                restorePending = false,
                brightnessModified = false,
                dndModified = false,
                animationScalesModified = false,
                displayModified = false,
                gameModeModified = false,
            )
            commitSnapshotLocked(restored)
            snapshotStateFlow.value = restored
        }
    }

    private fun mergeCapturedOriginals(
        current: ReversibleStateSnapshot,
        updated: ReversibleStateSnapshot,
    ): ReversibleStateSnapshot = updated.copy(
        originalBrightnessMode = updated.originalBrightnessMode ?: current.originalBrightnessMode,
        originalBrightness = updated.originalBrightness ?: current.originalBrightness,
        originalDndFilter = updated.originalDndFilter ?: current.originalDndFilter,
        originalWindowAnimationScale =
            updated.originalWindowAnimationScale ?: current.originalWindowAnimationScale,
        originalTransitionAnimationScale =
            updated.originalTransitionAnimationScale ?: current.originalTransitionAnimationScale,
        originalAnimatorDurationScale =
            updated.originalAnimatorDurationScale ?: current.originalAnimatorDurationScale,
        originalResolution = updated.originalResolution ?: current.originalResolution,
        originalDensity = updated.originalDensity ?: current.originalDensity,
        originalGameMode = updated.originalGameMode ?: current.originalGameMode,
    )

    // Synchronous commit() is required so original device state hits disk before any tweak runs.
    @SuppressLint("ApplySharedPref")
    private fun commitSnapshotLocked(snapshot: ReversibleStateSnapshot) {
        val committed = sharedPreferences.edit()
            .putString(Keys.SESSION_ID, snapshot.sessionId)
            .putString(Keys.PACKAGE_NAME, snapshot.packageName)
            .putLong(Keys.CAPTURED_AT_MILLIS, snapshot.capturedAtMillis)
            .putBoolean(Keys.RESTORE_PENDING, snapshot.restorePending)
            .putIntOrRemove(Keys.ORIGINAL_BRIGHTNESS_MODE, snapshot.originalBrightnessMode)
            .putIntOrRemove(Keys.ORIGINAL_BRIGHTNESS, snapshot.originalBrightness)
            .putBoolean(Keys.BRIGHTNESS_MODIFIED, snapshot.brightnessModified)
            .putIntOrRemove(Keys.ORIGINAL_DND_FILTER, snapshot.originalDndFilter)
            .putBoolean(Keys.DND_MODIFIED, snapshot.dndModified)
            .putFloatOrRemove(
                Keys.ORIGINAL_WINDOW_ANIMATION_SCALE,
                snapshot.originalWindowAnimationScale,
            )
            .putFloatOrRemove(
                Keys.ORIGINAL_TRANSITION_ANIMATION_SCALE,
                snapshot.originalTransitionAnimationScale,
            )
            .putFloatOrRemove(
                Keys.ORIGINAL_ANIMATOR_DURATION_SCALE,
                snapshot.originalAnimatorDurationScale,
            )
            .putBoolean(Keys.ANIMATION_SCALES_MODIFIED, snapshot.animationScalesModified)
            .putStringOrRemove(Keys.ORIGINAL_RESOLUTION, snapshot.originalResolution)
            .putIntOrRemove(Keys.ORIGINAL_DENSITY, snapshot.originalDensity)
            .putBoolean(Keys.DISPLAY_MODIFIED, snapshot.displayModified)
            .putIntOrRemove(Keys.ORIGINAL_GAME_MODE, snapshot.originalGameMode)
            .putBoolean(Keys.GAME_MODE_MODIFIED, snapshot.gameModeModified)
            .commit()

        check(committed) {
            "Failed to synchronously commit reversible state snapshot for session ${snapshot.sessionId}"
        }
    }

    private fun readSnapshotLocked(): ReversibleStateSnapshot? {
        if (!sharedPreferences.contains(Keys.SESSION_ID) ||
            !sharedPreferences.contains(Keys.PACKAGE_NAME)
        ) {
            return null
        }
        val sessionId = sharedPreferences.getString(Keys.SESSION_ID, null) ?: return null
        val packageName = sharedPreferences.getString(Keys.PACKAGE_NAME, null) ?: return null

        return ReversibleStateSnapshot(
            sessionId = sessionId,
            packageName = packageName,
            capturedAtMillis = sharedPreferences.getLong(Keys.CAPTURED_AT_MILLIS, 0L),
            restorePending = sharedPreferences.getBoolean(Keys.RESTORE_PENDING, false),
            originalBrightnessMode = readNullableInt(Keys.ORIGINAL_BRIGHTNESS_MODE),
            originalBrightness = readNullableInt(Keys.ORIGINAL_BRIGHTNESS),
            brightnessModified = sharedPreferences.getBoolean(Keys.BRIGHTNESS_MODIFIED, false),
            originalDndFilter = readNullableInt(Keys.ORIGINAL_DND_FILTER),
            dndModified = sharedPreferences.getBoolean(Keys.DND_MODIFIED, false),
            originalWindowAnimationScale =
                readNullableFloat(Keys.ORIGINAL_WINDOW_ANIMATION_SCALE),
            originalTransitionAnimationScale =
                readNullableFloat(Keys.ORIGINAL_TRANSITION_ANIMATION_SCALE),
            originalAnimatorDurationScale =
                readNullableFloat(Keys.ORIGINAL_ANIMATOR_DURATION_SCALE),
            animationScalesModified =
                sharedPreferences.getBoolean(Keys.ANIMATION_SCALES_MODIFIED, false),
            originalResolution = sharedPreferences.getString(Keys.ORIGINAL_RESOLUTION, null),
            originalDensity = readNullableInt(Keys.ORIGINAL_DENSITY),
            displayModified = sharedPreferences.getBoolean(Keys.DISPLAY_MODIFIED, false),
            originalGameMode = readNullableInt(Keys.ORIGINAL_GAME_MODE),
            gameModeModified = sharedPreferences.getBoolean(Keys.GAME_MODE_MODIFIED, false),
        )
    }

    private fun readNullableInt(key: String): Int? =
        if (sharedPreferences.contains(key)) sharedPreferences.getInt(key, 0) else null

    private fun readNullableFloat(key: String): Float? =
        if (sharedPreferences.contains(key)) {
            sharedPreferences.getFloat(key, Float.NaN).takeUnless { it.isNaN() }
        } else {
            null
        }

    private fun SharedPreferences.Editor.putIntOrRemove(
        key: String,
        value: Int?,
    ): SharedPreferences.Editor = if (value != null) putInt(key, value) else remove(key)

    private fun SharedPreferences.Editor.putFloatOrRemove(
        key: String,
        value: Float?,
    ): SharedPreferences.Editor =
        if (value != null && !value.isNaN()) putFloat(key, value) else remove(key)

    private fun SharedPreferences.Editor.putStringOrRemove(
        key: String,
        value: String?,
    ): SharedPreferences.Editor = if (value != null) putString(key, value) else remove(key)

    private object Keys {
        const val SESSION_ID = "session_id"
        const val PACKAGE_NAME = "package_name"
        const val CAPTURED_AT_MILLIS = "captured_at_millis"
        const val RESTORE_PENDING = "restore_pending"
        const val ORIGINAL_BRIGHTNESS_MODE = "original_brightness_mode"
        const val ORIGINAL_BRIGHTNESS = "original_brightness"
        const val BRIGHTNESS_MODIFIED = "brightness_modified"
        const val ORIGINAL_DND_FILTER = "original_dnd_filter"
        const val DND_MODIFIED = "dnd_modified"
        const val ORIGINAL_WINDOW_ANIMATION_SCALE = "original_window_animation_scale"
        const val ORIGINAL_TRANSITION_ANIMATION_SCALE = "original_transition_animation_scale"
        const val ORIGINAL_ANIMATOR_DURATION_SCALE = "original_animator_duration_scale"
        const val ANIMATION_SCALES_MODIFIED = "animation_scales_modified"
        const val ORIGINAL_RESOLUTION = "original_resolution"
        const val ORIGINAL_DENSITY = "original_density"
        const val DISPLAY_MODIFIED = "display_modified"
        const val ORIGINAL_GAME_MODE = "original_game_mode"
        const val GAME_MODE_MODIFIED = "game_mode_modified"
    }

    companion object {
        const val PREFS_NAME = "frameboost_reversible_state"
    }
}
