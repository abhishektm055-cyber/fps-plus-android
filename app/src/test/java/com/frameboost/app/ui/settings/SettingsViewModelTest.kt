package com.frameboost.app.ui.settings

import com.frameboost.app.data.shizuku.ShizukuTweaksController
import com.frameboost.app.data.telemetry.OverlayStateStore
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.SuperBoostModePreference
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShellCommandResult
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.superboost.AppCandidate
import com.frameboost.app.domain.superboost.InstalledAppSummary
import com.frameboost.app.domain.superboost.SuperBoostEnvironment
import com.frameboost.app.domain.superboost.SystemProtectedRoles
import com.frameboost.app.domain.telemetry.LiveDeviceStatus
import com.frameboost.app.domain.telemetry.LiveDeviceStatusReader
import com.frameboost.app.domain.usecase.CheckPreLaunchConditionsUseCase
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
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
class SettingsViewModelTest {

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `updates settings, protected apps, overlay metric visibility, animation scales, and preserves 35pct default`() = runTest {
        val d = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(d)
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = d
            override val io: CoroutineDispatcher = d
            override val default: CoroutineDispatcher = d
        }
        val settingsRepo = FakeSettingsRepo()
        val overlayStore = OverlayStateStore()
        val shellExecutor = FakeShellExecutor()
        val shizukuGateway = object : ShizukuGateway {
            override val connectionState: StateFlow<ShizukuConnectionState> = MutableStateFlow(ShizukuConnectionState.GRANTED)
            override fun refreshState() = ShizukuConnectionState.GRANTED
            override fun requestPermission() = true
            override fun openShizukuApp() = true
        }
        val tweaks = ShizukuTweaksController(
            shellExecutor = shellExecutor,
            shizukuGateway = shizukuGateway,
            reversibleStateRepository = FakeReversibleRepo(),
            dispatchers = dispatchers,
        )
        val sbEnv = object : SuperBoostEnvironment {
            override suspend fun readMemorySnapshot() = 2000 to 8000
            override suspend fun readCandidatePackages(): List<AppCandidate> = emptyList()
            override suspend fun readProtectedRoles(useShizuku: Boolean) = SystemProtectedRoles()
            override suspend fun readRunningPackages(useShizuku: Boolean) = emptySet<String>()
            override suspend fun killStandard(packageName: String) = true
            override suspend fun forceStopDeep(packageName: String) = true
            override suspend fun isGamePackage(packageName: String?) = false
            override suspend fun listInstalledUserApps(protectedDefaults: Set<String>) = listOf(
                InstalledAppSummary("com.bank.app", "My Bank"),
                InstalledAppSummary("com.chat.app", "Chat"),
            )
        }
        val checkConditions = CheckPreLaunchConditionsUseCase(
            storageInspectorGateway = object : StorageInspectorGateway {
                override suspend fun clearOwnCache() = 0L
                override suspend fun getStorageHealth() = StorageHealth.fromBytes(100L, 50L)
            },
            deviceConditionGateway = object : DeviceConditionGateway {
                override fun isBatterySaverEnabled() = false
                override fun isMasterSyncEnabled() = false
                override fun hasOverlayPermission() = true
                override fun hasPostNotificationsPermission() = true
            },
            systemSettingsGateway = object : SystemSettingsGateway {
                override fun hasWriteSettingsPermission() = true
                override suspend fun getCurrentBrightness() = null
                override suspend fun applyBrightness(level: Int) = true
                override suspend fun restoreBrightness(state: com.frameboost.app.domain.model.BrightnessState) = true
            },
            dndControllerGateway = object : DndControllerGateway {
                override fun hasPolicyAccess() = false
                override suspend fun getCurrentInterruptionFilter() = null
                override suspend fun enableGamingDnd() = false
                override suspend fun restoreInterruptionFilter(filter: Int) = false
            },
            dispatcherProvider = dispatchers,
        )

        val vm = SettingsViewModel(
            settingsRepository = settingsRepo,
            shizukuGateway = shizukuGateway,
            shizukuTweaksController = tweaks,
            superBoostEnvironment = sbEnv,
            overlayStateStore = overlayStore,
            liveDeviceStatusReader = LiveDeviceStatusReader { LiveDeviceStatus(batteryTempCelsius = 33.0f) },
            checkPreLaunchConditionsUseCase = checkConditions,
            dispatchers = dispatchers,
            appVersion = "1.0.0-test",
        )
        runCurrent()

        assertEquals(35, vm.uiState.value.settings.superBoostAvailRamThresholdPercent)
        assertEquals("1.0.0-test", vm.uiState.value.appVersion)

        vm.setDefaultProfile(PerformanceProfile.MAX_PERFORMANCE)
        vm.setSuperBoostIntervalSeconds(120)
        vm.setOverlayMetricVisibility(showGpu = false)
        vm.openProtectedAppsPicker()
        runCurrent()
        assertEquals(2, vm.uiState.value.installedUserApps.size)
        vm.toggleProtectedPackage("com.bank.app")
        vm.closeProtectedAppsPicker()
        vm.applyAnimationScale(0.0f)
        runCurrent()

        assertEquals(PerformanceProfile.MAX_PERFORMANCE, settingsRepo.getSettings().defaultProfile)
        assertEquals(120, settingsRepo.getSettings().superBoostIntervalSeconds)
        assertFalse(overlayStore.serviceState.value.metricVisibility.showGpu)
        assertTrue("com.bank.app" in settingsRepo.getSettings().superBoostProtectedPackages)
        assertTrue(shellExecutor.commands.any { it.contains("window_animation_scale 0") })

