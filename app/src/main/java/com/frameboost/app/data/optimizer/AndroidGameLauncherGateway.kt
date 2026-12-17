package com.frameboost.app.data.optimizer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.frameboost.app.domain.optimizer.GameLauncherGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android [PackageManager]-backed implementation of [GameLauncherGateway] that
 * resolves and launches the target package's main activity cleanly.
 */
@Singleton
class AndroidGameLauncherGateway @Inject constructor(
    @ApplicationContext private val context: Context,
) : GameLauncherGateway {

    override suspend fun launchGame(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return false
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
