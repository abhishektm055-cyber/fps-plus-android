package com.frameboost.app.data.optimizer

import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.BrightnessState
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.SystemPromptType
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.GameLauncherGateway
import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.usecase.CheckPreLaunchConditionsUseCase
import com.frameboost.app.domain.usecase.LaunchGameUseCase
import com.frameboost.app.domain.usecase.OptimizeDeviceUseCase
import com.frameboost.app.domain.usecase.RecoverInterruptedSessionUseCase
import com.frameboost.app.domain.usecase.RestoreSystemStateUseCase
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM JUnit4 tests for [DefaultSessionOptimizerCoordinator] covering
 * pre-launch inspection, active session state tracking, deterministic session
 * exit restoration, guarded crash recovery, and failed-launch non-activation.
 */
class DefaultSessionOptimizerCoordinatorTest {

    @Test
    fun `initial activeSessionState is null and checkPreLaunchConditions reports device state`() =
        runTest {
            val deviceGateway = FakeDeviceConditionGateway(
                batterySaverEnabled = true,
                masterSyncEnabled = false,
                overlayPermission = true,
                postNotificationsPermission = true,
            )
            val coordinator = createCoordinator(
                scheduler = testScheduler,
                deviceConditionGateway = deviceGateway,
            )

            assertNull(coordinator.activeSessionState.value)

            val conditions = coordinator.checkPreLaunchConditions()
            assertTrue(conditions.batterySaverActive)
            assertFalse(conditions.backgroundSyncActive)
            assertEquals(
                listOf(SystemPromptType.BATTERY_SAVER_ACTIVE),
                conditions.prompts.map { it.type },
            )
            assertNull(coordinator.activeSessionState.value)
        }

    @Test
    fun `optimizeAndLaunch tracks active session on successful game launch`() = runTest {
        val profile = GameProfile(
            packageName = "com.game.arena",
            displayName = "Arena Legends",
            profile = PerformanceProfile.MAX_PERFORMANCE,
            brightnessOverride = 220,
        )
        val gameProfileRepo = FakeGameProfileRepository(profile)
        val reversibleRepo = FakeReversibleStateRepository()
        val coordinator = createCoordinator(
            scheduler = testScheduler,
            gameProfileRepository = gameProfileRepo,
            reversibleStateRepository = reversibleRepo,
            gameLauncherGateway = FakeGameLauncherGateway(shouldLaunch = true),
            clockMillis = { 99_000L },
        )

        val launchResult = coordinator.optimizeAndLaunch("com.game.arena", "Arena Legends")

        assertTrue(launchResult.gameLaunched)
        assertNull(launchResult.launchError)

        val activeSession = coordinator.activeSessionState.value
        assertNotNull(activeSession)
        assertEquals("session-coord-1", activeSession!!.sessionId)
        assertEquals("com.game.arena", activeSession.packageName)
        assertEquals("Arena Legends", activeSession.gameName)
        assertEquals(PerformanceProfile.MAX_PERFORMANCE, activeSession.profile)
        assertTrue(activeSession.keepScreenOnRequested)
        assertEquals(99_000L, activeSession.startedAtMillis)
        assertEquals(launchResult.optimizationReport, activeSession.optimizationReport)
        assertNotNull(reversibleRepo.getPendingSnapshot())
    }

    @Test
    fun `failed or throwing game launch does not activate session and restores state`() = runTest {
        val profile = GameProfile(
            packageName = "com.game.fail",
            displayName = "Fail Game",
            profile = PerformanceProfile.BALANCED,
            brightnessOverride = 195,
        )
        val reversibleRepo = FakeReversibleStateRepository()
        val settingsGateway = FakeSystemSettingsGateway(
            writeSettingsPermission = true,
            currentBrightness = BrightnessState(mode = 1, level = 120),
        )
        val dndGateway = FakeDndControllerGateway(
            policyAccess = true,
            currentFilter = 1,
        )

        val falseLaunchCoordinator = createCoordinator(
            scheduler = testScheduler,
            gameProfileRepository = FakeGameProfileRepository(profile),
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            gameLauncherGateway = FakeGameLauncherGateway(shouldLaunch = false),
        )

        val falseResult = falseLaunchCoordinator.optimizeAndLaunch("com.game.fail", "Fail Game")
        assertFalse(falseResult.gameLaunched)
        assertNull(falseLaunchCoordinator.activeSessionState.value)
        assertNull(reversibleRepo.getPendingSnapshot())
        assertEquals(listOf(BrightnessState(mode = 1, level = 120)), settingsGateway.restoredStates)
        assertEquals(listOf(1), dndGateway.restoredFilters)

        val throwingCoordinator = createCoordinator(
            scheduler = testScheduler,
            gameProfileRepository = FakeGameProfileRepository(profile),
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            gameLauncherGateway = FakeGameLauncherGateway(
                launchException = IllegalStateException("Launch intent rejected"),
            ),
        )

        val throwResult = throwingCoordinator.optimizeAndLaunch("com.game.fail", "Fail Game")
        assertFalse(throwResult.gameLaunched)
        assertEquals("Launch intent rejected", throwResult.launchError)
        assertNull(throwingCoordinator.activeSessionState.value)
        assertNull(reversibleRepo.getPendingSnapshot())
        assertEquals(2, settingsGateway.restoredStates.size)
        assertEquals(2, dndGateway.restoredFilters.size)
    }

