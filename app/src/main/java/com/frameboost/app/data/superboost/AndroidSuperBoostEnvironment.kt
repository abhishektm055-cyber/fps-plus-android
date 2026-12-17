package com.frameboost.app.data.superboost

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.LruCache
import android.view.inputmethod.InputMethodManager
import com.frameboost.app.util.MemoryPressureRegistry
import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.domain.superboost.AppCandidate
import com.frameboost.app.domain.superboost.InstalledAppSummary
import com.frameboost.app.domain.superboost.PackageNameSanitizer
import com.frameboost.app.domain.superboost.SuperBoostEnvironment
import com.frameboost.app.domain.superboost.SystemProtectedRoles
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android / Shizuku implementation of [SuperBoostEnvironment].
 */
@Singleton
class AndroidSuperBoostEnvironment @Inject constructor(
    @ApplicationContext private val context: Context,
    private val memoryOptimizerGateway: MemoryOptimizerGateway,
    private val gameProfileRepository: GameProfileRepository,
    private val shizukuGateway: ShizukuGateway,
    private val shellExecutor: ShellExecutor,
    private val dispatchers: DispatcherProvider,
) : SuperBoostEnvironment {

    private data class CachedPackageFlags(
        val isUserInstalled: Boolean,
        val isPersistent: Boolean,
        val isManifestGame: Boolean,
    )

    private data class StaticRolesSnapshot(
        val defaultLauncher: String?,
        val enabledImes: Set<String>,
        val defaultDialer: String?,
        val defaultSms: String?,
        val capturedAtElapsedMs: Long,
    )

    private val packageFlagsCache = LruCache<String, CachedPackageFlags>(PACKAGE_FLAGS_CACHE_MAX)

    @Volatile
    private var cachedStaticRoles: StaticRolesSnapshot? = null

    init {
        MemoryPressureRegistry.registerTrimListener { level ->
            if (MemoryPressureRegistry.shouldEvictAll(level)) {
                packageFlagsCache.evictAll()
                cachedStaticRoles = null
            }
        }
    }

    override suspend fun readMemorySnapshot(): Pair<Int, Int> {
        val avail = memoryOptimizerGateway.getAvailableRamMb()
        val total = memoryOptimizerGateway.getTotalRamMb()
        return avail to total
    }

    override suspend fun readCandidatePackages(): List<AppCandidate> = withContext(dispatchers.io) {
        val pm = context.packageManager
        val discovered = LinkedHashMap<String, ApplicationInfo?>()

        // When Shizuku is granted, `ps -A -o ARGS` lists all actually running processes with
        // full package names (unlike `-o NAME` which truncates Linux comm to 15 chars). Target
        // only running packages so Deep `am force-stop` does not waste time or report stopped apps.
        val shellRunning = if (shizukuGateway.connectionState.value == ShizukuConnectionState.GRANTED) {
            val psRes = shellExecutor.execute("ps -A -o ARGS")
            if (psRes.isSuccess) {
                AudioPlaybackParser.parseRunningPackagesFromShell(psRes.stdout)
            } else {
                emptySet()
            }
        } else {
            emptySet()
        }

        if (shellRunning.isNotEmpty()) {
            for (pkg in shellRunning) {
                discovered.putIfAbsent(pkg, null)
            }
        } else {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val running = try {
                am?.runningAppProcesses.orEmpty()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                emptyList()
            }
            for (proc in running) {
                for (pkg in proc.pkgList.orEmpty()) {
                    if (!pkg.isNullOrBlank()) {
                        discovered.putIfAbsent(pkg, null)
                    }
                }
            }

            // Launchable apps visible under <queries> ACTION_MAIN + CATEGORY_LAUNCHER
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = queryIntentActivitiesCompat(pm, launcherIntent)
            for (resolveInfo in activities) {
                val ai = resolveInfo.activityInfo ?: continue
                val pkg = ai.packageName
                if (!pkg.isNullOrBlank()) {
                    discovered.putIfAbsent(pkg, ai.applicationInfo)
                }
            }
        }

        discovered.mapNotNull { (pkg, cachedInfo) ->
            val cachedFlags = packageFlagsCache.get(pkg)
            val flags = if (cachedFlags != null) {
                cachedFlags
            } else {
                val info = cachedInfo ?: getApplicationInfoCompat(pm, pkg) ?: return@mapNotNull null
                computeAndCacheFlags(pkg, info)
            }
            AppCandidate(
                packageName = pkg,
                isUserInstalled = flags.isUserInstalled,
                isPersistent = flags.isPersistent,
            )
        }
    }

    override suspend fun readProtectedRoles(useShizuku: Boolean): SystemProtectedRoles =
        withContext(dispatchers.io) {
            val pm = context.packageManager
            val staticRoles = getOrRefreshStaticRoles(pm)
            val defaultLauncher = staticRoles.defaultLauncher
            val enabledImes = staticRoles.enabledImes
            val defaultDialer = staticRoles.defaultDialer
            val defaultSms = staticRoles.defaultSms

            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val audioMode = try {
                audioManager?.mode ?: AudioManager.MODE_NORMAL
            } catch (_: Exception) {
                AudioManager.MODE_NORMAL
            }
            val inCallByMode = audioMode == AudioManager.MODE_IN_CALL ||
                audioMode == AudioManager.MODE_IN_COMMUNICATION ||
                audioMode == AudioManager.MODE_RINGTONE

            val activeAudioPackages = if (useShizuku && shizukuGateway.connectionState.value == ShizukuConnectionState.GRANTED) {
                val mediaOut = shellExecutor.execute("dumpsys media_session", timeoutMs = 2_500L).stdout
                val audioOut = shellExecutor.execute("dumpsys audio", timeoutMs = 2_500L).stdout
                AudioPlaybackParser.parseActiveAudioPackages(audioOut, mediaOut)
            } else {
                emptySet()
            }

            SystemProtectedRoles(
                defaultLauncher = defaultLauncher,
                enabledImes = enabledImes,
                defaultDialer = defaultDialer,
                defaultSms = defaultSms,
                isInCall = inCallByMode,
                activeAudioPackages = activeAudioPackages,
            )
        }

    override suspend fun readRunningPackages(useShizuku: Boolean): Set<String> =
        withContext(dispatchers.io) {
            val running = LinkedHashSet<String>()
            if (useShizuku && shizukuGateway.connectionState.value == ShizukuConnectionState.GRANTED) {
                val res = shellExecutor.execute("ps -A -o ARGS", timeoutMs = 2_500L)
                if (res.isSuccess) {
                    running += AudioPlaybackParser.parseRunningPackagesFromShell(res.stdout)
                }
            }
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val procList = try {
                am?.runningAppProcesses.orEmpty()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                emptyList()
            }
            for (proc in procList) {
                for (pkg in proc.pkgList.orEmpty()) {
                    if (!pkg.isNullOrBlank()) {
                        running += pkg
                    }
                }
            }
            running
        }

    override suspend fun killStandard(packageName: String): Boolean = withContext(dispatchers.io) {
        if (!PackageNameSanitizer.isValidPackageName(packageName)) return@withContext false
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return@withContext false
        try {
            am.killBackgroundProcesses(packageName)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun forceStopDeep(packageName: String): Boolean = withContext(dispatchers.io) {
        val cmd = PackageNameSanitizer.buildForceStopCommand(packageName) ?: return@withContext false
        val result = shellExecutor.execute(cmd, timeoutMs = 3_000L)
        result.isSuccess
    }

    override suspend fun isGamePackage(packageName: String?): Boolean = withContext(dispatchers.io) {
        if (packageName.isNullOrBlank() || packageName == context.packageName) return@withContext false
        if (gameProfileRepository.getProfile(packageName) != null) return@withContext true

        val cached = packageFlagsCache.get(packageName)
        if (cached != null) return@withContext cached.isManifestGame

        val info = getApplicationInfoCompat(context.packageManager, packageName) ?: return@withContext false
        return@withContext computeAndCacheFlags(packageName, info).isManifestGame
    }

    private fun computeAndCacheFlags(
        pkg: String,
        info: ApplicationInfo,
    ): CachedPackageFlags {
        val isManifestGame = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && info.category == ApplicationInfo.CATEGORY_GAME) ||
            @Suppress("DEPRECATION") ((info.flags and ApplicationInfo.FLAG_IS_GAME) != 0)
        return CachedPackageFlags(
            isUserInstalled = (info.flags and DISALLOWED_SYSTEM_FLAGS) == 0,
            isPersistent = (info.flags and ApplicationInfo.FLAG_PERSISTENT) != 0,
            isManifestGame = isManifestGame,
        ).also { packageFlagsCache.put(pkg, it) }
    }

    private fun getOrRefreshStaticRoles(pm: PackageManager): StaticRolesSnapshot {
        val now = SystemClock.elapsedRealtime()
        val existing = cachedStaticRoles
        if (existing != null && (now - existing.capturedAtElapsedMs) in 0L until STATIC_ROLES_TTL_MS) {
            return existing
        }
        return StaticRolesSnapshot(
            defaultLauncher = resolveDefaultLauncher(pm),
            enabledImes = resolveEnabledImes(),
            defaultDialer = resolveDefaultDialer(),
            defaultSms = resolveDefaultSms(),
            capturedAtElapsedMs = now,
        ).also { cachedStaticRoles = it }
    }

    override suspend fun listInstalledUserApps(protectedDefaults: Set<String>): List<InstalledAppSummary> =
        withContext(dispatchers.io) {
            val pm = context.packageManager
            val roles = readProtectedRoles(useShizuku = false)
            val criticalSet = buildSet {
                addAll(protectedDefaults)
                add(context.packageName)
                add("moe.shizuku.privileged.api")
                roles.defaultLauncher?.let(::add)
                roles.defaultDialer?.let(::add)
                roles.defaultSms?.let(::add)
                addAll(roles.enabledImes)
            }

            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = queryIntentActivitiesCompat(pm, launcherIntent)
            val seen = LinkedHashMap<String, InstalledAppSummary>()
            for (resolveInfo in activities) {
                val ai = resolveInfo.activityInfo ?: continue
                val appInfo = ai.applicationInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (pkg == context.packageName || seen.containsKey(pkg)) continue
                val isUserInstalled = (appInfo.flags and DISALLOWED_SYSTEM_FLAGS) == 0
                if (!isUserInstalled && pkg !in protectedDefaults) continue

                val label = try {
                    resolveInfo.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                } catch (_: Exception) {
                    pkg
                }
                seen[pkg] = InstalledAppSummary(
                    packageName = pkg,
                    label = label,
                    isProtectedByDefaultRole = pkg in criticalSet,
                )
            }
            seen.values.sortedBy { it.label.lowercase() }
        }

    private fun resolveDefaultLauncher(pm: PackageManager): String? = try {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(home, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        }
        info?.activityInfo?.packageName?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    private fun resolveEnabledImes(): Set<String> = try {
        val pkgs = LinkedHashSet<String>()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.enabledInputMethodList.orEmpty().forEach { info ->
            if (!info.packageName.isNullOrBlank()) pkgs += info.packageName
        }
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')
            ?.takeIf { it.isNotBlank() }
            ?.let { pkgs += it }
        pkgs
    } catch (_: Exception) {
        emptySet()
    }

    private fun resolveDefaultDialer(): String? = try {
        (context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)
            ?.defaultDialerPackage
            ?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    private fun resolveDefaultSms(): String? = try {
        Telephony.Sms.getDefaultSmsPackage(context)?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    private fun queryIntentActivitiesCompat(pm: PackageManager, intent: Intent) = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun getApplicationInfoCompat(pm: PackageManager, packageName: String): ApplicationInfo? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, 0)
        }
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val PACKAGE_FLAGS_CACHE_MAX = 256
        const val STATIC_ROLES_TTL_MS = 120_000L
        const val DISALLOWED_SYSTEM_FLAGS: Int =
            ApplicationInfo.FLAG_SYSTEM or
                ApplicationInfo.FLAG_PERSISTENT or
                ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
    }
}
