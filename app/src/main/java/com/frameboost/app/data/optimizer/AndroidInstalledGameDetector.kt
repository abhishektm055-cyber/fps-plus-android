package com.frameboost.app.data.optimizer

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.domain.optimizer.InstalledGameDetector
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android [PackageManager]-backed [InstalledGameDetector] using `<queries>`
 * `ACTION_MAIN` / `CATEGORY_LAUNCHER` discovery.
 */
@Singleton
class AndroidInstalledGameDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : InstalledGameDetector {

    override suspend fun detectInstalledGames(): List<DetectedGameApp> = withContext(dispatchers.io) {
        scanLaunchableApps(gamesOnly = true)
    }

    override suspend fun listAllLaunchableApps(): List<DetectedGameApp> = withContext(dispatchers.io) {
        scanLaunchableApps(gamesOnly = false)
    }

    private fun scanLaunchableApps(gamesOnly: Boolean): List<DetectedGameApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val discovered = LinkedHashMap<String, DetectedGameApp>()
        for (resolveInfo in activities) {
            val ai = resolveInfo.activityInfo ?: continue
            val appInfo = ai.applicationInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (pkg == context.packageName || discovered.containsKey(pkg)) continue
            if (gamesOnly && !isGameApp(appInfo)) continue
            if (!gamesOnly && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && !isGameApp(appInfo)) {
                continue
            }

            val label = try {
                resolveInfo.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            } catch (_: Exception) {
                pkg
            }
            discovered[pkg] = DetectedGameApp(packageName = pkg, displayName = label)
        }
        return discovered.values.sortedBy { it.displayName.lowercase() }
    }

    private fun isGameApp(info: ApplicationInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && info.category == ApplicationInfo.CATEGORY_GAME) {
            return true
        }
        @Suppress("DEPRECATION")
        return (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    }
}
