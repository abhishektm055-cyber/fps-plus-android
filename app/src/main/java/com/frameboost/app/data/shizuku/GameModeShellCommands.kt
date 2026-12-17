package com.frameboost.app.data.shizuku

import com.frameboost.app.domain.shizuku.GameModeCommandOutcome
import com.frameboost.app.domain.shizuku.ShellCommandResult

/**
 * Shell command builder and honest outcome interpreter for `cmd game mode`.
 */
object GameModeShellCommands {

    private val SAFE_TOKEN_REGEX = Regex("^[a-zA-Z0-9._-]+$")
    private val FAILURE_INDICATORS = listOf(
        "not supported",
        "unsupported",
        "unknown command",
        "securityexception",
        "permission denial",
        "not allowed",
        "failed",
        "error",
        "exception",
        "no game mode",
        "unavailable",
    )

    /**
     * Builds `cmd game mode <modeArg> <packageName>`.
     */
    fun buildSetGameModeCommand(
        modeArg: String,
        packageName: String,
    ): String {
        val cleanMode = modeArg.trim()
        val cleanPackage = packageName.trim()
        require(SAFE_TOKEN_REGEX.matches(cleanMode)) {
            "Invalid game mode argument: $modeArg"
        }
        require(SAFE_TOKEN_REGEX.matches(cleanPackage)) {
            "Invalid package name: $packageName"
        }
        return "cmd game mode $cleanMode $cleanPackage"
    }

    /**
     * Interprets [result] honestly without fabricating success when OEM/One UI firmware or
     * target packages reject `cmd game mode`.
     */
    fun interpretOutcome(
        requestedMode: String,
        packageName: String,
        result: ShellCommandResult,
    ): GameModeCommandOutcome {
        val rawOutput = listOf(
            result.stdout.trim(),
            result.stderr.trim(),
            result.errorMessage.orEmpty().trim(),
        )
            .filter { it.isNotEmpty() }
            .joinToString(" | ")

        val lowerOutput = rawOutput.lowercase()
        val hasFailureOutput = FAILURE_INDICATORS.any { indicator -> lowerOutput.contains(indicator) }
        val succeeded = result.isSuccess && !hasFailureOutput

        val honestNote = when {
            result.timedOut ->
                "cmd game mode $requestedMode timed out; no Game Mode change was confirmed."
            succeeded ->
                "Executed 'cmd game mode $requestedMode $packageName'. Actual runtime effect " +
                    "depends on whether the game and firmware support Android Game Mode."
            rawOutput.isNotEmpty() ->
                "cmd game mode $requestedMode was not applied ($rawOutput). " +
                    "OEMs such as Samsung One UI or apps without Android Game Mode opt-in " +
                    "commonly reject this command."
            else ->
                "cmd game mode $requestedMode exited with code ${result.exitCode}; " +
                    "device or app does not support this Game Mode change."
        }

        return GameModeCommandOutcome(
            requestedMode = requestedMode,
            packageName = packageName,
            succeeded = succeeded,
            rawOutput = rawOutput,
            honestNote = honestNote,
        )
    }
}