    @Test
    fun `endSessionAndRestore restores reversible settings and clears active session`() = runTest {
        val profile = GameProfile(
            packageName = "com.game.end",
            displayName = "End Test",
            profile = PerformanceProfile.BALANCED,
            brightnessOverride = 210,
        )
        val reversibleRepo = FakeReversibleStateRepository()
        val settingsGateway = FakeSystemSettingsGateway(
            writeSettingsPermission = true,
            currentBrightness = BrightnessState(mode = 1, level = 135),
        )
        val dndGateway = FakeDndControllerGateway(
            policyAccess = true,
            currentFilter = 1,
        )
        val coordinator = createCoordinator(
            scheduler = testScheduler,
            gameProfileRepository = FakeGameProfileRepository(profile),
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            gameLauncherGateway = FakeGameLauncherGateway(shouldLaunch = true),
        )

        val launchResult = coordinator.optimizeAndLaunch("com.game.end", "End Test")
        assertTrue(launchResult.gameLaunched)
        assertNotNull(coordinator.activeSessionState.value)

        val restoreResult = coordinator.endSessionAndRestore()

        assertTrue(restoreResult.hadPendingSnapshot)
        assertTrue(restoreResult.restoredBrightness)
        assertTrue(restoreResult.restoredDnd)
        assertTrue(restoreResult.remainingErrors.isEmpty())
        assertNull(coordinator.activeSessionState.value)
        assertNull(reversibleRepo.getPendingSnapshot())
        assertEquals(listOf(BrightnessState(mode = 1, level = 135)), settingsGateway.restoredStates)
        assertEquals(listOf(1), dndGateway.restoredFilters)
    }

    @Test
    fun `recoverInterruptedSession skips recovery when an active session is already tracked`() =
        runTest {
            val profile = GameProfile(
                packageName = "com.game.live",
                displayName = "Live Game",
                profile = PerformanceProfile.BALANCED,
                brightnessOverride = 205,
            )
            val reversibleRepo = FakeReversibleStateRepository()
            val settingsGateway = FakeSystemSettingsGateway(
                writeSettingsPermission = true,
                currentBrightness = BrightnessState(mode = 1, level = 140),
            )
            val dndGateway = FakeDndControllerGateway(
                policyAccess = true,
                currentFilter = 1,
            )
            val coordinator = createCoordinator(
                scheduler = testScheduler,
                gameProfileRepository = FakeGameProfileRepository(profile),
                reversibleStateRepository = reversibleRepo,
                systemSettingsGateway = settingsGateway,
                dndControllerGateway = dndGateway,
                gameLauncherGateway = FakeGameLauncherGateway(shouldLaunch = true),
            )

            coordinator.optimizeAndLaunch("com.game.live", "Live Game")
            val trackedSession = coordinator.activeSessionState.value
            assertNotNull(trackedSession)

            val recoveryResult = coordinator.recoverInterruptedSession()

            assertFalse(recoveryResult.hadPendingSnapshot)
            assertFalse(recoveryResult.restoredBrightness)
            assertFalse(recoveryResult.restoredDnd)
            assertEquals(trackedSession, coordinator.activeSessionState.value)
            assertNotNull(reversibleRepo.getPendingSnapshot())
            assertTrue(settingsGateway.restoredStates.isEmpty())
            assertTrue(dndGateway.restoredFilters.isEmpty())
        }

    @Test
    fun `recoverInterruptedSession restores pending snapshot when no active session is tracked`() =
        runTest {
            val interruptedSnapshot = ReversibleStateSnapshot(
                sessionId = "crashed-1",
                packageName = "com.game.crashed",
                capturedAtMillis = 4_000L,
                restorePending = true,
                originalBrightnessMode = 1,
                originalBrightness = 115,
                brightnessModified = true,
                originalDndFilter = 2,
                dndModified = true,
            )
            val reversibleRepo = FakeReversibleStateRepository(initialSnapshot = interruptedSnapshot)
            val settingsGateway = FakeSystemSettingsGateway(writeSettingsPermission = true)
            val dndGateway = FakeDndControllerGateway(policyAccess = true)
            val coordinator = createCoordinator(
                scheduler = testScheduler,
                reversibleStateRepository = reversibleRepo,
                systemSettingsGateway = settingsGateway,
                dndControllerGateway = dndGateway,
            )

            assertNull(coordinator.activeSessionState.value)

            val recoveryResult = coordinator.recoverInterruptedSession()

            assertTrue(recoveryResult.hadPendingSnapshot)
            assertTrue(recoveryResult.restoredBrightness)
            assertTrue(recoveryResult.restoredDnd)
            assertNull(coordinator.activeSessionState.value)
            assertNull(reversibleRepo.getPendingSnapshot())
            assertEquals(listOf(BrightnessState(mode = 1, level = 115)), settingsGateway.restoredStates)
            assertEquals(listOf(2), dndGateway.restoredFilters)
        }

