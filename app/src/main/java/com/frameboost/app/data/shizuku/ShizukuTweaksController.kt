package com.frameboost.app.data.shizuku

import com.frameboost.app.data.telemetry.DisplayMetricsCacheHooks
import com.frameboost.app.data.telemetry.OverlayStateStore
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.shizuku.DisplayMetricsInfo
import com.frameboost.app.domain.shizuku.DisplayScaleTarget
import com.frameboost.app.domain.shizuku.GameModeCommandOutcome
import com.frameboost.app.domain.shizuku.PendingDisplayConfirm
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates privileged Shizuku tweaks with crash-safe pre-change snapshotting
 * and a dual-layer (in-app countdown + out-of-process UserService) 15-second
 * display rollback safety net.
 */
@Singleton
class ShizukuTweaksController internal constructor(
    private val shellExecutor: ShellExecutor,
    private val shizukuGateway: ShizukuGateway,
    private val reversibleStateRepository: ReversibleStateRepository,
    private val dispatchers: DispatcherProvider,
    private val clockMillis: () -> Long,
    private val sessionIdGenerator: () -> String,
    private val confirmTimeoutSeconds: Int,
    private val countdownStepDelay: suspend (Long) -> Unit,
    private val countdownScope: CoroutineScope,
    private val keepAlivePredicate: () -> Boolean = { false },
) {

    @Inject
    constructor(
        shellExecutor: ShellExecutor,
        shizukuGateway: ShizukuGateway,
        reversibleStateRepository: ReversibleStateRepository,
        overlayStateStore: OverlayStateStore,
        sessionOptimizerCoordinator: SessionOptimizerCoordinator,
        dispatchers: DispatcherProvider,
    ) : this(
        shellExecutor = shellExecutor,
        shizukuGateway = shizukuGateway,
        reversibleStateRepository = reversibleStateRepository,
        dispatchers = dispatchers,
        clockMillis = System::currentTimeMillis,
        sessionIdGenerator = { UUID.randomUUID().toString() },
        confirmTimeoutSeconds = DEFAULT_CONFIRM_TIMEOUT_SECONDS,
        countdownStepDelay = { ms -> delay(ms) },
        countdownScope = CoroutineScope(SupervisorJob() + dispatchers.default),
        keepAlivePredicate = {
            overlayStateStore.serviceState.value.isRunning ||
                sessionOptimizerCoordinator.activeSessionState.value != null
        },
    )

    internal constructor(
        shellExecutor: ShellExecutor,
        shizukuGateway: ShizukuGateway,
        reversibleStateRepository: ReversibleStateRepository,
        dispatchers: DispatcherProvider,
    ) : this(
        shellExecutor = shellExecutor,
        shizukuGateway = shizukuGateway,
        reversibleStateRepository = reversibleStateRepository,
        dispatchers = dispatchers,
        clockMillis = System::currentTimeMillis,
        sessionIdGenerator = { UUID.randomUUID().toString() },
        confirmTimeoutSeconds = DEFAULT_CONFIRM_TIMEOUT_SECONDS,
        countdownStepDelay = { ms -> delay(ms) },
        countdownScope = CoroutineScope(SupervisorJob() + dispatchers.default),
    )

    private val operationMutex = Mutex()
    private val _pendingDisplayConfirm = MutableStateFlow<PendingDisplayConfirm?>(null)
    val pendingDisplayConfirm: StateFlow<PendingDisplayConfirm?> = _pendingDisplayConfirm.asStateFlow()

    @Volatile
    private var countdownJob: Job? = null

    @Volatile
    private var revertTimerArmed: Boolean = false

    /**
     * Queries physical and active override display metrics via `wm size` and `wm density`.
     */
    suspend fun readDisplayMetrics(): DisplayMetricsInfo? {
        if (!isShizukuGranted()) return null
        val sizeResult = shellExecutor.execute("wm size")
        if (!sizeResult.isSuccess) return null
        val densityResult = shellExecutor.execute("wm density")
        if (!densityResult.isSuccess) return null
        return DisplayScaleCalculator.parseDisplayMetrics(sizeResult.stdout, densityResult.stdout)
    }

    /**
     * Safely scales display resolution and density to [scale], capturing original
     * `wm size` / `wm density` into [ReversibleStateRepository] and arming the 15s
     * UserService auto-revert timer BEFORE modifying display state.
     */
    suspend fun applyResolutionScale(scale: Float): Result<DisplayScaleTarget> = operationMutex.withLock {
        if (!isShizukuGranted()) {
            return@withLock Result.failure(
                IllegalStateException("Shizuku permission is not granted."),
            )
        }

        val sizeResult = shellExecutor.execute("wm size")
        if (!sizeResult.isSuccess) {
            releaseShellServiceIfIdleLocked()
            return@withLock Result.failure(
                IllegalStateException(
                    sizeResult.errorMessage ?: "Failed to read current display size: ${sizeResult.stderr}",
                ),
            )
        }
        val densityResult = shellExecutor.execute("wm density")
        if (!densityResult.isSuccess) {
            releaseShellServiceIfIdleLocked()
            return@withLock Result.failure(
                IllegalStateException(
                    densityResult.errorMessage ?: "Failed to read current display density: ${densityResult.stderr}",
                ),
            )
        }

        val parsedSize = DisplayScaleCalculator.parseWmSize(sizeResult.stdout)
        if (parsedSize == null) {
            releaseShellServiceIfIdleLocked()
            return@withLock Result.failure(
                IllegalStateException("Unable to parse 'wm size' output: ${sizeResult.stdout.trim()}"),
            )
        }
        val parsedDensity = DisplayScaleCalculator.parseWmDensity(densityResult.stdout)
        if (parsedDensity == null) {
            releaseShellServiceIfIdleLocked()
            return@withLock Result.failure(
                IllegalStateException("Unable to parse 'wm density' output: ${densityResult.stdout.trim()}"),
            )
        }

        val originalSizeArg = if (parsedSize.hasOverride) parsedSize.activeSizeArg else RESET_ARG
        val originalDensityArg = if (parsedDensity.hasOverride) parsedDensity.activeDensity else 0

        val target = DisplayScaleCalculator.computeTarget(
            physicalWidth = parsedSize.physicalWidth,
            physicalHeight = parsedSize.physicalHeight,
            physicalDensity = parsedDensity.physicalDensity,
            requestedScale = scale,
        )

        // Snapshot original display state BEFORE executing any wm size/density commands.
        persistDisplaySnapshot(
            originalResolution = originalSizeArg,
            originalDensity = originalDensityArg,
            displayModified = false,
        )

        // Arm out-of-process auto-revert before mutating the display.
        val timeoutMs = confirmTimeoutSeconds.coerceAtLeast(1) * 1_000L
        val timerArmed = shellExecutor.scheduleDisplayRevert(
            originalSize = originalSizeArg,
            originalDensity = originalDensityArg,
            delayMs = timeoutMs,
        )
        if (!timerArmed) {
            releaseShellServiceIfIdleLocked()
            return@withLock Result.failure(
                IllegalStateException("Unable to arm out-of-process display auto-revert safety timer."),
            )
        }
        revertTimerArmed = true

        persistDisplaySnapshot(
            originalResolution = originalSizeArg,
            originalDensity = originalDensityArg,
            displayModified = true,
        )

        val wmSizeApply = shellExecutor.execute(
            DisplayScaleCalculator.buildWmSizeCommand(target.width, target.height),
        )
        if (!wmSizeApply.isSuccess) {
            val cancelled = shellExecutor.cancelDisplayRevert()
            if (cancelled) revertTimerArmed = false
            markDisplayModified(false)
            releaseShellServiceIfIdleLocked()
            return@withLock Result.failure(
                IllegalStateException(
                    wmSizeApply.errorMessage ?: "Failed to apply 'wm size': ${wmSizeApply.stderr}",
                ),
            )
        }

        val wmDensityApply = shellExecutor.execute(
            DisplayScaleCalculator.buildWmDensityCommand(target.density),
        )
        if (!wmDensityApply.isSuccess) {
            // Size was changed, so roll back size immediately before reporting failure.
            shellExecutor.execute(buildRevertCommand(originalSizeArg, originalDensityArg))
            val cancelled = shellExecutor.cancelDisplayRevert()
            if (cancelled) revertTimerArmed = false
            markDisplayModified(false)
            releaseShellServiceIfIdleLocked()
            return@withLock Result.failure(
                IllegalStateException(
                    wmDensityApply.errorMessage ?: "Failed to apply 'wm density': ${wmDensityApply.stderr}",
                ),
            )
        }

        DisplayMetricsCacheHooks.invalidate()
        startConfirmCountdown(
            PendingDisplayConfirm(
                target = target,
                originalSizeArg = originalSizeArg,
                originalDensityArg = originalDensityArg,
                totalSeconds = confirmTimeoutSeconds,
                secondsRemaining = confirmTimeoutSeconds,
            ),
        )

        Result.success(target)
    }

    /**
     * Confirms the active display scale change and cancels both the in-app countdown
     * and the out-of-process UserService auto-revert timer.
     */
    suspend fun confirmDisplayChange() = operationMutex.withLock {
        val currentCountdown = countdownJob
        countdownJob = null
        currentCountdown?.cancel()
        val hadPending = _pendingDisplayConfirm.value != null
        _pendingDisplayConfirm.value = null
        if (!hadPending && !revertTimerArmed) {
            return@withLock
        }
        withContext(NonCancellable) {
            val cancelled = shellExecutor.cancelDisplayRevert()
            if (cancelled) {
                revertTimerArmed = false
            }
            DisplayMetricsCacheHooks.invalidate()
            releaseShellServiceIfIdleLocked()
        }
    }

    /**
     * Reverts the display to the captured pre-change snapshot (or `wm size reset && wm density reset`
     * if no snapshot exists) and cancels all pending display revert timers.
     */
    suspend fun revertOrResetDisplay(): Boolean = operationMutex.withLock {
        revertOrResetDisplayLocked(cancelCountdownJob = true)
    }

    /**
     * Snapshots all three global animation scales BEFORE applying [scale] via `settings put global`.
     */
    suspend fun applyAnimationScale(scale: Float): Boolean = operationMutex.withLock {
        if (!isShizukuGranted()) return@withLock false

        val readCommands = AnimationScaleCommands.buildReadCommands()
        val readResults = readCommands.map { cmd -> shellExecutor.execute(cmd) }
        if (readResults.any { !it.isSuccess }) {
            return@withLock false
        }

        val originalWindow = AnimationScaleCommands.parseScaleOutput(readResults[0].stdout)
        val originalTransition = AnimationScaleCommands.parseScaleOutput(readResults[1].stdout)
        val originalAnimator = AnimationScaleCommands.parseScaleOutput(readResults[2].stdout)

        persistAnimationSnapshot(
            windowScale = originalWindow,
            transitionScale = originalTransition,
            animatorScale = originalAnimator,
            modified = true,
        )

        val applyResult = shellExecutor.execute(AnimationScaleCommands.buildApplyCommand(scale))
        if (!applyResult.isSuccess) {
            markAnimationModified(false)
            return@withLock false
        }
        true
    }

    /**
     * Runs `cmd game mode <modeArg> <packageName>` best-effort and returns an honest outcome.
     */
    suspend fun setGameModeBestEffort(
        modeArg: String,
        packageName: String,
    ): GameModeCommandOutcome = operationMutex.withLock {
        if (!isShizukuGranted()) {
            return@withLock GameModeCommandOutcome(
                requestedMode = modeArg,
                packageName = packageName,
                succeeded = false,
                rawOutput = "",
                honestNote = "Shizuku permission is not granted; cannot run cmd game mode.",
            )
        }

        val command = try {
            GameModeShellCommands.buildSetGameModeCommand(modeArg, packageName)
        } catch (e: IllegalArgumentException) {
            return@withLock GameModeCommandOutcome(
                requestedMode = modeArg,
                packageName = packageName,
                succeeded = false,
                rawOutput = "",
                honestNote = e.message ?: "Invalid cmd game mode argument.",
            )
        }

        persistGameModeSnapshot(packageName = packageName, modified = false)
        val result = shellExecutor.execute(command)
        val outcome = GameModeShellCommands.interpretOutcome(modeArg, packageName, result)
        if (outcome.succeeded) {
            persistGameModeSnapshot(packageName = packageName, modified = true)
        }
        outcome
    }

    private suspend fun revertOrResetDisplayLocked(cancelCountdownJob: Boolean): Boolean {
        val currentCountdown = countdownJob
        countdownJob = null
        if (cancelCountdownJob) {
            currentCountdown?.cancel()
        }
        _pendingDisplayConfirm.value = null
        return withContext(NonCancellable) {
            if (revertTimerArmed) {
                if (shellExecutor.cancelDisplayRevert()) {
                    revertTimerArmed = false
                }
            }

            if (!isShizukuGranted()) {
                // Shizuku died / is no longer granted; clear stale local binding without holding onto dead state.
                revertTimerArmed = false
                shizukuGateway.releaseShellServiceIfIdle()
                return@withContext false
            }

            val snapshot = reversibleStateRepository.getPendingSnapshot()
            val revertCommand = if (snapshot != null && (snapshot.originalResolution != null || snapshot.originalDensity != null)) {
                buildRevertCommand(
                    originalSizeArg = snapshot.originalResolution ?: RESET_ARG,
                    originalDensityArg = snapshot.originalDensity ?: 0,
                )
            } else {
                DisplayScaleCalculator.buildResetDisplayCommand()
            }

            val result = shellExecutor.execute(revertCommand)
            if (!result.isSuccess) {
                releaseShellServiceIfIdleLocked()
                return@withContext false
            }

            revertTimerArmed = false
            markDisplayModified(false)
            DisplayMetricsCacheHooks.invalidate()
            releaseShellServiceIfIdleLocked()
            true
        }
    }

    private fun releaseShellServiceIfIdleLocked() {
        val liveShizuku = shizukuGateway.connectionState.value == ShizukuConnectionState.GRANTED
        if (liveShizuku && (revertTimerArmed || _pendingDisplayConfirm.value != null)) {
            return
        }
        if (!keepAlivePredicate()) {
            shizukuGateway.releaseShellServiceIfIdle()
        }
    }

    private fun startConfirmCountdown(initial: PendingDisplayConfirm) {
        countdownJob?.cancel()
        _pendingDisplayConfirm.value = initial
        countdownJob = countdownScope.launch {
            try {
                for (remaining in (initial.totalSeconds - 1) downTo 1) {
                    countdownStepDelay(ONE_SECOND_MS)
                    val active = _pendingDisplayConfirm.value ?: return@launch
                    _pendingDisplayConfirm.value = active.copy(secondsRemaining = remaining)
                }
                countdownStepDelay(ONE_SECOND_MS)
                if (_pendingDisplayConfirm.value != null) {
                    operationMutex.withLock {
                        if (_pendingDisplayConfirm.value != null) {
                            revertOrResetDisplayLocked(cancelCountdownJob = false)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    private suspend fun persistDisplaySnapshot(
        originalResolution: String,
        originalDensity: Int,
        displayModified: Boolean,
    ) {
        val existing = reversibleStateRepository.getPendingSnapshot()
        if (existing != null) {
            reversibleStateRepository.updateSnapshot { snapshot ->
                snapshot.copy(
                    restorePending = true,
                    originalResolution = snapshot.originalResolution ?: originalResolution,
                    originalDensity = snapshot.originalDensity ?: originalDensity,
                    displayModified = displayModified,
                )
            }
        } else {
            reversibleStateRepository.saveSnapshot(
                ReversibleStateSnapshot(
                    sessionId = sessionIdGenerator(),
                    packageName = SYSTEM_PACKAGE_FALLBACK,
                    capturedAtMillis = clockMillis(),
                    restorePending = true,
                    originalResolution = originalResolution,
                    originalDensity = originalDensity,
                    displayModified = displayModified,
                ),
            )
        }
    }

    private suspend fun markDisplayModified(modified: Boolean) {
        val existing = reversibleStateRepository.getPendingSnapshot() ?: return
        val updated = existing.copy(displayModified = modified)
        if (!updated.hasAnyModifiedState()) {
            reversibleStateRepository.markRestored()
        } else {
            reversibleStateRepository.updateSnapshot { snapshot ->
                snapshot.copy(displayModified = modified)
            }
        }
    }

    private suspend fun persistAnimationSnapshot(
        windowScale: Float,
        transitionScale: Float,
        animatorScale: Float,
        modified: Boolean,
    ) {
        val existing = reversibleStateRepository.getPendingSnapshot()
        if (existing != null) {
            reversibleStateRepository.updateSnapshot { snapshot ->
                snapshot.copy(
                    restorePending = true,
                    originalWindowAnimationScale =
                        snapshot.originalWindowAnimationScale ?: windowScale,
                    originalTransitionAnimationScale =
                        snapshot.originalTransitionAnimationScale ?: transitionScale,
                    originalAnimatorDurationScale =
                        snapshot.originalAnimatorDurationScale ?: animatorScale,
                    animationScalesModified = modified,
                )
            }
        } else {
            reversibleStateRepository.saveSnapshot(
                ReversibleStateSnapshot(
                    sessionId = sessionIdGenerator(),
                    packageName = SYSTEM_PACKAGE_FALLBACK,
                    capturedAtMillis = clockMillis(),
                    restorePending = true,
                    originalWindowAnimationScale = windowScale,
                    originalTransitionAnimationScale = transitionScale,
                    originalAnimatorDurationScale = animatorScale,
                    animationScalesModified = modified,
                ),
            )
        }
    }

    private suspend fun markAnimationModified(modified: Boolean) {
        val existing = reversibleStateRepository.getPendingSnapshot() ?: return
        val updated = existing.copy(animationScalesModified = modified)
        if (!updated.hasAnyModifiedState()) {
            reversibleStateRepository.markRestored()
        } else {
            reversibleStateRepository.updateSnapshot { snapshot ->
                snapshot.copy(animationScalesModified = modified)
            }
        }
    }

    private suspend fun persistGameModeSnapshot(
        packageName: String,
        modified: Boolean,
    ) {
        val existing = reversibleStateRepository.getPendingSnapshot()
        if (existing != null) {
            reversibleStateRepository.updateSnapshot { snapshot ->
                snapshot.copy(
                    restorePending = true,
                    originalGameMode = snapshot.originalGameMode ?: DEFAULT_GAME_MODE_STANDARD,
                    gameModeModified = modified,
                )
            }
        } else {
            reversibleStateRepository.saveSnapshot(
                ReversibleStateSnapshot(
                    sessionId = sessionIdGenerator(),
                    packageName = packageName,
                    capturedAtMillis = clockMillis(),
                    restorePending = true,
                    originalGameMode = DEFAULT_GAME_MODE_STANDARD,
                    gameModeModified = modified,
                ),
            )
        }
    }

    private fun isShizukuGranted(): Boolean {
        if (shizukuGateway.connectionState.value == ShizukuConnectionState.GRANTED) {
            return true
        }
        return shizukuGateway.refreshState() == ShizukuConnectionState.GRANTED
    }

    private fun buildRevertCommand(
        originalSizeArg: String,
        originalDensityArg: Int,
    ): String {
        val cleanSize = originalSizeArg.trim()
        val sizeCmd = if (cleanSize.isEmpty() || cleanSize.equals(RESET_ARG, ignoreCase = true)) {
            "wm size reset"
        } else {
            "wm size $cleanSize"
        }
        val densityCmd = if (originalDensityArg <= 0) {
            "wm density reset"
        } else {
            "wm density $originalDensityArg"
        }
        return "$sizeCmd && $densityCmd"
    }

    companion object {
        const val DEFAULT_CONFIRM_TIMEOUT_SECONDS = 15
        private const val ONE_SECOND_MS = 1_000L
        private const val RESET_ARG = "reset"
        private const val SYSTEM_PACKAGE_FALLBACK = "android"
        private const val DEFAULT_GAME_MODE_STANDARD = 1
    }
}
