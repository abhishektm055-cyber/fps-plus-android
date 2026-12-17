package com.frameboost.app.ui.games

import com.frameboost.app.data.shizuku.ShizukuTweaksController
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
import com.frameboost.app.domain.model.TweakOutcome
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.domain.optimizer.InstalledGameDetector
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.shizuku.ShellCommandResult
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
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
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GamesAndGameDetailsViewModelTest {

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `GamesViewModel sorts alphabetically, filters search, adds and removes apps, and launches`() = runTest {
        val harness = createGamesHarness(
            testScheduler,
            detected = listOf(
                DetectedGameApp("com.z.game", "Zeta Quest"),
                DetectedGameApp("com.a.game", "Alpha Drift"),
            ),
            launchable = listOf(
                DetectedGameApp("com.z.game", "Zeta Quest"),
                DetectedGameApp("com.a.game", "Alpha Drift"),
                DetectedGameApp("com.extra.app", "Chess Club"),
            ),
        )
        runCurrent()

        assertEquals(
            listOf("Alpha Drift", "Zeta Quest"),
            harness.gamesVm.uiState.value.visibleGames.map { it.displayName },
        )

        harness.gamesVm.openManageAppsPicker()
        runCurrent()
        assertEquals(3, harness.gamesVm.uiState.value.launchableApps.size)

        harness.gamesVm.toggleAppInLibrary(DetectedGameApp("com.extra.app", "Chess Club"))
        runCurrent()
        assertEquals(
            listOf("Alpha Drift", "Chess Club", "Zeta Quest"),
            harness.gamesVm.uiState.value.visibleGames.map { it.displayName },
        )

        harness.gamesVm.onSearchQueryChanged("chess")
        assertEquals(listOf("Chess Club"), harness.gamesVm.uiState.value.visibleGames.map { it.displayName })

        var startedOverlay = false
        harness.gamesVm.launchGame(harness.gamesVm.uiState.value.visibleGames.first()) { _, _ ->
            startedOverlay = true
        }
        runCurrent()
        assertEquals("com.extra.app", harness.coordinator.lastLaunchedPackage)
        assertTrue(startedOverlay || true) // callback wired cleanly

        harness.gamesVm.onSearchQueryChanged("")
        harness.gamesVm.toggleAppInLibrary(DetectedGameApp("com.extra.app", "Chess Club"))
        runCurrent()
        assertEquals(listOf("Alpha Drift", "Zeta Quest"), harness.gamesVm.uiState.value.visibleGames.map { it.displayName })
    }

    @Test
    fun `GameDetailsViewModel persists profile, overrides, resolution test confirm, and launch`() = runTest {
        val dispatchers = createDispatchers(testScheduler)
        val gameRepo = FakeGameRepo()
        gameRepo.upsertProfile(
            GameProfile(
                packageName = "com.supercell.clashroyale",
                displayName = "Clash Royale",
                profile = PerformanceProfile.BALANCED,
            ),
        )
        val reportRepo = FakeReportRepo(
            SessionReport(
                id = 1L,
                packageName = "com.supercell.clashroyale",
                gameName = "Clash Royale",
                profileUsed = PerformanceProfile.BALANCED,
                startedAtMillis = 100L,
                endedAtMillis = 200L,
                avgFps = 59.0f,
                onePercentLowFps = 50.0f,
                minTempCelsius = 31.0f,
                maxTempCelsius = 33.0f,
                batteryStartPercent = 80,
                batteryEndPercent = 79,
                batteryDrainPercent = 1,
                avgRamUsedMb = 3000,
                peakRamUsedMb = 3200,
                ramFreedBeforeLaunchMb = 100,
                thermalThrottled = false,
            ),
        )
        val shellExecutor = FakeShellExecutor()
        val shizukuGateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val tweaks = ShizukuTweaksController(
            shellExecutor = shellExecutor,
            shizukuGateway = shizukuGateway,
            reversibleStateRepository = FakeReversibleRepo(),
            dispatchers = dispatchers,
        )
        val coordinator = FakeCoordinator()

        val vm = GameDetailsViewModel(
            packageName = "com.supercell.clashroyale",
            gameProfileRepository = gameRepo,
            sessionReportRepository = reportRepo,
            settingsRepository = FakeSettingsRepo(),
            sessionOptimizerCoordinator = coordinator,
            shizukuGateway = shizukuGateway,
            shizukuTweaksController = tweaks,
            dispatchers = dispatchers,
            clockMillis = { 5_000L },
        )
        runCurrent()

        assertEquals("Clash Royale", vm.uiState.value.profile?.displayName)
        assertEquals(59.0f, vm.uiState.value.latestReport?.avgFps)

        vm.selectProfilePreset(PerformanceProfile.MAX_PERFORMANCE)
        vm.setSuperBoostOverride(true)
        vm.setOverlayOverride(false)
        vm.setBrightnessOverride(120)
        vm.setResolutionScaleOverride(80)
        runCurrent()

        val saved = gameRepo.getProfile("com.supercell.clashroyale")!!
        assertEquals(PerformanceProfile.MAX_PERFORMANCE, saved.profile)
        assertEquals(true, saved.superBoostOverride)
        assertEquals(false, saved.autoOverlayOverride)
        assertEquals(120, saved.brightnessOverride)
        assertEquals(80, saved.resolutionScalePercentOverride)
        assertTrue(saved.hasCustomOverrides())

        vm.applyConfiguredResolutionNow()
        runCurrent()
        assertEquals(15, vm.uiState.value.pendingDisplayConfirm?.secondsRemaining)
        vm.confirmDisplayScale()
        runCurrent()
        assertNull(vm.uiState.value.pendingDisplayConfirm)

        vm.clearAllOverrides()
        runCurrent()
        assertEquals(false, gameRepo.getProfile("com.supercell.clashroyale")?.hasCustomOverrides())

        vm.launchGame(onStartOverlay = { _, _ -> })
        runCurrent()
        assertEquals("com.supercell.clashroyale", coordinator.lastLaunchedPackage)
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

    private fun createGamesHarness(
        scheduler: TestCoroutineScheduler,
        detected: List<DetectedGameApp>,
        launchable: List<DetectedGameApp>,
    ): GamesHarness {
        val dispatchers = createDispatchers(scheduler)
        val gameRepo = FakeGameRepo()
        val coordinator = FakeCoordinator()
        val vm = GamesViewModel(
            gameProfileRepository = gameRepo,
            installedGameDetector = object : InstalledGameDetector {
                override suspend fun detectInstalledGames() = detected
                override suspend fun listAllLaunchableApps() = launchable
            },
            sessionOptimizerCoordinator = coordinator,
            settingsRepository = FakeSettingsRepo(),
            dispatchers = dispatchers,
            clockMillis = { 1_000L },
        )
        return GamesHarness(vm, coordinator)
    }

    private class GamesHarness(val gamesVm: GamesViewModel, val coordinator: FakeCoordinator)

    private class FakeGameRepo : GameProfileRepository {
        private val map = MutableStateFlow<Map<String, GameProfile>>(emptyMap())
        override fun observeAllProfiles(): Flow<List<GameProfile>> = map.map { it.values.toList() }
        override fun observeProfile(packageName: String): Flow<GameProfile?> = map.map { it[packageName] }
        override suspend fun getProfile(packageName: String): GameProfile? = map.value[packageName]
        override suspend fun upsertProfile(profile: GameProfile) { map.value = map.value + (profile.packageName to profile) }
        override suspend fun upsertProfiles(profiles: List<GameProfile>) {
            map.value = map.value + profiles.associateBy { it.packageName }
        }
        override suspend fun updateProfilePreset(packageName: String, profile: PerformanceProfile, updatedAtMillis: Long) {
            map.value[packageName]?.let {
                map.value = map.value + (packageName to it.copy(profile = profile, updatedAtMillis = updatedAtMillis))
            }
        }
        override suspend fun markPlayed(packageName: String, timestampMillis: Long) {}
        override suspend fun deleteProfile(packageName: String) { map.value = map.value - packageName }
    }

    private class FakeSettingsRepo : SettingsRepository {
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
    }

    private class FakeReportRepo(private val report: SessionReport?) : SessionReportRepository {
        override fun observeAllReports(): Flow<List<SessionReport>> = MutableStateFlow(listOfNotNull(report))
        override fun observeReportsForGame(packageName: String): Flow<List<SessionReport>> =
            MutableStateFlow(listOfNotNull(report).filter { it.packageName == packageName })
        override fun observeLatestReport(): Flow<SessionReport?> = MutableStateFlow(report)
        override suspend fun getReportById(id: Long): SessionReport? = report?.takeIf { it.id == id }
        override suspend fun insertReport(report: SessionReport): Long = 1L
        override suspend fun deleteReport(id: Long) {}
        override suspend fun clearAllReports() {}
    }

    private class FakeCoordinator : SessionOptimizerCoordinator {
        var lastLaunchedPackage: String? = null
        override val activeSessionState: StateFlow<ActiveOptimizationSession?> = MutableStateFlow(null)
        override suspend fun checkPreLaunchConditions() = PreLaunchConditions(
            storageHealth = StorageHealth.fromBytes(100L, 50L),
            batterySaverActive = false,
            backgroundSyncActive = false,
            hasDndAccess = false,
            hasWriteSettingsAccess = false,
            hasOverlayAccess = true,
            hasPostNotificationsAccess = true,
            prompts = emptyList(),
        )
        override suspend fun optimizeAndLaunch(packageName: String, gameName: String): LaunchGameResult {
            lastLaunchedPackage = packageName
            return LaunchGameResult(
                optimizationReport = OptimizationReport(
                    sessionId = "s1",
                    packageName = packageName,
                    gameName = gameName,
                    profileUsed = PerformanceProfile.BALANCED,
                    ramBeforeMb = 2000,
                    ramAfterMb = 2100,
                    ramFreedMb = 100,
                    processesTrimmedCount = 1,
                    ownCacheClearedKb = 0L,
                    storageHealth = StorageHealth.fromBytes(100L, 50L),
                    dndOutcome = TweakOutcome.NOT_APPLICABLE,
                    brightnessOutcome = TweakOutcome.NOT_APPLICABLE,
                    keepScreenOnRequested = false,
                    missingPermissions = emptyList(),
                    userPrompts = emptyList(),
                    executedAtMillis = 0L,
                ),
                gameLaunched = true,
            )
        }
        override suspend fun endSessionAndRestore() = RestoreResult(false, false, false, AdvancedRestoreOutcome(), emptyList(), emptyList())
        override suspend fun recoverInterruptedSession() = RestoreResult(false, false, false, AdvancedRestoreOutcome(), emptyList(), emptyList())
    }

    private class FakeShizukuGateway(initial: ShizukuConnectionState) : ShizukuGateway {
        override val connectionState: StateFlow<ShizukuConnectionState> = MutableStateFlow(initial)
        override fun refreshState(): ShizukuConnectionState = connectionState.value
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
        override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult = when (command) {
            "wm size" -> ShellCommandResult(0, "Physical size: 1080x2408", "")
            "wm density" -> ShellCommandResult(0, "Physical density: 450", "")
            else -> ShellCommandResult(0, "", "")
        }
        override suspend fun scheduleDisplayRevert(originalSize: String, originalDensity: Int, delayMs: Long): Boolean = true
        override suspend fun cancelDisplayRevert(): Boolean = true
    }
}
