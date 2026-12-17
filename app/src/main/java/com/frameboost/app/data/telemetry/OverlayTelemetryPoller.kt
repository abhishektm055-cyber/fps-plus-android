package com.frameboost.app.data.telemetry

import android.content.Context
import com.frameboost.app.data.shizuku.ForegroundPackageParser
import com.frameboost.app.domain.model.CpuClusterSummary
import com.frameboost.app.domain.model.GpuTelemetry
import com.frameboost.app.domain.model.OverlayTelemetrySnapshot
import com.frameboost.app.domain.optimizer.HardwareTelemetryGateway
import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.superboost.SuperBoostEngine
import com.frameboost.app.domain.superboost.SuperBoostState
import com.frameboost.app.domain.telemetry.FrameRateSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * Pure, testable foreground-package resolver abstraction used before frame-rate polling
 * so FrameBoost skips measuring itself.
 */
fun interface ForegroundPackageResolver {
    suspend fun resolveForegroundPackage(): String?
}

/**
 * Default [ForegroundPackageResolver] backed by Shizuku `dumpsys activity activities`
 * and `dumpsys window windows` when Shizuku is granted.
 */
class ShizukuForegroundPackageResolver @Inject constructor(
    private val shizukuGateway: ShizukuGateway,
    private val shellExecutor: ShellExecutor,
) : ForegroundPackageResolver {

    override suspend fun resolveForegroundPackage(): String? {
        if (shizukuGateway.connectionState.value != ShizukuConnectionState.GRANTED) {
            return null
        }
        val actResult = shellExecutor.execute("dumpsys activity activities")
        if (actResult.isSuccess) {
            ForegroundPackageParser.parseFromActivityActivities(actResult.stdout)?.let { return it }
        }
        val winResult = shellExecutor.execute("dumpsys window windows")
        if (winResult.isSuccess) {
            ForegroundPackageParser.parseFromWindowWindows(winResult.stdout)?.let { return it }
        }
        return null
    }
}

/**
 * Result of a single 1-second telemetry poll cycle.
 */
data class OverlayPollResult(
    val snapshot: OverlayTelemetrySnapshot,
    val shouldStopForGameExit: Boolean,
    val csvRowAppended: Boolean,
    val hadDisplayOverride: Boolean? = null,
)

/**
 * Coordinates each 1-second overlay telemetry poll, enforces skipping self-measurement
 * (`FrameBoost`), evaluates optional target-game exit auto-stop, and feeds 2-second CSV logging.
 */
