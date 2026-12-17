package com.frameboost.app.ui.games

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.domain.optimizer.InstalledGameDetector
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.SettingsRepository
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
 * Immutable UI state for the [GamesScreen] library.
 */
data class GamesUiState(
    val isLoading: Boolean = true,
    val isScanningApps: Boolean = false,
    val launchingPackage: String? = null,
    val searchQuery: String = "",
    val allSavedGames: List<GameProfile> = emptyList(),
    val visibleGames: List<GameProfile> = emptyList(),
    val appSettings: AppSettings = AppSettings(),
    val hasOverlayPermission: Boolean = true,
    val showManageAppsSheet: Boolean = false,
    val launchableApps: List<DetectedGameApp> = emptyList(),
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
)

/**
 * ViewModel for [GamesScreen] managing installed game detection, alphabetical search,
 * user-editable add/remove library items, and launching through [SessionOptimizerCoordinator].
 */
@HiltViewModel
class GamesViewModel internal constructor(
    private val gameProfileRepository: GameProfileRepository,
    private val installedGameDetector: InstalledGameDetector,
    private val sessionOptimizerCoordinator: SessionOptimizerCoordinator,
    private val settingsRepository: SettingsRepository,
    private val dispatchers: DispatcherProvider,
    private val clockMillis: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        gameProfileRepository: GameProfileRepository,
        installedGameDetector: InstalledGameDetector,
        sessionOptimizerCoordinator: SessionOptimizerCoordinator,
        settingsRepository: SettingsRepository,
        dispatchers: DispatcherProvider,
    ) : this(
        gameProfileRepository = gameProfileRepository,
        installedGameDetector = installedGameDetector,
        sessionOptimizerCoordinator = sessionOptimizerCoordinator,
        settingsRepository = settingsRepository,
        dispatchers = dispatchers,
        clockMillis = System::currentTimeMillis,
    )

    private val _uiState = MutableStateFlow(GamesUiState())
    val uiState: StateFlow<GamesUiState> = _uiState.asStateFlow()

    init {
        observeProfiles()
        observeSettings()
        scanInstalledGames(silentIfNonEmpty = true)
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                visibleGames = filterAndSort(state.allSavedGames, query),
            )
        }
    }

    fun scanInstalledGames(silentIfNonEmpty: Boolean = false) {
        viewModelScope.launch(dispatchers.main) {
            if (!silentIfNonEmpty) {
                _uiState.update { it.copy(isScanningApps = true, errorMessage = null) }
            }
            try {
                val detected = withContext(dispatchers.io) {
                    installedGameDetector.detectInstalledGames()
                }
                val defaultProfile = _uiState.value.appSettings.defaultProfile
                val now = clockMillis()
                val newProfiles = withContext(dispatchers.io) {
                    detected.mapNotNull { app ->
                        if (gameProfileRepository.getProfile(app.packageName) == null) {
                            GameProfile(
                                packageName = app.packageName,
                                displayName = app.displayName,
                                profile = defaultProfile,
                                isUserAdded = false,
                                updatedAtMillis = now,
                            )
                        } else {
                            null
                        }
                    }
                }
                if (newProfiles.isNotEmpty()) {
                    withContext(dispatchers.io) {
                        gameProfileRepository.upsertProfiles(newProfiles)
                    }
                }
                if (!silentIfNonEmpty) {
                    _uiState.update {
                        it.copy(
                            isScanningApps = false,
                            feedbackMessage = "Scanned ${detected.size} installed games (${newProfiles.size} added).",
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isScanningApps = false,
                        errorMessage = t.message ?: "Unable to scan installed games.",
                    )
                }
            }
        }
    }

    fun openManageAppsPicker() {
        _uiState.update { it.copy(showManageAppsSheet = true, isScanningApps = true) }
        viewModelScope.launch(dispatchers.main) {
            try {
                val apps = withContext(dispatchers.io) {
                    installedGameDetector.listAllLaunchableApps()
                }
                _uiState.update {
                    it.copy(
                        launchableApps = apps,
                        isScanningApps = false,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isScanningApps = false,
                        errorMessage = t.message ?: "Unable to list launchable apps.",
                    )
                }
            }
        }
    }

    fun closeManageAppsPicker() {
        _uiState.update { it.copy(showManageAppsSheet = false) }
    }

    fun toggleAppInLibrary(app: DetectedGameApp) {
        viewModelScope.launch(dispatchers.main) {
            val existing = _uiState.value.allSavedGames.firstOrNull {
                it.packageName == app.packageName
            }
            withContext(dispatchers.io) {
                if (existing != null) {
                    gameProfileRepository.deleteProfile(app.packageName)
                } else {
                    gameProfileRepository.upsertProfile(
                        GameProfile(
                            packageName = app.packageName,
                            displayName = app.displayName,
                            profile = _uiState.value.appSettings.defaultProfile,
                            isUserAdded = true,
                            updatedAtMillis = clockMillis(),
                        ),
                    )
                }
            }
        }
    }

    fun removeGame(packageName: String) {
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                gameProfileRepository.deleteProfile(packageName)
            }
        }
    }

    fun updateProfilePreset(packageName: String, preset: PerformanceProfile) {
        viewModelScope.launch(dispatchers.main) {
            withContext(dispatchers.io) {
                gameProfileRepository.updateProfilePreset(
                    packageName = packageName,
                    profile = preset,
                    updatedAtMillis = clockMillis(),
                )
            }
        }
    }

    fun launchGame(
        game: GameProfile,
        onStartOverlay: (packageName: String, expandedByDefault: Boolean) -> Unit,
    ) {
        if (_uiState.value.launchingPackage != null) return
        _uiState.update {
            it.copy(launchingPackage = game.packageName, errorMessage = null, feedbackMessage = null)
        }
        viewModelScope.launch(dispatchers.main) {
            try {
                val conditions = sessionOptimizerCoordinator.checkPreLaunchConditions()
                val result = sessionOptimizerCoordinator.optimizeAndLaunch(
                    packageName = game.packageName,
                    gameName = game.displayName,
                )
                val settings = _uiState.value.appSettings
                if (result.gameLaunched) {
                    val shouldOverlay = game.effectiveAutoOverlay(settings.overlayEnabled)
                    if (shouldOverlay && conditions.hasOverlayAccess) {
                        onStartOverlay(game.packageName, settings.overlayExpandedByDefault)
                    }
                    val report = result.optimizationReport
                    _uiState.update {
                        it.copy(
                            launchingPackage = null,
                            hasOverlayPermission = conditions.hasOverlayAccess,
                            feedbackMessage = "Launched ${game.displayName} (${report.ramFreedMb} MB freed).",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            launchingPackage = null,
                            errorMessage = result.launchError ?: "Unable to launch ${game.displayName}.",
                        )
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(launchingPackage = null) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        launchingPackage = null,
                        errorMessage = t.message ?: "Unable to launch ${game.displayName}.",
                    )
                }
            }
        }
    }

    private fun observeProfiles() {
        viewModelScope.launch(dispatchers.main) {
            gameProfileRepository.observeAllProfiles()
                .flowOn(dispatchers.io)
                .collect { profiles ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            allSavedGames = profiles,
                            visibleGames = filterAndSort(profiles, state.searchQuery),
                        )
                    }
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

    private fun filterAndSort(
        profiles: List<GameProfile>,
        query: String,
    ): List<GameProfile> {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            profiles
        } else {
            profiles.filter {
                it.displayName.contains(trimmed, ignoreCase = true) ||
                    it.packageName.contains(trimmed, ignoreCase = true)
            }
        }
        return filtered.sortedBy { it.displayName.lowercase() }
    }
}
