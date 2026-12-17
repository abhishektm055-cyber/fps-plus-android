package com.frameboost.app.data.repository

import com.frameboost.app.data.local.preferences.ReversibleStateStorage
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM JUnit4 tests for [LocalReversibleStateRepository] verifying delegation
 * to [ReversibleStateStorage] and IO dispatcher routing.
 */
class LocalReversibleStateRepositoryTest {

    @Test
    fun `observeSnapshot forwards storage flow emissions`() = runTest {
        val storage = FakeReversibleStateStorage()
        val repository = LocalReversibleStateRepository(
            storage = storage,
            dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
        )

        assertNull(repository.observeSnapshot().first())

        val snapshot = createSnapshot(restorePending = true)
        repository.saveSnapshot(snapshot)

        assertEquals(snapshot, repository.observeSnapshot().first())
    }

    @Test
    fun `getPendingSnapshot returns snapshot only while restorePending is true`() = runTest {
        val storage = FakeReversibleStateStorage()
        val repository = LocalReversibleStateRepository(
            storage = storage,
            dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
        )

        repository.saveSnapshot(createSnapshot(restorePending = false))
        assertNull(repository.getPendingSnapshot())

        val pending = createSnapshot(restorePending = true)
        repository.saveSnapshot(pending)
        assertEquals(pending, repository.getPendingSnapshot())
    }

    @Test
    fun `updateSnapshot and markRestored delegate through storage`() = runTest {
        val storage = FakeReversibleStateStorage()
        val repository = LocalReversibleStateRepository(
            storage = storage,
            dispatchers = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
        )

        repository.saveSnapshot(createSnapshot(restorePending = true))
        repository.updateSnapshot { current ->
            current.copy(
                originalResolution = "1080x2400",
                originalDensity = 420,
                displayModified = true,
            )
        }

        val updated = repository.getPendingSnapshot()
        assertEquals("1080x2400", updated?.originalResolution)
        assertEquals(420, updated?.originalDensity)
        assertTrue(updated?.displayModified == true)

        repository.markRestored()

        assertNull(repository.getPendingSnapshot())
        val restored = repository.observeSnapshot().first()
        assertFalse(restored?.restorePending ?: true)
        assertFalse(restored?.hasAnyModifiedState() ?: true)
        assertEquals(1, storage.markRestoredCalls)
    }

    private fun createSnapshot(restorePending: Boolean): ReversibleStateSnapshot =
        ReversibleStateSnapshot(
            sessionId = "repo-session-1",
            packageName = "com.example.game",
            capturedAtMillis = 1_700_000_500_000L,
            restorePending = restorePending,
            originalBrightnessMode = 1,
            originalBrightness = 150,
            brightnessModified = true,
        )

    private class FakeReversibleStateStorage : ReversibleStateStorage {
        private var currentSnapshot: ReversibleStateSnapshot? = null
        private val flow = MutableStateFlow<ReversibleStateSnapshot?>(null)
        var markRestoredCalls: Int = 0
            private set

        override fun observeSnapshot(): Flow<ReversibleStateSnapshot?> = flow.asStateFlow()

        override fun getPendingSnapshot(): ReversibleStateSnapshot? =
            currentSnapshot?.takeIf { it.restorePending }

        override fun saveSnapshot(snapshot: ReversibleStateSnapshot) {
            currentSnapshot = snapshot
            flow.value = snapshot
        }

        override fun updateSnapshot(
            transform: (ReversibleStateSnapshot) -> ReversibleStateSnapshot,
        ) {
            val existing = currentSnapshot ?: return
            val next = transform(existing)
            currentSnapshot = next
            flow.value = next
        }

        override fun markRestored() {
            markRestoredCalls += 1
            val existing = currentSnapshot ?: return
            val restored = existing.copy(
                restorePending = false,
                brightnessModified = false,
                dndModified = false,
                animationScalesModified = false,
                displayModified = false,
                gameModeModified = false,
            )
            currentSnapshot = restored
            flow.value = restored
        }
    }

    private class TestDispatcherProvider(
        private val dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val main: CoroutineDispatcher get() = dispatcher
        override val io: CoroutineDispatcher get() = dispatcher
        override val default: CoroutineDispatcher get() = dispatcher
    }
}
