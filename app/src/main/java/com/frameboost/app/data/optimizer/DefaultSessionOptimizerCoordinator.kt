package com.frameboost.app.data.optimizer

import com.frameboost.app.domain.model.ActiveOptimizationSession
import com.frameboost.app.domain.model.AdvancedRestoreOutcome
import com.frameboost.app.domain.model.LaunchGameResult
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.RestoreResult
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.usecase.CheckPreLaunchConditionsUseCase
import com.frameboost.app.domain.usecase.LaunchGameUseCase
import com.frameboost.app.domain.usecase.RecoverInterruptedSessionUseCase
import com.frameboost.app.domain.usecase.RestoreSystemStateUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default singleton [SessionOptimizerCoordinator] managing live active-session
 * tracking, serialized optimization + game launch, deterministic session exit
 * restoration, and guarded crash/process-death recovery.
 */
@Singleton
class DefaultSessionOptimizerCoordinator internal constructor(
    private val checkPreLaunchConditionsUseCase: CheckPreLaunchConditionsUseCase,
    private val launchGameUseCase: LaunchGameUseCase,
    private val restoreSystemStateUseCase: RestoreSystemStateUseCase,
    private val recoverInterruptedSessionUseCase: RecoverInterruptedSessionUseCase,
    private val clockMillis: () -> Long,
) : SessionOptimizerCoordinator {

    @Inject
    constructor(
        checkPreLaunchConditionsUseCase: CheckPreLaunchConditionsUseCase,
        launchGameUseCase: LaunchGameUseCase,
        restoreSystemStateUseCase: RestoreSystemStateUseCase,
        recoverInterruptedSessionUseCase: RecoverInterruptedSessionUseCase,
    ) : this(
        checkPreLaunchConditionsUseCase = checkPreLaunchConditionsUseCase,
        launchGameUseCase = launchGameUseCase,
        restoreSystemStateUseCase = restoreSystemStateUseCase,
        recoverInterruptedSessionUseCase = recoverInterruptedSessionUseCase,
        clockMillis = System::currentTimeMillis,
    )

    private val sessionMutex = Mutex()
    private val _activeSessionState = MutableStateFlow<ActiveOptimizationSession?>(null)

    override val activeSessionState: StateFlow<ActiveOptimizationSession?> =
        _activeSessionState.asStateFlow()

    override suspend fun checkPreLaunchConditions(): PreLaunchConditions =
        checkPreLaunchConditionsUseCase()

    override suspend fun optimizeAndLaunch(
        packageName: String,
        gameName: String,
    ): LaunchGameResult = sessionMutex.withLock {
        val result = launchGameUseCase(
            packageName = packageName,
            gameName = gameName,
        )
        if (result.gameLaunched) {
            val report = result.optimizationReport
            _activeSessionState.value = ActiveOptimizationSession(
                sessionId = report.sessionId,
                packageName = report.packageName,
                gameName = report.gameName,
                profile = report.profileUsed,
                keepScreenOnRequested = report.keepScreenOnRequested,
                startedAtMillis = clockMillis(),
                optimizationReport = report,
            )
        } else {
            _activeSessionState.value = null
        }
        result
    }

    override suspend fun endSessionAndRestore(): RestoreResult = sessionMutex.withLock {
        val result = restoreSystemStateUseCase()
        _activeSessionState.value = null
        result
    }

    override suspend fun recoverInterruptedSession(): RestoreResult = sessionMutex.withLock {
        if (_activeSessionState.value != null) {
            return@withLock RestoreResult(
                hadPendingSnapshot = false,
                restoredBrightness = false,
                restoredDnd = false,
                advancedOutcome = AdvancedRestoreOutcome(),
                skippedPermissions = emptyList(),
                remainingErrors = emptyList(),
            )
        }
        recoverInterruptedSessionUseCase()
    }
}
