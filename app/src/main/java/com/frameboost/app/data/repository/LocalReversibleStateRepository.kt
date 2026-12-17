package com.frameboost.app.data.repository

import com.frameboost.app.data.local.preferences.ReversibleStateStorage
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ReversibleStateRepository] implementation backed by crash-safe [ReversibleStateStorage].
 */
@Singleton
class LocalReversibleStateRepository @Inject constructor(
    private val storage: ReversibleStateStorage,
    private val dispatchers: DispatcherProvider,
) : ReversibleStateRepository {

    override fun observeSnapshot(): Flow<ReversibleStateSnapshot?> = storage.observeSnapshot()

    override suspend fun getPendingSnapshot(): ReversibleStateSnapshot? =
        withContext(dispatchers.io) {
            storage.getPendingSnapshot()
        }

    override suspend fun saveSnapshot(snapshot: ReversibleStateSnapshot) {
        withContext(dispatchers.io) {
            storage.saveSnapshot(snapshot)
        }
    }

    override suspend fun updateSnapshot(
        transform: (ReversibleStateSnapshot) -> ReversibleStateSnapshot,
    ) {
        withContext(dispatchers.io) {
            storage.updateSnapshot(transform)
        }
    }

    override suspend fun markRestored() {
        withContext(dispatchers.io) {
            storage.markRestored()
        }
    }
}
