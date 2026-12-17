package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.RestoreResult
import javax.inject.Inject

/**
 * Startup and process-death recovery entry point that delegates to
 * [RestoreSystemStateUseCase] to roll back any pending reversible settings
 * left behind by an interrupted gaming session.
 */
class RecoverInterruptedSessionUseCase @Inject constructor(
    private val restoreSystemStateUseCase: RestoreSystemStateUseCase,
) {

    /**
     * Checks for an interrupted session snapshot and restores any modified state.
     */
    suspend operator fun invoke(): RestoreResult = restoreSystemStateUseCase()
}
