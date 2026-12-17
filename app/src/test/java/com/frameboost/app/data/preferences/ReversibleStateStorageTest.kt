package com.frameboost.app.data.preferences

import android.content.SharedPreferences
import com.frameboost.app.data.local.preferences.SharedPreferencesReversibleStateStorage
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Pure JVM unit tests for [SharedPreferencesReversibleStateStorage] verifying
 * synchronous `commit()` crash-safety, process-restart reload, incremental
 * nullable original preservation, and restore completion.
 */
class ReversibleStateStorageTest {

    @Test
    fun `initial state has no pending snapshot and emits null`() = runTest {
        val fakePrefs = FakeSharedPreferences()
        val storage = SharedPreferencesReversibleStateStorage(fakePrefs)

        assertNull(storage.getPendingSnapshot())
        assertNull(storage.observeSnapshot().first())
    }

    @Test
    fun `saveSnapshot persists pre-tweak originals synchronously via commit without apply`() =
        runTest {
            val fakePrefs = FakeSharedPreferences()
            val storage = SharedPreferencesReversibleStateStorage(fakePrefs)
            val snapshot = ReversibleStateSnapshot(
                sessionId = "session-1",
                packageName = "com.example.fps",
                capturedAtMillis = 1_700_000_000_000L,
                restorePending = true,
                originalBrightnessMode = 1,
                originalBrightness = 145,
                brightnessModified = true,
                originalDndFilter = 1,
                dndModified = true,
            )

            storage.saveSnapshot(snapshot)

            assertEquals(1, fakePrefs.commitCount)
            assertEquals(0, fakePrefs.applyCount)
            assertEquals(snapshot, storage.getPendingSnapshot())
            assertEquals(snapshot, storage.observeSnapshot().first())
        }

    @Test
    fun `crash recovery reloads pending snapshot from a second storage instance`() = runTest {
        val fakePrefs = FakeSharedPreferences()
        val firstProcessStorage = SharedPreferencesReversibleStateStorage(fakePrefs)
        val captured = ReversibleStateSnapshot(
            sessionId = "session-crash",
            packageName = "com.example.shooter",
            capturedAtMillis = 1_700_000_123_000L,
            restorePending = true,
            originalBrightnessMode = 0,
            originalBrightness = 0,
            brightnessModified = true,
            originalDndFilter = 2,
            dndModified = true,
            originalWindowAnimationScale = 0.0f,
            originalTransitionAnimationScale = 0.5f,
            originalAnimatorDurationScale = 1.0f,
            animationScalesModified = true,
            originalResolution = "1080x2400",
            originalDensity = 420,
            displayModified = true,
            originalGameMode = 1,
            gameModeModified = true,
        )
        firstProcessStorage.saveSnapshot(captured)

        val recoveredStorage = SharedPreferencesReversibleStateStorage(fakePrefs)

        assertEquals(captured, recoveredStorage.getPendingSnapshot())
        assertEquals(captured, recoveredStorage.observeSnapshot().first())
    }

