package com.frameboost.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameboost.app.BuildConfig
import com.frameboost.app.data.shizuku.ShizukuTweaksController
import com.frameboost.app.data.telemetry.OverlayStateStore
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.OverlayMetricVisibility
import com.frameboost.app.domain.model.OverlayServiceState
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.SuperBoostModePreference
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.superboost.InstalledAppSummary
import com.frameboost.app.domain.superboost.SuperBoostEnvironment
import com.frameboost.app.domain.telemetry.LiveDeviceStatus
import com.frameboost.app.domain.telemetry.LiveDeviceStatusReader
import com.frameboost.app.domain.usecase.CheckPreLaunchConditionsUseCase
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Immutable UI state for [SettingsScreen].
 */
data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val appVersion: String = BuildConfig.VERSION_NAME,
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_INSTALLED,
    val permissionConditions: PreLaunchConditions? = null,
    val deviceStatus: LiveDeviceStatus = LiveDeviceStatus(),
    val overlayState: OverlayServiceState = OverlayServiceState(),
    val showResetConfirmDialog: Boolean = false,
    val showProtectedAppsDialog: Boolean = false,
    val isLoadingProtectedApps: Boolean = false,
    val protectedAppSearchQuery: String = "",
    val installedUserApps: List<InstalledAppSummary> = emptyList(),
    val showSuperBoostDeepWarningDialog: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
) {
    val filteredInstalledUserApps: List<InstalledAppSummary>
        get() {
            val trimmed = protectedAppSearchQuery.trim()
            return if (trimmed.isEmpty()) {
                installedUserApps
            } else {
                installedUserApps.filter {
                    it.label.contains(trimmed, ignoreCase = true) ||
                        it.packageName.contains(trimmed, ignoreCase = true)
                }
            }
        }
}

/**
 * ViewModel managing all application preferences, thermal/overlay/Super Boost configuration,
 * Shizuku animation & display controls, protected packages, tips, and rootless limitations.
 */
