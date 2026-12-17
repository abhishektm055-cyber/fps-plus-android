package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.AdvancedRestoreOutcome
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.BrightnessState
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.optimizer.AdvancedStateRestorer
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.GameLauncherGateway
import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.repository.SettingsRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM JUnit4 tests for [RestoreSystemStateUseCase], [RecoverInterruptedSessionUseCase],
 * and [LaunchGameUseCase] rollback behavior.
 */
class RestoreSystemStateUseCaseTest {

    @Test
    fun `restores brightness DND and delegates to advanced restorer before marking restored`() = runTest {
        val pendingSnapshot = ReversibleStateSnapshot(
            sessionId = "session-restore-1",
            packageName = "com.game.test",
            capturedAtMillis = 1_000L,
            restorePending = true,
            originalBrightnessMode = 1,
            originalBrightness = 144,
            brightnessModified = true,
            originalDndFilter = 1,
            dndModified = true,
            originalWindowAnimationScale = 1.0f,
            animationScalesModified = true,
        )
        val reversibleRepo = FakeReversibleStateRepository(pendingSnapshot)
        val settingsGateway = FakeSystemSettingsGateway(writeSettingsPermission = true)
        val dndGateway = FakeDndControllerGateway(policyAccess = true)
        val advancedRestorer = FakeAdvancedStateRestorer(
            outcome = AdvancedRestoreOutcome(
                animationScalesRestored = true,
                displayRestored = false,
                gameModeRestored = false,
            ),
        )

        val useCase = createRestoreUseCase(
            scheduler = testScheduler,
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            advancedStateRestorer = advancedRestorer,
        )

        val result = useCase()

        assertTrue(result.hadPendingSnapshot)
        assertTrue(result.restoredBrightness)
        assertTrue(result.restoredDnd)
        assertTrue(result.advancedOutcome.animationScalesRestored)
        assertTrue(result.skippedPermissions.isEmpty())
        assertTrue(result.remainingErrors.isEmpty())

        assertEquals(listOf(BrightnessState(mode = 1, level = 144)), settingsGateway.restoredStates)
        assertEquals(listOf(1), dndGateway.restoredFilters)
        assertEquals(listOf(pendingSnapshot), advancedRestorer.receivedSnapshots)
        assertEquals(1, reversibleRepo.markRestoredCalls)
        assertNull(reversibleRepo.getPendingSnapshot())
    }

    @Test
    fun `returns no-op result when no pending snapshot exists`() = runTest {
        val reversibleRepo = FakeReversibleStateRepository(initialSnapshot = null)
        val settingsGateway = FakeSystemSettingsGateway(writeSettingsPermission = true)
        val dndGateway = FakeDndControllerGateway(policyAccess = true)
        val advancedRestorer = FakeAdvancedStateRestorer()

        val useCase = createRestoreUseCase(
            scheduler = testScheduler,
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            advancedStateRestorer = advancedRestorer,
        )

        val result = useCase()

        assertFalse(result.hadPendingSnapshot)
        assertFalse(result.restoredBrightness)
        assertFalse(result.restoredDnd)
        assertEquals(AdvancedRestoreOutcome(), result.advancedOutcome)
        assertTrue(result.skippedPermissions.isEmpty())
        assertTrue(result.remainingErrors.isEmpty())
        assertTrue(settingsGateway.restoredStates.isEmpty())
        assertTrue(dndGateway.restoredFilters.isEmpty())
        assertTrue(advancedRestorer.receivedSnapshots.isEmpty())
        assertEquals(0, reversibleRepo.markRestoredCalls)
    }