    @Test
    fun `updateSnapshot preserves captured brightness and dnd originals when adding animation and display originals`() =
        runTest {
            val fakePrefs = FakeSharedPreferences()
            val storage = SharedPreferencesReversibleStateStorage(fakePrefs)
            val initial = ReversibleStateSnapshot(
                sessionId = "session-inc",
                packageName = "com.example.moba",
                capturedAtMillis = 1_700_000_200_000L,
                restorePending = true,
                originalBrightnessMode = 1,
                originalBrightness = 180,
                brightnessModified = true,
                originalDndFilter = 1,
                dndModified = true,
            )
            storage.saveSnapshot(initial)

            // Update using copy() to add animation scale originals
            storage.updateSnapshot { current ->
                current.copy(
                    originalWindowAnimationScale = 1.0f,
                    originalTransitionAnimationScale = 1.0f,
                    originalAnimatorDurationScale = 1.0f,
                    animationScalesModified = true,
                )
            }

            // Simulate a caller constructing a partial snapshot without re-specifying prior originals
            storage.updateSnapshot { current ->
                ReversibleStateSnapshot(
                    sessionId = current.sessionId,
                    packageName = current.packageName,
                    capturedAtMillis = current.capturedAtMillis,
                    restorePending = true,
                    brightnessModified = current.brightnessModified,
                    dndModified = current.dndModified,
                    animationScalesModified = current.animationScalesModified,
                    originalResolution = "1080x2400",
                    originalDensity = 440,
                    displayModified = true,
                    originalGameMode = 1,
                    gameModeModified = true,
                )
            }

            val updated = storage.getPendingSnapshot()
            assertNotNull(updated)
            assertEquals(1, updated!!.originalBrightnessMode)
            assertEquals(180, updated.originalBrightness)
            assertTrue(updated.brightnessModified)
            assertEquals(1, updated.originalDndFilter)
            assertTrue(updated.dndModified)
            assertEquals(1.0f, updated.originalWindowAnimationScale ?: -1f, 0.0001f)
            assertEquals(1.0f, updated.originalTransitionAnimationScale ?: -1f, 0.0001f)
            assertEquals(1.0f, updated.originalAnimatorDurationScale ?: -1f, 0.0001f)
            assertTrue(updated.animationScalesModified)
            assertEquals("1080x2400", updated.originalResolution)
            assertEquals(440, updated.originalDensity)
            assertTrue(updated.displayModified)
            assertEquals(1, updated.originalGameMode)
            assertTrue(updated.gameModeModified)
            assertEquals(3, fakePrefs.commitCount)
            assertEquals(0, fakePrefs.applyCount)
        }

    @Test
    fun `updateSnapshot is a no-op when no snapshot exists`() = runTest {
        val fakePrefs = FakeSharedPreferences()
        val storage = SharedPreferencesReversibleStateStorage(fakePrefs)

        storage.updateSnapshot { snapshot ->
            snapshot.copy(brightnessModified = true)
        }

        assertEquals(0, fakePrefs.commitCount)
        assertNull(storage.getPendingSnapshot())
        assertNull(storage.observeSnapshot().first())
    }

    @Test
    fun `markRestored clears restorePending and modified flags synchronously`() = runTest {
        val fakePrefs = FakeSharedPreferences()
        val storage = SharedPreferencesReversibleStateStorage(fakePrefs)
        storage.saveSnapshot(
            ReversibleStateSnapshot(
                sessionId = "session-restore",
                packageName = "com.example.rpg",
                capturedAtMillis = 1_700_000_300_000L,
                restorePending = true,
                originalBrightnessMode = 1,
                originalBrightness = 120,
                brightnessModified = true,
                originalDndFilter = 1,
                dndModified = true,
                originalWindowAnimationScale = 1.0f,
                animationScalesModified = true,
                originalResolution = "1080x2400",
                originalDensity = 420,
                displayModified = true,
                originalGameMode = 1,
                gameModeModified = true,
            ),
        )

        storage.markRestored()

        assertEquals(2, fakePrefs.commitCount)
        assertEquals(0, fakePrefs.applyCount)
        assertNull(storage.getPendingSnapshot())

        val observed = storage.observeSnapshot().first()
        assertNotNull(observed)
        assertFalse(observed!!.restorePending)
        assertFalse(observed.hasAnyModifiedState())
        assertEquals(120, observed.originalBrightness)

        val reloaded = SharedPreferencesReversibleStateStorage(fakePrefs)
        assertNull(reloaded.getPendingSnapshot())
        assertFalse(reloaded.observeSnapshot().first()!!.restorePending)
    }

    @Test
    fun `saveSnapshot for a new session removes stale nullable fields from prior session`() =
        runTest {
            val fakePrefs = FakeSharedPreferences()
            val storage = SharedPreferencesReversibleStateStorage(fakePrefs)

            storage.saveSnapshot(
                ReversibleStateSnapshot(
                    sessionId = "session-old",
                    packageName = "com.example.old",
                    capturedAtMillis = 1_000L,
                    restorePending = true,
                    originalBrightness = 200,
                    brightnessModified = true,
                    originalResolution = "1440x3200",
                    originalDensity = 560,
                    displayModified = true,
                ),
            )

            val freshSnapshot = ReversibleStateSnapshot(
                sessionId = "session-new",
                packageName = "com.example.new",
                capturedAtMillis = 2_000L,
                restorePending = true,
                originalDndFilter = 1,
                dndModified = true,
            )
            storage.saveSnapshot(freshSnapshot)

            val reloaded = SharedPreferencesReversibleStateStorage(fakePrefs)
            val loaded = reloaded.getPendingSnapshot()
            assertEquals(freshSnapshot, loaded)
            assertNull(loaded?.originalBrightness)
            assertNull(loaded?.originalResolution)
            assertNull(loaded?.originalDensity)
        }

