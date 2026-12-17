package com.frameboost.app.data.optimizer

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android framework-backed [MemoryOptimizerGateway] that reads live memory
 * availability from [ActivityManager.MemoryInfo] and performs best-effort,
 * non-root background process trimming for eligible user packages.
 */
@Singleton
class AndroidMemoryOptimizerGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : MemoryOptimizerGateway {

    override suspend fun getAvailableRamMb(): Int = withContext(dispatchers.io) {
        bytesToMb(readMemoryInfo()?.availMem ?: 0L)
    }

    override suspend fun getTotalRamMb(): Int = withContext(dispatchers.io) {
        bytesToMb(readMemoryInfo()?.totalMem ?: 0L)
    }

    override suspend fun killEligibleBackgroundProcesses(excludePackages: Set<String>): Int =
        withContext(dispatchers.io) {
            val activityManager = activityManager() ?: return@withContext 0
            val packageManager = context.packageManager

            val excluded = HashSet<String>(excludePackages.size + 2).apply {
                addAll(excludePackages)
                add(context.packageName)
                resolveHomeLauncherPackage(packageManager)?.let(::add)
            }

            val candidates = LinkedHashMap<String, ApplicationInfo?>()

            val runningProcesses = try {
                activityManager.runningAppProcesses.orEmpty()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                emptyList()
            }
            for (process in runningProcesses) {
                val pkgList = process.pkgList ?: continue
                for (pkg in pkgList) {
                    if (!pkg.isNullOrBlank() && pkg !in excluded && !candidates.containsKey(pkg)) {
                        candidates[pkg] = null
                    }
                }
            }

            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val launchableApps = try {
                queryIntentActivitiesCompat(packageManager, launcherIntent)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                emptyList()
            }
            for (resolveInfo in launchableApps) {
                val activityInfo = resolveInfo.activityInfo ?: continue
                val pkg = activityInfo.packageName
                if (!pkg.isNullOrBlank() && pkg !in excluded) {
                    candidates.putIfAbsent(pkg, activityInfo.applicationInfo)
                }
            }

            var attemptedCount = 0
            for ((pkg, cachedAppInfo) in candidates) {
                val appInfo = cachedAppInfo ?: getApplicationInfoCompat(packageManager, pkg) ?: continue
                if (!isEligibleUserApp(appInfo)) continue

                try {
                    activityManager.killBackgroundProcesses(pkg)
                    attemptedCount++
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: SecurityException) {
                    // Caller lacks KILL_BACKGROUND_PROCESSES or OS denied trimming for this package.
                } catch (_: Exception) {
                    // Best-effort process cleanup must not interrupt game launch.
                }
            }

            attemptedCount
        }

    private fun activityManager(): ActivityManager? =
        try {
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        } catch (_: Exception) {
            null
        }

    private fun readMemoryInfo(): ActivityManager.MemoryInfo? {
        val manager = activityManager() ?: return null
        return try {
            ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveHomeLauncherPackage(packageManager: PackageManager): String? =
        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.resolveActivity(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolveInfo?.activityInfo?.packageName?.takeIf { it.isNotBlank() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }

    private fun queryIntentActivitiesCompat(
        packageManager: PackageManager,
        intent: Intent,
    ) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.queryIntentActivities(
            intent,
            PackageManager.ResolveInfoFlags.of(0L),
        )
    } else {
        @Suppress("DEPRECATION")
        packageManager.queryIntentActivities(intent, 0)
    }

    private fun getApplicationInfoCompat(
        packageManager: PackageManager,
        packageName: String,
    ): ApplicationInfo? =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }

    private fun isEligibleUserApp(appInfo: ApplicationInfo): Boolean =
        (appInfo.flags and DISALLOWED_APP_FLAGS) == 0

    private fun bytesToMb(bytes: Long): Int =
        (bytes / BYTES_PER_MB).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    private companion object {
        const val BYTES_PER_MB: Long = 1024L * 1024L
        const val DISALLOWED_APP_FLAGS: Int =
            ApplicationInfo.FLAG_SYSTEM or
                ApplicationInfo.FLAG_PERSISTENT or
                ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
    }
}