@HiltViewModel
class SettingsViewModel internal constructor(
    private val settingsRepository: SettingsRepository,
    private val shizukuGateway: ShizukuGateway,
    private val shizukuTweaksController: ShizukuTweaksController,
    private val superBoostEnvironment: SuperBoostEnvironment,
    private val overlayStateStore: OverlayStateStore,
    private val liveDeviceStatusReader: LiveDeviceStatusReader,
    private val checkPreLaunchConditionsUseCase: CheckPreLaunchConditionsUseCase,
    private val dispatchers: DispatcherProvider,
    private val appVersion: String,
) : ViewModel() {

    @Inject
    constructor(
        settingsRepository: SettingsRepository,
        shizukuGateway: ShizukuGateway,
        shizukuTweaksController: ShizukuTweaksController,
        superBoostEnvironment: SuperBoostEnvironment,
        overlayStateStore: OverlayStateStore,
        liveDeviceStatusReader: LiveDeviceStatusReader,
        checkPreLaunchConditionsUseCase: CheckPreLaunchConditionsUseCase,
        dispatchers: DispatcherProvider,
    ) : this(
        settingsRepository = settingsRepository,
        shizukuGateway = shizukuGateway,
        shizukuTweaksController = shizukuTweaksController,
        superBoostEnvironment = superBoostEnvironment,
        overlayStateStore = overlayStateStore,
        liveDeviceStatusReader = liveDeviceStatusReader,
        checkPreLaunchConditionsUseCase = checkPreLaunchConditionsUseCase,
        dispatchers = dispatchers,
        appVersion = BuildConfig.VERSION_NAME,
    )

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            appVersion = appVersion,
            shizukuState = shizukuGateway.connectionState.value,
            overlayState = overlayStateStore.serviceState.value,
        ),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        observeSettings()
        observeShizuku()
        observeOverlayState()
        refreshLiveDiagnostics()
    }

    fun refreshLiveDiagnostics() {
        viewModelScope.launch {
            runCatching {
                shizukuGateway.refreshState()
                val conditions = checkPreLaunchConditionsUseCase()
                val device = withContext(dispatchers.io) { liveDeviceStatusReader.readStatus() }
                conditions to device
            }.onSuccess { (conditions, device) ->
                _uiState.update {
                    it.copy(
                        permissionConditions = conditions,
                        deviceStatus = device,
                        shizukuState = shizukuGateway.connectionState.value,
                    )
                }
            }
        }
    }

    fun setDefaultProfile(profile: PerformanceProfile) {
        launchMutation("Default preset set to ${profile.displayName}.") {
            settingsRepository.setDefaultProfile(profile)
        }
    }

    fun replayOnboarding() {
        viewModelScope.launch {
            runCatching { settingsRepository.setOnboardingCompleted(false) }
        }
    }

    fun requestResetPreferences() {
        _uiState.update { it.copy(showResetConfirmDialog = true) }
    }

    fun dismissResetPreferences() {
        _uiState.update { it.copy(showResetConfirmDialog = false) }
    }

    fun confirmResetPreferences() {
        _uiState.update { it.copy(showResetConfirmDialog = false) }
        launchMutation("Preferences reset to defaults (protected 35% RAM threshold preserved).") {
            settingsRepository.resetToDefaults()
            overlayStateStore.updateMetricVisibility(OverlayMetricVisibility())
        }
    }

    fun setThermalThresholdCelsius(threshold: Float) {
        viewModelScope.launch {
            runCatching { settingsRepository.setThermalThresholdCelsius(threshold) }
        }
    }

    fun setAutoLowerBrightnessOnThermal(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { settingsRepository.setAutoLowerBrightnessOnThermal(enabled) }
        }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { settingsRepository.setOverlayEnabled(enabled) }
        }
    }

    fun setOverlayExpandedByDefault(expanded: Boolean) {
        viewModelScope.launch {
            runCatching { settingsRepository.setOverlayExpandedByDefault(expanded) }
        }
    }

    fun resetOverlayPosition() {
        launchMutation("Overlay window position reset to top-left default.") {
            settingsRepository.requestOverlayPositionReset()
        }
    }

    fun setOverlayMetricVisibility(
        showFps: Boolean? = null,
        showOnePercentLow: Boolean? = null,
        showFrameTime: Boolean? = null,
        showRam: Boolean? = null,
        showCpu: Boolean? = null,
        showGpu: Boolean? = null,
        showBatteryTemp: Boolean? = null,
        showThermalStatus: Boolean? = null,
    ) {
        viewModelScope.launch {
            runCatching {
                settingsRepository.setOverlayMetricVisibility(
                    showFps = showFps,
                    showOnePercentLow = showOnePercentLow,
                    showFrameTime = showFrameTime,
                    showRam = showRam,
                    showCpu = showCpu,
                    showGpu = showGpu,
                    showBatteryTemp = showBatteryTemp,
                    showThermalStatus = showThermalStatus,
                )
                val updated = settingsRepository.getSettings()
                overlayStateStore.updateMetricVisibility(
                    OverlayMetricVisibility(
                        showFps = updated.overlayShowFps,
                        showOnePercentLow = updated.overlayShowOnePercentLow,
                        showFrameTime = updated.overlayShowFrameTime,
                        showRam = updated.overlayShowRam,
                        showCpu = updated.overlayShowCpu,
                        showGpu = updated.overlayShowGpu,
                        showBatteryTemp = updated.overlayShowBatteryTemp,
                        showThermalStatus = updated.overlayShowThermalStatus,
                    ),
                )
            }
        }
    }

    fun onToggleSuperBoost(enabled: Boolean) {
        val current = _uiState.value
        val mayUseDeep = current.settings.superBoostModePreference != SuperBoostModePreference.STANDARD &&
            current.shizukuState == ShizukuConnectionState.GRANTED
        if (enabled && mayUseDeep && !current.settings.superBoostDeepModeWarningShown) {
            _uiState.update { it.copy(showSuperBoostDeepWarningDialog = true) }
            return
        }
        viewModelScope.launch {
            runCatching { settingsRepository.setSuperBoostEnabled(enabled) }
        }
    }

    fun confirmSuperBoostDeepWarning() {
        _uiState.update { it.copy(showSuperBoostDeepWarningDialog = false) }
        viewModelScope.launch {
            runCatching {
                settingsRepository.setSuperBoostDeepModeWarningShown(true)
                settingsRepository.setSuperBoostEnabled(true)
            }
        }
    }

    fun dismissSuperBoostDeepWarning() {
        _uiState.update { it.copy(showSuperBoostDeepWarningDialog = false) }
    }

    fun setSuperBoostIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            runCatching { settingsRepository.setSuperBoostIntervalSeconds(seconds) }
        }
    }

    fun setSuperBoostRamThresholdPercent(percent: Int) {
        viewModelScope.launch {
            runCatching { settingsRepository.setSuperBoostAvailRamThresholdPercent(percent) }
        }
    }

    fun setSuperBoostModePreference(mode: SuperBoostModePreference) {
        val current = _uiState.value
        if (mode == SuperBoostModePreference.DEEP &&
            !current.settings.superBoostDeepModeWarningShown &&
            current.shizukuState == ShizukuConnectionState.GRANTED
        ) {
            viewModelScope.launch {
                runCatching { settingsRepository.setSuperBoostModePreference(mode) }
            }
            _uiState.update { it.copy(showSuperBoostDeepWarningDialog = true) }
            return
        }
        launchMutation("Super Boost mode set to ${mode.label}.") {
            settingsRepository.setSuperBoostModePreference(mode)
        }
    }

    fun openProtectedAppsPicker() {
        _uiState.update {
            it.copy(
                showProtectedAppsDialog = true,
                isLoadingProtectedApps = true,
                protectedAppSearchQuery = "",
            )
        }
        viewModelScope.launch {
            try {
                val apps = withContext(dispatchers.io) {
                    superBoostEnvironment.listInstalledUserApps(AppSettings.DEFAULT_PROTECTED_PACKAGES)
                }
                _uiState.update {
                    it.copy(
                        isLoadingProtectedApps = false,
                        installedUserApps = apps,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingProtectedApps = false,
                        errorMessage = t.message ?: "Unable to load installed user apps.",
                    )
                }
            }
        }
    }

    fun closeProtectedAppsPicker() {
        _uiState.update { it.copy(showProtectedAppsDialog = false, protectedAppSearchQuery = "") }
    }

    fun onProtectedAppSearchChanged(query: String) {
        _uiState.update { it.copy(protectedAppSearchQuery = query) }
    }

    fun toggleProtectedPackage(packageName: String) {
        val currentSet = _uiState.value.settings.superBoostProtectedPackages
        val updated = if (packageName in currentSet) {
            currentSet - packageName
        } else {
            currentSet + packageName
        }
        viewModelScope.launch {
            runCatching { settingsRepository.setSuperBoostProtectedPackages(updated) }
        }
    }

    fun applyAnimationScale(scale: Float) {
        viewModelScope.launch {
            try {
                settingsRepository.setDefaultAnimationScale(scale)
                val applied = shizukuTweaksController.applyAnimationScale(scale)
                _uiState.update {
                    it.copy(
                        feedbackMessage = if (applied) {
                            "Animation scale set to ${scale}x (saved for restoration)."
                        } else {
                            "Saved default animation scale (${scale}x). Grant Shizuku to apply system-wide."
                        },
                        errorMessage = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.message ?: "Failed updating animation scale.") }
            }
        }
    }

    fun resetDisplayScale() {
        viewModelScope.launch {
            try {
                val ok = shizukuTweaksController.revertOrResetDisplay()
                refreshLiveDiagnostics()
                _uiState.update {
                    it.copy(
                        feedbackMessage = if (ok) {
                            "Display resolution and density reset to native defaults."
                        } else {
                            "Unable to reset display automatically (Shizuku required)."
                        },
                        errorMessage = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.message ?: "Unable to reset display.") }
            }
        }
    }

    fun requestShizukuPermission() {
        shizukuGateway.requestPermission()
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null) }
    }

    private fun launchMutation(
        successMessage: String,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            try {
                block()
                _uiState.update { it.copy(feedbackMessage = successMessage, errorMessage = null) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.message ?: "Unable to update setting.") }
            }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.observeSettings()
                .flowOn(dispatchers.io)
                .collect { settings ->
                    _uiState.update { it.copy(settings = settings) }
                }
        }
    }

    private fun observeShizuku() {
        viewModelScope.launch {
            shizukuGateway.connectionState.collect { shizukuState ->
                _uiState.update { it.copy(shizukuState = shizukuState) }
            }
        }
    }

    private fun observeOverlayState() {
        viewModelScope.launch {
            overlayStateStore.serviceState.collect { overlayState ->
                _uiState.update { it.copy(overlayState = overlayState) }
            }
        }
    }
}
