package com.frameboost.app.domain.repository

import com.frameboost.app.domain.model.ReversibleStateSnapshot
import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for crash-safe pre-session system state snapshots
 * used to restore device settings after a game session or unexpected termination.
 */
interface ReversibleStateRepository {

    /**
     * Observes the currently stored snapshot, or `null` if none exists.
     */
    fun observeSnapshot(): Flow<ReversibleStateSnapshot?>

    /**
     * Returns the stored snapshot only when a restore is still pending, or `null` otherwise.
     */
    suspend fun getPendingSnapshot(): ReversibleStateSnapshot?

    /**
     * Persists [snapshot] atomically before any reversible setting change is applied.
     */
    suspend fun saveSnapshot(snapshot: ReversibleStateSnapshot)

    /**
     * Applies [transform] to the currently persisted snapshot when present.
     */
    suspend fun updateSnapshot(
        transform: (ReversibleStateSnapshot) -> ReversibleStateSnapshot,
    )

    /**
     * Marks any pending snapshot as restored (or clears pending state) once rollback completes.
     */
    suspend fun markRestored()
}
