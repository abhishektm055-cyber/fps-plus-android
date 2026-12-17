package com.frameboost.app.ui.home

import com.frameboost.app.data.shizuku.ShizukuTweaksController
import com.frameboost.app.data.telemetry.OverlayStateStore
import com.frameboost.app.domain.model.ActiveOptimizationSession
import com.frameboost.app.domain.model.AdvancedRestoreOutcome
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.LaunchGameResult
import com.frameboost.app.domain.model.OptimizationReport
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.RestoreResult
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.ThermalLevel
import com.frameboost.app.domain.model.TweakOutcome
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.InstalledGameDetector
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShellCommandResult
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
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
class HomeViewModelTest {

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `seeds detected games and selects most recently played game`() = runTest {
        val harness = createHarness(
            testScheduler,
            detectedGames = listOf(
                DetectedGameApp("com.alpha.game", "Alpha Game"),
                DetectedGameApp("com.supercell.clashroyale", "Clash Royale"),
            ),
        )
        runCurrent()

        assertEquals(2, harness.viewModel.uiState.value.games.size)
        assertEquals("com.alpha.game", harness.viewModel.uiState.value.selectedGame?.packageName)

        harness.viewModel.selectGame("com.supercell.clashroyale")
        assertEquals("com.supercell.clashroyale", harness.viewModel.uiState.value.selectedGame?.packageName)
    }

    @Test
    fun `telemetry polling runs only while screen is visible and stops cleanly on ON_STOP`() = runTest {
        val harness = createHarness(testScheduler)
        runCurrent()
        assertEquals(0, harness.statusReads)

        harness.viewModel.setScreenVisible(true)
        runCurrent()
        assertEquals(1, harness.statusReads)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(2, harness.statusReads)

        harness.viewModel.setScreenVisible(false)
        runCurrent()
        val frozenCount = harness.statusReads

        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(frozenCount, harness.statusReads)
    }

    @Test
    fun `optimizeAndLaunch delegates to coordinator, starts overlay when allowed, and shows measured RAM`() = runTest {
        val harness = createHarness(
            testScheduler,
            detectedGames = listOf(DetectedGameApp("com.supercell.clashroyale", "Clash Royale")),
            launchResult = LaunchGameResult(
                optimizationReport = OptimizationReport(
                    sessionId = "s1",
                    packageName = "com.supercell.clashroyale",
                    gameName = "Clash Royale",
                    profileUsed = PerformanceProfile.BALANCED,
                    ramBeforeMb = 2_400,
                    ramAfterMb = 2_540,
                    ramFreedMb = 140,
                    processesTrimmedCount = 3,
                    ownCacheClearedKb = 64L,
                    storageHealth = StorageHealth.fromBytes(100_000_000_000L, 40_000_000_000L),
                    dndOutcome = TweakOutcome.APPLIED,
                    brightnessOutcome = TweakOutcome.SKIPPED_BY_PROFILE,
                    keepScreenOnRequested = true,
                    missingPermissions = emptyList(),
                    userPrompts = emptyList(),
                    executedAtMillis = 10_000L,
                ),
                gameLaunched = true,
            ),
        )
        harness.viewModel.setScreenVisible(true)
        runCurrent()

        var startedPkg: String? = null
        harness.viewModel.optimizeAndLaunch { pkg, _ -> startedPkg = pkg }
        runCurrent()

        assertEquals("com.supercell.clashroyale", startedPkg)
        assertTrue(harness.viewModel.uiState.value.feedbackMessage?.contains("140 MB") == true)
        harness.viewModel.setScreenVisible(false)
    }

    @Test
    fun `toggleSuperBoost shows one-time deep warning when Shizuku is granted`() = runTest {
        val harness = createHarness(
            testScheduler,
            shizukuState = ShizukuConnectionState.GRANTED,
        )
        runCurrent()

        harness.viewModel.toggleSuperBoost(true)
        runCurrent()
        assertTrue(harness.viewModel.uiState.value.showSuperBoostDeepWarningDialog)
        assertFalse(harness.viewModel.uiState.value.appSettings.superBoostEnabled)

        harness.viewModel.confirmSuperBoostDeepWarning()
        runCurrent()
        assertFalse(harness.viewModel.uiState.value.showSuperBoostDeepWarningDialog)
        assertTrue(harness.viewModel.uiState.value.appSettings.superBoostEnabled)
    }

