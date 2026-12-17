package com.frameboost.app.domain.usecase

import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.SystemPrompt
import com.frameboost.app.domain.model.SystemPromptType
import kotlinx.coroutines.CancellationException
import java.util.Locale

/**
 * Shared non-mutating advisory prompt builder used by pre-launch checks and
 * device optimization reports so user-facing warnings remain strictly honest.
 */
internal object SystemPromptFactory {

    /**
     * Emits advisory prompts for active system conditions that affect gaming
     * performance without silently mutating user-controlled system toggles.
     */
    fun createPrompts(
        storageHealth: StorageHealth,
        batterySaverActive: Boolean,
        backgroundSyncActive: Boolean,
    ): List<SystemPrompt> = buildList {
        if (batterySaverActive) {
            add(
                SystemPrompt(
                    type = SystemPromptType.BATTERY_SAVER_ACTIVE,
                    title = "Android Battery Saver is active",
                    message = "System Battery Saver limits CPU clocks and frame pacing. " +
                        "FPS + does not disable it automatically—turn it off in " +
                        "system settings for full performance.",
                    actionLabel = "Open Battery Settings",
                ),
            )
        }
        if (backgroundSyncActive) {
            add(
                SystemPrompt(
                    type = SystemPromptType.BACKGROUND_SYNC_ACTIVE,
                    title = "Auto-sync is enabled",
                    message = "Background account sync can wake CPU and network during " +
                        "gameplay. FPS + will not alter sync silently—you can pause " +
                        "it in Accounts settings.",
                    actionLabel = "Open Sync Settings",
                ),
            )
        }
        val lowStorage = storageHealth.isLowStorage ||
            (storageHealth.totalBytes > 0L &&
                storageHealth.freePercent < StorageHealth.LOW_STORAGE_THRESHOLD_PERCENT)
        if (lowStorage) {
            val formattedPercent = String.format(
                Locale.US,
                "%.1f",
                storageHealth.freePercent.coerceIn(0.0f, 100.0f),
            )
            add(
                SystemPrompt(
                    type = SystemPromptType.LOW_STORAGE_WARNING,
                    title = "Low storage space (<15% free)",
                    message = "Only $formattedPercent% free storage remains. Low free " +
                        "space can slow flash I/O and shader caching—consider freeing " +
                        "space before launching heavy games.",
                    actionLabel = "Manage Storage",
                ),
            )
        }
    }
}

/**
 * Runs [block] while always rethrowing coroutine [CancellationException].
 */
internal inline fun <T> runCatchingNonCancellation(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Throwable) {
        Result.failure(throwable)
    }