    private fun createCoordinator(
        scheduler: TestCoroutineScheduler,
        gameProfileRepository: GameProfileRepository = FakeGameProfileRepository(),
        settingsRepository: SettingsRepository = FakeSettingsRepository(),
        reversibleStateRepository: ReversibleStateRepository = FakeReversibleStateRepository(),
        memoryOptimizerGateway: MemoryOptimizerGateway = FakeMemoryOptimizerGateway(),
        storageInspectorGateway: StorageInspectorGateway = FakeStorageInspectorGateway(),
        systemSettingsGateway: SystemSettingsGateway = FakeSystemSettingsGateway(),
        dndControllerGateway: DndControllerGateway = FakeDndControllerGateway(),
        deviceConditionGateway: DeviceConditionGateway = FakeDeviceConditionGateway(),
        gameLauncherGateway: GameLauncherGateway = FakeGameLauncherGateway(),
        clockMillis: () -> Long = { 50_000L },
    ): DefaultSessionOptimizerCoordinator {
        val dispatchers = TestDispatcherProvider(StandardTestDispatcher(scheduler))
        val checkPreLaunchConditionsUseCase = CheckPreLaunchConditionsUseCase(
            storageInspectorGateway = storageInspectorGateway,
            deviceConditionGateway = deviceConditionGateway,
            systemSettingsGateway = systemSettingsGateway,
            dndControllerGateway = dndControllerGateway,
            dispatcherProvider = dispatchers,
        )
        val optimizeDeviceUseCase = OptimizeDeviceUseCase(
            gameProfileRepository = gameProfileRepository,
            settingsRepository = settingsRepository,
            reversibleStateRepository = reversibleStateRepository,
            memoryOptimizerGateway = memoryOptimizerGateway,
            storageInspectorGateway = storageInspectorGateway,
            systemSettingsGateway = systemSettingsGateway,
            dndControllerGateway = dndControllerGateway,
            deviceConditionGateway = deviceConditionGateway,
            dispatcherProvider = dispatchers,
            clockMillis = clockMillis,
            sessionIdGenerator = { "session-coord-1" },
            postTrimSettleDelayMs = 0L,
            settleDelay = {},
        )
        val restoreSystemStateUseCase = RestoreSystemStateUseCase(
            reversibleStateRepository = reversibleStateRepository,
            systemSettingsGateway = systemSettingsGateway,
            dndControllerGateway = dndControllerGateway,
            advancedStateRestorer = NoOpAdvancedStateRestorer(),
            dispatcherProvider = dispatchers,
        )
        val recoverInterruptedSessionUseCase = RecoverInterruptedSessionUseCase(
            restoreSystemStateUseCase = restoreSystemStateUseCase,
        )
        val launchGameUseCase = LaunchGameUseCase(
            optimizeDeviceUseCase = optimizeDeviceUseCase,
            restoreSystemStateUseCase = restoreSystemStateUseCase,
            gameLauncherGateway = gameLauncherGateway,
            gameProfileRepository = gameProfileRepository,
            dispatcherProvider = dispatchers,
            clockMillis = clockMillis,
        )

        return DefaultSessionOptimizerCoordinator(
            checkPreLaunchConditionsUseCase = checkPreLaunchConditionsUseCase,
            launchGameUseCase = launchGameUseCase,
            restoreSystemStateUseCase = restoreSystemStateUseCase,
            recoverInterruptedSessionUseCase = recoverInterruptedSessionUseCase,
            clockMillis = clockMillis,
        )
    }