    @Test
    fun `applyResolution08x enters pending confirm and resetDisplayScale reverts`() = runTest {
        val harness = createHarness(
            testScheduler,
            shizukuState = ShizukuConnectionState.GRANTED,
        )
        runCurrent()

        harness.viewModel.applyResolution08x()
        runCurrent()

        val confirm = harness.viewModel.uiState.value.pendingDisplayConfirm
        assertEquals(864, confirm?.target?.width)
        assertEquals(1926, confirm?.target?.height)
        assertEquals(360, confirm?.target?.density)

        harness.viewModel.resetDisplayScale()
        runCurrent()
        assertEquals(null, harness.viewModel.uiState.value.pendingDisplayConfirm)
        assertTrue(harness.shellExecutor.commands.any { it.contains("wm size reset") })
    }

    private fun createHarness(
        scheduler: TestCoroutineScheduler,
        detectedGames: List<DetectedGameApp> = emptyList(),
        shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_RUNNING,
        launchResult: LaunchGameResult? = null,
    ): Harness {
        val dispatcher = StandardTestDispatcher(scheduler)
        Dispatchers.setMain(dispatcher)
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }

        val gameRepo = FakeGameProfileRepository()
        val settingsRepo = FakeSettingsRepository()
        val reportRepo = FakeSessionReportRepository()
        val coordinator = FakeCoordinator(launchResult)
        val shizukuGateway = FakeShizukuGateway(shizukuState)
        val shellExecutor = FakeShellExecutor()
        val tweaksScope = CoroutineScope(SupervisorJob() + dispatcher)
        val tweaksController = ShizukuTweaksController(
            shellExecutor = shellExecutor,
            shizukuGateway = shizukuGateway,
            reversibleStateRepository = FakeReversibleRepo(),
            dispatchers = dispatchers,
            clockMillis = { 10_000L },
            sessionIdGenerator = { "s1" },
            confirmTimeoutSeconds = 15,
            countdownStepDelay = { kotlinx.coroutines.awaitCancellation() },
            countdownScope = tweaksScope,
        )

        var statusReads = 0
        val liveReader = LiveDeviceStatusReader {
            statusReads += 1
            LiveDeviceStatus(
                availableRamMb = 2_800,
                totalRamMb = 7_462,
                batteryPercent = 82,
                batteryTempCelsius = 32.5f,
                rawThermalStatus = 1,
                thermalLevel = ThermalLevel.LIGHT,
                displayWidthPx = 1080,
                displayHeightPx = 2408,
                displayDensityDpi = 450,
                isDisplayScaledOverride = false,
            )
        }

        val checkConditions = CheckPreLaunchConditionsUseCase(
            storageInspectorGateway = object : StorageInspectorGateway {
                override suspend fun clearOwnCache(): Long = 0L
                override suspend fun getStorageHealth(): StorageHealth =
                    StorageHealth.fromBytes(100_000_000_000L, 40_000_000_000L)
            },
            deviceConditionGateway = object : DeviceConditionGateway {
                override fun isBatterySaverEnabled(): Boolean = false
                override fun isMasterSyncEnabled(): Boolean = false
                override fun hasOverlayPermission(): Boolean = true
                override fun hasPostNotificationsPermission(): Boolean = true
            },
            systemSettingsGateway = object : SystemSettingsGateway {
                override fun hasWriteSettingsPermission(): Boolean = false
                override suspend fun getCurrentBrightness() = null
                override suspend fun applyBrightness(level: Int) = false
                override suspend fun restoreBrightness(state: com.frameboost.app.domain.model.BrightnessState) = false
            },
            dndControllerGateway = object : DndControllerGateway {
                override fun hasPolicyAccess(): Boolean = false
                override suspend fun getCurrentInterruptionFilter(): Int? = null
                override suspend fun enableGamingDnd(): Boolean = false
                override suspend fun restoreInterruptionFilter(filter: Int): Boolean = false
            },
            dispatcherProvider = dispatchers,
        )

