package com.frameboost.app.domain.optimizer

import com.frameboost.app.domain.model.ActiveOptimizationSession
import com.frameboost.app.domain.model.LaunchGameResult
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.RestoreResult
import kotlinx.coroutines.flow.StateFlow

/**
 * ViewModel- and service-facing coordinator managing pre-launch diagnostics,
 * session optimization + launch, active session tracking, and deterministic rollback.
 */
interface SessionOptimizerCoordinator {

    /**
     * Live state of the currently running optimized gaming session, or `null` when idle.
     */
    val activeSessionState: StateFlow<ActiveOptimizationSession?>

    /**
     * Evaluates pre-launch device storage, power/sync states, and required permissions.
     */
    suspend fun checkPreLaunchConditions(): PreLaunchConditions

    /**
     * Optimizes device settings according to the game's profile, launches [packageName],
     * and begins tracking the active session when launch succeeds.
     */
    suspend fun optimizeAndLaunch(packageName: String, gameName: String): LaunchGameResult

    /**
     * Ends the active gaming session and restores all modified reversible settings.
     */
    suspend fun endSessionAndRestore(): RestoreResult

    /**
     * Checks for and restores any pending snapshot left behind by an interrupted session.
     */
    suspend fun recoverInterruptedSession(): RestoreResult
}
