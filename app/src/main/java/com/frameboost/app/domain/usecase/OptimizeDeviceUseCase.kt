package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.OptimizationReport
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.TweakOutcome
import com.frameboost.app.domain.optimizer.DeviceConditionGateway
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.domain.optimizer.StorageInspectorGateway
import com.frameboost.app.domain.optimizer.SystemSettingsGateway
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.ReversibleStateRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

/**
 * Executes pre-launch device optimization for a target game while guaranteeing:
 * 1. Original brightness and DND filter values are captured and persisted via
 *    [ReversibleStateRepository.saveSnapshot] BEFORE any reversible tweak executes.
 * 2. Modification flags (`dndModified`, `brightnessModified`) are marked when
 *    applying and rolled back immediately if a mutator returns `false` or throws.
 * 3. Missing permissions are recorded gracefully in [OptimizationReport.missingPermissions]
 *    with [TweakOutcome.SKIPPED_PERMISSION_DENIED] instead of crashing.
 * 4. Reported metrics (RAM freed, cache cleared, prompts) reflect measured values only.
 */
class OptimizeDeviceUseCase internal constructor(
    private val gameProfileRepository: GameProfileRepository,
    private val settingsRepository: SettingsRepository,
    private val reversibleStateRepository: ReversibleStateRepository,
    private val memoryOptimizerGateway: MemoryOptimizerGateway,
    private val storageInspectorGateway: StorageInspectorGateway,
    private val systemSettingsGateway: SystemSettingsGateway,
    private val dndControllerGateway: DndControllerGateway,
    private val deviceConditionGateway: DeviceConditionGateway,
    private val dispatcherProvider: DispatcherProvider,
    private val clockMillis: () -> Long,
    private val sessionIdGenerator: () -> String,
    private val postTrimSettleDelayMs: Long,
    private val settleDelay: suspend (Long) -> Unit,
) {

    @Inject
    constructor(
        gameProfileRepository: GameProfileRepository,
        settingsRepository: SettingsRepository,
        reversibleStateRepository: ReversibleStateRepository,
        memoryOptimizerGateway: MemoryOptimizerGateway,
        storageInspectorGateway: StorageInspectorGateway,
        systemSettingsGateway: SystemSettingsGateway,
        dndControllerGateway: DndControllerGateway,
        deviceConditionGateway: DeviceConditionGateway,
        dispatcherProvider: DispatcherProvider,
    ) : this(
        gameProfileRepository = gameProfileRepository,
        settingsRepository = settingsRepository,
        reversibleStateRepository = reversibleStateRepository,
        memoryOptimizerGateway = memoryOptimizerGateway,
        storageInspectorGateway = storageInspectorGateway,
        systemSettingsGateway = systemSettingsGateway,
        dndControllerGateway = dndControllerGateway,
        deviceConditionGateway = deviceConditionGateway,
        dispatcherProvider = dispatcherProvider,
        clockMillis = System::currentTimeMillis,
        sessionIdGenerator = { UUID.randomUUID().toString() },
        postTrimSettleDelayMs = DEFAULT_POST_TRIM_SETTLE_DELAY_MS,
        settleDelay = { millis -> delay(millis) },
    )

    /**
     * Optimizes the device for [packageName] ([gameName]) and returns an honest [OptimizationReport].
     */
    suspend operator fun invoke(
        packageName: String,
        gameName: String,
    ): OptimizationReport = withContext(dispatcherProvider.io) {
        val storedProfile = gameProfileRepository.getProfile(packageName)
        val appSettings = settingsRepository.getSettings()
        val resolvedName = gameName.ifBlank {
            storedProfile?.displayName?.takeIf { it.isNotBlank() } ?: packageName
        }
        val effectiveProfile = storedProfile ?: GameProfile(
            packageName = packageName,
            displayName = resolvedName,
            profile = PerformanceProfile.BALANCED,
        )

        val sessionId = sessionIdGenerator()
        val capturedAtMillis = clockMillis()

        val ownCacheClearedKb = runCatchingNonCancellation {
            storageInspectorGateway.clearOwnCache()
        }.getOrDefault(0L).coerceAtLeast(0L)
        val storageHealth = storageInspectorGateway.getStorageHealth()

        // Capture original system state BEFORE applying any reversible setting changes.
        val originalBrightness = runCatchingNonCancellation {
            systemSettingsGateway.getCurrentBrightness()
        }.getOrNull()
        val originalDndFilter = runCatchingNonCancellation {
            dndControllerGateway.getCurrentInterruptionFilter()
        }.getOrNull()

        reversibleStateRepository.saveSnapshot(
            ReversibleStateSnapshot(
                sessionId = sessionId,
                packageName = packageName,
                capturedAtMillis = capturedAtMillis,
                restorePending = true,
                originalBrightnessMode = originalBrightness?.mode,
                originalBrightness = originalBrightness?.level,
                brightnessModified = false,
                originalDndFilter = originalDndFilter,
                dndModified = false,
            ),
        )

        val missingPermissions = mutableListOf<RequiredPermission>()

        val dndOutcome = applyReversibleTweak(
            requested = effectiveProfile.effectiveEnableDnd(),
            hasPermission = dndControllerGateway.hasPolicyAccess(),
            permission = RequiredPermission.NOTIFICATION_POLICY_DND,
            missingPermissions = missingPermissions,
            markModified = { modified ->
                reversibleStateRepository.updateSnapshot { it.copy(dndModified = modified) }
            },
            applyChange = { dndControllerGateway.enableGamingDnd() },
        )

        val targetBrightness = effectiveProfile.effectiveBrightness()
        val brightnessOutcome = applyReversibleTweak(
            requested = targetBrightness != null,
            hasPermission = systemSettingsGateway.hasWriteSettingsPermission(),
            permission = RequiredPermission.WRITE_SETTINGS_BRIGHTNESS,
            missingPermissions = missingPermissions,
            markModified = { modified ->
                reversibleStateRepository.updateSnapshot { it.copy(brightnessModified = modified) }
            },
            applyChange = {
                systemSettingsGateway.applyBrightness(requireNotNull(targetBrightness))
            },
        )

        if (effectiveProfile.effectiveAutoOverlay(appSettings.overlayEnabled)) {
            if (!deviceConditionGateway.hasOverlayPermission()) {
                missingPermissions += RequiredPermission.OVERLAY_SYSTEM_ALERT_WINDOW
            }
            if (!deviceConditionGateway.hasPostNotificationsPermission()) {
                missingPermissions += RequiredPermission.POST_NOTIFICATIONS
            }
        }

        val ramBeforeMb = runCatchingNonCancellation {
            memoryOptimizerGateway.getAvailableRamMb()
        }.getOrDefault(0).coerceAtLeast(0)

        val processesTrimmedCount: Int
        val ramAfterMb: Int
        if (effectiveProfile.effectiveKillBackgroundApps()) {
            processesTrimmedCount = runCatchingNonCancellation {
                memoryOptimizerGateway.killEligibleBackgroundProcesses(setOf(packageName))
            }.getOrDefault(0).coerceAtLeast(0)
            if (processesTrimmedCount > 0 && postTrimSettleDelayMs > 0L) {
                settleDelay(postTrimSettleDelayMs)
            }
            ramAfterMb = runCatchingNonCancellation {
                memoryOptimizerGateway.getAvailableRamMb()
            }.getOrDefault(ramBeforeMb).coerceAtLeast(0)
        } else {
            processesTrimmedCount = 0
            ramAfterMb = ramBeforeMb
        }

        val ramFreedMb = (ramAfterMb - ramBeforeMb).coerceAtLeast(0)
        val userPrompts = SystemPromptFactory.createPrompts(
            storageHealth = storageHealth,
            batterySaverActive = deviceConditionGateway.isBatterySaverEnabled(),
            backgroundSyncActive = deviceConditionGateway.isMasterSyncEnabled(),
        )

        OptimizationReport(
            sessionId = sessionId,
            packageName = packageName,
            gameName = resolvedName,
            profileUsed = effectiveProfile.profile,
            ramBeforeMb = ramBeforeMb,
            ramAfterMb = ramAfterMb,
            ramFreedMb = ramFreedMb,
            processesTrimmedCount = processesTrimmedCount,
            ownCacheClearedKb = ownCacheClearedKb,
            storageHealth = storageHealth,
            dndOutcome = dndOutcome,
            brightnessOutcome = brightnessOutcome,
            keepScreenOnRequested = effectiveProfile.effectiveKeepScreenOn(),
            missingPermissions = missingPermissions.distinct(),
            userPrompts = userPrompts,
            executedAtMillis = clockMillis(),
        )
    }

    private suspend fun applyReversibleTweak(
        requested: Boolean,
        hasPermission: Boolean,
        permission: RequiredPermission,
        missingPermissions: MutableList<RequiredPermission>,
        markModified: suspend (Boolean) -> Unit,
        applyChange: suspend () -> Boolean,
    ): TweakOutcome {
        if (!requested) {
            return TweakOutcome.SKIPPED_BY_PROFILE
        }
        if (!hasPermission) {
            missingPermissions += permission
            return TweakOutcome.SKIPPED_PERMISSION_DENIED
        }

        markModified(true)
        val applied = runCatchingNonCancellation { applyChange() }.getOrDefault(false)
        if (!applied) {
            markModified(false)
            return TweakOutcome.FAILED
        }
        return TweakOutcome.APPLIED
    }

    companion object {
        const val DEFAULT_POST_TRIM_SETTLE_DELAY_MS: Long = 250L
    }
}
