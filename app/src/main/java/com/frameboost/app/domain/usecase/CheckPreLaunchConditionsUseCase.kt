package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Inspects storage health, Battery Saver, master background sync, and runtime
 * permission status prior to launch, emitting honest advisory prompts without
 * silently altering user settings.
 */
class CheckPreLaunchConditionsUseCase @Inject constructor(
    private val storageInspectorGateway: StorageInspectorGateway,
    private val deviceConditionGateway: DeviceConditionGateway,
    private val systemSettingsGateway: SystemSettingsGateway,
    private val dndControllerGateway: DndControllerGateway,
    private val dispatcherProvider: DispatcherProvider,
) {

    /**
     * Reads current pre-launch device conditions on [DispatcherProvider.io].
     */
    suspend operator fun invoke(): PreLaunchConditions = withContext(dispatcherProvider.io) {
        val storageHealth = storageInspectorGateway.getStorageHealth()
        val batterySaverActive = deviceConditionGateway.isBatterySaverEnabled()
        val backgroundSyncActive = deviceConditionGateway.isMasterSyncEnabled()
        val hasDndAccess = dndControllerGateway.hasPolicyAccess()
        val hasWriteSettingsAccess = systemSettingsGateway.hasWriteSettingsPermission()
        val hasOverlayAccess = deviceConditionGateway.hasOverlayPermission()
        val hasPostNotificationsAccess = deviceConditionGateway.hasPostNotificationsPermission()

        PreLaunchConditions(
            storageHealth = storageHealth,
            batterySaverActive = batterySaverActive,
            backgroundSyncActive = backgroundSyncActive,
            hasDndAccess = hasDndAccess,
            hasWriteSettingsAccess = hasWriteSettingsAccess,
            hasOverlayAccess = hasOverlayAccess,
            hasPostNotificationsAccess = hasPostNotificationsAccess,
            prompts = SystemPromptFactory.createPrompts(
                storageHealth = storageHealth,
                batterySaverActive = batterySaverActive,
                backgroundSyncActive = backgroundSyncActive,
            ),
        )
    }
}
