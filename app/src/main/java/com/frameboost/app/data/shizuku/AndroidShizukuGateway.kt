package com.frameboost.app.data.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import com.frameboost.app.BuildConfig
import com.frameboost.app.domain.shizuku.ShellCommandResult
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import com.frameboost.app.shizuku.IShizukuShellService
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android Shizuku bridge managing binder lifecycle, runtime permissions, and
 * UserService binding with `DeadObjectException` recovery.
 */
@Singleton
class AndroidShizukuGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : ShizukuGateway, ShellExecutor {

    private val serviceMutex = Mutex()
    private val _connectionState = MutableStateFlow(ShizukuConnectionState.NOT_INSTALLED)
    override val connectionState: StateFlow<ShizukuConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var boundService: IShizukuShellService? = null

    @Volatile
    private var pendingBindDeferred: CompletableDeferred<IShizukuShellService?>? = null

    @Volatile
    private var lastFailedBindAtMillis: Long = Long.MIN_VALUE

    @Volatile
    private var hasActiveServiceBinding: Boolean = false

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShizukuShellUserService::class.java.name),
        )
            .daemon(true)
            .processNameSuffix(USER_SERVICE_PROCESS_SUFFIX)
            .tag(USER_SERVICE_TAG)
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = service?.let { IShizukuShellService.Stub.asInterface(it) }
            boundService = stub
            pendingBindDeferred?.complete(stub)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundService = null
            pendingBindDeferred?.complete(null)
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        clearBoundService()
        refreshState()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                if (grantResult != PackageManager.PERMISSION_GRANTED) {
                    clearBoundService()
                }
                refreshState()
            }
        }

    init {
        registerListenersSafely()
        refreshState()
    }

    override fun refreshState(): ShizukuConnectionState {
        val state = evaluateConnectionState()
        _connectionState.value = state
        if (state != ShizukuConnectionState.GRANTED) {
            boundService = null
        }
        return state
    }

    override fun requestPermission(): Boolean {
        val current = refreshState()
        if (current == ShizukuConnectionState.GRANTED) {
            return true
        }
        if (current != ShizukuConnectionState.PERMISSION_NEEDED) {
            return false
        }
        return try {
            if (Shizuku.isPreV11()) {
                false
            } else {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    override fun openShizukuApp(): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE_NAME)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(launchIntent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun execute(
        command: String,
        timeoutMs: Long,
    ): ShellCommandResult = withContext(dispatchers.io) {
        runWithServiceRetry(
            onUnavailable = { state ->
                ShellCommandResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    timedOut = false,
                    errorMessage = "Shizuku service unavailable ($state).",
                )
            },
            onError = { error ->
                ShellCommandResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    timedOut = false,
                    errorMessage = error,
                )
            },
        ) { service ->
            val bundle = service.executeCommand(command, timeoutMs)
            ShellCommandResult(
                exitCode = bundle.getInt(ShizukuShellUserService.KEY_EXIT_CODE, -1),
                stdout = bundle.getString(ShizukuShellUserService.KEY_STDOUT).orEmpty(),
                stderr = bundle.getString(ShizukuShellUserService.KEY_STDERR).orEmpty(),
                timedOut = bundle.getBoolean(ShizukuShellUserService.KEY_TIMED_OUT, false),
                errorMessage = bundle.getString(ShizukuShellUserService.KEY_ERROR_MESSAGE),
            )
        }
    }

    override suspend fun scheduleDisplayRevert(
        originalSize: String,
        originalDensity: Int,
        delayMs: Long,
    ): Boolean = withContext(dispatchers.io) {
        runWithServiceRetry(
            onUnavailable = { false },
            onError = { false },
        ) { service ->
            service.scheduleDisplayRevert(originalSize, originalDensity, delayMs)
            true
        }
    }

    override suspend fun cancelDisplayRevert(): Boolean = withContext(dispatchers.io) {
        val existing = boundService
        if (existing != null && existing.asBinder().isBinderAlive) {
            val directSuccess = try {
                existing.cancelDisplayRevert()
                true
            } catch (_: DeadObjectException) {
                clearBoundService()
                false
            } catch (_: RemoteException) {
                false
            }
            if (directSuccess) {
                return@withContext true
            }
        }
        runWithServiceRetry(
            onUnavailable = { false },
            onError = { false },
        ) { service ->
            service.cancelDisplayRevert()
            true
        }
    }

    override fun releaseShellServiceIfIdle() {
        val hadBound = hasActiveServiceBinding || boundService != null || pendingBindDeferred != null
        hasActiveServiceBinding = false
        clearBoundService()
        if (hadBound) {
            unbindQuietly(remove = true)
        }
    }

    private suspend fun <T> runWithServiceRetry(
        onUnavailable: (ShizukuConnectionState) -> T,
        onError: (String) -> T,
        block: (IShizukuShellService) -> T,
    ): T {
        val state = refreshState()
        if (state != ShizukuConnectionState.GRANTED) {
            return onUnavailable(state)
        }

        val firstService = ensureService() ?: return onUnavailable(refreshState())
        return try {
            block(firstService)
        } catch (_: DeadObjectException) {
            clearBoundService()
            val rebound = ensureService() ?: return onUnavailable(refreshState())
            try {
                block(rebound)
            } catch (retryError: Throwable) {
                if (retryError is DeadObjectException) {
                    clearBoundService()
                }
                onError("Shizuku binder call failed: ${retryError.message ?: retryError::class.java.simpleName}")
            }
        } catch (remote: RemoteException) {
            clearBoundService()
            onError("Shizuku remote error: ${remote.message ?: remote::class.java.simpleName}")
        } catch (t: Throwable) {
            onError("Shizuku execution error: ${t.message ?: t::class.java.simpleName}")
        }
    }

    private suspend fun ensureService(): IShizukuShellService? {
        val existing = boundService
        if (existing != null && existing.asBinder().isBinderAlive) {
            return existing
        }

        return serviceMutex.withLock {
            val current = boundService
            if (current != null && current.asBinder().isBinderAlive) {
                return@withLock current
            }
            if (refreshState() != ShizukuConnectionState.GRANTED) {
                return@withLock null
            }

            val now = android.os.SystemClock.elapsedRealtime()
            val lastFail = lastFailedBindAtMillis
            if (lastFail != Long.MIN_VALUE && (now - lastFail) in 0L until BIND_COOLDOWN_MS) {
                return@withLock null
            }

            unbindQuietly(remove = false)
            val deferred = CompletableDeferred<IShizukuShellService?>()
            pendingBindDeferred = deferred

            try {
                hasActiveServiceBinding = true
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            } catch (_: Throwable) {
                hasActiveServiceBinding = false
                lastFailedBindAtMillis = android.os.SystemClock.elapsedRealtime()
                pendingBindDeferred = null
                deferred.complete(null)
                return@withLock null
            }

            val resolved = withTimeoutOrNull(USER_SERVICE_BIND_TIMEOUT_MS) {
                deferred.await()
            }
            if (pendingBindDeferred === deferred) {
                pendingBindDeferred = null
            }
            if (resolved == null) {
                hasActiveServiceBinding = false
                lastFailedBindAtMillis = android.os.SystemClock.elapsedRealtime()
                unbindQuietly(remove = false)
            } else {
                lastFailedBindAtMillis = Long.MIN_VALUE
            }
            resolved
        }
    }

    private fun clearBoundService() {
        boundService = null
        pendingBindDeferred?.complete(null)
        pendingBindDeferred = null
    }

    private fun unbindQuietly(remove: Boolean = false) {
        try {
            Shizuku.unbindUserService(userServiceArgs, serviceConnection, remove)
        } catch (_: Throwable) {
            // Best-effort cleanup of stale service connections.
        }
    }

    private fun evaluateConnectionState(): ShizukuConnectionState {
        val binderAlive = safePingBinder()
        val installed = isShizukuInstalled()
        if (!installed && !binderAlive) {
            return ShizukuConnectionState.NOT_INSTALLED
        }
        if (!binderAlive) {
            return ShizukuConnectionState.NOT_RUNNING
        }
        return try {
            if (Shizuku.isPreV11()) {
                ShizukuConnectionState.PERMISSION_NEEDED
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuConnectionState.GRANTED
            } else {
                ShizukuConnectionState.PERMISSION_NEEDED
            }
        } catch (_: Throwable) {
            ShizukuConnectionState.NOT_RUNNING
        }
    }

    private fun safePingBinder(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    private fun isShizukuInstalled(): Boolean = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                SHIZUKU_PACKAGE_NAME,
                PackageManager.PackageInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(SHIZUKU_PACKAGE_NAME, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Throwable) {
        false
    }

    private fun registerListenersSafely() {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
            // Safe fallback if Shizuku static provider is unavailable in test hosts.
        }
    }

    companion object {
        const val SHIZUKU_PACKAGE_NAME = "moe.shizuku.privileged.api"
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1001
        private const val USER_SERVICE_BIND_TIMEOUT_MS = 5_000L
        private const val BIND_COOLDOWN_MS = 3_000L
        private const val USER_SERVICE_PROCESS_SUFFIX = "shizuku"
        private const val USER_SERVICE_TAG = "frameboost_shizuku_shell"
    }
}
