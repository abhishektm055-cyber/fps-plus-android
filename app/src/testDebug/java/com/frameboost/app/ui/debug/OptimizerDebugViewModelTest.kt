package com.frameboost.app.ui.debug

import com.frameboost.app.data.optimizer.DefaultSessionOptimizerCoordinator
import com.frameboost.app.data.optimizer.NoOpAdvancedStateRestorer
import com.frameboost.app.data.shizuku.ShizukuTweaksController
import com.frameboost.app.data.telemetry.BatteryAndThermalInfo
import com.frameboost.app.data.telemetry.FpsDiagnosticsDumper
import com.frameboost.app.data.telemetry.OverlayStateStore
import com.frameboost.app.domain.model.ThermalLevel
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.BrightnessState
import com.frameboost.app.domain.model.CpuClusterSummary
import com.frameboost.app.domain.model.GameModeStatus
import com.frameboost.app.domain.model.GameModeType
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.GpuTelemetry
import com.frameboost.app.domain.model.HardwareProbeSnapshot
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.SysfsAccessStatus
import com.frameboost.app.domain.model.SysfsPathProbe
import com.frameboost.app.domain.model.SystemPromptType
import com.frameboost.app.domain.model.TweakOutcome
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.GameLauncherGateway
import com.frameboost.app.domain.optimizer.HardwareTelemetryGateway
import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.domain.repository.GameProfileRepository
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
import com.frameboost.app.domain.telemetry.FrameRateSample
import com.frameboost.app.domain.telemetry.FrameRateSource
import com.frameboost.app.domain.usecase.CheckPreLaunchConditionsUseCase
import com.frameboost.app.domain.usecase.LaunchGameUseCase
import com.frameboost.app.domain.usecase.OptimizeDeviceUseCase
import com.frameboost.app.domain.usecase.RecoverInterruptedSessionUseCase
import com.frameboost.app.domain.usecase.RestoreSystemStateUseCase
import com.frameboost.app.util.DispatcherProvider
import com.frameboost.app.util.PermissionIntentFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure JVM JUnit4 tests for [OptimizerDebugViewModel] and debug entry flag.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OptimizerDebugViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `debug entry flag is enabled in debug source set and initial log contains no boost wording`() {
        assertTrue(isDebugToolAvailable)
        assertFalse(
            OptimizerDebugUiState.INITIAL_LOG_TEXT.contains("boost", ignoreCase = true),
        )
        assertFalse(
            OptimizerDebugUiState.INITIAL_STARTUP_SYSFS_LOG.contains("boost", ignoreCase = true),
        )
        assertFalse(
            OptimizerDebugViewModel.DEBUG_TARGET_PACKAGE.contains("boost", ignoreCase = true),
        )
    }

    @Test
    fun `startup probe populates hardware clusters unavailable GPU fallback GameMode and sysfs log`() =
        runTest {
            val startupSnapshot = sampleHardwareSnapshot(
                littleAvgMhz = 1_200,
                bigAvgMhz = 1_800,
                gpuAvailable = false,
                gpuLoad = null,
            )
            val updatedSnapshot = sampleHardwareSnapshot(
                littleAvgMhz = 1_600,
                bigAvgMhz = 2_200,
                gpuAvailable = true,
                gpuLoad = 48.0f,
            )
            val hardwareGateway = FakeHardwareTelemetryGateway(
                snapshots = listOf(startupSnapshot, updatedSnapshot),
            )
            val harness = createHarness(
                scheduler = testScheduler,
                hardwareTelemetryGateway = hardwareGateway,
            )

            advanceUntilIdle()

            val state = harness.viewModel.uiState.value
            assertFalse(state.isProbingHardware)
            assertEquals(startupSnapshot, state.hardwareProbe)

            // Startup sysfs log contains cluster summary, "unavailable" GPU fallback, Game Mode, and probed paths
            assertTrue(state.startupSysfsLog.contains("Cluster 0: 6x @ 2000 MHz"))
            assertTrue(state.startupSysfsLog.contains("Cluster 1: 2x @ 2400 MHz"))
            assertTrue(state.startupSysfsLog.contains("gov=energy_aware"))
            assertTrue(state.startupSysfsLog.contains("GPU load: unavailable"))
            assertTrue(state.startupSysfsLog.contains("GameMode: PERFORMANCE"))
            assertTrue(
                state.startupSysfsLog.contains(
                    "[READABLE] /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq | sample=1200000",
                ),
            )
            assertTrue(
                state.startupSysfsLog.contains(
                    "[PERMISSION_DENIED] /sys/kernel/gpu/gpu_busy",
                ),
            )
            // Initial execution log also includes the startup sysfs readability summary before any run
            assertTrue(state.logText.contains("STARTUP SYSFS READABILITY SUMMARY"))
            assertFalse(state.startupSysfsLog.contains("boost", ignoreCase = true))
            assertFalse(state.logText.contains("boost", ignoreCase = true))

            // Re-probe updates live hardwareProbe without overwriting startupSysfsLog
            val originalStartupLog = state.startupSysfsLog
            harness.viewModel.refreshHardwareProbe()
            advanceUntilIdle()

            val afterRefresh = harness.viewModel.uiState.value
            assertEquals(updatedSnapshot, afterRefresh.hardwareProbe)
            assertEquals(originalStartupLog, afterRefresh.startupSysfsLog)
            assertFalse(afterRefresh.startupSysfsLog.contains("boost", ignoreCase = true))
        }

    @Test
    fun `refreshConditions updates permissions storage health and system prompts`() = runTest {
        val harness = createHarness(
            scheduler = testScheduler,
            writeSettingsPermission = true,
            dndPolicyAccess = false,
            overlayPermission = true,
            batterySaverEnabled = true,
            masterSyncEnabled = true,
            storageTotalBytes = 10_000L * 1024L * 1024L,
            storageAvailableBytes = 1_000L * 1024L * 1024L,
        )

        harness.viewModel.refreshConditions()
        advanceUntilIdle()

        val state = harness.viewModel.uiState.value
        assertTrue(state.hasWriteSettingsAccess)
        assertFalse(state.hasDndAccess)
        assertTrue(state.hasOverlayAccess)
        assertNotNull(state.storageHealth)
        assertTrue(state.storageHealth!!.isLowStorage)
        assertEquals(
            listOf(
                SystemPromptType.BATTERY_SAVER_ACTIVE,
                SystemPromptType.BACKGROUND_SYNC_ACTIVE,
                SystemPromptType.LOW_STORAGE_WARNING,
            ),
            state.systemPrompts.map { it.type },
        )
    }

    @Test
    fun `runOptimizer upserts debug profile populates metrics outcomes snapshot and honest log`() =
        runTest {
            val harness = createHarness(
                scheduler = testScheduler,
                writeSettingsPermission = true,
                dndPolicyAccess = true,
                overlayPermission = false,
                ramSequenceMb = listOf(2_000, 2_256),
                trimmedProcesses = 3,
                clearedCacheKb = 512L,
                storageTotalBytes = 64_000L * 1024L * 1024L,
                storageAvailableBytes = 32_000L * 1024L * 1024L,
            )

            harness.viewModel.selectProfile(PerformanceProfile.MAX_PERFORMANCE)
            harness.viewModel.setTestBrightnessEnabled(true)
            harness.viewModel.runOptimizer()
            advanceUntilIdle()

            val storedProfile = harness.gameProfileRepository.getProfile(
                OptimizerDebugViewModel.DEBUG_TARGET_PACKAGE,
            )
            assertNotNull(storedProfile)
            assertEquals(PerformanceProfile.MAX_PERFORMANCE, storedProfile!!.profile)
            assertEquals(
                OptimizerDebugViewModel.TEST_BRIGHTNESS_LEVEL,
                storedProfile.brightnessOverride,
            )

            val state = harness.viewModel.uiState.value
            assertFalse(state.isBusy)

            val report = state.lastReport
            assertNotNull(report)
            assertEquals(2_000, report!!.ramBeforeMb)
            assertEquals(2_256, report.ramAfterMb)
            assertEquals(256, report.ramFreedMb)
            assertEquals(3, report.processesTrimmedCount)
            assertEquals(512L, report.ownCacheClearedKb)
            assertEquals(TweakOutcome.APPLIED, report.dndOutcome)
            assertEquals(TweakOutcome.APPLIED, report.brightnessOutcome)

            assertNotNull(state.storageHealth)
            assertFalse(state.storageHealth!!.isLowStorage)

            val snapshot = state.snapshot
            assertNotNull(snapshot)
            assertTrue(snapshot!!.restorePending)
            assertTrue(snapshot.dndModified)
            assertTrue(snapshot.brightnessModified)
            assertEquals(140, snapshot.originalBrightness)
            assertEquals(1, snapshot.originalBrightnessMode)
            assertEquals(1, snapshot.originalDndFilter)

            assertFalse(
                "Plain-text log must not contain 'boost': ${state.logText}",
                state.logText.contains("boost", ignoreCase = true),
            )
            assertTrue(state.logText.contains("2000 MB -> 2256 MB"))
            assertTrue(state.logText.contains("measured freed: 256 MB"))
            assertTrue(state.logText.contains("3 processes"))
            assertTrue(state.logText.contains("512 KB"))
            assertTrue(state.logText.contains("DND outcome: applied"))
            assertTrue(state.logText.contains("Brightness outcome: applied"))
        }

    @Test
    fun `restoreSystemState updates log clears pending snapshot and refreshes conditions`() =
        runTest {
            val harness = createHarness(
                scheduler = testScheduler,
                writeSettingsPermission = true,
                dndPolicyAccess = true,
            )

            harness.viewModel.selectProfile(PerformanceProfile.BALANCED)
            harness.viewModel.setTestBrightnessEnabled(true)
            harness.viewModel.runOptimizer()
            advanceUntilIdle()

            assertTrue(harness.viewModel.uiState.value.snapshot?.restorePending == true)

            harness.viewModel.restoreSystemState()
            advanceUntilIdle()

            val state = harness.viewModel.uiState.value
            assertFalse(state.isBusy)
            assertNull(harness.reversibleStateRepository.getPendingSnapshot())
            assertEquals(false, state.snapshot?.restorePending)
            assertEquals(false, state.snapshot?.brightnessModified)
            assertEquals(false, state.snapshot?.dndModified)

            val restoreResult = state.lastRestoreResult
            assertNotNull(restoreResult)
            assertTrue(restoreResult!!.hadPendingSnapshot)
            assertTrue(restoreResult.restoredBrightness)
            assertTrue(restoreResult.restoredDnd)
            assertTrue(restoreResult.skippedPermissions.isEmpty())
            assertTrue(restoreResult.remainingErrors.isEmpty())

            assertFalse(
                "Plain-text restore log must not contain 'boost': ${state.logText}",
                state.logText.contains("boost", ignoreCase = true),
            )
            assertTrue(state.logText.contains("hadPendingSnapshot: true"))
            assertTrue(state.logText.contains("restoredBrightness: true"))
            assertTrue(state.logText.contains("restoredDnd: true"))
            assertTrue(state.logText.contains("skippedPermissions: none"))
            assertTrue(state.logText.contains("remainingErrors: none"))
        }

    @Test
    fun `restoreSystemState reports skipped permissions honestly when permission is revoked`() =
        runTest {
            val initialSnapshot = ReversibleStateSnapshot(
                sessionId = "pending-debug-session",
                packageName = OptimizerDebugViewModel.DEBUG_TARGET_PACKAGE,
                capturedAtMillis = 12_000L,
                restorePending = true,
                originalBrightnessMode = 1,
                originalBrightness = 110,
                brightnessModified = true,
                originalDndFilter = 1,
                dndModified = true,
            )
            val harness = createHarness(
                scheduler = testScheduler,
                writeSettingsPermission = false,
                dndPolicyAccess = true,
                initialSnapshot = initialSnapshot,
            )

            harness.viewModel.restoreSystemState()
            advanceUntilIdle()

            val state = harness.viewModel.uiState.value
            val restoreResult = state.lastRestoreResult
            assertNotNull(restoreResult)
            assertTrue(restoreResult!!.hadPendingSnapshot)
            assertFalse(restoreResult.restoredBrightness)
            assertTrue(restoreResult.restoredDnd)
            assertEquals(
                listOf(RequiredPermission.WRITE_SETTINGS_BRIGHTNESS),
                restoreResult.skippedPermissions,
            )
            assertTrue(state.logText.contains("WRITE_SETTINGS_BRIGHTNESS"))
            assertFalse(state.logText.contains("boost", ignoreCase = true))
        }

    @Test
    fun `shizuku debug controls apply 0_8x resolution confirm reset and sample live FPS honestly`() =
        runTest {
            val fpsSample = FrameRateSample(
                fps = 58.4f,
                onePercentLowFps = 49.2f,
                frameTimesMs = listOf(16.7f, 17.2f),
                foregroundPackage = "com.example.game",
                targetLayer = "SurfaceView[com.example.game/Main]#0",
                sourceLabel = "SurfaceFlinger",
                isAvailable = true,
                detail = "SurfaceFlinger: SurfaceView[com.example.game/Main]#0",
                sampledAtMillis = 70_000L,
            )
            val harness = createHarness(
                scheduler = testScheduler,
                shizukuState = ShizukuConnectionState.GRANTED,
                frameRateSample = fpsSample,
            )

            try {
                advanceUntilIdle()
                assertEquals(ShizukuConnectionState.GRANTED, harness.viewModel.uiState.value.shizukuState)
                assertNotNull(harness.viewModel.uiState.value.displayMetrics)

                harness.viewModel.applyResolution08x()
                advanceUntilIdle()

                val afterScale = harness.viewModel.uiState.value
                assertNotNull(afterScale.pendingDisplayConfirm)
                assertEquals(864, afterScale.pendingDisplayConfirm!!.target.width)
                assertEquals(1926, afterScale.pendingDisplayConfirm!!.target.height)
                assertFalse(afterScale.logText.contains("boost", ignoreCase = true))

                harness.viewModel.confirmDisplayChange()
                advanceUntilIdle()
                assertNull(harness.viewModel.uiState.value.pendingDisplayConfirm)
                assertFalse(harness.viewModel.uiState.value.logText.contains("boost", ignoreCase = true))

                harness.viewModel.resetDisplay()
                advanceUntilIdle()
                assertTrue(harness.shellExecutor.executedCommands.contains("wm size reset && wm density reset"))
                assertFalse(harness.viewModel.uiState.value.logText.contains("boost", ignoreCase = true))

                harness.viewModel.sampleLiveFpsOnce()
                advanceUntilIdle()
                assertEquals(fpsSample, harness.viewModel.uiState.value.liveFpsSample)

                harness.viewModel.setLogSessionEnabled(true)
                advanceUntilIdle()
                assertTrue(harness.viewModel.uiState.value.logSessionEnabled)
                assertFalse(harness.viewModel.uiState.value.logText.contains("boost", ignoreCase = true))

                harness.viewModel.dumpFpsDiagnostics()
                advanceUntilIdle()
                val diagPath = harness.viewModel.uiState.value.lastDiagnosticsPath
                assertNotNull(diagPath)
                assertTrue(java.io.File(diagPath!!).exists())
                assertFalse(harness.viewModel.uiState.value.logText.contains("boost", ignoreCase = true))
            } finally {
                harness.tweaksScope.cancel()
            }
        }

    private data class Harness(
        val viewModel: OptimizerDebugViewModel,
        val gameProfileRepository: FakeGameProfileRepository,
        val reversibleStateRepository: FakeReversibleStateRepository,
        val shellExecutor: FakeShellExecutor,
        val tweaksScope: CoroutineScope,
    )

    private fun createHarness(
        scheduler: TestCoroutineScheduler,
        writeSettingsPermission: Boolean = true,
        dndPolicyAccess: Boolean = true,
        overlayPermission: Boolean = true,
        batterySaverEnabled: Boolean = false,
        masterSyncEnabled: Boolean = false,
        ramSequenceMb: List<Int> = listOf(1_800, 1_900),
        trimmedProcesses: Int = 1,
        clearedCacheKb: Long = 128L,
        storageTotalBytes: Long = 100_000L * 1024L * 1024L,
        storageAvailableBytes: Long = 50_000L * 1024L * 1024L,
        initialSnapshot: ReversibleStateSnapshot? = null,
        hardwareTelemetryGateway: HardwareTelemetryGateway = FakeHardwareTelemetryGateway(),
        shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_RUNNING,
        frameRateSample: FrameRateSample = unavailableFpsSample(),
    ): Harness {
        val dispatcher = StandardTestDispatcher(scheduler)
        Dispatchers.setMain(dispatcher)
        val dispatchers = TestDispatcherProvider(dispatcher)

        val gameProfileRepo = FakeGameProfileRepository()
        val settingsRepo = FakeSettingsRepository()
        val reversibleRepo = FakeReversibleStateRepository(initialSnapshot)
        val memoryGateway = FakeMemoryOptimizerGateway(ramSequenceMb, trimmedProcesses)
        val storageGateway = FakeStorageInspectorGateway(
            clearedCacheKb = clearedCacheKb,
            storageHealth = StorageHealth.fromBytes(storageTotalBytes, storageAvailableBytes),
        )
        val settingsGateway = FakeSystemSettingsGateway(
            writeSettingsPermission = writeSettingsPermission,
            currentBrightness = BrightnessState(mode = 1, level = 140),
        )
        val dndGateway = FakeDndControllerGateway(
            policyAccess = dndPolicyAccess,
            currentFilter = 1,
        )
        val deviceGateway = FakeDeviceConditionGateway(
            batterySaverEnabled = batterySaverEnabled,
            masterSyncEnabled = masterSyncEnabled,
            overlayPermission = overlayPermission,
            postNotificationsPermission = true,
        )

        val checkPreLaunchConditionsUseCase = CheckPreLaunchConditionsUseCase(
            storageInspectorGateway = storageGateway,
            deviceConditionGateway = deviceGateway,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            dispatcherProvider = dispatchers,
        )
        val optimizeDeviceUseCase = OptimizeDeviceUseCase(
            gameProfileRepository = gameProfileRepo,
            settingsRepository = settingsRepo,
            reversibleStateRepository = reversibleRepo,
            memoryOptimizerGateway = memoryGateway,
            storageInspectorGateway = storageGateway,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            deviceConditionGateway = deviceGateway,
            dispatcherProvider = dispatchers,
            clockMillis = { 50_000L },
            sessionIdGenerator = { "debug-session-1" },
            postTrimSettleDelayMs = 0L,
            settleDelay = {},
        )
        val restoreSystemStateUseCase = RestoreSystemStateUseCase(
            reversibleStateRepository = reversibleRepo,
            systemSettingsGateway = settingsGateway,
            dndControllerGateway = dndGateway,
            advancedStateRestorer = NoOpAdvancedStateRestorer(),
            dispatcherProvider = dispatchers,
        )
        val recoverInterruptedSessionUseCase = RecoverInterruptedSessionUseCase(
            restoreSystemStateUseCase = restoreSystemStateUseCase,
        )
        val launchGameUseCase = LaunchGameUseCase(
            optimizeDeviceUseCase = optimizeDeviceUseCase,
            restoreSystemStateUseCase = restoreSystemStateUseCase,
            gameLauncherGateway = FakeGameLauncherGateway(),
            gameProfileRepository = gameProfileRepo,
            dispatcherProvider = dispatchers,
            clockMillis = { 50_000L },
        )
        val coordinator = DefaultSessionOptimizerCoordinator(
            checkPreLaunchConditionsUseCase = checkPreLaunchConditionsUseCase,
            launchGameUseCase = launchGameUseCase,
            restoreSystemStateUseCase = restoreSystemStateUseCase,
            recoverInterruptedSessionUseCase = recoverInterruptedSessionUseCase,
            clockMillis = { 50_000L },
        )

        val shellExecutor = FakeShellExecutor()
        val shizukuGateway = FakeShizukuGateway(shizukuState)
        val tweaksScope = CoroutineScope(SupervisorJob() + dispatcher)
        val shizukuTweaksController = ShizukuTweaksController(
            shellExecutor = shellExecutor,
            shizukuGateway = shizukuGateway,
            reversibleStateRepository = reversibleRepo,
            dispatchers = dispatchers,
            clockMillis = { 50_000L },
            sessionIdGenerator = { "debug-session-1" },
            confirmTimeoutSeconds = 15,
            countdownStepDelay = { kotlinx.coroutines.awaitCancellation() },
            countdownScope = tweaksScope,
        )
        val frameRateSource = FakeFrameRateSource(frameRateSample)
        val fpsDiagnosticsDumper = FpsDiagnosticsDumper(
            exportsDir = tempFolder.newFolder("diag_exports"),
            shizukuGateway = shizukuGateway,
            shellExecutor = shellExecutor,
            thermalReader = {
                BatteryAndThermalInfo(
                    batteryPercent = 80,
                    batteryTempCelsius = 33.2f,
                    rawThermalStatus = 1,
                    thermalLevel = ThermalLevel.LIGHT,
                )
            },
            dispatchers = dispatchers,
        )

        val viewModel = OptimizerDebugViewModel(
            sessionOptimizerCoordinator = coordinator,
            optimizeDeviceUseCase = optimizeDeviceUseCase,
            gameProfileRepository = gameProfileRepo,
            reversibleStateRepository = reversibleRepo,
            hardwareTelemetryGateway = hardwareTelemetryGateway,
            shizukuGateway = shizukuGateway,
            shizukuTweaksController = shizukuTweaksController,
            frameRateSource = frameRateSource,
            overlayStateStore = OverlayStateStore(),
            fpsDiagnosticsDumper = fpsDiagnosticsDumper,
            settingsRepository = settingsRepo,
            superBoostEnvironment = FakeSuperBoostEnvironment(),
            permissionIntentFactory = PermissionIntentFactory(),
            dispatcherProvider = dispatchers,
        )
        return Harness(
            viewModel = viewModel,
            gameProfileRepository = gameProfileRepo,
            reversibleStateRepository = reversibleRepo,
            shellExecutor = shellExecutor,
            tweaksScope = tweaksScope,
        )
    }

    private fun unavailableFpsSample(): FrameRateSample = FrameRateSample(
        fps = null,
        onePercentLowFps = null,
        frameTimesMs = emptyList(),
        foregroundPackage = null,
        targetLayer = null,
        sourceLabel = "Shizuku",
        isAvailable = false,
        detail = "unavailable",
        sampledAtMillis = 50_000L,
    )

    private class FakeShellExecutor : ShellExecutor {
        val executedCommands = mutableListOf<String>()

        override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult {
            executedCommands += command
            return when (command) {
                "wm size" -> ShellCommandResult(0, "Physical size: 1080x2408\n", "")
                "wm density" -> ShellCommandResult(0, "Physical density: 450\n", "")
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

    private class FakeShizukuGateway(
        initialState: ShizukuConnectionState,
    ) : ShizukuGateway {
        private val state = MutableStateFlow(initialState)
        override val connectionState: kotlinx.coroutines.flow.StateFlow<ShizukuConnectionState> =
            state.asStateFlow()

        override fun refreshState(): ShizukuConnectionState = state.value

        override fun requestPermission(): Boolean = state.value == ShizukuConnectionState.GRANTED

        override fun openShizukuApp(): Boolean = true
    }

    private class FakeFrameRateSource(
        private val sample: FrameRateSample,
    ) : FrameRateSource {
        override val isPrivileged: Boolean = true

        override suspend fun sampleFrameRate(targetPackage: String?): FrameRateSample = sample
    }

    private fun sampleHardwareSnapshot(
        littleAvgMhz: Int = 1_200,
        bigAvgMhz: Int = 1_800,
        gpuAvailable: Boolean = false,
        gpuLoad: Float? = null,
    ): HardwareProbeSnapshot = HardwareProbeSnapshot(
        clusters = listOf(
            CpuClusterSummary(
                clusterIndex = 0,
                maxFreqMhz = 2_000,
                coreIndices = listOf(0, 1, 2, 3, 4, 5),
                currentFreqsMhz = List(6) { littleAvgMhz },
                avgCurrentFreqMhz = littleAvgMhz,
                governor = "energy_aware",
            ),
            CpuClusterSummary(
                clusterIndex = 1,
                maxFreqMhz = 2_400,
                coreIndices = listOf(6, 7),
                currentFreqsMhz = List(2) { bigAvgMhz },
                avgCurrentFreqMhz = bigAvgMhz,
                governor = "energy_aware",
            ),
        ),
        totalCoresDetected = 8,
        readableCoreCount = 8,
        gpu = GpuTelemetry(
            loadPercent = gpuLoad,
            clockMhz = if (gpuAvailable) 572 else null,
            sourcePath = if (gpuAvailable) "/sys/kernel/gpu/gpu_busy" else null,
            isAvailable = gpuAvailable,
        ),
        gameMode = GameModeStatus(
            mode = GameModeType.PERFORMANCE,
            apiSupported = true,
            detail = "Android Game Mode: Performance.",
        ),
        sysfsProbes = listOf(
            SysfsPathProbe(
                path = "/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq",
                status = SysfsAccessStatus.READABLE,
                sampleValue = "${littleAvgMhz * 1000}",
            ),
            SysfsPathProbe(
                path = "/sys/kernel/gpu/gpu_busy",
                status = if (gpuAvailable) SysfsAccessStatus.READABLE else SysfsAccessStatus.PERMISSION_DENIED,
                sampleValue = if (gpuAvailable) "48 %" else null,
            ),
        ),
        capturedAtMillis = 60_000L,
    )

    private class FakeHardwareTelemetryGateway(
        private val snapshots: List<HardwareProbeSnapshot> = emptyList(),
    ) : HardwareTelemetryGateway {
        private var index = 0

        override suspend fun probeHardware(): HardwareProbeSnapshot {
            if (snapshots.isEmpty()) {
                return HardwareProbeSnapshot(
                    clusters = emptyList(),
                    totalCoresDetected = 0,
                    readableCoreCount = 0,
                    gpu = GpuTelemetry(
                        loadPercent = null,
                        clockMhz = null,
                        sourcePath = null,
                        isAvailable = false,
                    ),
                    gameMode = GameModeStatus(
                        mode = GameModeType.STANDARD,
                        apiSupported = true,
                        detail = "Android Game Mode: Standard.",
                    ),
                    sysfsProbes = emptyList(),
                    capturedAtMillis = 50_000L,
                )
            }
            val result = snapshots.getOrElse(index) { snapshots.last() }
            index += 1
            return result
        }

        override suspend fun readCpuClusters(): List<CpuClusterSummary> =
            probeHardware().clusters

        override suspend fun readGpuTelemetry(): GpuTelemetry =
            probeHardware().gpu

        override fun readGameModeStatus(): GameModeStatus = GameModeStatus(
            mode = GameModeType.STANDARD,
            apiSupported = true,
            detail = "Android Game Mode: Standard.",
        )
    }

    private class FakeGameProfileRepository : GameProfileRepository {
        private val profiles = MutableStateFlow<Map<String, GameProfile>>(emptyMap())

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
    }

    private class FakeSuperBoostEnvironment : SuperBoostEnvironment {
        override suspend fun readMemorySnapshot(): Pair<Int, Int> = 1_500 to 4_096
        override suspend fun readCandidatePackages(): List<AppCandidate> = emptyList()
        override suspend fun readProtectedRoles(useShizuku: Boolean): SystemProtectedRoles = SystemProtectedRoles()
        override suspend fun readRunningPackages(useShizuku: Boolean): Set<String> = emptySet()
        override suspend fun killStandard(packageName: String): Boolean = true
        override suspend fun forceStopDeep(packageName: String): Boolean = true
        override suspend fun isGamePackage(packageName: String?): Boolean = false
        override suspend fun listInstalledUserApps(protectedDefaults: Set<String>): List<InstalledAppSummary> =
            listOf(InstalledAppSummary("com.example.chat", "Chat App", isProtectedByDefaultRole = false))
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

    private class FakeMemoryOptimizerGateway(
        private val ramReadings: List<Int>,
        private val trimmedProcesses: Int,
    ) : MemoryOptimizerGateway {
        private var readIndex = 0

        override suspend fun getAvailableRamMb(): Int {
            val value = ramReadings.getOrElse(readIndex) { ramReadings.last() }
            readIndex += 1
            return value
        }

        override suspend fun getTotalRamMb(): Int = 8_192

        override suspend fun killEligibleBackgroundProcesses(excludePackages: Set<String>): Int =
            trimmedProcesses
    }

    private class FakeStorageInspectorGateway(
        private val clearedCacheKb: Long,
        private val storageHealth: StorageHealth,
    ) : StorageInspectorGateway {
        override suspend fun clearOwnCache(): Long = clearedCacheKb
        override suspend fun getStorageHealth(): StorageHealth = storageHealth
    }

    private class FakeSystemSettingsGateway(
        private val writeSettingsPermission: Boolean,
        private val currentBrightness: BrightnessState?,
    ) : SystemSettingsGateway {
        override fun hasWriteSettingsPermission(): Boolean = writeSettingsPermission
        override suspend fun getCurrentBrightness(): BrightnessState? = currentBrightness
        override suspend fun applyBrightness(level: Int): Boolean = writeSettingsPermission
        override suspend fun restoreBrightness(state: BrightnessState): Boolean =
            writeSettingsPermission
    }

    private class FakeDndControllerGateway(
        private val policyAccess: Boolean,
        private val currentFilter: Int?,
    ) : DndControllerGateway {
        override fun hasPolicyAccess(): Boolean = policyAccess
        override suspend fun getCurrentInterruptionFilter(): Int? = currentFilter
        override suspend fun enableGamingDnd(): Boolean = policyAccess
        override suspend fun restoreInterruptionFilter(filter: Int): Boolean = policyAccess
    }

    private class FakeDeviceConditionGateway(
        private val batterySaverEnabled: Boolean,
        private val masterSyncEnabled: Boolean,
        private val overlayPermission: Boolean,
        private val postNotificationsPermission: Boolean,
    ) : DeviceConditionGateway {
        override fun isBatterySaverEnabled(): Boolean = batterySaverEnabled
        override fun isMasterSyncEnabled(): Boolean = masterSyncEnabled
        override fun hasOverlayPermission(): Boolean = overlayPermission
        override fun hasPostNotificationsPermission(): Boolean = postNotificationsPermission
    }

    private class FakeGameLauncherGateway : GameLauncherGateway {
        override suspend fun launchGame(packageName: String): Boolean = true
    }

    private class TestDispatcherProvider(
        private val dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val main: CoroutineDispatcher get() = dispatcher
        override val io: CoroutineDispatcher get() = dispatcher
        override val default: CoroutineDispatcher get() = dispatcher
    }
}
