package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.LaunchGameResult
import com.frameboost.app.domain.optimizer.GameLauncherGateway
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Orchestrates optimizing the device, launching the target game, recording its
 * last-played timestamp on success, and immediately restoring system state if
 * the launch fails so settings never remain stranded.
 */
class LaunchGameUseCase internal constructor(
    private val optimizeDeviceUseCase: OptimizeDeviceUseCase,
    private val restoreSystemStateUseCase: RestoreSystemStateUseCase,
    private val gameLauncherGateway: GameLauncherGateway,
    private val gameProfileRepository: GameProfileRepository,
    private val dispatcherProvider: DispatcherProvider,
    private val clockMillis: () -> Long,
) {

    @Inject
    constructor(
        optimizeDeviceUseCase: OptimizeDeviceUseCase,
        restoreSystemStateUseCase: RestoreSystemStateUseCase,
        gameLauncherGateway: GameLauncherGateway,
        gameProfileRepository: GameProfileRepository,
        dispatcherProvider: DispatcherProvider,
    ) : this(
        optimizeDeviceUseCase = optimizeDeviceUseCase,
        restoreSystemStateUseCase = restoreSystemStateUseCase,
        gameLauncherGateway = gameLauncherGateway,
        gameProfileRepository = gameProfileRepository,
        dispatcherProvider = dispatcherProvider,
        clockMillis = System::currentTimeMillis,
    )

    /**
     * Optimizes device settings for [packageName] ([gameName]) and launches the game.
     */
    suspend operator fun invoke(
        packageName: String,
        gameName: String,
    ): LaunchGameResult {
        val report = optimizeDeviceUseCase(
            packageName = packageName,
            gameName = gameName,
        )

        val launchAttempt = runCatchingNonCancellation {
            withContext(dispatcherProvider.main) {
                gameLauncherGateway.launchGame(packageName)
            }
        }

        val launched = launchAttempt.getOrDefault(false)
        if (launched) {
            gameProfileRepository.markPlayed(
                packageName = packageName,
                timestampMillis = clockMillis(),
            )
            return LaunchGameResult(
                optimizationReport = report,
                gameLaunched = true,
                launchError = null,
            )
        }

        // Roll back immediately when the game could not be launched so reversible settings never stick.
        restoreSystemStateUseCase()
        val errorMessage = launchAttempt.exceptionOrNull()?.let { throwable ->
            throwable.message?.takeIf { it.isNotBlank() }
                ?: "Failed to launch ${report.gameName} ($packageName)."
        } ?: "Unable to launch ${report.gameName} ($packageName)."

        return LaunchGameResult(
            optimizationReport = report,
            gameLaunched = false,
            launchError = errorMessage,
        )
    }
}
