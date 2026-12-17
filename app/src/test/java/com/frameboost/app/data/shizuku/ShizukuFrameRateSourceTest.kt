package com.frameboost.app.data.shizuku

import com.frameboost.app.domain.shizuku.ShellCommandResult
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuFrameRateSourceTest {

    @Test
    fun `returns SurfaceFlinger FPS when Shizuku is granted and layer latency is valid`() = runTest {
        val fakeGateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val fakeShell = FakeShellExecutor(
            mapOf(
                ShizukuFrameRateSource.CMD_ACTIVITY_ACTIVITIES to okResult(
                    "topResumedActivity=ActivityRecord{1234 u0 com.tencent.ig/com.epicgames.ue4.GameActivity t10}",
                ),
                ShizukuFrameRateSource.CMD_SURFACE_FLINGER_LIST to okResult(
                    """
                    Splash Screen com.tencent.ig#0
                    com.tencent.ig/com.epicgames.ue4.GameActivity#0
                    SurfaceView[com.tencent.ig/com.epicgames.ue4.GameActivity](BLAST)#0
                    """.trimIndent(),
                ),
                "dumpsys SurfaceFlinger --latency \"SurfaceView[com.tencent.ig/com.epicgames.ue4.GameActivity](BLAST)#0\"" to okResult(
                    buildSteadyLatencyOutput(refreshNs = 16_666_666L, frameStepNs = 16_666_666L, count = 15),
                ),
            ),
        )

        var nowMs = 10_000L
        val source = ShizukuFrameRateSource(
            shizukuGateway = fakeGateway,
            shellExecutor = fakeShell,
            dispatchers = testDispatchers(testScheduler),
            minPollIntervalMs = 500L,
            staleGraceMs = 3_000L,
            clockMillis = { nowMs },
        )

        assertTrue(source.isPrivileged)
        val sample = source.sampleFrameRate()

        assertTrue(sample.isAvailable)
        assertEquals(60f, sample.fps!!, 0.2f)
        assertEquals(60f, sample.onePercentLowFps!!, 0.2f)
        assertEquals("com.tencent.ig", sample.foregroundPackage)
        assertEquals(
            "SurfaceView[com.tencent.ig/com.epicgames.ue4.GameActivity](BLAST)#0",
            sample.targetLayer,
        )
        assertEquals(ShizukuFrameRateSource.SOURCE_SURFACE_FLINGER, sample.sourceLabel)
        assertFalse(sample.detail.contains("boost", ignoreCase = true))
        assertEquals(14, sample.frameTimesMs.size)
    }

    @Test
    fun `falls back to gfxinfo framestats when SurfaceFlinger latency yields no valid intervals`() = runTest {
        val fakeGateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val pkg = "com.miHoYo.GenshinImpact"
        val layer = "SurfaceView[$pkg/.MainActivity](BLAST)#0"
        val fakeShell = FakeShellExecutor(
            mapOf(
                ShizukuFrameRateSource.CMD_SURFACE_FLINGER_LIST to okResult(layer),
                "dumpsys SurfaceFlinger --latency \"$layer\"" to okResult("16666666\n0\t0\t0\n"),
                "dumpsys gfxinfo $pkg framestats" to okResult(
                    buildGfxInfoOutput(frameStepNs = 11_111_111L, count = 12),
                ),
            ),
        )

        val source = ShizukuFrameRateSource(
            shizukuGateway = fakeGateway,
            shellExecutor = fakeShell,
            dispatchers = testDispatchers(testScheduler),
            minPollIntervalMs = 500L,
            staleGraceMs = 3_000L,
            clockMillis = { 20_000L },
        )

        val sample = source.sampleFrameRate(targetPackage = pkg)

        assertTrue(sample.isAvailable)
        assertEquals(90f, sample.fps!!, 0.2f)
        assertEquals(90f, sample.onePercentLowFps!!, 0.2f)
        assertEquals(pkg, sample.foregroundPackage)
        assertEquals(layer, sample.targetLayer)
        assertEquals(ShizukuFrameRateSource.SOURCE_GFXINFO, sample.sourceLabel)
        assertFalse(sample.detail.contains("boost", ignoreCase = true))
    }

    @Test
    fun `returns honest unavailable with null fps when layer is missing and gfxinfo has no frames`() = runTest {
        val fakeGateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val pkg = "com.unknown.game"
        val fakeShell = FakeShellExecutor(
            mapOf(
                ShizukuFrameRateSource.CMD_SURFACE_FLINGER_LIST to okResult("Splash Screen $pkg#0\n"),
                "dumpsys gfxinfo $pkg framestats" to okResult("No framestats available\n"),
            ),
        )

        val source = ShizukuFrameRateSource(
            shizukuGateway = fakeGateway,
            shellExecutor = fakeShell,
            dispatchers = testDispatchers(testScheduler),
            minPollIntervalMs = 500L,
            staleGraceMs = 3_000L,
            clockMillis = { 30_000L },
        )

        val sample = source.sampleFrameRate(targetPackage = pkg)

        assertFalse(sample.isAvailable)
        assertNull(sample.fps)
        assertNull(sample.onePercentLowFps)
        assertTrue(sample.frameTimesMs.isEmpty())
        assertEquals(pkg, sample.foregroundPackage)
        assertNull(sample.targetLayer)
        assertEquals("unavailable", sample.detail)
        assertEquals(ShizukuFrameRateSource.REASON_NO_LAYER_FOUND, sample.unavailableReason)
    }

    @Test
    fun `returns unavailable without executing shell commands when Shizuku is not granted`() = runTest {
        val fakeGateway = FakeShizukuGateway(ShizukuConnectionState.PERMISSION_NEEDED)
        val fakeShell = FakeShellExecutor(emptyMap())

        val source = ShizukuFrameRateSource(
            shizukuGateway = fakeGateway,
            shellExecutor = fakeShell,
            dispatchers = testDispatchers(testScheduler),
            minPollIntervalMs = 500L,
            staleGraceMs = 3_000L,
            clockMillis = { 40_000L },
        )

        for (state in listOf(
            ShizukuConnectionState.NOT_INSTALLED,
            ShizukuConnectionState.NOT_RUNNING,
            ShizukuConnectionState.PERMISSION_NEEDED,
        )) {
            fakeGateway.state.value = state
            val sample = source.sampleFrameRate(targetPackage = "com.tencent.ig")
            assertFalse(sample.isAvailable)
            assertNull(sample.fps)
            assertNull(sample.onePercentLowFps)
            assertTrue(sample.frameTimesMs.isEmpty())
            assertEquals("unavailable", sample.detail)
        }

        assertTrue(fakeShell.executedCommands.isEmpty())
    }

    @Test
    fun `throttles polling under minPollIntervalMs and refreshes once interval elapses`() = runTest {
        val fakeGateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val pkg = "com.pubg.krmobile"
        val layer = "SurfaceView[$pkg/.MainActivity](BLAST)#0"

        var latencyCalls = 0
        val fakeShell = object : ShellExecutor {
            override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult {
                return when (command) {
                    ShizukuFrameRateSource.CMD_ACTIVITY_ACTIVITIES -> okResult(
                        "topResumedActivity=ActivityRecord{111 u0 $pkg/.MainActivity t5}",
                    )
                    ShizukuFrameRateSource.CMD_SURFACE_FLINGER_LIST -> okResult(layer)
                    "dumpsys SurfaceFlinger --latency \"$layer\"" -> {
                        latencyCalls += 1
                        val step = if (latencyCalls == 1) 16_666_666L else 8_333_333L
                        okResult(buildSteadyLatencyOutput(refreshNs = 8_333_333L, frameStepNs = step, count = 10))
                    }
                    else -> ShellCommandResult(exitCode = 1, stdout = "", stderr = "unexpected: $command")
                }
            }

            override suspend fun scheduleDisplayRevert(
                originalSize: String,
                originalDensity: Int,
                delayMs: Long,
            ): Boolean = true

            override suspend fun cancelDisplayRevert(): Boolean = true
        }

        var nowMs = 1_000L
        val source = ShizukuFrameRateSource(
            shizukuGateway = fakeGateway,
            shellExecutor = fakeShell,
            dispatchers = testDispatchers(testScheduler),
            minPollIntervalMs = 500L,
            staleGraceMs = 3_000L,
            clockMillis = { nowMs },
        )

        val first = source.sampleFrameRate()
        assertEquals(60f, first.fps!!, 0.2f)
        assertEquals(1, latencyCalls)

        // Within 500ms window -> returns cached 60 FPS sample without hitting shell
        nowMs = 1_300L
        val second = source.sampleFrameRate()
        assertEquals(60f, second.fps!!, 0.2f)
        assertEquals(1, latencyCalls)

        // Past 500ms window -> polls again and observes 120 FPS
        nowMs = 1_500L
        val third = source.sampleFrameRate()
        assertEquals(120f, third.fps!!, 0.2f)
        assertEquals(2, latencyCalls)
    }

    @Test
    fun `re-resolves layer name every poll when layer renames and emits stale for under 3 seconds before unavailable`() =
        runTest {
            val fakeGateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
            val pkg = "com.supercell.clashroyale"
            val layerV1 = "SurfaceView[$pkg/com.supercell.titan.GameApp]@0(BLAST)#118921"
            val layerV2 = "SurfaceView[$pkg/com.supercell.titan.GameApp]@0(BLAST)#118992"

            var phase = 1
            val fakeShell = object : ShellExecutor {
                override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult {
                    return when (command) {
                        ShizukuFrameRateSource.CMD_SURFACE_FLINGER_LIST -> when (phase) {
                            1 -> okResult("RequestedLayerState{$layerV1 parentId=118920}")
                            else -> okResult("RequestedLayerState{$layerV2 parentId=118991}")
                        }
                        "dumpsys SurfaceFlinger --latency \"$layerV1\"" -> {
                            if (phase == 1) {
                                okResult(buildSteadyLatencyOutput(16_666_667L, 16_666_667L, 10))
                            } else {
                                okResult("16666667\n")
                            }
                        }
                        "dumpsys SurfaceFlinger --latency \"$layerV2\"" -> {
                            if (phase == 2) {
                                okResult(buildSteadyLatencyOutput(16_666_667L, 16_666_667L, 10))
                            } else {
                                okResult("16666667\n0\t0\t0\n")
                            }
                        }
                        else -> ShellCommandResult(exitCode = 1, stdout = "", stderr = "none")
                    }
                }

                override suspend fun scheduleDisplayRevert(
                    originalSize: String,
                    originalDensity: Int,
                    delayMs: Long,
                ): Boolean = true

                override suspend fun cancelDisplayRevert(): Boolean = true
            }

            var nowMs = 10_000L
            val source = ShizukuFrameRateSource(
                shizukuGateway = fakeGateway,
                shellExecutor = fakeShell,
                dispatchers = testDispatchers(testScheduler),
                minPollIntervalMs = 500L,
                staleGraceMs = 3_000L,
                clockMillis = { nowMs },
            )

            // Poll 1: layer #118921
            val s1 = source.sampleFrameRate(targetPackage = pkg)
            assertTrue(s1.isAvailable)
            assertFalse(s1.isStale)
            assertEquals(layerV1, s1.targetLayer)
            assertEquals(60f, s1.fps!!, 0.2f)

            // Poll 2 (+1s): layer renamed to #118992 -> re-resolved without stale cache
            nowMs = 11_000L
            phase = 2
            val s2 = source.sampleFrameRate(targetPackage = pkg)
            assertTrue(s2.isAvailable)
            assertFalse(s2.isStale)
            assertEquals(layerV2, s2.targetLayer)
            assertEquals(60f, s2.fps!!, 0.2f)

            // Poll 3 (+1.5s after good sample): no timestamps -> labeled stale
            nowMs = 12_500L
            phase = 3
            val s3 = source.sampleFrameRate(targetPackage = pkg)
            assertTrue(s3.isAvailable)
            assertTrue(s3.isStale)
            assertTrue(s3.sourceLabel.contains("stale"))
            assertEquals(ShizukuFrameRateSource.REASON_LAYER_NO_TIMESTAMPS, s3.unavailableReason)
            assertEquals(60f, s3.fps!!, 0.2f)

            // Poll 4 (+3.2s after good sample): stale expired -> unavailable with reason
            nowMs = 14_200L
            val s4 = source.sampleFrameRate(targetPackage = pkg)
            assertFalse(s4.isAvailable)
            assertFalse(s4.isStale)
            assertNull(s4.fps)
            assertEquals(ShizukuFrameRateSource.REASON_LAYER_NO_TIMESTAMPS, s4.unavailableReason)
        }

    private fun okResult(stdout: String): ShellCommandResult = ShellCommandResult(
        exitCode = 0,
        stdout = stdout,
        stderr = "",
    )

    private fun buildSteadyLatencyOutput(
        refreshNs: Long,
        frameStepNs: Long,
        count: Int,
    ): String = buildString {
        appendLine(refreshNs)
        var ts = 50_000_000_000L
        for (i in 0 until count) {
            appendLine("$ts\t$ts\t$ts")
            ts += frameStepNs
        }
    }

    private fun buildGfxInfoOutput(
        frameStepNs: Long,
        count: Int,
    ): String = buildString {
        appendLine("---PROFILEDATA---")
        appendLine("Flags,IntendedVsync,Vsync,OldestInputEvent,NewestInputEvent,HandleInputStart,AnimationStart,PerformTraversalsStart,DrawStart,SyncQueued,SyncStart,IssueDrawCommandsStart,SwapBuffers,FrameCompleted,")
        var ts = 80_000_000_000L
        for (i in 0 until count) {
            appendLine("0,$ts,$ts,0,0,0,0,0,0,0,0,0,0,${ts + 4_000_000L},")
            ts += frameStepNs
        }
        appendLine("---PROFILEDATA---")
    }

    private fun testDispatchers(scheduler: TestCoroutineScheduler): DispatcherProvider {
        val dispatcher = StandardTestDispatcher(scheduler)
        return object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
    }

    private class FakeShizukuGateway(
        initialState: ShizukuConnectionState,
    ) : ShizukuGateway {
        val state = MutableStateFlow(initialState)
        override val connectionState: StateFlow<ShizukuConnectionState> = state
        override fun refreshState(): ShizukuConnectionState = state.value
        override fun requestPermission(): Boolean = state.value == ShizukuConnectionState.GRANTED
        override fun openShizukuApp(): Boolean = true
    }

    private class FakeShellExecutor(
        private val responses: Map<String, ShellCommandResult>,
    ) : ShellExecutor {
        val executedCommands = mutableListOf<String>()

        override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult {
            executedCommands += command
            return responses[command] ?: ShellCommandResult(
                exitCode = 1,
                stdout = "",
                stderr = "not found",
            )
        }

        override suspend fun scheduleDisplayRevert(
            originalSize: String,
            originalDensity: Int,
            delayMs: Long,
        ): Boolean = true

        override suspend fun cancelDisplayRevert(): Boolean = true
    }
}
