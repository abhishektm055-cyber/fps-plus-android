package com.frameboost.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.InstalledGameDetector
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.usecase.CheckPreLaunchConditionsUseCase
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `navigates steps, restores SavedStateHandle, persists picked games and completes onboarding`() = runTest {
        val dispatchers = createDispatchers(testScheduler)
        val settingsRepo = FakeSettingsRepo()
        val gameRepo = FakeGameRepo()
        val handle = SavedStateHandle()

        val vm = createViewModel(dispatchers, settingsRepo, gameRepo, handle)
        runCurrent()

        assertEquals(0, vm.uiState.value.currentStep)
        assertTrue(vm.uiState.value.isPermissionGranted(RequiredPermission.OVERLAY_SYSTEM_ALERT_WINDOW))
        assertFalse(vm.uiState.value.isPermissionGranted(RequiredPermission.WRITE_SETTINGS_BRIGHTNESS))
        assertEquals(setOf("com.game.one"), vm.uiState.value.selectedPackages)

        vm.nextStep()
        vm.nextStep()
        assertEquals(2, vm.uiState.value.currentStep)

        vm.previousStep()
        assertEquals(1, vm.uiState.value.currentStep)

        // Toggle extra launchable app during step 4
        vm.nextStep()
        vm.nextStep()
        assertEquals(3, vm.uiState.value.currentStep)
        vm.togglePackageSelection("com.app.extra")
        assertEquals(setOf("com.game.one", "com.app.extra"), vm.uiState.value.selectedPackages)

        // Recreate with same SavedStateHandle -> step and selection survive process recreation
        val recreatedVm = createViewModel(dispatchers, settingsRepo, gameRepo, handle)
        runCurrent()
        assertEquals(3, recreatedVm.uiState.value.currentStep)
        assertEquals(setOf("com.game.one", "com.app.extra"), recreatedVm.uiState.value.selectedPackages)

        recreatedVm.finishOnboarding()
        runCurrent()
        assertTrue(settingsRepo.getSettings().onboardingCompleted)
        assertEquals(
            setOf("com.game.one", "com.app.extra"),
            gameRepo.getAllSnapshot().map { it.packageName }.toSet(),
        )
    }

    @Test
    fun `skipOnboarding marks completed without overwriting existing game profiles`() = runTest {
        val dispatchers = createDispatchers(testScheduler)
        val settingsRepo = FakeSettingsRepo()
        val gameRepo = FakeGameRepo()
        gameRepo.upsertProfile(GameProfile("com.existing.game", "Existing Game", PerformanceProfile.MAX_PERFORMANCE))

        val vm = createViewModel(dispatchers, settingsRepo, gameRepo, SavedStateHandle())
        runCurrent()

        vm.skipOnboarding()
        runCurrent()
        assertTrue(settingsRepo.getSettings().onboardingCompleted)
        assertEquals(listOf("com.existing.game"), gameRepo.getAllSnapshot().map { it.packageName })
    }

    private fun createDispatchers(scheduler: TestCoroutineScheduler): DispatcherProvider {
        val d = StandardTestDispatcher(scheduler)
        Dispatchers.setMain(d)
        return object : DispatcherProvider {
            override val main: CoroutineDispatcher = d
            override val io: CoroutineDispatcher = d
            override val default: CoroutineDispatcher = d
        }
    }

    private fun createViewModel(
        dispatchers: DispatcherProvider,
        settingsRepo: FakeSettingsRepo,
        gameRepo: FakeGameRepo,
        handle: SavedStateHandle,
    ): OnboardingViewModel {
        val checkConditions = CheckPreLaunchConditionsUseCase(
            storageInspectorGateway = object : StorageInspectorGateway {
                override suspend fun clearOwnCache() = 0L
                override suspend fun getStorageHealth() = StorageHealth.fromBytes(1000L, 600L)
            },
            deviceConditionGateway = object : DeviceConditionGateway {
                override fun isBatterySaverEnabled() = false
                override fun isMasterSyncEnabled() = false
                override fun hasOverlayPermission() = true
                override fun hasPostNotificationsPermission() = true
            },
            systemSettingsGateway = object : SystemSettingsGateway {
                override fun hasWriteSettingsPermission() = false
                override suspend fun getCurrentBrightness() = null
                override suspend fun applyBrightness(level: Int) = false
                override suspend fun restoreBrightness(state: com.frameboost.app.domain.model.BrightnessState) = false
            },
            dndControllerGateway = object : DndControllerGateway {
                override fun hasPolicyAccess() = false
                override suspend fun getCurrentInterruptionFilter() = null
                override suspend fun enableGamingDnd() = false
                override suspend fun restoreInterruptionFilter(filter: Int) = false
            },
            dispatcherProvider = dispatchers,
        )
        return OnboardingViewModel(
            settingsRepository = settingsRepo,
            checkPreLaunchConditionsUseCase = checkConditions,
            installedGameDetector = object : InstalledGameDetector {
                override suspend fun detectInstalledGames() = listOf(DetectedGameApp("com.game.one", "Game One"))
                override suspend fun listAllLaunchableApps() = listOf(
                    DetectedGameApp("com.game.one", "Game One"),
                    DetectedGameApp("com.app.extra", "Chess Extra"),
                )
            },
            gameProfileRepository = gameRepo,
            shizukuGateway = object : ShizukuGateway {
                override val connectionState = MutableStateFlow(ShizukuConnectionState.NOT_RUNNING)
                override fun refreshState() = ShizukuConnectionState.NOT_RUNNING
                override fun requestPermission() = false
                override fun openShizukuApp() = true
            },
            dispatchers = dispatchers,
            savedStateHandle = handle,
            clockMillis = { 10_000L },
        )
    }

    private class FakeSettingsRepo : SettingsRepository {
        private val flow = MutableStateFlow(AppSettings())
        override fun observeSettings(): Flow<AppSettings> = flow.asStateFlow()
        override suspend fun getSettings() = flow.value
        override suspend fun setThermalThresholdCelsius(thresholdCelsius: Float) {}
        override suspend fun setAutoLowerBrightnessOnThermal(enabled: Boolean) {}
        override suspend fun setOverlayEnabled(enabled: Boolean) {}
        override suspend fun setOverlayExpandedByDefault(expanded: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {
            flow.value = flow.value.copy(onboardingCompleted = completed)
        }
        override suspend fun setAdvancedModeEnabled(enabled: Boolean) {}
        override suspend fun setDefaultAnimationScale(scale: Float) {}
    }

    private class FakeGameRepo : GameProfileRepository {
        private val map = MutableStateFlow<Map<String, GameProfile>>(emptyMap())
        fun getAllSnapshot(): List<GameProfile> = map.value.values.toList()
        override fun observeAllProfiles(): Flow<List<GameProfile>> = map.map { it.values.toList() }
        override fun observeProfile(packageName: String): Flow<GameProfile?> = map.map { it[packageName] }
        override suspend fun getProfile(packageName: String): GameProfile? = map.value[packageName]
        override suspend fun upsertProfile(profile: GameProfile) { map.value = map.value + (profile.packageName to profile) }
        override suspend fun upsertProfiles(profiles: List<GameProfile>) {
            map.value = map.value + profiles.associateBy { it.packageName }
        }
        override suspend fun updateProfilePreset(packageName: String, profile: PerformanceProfile, updatedAtMillis: Long) {}
        override suspend fun markPlayed(packageName: String, timestampMillis: Long) {}
        override suspend fun deleteProfile(packageName: String) { map.value = map.value - packageName }
    }
}
