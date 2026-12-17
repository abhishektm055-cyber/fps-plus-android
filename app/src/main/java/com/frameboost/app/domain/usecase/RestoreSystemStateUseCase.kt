package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.AdvancedRestoreOutcome
import com.frameboost.app.domain.model.BrightnessState
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.RestoreResult
import com.frameboost.app.domain.optimizer.AdvancedStateRestorer
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Restores any pending reversible system and privileged settings captured prior
 * to a gaming session, gracefully skipping revoked permissions and clearing
 * pending restore state after the restoration attempt finishes.
 */
class RestoreSystemStateUseCase @Inject constructor(
    private val reversibleStateRepository: ReversibleStateRepository,
    private val systemSettingsGateway: SystemSettingsGateway,
    private val dndControllerGateway: DndControllerGateway,
    private val advancedStateRestorer: AdvancedStateRestorer,
    private val dispatcherProvider: DispatcherProvider,
) {

    /**
     * Checks [ReversibleStateRepository.getPendingSnapshot] and rolls back any
     * modified settings, returning a [RestoreResult] summarizing outcomes.
     */
    suspend operator fun invoke(): RestoreResult = withContext(dispatcherProvider.io) {
        val snapshot = reversibleStateRepository.getPendingSnapshot()
            ?: return@withContext RestoreResult(
                hadPendingSnapshot = false,
                restoredBrightness = false,
                restoredDnd = false,
                advancedOutcome = AdvancedRestoreOutcome(),
                skippedPermissions = emptyList(),
                remainingErrors = emptyList(),
            )

        val skippedPermissions = mutableListOf<RequiredPermission>()
        val remainingErrors = mutableListOf<String>()

        val brightnessReady = snapshot.brightnessModified &&
            snapshot.originalBrightness != null &&
            snapshot.originalBrightnessMode != null
        val restoredBrightness = restoreSettingIfModified(
            shouldRestore = brightnessReady,
            hasPermission = systemSettingsGateway.hasWriteSettingsPermission(),
            requiredPermission = RequiredPermission.WRITE_SETTINGS_BRIGHTNESS,
            failureLabel = "system brightness",
            skippedPermissions = skippedPermissions,
            remainingErrors = remainingErrors,
            restoreAction = {
                systemSettingsGateway.restoreBrightness(
                    BrightnessState(
                        mode = requireNotNull(snapshot.originalBrightnessMode),
                        level = requireNotNull(snapshot.originalBrightness),
                    ),
                )
            },
        )

        val dndReady = snapshot.dndModified && snapshot.originalDndFilter != null
        val restoredDnd = restoreSettingIfModified(
            shouldRestore = dndReady,
            hasPermission = dndControllerGateway.hasPolicyAccess(),
            requiredPermission = RequiredPermission.NOTIFICATION_POLICY_DND,
            failureLabel = "Do Not Disturb filter",
            skippedPermissions = skippedPermissions,
            remainingErrors = remainingErrors,
            restoreAction = {
                dndControllerGateway.restoreInterruptionFilter(
                    requireNotNull(snapshot.originalDndFilter),
                )
            },
        )

        val advancedOutcome = runCatchingNonCancellation {
            advancedStateRestorer.restoreFromSnapshot(snapshot)
        }.getOrElse { throwable ->
            AdvancedRestoreOutcome(
                errors = listOf(
                    "Advanced restore error: ${throwable.message ?: throwable::class.simpleName}",
                ),
            )
        }
        remainingErrors += advancedOutcome.errors

        reversibleStateRepository.markRestored()

        RestoreResult(
            hadPendingSnapshot = true,
            restoredBrightness = restoredBrightness,
            restoredDnd = restoredDnd,
            advancedOutcome = advancedOutcome,
            skippedPermissions = skippedPermissions.distinct(),
            remainingErrors = remainingErrors.toList(),
        )
    }

    private suspend fun restoreSettingIfModified(
        shouldRestore: Boolean,
        hasPermission: Boolean,
        requiredPermission: RequiredPermission,
        failureLabel: String,
        skippedPermissions: MutableList<RequiredPermission>,
        remainingErrors: MutableList<String>,
        restoreAction: suspend () -> Boolean,
    ): Boolean {
        if (!shouldRestore) {
            return false
        }
        if (!hasPermission) {
            skippedPermissions += requiredPermission
            return false
        }
        val attempt = runCatchingNonCancellation { restoreAction() }
        return attempt.fold(
            onSuccess = { succeeded ->
                if (!succeeded) {
                    remainingErrors += "Failed to restore $failureLabel."
                }
                succeeded
            },
            onFailure = { throwable ->
                remainingErrors += "Failed to restore $failureLabel: " +
                    (throwable.message ?: throwable::class.simpleName)
                false
            },
        )
    }
}