class OverlayTelemetryPoller internal constructor(
    private val selfPackageName: String,
    private val foregroundResolver: ForegroundPackageResolver,
    private val frameRateSource: FrameRateSource,
    private val hardwareTelemetryGateway: HardwareTelemetryGateway,
    private val displayReader: suspend () -> ActiveDisplayInfo?,
    private val thermalReader: () -> BatteryAndThermalInfo,
    private val settingsRepository: SettingsRepository,
    private val csvLogger: SessionCsvLogger,
    private val clockMillis: () -> Long,
    private val availRamReader: suspend () -> Int? = { null },
    private val totalRamReader: suspend () -> Int? = { null },
    private val superBoostStateProvider: () -> SuperBoostState = { SuperBoostState() },
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        shizukuGateway: ShizukuGateway,
        shellExecutor: ShellExecutor,
        frameRateSource: FrameRateSource,
        hardwareTelemetryGateway: HardwareTelemetryGateway,
        displayMetricsReader: DisplayMetricsReader,
        thermalAndBatteryReader: ThermalAndBatteryReader,
        settingsRepository: SettingsRepository,
        csvLogger: SessionCsvLogger,
        memoryOptimizerGateway: MemoryOptimizerGateway,
        superBoostEngine: SuperBoostEngine,
    ) : this(
        selfPackageName = context.packageName,
        foregroundResolver = ShizukuForegroundPackageResolver(shizukuGateway, shellExecutor),
        frameRateSource = frameRateSource,
        hardwareTelemetryGateway = hardwareTelemetryGateway,
        displayReader = { displayMetricsReader.readActiveDisplay() },
        thermalReader = { thermalAndBatteryReader.read() },
        settingsRepository = settingsRepository,
        csvLogger = csvLogger,
        clockMillis = System::currentTimeMillis,
        availRamReader = { memoryOptimizerGateway.getAvailableRamMb() },
        totalRamReader = { memoryOptimizerGateway.getTotalRamMb() },
        superBoostStateProvider = { superBoostEngine.state.value },
    )

    private var hasSeenTrackedGame: Boolean = false
    private var consecutiveOffGamePolls: Int = 0

    private var lastCpuGpuAtMillis: Long = Long.MIN_VALUE
    private var cachedClusters: List<CpuClusterSummary> = emptyList()
    private var cachedGpu: GpuTelemetry? = null

    private var lastThermalRamAtMillis: Long = Long.MIN_VALUE
    private var cachedThermalInfo: BatteryAndThermalInfo? = null
    private var cachedAvailRamMb: Int? = null
    private var cachedTotalRamMb: Int? = null

    private var lastSettingsAtMillis: Long = Long.MIN_VALUE
    private var cachedThermalThreshold: Float = DEFAULT_THERMAL_THRESHOLD_C

    fun resetExitTracking() {
        hasSeenTrackedGame = false
        consecutiveOffGamePolls = 0
        lastCpuGpuAtMillis = Long.MIN_VALUE
        lastThermalRamAtMillis = Long.MIN_VALUE
        lastSettingsAtMillis = Long.MIN_VALUE
        cachedClusters = emptyList()
        cachedGpu = null
        cachedThermalInfo = null
        cachedAvailRamMb = null
    }

    suspend fun pollOnce(
        trackedGamePackage: String?,
        loggingEnabled: Boolean,
    ): OverlayPollResult {
        val now = clockMillis()
        val resolvedForeground = runCatchingNonCancellation {
            foregroundResolver.resolveForegroundPackage()
        }.getOrNull()

        val effectiveForeground = resolvedForeground ?: trackedGamePackage
        val isSelfForeground = resolvedForeground == selfPackageName

        val fpsSample = if (isSelfForeground) {
            null
        } else {
            runCatchingNonCancellation {
                frameRateSource.sampleFrameRate(targetPackage = effectiveForeground)
            }.getOrNull()
        }

        val finalForeground = fpsSample?.foregroundPackage ?: effectiveForeground
        val isSelfFinal = isSelfForeground || (finalForeground == selfPackageName)

        val needCpuGpu = lastCpuGpuAtMillis == Long.MIN_VALUE ||
            (now - lastCpuGpuAtMillis) >= CPU_GPU_SAMPLE_INTERVAL_MS
        if (needCpuGpu) {
            cachedClusters = runCatchingNonCancellation {
                hardwareTelemetryGateway.readCpuClusters()
            }.getOrDefault(emptyList())
            cachedGpu = runCatchingNonCancellation {
                hardwareTelemetryGateway.readGpuTelemetry()
            }.getOrNull()
            lastCpuGpuAtMillis = now
        }
        val clusters = cachedClusters
        val gpu = cachedGpu

        val display = runCatchingNonCancellation {
            displayReader()
        }.getOrNull()

        val needThermalRam = cachedThermalInfo == null ||
            lastThermalRamAtMillis == Long.MIN_VALUE ||
            (now - lastThermalRamAtMillis) >= THERMAL_RAM_SAMPLE_INTERVAL_MS
        if (needThermalRam) {
            cachedThermalInfo = thermalReader()
            cachedAvailRamMb = runCatchingNonCancellation { availRamReader() }.getOrNull()
            if (cachedTotalRamMb == null || cachedTotalRamMb == 0) {
                cachedTotalRamMb = runCatchingNonCancellation { totalRamReader() }.getOrNull()
            }
            lastThermalRamAtMillis = now
        }
        val thermalInfo = cachedThermalInfo ?: thermalReader()
        val availRamMb = cachedAvailRamMb
        val totalRamMb = cachedTotalRamMb

        val superBoost = superBoostStateProvider()
        val avgFrameTimeMs = if (!isSelfFinal && fpsSample?.isAvailable == true && fpsSample.frameTimesMs.isNotEmpty()) {
            fpsSample.frameTimesMs.average().toFloat()
        } else {
            null
        }
        if (lastSettingsAtMillis == Long.MIN_VALUE || (now - lastSettingsAtMillis) >= SETTINGS_REFRESH_INTERVAL_MS) {
            cachedThermalThreshold = runCatchingNonCancellation {
                settingsRepository.getSettings().thermalThresholdCelsius
            }.getOrDefault(cachedThermalThreshold)
            lastSettingsAtMillis = now
        }
        val threshold = cachedThermalThreshold

        val tempExceeded = ThermalAndBatteryReader.shouldTriggerThermalGuard(
            batteryTempCelsius = thermalInfo.batteryTempCelsius,
            thresholdCelsius = threshold,
            rawThermalStatus = thermalInfo.rawThermalStatus,
        )

        val snapshot = OverlayTelemetrySnapshot(
            foregroundPackage = finalForeground,
            skippedSelfMeasurement = isSelfFinal,
            fps = if (isSelfFinal || fpsSample?.isAvailable != true) null else fpsSample.fps,
            onePercentLowFps = if (isSelfFinal || fpsSample?.isAvailable != true) {
                null
            } else {
                fpsSample.onePercentLowFps
            },
            latestFrameTimeMs = avgFrameTimeMs,
            isFpsStale = !isSelfFinal && fpsSample?.isStale == true,
            fpsSourceLabel = when {
                isSelfFinal -> "skipped (self)"
                fpsSample?.isAvailable == true -> fpsSample.sourceLabel
                else -> "unavailable"
            },
            unavailableReason = when {
                isSelfFinal -> "skipped (self)"
                else -> fpsSample?.unavailableReason
            },
            targetLayer = if (isSelfFinal) null else fpsSample?.targetLayer,
            displayResolutionLabel = display?.formatLabel() ?: "unavailable",
            displayDensityDpi = display?.densityDpi,
            gpuLoadPercent = if (gpu?.isAvailable == true) gpu.loadPercent else null,
            gpuClockMhz = gpu?.clockMhz,
            cpuClusters = clusters,
            batteryPercent = thermalInfo.batteryPercent,
            batteryTempCelsius = thermalInfo.batteryTempCelsius,
            rawThermalStatus = thermalInfo.rawThermalStatus,
            thermalLevel = thermalInfo.thermalLevel,
            thermalThresholdExceeded = tempExceeded,
            availRamMb = availRamMb,
            totalRamMb = totalRamMb,
            superBoost = superBoost,
            sampledAtMillis = now,
        )

        val shouldStopForGameExit = updateGameExitState(
            trackedGamePackage = trackedGamePackage,
            observedForeground = finalForeground,
        )

        var appended = false
        if (loggingEnabled && !isSelfFinal) {
            if (!csvLogger.isLogging()) {
                csvLogger.startSession()
            }
            appended = csvLogger.appendIfDue(snapshot)
        } else if (!loggingEnabled && csvLogger.isLogging()) {
            csvLogger.stopSession()
        }

        return OverlayPollResult(
            snapshot = snapshot,
            shouldStopForGameExit = shouldStopForGameExit,
            csvRowAppended = appended,
            hadDisplayOverride = display?.isOverride,
        )
    }

    private fun updateGameExitState(
        trackedGamePackage: String?,
        observedForeground: String?,
    ): Boolean {
        if (trackedGamePackage.isNullOrBlank()) {
            return false
        }
        if (observedForeground == trackedGamePackage) {
            hasSeenTrackedGame = true
            consecutiveOffGamePolls = 0
            return false
        }
        if (!hasSeenTrackedGame) {
            return false
        }
        // Do not auto-stop during transient null reads or brief self-app checks.
        if (observedForeground == null || observedForeground == selfPackageName) {
            return false
        }
        consecutiveOffGamePolls += 1
        return consecutiveOffGamePolls >= GAME_EXIT_GRACE_POLLS
    }

    private inline fun <T> runCatchingNonCancellation(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

    companion object {
        const val GAME_EXIT_GRACE_POLLS: Int = 5
        const val CPU_GPU_SAMPLE_INTERVAL_MS: Long = 2_000L
        const val THERMAL_RAM_SAMPLE_INTERVAL_MS: Long = 3_000L
        const val SETTINGS_REFRESH_INTERVAL_MS: Long = 5_000L
        private const val DEFAULT_THERMAL_THRESHOLD_C: Float = 42.0f
    }
}
