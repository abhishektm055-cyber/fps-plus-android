package com.frameboost.app.domain.superboost

import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.SuperBoostModePreference
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

/**
 * Stateful, session-scoped Super Boost background cleanup engine.
 *
 * Lives in the overlay foreground service lifecycle so process death or service stop
 * terminates the cleanup loop cleanly. Every cycle measures real RAM before/after
 * with a ~1.5s settle delay, skips cycles when available RAM exceeds the user's
 * threshold, blocks repeatedly restarting packages (<= 20s on 3 consecutive cycles),
 * backs off the interval after two consecutive low-gain (< 30 MB) cycles, and
 * falls back to Standard mode if Shizuku disconnects mid-session.
 */
class SuperBoostEngine(
    private val selfPackageName: String,
    private val environment: SuperBoostEnvironment,
    private val settingsProvider: suspend () -> AppSettings,
    private val shizukuStateProvider: () -> ShizukuConnectionState,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
) {

    private val _state = MutableStateFlow(SuperBoostState())
    val state: StateFlow<SuperBoostState> = _state.asStateFlow()

    private val consecutiveFastRestarts = HashMap<String, Int>()
    private val sessionBlockedPackages = LinkedHashSet<String>()
    private var consecutiveLowGainCycles: Int = 0
    private var sawDeepModeInSession: Boolean = false
    private var currentActiveIntervalSeconds: Int? = null
    private var lastConfiguredIntervalSeconds: Int? = null

    /**
     * Resets all session-scoped tracking (anti-thrash blocklist, low-gain streak,
     * cycle totals) when a gaming session ends or Super Boost is disabled.
     */
    fun resetSession(enabled: Boolean = false) {
        consecutiveFastRestarts.clear()
        sessionBlockedPackages.clear()
        consecutiveLowGainCycles = 0
        sawDeepModeInSession = false
        currentActiveIntervalSeconds = null
        lastConfiguredIntervalSeconds = null
        _state.value = SuperBoostState(
            enabled = enabled,
            isLoopActive = false,
            effectiveMode = currentModeFor(shizukuStateProvider()),
            statusMessage = if (enabled) "Waiting for foreground game" else "Off",
        )
    }

    /**
     * Runs the periodic Super Boost loop for [foregroundGamePackage] until [shouldContinue]
     * returns `false` or the coroutine is cancelled. Executes Cycle 1 immediately.
     */
    suspend fun runCleanupLoop(
        foregroundGamePackage: String?,
        shouldContinue: () -> Boolean,
    ) {
        while (shouldContinue()) {
            val cycleResult = runSingleCycle(foregroundGamePackage = foregroundGamePackage)
            if (!shouldContinue()) break

            val targetIntervalMs = _state.value.activeIntervalSeconds * 1_000L
            val settledMs = if (cycleResult.skippedReason == null) SETTLE_DELAY_MS else 0L

            if (cycleResult.stoppedPackages.isNotEmpty() && targetIntervalMs >= RESTART_WINDOW_MS) {
                val waitToRestartCheckMs = (RESTART_WINDOW_MS - settledMs).coerceAtLeast(0L)
                if (waitToRestartCheckMs > 0L) {
                    delayFn(waitToRestartCheckMs)
                }
                if (!shouldContinue()) break

                val useShizuku = shizukuStateProvider() == ShizukuConnectionState.GRANTED
                val runningNow = try {
                    environment.readRunningPackages(useShizuku = useShizuku)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    emptySet()
                }
                evaluateRestartWindow(
                    stoppedPackages = cycleResult.stoppedPackages,
                    runningPackagesAfterWindow = runningNow,
                )

                val remainingMs = (targetIntervalMs - settledMs - waitToRestartCheckMs).coerceAtLeast(0L)
                if (remainingMs > 0L && shouldContinue()) {
                    delayFn(remainingMs)
                }
            } else {
                val remainingMs = (targetIntervalMs - settledMs).coerceAtLeast(0L)
                if (remainingMs > 0L && shouldContinue()) {
                    delayFn(remainingMs)
                }
            }
        }
    }

    /**
     * Executes a single Super Boost cleanup cycle (including the 1.5s settle measurement
     * when cleanup runs) and updates [state].
     */
    suspend fun runSingleCycle(foregroundGamePackage: String?): SuperBoostCycleRecord {
        val settings = settingsProvider()
        val configuredInterval = normalizeInterval(settings.superBoostIntervalSeconds)
        if (lastConfiguredIntervalSeconds != configuredInterval) {
            lastConfiguredIntervalSeconds = configuredInterval
            currentActiveIntervalSeconds = configuredInterval
            consecutiveLowGainCycles = 0
        }
        val activeInterval = currentActiveIntervalSeconds ?: configuredInterval

        val shizukuGranted = shizukuStateProvider() == ShizukuConnectionState.GRANTED
        val wantsDeep = settings.superBoostModePreference != SuperBoostModePreference.STANDARD
        val canRunDeep = shizukuGranted && wantsDeep
        val disconnectedFallback = sawDeepModeInSession && wantsDeep && !shizukuGranted
        val mode = if (canRunDeep) {
            sawDeepModeInSession = true
            SuperBoostMode.DEEP
        } else {
            SuperBoostMode.STANDARD
        }

        val now = clockMillis()
        val (ramBeforeMb, totalRamMb) = environment.readMemorySnapshot()
        val availPercentBefore = if (totalRamMb > 0) {
            (ramBeforeMb * 100f) / totalRamMb.toFloat()
        } else {
            0f
        }

        val nextCycleNumber = _state.value.cyclesRun + 1

        if (totalRamMb > 0 && availPercentBefore > settings.superBoostAvailRamThresholdPercent) {
            val skipMsg = "Skipped: avail RAM ${availPercentBefore.roundToInt()}% > " +
                "${settings.superBoostAvailRamThresholdPercent}% threshold"
            val record = SuperBoostCycleRecord(
                cycleNumber = nextCycleNumber,
                timestampMillis = now,
                mode = mode,
                appsStoppedCount = 0,
                stoppedPackages = emptyList(),
                skippedRestartedTooOftenCount = sessionBlockedPackages.size,
                restartedTooOftenPackages = sessionBlockedPackages.toList(),
                ramBeforeMb = ramBeforeMb,
                ramAfterMb = ramBeforeMb,
                ramFreedMb = 0,
                availRamPercentBefore = availPercentBefore,
                skippedReason = skipMsg,
            )
            updateStateAfterCycle(
                record = record,
                activeInterval = activeInterval,
                configuredInterval = configuredInterval,
                disconnectedFallback = disconnectedFallback,
                foregroundGamePackage = foregroundGamePackage,
                statusMessage = if (disconnectedFallback) {
                    "Shizuku lost -> Standard | $skipMsg"
                } else {
                    skipMsg
                },
            )
            return record
        }

        val protectedRoles = environment.readProtectedRoles(useShizuku = canRunDeep)
        if (protectedRoles.isInCall && protectedRoles.activeAudioPackages.isEmpty()) {
            val skipMsg = "Skipped: active voice/phone call"
            val record = SuperBoostCycleRecord(
                cycleNumber = nextCycleNumber,
                timestampMillis = now,
                mode = mode,
                appsStoppedCount = 0,
                stoppedPackages = emptyList(),
                skippedRestartedTooOftenCount = sessionBlockedPackages.size,
                restartedTooOftenPackages = sessionBlockedPackages.toList(),
                ramBeforeMb = ramBeforeMb,
                ramAfterMb = ramBeforeMb,
                ramFreedMb = 0,
                availRamPercentBefore = availPercentBefore,
                skippedReason = skipMsg,
            )
            updateStateAfterCycle(
                record = record,
                activeInterval = activeInterval,
                configuredInterval = configuredInterval,
                disconnectedFallback = disconnectedFallback,
                foregroundGamePackage = foregroundGamePackage,
                statusMessage = skipMsg,
            )
            return record
        }

        val candidates = environment.readCandidatePackages()
        val filterResult = AppEligibilityFilter.filterEligible(
            candidates = candidates,
            selfPackageName = selfPackageName,
            foregroundGamePackage = foregroundGamePackage,
            userProtectedPackages = settings.superBoostProtectedPackages,
            systemRoles = protectedRoles,
            sessionBlockedPackages = sessionBlockedPackages,
        )

        val stoppedPackages = ArrayList<String>(filterResult.eligiblePackages.size)
        var effectiveModeUsed = mode
        var fellBackDuringCycle = disconnectedFallback

        for (pkg in filterResult.eligiblePackages) {
            val useDeepNow = effectiveModeUsed == SuperBoostMode.DEEP &&
                shizukuStateProvider() == ShizukuConnectionState.GRANTED
            if (effectiveModeUsed == SuperBoostMode.DEEP && !useDeepNow) {
                effectiveModeUsed = SuperBoostMode.STANDARD
                fellBackDuringCycle = true
            }

            val ok = if (useDeepNow) {
                val stopped = environment.forceStopDeep(pkg)
                if (!stopped && shizukuStateProvider() != ShizukuConnectionState.GRANTED) {
                    effectiveModeUsed = SuperBoostMode.STANDARD
                    fellBackDuringCycle = true
                    environment.killStandard(pkg)
                } else {
                    stopped
                }
            } else {
                environment.killStandard(pkg)
            }
            if (ok) {
                stoppedPackages += pkg
            }
        }

        delayFn(SETTLE_DELAY_MS)

        val (ramAfterMb, _) = environment.readMemorySnapshot()
        val ramFreedMb = ramAfterMb - ramBeforeMb

        val nextInterval: Int
        val littleToGainNow: Boolean
        if (ramFreedMb < LOW_GAIN_THRESHOLD_MB) {
            consecutiveLowGainCycles += 1
            if (consecutiveLowGainCycles >= LOW_GAIN_STREAK_TO_BACKOFF) {
                nextInterval = backoffIntervalSeconds(activeInterval)
                littleToGainNow = true
            } else {
                nextInterval = activeInterval
                littleToGainNow = false
            }
        } else {
            consecutiveLowGainCycles = 0
            nextInterval = configuredInterval
            littleToGainNow = false
        }
        currentActiveIntervalSeconds = nextInterval

        val record = SuperBoostCycleRecord(
            cycleNumber = nextCycleNumber,
            timestampMillis = clockMillis(),
            mode = effectiveModeUsed,
            appsStoppedCount = stoppedPackages.size,
            stoppedPackages = stoppedPackages,
            skippedRestartedTooOftenCount = sessionBlockedPackages.size,
            restartedTooOftenPackages = sessionBlockedPackages.toList(),
            ramBeforeMb = ramBeforeMb,
            ramAfterMb = ramAfterMb,
            ramFreedMb = ramFreedMb,
            availRamPercentBefore = availPercentBefore,
            skippedReason = null,
        )

        val statusMsg = buildString {
            if (fellBackDuringCycle) {
                append("Shizuku lost -> Standard | ")
            }
            append("${stoppedPackages.size} stopped, ${formatSignedMb(ramFreedMb)}")
            if (littleToGainNow) {
                append(" (little to gain)")
            }
        }

        _state.update { prev ->
            prev.copy(
                enabled = true,
                isLoopActive = true,
                effectiveMode = effectiveModeUsed,
                configuredIntervalSeconds = configuredInterval,
                activeIntervalSeconds = nextInterval,
                cyclesRun = nextCycleNumber,
                totalAppsStopped = prev.totalAppsStopped + stoppedPackages.size,
                totalMbFreed = prev.totalMbFreed + ramFreedMb,
                lastMbFreed = ramFreedMb,
                lastCycleRecord = record,
                skippedRestartedTooOftenCount = sessionBlockedPackages.size,
                restartedTooOftenPackages = sessionBlockedPackages.toSet(),
                littleToGain = littleToGainNow,
                shizukuDisconnectedFallback = fellBackDuringCycle,
                lastCycleSkippedReason = null,
                targetGamePackage = foregroundGamePackage,
                statusMessage = statusMsg,
            )
        }

        return record
    }

    /**
     * Evaluates which packages from [stoppedPackages] came back running within the 20-second
     * restart window. If a package restarts within 20s on 3 consecutive cycles, it is
     * added to [sessionBlockedPackages] for the remainder of the session.
     */
    fun evaluateRestartWindow(
        stoppedPackages: List<String>,
        runningPackagesAfterWindow: Set<String>,
    ) {
        if (stoppedPackages.isEmpty()) return
        for (pkg in stoppedPackages) {
            if (pkg in runningPackagesAfterWindow) {
                val streak = (consecutiveFastRestarts[pkg] ?: 0) + 1
                consecutiveFastRestarts[pkg] = streak
                if (streak >= RESTART_STREAK_LIMIT) {
                    sessionBlockedPackages += pkg
                }
            } else {
                consecutiveFastRestarts[pkg] = 0
            }
        }
        _state.update { prev ->
            prev.copy(
                skippedRestartedTooOftenCount = sessionBlockedPackages.size,
                restartedTooOftenPackages = sessionBlockedPackages.toSet(),
            )
        }
    }

    fun markLoopStopped(enabled: Boolean) {
        _state.update { prev ->
            prev.copy(
                enabled = enabled,
                isLoopActive = false,
                statusMessage = if (enabled) "Waiting for foreground game" else "Off",
            )
        }
    }

    private fun updateStateAfterCycle(
        record: SuperBoostCycleRecord,
        activeInterval: Int,
        configuredInterval: Int,
        disconnectedFallback: Boolean,
        foregroundGamePackage: String?,
        statusMessage: String,
    ) {
        _state.update { prev ->
            prev.copy(
                enabled = true,
                isLoopActive = true,
                effectiveMode = record.mode,
                configuredIntervalSeconds = configuredInterval,
                activeIntervalSeconds = activeInterval,
                cyclesRun = record.cycleNumber,
                lastMbFreed = record.ramFreedMb,
                lastCycleRecord = record,
                skippedRestartedTooOftenCount = sessionBlockedPackages.size,
                restartedTooOftenPackages = sessionBlockedPackages.toSet(),
                shizukuDisconnectedFallback = disconnectedFallback,
                lastCycleSkippedReason = record.skippedReason,
                targetGamePackage = foregroundGamePackage,
                statusMessage = statusMessage,
            )
        }
    }

    private fun currentModeFor(state: ShizukuConnectionState): SuperBoostMode =
        if (state == ShizukuConnectionState.GRANTED) {
            SuperBoostMode.DEEP
        } else {
            SuperBoostMode.STANDARD
        }

    private fun normalizeInterval(seconds: Int): Int = when {
        seconds <= 30 -> 30
        seconds <= 60 -> 60
        else -> 120
    }

    private fun backoffIntervalSeconds(current: Int): Int = when {
        current < 60 -> 60
        current < 120 -> 120
        else -> 120
    }

    private fun formatSignedMb(mb: Int): String = if (mb > 0) "+${mb} MB" else "$mb MB"

    companion object {
        const val SETTLE_DELAY_MS: Long = 1_500L
        const val RESTART_WINDOW_MS: Long = 20_000L
        const val RESTART_STREAK_LIMIT: Int = 3
        const val LOW_GAIN_THRESHOLD_MB: Int = 30
        const val LOW_GAIN_STREAK_TO_BACKOFF: Int = 2
    }
}
