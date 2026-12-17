package com.frameboost.app.data.shizuku

import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.shizuku.ShellCommandResult
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for [ShizukuTweaksController] and [ShizukuAdvancedStateRestorer]
 * verifying pre-change snapshot ordering, 15-second dual-layer display rollback,
 * animation scale rollback, honest Game Mode error handling, and Shizuku-unavailable fallback.
 */
class ShizukuTweaksAndRestoreTest {

    @Test
    fun `applyResolutionScale saves snapshot before wm size and arms UserService revert timer`() = runTest {
        val shell = FakeShellExecutor()
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val gate = Channel<Unit>(Channel.UNLIMITED)
        var snapshotAlreadySavedBeforeWmSize = false

        shell.onCommand("wm size 864x1926") {
            val snap = repo.currentSnapshot()
            snapshotAlreadySavedBeforeWmSize = snap != null && snap.originalResolution == "reset"
            ShellCommandResult(exitCode = 0, stdout = "", stderr = "")
        }

        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = { gate.receive() },
            )

            val result = controller.applyResolutionScale(0.80f)
            assertTrue(result.isSuccess)
            assertTrue(snapshotAlreadySavedBeforeWmSize)

            val target = result.getOrThrow()
            assertEquals(864, target.width)
            assertEquals(1926, target.height)
            assertEquals(360, target.density)

            assertEquals(1, shell.scheduledReverts.size)
            assertEquals(Triple("reset", 0, 15_000L), shell.scheduledReverts.single())
            assertNotNull(controller.pendingDisplayConfirm.value)
            assertEquals(15, controller.pendingDisplayConfirm.value!!.secondsRemaining)

