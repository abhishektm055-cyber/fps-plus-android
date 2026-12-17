package com.frameboost.app.ui.debug

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameboost.app.data.shizuku.ShizukuTweaksController
import com.frameboost.app.data.telemetry.FpsDiagnosticsDumper
import com.frameboost.app.data.telemetry.OverlayStateStore
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.HardwareProbeSnapshot
import com.frameboost.app.domain.model.OptimizationReport
import com.frameboost.app.domain.model.OverlayServiceState
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.RestoreResult
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.SysfsAccessStatus
import com.frameboost.app.domain.model.SystemPrompt
import com.frameboost.app.domain.model.TweakOutcome
import com.frameboost.app.domain.optimizer.HardwareTelemetryGateway
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.DisplayMetricsInfo
import com.frameboost.app.domain.shizuku.PendingDisplayConfirm
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.superboost.InstalledAppSummary
import com.frameboost.app.domain.superboost.SuperBoostEnvironment
import com.frameboost.app.domain.telemetry.FrameRateSample
import com.frameboost.app.domain.telemetry.FrameRateSource
import com.frameboost.app.domain.usecase.OptimizeDeviceUseCase
import com.frameboost.app.service.PerformanceOverlayService
import com.frameboost.app.util.DispatcherProvider
import com.frameboost.app.util.PermissionIntentFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

/**
 * Immutable UI state for the temporary Stage 3 optimizer debug screen.
 */
data class OptimizerDebugUiState(
    val isBusy: Boolean = false,
    val isProbingHardware: Boolean = false,
    val selectedProfile: PerformanceProfile = PerformanceProfile.MAX_PERFORMANCE,
    val testBrightnessEnabled: Boolean = false,
    val hasWriteSettingsAccess: Boolean = false,
    val hasDndAccess: Boolean = false,
    val hasOverlayAccess: Boolean = false,
    val hasPostNotificationsAccess: Boolean = true,
    val storageHealth: StorageHealth? = null,
    val systemPrompts: List<SystemPrompt> = emptyList(),
    val snapshot: ReversibleStateSnapshot? = null,
    val lastReport: OptimizationReport? = null,
    val lastRestoreResult: RestoreResult? = null,
    val hardwareProbe: HardwareProbeSnapshot? = null,
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_INSTALLED,
    val displayMetrics: DisplayMetricsInfo? = null,
    val pendingDisplayConfirm: PendingDisplayConfirm? = null,
    val liveFpsSample: FrameRateSample? = null,
    val isLiveFpsPolling: Boolean = false,
    val overlayState: OverlayServiceState = OverlayServiceState(),
    val logSessionEnabled: Boolean = false,
    val lastDiagnosticsPath: String? = null,
    val superBoostEnabled: Boolean = false,
    val superBoostIntervalSeconds: Int = 60,
    val superBoostAvailRamThresholdPercent: Int = 35,
    val superBoostDeepModeWarningShown: Boolean = false,
    val superBoostProtectedPackages: Set<String> = AppSettings.DEFAULT_PROTECTED_PACKAGES,
    val showSuperBoostDeepWarningDialog: Boolean = false,
    val showProtectedAppsPicker: Boolean = false,
    val installedUserApps: List<InstalledAppSummary> = emptyList(),
    val isLoadingInstalledApps: Boolean = false,
    val startupSysfsLog: String = INITIAL_STARTUP_SYSFS_LOG,
    val logText: String = INITIAL_LOG_TEXT,
) {
    companion object {
        const val INITIAL_LOG_TEXT: String =
            "Ready. Tap \"Run optimizer\" to execute a Stage 3 test pass or \"Restore system state\" to roll back."

        const val INITIAL_STARTUP_SYSFS_LOG: String =
            "Probing CPU, GPU, and GameManager sysfs nodes..."
    }
}

/**
 * Debug-only ViewModel wiring directly to existing Stage 2/3 repositories,
 * [OptimizeDeviceUseCase], [SessionOptimizerCoordinator], [HardwareTelemetryGateway],
 * and [PermissionIntentFactory].
 */
