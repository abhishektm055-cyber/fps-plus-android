package com.frameboost.app.domain.superboost

import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuperBoostEngineTest {

    @Test
    fun `skips cleanup cycle when available RAM is above threshold without low-gain backoff`() = runTest {
        val env = FakeSuperBoostEnv(
            memorySnapshots = ArrayDeque(listOf(2_000 to 4_000)), // 50% > 35%
            candidates = listOf(AppCandidate("com.eligible.one", isUserInstalled = true)),
        )
        val engine = SuperBoostEngine(
            selfPackageName = "com.frameboost.app",
            environment = env,
            settingsProvider = { AppSettings(superBoostEnabled = true, superBoostAvailRamThresholdPercent = 35) },
            shizukuStateProvider = { ShizukuConnectionState.GRANTED },
            clockMillis = { 10_000L },
            delayFn = {},
        )

        val record = engine.runSingleCycle("com.supercell.clashroyale")

        assertEquals(0, record.appsStoppedCount)
        assertTrue(record.skippedReason?.contains("50%") == true)
        assertTrue(env.killedStandard.isEmpty())
        assertTrue(env.forceStoppedDeep.isEmpty())
        assertFalse(engine.state.value.littleToGain)
    }

    @Test
    fun `skips cleanup when in active call without identified audio package`() = runTest {
        val env = FakeSuperBoostEnv(
            memorySnapshots = ArrayDeque(listOf(900 to 4_000)),
            candidates = listOf(AppCandidate("com.eligible.one", isUserInstalled = true)),
            roles = SystemProtectedRoles(isInCall = true, activeAudioPackages = emptySet()),
        )
        val engine = SuperBoostEngine(
            selfPackageName = "com.frameboost.app",
            environment = env,
            settingsProvider = { AppSettings(superBoostEnabled = true) },
            shizukuStateProvider = { ShizukuConnectionState.NOT_RUNNING },
            clockMillis = { 10_000L },
            delayFn = {},
        )

        val record = engine.runSingleCycle("com.supercell.clashroyale")
        assertEquals(0, record.appsStoppedCount)
        assertTrue(record.skippedReason?.contains("call", ignoreCase = true) == true)
        assertTrue(env.killedStandard.isEmpty())
    }

    @Test
    fun `anti-thrash excludes package that restarts within 20s for 3 consecutive cycles`() = runTest {
        val env = FakeSuperBoostEnv(
            memorySnapshots = ArrayDeque(
                listOf(
                    1_000 to 4_000, 1_050 to 4_000, // cycle 1
                    1_000 to 4_000, 1_050 to 4_000, // cycle 2
                    1_000 to 4_000, 1_050 to 4_000, // cycle 3
                    1_000 to 4_000, 1_050 to 4_000, // cycle 4
                ),
            ),
            candidates = listOf(
                AppCandidate("com.thrash.app", isUserInstalled = true),
                AppCandidate("com.normal.app", isUserInstalled = true),
            ),
            runningAtWindow = setOf("com.thrash.app"),
        )
        val recordedDelays = mutableListOf<Long>()
        lateinit var engine: SuperBoostEngine
        engine = SuperBoostEngine(
            selfPackageName = "com.frameboost.app",
            environment = env,
            settingsProvider = { AppSettings(superBoostEnabled = true, superBoostIntervalSeconds = 60) },
            shizukuStateProvider = { ShizukuConnectionState.GRANTED },
            clockMillis = { 10_000L },
            delayFn = { ms -> recordedDelays += ms },
        )

        engine.runCleanupLoop(
            foregroundGamePackage = "com.supercell.clashroyale",
            shouldContinue = { engine.state.value.cyclesRun < 4 },
        )

        val state = engine.state.value
        assertEquals(1, state.skippedRestartedTooOftenCount)
        assertTrue("com.thrash.app" in state.restartedTooOftenPackages)
        // Thrash app stopped only in cycles 1, 2, 3 — skipped in cycle 4; normal stopped all 4
        assertEquals(3, env.forceStoppedDeep.count { it == "com.thrash.app" })
        assertEquals(4, env.forceStoppedDeep.count { it == "com.normal.app" })
        // Each 60s cycle waits 1.5s settle + 18.5s restart window + 40s remainder
        assertTrue(recordedDelays.contains(1_500L))
        assertTrue(recordedDelays.contains(18_500L))
        assertTrue(recordedDelays.contains(40_000L))
    }

    @Test
    fun `low-gain under 30MB twice in a row backs off interval and marks little to gain`() = runTest {
        val env = FakeSuperBoostEnv(
            memorySnapshots = ArrayDeque(
                listOf(
                    1_000 to 4_000, 1_010 to 4_000, // +10 MB (low gain #1)
                    1_000 to 4_000, 995 to 4_000,   // -5 MB measured honestly (low gain #2)
                    1_000 to 4_000, 1_080 to 4_000, // +80 MB (recovers back to configured 60s)
                ),
            ),
            candidates = listOf(AppCandidate("com.bg.app", isUserInstalled = true)),
        )
        val engine = SuperBoostEngine(
            selfPackageName = "com.frameboost.app",
            environment = env,
            settingsProvider = { AppSettings(superBoostEnabled = true, superBoostIntervalSeconds = 60) },
            shizukuStateProvider = { ShizukuConnectionState.NOT_RUNNING },
            clockMillis = { 10_000L },
            delayFn = {},
        )

        val c1 = engine.runSingleCycle("com.supercell.clashroyale")
        assertEquals(10, c1.ramFreedMb)
        assertFalse(engine.state.value.littleToGain)
        assertEquals(60, engine.state.value.activeIntervalSeconds)

        val c2 = engine.runSingleCycle("com.supercell.clashroyale")
        assertEquals(-5, c2.ramFreedMb)
        assertTrue(engine.state.value.littleToGain)
        assertEquals(120, engine.state.value.activeIntervalSeconds)

        val c3 = engine.runSingleCycle("com.supercell.clashroyale")
        assertEquals(80, c3.ramFreedMb)
        assertFalse(engine.state.value.littleToGain)
        assertEquals(60, engine.state.value.activeIntervalSeconds)
    }

    @Test
    fun `falls back to Standard mode when Shizuku disconnects mid-session`() = runTest {
        var shizukuState = ShizukuConnectionState.GRANTED
        val env = FakeSuperBoostEnv(
            memorySnapshots = ArrayDeque(
                listOf(
                    1_000 to 4_000, 1_040 to 4_000,
                    1_000 to 4_000, 1_035 to 4_000,
                ),
            ),
            candidates = listOf(AppCandidate("com.bg.app", isUserInstalled = true)),
        )
        val engine = SuperBoostEngine(
            selfPackageName = "com.frameboost.app",
            environment = env,
            settingsProvider = { AppSettings(superBoostEnabled = true) },
            shizukuStateProvider = { shizukuState },
            clockMillis = { 10_000L },
            delayFn = {},
        )

        val cycle1 = engine.runSingleCycle("com.supercell.clashroyale")
        assertEquals(SuperBoostMode.DEEP, cycle1.mode)
        assertFalse(engine.state.value.shizukuDisconnectedFallback)
        assertEquals(1, env.forceStoppedDeep.size)

        // Disconnect Shizuku before Cycle 2
        shizukuState = ShizukuConnectionState.NOT_RUNNING
        val cycle2 = engine.runSingleCycle("com.supercell.clashroyale")
        assertEquals(SuperBoostMode.STANDARD, cycle2.mode)
        assertTrue(engine.state.value.shizukuDisconnectedFallback)
        assertEquals(1, env.killedStandard.size)
    }

    @Test
    fun `anti-thrash resets consecutive streak when package stays stopped past 20s`() = runTest {
        val env = FakeSuperBoostEnv(
            memorySnapshots = ArrayDeque(listOf(1_000 to 4_000, 1_040 to 4_000)),
            candidates = listOf(AppCandidate("com.intermittent.app", isUserInstalled = true)),
        )
        val engine = SuperBoostEngine(
            selfPackageName = "com.frameboost.app",
            environment = env,
            settingsProvider = { AppSettings(superBoostEnabled = true) },
            shizukuStateProvider = { ShizukuConnectionState.GRANTED },
            clockMillis = { 10_000L },
            delayFn = {},
        )

        engine.evaluateRestartWindow(listOf("com.intermittent.app"), setOf("com.intermittent.app"))
        engine.evaluateRestartWindow(listOf("com.intermittent.app"), setOf("com.intermittent.app"))
        // Did NOT restart within 20s on this cycle -> streak must reset!
        engine.evaluateRestartWindow(listOf("com.intermittent.app"), emptySet())
        engine.evaluateRestartWindow(listOf("com.intermittent.app"), setOf("com.intermittent.app"))
        engine.evaluateRestartWindow(listOf("com.intermittent.app"), setOf("com.intermittent.app"))

        assertEquals(0, engine.state.value.skippedRestartedTooOftenCount)
        assertTrue(engine.state.value.restartedTooOftenPackages.isEmpty())
    }

    private class FakeSuperBoostEnv(
        private val memorySnapshots: ArrayDeque<Pair<Int, Int>>,
        private val candidates: List<AppCandidate>,
        private val roles: SystemProtectedRoles = SystemProtectedRoles(),
        private val runningAtWindow: Set<String> = emptySet(),
    ) : SuperBoostEnvironment {
        val killedStandard = mutableListOf<String>()
        val forceStoppedDeep = mutableListOf<String>()

        override suspend fun readMemorySnapshot(): Pair<Int, Int> =
            if (memorySnapshots.isNotEmpty()) memorySnapshots.removeFirst() else 1_000 to 4_000

        override suspend fun readCandidatePackages(): List<AppCandidate> = candidates
        override suspend fun readProtectedRoles(useShizuku: Boolean): SystemProtectedRoles = roles
        override suspend fun readRunningPackages(useShizuku: Boolean): Set<String> = runningAtWindow
        override suspend fun killStandard(packageName: String): Boolean {
            killedStandard += packageName
            return true
        }
        override suspend fun forceStopDeep(packageName: String): Boolean {
            forceStoppedDeep += packageName
            return true
        }
        override suspend fun isGamePackage(packageName: String?): Boolean = false
        override suspend fun listInstalledUserApps(protectedDefaults: Set<String>): List<InstalledAppSummary> =
            emptyList()
    }
}