    @Test
    fun `skips brightness or DND gracefully when permission was revoked before restore`() = runTest {
        val pendingSnapshot = ReversibleStateSnapshot(
            sessionId = "session-revoked-1",
            packageName = "com.game.test",
            capturedAtMillis = 2_000L,
            restorePending = true,
            originalBrightnessMode = 0,
            originalBrightness = 200,
            brightnessModified = true,
            originalDndFilter = 1,
            dndModified = true,
        )
        val reversibleRepo = FakeReversibleStateRepository(pendingSnapshot)
        val settingsGateway = FakeSystemSettingsGateway(writeSettingsPermission = false)
        val dndGateway = FakeDndControllerGateway(policyAccess = false)
        val advancedRestorer = FakeAdvancedStateRestorer(
            outcome = AdvancedRestoreOutcome(errors = listOf("Shizuku disconnected")),
        )

        val useCase = createRestoreUseCase(
            scheduler = testScheduler,
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            advancedStateRestorer = advancedRestorer,
        )

        val result = useCase()

        assertTrue(result.hadPendingSnapshot)
        assertFalse(result.restoredBrightness)
        assertFalse(result.restoredDnd)
        assertEquals(
            listOf(
                RequiredPermission.WRITE_SETTINGS_BRIGHTNESS,
                RequiredPermission.NOTIFICATION_POLICY_DND,
            ),
            result.skippedPermissions,
        )
        assertEquals(listOf("Shizuku disconnected"), result.remainingErrors)
        assertTrue(settingsGateway.restoredStates.isEmpty())
        assertTrue(dndGateway.restoredFilters.isEmpty())
        assertEquals(1, reversibleRepo.markRestoredCalls)
        assertNull(reversibleRepo.getPendingSnapshot())
    }

    @Test
    fun `records errors and still marks restored when restore calls fail or throw`() = runTest {
        val pendingSnapshot = ReversibleStateSnapshot(
            sessionId = "session-error-1",
            packageName = "com.game.test",
            capturedAtMillis = 2_500L,
            restorePending = true,
            originalBrightnessMode = 1,
            originalBrightness = 150,
            brightnessModified = true,
            originalDndFilter = 1,
            dndModified = true,
        )
        val reversibleRepo = FakeReversibleStateRepository(pendingSnapshot)
        val settingsGateway = FakeSystemSettingsGateway(
            writeSettingsPermission = true,
            restoreResult = false,
        )
        val dndGateway = FakeDndControllerGateway(
            policyAccess = true,
            restoreException = SecurityException("Policy change blocked"),
        )
        val advancedRestorer = FakeAdvancedStateRestorer()

        val useCase = createRestoreUseCase(
            scheduler = testScheduler,
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            advancedStateRestorer = advancedRestorer,
        )

        val result = useCase()

        assertTrue(result.hadPendingSnapshot)
        assertFalse(result.restoredBrightness)
        assertFalse(result.restoredDnd)
        assertEquals(2, result.remainingErrors.size)
        assertTrue(result.remainingErrors[0].contains("system brightness"))
        assertTrue(result.remainingErrors[1].contains("Policy change blocked"))
        assertEquals(1, reversibleRepo.markRestoredCalls)
        assertNull(reversibleRepo.getPendingSnapshot())
    }

    @Test
    fun `recover interrupted session delegates cleanly to RestoreSystemStateUseCase`() = runTest {
        val crashedSnapshot = ReversibleStateSnapshot(
            sessionId = "crashed-session",
            packageName = "com.game.crashed",
            capturedAtMillis = 3_000L,
            restorePending = true,
            originalBrightnessMode = 1,
            originalBrightness = 120,
            brightnessModified = true,
            originalDndFilter = 2,
            dndModified = true,
        )
        val reversibleRepo = FakeReversibleStateRepository(crashedSnapshot)
        val settingsGateway = FakeSystemSettingsGateway(writeSettingsPermission = true)
        val dndGateway = FakeDndControllerGateway(policyAccess = true)
        val advancedRestorer = FakeAdvancedStateRestorer()

        val restoreUseCase = createRestoreUseCase(
            scheduler = testScheduler,
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            advancedStateRestorer = advancedRestorer,
        )
        val recoverUseCase = RecoverInterruptedSessionUseCase(restoreUseCase)

        val result = recoverUseCase()

        assertTrue(result.hadPendingSnapshot)
        assertTrue(result.restoredBrightness)
        assertTrue(result.restoredDnd)
        assertEquals(listOf(BrightnessState(mode = 1, level = 120)), settingsGateway.restoredStates)
        assertEquals(listOf(2), dndGateway.restoredFilters)
        assertNull(reversibleRepo.getPendingSnapshot())
    }

