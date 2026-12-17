package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.shizuku.ShellCommandResult
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayMetricsReaderTest {

    @Test
    fun `batches wm size and density and caches within TTL until invalidated`() = runTest {
        var nowMs = 10_000L
        val commandsExecuted = mutableListOf<String>()
        var overrideActive = false
        val shell = object : ShellExecutor {
            override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult {
                commandsExecuted += command
                val stdout = if (!overrideActive) {
                    "Physical size: 1080x2408\nPhysical density: 450"
                } else {
                    "Physical size: 1080x2408\nOverride size: 864x1926\nPhysical density: 450\nOverride density: 360"
                }
                return ShellCommandResult(exitCode = 0, stdout = stdout, stderr = "")
            }

            override suspend fun scheduleDisplayRevert(
                originalSize: String,
                originalDensity: Int,
                delayMs: Long,
            ): Boolean = true

            override suspend fun cancelDisplayRevert(): Boolean = true
        }
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val reader = DisplayMetricsReader(
            shizukuGateway = gateway,
            shellExecutor = shell,
            elapsedRealtimeMillis = { nowMs },
            fallbackDisplayReader = { null },
        )

        val first = reader.readActiveDisplay()
        assertNotNull(first)
        assertEquals(1080, first!!.widthPx)
        assertEquals(2408, first.heightPx)
        assertEquals(450, first.densityDpi)
        assertFalse(first.isOverride)
        assertEquals(listOf("wm size && wm density"), commandsExecuted)

        // Within 5s TTL -> cached result reused without issuing another shell command
        nowMs = 12_500L
        overrideActive = true
        val second = reader.readActiveDisplay()
        assertEquals(first, second)
        assertEquals(1, commandsExecuted.size)

        // Hook invalidation forces immediate fresh read
        DisplayMetricsCacheHooks.invalidate()
        val third = reader.readActiveDisplay()
        assertNotNull(third)
        assertEquals(864, third!!.widthPx)
        assertEquals(1926, third.heightPx)
        assertEquals(360, third.densityDpi)
        assertTrue(third.isOverride)
        assertEquals(2, commandsExecuted.size)

        // Advancing past 5s TTL expires cache
        nowMs = 18_000L
        overrideActive = false
        val fourth = reader.readActiveDisplay()
        assertEquals(1080, fourth!!.widthPx)
        assertEquals(3, commandsExecuted.size)
    }

    @Test
    fun `allowRemoteShell false skips shell executor and uses fallback reader`() = runTest {
        var shellCalls = 0
        val shell = object : ShellExecutor {
            override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult {
                shellCalls += 1
                return ShellCommandResult(exitCode = 0, stdout = "", stderr = "")
            }

            override suspend fun scheduleDisplayRevert(
                originalSize: String,
                originalDensity: Int,
                delayMs: Long,
            ): Boolean = true

            override suspend fun cancelDisplayRevert(): Boolean = true
        }
        val expected = ActiveDisplayInfo(widthPx = 864, heightPx = 1926, densityDpi = 360, isOverride = true)
        val reader = DisplayMetricsReader(
            shizukuGateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED),
            shellExecutor = shell,
            elapsedRealtimeMillis = { 5_000L },
            fallbackDisplayReader = { expected },
        )

        val actual = reader.readActiveDisplay(allowRemoteShell = false)
        assertEquals(expected, actual)
        assertEquals(0, shellCalls)
    }

    private class FakeShizukuGateway(
        initialState: ShizukuConnectionState,
    ) : ShizukuGateway {
        private val state = MutableStateFlow(initialState)
        override val connectionState: StateFlow<ShizukuConnectionState> = state
        override fun refreshState(): ShizukuConnectionState = state.value
        override fun requestPermission(): Boolean = false
        override fun openShizukuApp(): Boolean = false
    }
}
