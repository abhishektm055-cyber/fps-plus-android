package com.frameboost.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameboost.app.data.shizuku.ShizukuTweaksController
import com.frameboost.app.data.telemetry.OverlayStateStore
import com.frameboost.app.domain.model.ActiveOptimizationSession
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.OverlayServiceState
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.optimizer.InstalledGameDetector
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.PendingDisplayConfirm
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.telemetry.LiveDeviceStatus
import com.frameboost.app.domain.telemetry.LiveDeviceStatusReader
import com.frameboost.app.domain.usecase.CheckPreLaunchConditionsUseCase
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Immutable UI state for [HomeScreen].
 */
data class HomeUiState(
    val isLoading: Boolean = true,
    val isLaunching: Boolean = false,
    val isApplyingDisplayScale: Boolean = false,
    val isScreenVisible: Boolean = false,
    val games: List<GameProfile> = emptyList(),
    val selectedGame: GameProfile? = null,
    val activeSession: ActiveOptimizationSession? = null,
    val deviceStatus: LiveDeviceStatus = LiveDeviceStatus(),
    val preLaunchConditions: PreLaunchConditions? = null,
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_INSTALLED,
    val overlayState: OverlayServiceState = OverlayServiceState(),
    val appSettings: AppSettings = AppSettings(),
    val latestReport: SessionReport? = null,
    val pendingDisplayConfirm: PendingDisplayConfirm? = null,
    val showSuperBoostDeepWarningDialog: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
)

