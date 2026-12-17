package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.BrightnessState
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.SystemPromptType
import com.frameboost.app.domain.model.TweakOutcome
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM JUnit4 tests for [OptimizeDeviceUseCase] verifying crash-safe snapshot
 * ordering, permission-denied handling, mutator failure rollback, honest RAM delta
 * calculation, advisory prompt emission, and profile preset differences.
 */
class OptimizeDeviceUseCaseTest {

    @Test
    fun `saves original brightness and DND snapshot before applying tweaks`() = runTest {
        val events = mutableListOf<String>()
        val reversibleRepo = FakeReversibleStateRepository(events)
        val systemGateway = FakeSystemSettingsGateway(
            events = events,
            writeSettingsPermission = true,
            currentBrightness = BrightnessState(mode = 1, level = 175),
        )
        val dndGateway = FakeDndControllerGateway(
            events = events,
            policyAccess = true,
            currentFilter = 1,
        )
        val gameProfileRepo = FakeGameProfileRepository(
            GameProfile(
                packageName = "com.game.shooter",
                displayName = "Shooter",
                profile = PerformanceProfile.BALANCED,
                brightnessOverride = 210,
            ),
        )

        val useCase = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = gameProfileRepo,
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = systemGateway,
            dndControllerGateway = dndGateway,
        )

        val report = useCase("com.game.shooter", "Shooter")

        assertEquals(TweakOutcome.APPLIED, report.dndOutcome)
        assertEquals(TweakOutcome.APPLIED, report.brightnessOutcome)
        assertTrue(report.missingPermissions.isEmpty())

        val saveIdx = events.indexOf("saveSnapshot")
        val dndMarkIdx = events.indexOf("updateSnapshot:dnd=true")
        val dndApplyIdx = events.indexOf("enableGamingDnd")
        val brightnessMarkIdx = events.indexOf("updateSnapshot:brightness=true")
        val brightnessApplyIdx = events.indexOf("applyBrightness:210")

        assertTrue(saveIdx in 0 until dndMarkIdx)
        assertTrue(dndMarkIdx < dndApplyIdx)
        assertTrue(saveIdx < brightnessMarkIdx)
        assertTrue(brightnessMarkIdx < brightnessApplyIdx)

        val saved = reversibleRepo.savedHistory.first()
        assertTrue(saved.restorePending)
        assertEquals(1, saved.originalBrightnessMode)
        assertEquals(175, saved.originalBrightness)
        assertEquals(1, saved.originalDndFilter)
        assertFalse(saved.brightnessModified)
        assertFalse(saved.dndModified)

