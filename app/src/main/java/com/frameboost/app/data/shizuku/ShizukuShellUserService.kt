package com.frameboost.app.data.shizuku

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import com.frameboost.app.shizuku.IShizukuShellService
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Shizuku UserService executed in a separate privileged process outside the
 * FrameBoost app process.
 *
 * Hosts bounded shell execution and an out-of-process display auto-revert
 * timer so resolution/density changes still roll back if FrameBoost crashes.
 */
@Keep
class ShizukuShellUserService @Keep constructor() : IShizukuShellService.Stub() {

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    private val revertLock = Any()
    private val revertExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "fb-shizuku-revert").apply {
            isDaemon = true
        }
    }

    @Volatile
    private var pendingRevertFuture: ScheduledFuture<*>? = null

    override fun executeCommand(command: String?, timeoutMs: Long): Bundle {
        val trimmed = command?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return buildResultBundle(
                exitCode = -1,
                stdout = "",
                stderr = "",
                timedOut = false,
                errorMessage = "Command must not be blank.",
            )
        }

        val effectiveTimeoutMs = timeoutMs.coerceAtLeast(MIN_TIMEOUT_MS)
        var process: Process? = null
        return try {
            process = ProcessBuilder("sh", "-c", trimmed)
                .redirectErrorStream(false)
                .start()

            val stdoutHolder = BoundedStreamResult()
            val stderrHolder = BoundedStreamResult()

            val stdoutThread = thread(start = true, isDaemon = true, name = "fb-sh-stdout") {
                readBounded(process.inputStream, stdoutHolder)
            }
            val stderrThread = thread(start = true, isDaemon = true, name = "fb-sh-stderr") {
                readBounded(process.errorStream, stderrHolder)
            }

            val finished = process.waitFor(effectiveTimeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                stdoutThread.join(STREAM_JOIN_GRACE_MS)
                stderrThread.join(STREAM_JOIN_GRACE_MS)
                return buildResultBundle(
                    exitCode = -1,
                    stdout = stdoutHolder.text(),
                    stderr = stderrHolder.text(),
                    timedOut = true,
                    errorMessage = "Command timed out after ${effectiveTimeoutMs}ms.",
                )
            }

            stdoutThread.join(STREAM_JOIN_GRACE_MS)
            stderrThread.join(STREAM_JOIN_GRACE_MS)

            buildResultBundle(
                exitCode = process.exitValue(),
                stdout = stdoutHolder.text(),
                stderr = stderrHolder.text(),
                timedOut = false,
                errorMessage = null,
            )
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            process?.destroyForcibly()
            buildResultBundle(
                exitCode = -1,
                stdout = "",
                stderr = "",
                timedOut = false,
                errorMessage = "Command interrupted: ${interrupted.message ?: "InterruptedException"}",
            )
        } catch (t: Throwable) {
            process?.destroyForcibly()
            buildResultBundle(
                exitCode = -1,
                stdout = "",
                stderr = "",
                timedOut = false,
                errorMessage = t.message ?: t::class.java.simpleName,
            )
        }
    }

    override fun scheduleDisplayRevert(
        originalSize: String?,
        originalDensity: Int,
        delayMs: Long,
    ) {
        val safeDelayMs = delayMs.coerceAtLeast(0L)
        val sizeCommand = buildSafeSizeRevertCommand(originalSize)
        val densityCommand = if (originalDensity <= 0) {
            "wm density reset"
        } else {
            "wm density $originalDensity"
        }
        val revertCommand = "$sizeCommand && $densityCommand"

        synchronized(revertLock) {
            pendingRevertFuture?.cancel(false)
            pendingRevertFuture = null
            if (revertExecutor.isShutdown) {
                return
            }
            var scheduled: ScheduledFuture<*>? = null
            scheduled = revertExecutor.schedule(
                {
                    try {
                        executeCommand(revertCommand, DEFAULT_REVERT_TIMEOUT_MS)
                    } finally {
                        synchronized(revertLock) {
                            if (pendingRevertFuture === scheduled) {
                                pendingRevertFuture = null
                            }
                        }
                    }
                },
                safeDelayMs,
                TimeUnit.MILLISECONDS,
            )
            pendingRevertFuture = scheduled
        }
    }

    override fun cancelDisplayRevert() {
        synchronized(revertLock) {
            pendingRevertFuture?.cancel(false)
            pendingRevertFuture = null
        }
    }

    override fun isDisplayRevertPending(): Boolean = synchronized(revertLock) {
        val future = pendingRevertFuture ?: return false
        !future.isDone && !future.isCancelled
    }

    override fun destroy() {
        synchronized(revertLock) {
            pendingRevertFuture?.cancel(false)
            pendingRevertFuture = null
        }
        revertExecutor.shutdownNow()
        exitProcess(0)
    }

    private fun buildSafeSizeRevertCommand(originalSize: String?): String {
        val trimmed = originalSize?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("reset", ignoreCase = true)) {
            return "wm size reset"
        }
        return if (SIZE_ARG_REGEX.matches(trimmed)) {
            "wm size $trimmed"
        } else {
            "wm size reset"
        }
    }

    private fun readBounded(stream: InputStream, target: BoundedStreamResult) {
        try {
            stream.use { input ->
                val buffer = ByteArray(STREAM_READ_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    target.append(buffer, read)
                }
            }
        } catch (_: Throwable) {
            // Stream closed on process termination/timeout.
        }
    }

    private fun buildResultBundle(
        exitCode: Int,
        stdout: String,
        stderr: String,
        timedOut: Boolean,
        errorMessage: String?,
    ): Bundle = Bundle().apply {
        putInt(KEY_EXIT_CODE, exitCode)
        putString(KEY_STDOUT, stdout)
        putString(KEY_STDERR, stderr)
        putBoolean(KEY_TIMED_OUT, timedOut)
        putString(KEY_ERROR_MESSAGE, errorMessage)
    }

    private class BoundedStreamResult {
        private val out = ByteArrayOutputStream()
        private var truncated = false

        fun append(bytes: ByteArray, length: Int) {
            val remaining = MAX_CAPTURE_BYTES - out.size()
            if (remaining > 0) {
                val toWrite = minOf(remaining, length)
                out.write(bytes, 0, toWrite)
                if (toWrite < length) {
                    truncated = true
                }
            } else {
                truncated = true
            }
        }

        fun text(): String {
            val raw = String(out.toByteArray(), StandardCharsets.UTF_8)
            return if (truncated) "$raw\n...[truncated at ${MAX_CAPTURE_BYTES / 1024} KB]" else raw
        }
    }

    companion object {
        const val KEY_EXIT_CODE = "exitCode"
        const val KEY_STDOUT = "stdout"
        const val KEY_STDERR = "stderr"
        const val KEY_TIMED_OUT = "timedOut"
        const val KEY_ERROR_MESSAGE = "errorMessage"

        const val MAX_CAPTURE_BYTES = 256 * 1024
        private const val STREAM_READ_BUFFER_BYTES = 4096
        private const val STREAM_JOIN_GRACE_MS = 250L
        private const val MIN_TIMEOUT_MS = 100L
        private const val DEFAULT_REVERT_TIMEOUT_MS = 5_000L
        private val SIZE_ARG_REGEX = Regex("^\\d+x\\d+$")
    }
}
