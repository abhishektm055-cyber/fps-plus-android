package com.frameboost.app.data.optimizer

import android.app.NotificationManager
import android.content.Context
import com.frameboost.app.domain.optimizer.DndControllerGateway
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android [NotificationManager]-backed implementation of [DndControllerGateway]
 * for inspecting policy access and toggling Do Not Disturb safely.
 */
@Singleton
class AndroidDndControllerGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : DndControllerGateway {

    override fun hasPolicyAccess(): Boolean =
        try {
            notificationManager()?.isNotificationPolicyAccessGranted == true
        } catch (_: Exception) {
            false
        }

    override suspend fun getCurrentInterruptionFilter(): Int? = withContext(dispatchers.io) {
        try {
            notificationManager()?.currentInterruptionFilter
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun enableGamingDnd(): Boolean =
        setInterruptionFilterSafely(NotificationManager.INTERRUPTION_FILTER_PRIORITY)

    override suspend fun restoreInterruptionFilter(filter: Int): Boolean {
        if (filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
            return false
        }
        return setInterruptionFilterSafely(filter)
    }

    private suspend fun setInterruptionFilterSafely(filter: Int): Boolean =
        withContext(dispatchers.io) {
            val manager = notificationManager() ?: return@withContext false
            val accessGranted = try {
                manager.isNotificationPolicyAccessGranted
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                false
            }
            if (!accessGranted) return@withContext false

            try {
                manager.setInterruptionFilter(filter)
                true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SecurityException) {
                false
            } catch (_: Exception) {
                false
            }
        }

    private fun notificationManager(): NotificationManager? =
        try {
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        } catch (_: Exception) {
            null
        }
}