    @Test
    fun `failed commit throws and preserves prior observed snapshot`() = runTest {
        val fakePrefs = FakeSharedPreferences()
        val storage = SharedPreferencesReversibleStateStorage(fakePrefs)
        val initial = ReversibleStateSnapshot(
            sessionId = "session-ok",
            packageName = "com.example.game",
            capturedAtMillis = 1_000L,
            restorePending = true,
            originalBrightness = 110,
            brightnessModified = true,
        )
        storage.saveSnapshot(initial)

        fakePrefs.nextCommitResult = false
        try {
            storage.saveSnapshot(initial.copy(sessionId = "session-fail", originalBrightness = 220))
            fail("Expected IllegalStateException when commit() returns false")
        } catch (_: IllegalStateException) {
            // Expected crash-safety failure propagation
        }

        assertEquals(initial, storage.observeSnapshot().first())
        assertEquals(initial, storage.getPendingSnapshot())
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val store = LinkedHashMap<String, Any?>()
        private val listeners =
            LinkedHashSet<SharedPreferences.OnSharedPreferenceChangeListener>()

        var commitCount: Int = 0
            private set
        var applyCount: Int = 0
            private set
        var nextCommitResult: Boolean = true

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(store)

        override fun getString(key: String?, defValue: String?): String? =
            if (key != null && store.containsKey(key)) store[key] as? String else defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? =
            if (key != null && store.containsKey(key)) {
                (store[key] as? Set<String>)?.toMutableSet()
            } else {
                defValues
            }

        override fun getInt(key: String?, defValue: Int): Int =
            if (key != null && store.containsKey(key)) (store[key] as? Int) ?: defValue else defValue

        override fun getLong(key: String?, defValue: Long): Long =
            if (key != null && store.containsKey(key)) (store[key] as? Long) ?: defValue else defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            if (key != null && store.containsKey(key)) (store[key] as? Float) ?: defValue else defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            if (key != null && store.containsKey(key)) {
                (store[key] as? Boolean) ?: defValue
            } else {
                defValue
            }

        override fun contains(key: String?): Boolean = key != null && store.containsKey(key)

        override fun edit(): SharedPreferences.Editor = FakeEditor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) {
            if (listener != null) listeners.add(listener)
        }

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) {
            if (listener != null) listeners.remove(listener)
        }

        private inner class FakeEditor : SharedPreferences.Editor {
            private val updates = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    if (value == null) {
                        removals.add(key)
                        updates.remove(key)
                    } else {
                        removals.remove(key)
                        updates[key] = value
                    }
                }
            }

            override fun putStringSet(
                key: String?,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = apply {
                if (key != null) {
                    if (values == null) {
                        removals.add(key)
                        updates.remove(key)
                    } else {
                        removals.remove(key)
                        updates[key] = values.toSet()
                    }
                }
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    updates[key] = value
                }
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    updates[key] = value
                }
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    updates[key] = value
                }
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    updates[key] = value
                }
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    updates.remove(key)
                    removals.add(key)
                }
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
                updates.clear()
                removals.clear()
            }

            override fun commit(): Boolean {
                commitCount += 1
                if (!nextCommitResult) {
                    return false
                }
                flush()
                return true
            }

            override fun apply() {
                applyCount += 1
                flush()
            }

            private fun flush() {
                val changedKeys = LinkedHashSet<String>()
                if (clearAll) {
                    changedKeys.addAll(store.keys)
                    store.clear()
                }
                for (key in removals) {
                    if (store.remove(key) != null) {
                        changedKeys.add(key)
                    }
                }
                for ((key, value) in updates) {
                    store[key] = value
                    changedKeys.add(key)
                }
                for (listener in listeners) {
                    for (key in changedKeys) {
                        listener.onSharedPreferenceChanged(this@FakeSharedPreferences, key)
                    }
                }
            }
        }
    }
}