@HiltViewModel
class OptimizerDebugViewModel @Inject constructor(
    private val sessionOptimizerCoordinator: SessionOptimizerCoordinator,
    private val optimizeDeviceUseCase: OptimizeDeviceUseCase,
    private val gameProfileRepository: GameProfileRepository,
    private val reversibleStateRepository: ReversibleStateRepository,
    private val hardwareTelemetryGateway: HardwareTelemetryGateway,
    private val shizukuGateway: ShizukuGateway,
    private val shizukuTweaksController: ShizukuTweaksController,
    private val frameRateSource: FrameRateSource,
    private val overlayStateStore: OverlayStateStore,
    private val fpsDiagnosticsDumper: FpsDiagnosticsDumper,
    private val settingsRepository: SettingsRepository,
    private val superBoostEnvironment: SuperBoostEnvironment,
    private val permissionIntentFactory: PermissionIntentFactory,
    private val dispatcherProvider: DispatcherProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OptimizerDebugUiState())
    val uiState: StateFlow<OptimizerDebugUiState> = _uiState.asStateFlow()

    private var hasExecutedRunOrRestore: Boolean = false
    private var liveFpsJob: Job? = null

    init {
        observeSnapshot()
        observeSettings()
        observeShizukuState()
        observePendingDisplayConfirm()
        observeOverlayState()
        probeHardwareOnStartup()
    }

    private fun observeSettings() {
        viewModelScope.launch(dispatcherProvider.main) {
            settingsRepository.observeSettings()
                .flowOn(dispatcherProvider.io)
                .collect { settings ->
                    _uiState.update { state ->
                        state.copy(
                            superBoostEnabled = settings.superBoostEnabled,
                            superBoostIntervalSeconds = settings.superBoostIntervalSeconds,
                            superBoostAvailRamThresholdPercent = settings.superBoostAvailRamThresholdPercent,
                            superBoostDeepModeWarningShown = settings.superBoostDeepModeWarningShown,
                            superBoostProtectedPackages = settings.superBoostProtectedPackages,
                        )
                    }
                }
        }
    }

    private fun observeOverlayState() {
        viewModelScope.launch(dispatcherProvider.main) {
            overlayStateStore.serviceState.collect { overlayServiceState ->
                _uiState.update { it.copy(overlayState = overlayServiceState) }
            }
        }
        viewModelScope.launch(dispatcherProvider.main) {
            overlayStateStore.logSessionEnabled.collect { enabled ->
                _uiState.update { it.copy(logSessionEnabled = enabled) }
            }
        }
    }

    private fun observeShizukuState() {
        viewModelScope.launch(dispatcherProvider.main) {
            shizukuGateway.connectionState.collect { connectionState ->
                _uiState.update { it.copy(shizukuState = connectionState) }
                if (connectionState == ShizukuConnectionState.GRANTED) {
                    refreshDisplayMetricsInternal()
                } else {
                    _uiState.update { it.copy(displayMetrics = null) }
                }
            }
        }
    }

    private fun observePendingDisplayConfirm() {
        viewModelScope.launch(dispatcherProvider.main) {
            shizukuTweaksController.pendingDisplayConfirm.collect { pending ->
                _uiState.update { it.copy(pendingDisplayConfirm = pending) }
            }
        }
    }

    private fun observeSnapshot() {
        viewModelScope.launch(dispatcherProvider.main) {
            reversibleStateRepository.observeSnapshot()
                .flowOn(dispatcherProvider.io)
                .collect { snapshot ->
                    _uiState.update { it.copy(snapshot = snapshot) }
                }
        }
    }

    private fun probeHardwareOnStartup() {
        viewModelScope.launch(dispatcherProvider.main) {
            _uiState.update { it.copy(isProbingHardware = true) }
            try {
                val probe = withContext(dispatcherProvider.io) {
                    hardwareTelemetryGateway.probeHardware()
                }
                val startupLog = formatStartupSysfsLog(probe)
                val readabilitySummary = formatStartupReadabilitySummary(probe)
                _uiState.update { state ->
                    state.copy(
                        isProbingHardware = false,
                        hardwareProbe = probe,
                        startupSysfsLog = startupLog,
                        logText = if (hasExecutedRunOrRestore) {
                            state.logText
                        } else {
                            "${OptimizerDebugUiState.INITIAL_LOG_TEXT}\n\n$readabilitySummary"
                        },
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isProbingHardware = false) }
                throw ce
            } catch (t: Throwable) {
                val errorText =
                    "Startup hardware probe failed: ${t.message ?: t::class.java.simpleName}"
                _uiState.update { state ->
                    state.copy(
                        isProbingHardware = false,
                        startupSysfsLog = errorText,
                    )
                }
            }
        }
    }

    /**
     * Re-samples live CPU/GPU telemetry without overwriting [OptimizerDebugUiState.startupSysfsLog].
     */
    fun refreshHardwareProbe() {
        if (_uiState.value.isProbingHardware) return
        viewModelScope.launch(dispatcherProvider.main) {
            _uiState.update { it.copy(isProbingHardware = true) }
            try {
                val probe = withContext(dispatcherProvider.io) {
                    hardwareTelemetryGateway.probeHardware()
                }
                _uiState.update { state ->
                    state.copy(
                        isProbingHardware = false,
                        hardwareProbe = probe,
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isProbingHardware = false) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update { state ->
                    state.copy(
                        isProbingHardware = false,
                        logText = "Hardware re-probe failed: ${t.message ?: t::class.java.simpleName}",
                    )
                }
            }
        }
    }

    fun selectProfile(profile: PerformanceProfile) {
        _uiState.update { it.copy(selectedProfile = profile) }
    }

    fun setTestBrightnessEnabled(enabled: Boolean) {
        _uiState.update { it.copy(testBrightnessEnabled = enabled) }
    }

    fun refreshConditions() {
        viewModelScope.launch(dispatcherProvider.main) {
            try {
                val conditions = sessionOptimizerCoordinator.checkPreLaunchConditions()
                val shizukuState = shizukuGateway.refreshState()
                val metrics = if (shizukuState == ShizukuConnectionState.GRANTED) {
                    withContext(dispatcherProvider.io) {
                        shizukuTweaksController.readDisplayMetrics()
                    }
                } else {
                    null
                }
                _uiState.update { state ->
                    state.applyConditions(conditions).copy(
                        shizukuState = shizukuState,
                        displayMetrics = metrics,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { state ->
                    state.copy(
                        logText = "Condition refresh failed: ${t.message ?: t::class.java.simpleName}",
                    )
                }
            }
        }
    }

    fun refreshShizukuStatus() {
        viewModelScope.launch(dispatcherProvider.main) {
            val state = shizukuGateway.refreshState()
            _uiState.update { it.copy(shizukuState = state) }
            if (state == ShizukuConnectionState.GRANTED) {
                refreshDisplayMetricsInternal()
            }
        }
    }

    fun requestShizukuPermission() {
        hasExecutedRunOrRestore = true
        val dispatched = shizukuGateway.requestPermission()
        val state = shizukuGateway.refreshState()
        _uiState.update {
            it.copy(
                shizukuState = state,
                logText = if (dispatched) {
                    "Shizuku permission check/request dispatched (state=${state.name})."
                } else {
                    "Shizuku permission request unavailable in current state (${state.name})."
                },
            )
        }
    }

    fun openShizukuApp() {
        val opened = shizukuGateway.openShizukuApp()
        if (!opened) {
            hasExecutedRunOrRestore = true
            _uiState.update {
                it.copy(logText = "Shizuku app is not installed or could not be opened.")
            }
        }
    }

    fun applyResolution08x() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch(dispatcherProvider.main) {
            hasExecutedRunOrRestore = true
            _uiState.update { it.copy(isBusy = true) }
            try {
                val result = withContext(dispatcherProvider.io) {
                    shizukuTweaksController.applyResolutionScale(RESOLUTION_TEST_SCALE)
                }
                val metrics = withContext(dispatcherProvider.io) {
                    shizukuTweaksController.readDisplayMetrics()
                }
                val log = result.fold(
                    onSuccess = { target ->
                        buildString {
                            appendLine("=== SHIZUKU 0.8x DISPLAY SCALE APPLIED ===")
                            appendLine("Target: ${target.width}x${target.height} @ ${target.density} dpi")
                            appendLine("Clamped to >=720px short side: ${target.clampedToMinShortSide}")
                            append("15s auto-revert confirmation active (tap Keep or wait 15s to revert).")
                        }
                    },
                    onFailure = { error ->
                        "Apply 0.8x resolution failed: ${error.message ?: error::class.java.simpleName}"
                    },
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        displayMetrics = metrics ?: it.displayMetrics,
                        logText = log,
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isBusy = false) }
                throw ce
            }
        }
    }

    fun confirmDisplayChange() {
        viewModelScope.launch(dispatcherProvider.main) {
            hasExecutedRunOrRestore = true
            withContext(dispatcherProvider.io) {
                shizukuTweaksController.confirmDisplayChange()
            }
            _uiState.update {
                it.copy(
                    logText = "Display scale change confirmed; 15s UserService auto-revert timer cancelled. Use \"Reset display\" to restore anytime.",
                )
            }
        }
    }

    fun resetDisplay() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch(dispatcherProvider.main) {
            hasExecutedRunOrRestore = true
            _uiState.update { it.copy(isBusy = true) }
            try {
                val reverted = withContext(dispatcherProvider.io) {
                    shizukuTweaksController.revertOrResetDisplay()
                }
                val metrics = withContext(dispatcherProvider.io) {
                    shizukuTweaksController.readDisplayMetrics()
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        displayMetrics = metrics,
                        logText = if (reverted) {
                            "Display size and density reverted cleanly."
                        } else {
                            "Reset display could not complete (check Shizuku status). Manual fallback: adb shell wm size reset && adb shell wm density reset"
                        },
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isBusy = false) }
                throw ce
            }
        }
    }

    fun applyAnimationScale05x() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch(dispatcherProvider.main) {
            hasExecutedRunOrRestore = true
            _uiState.update { it.copy(isBusy = true) }
            try {
                val applied = withContext(dispatcherProvider.io) {
                    shizukuTweaksController.applyAnimationScale(ANIMATION_TEST_SCALE)
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        logText = if (applied) {
                            "Animation scales set to 0.5x via Shizuku (originals snapshotted)."
                        } else {
                            "Failed to apply 0.5x animation scales (check Shizuku permission)."
                        },
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isBusy = false) }
                throw ce
            }
        }
    }

    fun testGameModeCommand() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch(dispatcherProvider.main) {
            hasExecutedRunOrRestore = true
            _uiState.update { it.copy(isBusy = true) }
            try {
                val outcome = withContext(dispatcherProvider.io) {
                    shizukuTweaksController.setGameModeBestEffort(
                        modeArg = "performance",
                        packageName = DEBUG_TARGET_PACKAGE,
                    )
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        logText = "cmd game mode (${outcome.requestedMode}): succeeded=${outcome.succeeded} | ${outcome.honestNote}",
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isBusy = false) }
                throw ce
            }
        }
    }

    fun sampleLiveFpsOnce() {
        viewModelScope.launch(dispatcherProvider.main) {
            val sample = withContext(dispatcherProvider.io) {
                frameRateSource.sampleFrameRate()
            }
            _uiState.update { it.copy(liveFpsSample = sample) }
        }
    }

    fun dumpFpsDiagnostics() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch(dispatcherProvider.main) {
            hasExecutedRunOrRestore = true
            _uiState.update { it.copy(isBusy = true) }
            try {
                val targetHint = _uiState.value.overlayState.latestTelemetry?.foregroundPackage
                    ?: _uiState.value.liveFpsSample?.foregroundPackage
                val result = fpsDiagnosticsDumper.dumpToExportsFile(targetPackageHint = targetHint)
                _uiState.update { state ->
                    result.fold(
                        onSuccess = { file ->
                            state.copy(
                                isBusy = false,
                                lastDiagnosticsPath = file.absolutePath,
                                logText = "FPS diagnostics written to: ${file.absolutePath}",
                            )
                        },
                        onFailure = { error ->
                            state.copy(
                                isBusy = false,
                                logText = "Dump FPS diagnostics failed: ${error.message ?: error::class.java.simpleName}",
                            )
                        },
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isBusy = false) }
                throw ce
            }
        }
    }

    fun setLiveFpsPolling(enabled: Boolean) {
        liveFpsJob?.cancel()
        liveFpsJob = null
        _uiState.update { it.copy(isLiveFpsPolling = enabled) }
        if (!enabled) return

        liveFpsJob = viewModelScope.launch(dispatcherProvider.main) {
            while (isActive) {
                val sample = withContext(dispatcherProvider.io) {
                    frameRateSource.sampleFrameRate()
                }
                _uiState.update { it.copy(liveFpsSample = sample) }
                delay(LIVE_FPS_POLL_INTERVAL_MS)
            }
        }
    }

    private suspend fun refreshDisplayMetricsInternal() {
        val metrics = withContext(dispatcherProvider.io) {
            shizukuTweaksController.readDisplayMetrics()
        }
        _uiState.update { it.copy(displayMetrics = metrics) }
    }

    override fun onCleared() {
        liveFpsJob?.cancel()
        super.onCleared()
    }

    fun runOptimizer() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch(dispatcherProvider.main) {
            hasExecutedRunOrRestore = true
            _uiState.update { it.copy(isBusy = true) }
            try {
                val current = _uiState.value
                val testProfile = GameProfile(
                    packageName = DEBUG_TARGET_PACKAGE,
                    displayName = DEBUG_TARGET_NAME,
                    profile = current.selectedProfile,
                    brightnessOverride = if (current.testBrightnessEnabled) {
                        TEST_BRIGHTNESS_LEVEL
                    } else {
                        null
                    },
                    updatedAtMillis = System.currentTimeMillis(),
                )
                gameProfileRepository.upsertProfile(testProfile)

                val report = optimizeDeviceUseCase(
                    packageName = DEBUG_TARGET_PACKAGE,
                    gameName = DEBUG_TARGET_NAME,
                )
                val conditions = sessionOptimizerCoordinator.checkPreLaunchConditions()
                val runLog = formatRunLog(
                    report = report,
                    testBrightnessEnabled = current.testBrightnessEnabled,
                )

                _uiState.update { state ->
                    state.applyConditions(conditions).copy(
                        isBusy = false,
                        lastReport = report,
                        storageHealth = report.storageHealth,
                        systemPrompts = conditions.prompts,
                        logText = runLog,
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isBusy = false) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update { state ->
                    state.copy(
                        isBusy = false,
                        logText = "Optimizer run failed: ${t.message ?: t::class.java.simpleName}",
                    )
                }
            }
        }
    }

    fun restoreSystemState() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch(dispatcherProvider.main) {
            hasExecutedRunOrRestore = true
            _uiState.update { it.copy(isBusy = true) }
            try {
                val result = sessionOptimizerCoordinator.endSessionAndRestore()
                val conditions = sessionOptimizerCoordinator.checkPreLaunchConditions()
                val restoreLog = formatRestoreLog(result)

                _uiState.update { state ->
                    state.applyConditions(conditions).copy(
                        isBusy = false,
                        lastRestoreResult = result,
                        logText = restoreLog,
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isBusy = false) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update { state ->
                    state.copy(
                        isBusy = false,
                        logText = "Restore failed: ${t.message ?: t::class.java.simpleName}",
                    )
                }
            }
        }
    }

    fun writeSettingsPermissionIntent(packageName: String): Intent =
        permissionIntentFactory.writeSettingsIntent(packageName)

    fun dndAccessPermissionIntent(): Intent =
        permissionIntentFactory.notificationPolicyAccessIntent()

    fun openWriteSettingsPermission(context: Context): Boolean {
        val opened = permissionIntentFactory.openSafely(
            context = context,
            intent = writeSettingsPermissionIntent(context.packageName),
        )
        if (!opened) {
            _uiState.update {
                it.copy(logText = "Unable to open WRITE_SETTINGS settings screen on this device.")
            }
        }
        return opened
    }

    fun openDndAccessPermission(context: Context): Boolean {
        val opened = permissionIntentFactory.openSafely(
            context = context,
            intent = dndAccessPermissionIntent(),
        )
        if (!opened) {
            _uiState.update {
                it.copy(logText = "Unable to open DND access settings screen on this device.")
            }
        }
        return opened
    }

    fun openOverlayPermission(context: Context): Boolean {
        val opened = permissionIntentFactory.openSafely(
            context = context,
            intent = permissionIntentFactory.overlayPermissionIntent(context.packageName),
        )
        if (!opened) {
            _uiState.update {
                it.copy(logText = "Unable to open Display over other apps settings screen.")
            }
        }
        return opened
    }

    fun openNotificationPermission(context: Context): Boolean {
        val opened = permissionIntentFactory.openSafely(
            context = context,
            intent = permissionIntentFactory.appNotificationSettingsIntent(context.packageName),
        )
        if (!opened) {
            _uiState.update {
                it.copy(logText = "Unable to open app notification settings screen.")
            }
        }
        return opened
    }

    fun setLogSessionEnabled(enabled: Boolean) {
        hasExecutedRunOrRestore = true
        overlayStateStore.setLogSessionEnabled(enabled)
        _uiState.update {
            it.copy(
                logText = if (enabled) {
                    "Session CSV logging enabled (writes every 2s while overlay runs)."
                } else {
                    "Session CSV logging disabled."
                },
            )
        }
    }

    fun startOverlay(context: Context) {
        hasExecutedRunOrRestore = true
        if (!_uiState.value.hasOverlayAccess) {
            _uiState.update {
                it.copy(logText = "SYSTEM_ALERT_WINDOW denied. Grant Display over other apps first.")
            }
            return
        }
        try {
            PerformanceOverlayService.startOverlay(
                context = context,
                targetPackage = null,
                expandedByDefault = true,
            )
            _uiState.update {
                it.copy(logText = "Started specialUse overlay foreground service (1s polling).")
            }
        } catch (t: Throwable) {
            _uiState.update {
                it.copy(logText = "Failed to start overlay service: ${t.message ?: t::class.java.simpleName}")
            }
        }
    }

    fun stopOverlay(context: Context) {
        hasExecutedRunOrRestore = true
        try {
            PerformanceOverlayService.stopOverlay(context)
            _uiState.update {
                it.copy(logText = "Stopped overlay foreground service.")
            }
        } catch (t: Throwable) {
            _uiState.update {
                it.copy(logText = "Failed to stop overlay service: ${t.message ?: t::class.java.simpleName}")
            }
        }
    }

    fun setSuperBoostEnabled(enabled: Boolean) {
        val state = _uiState.value
        if (enabled &&
            state.shizukuState == ShizukuConnectionState.GRANTED &&
            !state.superBoostDeepModeWarningShown
        ) {
            _uiState.update { it.copy(showSuperBoostDeepWarningDialog = true) }
            return
        }
        viewModelScope.launch(dispatcherProvider.main) {
            withContext(dispatcherProvider.io) {
                settingsRepository.setSuperBoostEnabled(enabled)
            }
            _uiState.update {
                it.copy(
                    logText = if (enabled) {
                        "Super Boost enabled (runs automatically when a tracked game is in foreground)."
                    } else {
                        "Super Boost disabled."
                    },
                )
            }
        }
    }

    fun confirmSuperBoostDeepWarning() {
        _uiState.update { it.copy(showSuperBoostDeepWarningDialog = false) }
        viewModelScope.launch(dispatcherProvider.main) {
            withContext(dispatcherProvider.io) {
                settingsRepository.setSuperBoostDeepModeWarningShown(true)
                settingsRepository.setSuperBoostEnabled(true)
            }
            _uiState.update {
                it.copy(logText = "Super Boost enabled with Shizuku Deep mode (am force-stop).")
            }
        }
    }

    fun dismissSuperBoostDeepWarning() {
        _uiState.update { it.copy(showSuperBoostDeepWarningDialog = false) }
    }

    fun setSuperBoostIntervalSeconds(seconds: Int) {
        viewModelScope.launch(dispatcherProvider.main) {
            withContext(dispatcherProvider.io) {
                settingsRepository.setSuperBoostIntervalSeconds(seconds)
            }
        }
    }

    fun setSuperBoostAvailRamThresholdPercent(percent: Int) {
        viewModelScope.launch(dispatcherProvider.main) {
            withContext(dispatcherProvider.io) {
                settingsRepository.setSuperBoostAvailRamThresholdPercent(percent)
            }
        }
    }

    fun openProtectedAppsPicker() {
        _uiState.update { it.copy(showProtectedAppsPicker = true, isLoadingInstalledApps = true) }
        viewModelScope.launch(dispatcherProvider.main) {
            val apps = try {
                withContext(dispatcherProvider.io) {
                    superBoostEnvironment.listInstalledUserApps(AppSettings.DEFAULT_PROTECTED_PACKAGES)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                emptyList()
            }
            _uiState.update {
                it.copy(
                    installedUserApps = apps,
                    isLoadingInstalledApps = false,
                )
            }
        }
    }

    fun closeProtectedAppsPicker() {
        _uiState.update { it.copy(showProtectedAppsPicker = false) }
    }

    fun toggleProtectedPackage(packageName: String) {
        val updated = _uiState.value.superBoostProtectedPackages.toMutableSet()
        if (!updated.add(packageName)) {
            updated.remove(packageName)
        }
        viewModelScope.launch(dispatcherProvider.main) {
            withContext(dispatcherProvider.io) {
                settingsRepository.setSuperBoostProtectedPackages(updated)
            }
        }
    }

    private fun OptimizerDebugUiState.applyConditions(
        conditions: PreLaunchConditions,
    ): OptimizerDebugUiState = copy(
        hasWriteSettingsAccess = conditions.hasWriteSettingsAccess,
        hasDndAccess = conditions.hasDndAccess,
        hasOverlayAccess = conditions.hasOverlayAccess,
        hasPostNotificationsAccess = conditions.hasPostNotificationsAccess,
        storageHealth = conditions.storageHealth,
        systemPrompts = conditions.prompts,
    )

    private fun formatStartupReadabilitySummary(snapshot: HardwareProbeSnapshot): String {
        val readableCount = snapshot.sysfsProbes.count { it.status == SysfsAccessStatus.READABLE }
        val deniedCount = snapshot.sysfsProbes.count { it.status == SysfsAccessStatus.PERMISSION_DENIED }
        val missingCount = snapshot.sysfsProbes.count { it.status == SysfsAccessStatus.NOT_FOUND }
        val unparseableCount = snapshot.sysfsProbes.count { it.status == SysfsAccessStatus.UNPARSEABLE }
        val gpuSummary = if (snapshot.gpu.isAvailable && snapshot.gpu.loadPercent != null) {
            String.format(Locale.US, "%.1f%%", snapshot.gpu.loadPercent)
        } else {
            "unavailable"
        }

        return buildString {
            appendLine("=== STARTUP SYSFS READABILITY SUMMARY ===")
            appendLine(
                "CPU cores: ${snapshot.readableCoreCount}/${snapshot.totalCoresDetected} readable | " +
                    "clusters: ${snapshot.clusters.size}",
            )
            snapshot.clusters.forEach { cluster ->
                val avgText = cluster.avgCurrentFreqMhz?.let { "$it MHz" } ?: "unavailable"
                val govText = cluster.governor ?: "unavailable"
                appendLine(
                    "  Cluster ${cluster.clusterIndex}: ${cluster.coreIndices.size}x @ " +
                        "${cluster.maxFreqMhz} MHz (avg $avgText, gov=$govText)",
                )
            }
            appendLine("GPU load: $gpuSummary")
            appendLine("GameMode: ${snapshot.gameMode.mode.name} (${snapshot.gameMode.detail})")
            append(
                "Sysfs nodes: ${snapshot.sysfsProbes.size} probed " +
                    "(READABLE=$readableCount, PERMISSION_DENIED=$deniedCount, " +
                    "NOT_FOUND=$missingCount, UNPARSEABLE=$unparseableCount)",
            )
        }
    }

    private fun formatStartupSysfsLog(snapshot: HardwareProbeSnapshot): String {
        val gpuLoadText = if (snapshot.gpu.isAvailable && snapshot.gpu.loadPercent != null) {
            String.format(Locale.US, "%.1f%%", snapshot.gpu.loadPercent)
        } else {
            "unavailable"
        }
        val gpuClockText = snapshot.gpu.clockMhz?.let { "$it MHz" } ?: "unavailable"
        val gpuSourceText = snapshot.gpu.sourcePath ?: "none"

        return buildString {
            appendLine("=== STARTUP SYSFS READABILITY LOG ===")
            appendLine(
                "Detected cores: ${snapshot.totalCoresDetected} | " +
                    "Readable cur_freq: ${snapshot.readableCoreCount}",
            )
            if (snapshot.clusters.isEmpty()) {
                appendLine("CPU clusters: none detected")
            } else {
                snapshot.clusters.forEach { cluster ->
                    val freqsText = cluster.currentFreqsMhz.joinToString(", ") {
                        it?.toString() ?: "?"
                    }
                    val avgText = cluster.avgCurrentFreqMhz?.let { "$it MHz" } ?: "unavailable"
                    val govText = cluster.governor ?: "unavailable"
                    appendLine(
                        "Cluster ${cluster.clusterIndex}: ${cluster.coreIndices.size}x @ " +
                            "${cluster.maxFreqMhz} MHz | cur=[$freqsText] MHz | avg=$avgText | gov=$govText",
                    )
                }
            }
            appendLine("GPU load: $gpuLoadText | clock: $gpuClockText | source: $gpuSourceText")
            appendLine(
                "GameMode: ${snapshot.gameMode.mode.name} " +
                    "(apiSupported=${snapshot.gameMode.apiSupported}) - ${snapshot.gameMode.detail}",
            )
            appendLine("Probed paths (${snapshot.sysfsProbes.size}):")
            if (snapshot.sysfsProbes.isEmpty()) {
                append("  (none)")
            } else {
                snapshot.sysfsProbes.forEachIndexed { index, probe ->
                    val samplePart = probe.sampleValue?.let { " | sample=$it" } ?: ""
                    val line = "  [${probe.status.name}] ${probe.path}$samplePart"
                    if (index == snapshot.sysfsProbes.lastIndex) {
                        append(line)
                    } else {
                        appendLine(line)
                    }
                }
            }
        }
    }

    private fun formatRunLog(
        report: OptimizationReport,
        testBrightnessEnabled: Boolean,
    ): String {
        val availMb = report.storageHealth.availableBytes / BYTES_PER_MB
        val totalMb = report.storageHealth.totalBytes / BYTES_PER_MB
        val freePct = String.format(Locale.US, "%.1f", report.storageHealth.freePercent)
        val missingText = if (report.missingPermissions.isEmpty()) {
            "none"
        } else {
            report.missingPermissions.joinToString(", ") { it.name }
        }
        val promptText = if (report.userPrompts.isEmpty()) {
            "none"
        } else {
            report.userPrompts.joinToString(", ") { it.type.name }
        }
        val brightnessTargetLabel = if (testBrightnessEnabled) {
            "$TEST_BRIGHTNESS_LEVEL/255 override"
        } else {
            report.profileUsed.defaultBrightnessLevel?.let { "$it/255 preset" } ?: "unchanged"
        }

        return buildString {
            appendLine("=== OPTIMIZER RUN LOG ===")
            appendLine("Session ID: ${report.sessionId}")
            appendLine("Target: ${report.gameName} (${report.packageName})")
            appendLine("Profile: ${report.profileUsed.name} (brightness target: $brightnessTargetLabel)")
            appendLine(
                "RAM: ${report.ramBeforeMb} MB -> ${report.ramAfterMb} MB " +
                    "(measured freed: ${report.ramFreedMb} MB)",
            )
            appendLine(
                "Background trim: ${report.processesTrimmedCount} processes | " +
                    "Own cache cleared: ${report.ownCacheClearedKb} KB",
            )
            appendLine(
                "Storage: $freePct% free ($availMb / $totalMb MB) | " +
                    "lowStorage(<15%)=${report.storageHealth.isLowStorage}",
            )
            appendLine("DND outcome: ${report.dndOutcome.toLogLabel()}")
            appendLine("Brightness outcome: ${report.brightnessOutcome.toLogLabel()}")
            appendLine("Keep screen awake: ${report.keepScreenOnRequested}")
            appendLine("Missing permissions: $missingText")
            append("Advisory prompts: $promptText")
        }
    }

    private fun formatRestoreLog(result: RestoreResult): String {
        val skippedText = if (result.skippedPermissions.isEmpty()) {
            "none"
        } else {
            result.skippedPermissions.joinToString(", ") { it.name }
        }
        val errorsText = if (result.remainingErrors.isEmpty()) {
            "none"
        } else {
            result.remainingErrors.joinToString("; ")
        }

        return buildString {
            appendLine("=== SYSTEM RESTORE LOG ===")
            appendLine("hadPendingSnapshot: ${result.hadPendingSnapshot}")
            appendLine("restoredBrightness: ${result.restoredBrightness}")
            appendLine("restoredDnd: ${result.restoredDnd}")
            appendLine("restoredAnimScales: ${result.advancedOutcome.animationScalesRestored}")
            appendLine("restoredDisplay: ${result.advancedOutcome.displayRestored}")
            appendLine("restoredGameMode: ${result.advancedOutcome.gameModeRestored}")
            appendLine("skippedPermissions: $skippedText")
            append("remainingErrors: $errorsText")
        }
    }

    companion object {
        const val DEBUG_TARGET_PACKAGE: String = "com.debug.optimizer.target"
        const val DEBUG_TARGET_NAME: String = "Debug Target"
        const val TEST_BRIGHTNESS_LEVEL: Int = 102
        const val RESOLUTION_TEST_SCALE: Float = 0.80f
        const val ANIMATION_TEST_SCALE: Float = 0.50f
        private const val LIVE_FPS_POLL_INTERVAL_MS: Long = 1_000L
        private const val BYTES_PER_MB: Long = 1024L * 1024L
    }
}

internal fun TweakOutcome.toLogLabel(): String = when (this) {
    TweakOutcome.APPLIED -> "applied"
    TweakOutcome.SKIPPED_PERMISSION_DENIED -> "skipped (permission denied)"
    TweakOutcome.SKIPPED_BY_PROFILE -> "skipped by profile"
    TweakOutcome.FAILED -> "failed"
    TweakOutcome.NOT_APPLICABLE -> "not applicable"
}