    private class FakeGameProfileRepository(
        vararg initialProfiles: GameProfile,
    ) : GameProfileRepository {
        private val profiles = MutableStateFlow(initialProfiles.associateBy { it.packageName })

        override fun observeAllProfiles(): Flow<List<GameProfile>> =
            profiles.map { it.values.toList() }

        override fun observeProfile(packageName: String): Flow<GameProfile?> =
            profiles.map { it[packageName] }

        override suspend fun getProfile(packageName: String): GameProfile? =
            profiles.value[packageName]

        override suspend fun upsertProfile(profile: GameProfile) {
            profiles.value = profiles.value + (profile.packageName to profile)
        }

        override suspend fun upsertProfiles(profiles: List<GameProfile>) {
            val map = this.profiles.value.toMutableMap()
            profiles.forEach { map[it.packageName] = it }
            this.profiles.value = map
        }

        override suspend fun updateProfilePreset(
            packageName: String,
            profile: PerformanceProfile,
            updatedAtMillis: Long,
        ) {
            val existing = profiles.value[packageName] ?: return
            profiles.value = profiles.value + (
                packageName to existing.copy(profile = profile, updatedAtMillis = updatedAtMillis)
            )
        }

        override suspend fun markPlayed(packageName: String, timestampMillis: Long) {
            val existing = profiles.value[packageName] ?: return
            profiles.value = profiles.value + (
                packageName to existing.copy(lastPlayedAtMillis = timestampMillis)
            )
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
    }

    private class FakeReversibleStateRepository(
        initialSnapshot: ReversibleStateSnapshot? = null,
    ) : ReversibleStateRepository {
        private val state = MutableStateFlow(initialSnapshot)

        override fun observeSnapshot(): Flow<ReversibleStateSnapshot?> = state.asStateFlow()

        override suspend fun getPendingSnapshot(): ReversibleStateSnapshot? =
            state.value?.takeIf { it.restorePending }

        override suspend fun saveSnapshot(snapshot: ReversibleStateSnapshot) {
            state.value = snapshot
        }

        override suspend fun updateSnapshot(
            transform: (ReversibleStateSnapshot) -> ReversibleStateSnapshot,
        ) {
            val current = state.value ?: return
            state.value = transform(current)
        }

        override suspend fun markRestored() {
            val current = state.value ?: return
            state.value = current.copy(
                restorePending = false,
                brightnessModified = false,
                dndModified = false,
                animationScalesModified = false,
                displayModified = false,
                gameModeModified = false,
            )
        }
    }

    private class FakeMemoryOptimizerGateway : MemoryOptimizerGateway {
        override suspend fun getAvailableRamMb(): Int = 2048
        override suspend fun getTotalRamMb(): Int = 8192
        override suspend fun killEligibleBackgroundProcesses(excludePackages: Set<String>): Int = 2
    }

    private class FakeStorageInspectorGateway : StorageInspectorGateway {
        override suspend fun clearOwnCache(): Long = 64L
        override suspend fun getStorageHealth(): StorageHealth =
            StorageHealth.fromBytes(100_000L, 60_000L)
    }

    private class FakeSystemSettingsGateway(
        private val writeSettingsPermission: Boolean = true,
        private val currentBrightness: BrightnessState? = BrightnessState(mode = 1, level = 150),
    ) : SystemSettingsGateway {
        val restoredStates = mutableListOf<BrightnessState>()

        override fun hasWriteSettingsPermission(): Boolean = writeSettingsPermission
        override suspend fun getCurrentBrightness(): BrightnessState? = currentBrightness
        override suspend fun applyBrightness(level: Int): Boolean = true
        override suspend fun restoreBrightness(state: BrightnessState): Boolean {
            restoredStates += state
            return true
        }
    }

    private class FakeDndControllerGateway(
        private val policyAccess: Boolean = true,
        private val currentFilter: Int? = 1,
    ) : DndControllerGateway {
        val restoredFilters = mutableListOf<Int>()

        override fun hasPolicyAccess(): Boolean = policyAccess
        override suspend fun getCurrentInterruptionFilter(): Int? = currentFilter
        override suspend fun enableGamingDnd(): Boolean = true
        override suspend fun restoreInterruptionFilter(filter: Int): Boolean {
            restoredFilters += filter
            return true
        }
    }

    private class FakeDeviceConditionGateway(
        private val batterySaverEnabled: Boolean = false,
        private val masterSyncEnabled: Boolean = false,
        private val overlayPermission: Boolean = true,
        private val postNotificationsPermission: Boolean = true,
    ) : DeviceConditionGateway {
        override fun isBatterySaverEnabled(): Boolean = batterySaverEnabled
        override fun isMasterSyncEnabled(): Boolean = masterSyncEnabled
        override fun hasOverlayPermission(): Boolean = overlayPermission
        override fun hasPostNotificationsPermission(): Boolean = postNotificationsPermission
    }

    private class FakeGameLauncherGateway(
        private val shouldLaunch: Boolean = true,
        private val launchException: Throwable? = null,
    ) : GameLauncherGateway {
        override suspend fun launchGame(packageName: String): Boolean {
            launchException?.let { throw it }
            return shouldLaunch
        }
    }

    private class TestDispatcherProvider(
        private val dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val main: CoroutineDispatcher get() = dispatcher
        override val io: CoroutineDispatcher get() = dispatcher
        override val default: CoroutineDispatcher get() = dispatcher
    }
}