    @Test
    fun `launch game marks played on success and restores immediately when launch fails`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)
        val profile = GameProfile(
            packageName = "com.game.arena",
            displayName = "Arena",
            profile = PerformanceProfile.BALANCED,
            brightnessOverride = 215,
        )
        val profileRepo = FakeGameProfileRepository(profile)
        val reversibleRepo = FakeReversibleStateRepository(initialSnapshot = null)
        val settingsGateway = FakeSystemSettingsGateway(
            writeSettingsPermission = true,
            currentBrightness = BrightnessState(mode = 1, level = 130),
        )
        val dndGateway = FakeDndControllerGateway(
            policyAccess = true,
            currentFilter = 1,
        )

        val optimizeUseCase = OptimizeDeviceUseCase(
            gameProfileRepository = profileRepo,
            settingsRepository = FakeSettingsRepository(),
            reversibleStateRepository = reversibleRepo,
            memoryOptimizerGateway = FakeMemoryOptimizerGateway(),
            storageInspectorGateway = FakeStorageInspectorGateway(),
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            deviceConditionGateway = FakeDeviceConditionGateway(),
            dispatcherProvider = dispatchers,
            clockMillis = { 5_000L },
            sessionIdGenerator = { "launch-session-1" },
            postTrimSettleDelayMs = 0L,
            settleDelay = {},
        )
        val restoreUseCase = RestoreSystemStateUseCase(
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            advancedStateRestorer = FakeAdvancedStateRestorer(),
            dispatcherProvider = dispatchers,
        )

        val failingLaunchUseCase = LaunchGameUseCase(
            optimizeDeviceUseCase = optimizeUseCase,
            restoreSystemStateUseCase = restoreUseCase,
            gameLauncherGateway = FakeGameLauncherGateway(shouldLaunch = false),
            gameProfileRepository = profileRepo,
            dispatcherProvider = dispatchers,
            clockMillis = { 9_000L },
        )

        val failedResult = failingLaunchUseCase("com.game.arena", "Arena")

        assertFalse(failedResult.gameLaunched)
        assertTrue(failedResult.launchError!!.contains("Arena"))
        assertEquals(listOf(BrightnessState(mode = 1, level = 130)), settingsGateway.restoredStates)
        assertEquals(listOf(1), dndGateway.restoredFilters)
        assertNull(reversibleRepo.getPendingSnapshot())
        assertNull(profileRepo.getProfile("com.game.arena")?.lastPlayedAtMillis)

        val throwingLaunchUseCase = LaunchGameUseCase(
            optimizeDeviceUseCase = optimizeUseCase,
            restoreSystemStateUseCase = restoreUseCase,
            gameLauncherGateway = FakeGameLauncherGateway(
                launchException = IllegalStateException("Activity missing"),
            ),
            gameProfileRepository = profileRepo,
            dispatcherProvider = dispatchers,
            clockMillis = { 9_500L },
        )

        val threwResult = throwingLaunchUseCase("com.game.arena", "Arena")

        assertFalse(threwResult.gameLaunched)
        assertEquals("Activity missing", threwResult.launchError)
        assertEquals(2, settingsGateway.restoredStates.size)
        assertEquals(2, dndGateway.restoredFilters.size)
        assertNull(reversibleRepo.getPendingSnapshot())
        assertNull(profileRepo.getProfile("com.game.arena")?.lastPlayedAtMillis)

        val succeedingLaunchUseCase = LaunchGameUseCase(
            optimizeDeviceUseCase = optimizeUseCase,
            restoreSystemStateUseCase = restoreUseCase,
            gameLauncherGateway = FakeGameLauncherGateway(shouldLaunch = true),
            gameProfileRepository = profileRepo,
            dispatcherProvider = dispatchers,
            clockMillis = { 10_000L },
        )

        val successResult = succeedingLaunchUseCase("com.game.arena", "Arena")

        assertTrue(successResult.gameLaunched)
        assertNull(successResult.launchError)
        assertEquals(2, settingsGateway.restoredStates.size)
        assertEquals(2, dndGateway.restoredFilters.size)
        assertEquals(10_000L, profileRepo.getProfile("com.game.arena")?.lastPlayedAtMillis)
        assertEquals("launch-session-1", reversibleRepo.getPendingSnapshot()?.sessionId)
    }

    private fun createRestoreUseCase(
        scheduler: TestCoroutineScheduler,
        reversibleStateRepository: ReversibleStateRepository,
        systemSettingsGateway: SystemSettingsGateway,
        dndControllerGateway: DndControllerGateway,
        advancedStateRestorer: AdvancedStateRestorer,
    ): RestoreSystemStateUseCase = RestoreSystemStateUseCase(
        reversibleStateRepository = reversibleStateRepository,
        systemSettingsGateway = systemSettingsGateway,
        dndControllerGateway = dndControllerGateway,
        advancedStateRestorer = advancedStateRestorer,
        dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(scheduler)),
    )

    private class FakeReversibleStateRepository(
        initialSnapshot: ReversibleStateSnapshot?,
    ) : ReversibleStateRepository {
        private val state = MutableStateFlow(initialSnapshot)
        var markRestoredCalls: Int = 0
            private set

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
            markRestoredCalls++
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

    private class FakeSystemSettingsGateway(
        private val writeSettingsPermission: Boolean,
        private val currentBrightness: BrightnessState? = BrightnessState(mode = 1, level = 150),
        private val restoreResult: Boolean = true,
    ) : SystemSettingsGateway {
        val restoredStates = mutableListOf<BrightnessState>()

        override fun hasWriteSettingsPermission(): Boolean = writeSettingsPermission
        override suspend fun getCurrentBrightness(): BrightnessState? = currentBrightness
        override suspend fun applyBrightness(level: Int): Boolean = true
        override suspend fun restoreBrightness(state: BrightnessState): Boolean {
            restoredStates += state
            return restoreResult
        }
    }

    private class FakeDndControllerGateway(
        private val policyAccess: Boolean,
        private val currentFilter: Int? = 1,
        private val restoreException: Throwable? = null,
    ) : DndControllerGateway {
        val restoredFilters = mutableListOf<Int>()

        override fun hasPolicyAccess(): Boolean = policyAccess
        override suspend fun getCurrentInterruptionFilter(): Int? = currentFilter
        override suspend fun enableGamingDnd(): Boolean = true
        override suspend fun restoreInterruptionFilter(filter: Int): Boolean {
            restoreException?.let { throw it }
            restoredFilters += filter
            return true
        }
    }

    private class FakeAdvancedStateRestorer(
        private val outcome: AdvancedRestoreOutcome = AdvancedRestoreOutcome(),
    ) : AdvancedStateRestorer {
        val receivedSnapshots = mutableListOf<ReversibleStateSnapshot>()

        override suspend fun restoreFromSnapshot(
            snapshot: ReversibleStateSnapshot,
        ): AdvancedRestoreOutcome {
            receivedSnapshots += snapshot
            return outcome
        }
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

    private class FakeGameProfileRepository(
        vararg initialProfiles: GameProfile,
    ) : GameProfileRepository {
        private val profiles = MutableStateFlow(initialProfiles.associateBy { it.packageName })

        override fun observeAllProfiles(): Flow<List<GameProfile>> = profiles.map { it.values.toList() }
        override fun observeProfile(packageName: String): Flow<GameProfile?> = profiles.map { it[packageName] }
        override suspend fun getProfile(packageName: String): GameProfile? = profiles.value[packageName]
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
    }

    private class FakeMemoryOptimizerGateway : MemoryOptimizerGateway {
        override suspend fun getAvailableRamMb(): Int = 2048
        override suspend fun getTotalRamMb(): Int = 8192
        override suspend fun killEligibleBackgroundProcesses(excludePackages: Set<String>): Int = 0
    }

    private class FakeStorageInspectorGateway : StorageInspectorGateway {
        override suspend fun clearOwnCache(): Long = 64L
        override suspend fun getStorageHealth(): StorageHealth = StorageHealth.fromBytes(100_000L, 50_000L)
    }

    private class FakeDeviceConditionGateway : DeviceConditionGateway {
        override fun isBatterySaverEnabled(): Boolean = false
        override fun isMasterSyncEnabled(): Boolean = false
        override fun hasOverlayPermission(): Boolean = true
        override fun hasPostNotificationsPermission(): Boolean = true
    }

    private class TestDispatcherProvider(
        private val dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val main: CoroutineDispatcher get() = dispatcher
        override val io: CoroutineDispatcher get() = dispatcher
        override val default: CoroutineDispatcher get() = dispatcher
    }
}