        vm.requestResetPreferences()
        assertTrue(vm.uiState.value.showResetConfirmDialog)
        vm.confirmResetPreferences()
        runCurrent()
        assertEquals(35, settingsRepo.getSettings().superBoostAvailRamThresholdPercent)
        assertTrue(overlayStore.serviceState.value.metricVisibility.showGpu)
    }

    private class FakeSettingsRepo : SettingsRepository {
        private val flow = MutableStateFlow(AppSettings())
        override fun observeSettings(): Flow<AppSettings> = flow.asStateFlow()
        override suspend fun getSettings(): AppSettings = flow.value
        override suspend fun setThermalThresholdCelsius(thresholdCelsius: Float) {
            flow.value = flow.value.copy(thermalThresholdCelsius = thresholdCelsius)
        }
        override suspend fun setAutoLowerBrightnessOnThermal(enabled: Boolean) {
            flow.value = flow.value.copy(autoLowerBrightnessOnThermal = enabled)
        }
        override suspend fun setOverlayEnabled(enabled: Boolean) {
            flow.value = flow.value.copy(overlayEnabled = enabled)
        }
        override suspend fun setOverlayExpandedByDefault(expanded: Boolean) {
            flow.value = flow.value.copy(overlayExpandedByDefault = expanded)
        }
        override suspend fun setOnboardingCompleted(completed: Boolean) {
            flow.value = flow.value.copy(onboardingCompleted = completed)
        }
        override suspend fun setAdvancedModeEnabled(enabled: Boolean) {
            flow.value = flow.value.copy(advancedModeEnabled = enabled)
        }
        override suspend fun setDefaultAnimationScale(scale: Float) {
            flow.value = flow.value.copy(defaultAnimationScale = scale)
        }
        override suspend fun setSuperBoostEnabled(enabled: Boolean) {
            flow.value = flow.value.copy(superBoostEnabled = enabled)
        }
        override suspend fun setSuperBoostIntervalSeconds(seconds: Int) {
            flow.value = flow.value.copy(superBoostIntervalSeconds = seconds)
        }
        override suspend fun setSuperBoostAvailRamThresholdPercent(percent: Int) {
            flow.value = flow.value.copy(superBoostAvailRamThresholdPercent = percent)
        }
        override suspend fun setSuperBoostDeepModeWarningShown(shown: Boolean) {
            flow.value = flow.value.copy(superBoostDeepModeWarningShown = shown)
        }
        override suspend fun setSuperBoostProtectedPackages(packages: Set<String>) {
            flow.value = flow.value.copy(superBoostProtectedPackages = packages)
        }
        override suspend fun setDefaultProfile(profile: PerformanceProfile) {
            flow.value = flow.value.copy(defaultProfile = profile)
        }
        override suspend fun setSuperBoostModePreference(mode: SuperBoostModePreference) {
            flow.value = flow.value.copy(superBoostModePreference = mode)
        }
        override suspend fun setOverlayMetricVisibility(
            showFps: Boolean?,
            showOnePercentLow: Boolean?,
            showFrameTime: Boolean?,
            showRam: Boolean?,
            showCpu: Boolean?,
            showGpu: Boolean?,
            showBatteryTemp: Boolean?,
            showThermalStatus: Boolean?,
        ) {
            val s = flow.value
            flow.value = s.copy(
                overlayShowFps = showFps ?: s.overlayShowFps,
                overlayShowOnePercentLow = showOnePercentLow ?: s.overlayShowOnePercentLow,
                overlayShowFrameTime = showFrameTime ?: s.overlayShowFrameTime,
                overlayShowRam = showRam ?: s.overlayShowRam,
                overlayShowCpu = showCpu ?: s.overlayShowCpu,
                overlayShowGpu = showGpu ?: s.overlayShowGpu,
                overlayShowBatteryTemp = showBatteryTemp ?: s.overlayShowBatteryTemp,
                overlayShowThermalStatus = showThermalStatus ?: s.overlayShowThermalStatus,
            )
        }
        override suspend fun resetToDefaults() {
            flow.value = AppSettings()
        }
    }

    private class FakeReversibleRepo : ReversibleStateRepository {
        private val flow = MutableStateFlow<ReversibleStateSnapshot?>(null)
        override fun observeSnapshot(): Flow<ReversibleStateSnapshot?> = flow.asStateFlow()
        override suspend fun getPendingSnapshot(): ReversibleStateSnapshot? = flow.value
        override suspend fun saveSnapshot(snapshot: ReversibleStateSnapshot) { flow.value = snapshot }
        override suspend fun updateSnapshot(transform: (ReversibleStateSnapshot) -> ReversibleStateSnapshot) {
            flow.value?.let { flow.value = transform(it) }
        }
        override suspend fun markRestored() { flow.value = null }
    }

    private class FakeShellExecutor : ShellExecutor {
        val commands = mutableListOf<String>()
        override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult {
            commands += command
            return ShellCommandResult(0, "1.0", "")
        }
        override suspend fun scheduleDisplayRevert(originalSize: String, originalDensity: Int, delayMs: Long) = true
        override suspend fun cancelDisplayRevert() = true
    }
}