            controller.confirmDisplayChange()
            assertNull(controller.pendingDisplayConfirm.value)
            assertEquals(1, shell.cancelRevertCalls)
            assertTrue(repo.getPendingSnapshot()?.displayModified == true)
        } finally {
            scope.cancel()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `display change auto-reverts after 15 second timeout when unconfirmed`() = runTest {
        val shell = FakeShellExecutor()
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = { /* advance immediately in test */ },
            )

            val result = controller.applyResolutionScale(0.75f)
            assertTrue(result.isSuccess)
            advanceUntilIdle()

            assertNull(controller.pendingDisplayConfirm.value)
            assertTrue(shell.executedCommands.contains("wm size reset && wm density reset"))
            assertTrue(shell.cancelRevertCalls >= 1)
            assertNull(repo.getPendingSnapshot())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `applyResolutionScale rolls back immediately when wm density fails`() = runTest {
        val shell = FakeShellExecutor().apply {
            wmSizeOutput = "Physical size: 1080x2408\nOverride size: 900x2006\n"
            wmDensityOutput = "Physical density: 450\nOverride density: 375\n"
            onCommand("wm density 360") {
                ShellCommandResult(exitCode = 1, stdout = "", stderr = "Density update denied")
            }
        }
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = {},
            )

            val result = controller.applyResolutionScale(0.80f)
            assertTrue(result.isFailure)
            assertTrue(shell.executedCommands.contains("wm size 900x2006 && wm density 375"))
            assertEquals(1, shell.cancelRevertCalls)
            assertNull(controller.pendingDisplayConfirm.value)
            assertNull(repo.getPendingSnapshot())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `revertOrResetDisplay uses snapshot originals or falls back to wm reset`() = runTest {
        val shell = FakeShellExecutor()
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository(
            ReversibleStateSnapshot(
                sessionId = "s-1",
                packageName = "com.game.test",
                capturedAtMillis = 100L,
                restorePending = true,
                originalResolution = "900x2006",
                originalDensity = 375,
                displayModified = true,
            ),
        )
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = {},
            )

            assertTrue(controller.revertOrResetDisplay())
            assertTrue(shell.executedCommands.contains("wm size 900x2006 && wm density 375"))
            assertNull(repo.getPendingSnapshot())

            assertTrue(controller.revertOrResetDisplay())
            assertTrue(shell.executedCommands.contains("wm size reset && wm density reset"))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `animation scales capture originals before put and restore cleanly`() = runTest {
        val shell = FakeShellExecutor().apply {
            onCommand("settings get global window_animation_scale") {
                ShellCommandResult(exitCode = 0, stdout = "null\n", stderr = "")
            }
            onCommand("settings get global transition_animation_scale") {
                ShellCommandResult(exitCode = 0, stdout = "0.5\n", stderr = "")
            }
            onCommand("settings get global animator_duration_scale") {
                ShellCommandResult(exitCode = 0, stdout = "1.5\n", stderr = "")
            }
        }
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = {},
            )

            assertTrue(controller.applyAnimationScale(0.5f))
            val snap = repo.getPendingSnapshot()
            assertNotNull(snap)
            assertTrue(snap!!.animationScalesModified)
            assertEquals(1.0f, snap.originalWindowAnimationScale!!, 0.0001f)
            assertEquals(0.5f, snap.originalTransitionAnimationScale!!, 0.0001f)
            assertEquals(1.5f, snap.originalAnimatorDurationScale!!, 0.0001f)

            val restorer = ShizukuAdvancedStateRestorer(shell, gateway)
            val restoreOutcome = restorer.restoreFromSnapshot(snap)
            assertTrue(restoreOutcome.animationScalesRestored)
            assertTrue(restoreOutcome.errors.isEmpty())
            assertTrue(
                shell.executedCommands.contains(
                    "settings put global window_animation_scale 1.0 && " +
                        "settings put global transition_animation_scale 0.5 && " +
                        "settings put global animator_duration_scale 1.5",
                ),
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `setGameModeBestEffort handles One UI failure honestly without marking modified`() = runTest {
        val shell = FakeShellExecutor().apply {
            onCommand("cmd game mode performance com.example.game") {
                ShellCommandResult(
                    exitCode = 1,
                    stdout = "",
                    stderr = "Error: Game mode not supported on One UI",
                )
            }
        }
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = {},
            )

            val outcome = controller.setGameModeBestEffort("performance", "com.example.game")
            assertFalse(outcome.succeeded)
            assertFalse(outcome.honestNote.contains("boost", ignoreCase = true))
            assertFalse(repo.getPendingSnapshot()?.gameModeModified == true)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `ShizukuAdvancedStateRestorer handles Shizuku unavailable gracefully`() = runTest {
        val shell = FakeShellExecutor()
        val gateway = FakeShizukuGateway(ShizukuConnectionState.NOT_RUNNING)
        val restorer = ShizukuAdvancedStateRestorer(shell, gateway)

        val snapshot = ReversibleStateSnapshot(
            sessionId = "s-offline",
            packageName = "com.example.game",
            capturedAtMillis = 500L,
            restorePending = true,
            originalWindowAnimationScale = 1.0f,
            originalTransitionAnimationScale = 1.0f,
            originalAnimatorDurationScale = 1.0f,
            animationScalesModified = true,
            originalResolution = "reset",
            originalDensity = 0,
            displayModified = true,
            originalGameMode = 1,
            gameModeModified = true,
        )

        val outcome = restorer.restoreFromSnapshot(snapshot)
        assertFalse(outcome.animationScalesRestored)
        assertFalse(outcome.displayRestored)
        assertFalse(outcome.gameModeRestored)
        assertEquals(1, outcome.errors.size)
        assertTrue(outcome.errors.single().contains("Shizuku unavailable"))
        assertTrue(shell.executedCommands.isEmpty())
    }

    private fun createController(
        scheduler: TestCoroutineScheduler,
        shell: FakeShellExecutor,
        gateway: FakeShizukuGateway,
        repo: FakeReversibleStateRepository,
        scope: CoroutineScope,
        tickDelay: suspend (Long) -> Unit,
        keepAlivePredicate: () -> Boolean = { false },
    ): ShizukuTweaksController {
        val dispatcher = StandardTestDispatcher(scheduler)
        return ShizukuTweaksController(
            shellExecutor = shell,
            shizukuGateway = gateway,
            reversibleStateRepository = repo,
            dispatchers = TestDispatcherProvider(dispatcher),
            clockMillis = { 12_345L },
            sessionIdGenerator = { "test-session-1" },
            confirmTimeoutSeconds = 15,
            countdownStepDelay = tickDelay,
            countdownScope = scope,
            keepAlivePredicate = keepAlivePredicate,
        )
    }

    @Test
    fun `standalone confirm keeps Shizuku alive while pending then releases once idempotently`() = runTest {
        val shell = FakeShellExecutor()
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = { gate.receive() },
                keepAlivePredicate = { false },
            )

            assertTrue(controller.applyResolutionScale(0.80f).isSuccess)
            // Must remain alive while 15s auto-revert is pending
            assertEquals(0, gateway.releaseCalls)

            controller.confirmDisplayChange()
            assertEquals(1, shell.cancelRevertCalls)
            assertEquals(1, gateway.releaseCalls)

            // Repeated confirmation must not re-cancel or re-bind Shizuku
            controller.confirmDisplayChange()
            assertEquals(1, shell.cancelRevertCalls)
            assertEquals(1, gateway.releaseCalls)
        } finally {
            scope.cancel()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `standalone 15s timeout completes revert across suspending delay and releases Shizuku`() = runTest {
        val shell = FakeShellExecutor().apply { yieldOnExecute = true }
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = { kotlinx.coroutines.yield() },
                keepAlivePredicate = { false },
            )

            assertTrue(controller.applyResolutionScale(0.80f).isSuccess)
            assertEquals(0, gateway.releaseCalls)

            advanceUntilIdle()

            assertNull(controller.pendingDisplayConfirm.value)
            assertTrue(shell.executedCommands.contains("wm size reset && wm density reset"))
            assertEquals(1, shell.cancelRevertCalls)
            assertNull(repo.getPendingSnapshot())
            assertEquals(1, gateway.releaseCalls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `explicit revert releases Shizuku when idle and keeps alive during active overlay`() = runTest {
        val shell = FakeShellExecutor()
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        var activeOverlay = true
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = { gate.receive() },
                keepAlivePredicate = { activeOverlay },
            )

            assertTrue(controller.applyResolutionScale(0.80f).isSuccess)
            assertTrue(controller.revertOrResetDisplay())
            // Overlay still running -> Shizuku stays alive
            assertEquals(0, gateway.releaseCalls)

            activeOverlay = false
            assertTrue(controller.applyResolutionScale(0.80f).isSuccess)
            assertTrue(controller.revertOrResetDisplay())
            // Standalone (no overlay/session) -> Shizuku released
            assertEquals(1, gateway.releaseCalls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `cancel failure keeps Shizuku alive while granted and command failure releases when clean`() = runTest {
        val shell = FakeShellExecutor().apply {
            cancelRevertResult = false
        }
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = { gate.receive() },
                keepAlivePredicate = { false },
            )

            assertTrue(controller.applyResolutionScale(0.80f).isSuccess)
            controller.confirmDisplayChange()
            // Cancel failed while Shizuku is alive -> must NOT unbind live UserService safety timer
            assertEquals(0, gateway.releaseCalls)

            // Binder death / Shizuku stops -> revert cleans stale local binding
            gateway.setState(ShizukuConnectionState.NOT_RUNNING)
            assertFalse(controller.revertOrResetDisplay())
            assertEquals(1, gateway.releaseCalls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `wm density failure cancels timer rolls back size and releases Shizuku`() = runTest {
        val shell = FakeShellExecutor().apply {
            onCommand("wm density 360") {
                ShellCommandResult(exitCode = 1, stdout = "", stderr = "density denied")
            }
        }
        val gateway = FakeShizukuGateway(ShizukuConnectionState.GRANTED)
        val repo = FakeReversibleStateRepository()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

        try {
            val controller = createController(
                scheduler = testScheduler,
                shell = shell,
                gateway = gateway,
                repo = repo,
                scope = scope,
                tickDelay = {},
                keepAlivePredicate = { false },
            )

            assertTrue(controller.applyResolutionScale(0.80f).isFailure)
            assertEquals(1, shell.cancelRevertCalls)
            assertEquals(1, gateway.releaseCalls)
        } finally {
            scope.cancel()
        }
    }

    private class FakeShellExecutor : ShellExecutor {
        var wmSizeOutput: String = "Physical size: 1080x2408\n"
        var wmDensityOutput: String = "Physical density: 450\n"
        var cancelRevertResult: Boolean = true
        var yieldOnExecute: Boolean = false

        val executedCommands = mutableListOf<String>()
        val scheduledReverts = mutableListOf<Triple<String, Int, Long>>()
        var cancelRevertCalls: Int = 0
            private set

        private val handlers = mutableMapOf<String, () -> ShellCommandResult>()

        fun onCommand(command: String, handler: () -> ShellCommandResult) {
            handlers[command] = handler
        }

        override suspend fun execute(command: String, timeoutMs: Long): ShellCommandResult {
            if (yieldOnExecute) kotlinx.coroutines.yield()
            executedCommands += command
            handlers[command]?.let { return it() }
            return when (command) {
                "wm size" -> ShellCommandResult(exitCode = 0, stdout = wmSizeOutput, stderr = "")
                "wm density" -> ShellCommandResult(exitCode = 0, stdout = wmDensityOutput, stderr = "")
                else -> ShellCommandResult(exitCode = 0, stdout = "", stderr = "")
            }
        }

        override suspend fun scheduleDisplayRevert(
            originalSize: String,
            originalDensity: Int,
            delayMs: Long,
        ): Boolean {
            scheduledReverts += Triple(originalSize, originalDensity, delayMs)
            return true
        }

        override suspend fun cancelDisplayRevert(): Boolean {
            if (yieldOnExecute) kotlinx.coroutines.yield()
            cancelRevertCalls++
            return cancelRevertResult
        }
    }

    private class FakeShizukuGateway(
        initialState: ShizukuConnectionState,
    ) : ShizukuGateway {
        private val state = MutableStateFlow(initialState)
        override val connectionState: StateFlow<ShizukuConnectionState> = state.asStateFlow()
        var releaseCalls: Int = 0
            private set

        fun setState(newState: ShizukuConnectionState) {
            state.value = newState
        }

        override fun refreshState(): ShizukuConnectionState = state.value

        override fun requestPermission(): Boolean = state.value == ShizukuConnectionState.GRANTED

        override fun openShizukuApp(): Boolean = true

        override fun releaseShellServiceIfIdle() {
            releaseCalls++
        }
    }

    private class FakeReversibleStateRepository(
        initialSnapshot: ReversibleStateSnapshot? = null,
    ) : ReversibleStateRepository {
        private val state = MutableStateFlow(initialSnapshot)

        fun currentSnapshot(): ReversibleStateSnapshot? = state.value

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

    private class TestDispatcherProvider(
        private val dispatcher: CoroutineDispatcher,
    ) : DispatcherProvider {
        override val main: CoroutineDispatcher get() = dispatcher
        override val io: CoroutineDispatcher get() = dispatcher
        override val default: CoroutineDispatcher get() = dispatcher
    }
}