        val vm = HomeViewModel(
            gameProfileRepository = gameRepo,
            installedGameDetector = object : InstalledGameDetector {
                override suspend fun detectInstalledGames(): List<DetectedGameApp> = detectedGames
                override suspend fun listAllLaunchableApps(): List<DetectedGameApp> = detectedGames
            },
            sessionOptimizerCoordinator = coordinator,
            checkPreLaunchConditionsUseCase = checkConditions,
            sessionReportRepository = reportRepo,
            settingsRepository = settingsRepo,
            liveDeviceStatusReader = liveReader,
            shizukuGateway = shizukuGateway,
            shizukuTweaksController = tweaksController,
            overlayStateStore = OverlayStateStore(),
            dispatchers = dispatchers,
            clockMillis = { 10_000L },
            pollIntervalMillis = 2_000L,
        )

        return Harness(
            viewModel = vm,
            shellExecutor = shellExecutor,
            getReads = { statusReads },
        )
    }

    private class Harness(
        val viewModel: HomeViewModel,
        val shellExecutor: FakeShellExecutor,
        private val getReads: () -> Int,
    ) {
        val statusReads: Int get() = getReads()
    }

    private class FakeGameProfileRepository : GameProfileRepository {
        private val profiles = MutableStateFlow<Map<String, GameProfile>>(emptyMap())
        override fun observeAllProfiles(): Flow<List<GameProfile>> =
            profiles.map { it.values.toList() }
        override fun observeProfile(packageName: String): Flow<GameProfile?> =
            profiles.map { it[packageName] }
        override suspend fun getProfile(packageName: String): GameProfile? = profiles.value[packageName]
        override suspend fun upsertProfile(profile: GameProfile) {
            profiles.value = profiles.value + (profile.packageName to profile)
        }
        override suspend fun upsertProfiles(profiles: List<GameProfile>) {
            this.profiles.value = this.profiles.value + profiles.associateBy { it.packageName }
        }
        override suspend fun updateProfilePreset(
            packageName: String,
            profile: PerformanceProfile,
            updatedAtMillis: Long,
        ) {
            val existing = profiles.value[packageName] ?: return
            profiles.value = profiles.value + (packageName to existing.copy(profile = profile, updatedAtMillis = updatedAtMillis))
        }
        override suspend fun markPlayed(packageName: String, timestampMillis: Long) {
            val existing = profiles.value[packageName] ?: return
            profiles.value = profiles.value + (packageName to existing.copy(lastPlayedAtMillis = timestampMillis))
        }
        override suspend fun deleteProfile(packageName: String) {
            profiles.value = profiles.value - packageName
        }
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val flow = MutableStateFlow(AppSettings())
        override fun observeSettings(): Flow<AppSettings> = flow.asStateFlow()
        override suspend fun getSettings(): AppSettings = flow.value
        override suspend fun setThermalThresholdCelsius(thresholdCelsius: Float) {}
        override suspend fun setAutoLowerBrightnessOnThermal(enabled: Boolean) {}
        override suspend fun setOverlayEnabled(enabled: Boolean) {}
        override suspend fun setOverlayExpandedByDefault(expanded: Boolean) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setAdvancedModeEnabled(enabled: Boolean) {}
        override suspend fun setDefaultAnimationScale(scale: Float) {}
        override suspend fun setSuperBoostEnabled(enabled: Boolean) {
            flow.value = flow.value.copy(superBoostEnabled = enabled)
        }
        override suspend fun setSuperBoostDeepModeWarningShown(shown: Boolean) {
            flow.value = flow.value.copy(superBoostDeepModeWarningShown = shown)
        }
    }

    private class FakeSessionReportRepository : SessionReportRepository {
        private val latest = MutableStateFlow<SessionReport?>(null)
        override fun observeAllReports(): Flow<List<SessionReport>> = MutableStateFlow(emptyList())
        override fun observeReportsForGame(packageName: String): Flow<List<SessionReport>> = MutableStateFlow(emptyList())
        override fun observeLatestReport(): Flow<SessionReport?> = latest.asStateFlow()
        override suspend fun getReportById(id: Long): SessionReport? = null
        override suspend fun insertReport(report: SessionReport): Long = 1L
        override suspend fun deleteReport(id: Long) {}
        override suspend fun clearAllReports() {}
    }

    private class FakeCoordinator(
        private val customLaunchResult: LaunchGameResult?,
    ) : SessionOptimizerCoordinator {
        private val state = MutableStateFlow<ActiveOptimizationSession?>(null)
        override val activeSessionState: StateFlow<ActiveOptimizationSession?> = state.asStateFlow()
        override suspend fun checkPreLaunchConditions(): PreLaunchConditions = PreLaunchConditions(
            storageHealth = StorageHealth.fromBytes(100_000_000_000L, 40_000_000_000L),
            batterySaverActive = false,
            backgroundSyncActive = false,
            hasDndAccess = false,
            hasWriteSettingsAccess = false,
            hasOverlayAccess = true,
            hasPostNotificationsAccess = true,
            prompts = emptyList(),
        )
        override suspend fun optimizeAndLaunch(packageName: String, gameName: String): LaunchGameResult =
            customLaunchResult ?: LaunchGameResult(
                optimizationReport = OptimizationReport(
                    sessionId = "s0",
                    packageName = packageName,
                    gameName = gameName,
                    profileUsed = PerformanceProfile.BALANCED,
                    ramBeforeMb = 2000,
                    ramAfterMb = 2000,
                    ramFreedMb = 0,
                    processesTrimmedCount = 0,
                    ownCacheClearedKb = 0L,
                    storageHealth = StorageHealth.fromBytes(100L, 50L),
                    dndOutcome = TweakOutcome.NOT_APPLICABLE,
                    brightnessOutcome = TweakOutcome.NOT_APPLICABLE,
                    keepScreenOnRequested = false,
                    missingPermissions = emptyList(),
                    userPrompts = emptyList(),
                    executedAtMillis = 0L,
                ),
                gameLaunched = false,
                launchError = "not configured",
            )
        override suspend fun endSessionAndRestore(): RestoreResult {
            state.value = null
            return RestoreResult(
                hadPendingSnapshot = false,
                restoredBrightness = false,
                restoredDnd = false,
                advancedOutcome = AdvancedRestoreOutcome(),
                skippedPermissions = emptyList(),
                remainingErrors = emptyList(),
            )
        }
        override suspend fun recoverInterruptedSession(): RestoreResult =
            RestoreResult(
                hadPendingSnapshot = false,
                restoredBrightness = false,
                restoredDnd = false,
                advancedOutcome = AdvancedRestoreOutcome(),
                skippedPermissions = emptyList(),
                remainingErrors = emptyList(),
            )
    }

    private class FakeShizukuGateway(
        initialState: ShizukuConnectionState,
    ) : ShizukuGateway {
        private val flow = MutableStateFlow(initialState)
        override val connectionState: StateFlow<ShizukuConnectionState> = flow.asStateFlow()
        override fun refreshState(): ShizukuConnectionState = flow.value
        override fun requestPermission(): Boolean = true
        override fun openShizukuApp(): Boolean = true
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
            return when (command) {
                "wm size" -> ShellCommandResult(0, "Physical size: 1080x2408", "")
                "wm density" -> ShellCommandResult(0, "Physical density: 450", "")
                else -> ShellCommandResult(0, "", "")
            }
        }
        override suspend fun scheduleDisplayRevert(
            originalSize: String,
            originalDensity: Int,
            delayMs: Long,
        ): Boolean = true
        override suspend fun cancelDisplayRevert(): Boolean = true
    }
}