/**
 * ViewModel for [HomeScreen], wired to existing use cases, repositories,
 * overlay state, Shizuku tweaks controller, and lifecycle-gated live telemetry polling.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel internal constructor(
    private val gameProfileRepository: GameProfileRepository,
    private val installedGameDetector: InstalledGameDetector,
    private val sessionOptimizerCoordinator: SessionOptimizerCoordinator,
    private val checkPreLaunchConditionsUseCase: CheckPreLaunchConditionsUseCase,
    private val sessionReportRepository: SessionReportRepository,
    private val settingsRepository: SettingsRepository,
    private val liveDeviceStatusReader: LiveDeviceStatusReader,
    private val shizukuGateway: ShizukuGateway,
    private val shizukuTweaksController: ShizukuTweaksController,
    private val overlayStateStore: OverlayStateStore,
    private val dispatchers: DispatcherProvider,
    private val clockMillis: () -> Long,
    private val pollIntervalMillis: Long,
) : ViewModel() {

    @Inject
    constructor(
        gameProfileRepository: GameProfileRepository,
        installedGameDetector: InstalledGameDetector,
        sessionOptimizerCoordinator: SessionOptimizerCoordinator,
        checkPreLaunchConditionsUseCase: CheckPreLaunchConditionsUseCase,
        sessionReportRepository: SessionReportRepository,
        settingsRepository: SettingsRepository,
        liveDeviceStatusReader: LiveDeviceStatusReader,
        shizukuGateway: ShizukuGateway,
        shizukuTweaksController: ShizukuTweaksController,
        overlayStateStore: OverlayStateStore,
        dispatchers: DispatcherProvider,
    ) : this(
        gameProfileRepository = gameProfileRepository,
        installedGameDetector = installedGameDetector,
        sessionOptimizerCoordinator = sessionOptimizerCoordinator,
        checkPreLaunchConditionsUseCase = checkPreLaunchConditionsUseCase,
        sessionReportRepository = sessionReportRepository,
        settingsRepository = settingsRepository,
        liveDeviceStatusReader = liveDeviceStatusReader,
        shizukuGateway = shizukuGateway,
        shizukuTweaksController = shizukuTweaksController,
        overlayStateStore = overlayStateStore,
        dispatchers = dispatchers,
        clockMillis = System::currentTimeMillis,
        pollIntervalMillis = DEFAULT_POLL_INTERVAL_MS,
    )

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _isScreenVisible = MutableStateFlow(false)
    private var explicitSelectedPackage: String? = null
    private var didSeedGames = false

    init {
        observeProfiles()
        observeSettings()
        observeLatestReport()
        observeActiveSession()
        observeShizuku()
        observeOverlayState()
        observeVisibilityPolling()
        seedDetectedGamesIfEmpty()
    }

    /**
     * Enables or stops live telemetry polling based on lifecycle visibility so zero
     * background work runs from Home when a game is open or another tab/screen is active.
     */
    fun setScreenVisible(visible: Boolean) {
        _isScreenVisible.value = visible
        _uiState.update { it.copy(isScreenVisible = visible) }
    }

    fun refreshOnce() {
        viewModelScope.launch(dispatchers.main) {
            refreshTelemetryAndConditions()
        }
    }

    fun selectGame(packageName: String) {
        explicitSelectedPackage = packageName
        _uiState.update { state ->
            val picked = state.games.firstOrNull { it.packageName == packageName }
            state.copy(selectedGame = picked ?: state.selectedGame, errorMessage = null)
        }
    }

    fun selectProfilePreset(profile: PerformanceProfile) {
        val target = _uiState.value.selectedGame ?: return
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                gameProfileRepository.updateProfilePreset(
                    packageName = target.packageName,
                    profile = profile,
                    updatedAtMillis = clockMillis(),
                )
            }
        }
    }

    fun optimizeAndLaunch(
        onStartOverlay: (packageName: String, expandedByDefault: Boolean) -> Unit,
    ) {
        val state = _uiState.value
        val target = state.selectedGame ?: run {
            _uiState.update {
                it.copy(errorMessage = "Select or add a game before launching.")
            }
            return
        }
        if (state.isLaunching) return

        _uiState.update {
            it.copy(isLaunching = true, feedbackMessage = null, errorMessage = null)
        }

        viewModelScope.launch(dispatchers.main) {
            try {
                val result = sessionOptimizerCoordinator.optimizeAndLaunch(
                    packageName = target.packageName,
                    gameName = target.displayName,
                )
                val currentState = _uiState.value
                val shouldOverlay = target.effectiveAutoOverlay(currentState.appSettings.overlayEnabled)
                val hasOverlayPermission = currentState.preLaunchConditions?.hasOverlayAccess == true

                if (result.gameLaunched) {
                    val report = result.optimizationReport
                    val ramText = if (report.processesTrimmedCount > 0 || report.ramFreedMb != 0) {
                        if (report.ramFreedMb > 0) {
                            "Measured RAM freed: ${report.ramFreedMb} MB (${report.ramBeforeMb} -> ${report.ramAfterMb} MB)"
                        } else {
                            "${report.ramFreedMb} MB freed (${report.ramBeforeMb} -> ${report.ramAfterMb} MB)"
                        }
                    } else {
                        "Pre-launch check complete (${report.ramAfterMb} MB free, ${target.profile.name})"
                    }

                    if (shouldOverlay && hasOverlayPermission) {
                        onStartOverlay(target.packageName, currentState.appSettings.overlayExpandedByDefault)
                    }

                    _uiState.update {
                        it.copy(
                            isLaunching = false,
                            feedbackMessage = "Launched ${target.displayName} · $ramText",
                            errorMessage = null,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLaunching = false,
                            errorMessage = result.launchError ?: "Unable to launch ${target.displayName}.",
                        )
                    }
                }
                refreshTelemetryAndConditions()
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isLaunching = false) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLaunching = false,
                        errorMessage = t.message ?: "Unable to optimize and launch ${target.displayName}.",
                    )
                }
            }
        }
    }

    fun endActiveSession(onStopOverlay: () -> Unit) {
        viewModelScope.launch(dispatchers.main) {
            try {
                onStopOverlay()
                val restoreResult = sessionOptimizerCoordinator.endSessionAndRestore()
                val anyRestored = restoreResult.restoredBrightness ||
                    restoreResult.restoredDnd ||
                    restoreResult.advancedOutcome.displayRestored ||
                    restoreResult.advancedOutcome.animationScalesRestored
                _uiState.update {
                    it.copy(
                        feedbackMessage = if (anyRestored) {
                            "Session ended — original settings restored."
                        } else {
                            "Session ended."
                        },
                        errorMessage = null,
                    )
                }
                refreshTelemetryAndConditions()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Unable to restore session cleanly.")
                }
            }
        }
    }

    fun toggleSuperBoost(enabled: Boolean) {
        val state = _uiState.value
        if (enabled &&
            state.shizukuState == ShizukuConnectionState.GRANTED &&
            !state.appSettings.superBoostDeepModeWarningShown
        ) {
            _uiState.update { it.copy(showSuperBoostDeepWarningDialog = true) }
            return
        }
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                settingsRepository.setSuperBoostEnabled(enabled)
            }
        }
    }

    fun confirmSuperBoostDeepWarning() {
        _uiState.update { it.copy(showSuperBoostDeepWarningDialog = false) }
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                settingsRepository.setSuperBoostDeepModeWarningShown(true)
                settingsRepository.setSuperBoostEnabled(true)
            }
        }
    }

    fun dismissSuperBoostDeepWarning() {
        _uiState.update { it.copy(showSuperBoostDeepWarningDialog = false) }
    }

    fun requestShizukuPermission() {
        shizukuGateway.requestPermission()
    }

    fun applyResolution08x() {
        viewModelScope.launch(dispatchers.main) {
            _uiState.update { it.copy(isApplyingDisplayScale = true, errorMessage = null) }
            val outcome = withContext(dispatchers.io) {
                shizukuTweaksController.applyResolutionScale(0.8f)
            }
            outcome.onSuccess { target ->
                _uiState.update {
                    it.copy(
                        isApplyingDisplayScale = false,
                        feedbackMessage = "Scaled display to ${target.width}x${target.height} @ ${target.density} dpi — confirm within 15s.",
                    )
                }
                refreshTelemetryAndConditions()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isApplyingDisplayScale = false,
                        errorMessage = err.message ?: "Unable to scale display.",
                    )
                }
            }
        }
    }

    fun confirmDisplayScale() {
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                shizukuTweaksController.confirmDisplayChange()
            }
            refreshTelemetryAndConditions()
        }
    }

    fun resetDisplayScale() {
        viewModelScope.launch(dispatchers.main) {
            _uiState.update { it.copy(isApplyingDisplayScale = true, errorMessage = null) }
            val ok = withContext(dispatchers.io) {
                shizukuTweaksController.revertOrResetDisplay()
            }
            _uiState.update {
                it.copy(
                    isApplyingDisplayScale = false,
                    feedbackMessage = if (ok) "Display restored to physical resolution & density." else null,
                    errorMessage = if (ok) null else "Display reset command failed. Run: adb shell wm size reset && adb shell wm density reset",
                )
            }
            refreshTelemetryAndConditions()
        }
    }

    private fun observeProfiles() {
        viewModelScope.launch(dispatchers.main) {
            gameProfileRepository.observeAllProfiles()
                .flowOn(dispatchers.io)
                .collect { profiles ->
                    _uiState.update { state ->
                        val selected = pickSelectedGame(profiles, state.selectedGame?.packageName)
                        state.copy(
                            isLoading = false,
                            games = profiles,
                            selectedGame = selected,
                        )
                    }
                }
        }
    }

    private fun pickSelectedGame(
        profiles: List<GameProfile>,
        currentSelectedPkg: String?,
    ): GameProfile? {
        if (profiles.isEmpty()) return null
        explicitSelectedPackage?.let { pkg ->
            profiles.firstOrNull { it.packageName == pkg }?.let { return it }
        }
        currentSelectedPkg?.let { pkg ->
            profiles.firstOrNull { it.packageName == pkg }?.let { return it }
        }
        return profiles.maxWithOrNull(
            compareBy<GameProfile> { it.lastPlayedAtMillis ?: Long.MIN_VALUE }
                .thenBy { it.isPinned },
        ) ?: profiles.first()
    }

    private fun seedDetectedGamesIfEmpty() {
        if (didSeedGames) return
        didSeedGames = true
        viewModelScope.launch(dispatchers.main) {
            try {
                withContext(dispatchers.io) {
                    val detected = installedGameDetector.detectInstalledGames()
                    if (detected.isNotEmpty()) {
                        val now = clockMillis()
                        val toInsert = detected.mapNotNull { app ->
                            if (gameProfileRepository.getProfile(app.packageName) == null) {
                                GameProfile(
                                    packageName = app.packageName,
                                    displayName = app.displayName,
                                    profile = PerformanceProfile.BALANCED,
                                    updatedAtMillis = now,
                                )
                            } else {
                                null
                            }
                        }
                        if (toInsert.isNotEmpty()) {
                            gameProfileRepository.upsertProfiles(toInsert)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Non-fatal: empty library fallback guides user to Games tab.
            }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch(dispatchers.main) {
            settingsRepository.observeSettings()
                .flowOn(dispatchers.io)
                .collect { settings ->
                    _uiState.update { it.copy(appSettings = settings) }
                }
        }
    }

    private fun observeLatestReport() {
        viewModelScope.launch(dispatchers.main) {
            sessionReportRepository.observeLatestReport()
                .flowOn(dispatchers.io)
                .collect { report ->
                    _uiState.update { it.copy(latestReport = report) }
                }
        }
    }

    private fun observeActiveSession() {
        viewModelScope.launch(dispatchers.main) {
            sessionOptimizerCoordinator.activeSessionState.collect { active ->
                _uiState.update { it.copy(activeSession = active) }
            }
        }
    }

    private fun observeShizuku() {
        viewModelScope.launch(dispatchers.main) {
            shizukuGateway.connectionState.collect { state ->
                _uiState.update { it.copy(shizukuState = state) }
            }
        }
        viewModelScope.launch(dispatchers.main) {
            shizukuTweaksController.pendingDisplayConfirm.collect { confirm ->
                _uiState.update { it.copy(pendingDisplayConfirm = confirm) }
            }
        }
    }

    private fun observeOverlayState() {
        viewModelScope.launch(dispatchers.main) {
            overlayStateStore.serviceState.collect { overlay ->
                _uiState.update { it.copy(overlayState = overlay) }
            }
        }
    }

    private fun observeVisibilityPolling() {
        _isScreenVisible
            .flatMapLatest { visible ->
                if (!visible) {
                    emptyFlow()
                } else {
                    flow {
                        shizukuGateway.refreshState()
                        var tick = 0
                        while (true) {
                            refreshTelemetryAndConditions(includeConditions = tick % CONDITIONS_POLL_DIVIDER == 0)
                            tick += 1
                            emit(Unit)
                            delay(pollIntervalMillis)
                        }
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    private suspend fun refreshTelemetryAndConditions(includeConditions: Boolean = true) {
        try {
            val status = liveDeviceStatusReader.readStatus()
            val conditions = if (includeConditions || _uiState.value.preLaunchConditions == null) {
                checkPreLaunchConditionsUseCase()
            } else {
                _uiState.value.preLaunchConditions
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    deviceStatus = status,
                    preLaunchConditions = conditions,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MS: Long = 3_000L
        private const val CONDITIONS_POLL_DIVIDER: Int = 3
    }
}