        val latest = reversibleRepo.getPendingSnapshot()
        assertNotNull(latest)
        assertTrue(latest!!.brightnessModified)
        assertTrue(latest.dndModified)
    }

    @Test
    fun `handles DND permission denied gracefully without throwing`() = runTest {
        val dndGateway = FakeDndControllerGateway(policyAccess = false)
        val reversibleRepo = FakeReversibleStateRepository()
        val gameProfileRepo = FakeGameProfileRepository(
            GameProfile(
                packageName = "com.game.rpg",
                displayName = "RPG",
                profile = PerformanceProfile.BALANCED,
                brightnessOverride = 190,
            ),
        )

        val useCase = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = gameProfileRepo,
            reversibleStateRepository = reversibleRepo,
            dndControllerGateway = dndGateway,
        )

        val report = useCase("com.game.rpg", "RPG")

        assertEquals(TweakOutcome.SKIPPED_PERMISSION_DENIED, report.dndOutcome)
        assertEquals(TweakOutcome.APPLIED, report.brightnessOutcome)
        assertEquals(listOf(RequiredPermission.NOTIFICATION_POLICY_DND), report.missingPermissions)
        assertEquals(0, dndGateway.enableCalls)
        assertFalse(reversibleRepo.getPendingSnapshot()!!.dndModified)
        assertTrue(reversibleRepo.getPendingSnapshot()!!.brightnessModified)
    }

    @Test
    fun `handles WRITE_SETTINGS permission denied gracefully without throwing`() = runTest {
        val systemGateway = FakeSystemSettingsGateway(writeSettingsPermission = false)
        val reversibleRepo = FakeReversibleStateRepository()
        val gameProfileRepo = FakeGameProfileRepository(
            GameProfile(
                packageName = "com.game.puzzle",
                displayName = "Puzzle",
                profile = PerformanceProfile.BATTERY_SAVER,
            ),
        )

        val useCase = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = gameProfileRepo,
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = systemGateway,
        )

        val report = useCase("com.game.puzzle", "Puzzle")

        assertEquals(TweakOutcome.SKIPPED_BY_PROFILE, report.dndOutcome)
        assertEquals(TweakOutcome.SKIPPED_PERMISSION_DENIED, report.brightnessOutcome)
        assertEquals(listOf(RequiredPermission.WRITE_SETTINGS_BRIGHTNESS), report.missingPermissions)
        assertEquals(0, systemGateway.applyCalls)
        assertFalse(reversibleRepo.getPendingSnapshot()!!.brightnessModified)
    }

    @Test
    fun `handles both DND and WRITE_SETTINGS permissions denied gracefully`() = runTest {
        val dndGateway = FakeDndControllerGateway(policyAccess = false)
        val systemGateway = FakeSystemSettingsGateway(writeSettingsPermission = false)
        val reversibleRepo = FakeReversibleStateRepository()
        val gameProfileRepo = FakeGameProfileRepository(
            GameProfile(
                packageName = "com.game.moba",
                displayName = "MOBA",
                profile = PerformanceProfile.MAX_PERFORMANCE,
                brightnessOverride = 200,
            ),
        )

        val useCase = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = gameProfileRepo,
            reversibleStateRepository = reversibleRepo,
            dndControllerGateway = dndGateway,
            systemSettingsGateway = systemGateway,
        )

        val report = useCase("com.game.moba", "MOBA")

        assertEquals(TweakOutcome.SKIPPED_PERMISSION_DENIED, report.dndOutcome)
        assertEquals(TweakOutcome.SKIPPED_PERMISSION_DENIED, report.brightnessOutcome)
        assertEquals(
            listOf(
                RequiredPermission.NOTIFICATION_POLICY_DND,
                RequiredPermission.WRITE_SETTINGS_BRIGHTNESS,
            ),
            report.missingPermissions,
        )
        assertEquals(0, dndGateway.enableCalls)
        assertEquals(0, systemGateway.applyCalls)
        assertFalse(reversibleRepo.getPendingSnapshot()!!.hasAnyModifiedState())
    }

    @Test
    fun `rolls back modified flags when mutator returns false or throws`() = runTest {
        val events = mutableListOf<String>()
        val reversibleRepo = FakeReversibleStateRepository(events)
        val dndGateway = FakeDndControllerGateway(
            events = events,
            policyAccess = true,
            enableResult = false,
        )
        val systemGateway = FakeSystemSettingsGateway(
            events = events,
            writeSettingsPermission = true,
            applyException = SecurityException("Simulated write failure"),
        )
        val gameProfileRepo = FakeGameProfileRepository(
            GameProfile(
                packageName = "com.game.action",
                displayName = "Action",
                profile = PerformanceProfile.BALANCED,
                brightnessOverride = 160,
            ),
        )

        val useCase = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = gameProfileRepo,
            reversibleStateRepository = reversibleRepo,
            dndControllerGateway = dndGateway,
            systemSettingsGateway = systemGateway,
        )

        val report = useCase("com.game.action", "Action")

        assertEquals(TweakOutcome.FAILED, report.dndOutcome)
        assertEquals(TweakOutcome.FAILED, report.brightnessOutcome)

        val snapshot = reversibleRepo.getPendingSnapshot()!!
        assertFalse(snapshot.dndModified)
        assertFalse(snapshot.brightnessModified)
        assertTrue(events.contains("updateSnapshot:dnd=true"))
        assertTrue(events.contains("updateSnapshot:dnd=false"))
        assertTrue(events.contains("updateSnapshot:brightness=true"))
        assertTrue(events.contains("updateSnapshot:brightness=false"))
    }

    @Test
    fun `measures RAM before and after trimming and clamps negative deltas to zero`() = runTest {
        val memoryGatewayPositive = FakeMemoryOptimizerGateway(
            ramSequenceMb = ArrayDeque(listOf(1800, 2140)),
            trimmedCount = 4,
        )
        val settleCalls = mutableListOf<Long>()
        val maxProfileRepo = FakeGameProfileRepository(
            GameProfile(
                packageName = "com.game.fps",
                displayName = "FPS",
                profile = PerformanceProfile.MAX_PERFORMANCE,
            ),
        )

        val positiveReport = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = maxProfileRepo,
            memoryOptimizerGateway = memoryGatewayPositive,
            settleDelayRecorder = settleCalls,
        ).invoke("com.game.fps", "FPS")

        assertEquals(1800, positiveReport.ramBeforeMb)
        assertEquals(2140, positiveReport.ramAfterMb)
        assertEquals(340, positiveReport.ramFreedMb)
        assertEquals(4, positiveReport.processesTrimmedCount)
        assertEquals(listOf(setOf("com.game.fps")), memoryGatewayPositive.excludedPackagesHistory)
        assertEquals(listOf(OptimizeDeviceUseCase.DEFAULT_POST_TRIM_SETTLE_DELAY_MS), settleCalls)

        val memoryGatewayDrop = FakeMemoryOptimizerGateway(
            ramSequenceMb = ArrayDeque(listOf(2200, 2050)),
            trimmedCount = 2,
        )
        val clampedReport = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = maxProfileRepo,
            memoryOptimizerGateway = memoryGatewayDrop,
        ).invoke("com.game.fps", "FPS")

        assertEquals(2200, clampedReport.ramBeforeMb)
        assertEquals(2050, clampedReport.ramAfterMb)
        assertEquals(0, clampedReport.ramFreedMb)
        assertEquals(2, clampedReport.processesTrimmedCount)
    }

    @Test
    fun `emits Battery Saver and Master Sync prompts without silently modifying them`() = runTest {
        val deviceGateway = FakeDeviceConditionGateway(
            batterySaverEnabled = true,
            masterSyncEnabled = true,
            overlayPermission = true,
            postNotificationsPermission = true,
        )
        val storageGateway = FakeStorageInspectorGateway(
            clearedKb = 512L,
            storageHealth = StorageHealth.fromBytes(100_000L, 60_000L),
        )

        val report = createUseCase(
            scheduler = testScheduler,
            deviceConditionGateway = deviceGateway,
            storageInspectorGateway = storageGateway,
        ).invoke("com.game.unregistered", "Unregistered Game")

        assertEquals(PerformanceProfile.BALANCED, report.profileUsed)
        assertEquals(512L, report.ownCacheClearedKb)
        assertEquals(
            listOf(
                SystemPromptType.BATTERY_SAVER_ACTIVE,
                SystemPromptType.BACKGROUND_SYNC_ACTIVE,
            ),
            report.userPrompts.map { it.type },
        )
    }

    @Test
    fun `contrasts BATTERY_SAVER vs MAX_PERFORMANCE profile behavior accurately`() = runTest {
        val batteryGame = GameProfile(
            packageName = "com.game.chill",
            displayName = "Chill",
            profile = PerformanceProfile.BATTERY_SAVER,
        )
        val maxGame = GameProfile(
            packageName = "com.game.heavy",
            displayName = "Heavy",
            profile = PerformanceProfile.MAX_PERFORMANCE,
        )
        val repo = FakeGameProfileRepository(batteryGame, maxGame)

        val batteryMemory = FakeMemoryOptimizerGateway(ArrayDeque(listOf(1900)), trimmedCount = 5)
        val batteryDnd = FakeDndControllerGateway(policyAccess = true)
        val batterySettings = FakeSystemSettingsGateway(writeSettingsPermission = true)

        val batteryReport = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = repo,
            memoryOptimizerGateway = batteryMemory,
            dndControllerGateway = batteryDnd,
            systemSettingsGateway = batterySettings,
        ).invoke("com.game.chill", "Chill")

        assertEquals(PerformanceProfile.BATTERY_SAVER, batteryReport.profileUsed)
        assertEquals(TweakOutcome.SKIPPED_BY_PROFILE, batteryReport.dndOutcome)
        assertEquals(TweakOutcome.APPLIED, batteryReport.brightnessOutcome)
        assertEquals(listOf(102), batterySettings.appliedBrightnessLevels)
        assertFalse(batteryReport.keepScreenOnRequested)
        assertEquals(0, batteryMemory.killCalls)
        assertEquals(0, batteryReport.processesTrimmedCount)
        assertEquals(0, batteryReport.ramFreedMb)
        assertEquals(0, batteryDnd.enableCalls)

        val maxMemory = FakeMemoryOptimizerGateway(ArrayDeque(listOf(1500, 1780)), trimmedCount = 3)
        val maxDnd = FakeDndControllerGateway(policyAccess = true)
        val maxSettings = FakeSystemSettingsGateway(writeSettingsPermission = true)

        val maxReport = createUseCase(
            scheduler = testScheduler,
            gameProfileRepository = repo,
            memoryOptimizerGateway = maxMemory,
            dndControllerGateway = maxDnd,
            systemSettingsGateway = maxSettings,
        ).invoke("com.game.heavy", "Heavy")

        assertEquals(PerformanceProfile.MAX_PERFORMANCE, maxReport.profileUsed)
        assertEquals(TweakOutcome.APPLIED, maxReport.dndOutcome)
        assertEquals(TweakOutcome.SKIPPED_BY_PROFILE, maxReport.brightnessOutcome)
        assertTrue(maxReport.keepScreenOnRequested)
        assertEquals(1, maxDnd.enableCalls)
        assertEquals(0, maxSettings.applyCalls)
        assertEquals(1, maxMemory.killCalls)
        assertEquals(3, maxReport.processesTrimmedCount)
        assertEquals(280, maxReport.ramFreedMb)
    }

    @Test
    fun `records missing overlay and notification permissions only when auto overlay is enabled`() = runTest {
        val deviceGateway = FakeDeviceConditionGateway(
            overlayPermission = false,
            postNotificationsPermission = false,
        )
        val disabledOverlaySettings = FakeSettingsRepository(AppSettings(overlayEnabled = false))
        val enabledOverlaySettings = FakeSettingsRepository(AppSettings(overlayEnabled = true))

        val disabledReport = createUseCase(
            scheduler = testScheduler,
            settingsRepository = disabledOverlaySettings,
            deviceConditionGateway = deviceGateway,
        ).invoke("com.game.one", "Game One")
        assertTrue(disabledReport.missingPermissions.isEmpty())

        val enabledReport = createUseCase(
            scheduler = testScheduler,
            settingsRepository = enabledOverlaySettings,
            deviceConditionGateway = deviceGateway,
        ).invoke("com.game.one", "Game One")
        assertEquals(
            listOf(
                RequiredPermission.OVERLAY_SYSTEM_ALERT_WINDOW,
                RequiredPermission.POST_NOTIFICATIONS,
            ),
            enabledReport.missingPermissions,
        )
    }

    @Test
    fun `public Inject constructor runs default session id clock and settle delay cleanly`() = runTest {
        val useCase = OptimizeDeviceUseCase(
            gameProfileRepository = FakeGameProfileRepository(
                GameProfile(
                    packageName = "com.game.defaultctor",
                    displayName = "Default Ctor",
                    profile = PerformanceProfile.MAX_PERFORMANCE,
                ),
            ),
            settingsRepository = FakeSettingsRepository(),
            reversibleStateRepository = FakeReversibleStateRepository(),
            memoryOptimizerGateway = FakeMemoryOptimizerGateway(
                ramSequenceMb = ArrayDeque(listOf(1000, 1120)),
                trimmedCount = 1,
            ),
            storageInspectorGateway = FakeStorageInspectorGateway(),
            systemSettingsGateway = FakeSystemSettingsGateway(),
            dndControllerGateway = FakeDndControllerGateway(),
            deviceConditionGateway = FakeDeviceConditionGateway(),
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
        )

        val report = useCase("com.game.defaultctor", "Default Ctor")

        assertTrue(report.sessionId.isNotBlank())
        assertTrue(report.executedAtMillis > 0L)
        assertEquals(120, report.ramFreedMb)
        assertEquals(1, report.processesTrimmedCount)
    }

    private fun createUseCase(
        scheduler: TestCoroutineScheduler,
        gameProfileRepository: GameProfileRepository = FakeGameProfileRepository(),
        settingsRepository: SettingsRepository = FakeSettingsRepository(),
        reversibleStateRepository: ReversibleStateRepository = FakeReversibleStateRepository(),
        memoryOptimizerGateway: MemoryOptimizerGateway = FakeMemoryOptimizerGateway(),
        storageInspectorGateway: StorageInspectorGateway = FakeStorageInspectorGateway(),
        systemSettingsGateway: SystemSettingsGateway = FakeSystemSettingsGateway(),
        dndControllerGateway: DndControllerGateway = FakeDndControllerGateway(),
        deviceConditionGateway: DeviceConditionGateway = FakeDeviceConditionGateway(),
        settleDelayRecorder: MutableList<Long>? = null,
    ): OptimizeDeviceUseCase = OptimizeDeviceUseCase(
        gameProfileRepository = gameProfileRepository,
        settingsRepository = settingsRepository,
        reversibleStateRepository = reversibleStateRepository,
        memoryOptimizerGateway = memoryOptimizerGateway,
        storageInspectorGateway = storageInspectorGateway,
        systemSettingsGateway = systemSettingsGateway,
        dndControllerGateway = dndControllerGateway,
        deviceConditionGateway = deviceConditionGateway,
        dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(scheduler)),
        clockMillis = { 1_700_000_000_000L },
        sessionIdGenerator = { "session-fixed-1" },
        postTrimSettleDelayMs = OptimizeDeviceUseCase.DEFAULT_POST_TRIM_SETTLE_DELAY_MS,
        settleDelay = { millis -> settleDelayRecorder?.add(millis) },
    )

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
            val mutable = this.profiles.value.toMutableMap()
            profiles.forEach { mutable[it.packageName] = it }
            this.profiles.value = mutable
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

    private class FakeSettingsRepository(
        initialSettings: AppSettings = AppSettings(),
    ) : SettingsRepository {
        private val flow = MutableStateFlow(initialSettings)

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
    }

    private class FakeReversibleStateRepository(
        private val events: MutableList<String>? = null,
    ) : ReversibleStateRepository {
        private val state = MutableStateFlow<ReversibleStateSnapshot?>(null)
        val savedHistory = mutableListOf<ReversibleStateSnapshot>()

        override fun observeSnapshot(): Flow<ReversibleStateSnapshot?> = state.asStateFlow()

        override suspend fun getPendingSnapshot(): ReversibleStateSnapshot? =
            state.value?.takeIf { it.restorePending }

        override suspend fun saveSnapshot(snapshot: ReversibleStateSnapshot) {
            events?.add("saveSnapshot")
            savedHistory += snapshot
            state.value = snapshot
        }

        override suspend fun updateSnapshot(
            transform: (ReversibleStateSnapshot) -> ReversibleStateSnapshot,
        ) {
            val current = state.value ?: return
            val next = transform(current)
            if (next.dndModified != current.dndModified) {
                events?.add("updateSnapshot:dnd=${next.dndModified}")
            }
            if (next.brightnessModified != current.brightnessModified) {
                events?.add("updateSnapshot:brightness=${next.brightnessModified}")
            }
            state.value = next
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

    private class FakeMemoryOptimizerGateway(
        private val ramSequenceMb: ArrayDeque<Int> = ArrayDeque(listOf(2000, 2000)),
        private val trimmedCount: Int = 0,
    ) : MemoryOptimizerGateway {
        var killCalls: Int = 0
            private set
        val excludedPackagesHistory = mutableListOf<Set<String>>()

        override suspend fun getAvailableRamMb(): Int =
            if (ramSequenceMb.isEmpty()) 2000 else ramSequenceMb.removeFirst()

        override suspend fun getTotalRamMb(): Int = 8192

        override suspend fun killEligibleBackgroundProcesses(excludePackages: Set<String>): Int {
            killCalls++
            excludedPackagesHistory += excludePackages
            return trimmedCount
        }
    }

    private class FakeStorageInspectorGateway(
        private val clearedKb: Long = 128L,
        private val storageHealth: StorageHealth = StorageHealth.fromBytes(100_000L, 60_000L),
    ) : StorageInspectorGateway {
        override suspend fun clearOwnCache(): Long = clearedKb
        override suspend fun getStorageHealth(): StorageHealth = storageHealth
    }

    private class FakeSystemSettingsGateway(
        private val events: MutableList<String>? = null,
        private val writeSettingsPermission: Boolean = true,
        private val currentBrightness: BrightnessState? = BrightnessState(mode = 1, level = 150),
        private val applyResult: Boolean = true,
        private val applyException: Throwable? = null,
    ) : SystemSettingsGateway {
        var applyCalls: Int = 0
            private set
        val appliedBrightnessLevels = mutableListOf<Int>()

        override fun hasWriteSettingsPermission(): Boolean = writeSettingsPermission

        override suspend fun getCurrentBrightness(): BrightnessState? {
            events?.add("getCurrentBrightness")
            return currentBrightness
        }

        override suspend fun applyBrightness(level: Int): Boolean {
            applyCalls++
            appliedBrightnessLevels += level
            events?.add("applyBrightness:$level")
            applyException?.let { throw it }
            return applyResult
        }

        override suspend fun restoreBrightness(state: BrightnessState): Boolean = true
    }

    private class FakeDndControllerGateway(
        private val events: MutableList<String>? = null,
        private val policyAccess: Boolean = true,
        private val currentFilter: Int? = 1,
        private val enableResult: Boolean = true,
    ) : DndControllerGateway {
        var enableCalls: Int = 0
            private set

        override fun hasPolicyAccess(): Boolean = policyAccess

        override suspend fun getCurrentInterruptionFilter(): Int? {
            events?.add("getCurrentInterruptionFilter")
            return currentFilter
        }

        override suspend fun enableGamingDnd(): Boolean {
            enableCalls++
            events?.add("enableGamingDnd")
            return enableResult
        }

        override suspend fun restoreInterruptionFilter(filter: Int): Boolean = true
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

    private class TestDispatcherProvider(
        private val dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val main: CoroutineDispatcher get() = dispatcher
        override val io: CoroutineDispatcher get() = dispatcher
        override val default: CoroutineDispatcher get() = dispatcher
    }
}
