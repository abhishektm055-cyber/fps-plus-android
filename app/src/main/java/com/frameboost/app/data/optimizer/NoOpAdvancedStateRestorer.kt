package com.frameboost.app.data.optimizer

import com.frameboost.app.domain.model.AdvancedRestoreOutcome
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.optimizer.AdvancedStateRestorer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default no-op [AdvancedStateRestorer] used until privileged (Shizuku) rollback
 * support is wired in Stage 6.
 */
@Singleton
class NoOpAdvancedStateRestorer @Inject constructor() : AdvancedStateRestorer {

    override suspend fun restoreFromSnapshot(
        snapshot: ReversibleStateSnapshot,
    ): AdvancedRestoreOutcome = AdvancedRestoreOutcome()
}
