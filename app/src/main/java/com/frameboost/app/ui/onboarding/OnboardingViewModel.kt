package com.frameboost.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.domain.optimizer.InstalledGameDetector
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.usecase.CheckPreLaunchConditionsUseCase
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Total number of lightweight steps in first-run onboarding.
 */
const val ONBOARDING_TOTAL_STEPS = 4

/**
 * Immutable UI state for [OnboardingScreen].
 */
data class OnboardingUiState(
    val currentStep: Int = 0,
    val permissionConditions: PreLaunchConditions? = null,
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_INSTALLED,
    val isLoadingApps: Boolean = true,
    val availableApps: List<DetectedGameApp> = emptyList(),
    val detectedGamePackages: Set<String> = emptySet(),
    val selectedPackages: Set<String> = emptySet(),
    val appSearchQuery: String = "",
    val isCompleting: Boolean = false,
    val errorMessage: String? = null,
) {
    val filteredApps: List<DetectedGameApp>
        get() {
            val trimmed = appSearchQuery.trim()
            return if (trimmed.isEmpty()) {
                availableApps
            } else {
                availableApps.filter { app ->
                    app.displayName.contains(trimmed, ignoreCase = true) ||
                        app.packageName.contains(trimmed, ignoreCase = true)
                }
            }
        }

    fun isPermissionGranted(permission: RequiredPermission): Boolean {
        val conditions = permissionConditions ?: return false
        return when (permission) {
            RequiredPermission.OVERLAY_SYSTEM_ALERT_WINDOW -> conditions.hasOverlayAccess
            RequiredPermission.WRITE_SETTINGS_BRIGHTNESS -> conditions.hasWriteSettingsAccess
            RequiredPermission.NOTIFICATION_POLICY_DND -> conditions.hasDndAccess
            RequiredPermission.POST_NOTIFICATIONS -> conditions.hasPostNotificationsAccess
        }
    }
}

/**
 * Coordinates the 4-step first-run onboarding wizard with [SavedStateHandle] restoration
 * across configuration changes and process recreation.
 */
