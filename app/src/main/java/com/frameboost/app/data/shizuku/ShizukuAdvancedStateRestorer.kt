package com.frameboost.app.data.shizuku

import com.frameboost.app.domain.model.AdvancedRestoreOutcome
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.optimizer.AdvancedStateRestorer
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AdvancedStateRestorer] backed by Shizuku [ShellExecutor] for deterministic rollback of
 * animation scales, display resolution/density, and best-effort Game Mode overrides.
 */
@Singleton
class ShizukuAdvancedStateRestorer @Inject constructor(
    private val shellExecutor: ShellExecutor,
    private val shizukuGateway: ShizukuGateway,
) : AdvancedStateRestorer {

    override suspend fun restoreFromSnapshot(
        snapshot: ReversibleStateSnapshot,
    ): AdvancedRestoreOutcome {
        val hasAnyPrivilegedChanges = snapshot.animationScalesModified ||
            snapshot.displayModified ||
            snapshot.gameModeModified
        if (!hasAnyPrivilegedChanges) {
            return AdvancedRestoreOutcome()
        }

        val shizukuGranted = shizukuGateway.connectionState.value == ShizukuConnectionState.GRANTED ||
            shizukuGateway.refreshState() == ShizukuConnectionState.GRANTED
        if (!shizukuGranted) {
            val pendingLabels = buildList {
                if (snapshot.animationScalesModified) add("animation scales")
                if (snapshot.displayModified) add("display resolution/density")
                if (snapshot.gameModeModified) add("Game Mode")
            }.joinToString(", ")
            return AdvancedRestoreOutcome(
                errors = listOf("Shizuku unavailable; unable to restore $pendingLabels."),
            )
        }

        val errors = mutableListOf<String>()

        val animationScalesRestored = if (snapshot.animationScalesModified) {
            val w = snapshot.originalWindowAnimationScale ?: AnimationScaleCommands.DEFAULT_SCALE
            val t = snapshot.originalTransitionAnimationScale ?: AnimationScaleCommands.DEFAULT_SCALE
            val a = snapshot.originalAnimatorDurationScale ?: AnimationScaleCommands.DEFAULT_SCALE
            val result = shellExecutor.execute(
                AnimationScaleCommands.buildRestoreCommand(
                    windowScale = w,
                    transitionScale = t,
                    animatorScale = a,
                ),
            )
            if (!result.isSuccess) {
                errors += "Failed to restore animation scales: ${result.errorMessage ?: result.stderr.ifBlank { "exit ${result.exitCode}" }}"
                false
            } else {
                true
            }
        } else {
            false
        }

        val displayRestored = if (snapshot.displayModified) {
            shellExecutor.cancelDisplayRevert()
            val sizeCmd = snapshot.originalResolution
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("reset", ignoreCase = true) }
                ?.let { "wm size $it" }
                ?: "wm size reset"
            val densityCmd = snapshot.originalDensity
                ?.takeIf { it > 0 }
                ?.let { "wm density $it" }
                ?: "wm density reset"
            val result = shellExecutor.execute("$sizeCmd && $densityCmd")
            if (!result.isSuccess) {
                errors += "Failed to restore display size/density: ${result.errorMessage ?: result.stderr.ifBlank { "exit ${result.exitCode}" }}"
                false
            } else {
                true
            }
        } else {
            false
        }

        val gameModeRestored = if (snapshot.gameModeModified && snapshot.packageName.isNotBlank()) {
            val modeArg = mapOriginalGameModeToArg(snapshot.originalGameMode)
            val command = runCatching {
                GameModeShellCommands.buildSetGameModeCommand(modeArg, snapshot.packageName)
            }.getOrNull()
            if (command == null) {
                errors += "Skipped Game Mode restore due to invalid package name '${snapshot.packageName}'."
                false
            } else {
                val result = shellExecutor.execute(command)
                val outcome = GameModeShellCommands.interpretOutcome(modeArg, snapshot.packageName, result)
                if (!outcome.succeeded) {
                    errors += "Failed to restore Game Mode: ${outcome.honestNote}"
                    false
                } else {
                    true
                }
            }
        } else {
            false
        }

        return AdvancedRestoreOutcome(
            animationScalesRestored = animationScalesRestored,
            displayRestored = displayRestored,
            gameModeRestored = gameModeRestored,
            errors = errors,
        )
    }

    private fun mapOriginalGameModeToArg(rawMode: Int?): String = when (rawMode) {
        2 -> "performance"
        3 -> "battery"
        4 -> "custom"
        else -> "standard"
    }
}
