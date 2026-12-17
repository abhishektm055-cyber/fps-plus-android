package com.frameboost.app.domain.optimizer

import com.frameboost.app.domain.model.AdvancedRestoreOutcome
import com.frameboost.app.domain.model.ReversibleStateSnapshot

/**
 * Hook for optional privileged (e.g. Shizuku) state rollback from a persisted
 * [ReversibleStateSnapshot], defaulting to a no-op when privileged mode is inactive.
 */
interface AdvancedStateRestorer {

    /**
     * Restores any advanced/privileged settings marked as modified in [snapshot].
     */
    suspend fun restoreFromSnapshot(snapshot: ReversibleStateSnapshot): AdvancedRestoreOutcome
}
