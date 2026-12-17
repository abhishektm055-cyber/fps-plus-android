package com.frameboost.app.ui.games

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameboost.app.data.shizuku.ShizukuTweaksController
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.PendingDisplayConfirm
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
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
 * Immutable UI state for [GameDetailsScreen].
 */
data class GameDetailsUiState(
    val isLoading: Boolean = true,
    val isLaunching: Boolean = false,
    val isApplyingDisplay: Boolean = false,
    val profile: GameProfile? = null,
    val latestReport: SessionReport? = null,
    val appSettings: AppSettings = AppSettings(),
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_INSTALLED,
    val pendingDisplayConfirm: PendingDisplayConfirm? = null,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
)

/**
 * ViewModel for per-game profile configuration, overrides, resolution test safety,
 * and game-specific launch & last-session summary.
 */
@HiltViewModel
class GameDetailsViewModel internal constructor(
    private val packageName: String,
    private val gameProfileRepository: GameProfileRepository,
    private val sessionReportRepository: SessionReportRepository,
    private val settingsRepository: SettingsRepository,
    private val sessionOptimizerCoordinator: SessionOptimizerCoordinator,
    private val shizukuGateway: ShizukuGateway,
    private val shizukuTweaksController: ShizukuTweaksController,
    private val dispatchers: DispatcherProvider,
    private val clockMillis: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        gameProfileRepository: GameProfileRepository,
        sessionReportRepository: SessionReportRepository,
        settingsRepository: SettingsRepository,
        sessionOptimizerCoordinator: SessionOptimizerCoordinator,
        shizukuGateway: ShizukuGateway,
        shizukuTweaksController: ShizukuTweaksController,
        dispatchers: DispatcherProvider,
    ) : this(
        packageName = savedStateHandle.get<String>(ARG_PACKAGE_NAME).orEmpty(),
        gameProfileRepository = gameProfileRepository,
        sessionReportRepository = sessionReportRepository,
        settingsRepository = settingsRepository,
        sessionOptimizerCoordinator = sessionOptimizerCoordinator,
        shizukuGateway = shizukuGateway,
        shizukuTweaksController = shizukuTweaksController,
        dispatchers = dispatchers,
        clockMillis = System::currentTimeMillis,
    )

    private val _uiState = MutableStateFlow(GameDetailsUiState())
    val uiState: StateFlow<GameDetailsUiState> = _uiState.asStateFlow()

    init {
        observeProfile()
        observeLatestReport()
        observeSettings()
        observeShizuku()
    }

    fun selectProfilePreset(preset: PerformanceProfile) {
        updateProfile { it.copy(profile = preset, updatedAtMillis = clockMillis()) }
    }

    fun setSuperBoostOverride(override: Boolean?) {
        updateProfile { it.copy(superBoostOverride = override, updatedAtMillis = clockMillis()) }
    }

    fun setOverlayOverride(override: Boolean?) {
        updateProfile { it.copy(autoOverlayOverride = override, updatedAtMillis = clockMillis()) }
    }

    fun setResolutionScaleOverride(percent: Int?) {
        updateProfile {
            it.copy(
                resolutionScalePercentOverride = percent?.coerceIn(
                    GameProfile.MIN_RESOLUTION_SCALE_PERCENT,
                    GameProfile.MAX_RESOLUTION_SCALE_PERCENT,
                ),
                updatedAtMillis = clockMillis(),
            )
        }
    }

    fun setBrightnessOverride(level: Int?) {
        updateProfile {
            it.copy(
                brightnessOverride = level?.coerceIn(
                    GameProfile.MIN_BRIGHTNESS,
                    GameProfile.MAX_BRIGHTNESS,
                ),
                updatedAtMillis = clockMillis(),
            )
        }
    }

    fun clearAllOverrides() {
        updateProfile {
            it.copy(
                brightnessOverride = null,
                enableDndOverride = null,
                keepScreenOnOverride = null,
                killBackgroundAppsOverride = null,
                autoOverlayOverride = null,
                animationScaleOverride = null,
                resolutionScalePercentOverride = null,
                usePerformanceGameModeOverride = null,
                superBoostOverride = null,
                updatedAtMillis = clockMillis(),
            )
        }
    }

    fun removeFromLibrary(onRemoved: () -> Unit) {
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                gameProfileRepository.deleteProfile(packageName)
            }
            onRemoved()
        }
    }

    fun applyConfiguredResolutionNow() {
        val percent = _uiState.value.profile?.effectiveResolutionScalePercent() ?: 80
        val scale = percent / 100.0f
        viewModelScope.launch(dispatchers.main) {
            _uiState.update { it.copy(isApplyingDisplay = true, errorMessage = null) }
            val result = withContext(dispatchers.io) {
                shizukuTweaksController.applyResolutionScale(scale)
            }
            result.onSuccess { target ->
                _uiState.update {
                    it.copy(
                        isApplyingDisplay = false,
                        feedbackMessage = "Scaled to ${target.width}x${target.height} @ ${target.density} dpi — confirm within 15s.",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isApplyingDisplay = false,
                        errorMessage = err.message ?: "Unable to apply resolution scale.",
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
        }
    }

    fun resetDisplayScale() {
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                shizukuTweaksController.revertOrResetDisplay()
            }
        }
    }

    fun launchGame(
        onStartOverlay: (packageName: String, expandedByDefault: Boolean) -> Unit,
    ) {
        val game = _uiState.value.profile ?: return
        if (_uiState.value.isLaunching) return
        _uiState.update { it.copy(isLaunching = true, errorMessage = null, feedbackMessage = null) }

        viewModelScope.launch(dispatchers.main) {
            try {
                val conditions = sessionOptimizerCoordinator.checkPreLaunchConditions()
                val result = sessionOptimizerCoordinator.optimizeAndLaunch(
                    packageName = game.packageName,
                    gameName = game.displayName,
                )
                val settings = _uiState.value.appSettings
                if (result.gameLaunched) {
                    if (game.effectiveAutoOverlay(settings.overlayEnabled) && conditions.hasOverlayAccess) {
                        onStartOverlay(game.packageName, settings.overlayExpandedByDefault)
                    }
                    _uiState.update {
                        it.copy(
                            isLaunching = false,
                            feedbackMessage = "Launched ${game.displayName} · ${result.optimizationReport.ramFreedMb} MB freed.",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLaunching = false,
                            errorMessage = result.launchError ?: "Unable to launch ${game.displayName}.",
                        )
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isLaunching = false) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLaunching = false,
                        errorMessage = t.message ?: "Unable to launch ${game.displayName}.",
                    )
                }
            }
        }
    }

    private fun updateProfile(transform: (GameProfile) -> GameProfile) {
        val current = _uiState.value.profile ?: return
        val updated = transform(current)
        _uiState.update { it.copy(profile = updated) }
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                gameProfileRepository.upsertProfile(updated)
            }
        }
    }

    private fun observeProfile() {
        viewModelScope.launch(dispatchers.main) {
            gameProfileRepository.observeProfile(packageName)
                .flowOn(dispatchers.io)
                .collect { profile ->
                    _uiState.update { it.copy(isLoading = false, profile = profile) }
                }
        }
    }

    private fun observeLatestReport() {
        viewModelScope.launch(dispatchers.main) {
            sessionReportRepository.observeReportsForGame(packageName)
                .flowOn(dispatchers.io)
                .collect { reports ->
                    _uiState.update { it.copy(latestReport = reports.firstOrNull()) }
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

    private fun observeShizuku() {
        viewModelScope.launch(dispatchers.main) {
            shizukuGateway.connectionState.collect { st ->
                _uiState.update { it.copy(shizukuState = st) }
            }
        }
        viewModelScope.launch(dispatchers.main) {
            shizukuTweaksController.pendingDisplayConfirm.collect { confirm ->
                _uiState.update { it.copy(pendingDisplayConfirm = confirm) }
            }
        }
    }

    companion object {
        const val ARG_PACKAGE_NAME: String = "packageName"
    }
}