@HiltViewModel
class OnboardingViewModel internal constructor(
    private val settingsRepository: SettingsRepository,
    private val checkPreLaunchConditionsUseCase: CheckPreLaunchConditionsUseCase,
    private val installedGameDetector: InstalledGameDetector,
    private val gameProfileRepository: GameProfileRepository,
    private val shizukuGateway: ShizukuGateway,
    private val dispatchers: DispatcherProvider,
    private val savedStateHandle: SavedStateHandle,
    private val clockMillis: () -> Long,
) : ViewModel() {

    @Inject
    constructor(
        settingsRepository: SettingsRepository,
        checkPreLaunchConditionsUseCase: CheckPreLaunchConditionsUseCase,
        installedGameDetector: InstalledGameDetector,
        gameProfileRepository: GameProfileRepository,
        shizukuGateway: ShizukuGateway,
        dispatchers: DispatcherProvider,
        savedStateHandle: SavedStateHandle,
    ) : this(
        settingsRepository = settingsRepository,
        checkPreLaunchConditionsUseCase = checkPreLaunchConditionsUseCase,
        installedGameDetector = installedGameDetector,
        gameProfileRepository = gameProfileRepository,
        shizukuGateway = shizukuGateway,
        dispatchers = dispatchers,
        savedStateHandle = savedStateHandle,
        clockMillis = System::currentTimeMillis,
    )

    private val initialStep = (savedStateHandle.get<Int>(KEY_STEP) ?: 0)
        .coerceIn(0, ONBOARDING_TOTAL_STEPS - 1)
    private val restoredSelection = savedStateHandle.get<ArrayList<String>>(KEY_SELECTED)?.toSet()

    private val _uiState = MutableStateFlow(
        OnboardingUiState(
            currentStep = initialStep,
            selectedPackages = restoredSelection.orEmpty(),
            shizukuState = shizukuGateway.connectionState.value,
        ),
    )
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        observeShizuku()
        refreshPermissionsAndShizuku()
        loadInstallCandidates()
    }

    fun refreshPermissionsAndShizuku() {
        viewModelScope.launch {
            runCatching {
                shizukuGateway.refreshState()
                checkPreLaunchConditionsUseCase()
            }.onSuccess { conditions ->
                _uiState.update {
                    it.copy(
                        permissionConditions = conditions,
                        shizukuState = shizukuGateway.connectionState.value,
                    )
                }
            }
        }
    }

    fun nextStep() {
        val next = (_uiState.value.currentStep + 1).coerceAtMost(ONBOARDING_TOTAL_STEPS - 1)
        savedStateHandle[KEY_STEP] = next
        _uiState.update { it.copy(currentStep = next, errorMessage = null) }
    }

    fun previousStep() {
        val prev = (_uiState.value.currentStep - 1).coerceAtLeast(0)
        savedStateHandle[KEY_STEP] = prev
        _uiState.update { it.copy(currentStep = prev, errorMessage = null) }
    }

    fun onAppSearchQueryChanged(query: String) {
        _uiState.update { it.copy(appSearchQuery = query) }
    }

    fun togglePackageSelection(packageName: String) {
        _uiState.update { state ->
            val updated = if (packageName in state.selectedPackages) {
                state.selectedPackages - packageName
            } else {
                state.selectedPackages + packageName
            }
            savedStateHandle[KEY_SELECTED] = ArrayList(updated)
            state.copy(selectedPackages = updated)
        }
    }

    fun skipOnboarding() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCompleting = true, errorMessage = null) }
            try {
                settingsRepository.setOnboardingCompleted(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isCompleting = false,
                        errorMessage = t.message ?: "Unable to save onboarding state.",
                    )
                }
            }
        }
    }

    fun finishOnboarding() {
        viewModelScope.launch {
            _uiState.update { it.copy(isCompleting = true, errorMessage = null) }
            try {
                val state = _uiState.value
                val defaultProfile = settingsRepository.getSettings().defaultProfile
                val existingProfiles = gameProfileRepository.observeAllProfiles().first()
                    .associateBy { it.packageName }
                val appsByPackage = state.availableApps.associateBy { it.packageName }
                val now = clockMillis()

                val profilesToUpsert = state.selectedPackages.mapNotNull { pkg ->
                    val existing = existingProfiles[pkg]
                    if (existing != null) {
                        null
                    } else {
                        val displayName = appsByPackage[pkg]?.displayName ?: pkg
                        GameProfile(
                            packageName = pkg,
                            displayName = displayName,
                            profile = defaultProfile,
                            isUserAdded = pkg !in state.detectedGamePackages,
                            updatedAtMillis = now,
                        )
                    }
                }
                if (profilesToUpsert.isNotEmpty()) {
                    gameProfileRepository.upsertProfiles(profilesToUpsert)
                }

                // Remove existing profiles only if user explicitly deselected them during onboarding Step 4
                existingProfiles.keys
                    .filter { it !in state.selectedPackages }
                    .forEach { deselectedPkg ->
                        gameProfileRepository.deleteProfile(deselectedPkg)
                    }

                settingsRepository.setOnboardingCompleted(true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isCompleting = false,
                        errorMessage = t.message ?: "Unable to finish onboarding.",
                    )
                }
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

    private fun loadInstallCandidates() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            try {
                val (detected, allApps, savedProfiles) = withContext(dispatchers.io) {
                    val games = installedGameDetector.detectInstalledGames()
                    val launchable = installedGameDetector.listAllLaunchableApps()
                    val saved = gameProfileRepository.observeAllProfiles().first()
                    Triple(games, launchable, saved)
                }
                val detectedSet = detected.mapTo(linkedSetOf()) { it.packageName }
                val savedSet = savedProfiles.mapTo(linkedSetOf()) { it.packageName }
                val mergedApps = (detected + allApps)
                    .distinctBy { it.packageName }
                    .sortedWith(
                        compareByDescending<DetectedGameApp> { it.packageName in detectedSet }
                            .thenBy { it.displayName.lowercase() },
                    )
                val initialSelection = restoredSelection ?: (savedSet + detectedSet)
                savedStateHandle[KEY_SELECTED] = ArrayList(initialSelection)
                _uiState.update {
                    it.copy(
                        isLoadingApps = false,
                        availableApps = mergedApps,
                        detectedGamePackages = detectedSet,
                        selectedPackages = initialSelection,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingApps = false,
                        errorMessage = t.message ?: "Unable to scan installed apps.",
                    )
                }
            }
        }
    }

    companion object {
        private const val KEY_STEP = "onboarding_step"
        private const val KEY_SELECTED = "onboarding_selected_packages"
    }
}
