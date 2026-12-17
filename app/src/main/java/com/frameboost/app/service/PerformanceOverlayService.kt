package com.frameboost.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.frameboost.app.MainActivity
import com.frameboost.app.R
import com.frameboost.app.data.telemetry.ActiveSessionTelemetryAccumulator
import com.frameboost.app.data.telemetry.DisplayMetricsReader
import com.frameboost.app.data.telemetry.OverlayStateStore
import com.frameboost.app.data.telemetry.OverlayTelemetryPoller
import com.frameboost.app.data.telemetry.SessionCsvLogger
import com.frameboost.app.domain.model.OverlayMetricVisibility
import com.frameboost.app.domain.optimizer.SessionOptimizerCoordinator
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.domain.repository.SettingsRepository
import com.frameboost.app.domain.superboost.SuperBoostEngine
import com.frameboost.app.domain.superboost.SuperBoostEnvironment
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Android 14 `specialUse` foreground service hosting a lightweight, draggable
 * [ComposeView] overlay via [WindowManager] with 1-second telemetry polling
 * and optional 2-second CSV session logging.
 */
@AndroidEntryPoint
class PerformanceOverlayService : LifecycleService() {

    @Inject
    lateinit var overlayStateStore: OverlayStateStore

    @Inject
    lateinit var telemetryPoller: OverlayTelemetryPoller

    @Inject
    lateinit var csvLogger: SessionCsvLogger

    @Inject
    lateinit var sessionOptimizerCoordinator: SessionOptimizerCoordinator

    @Inject
    lateinit var dispatcherProvider: DispatcherProvider

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var superBoostEngine: SuperBoostEngine

    @Inject
    lateinit var superBoostEnvironment: SuperBoostEnvironment

    @Inject
    lateinit var gameProfileRepository: GameProfileRepository

    @Inject
    lateinit var sessionReportRepository: SessionReportRepository

    @Inject
    lateinit var displayMetricsReader: DisplayMetricsReader

    @Inject
    lateinit var shizukuGateway: com.frameboost.app.domain.shizuku.ShizukuGateway

    @Inject
    lateinit var shizukuTweaksController: com.frameboost.app.data.shizuku.ShizukuTweaksController

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val overlayLifecycleOwner = OverlayLifecycleOwner()

    private val sessionAccumulator = ActiveSessionTelemetryAccumulator()
    private var lastObservedPositionResetCount: Int? = null
    @Volatile
    private var latestGlobalSuperBoostEnabled: Boolean = false
    @Volatile
    private var latestThermalThresholdCelsius: Float = 42.0f

    private var isExpanded by mutableStateOf(false)
    private var pollingJob: Job? = null
    private var logToggleJob: Job? = null
    private var superBoostObserveJob: Job? = null
    private var superBoostLoopJob: Job? = null
    private var superBoostStateForwardJob: Job? = null
    @Volatile
    private var isSuperBoostEnabled: Boolean = false
    @Volatile
    private var activeSuperBoostGame: String? = null
    private var offSuperBoostGamePolls: Int = 0
    private var trackedGamePackage: String? = null
    private var isShuttingDown: Boolean = false
    private var hasReleasedOnTeardown: Boolean = false
    private var lastResolvedProfilePkg: String? = null
    private var lastResolvedProfileName: String? = null
    private var lastCheckedNonTargetPkg: String? = null
    private var lastCheckedNonTargetIsGame: Boolean = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        when (intent?.action) {
            ACTION_STOP -> {
                stopOverlayCleanly(restoreActiveSession = true)
                return START_NOT_STICKY
            }
        }

        val explicitTarget = intent?.getStringExtra(EXTRA_TARGET_PACKAGE)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (explicitTarget != null) {
            trackedGamePackage = explicitTarget
        }

        val expandedDefault = intent?.getBooleanExtra(EXTRA_EXPANDED_DEFAULT, false) ?: false
        if (overlayView == null) {
            isExpanded = expandedDefault
        }

        if (!Settings.canDrawOverlays(this)) {
            overlayStateStore.setRunning(
                running = false,
                error = "SYSTEM_ALERT_WINDOW permission not granted.",
            )
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundSafely()
        attachOverlayWindowIfNeeded()
        overlayStateStore.setRunning(running = true, error = null)
        observeCsvLoggingToggle()
        observeSuperBoostStateAndToggle()
        startTelemetryLoop()

        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Only auto-tear-down on task swipe if no tracked game session is active, or
        // let the foreground service continue while gaming until Stop / game exit.
    }

    override fun onDestroy() {
        tearDownInternal(restoreActiveSession = false)
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        createNotificationChannelIfNeeded()
        val notification = buildOverlayNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_overlay_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_overlay_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildOverlayNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, PerformanceOverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP_OVERLAY,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_overlay_title))
            .setContentText(getString(R.string.notification_overlay_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openPendingIntent)
            .addAction(
                0,
                getString(R.string.notification_action_stop_overlay),
                stopPendingIntent,
            )
            .build()
    }

    private fun attachOverlayWindowIfNeeded() {
        if (overlayView != null) {
            updateKeepScreenOnFlag()
            return
        }

        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: run {
            overlayStateStore.setRunning(running = false, error = "WindowManager unavailable.")
            stopSelf()
            return
        }
        windowManager = wm

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val keepScreenOn = sessionOptimizerCoordinator.activeSessionState.value?.keepScreenOnRequested == true
        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            if (keepScreenOn) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            baseFlags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = INITIAL_X_PX
            y = INITIAL_Y_PX
        }
        layoutParams = params

        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            overlayLifecycleOwner.attachTo(this)
            setContent {
                val state by overlayStateStore.serviceState.collectAsStateWithLifecycle()
                OverlayHudContent(
                    serviceState = state,
                    isExpanded = isExpanded,
                    onToggleExpanded = { isExpanded = !isExpanded },
                    onDrag = { dx, dy -> moveOverlayBy(dx, dy) },
                    onStopClick = { stopOverlayCleanly(restoreActiveSession = true) },
                    onToggleSuperBoost = {
                        lifecycleScope.launch(dispatcherProvider.io) {
                            val current = settingsRepository.getSettings().superBoostEnabled
                            settingsRepository.setSuperBoostEnabled(!current)
                        }
                    },
                )
            }
        }

        try {
            wm.addView(composeView, params)
            overlayView = composeView
        } catch (t: Throwable) {
            overlayLifecycleOwner.detach()
            overlayView = null
            layoutParams = null
            overlayStateStore.setRunning(
                running = false,
                error = "Unable to attach overlay window: ${t.message ?: t::class.java.simpleName}",
            )
            stopSelf()
        }
    }

    private fun moveOverlayBy(dxPx: Int, dyPx: Int) {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        val params = layoutParams ?: return
        params.x += dxPx
        params.y = (params.y + dyPx).coerceAtLeast(0)
        try {
            wm.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // View already detached.
        }
    }

    private fun updateKeepScreenOnFlag() {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val keepScreenOn = sessionOptimizerCoordinator.activeSessionState.value?.keepScreenOnRequested == true
        val desiredFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            if (keepScreenOn) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0
        if (params.flags != desiredFlags) {
            params.flags = desiredFlags
            try {
                wm.updateViewLayout(view, params)
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    private fun observeCsvLoggingToggle() {
        if (logToggleJob?.isActive == true) return
        logToggleJob = lifecycleScope.launch {
            overlayStateStore.logSessionEnabled.collect { enabled ->
                withContext(dispatcherProvider.io) {
                    if (enabled && !csvLogger.isLogging()) {
                        csvLogger.startSession()
                    } else if (!enabled && csvLogger.isLogging()) {
                        csvLogger.stopSession()
                    }
                    overlayStateStore.updateCsvFile(
                        isLogging = csvLogger.isLogging(),
                        csvPath = csvLogger.activeFilePath(),
                        rowCount = csvLogger.rowCount(),
                    )
                }
            }
        }
    }

    private fun observeSuperBoostStateAndToggle() {
        if (superBoostStateForwardJob?.isActive != true) {
            superBoostStateForwardJob = lifecycleScope.launch {
                superBoostEngine.state.collect { sbState ->
                    overlayStateStore.updateSuperBoost(sbState)
                }
            }
        }
        if (superBoostObserveJob?.isActive != true) {
            superBoostObserveJob = lifecycleScope.launch {
                settingsRepository.observeSettings().collect { settings ->
                    latestGlobalSuperBoostEnabled = settings.superBoostEnabled
                    latestThermalThresholdCelsius = settings.thermalThresholdCelsius
                    overlayStateStore.updateMetricVisibility(
                        OverlayMetricVisibility(
                            showFps = settings.overlayShowFps,
                            showOnePercentLow = settings.overlayShowOnePercentLow,
                            showFrameTime = settings.overlayShowFrameTime,
                            showRam = settings.overlayShowRam,
                            showCpu = settings.overlayShowCpu,
                            showGpu = settings.overlayShowGpu,
                            showBatteryTemp = settings.overlayShowBatteryTemp,
                            showThermalStatus = settings.overlayShowThermalStatus,
                        ),
                    )
                    val prevReset = lastObservedPositionResetCount
                    lastObservedPositionResetCount = settings.overlayPositionResetCount
                    if (prevReset != null && settings.overlayPositionResetCount > prevReset) {
                        resetOverlayPosition()
                    }
                    reconcileEffectiveSuperBoostFlag()
                }
            }
        }
    }

    private suspend fun reconcileEffectiveSuperBoostFlag() {
        val gamePkg = activeSuperBoostGame ?: trackedGamePackage
        val perGameOverride = gamePkg?.let {
            withContext(dispatcherProvider.io) {
                gameProfileRepository.getProfile(it)?.superBoostOverride
            }
        }
        val effectiveEnabled = perGameOverride ?: latestGlobalSuperBoostEnabled
        isSuperBoostEnabled = effectiveEnabled
        if (!effectiveEnabled) {
            stopSuperBoostLoop(resetSession = true)
        } else {
            superBoostEngine.markLoopStopped(enabled = true)
            reconcileSuperBoostLoop()
        }
    }

    private fun resetOverlayPosition() {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        val params = layoutParams ?: return
        params.x = INITIAL_X_PX
        params.y = INITIAL_Y_PX
        try {
            wm.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
        }
    }

    private suspend fun updateActiveSuperBoostGame(
        trackedTarget: String?,
        observedForeground: String?,
    ) {
        if (trackedTarget != null) {
            if (observedForeground == trackedTarget) {
                if (activeSuperBoostGame != trackedTarget) {
                    activeSuperBoostGame = trackedTarget
                    superBoostEngine.resetSession(enabled = isSuperBoostEnabled)
                }
                offSuperBoostGamePolls = 0
            } else if (observedForeground != null && observedForeground != packageName) {
                offSuperBoostGamePolls += 1
                if (offSuperBoostGamePolls >= SUPER_BOOST_EXIT_GRACE_POLLS) {
                    activeSuperBoostGame = null
                    stopSuperBoostLoop(resetSession = true)
                }
            }
        } else {
            val isGame = if (observedForeground != null && observedForeground != packageName) {
                if (observedForeground == lastCheckedNonTargetPkg) {
                    lastCheckedNonTargetIsGame
                } else {
                    val detected = superBoostEnvironment.isGamePackage(observedForeground)
                    lastCheckedNonTargetPkg = observedForeground
                    lastCheckedNonTargetIsGame = detected
                    detected
                }
            } else {
                if (observedForeground == packageName) {
                    lastCheckedNonTargetPkg = null
                }
                false
            }
            if (isGame && observedForeground != null) {
                if (activeSuperBoostGame != observedForeground) {
                    activeSuperBoostGame = observedForeground
                    superBoostEngine.resetSession(enabled = isSuperBoostEnabled)
                }
                offSuperBoostGamePolls = 0
            } else if (observedForeground != null && observedForeground != packageName && activeSuperBoostGame != null) {
                offSuperBoostGamePolls += 1
                if (offSuperBoostGamePolls >= SUPER_BOOST_EXIT_GRACE_POLLS) {
                    activeSuperBoostGame = null
                    stopSuperBoostLoop(resetSession = true)
                }
            }
        }
        reconcileEffectiveSuperBoostFlag()
        reconcileSuperBoostLoop()
    }

    private fun reconcileSuperBoostLoop() {
        val gamePkg = activeSuperBoostGame
        if (!isSuperBoostEnabled || gamePkg.isNullOrBlank() || isShuttingDown) {
            if (superBoostLoopJob?.isActive == true) {
                stopSuperBoostLoop(resetSession = !isSuperBoostEnabled)
            }
            return
        }
        if (superBoostLoopJob?.isActive == true) return
        superBoostLoopJob = lifecycleScope.launch(dispatcherProvider.io) {
            try {
                superBoostEngine.runCleanupLoop(
                    foregroundGamePackage = gamePkg,
                    shouldContinue = {
                        isActive &&
                            !isShuttingDown &&
                            isSuperBoostEnabled &&
                            activeSuperBoostGame == gamePkg
                    },
                )
            } finally {
                superBoostEngine.markLoopStopped(enabled = isSuperBoostEnabled)
            }
        }
    }

    private fun stopSuperBoostLoop(resetSession: Boolean) {
        superBoostLoopJob?.cancel()
        superBoostLoopJob = null
        if (resetSession) {
            superBoostEngine.resetSession(enabled = isSuperBoostEnabled)
        } else {
            superBoostEngine.markLoopStopped(enabled = isSuperBoostEnabled)
        }
    }

    private fun startTelemetryLoop() {
        if (pollingJob?.isActive == true) return
        telemetryPoller.resetExitTracking()
        sessionAccumulator.reset()
        pollingJob = lifecycleScope.launch {
            while (isActive && !isShuttingDown) {
                val targetPkg = trackedGamePackage
                    ?: sessionOptimizerCoordinator.activeSessionState.value?.packageName
                val loggingEnabled = overlayStateStore.logSessionEnabled.value

                val pollResult = try {
                    withContext(dispatcherProvider.io) {
                        telemetryPoller.pollOnce(
                            trackedGamePackage = targetPkg,
                            loggingEnabled = loggingEnabled,
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }

                if (pollResult != null) {
                    overlayStateStore.updateTelemetry(
                        snapshot = pollResult.snapshot,
                        isLogging = csvLogger.isLogging(),
                        csvPath = csvLogger.activeFilePath(),
                        rowCount = csvLogger.rowCount(),
                    )
                    hasReleasedOnTeardown = false
                    updateKeepScreenOnFlag()
                    withContext(dispatcherProvider.io) {
                        val snapPkg = pollResult.snapshot.foregroundPackage
                        val resolvedProfileName = when {
                            snapPkg == null -> null
                            snapPkg == lastResolvedProfilePkg -> lastResolvedProfileName
                            else -> {
                                val profile = gameProfileRepository.getProfile(snapPkg)
                                lastResolvedProfilePkg = snapPkg
                                lastResolvedProfileName = profile?.displayName
                                lastResolvedProfileName
                            }
                        }
                        val isScaled = pollResult.hadDisplayOverride
                        sessionAccumulator.recordSample(
                            snapshot = pollResult.snapshot,
                            resolvedGameName = resolvedProfileName,
                            activeOptimizationSession = sessionOptimizerCoordinator.activeSessionState.value,
                            isScaledOverride = isScaled,
                            thermalThresholdCelsius = latestThermalThresholdCelsius,
                        )
                        updateActiveSuperBoostGame(
                            trackedTarget = targetPkg,
                            observedForeground = pollResult.snapshot.foregroundPackage,
                        )
                    }
                    if (pollResult.shouldStopForGameExit) {
                        stopOverlayCleanly(restoreActiveSession = true)
                        break
                    }
                }

                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopOverlayCleanly(restoreActiveSession: Boolean) {
        if (isShuttingDown) return
        isShuttingDown = true
        tearDownInternal(restoreActiveSession = restoreActiveSession)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun tearDownInternal(restoreActiveSession: Boolean) {
        pollingJob?.cancel()
        pollingJob = null
        logToggleJob?.cancel()
        logToggleJob = null
        superBoostObserveJob?.cancel()
        superBoostObserveJob = null
        superBoostStateForwardJob?.cancel()
        superBoostStateForwardJob = null
        stopSuperBoostLoop(resetSession = true)
        activeSuperBoostGame = null

        val view = overlayView
        val wm = windowManager
        overlayView = null
        layoutParams = null
        if (view != null && wm != null) {
            try {
                wm.removeViewImmediate(view)
            } catch (_: Throwable) {
            }
        }
        overlayLifecycleOwner.detach()
        csvLogger.stopSession()

        overlayStateStore.updateCsvFile(
            isLogging = false,
            csvPath = csvLogger.activeFilePath(),
            rowCount = csvLogger.rowCount(),
        )
        overlayStateStore.setRunning(running = false, error = null)

        val completedReport = sessionAccumulator.buildReport(System.currentTimeMillis())
        sessionAccumulator.reset()
        lastResolvedProfilePkg = null
        lastResolvedProfileName = null
        lastCheckedNonTargetPkg = null
        val shouldRestore = restoreActiveSession && sessionOptimizerCoordinator.activeSessionState.value != null
        val shouldReleaseShizuku = !hasReleasedOnTeardown
        hasReleasedOnTeardown = true

        if (completedReport != null || shouldRestore || shouldReleaseShizuku) {
            CoroutineScope(SupervisorJob() + dispatcherProvider.io).launch {
                if (completedReport != null) {
                    try {
                        sessionReportRepository.insertReport(completedReport)
                    } catch (_: Throwable) {
                    }
                }
                if (shouldRestore) {
                    try {
                        sessionOptimizerCoordinator.endSessionAndRestore()
                    } catch (_: Throwable) {
                    }
                }
                if (shouldReleaseShizuku && shizukuTweaksController.pendingDisplayConfirm.value == null) {
                    try {
                        shizukuGateway.releaseShellServiceIfIdle()
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_START = "com.frameboost.app.action.START_OVERLAY"
        const val ACTION_STOP = "com.frameboost.app.action.STOP_OVERLAY"
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"
        const val EXTRA_EXPANDED_DEFAULT = "extra_expanded_default"

        private const val CHANNEL_ID = "frameboost_overlay_hud"
        private const val NOTIFICATION_ID = 4001
        private const val REQ_OPEN_APP = 4002
        private const val REQ_STOP_OVERLAY = 4003
        private const val INITIAL_X_PX = 24
        private const val INITIAL_Y_PX = 140
        private const val POLL_INTERVAL_MS = 1_000L
        private const val SUPER_BOOST_EXIT_GRACE_POLLS = 3

        fun startIntent(
            context: Context,
            targetPackage: String? = null,
            expandedByDefault: Boolean = false,
        ): Intent = Intent(context, PerformanceOverlayService::class.java).apply {
            action = ACTION_START
            if (!targetPackage.isNullOrBlank()) {
                putExtra(EXTRA_TARGET_PACKAGE, targetPackage)
            }
            putExtra(EXTRA_EXPANDED_DEFAULT, expandedByDefault)
        }

        fun stopIntent(context: Context): Intent =
            Intent(context, PerformanceOverlayService::class.java).apply {
                action = ACTION_STOP
            }

        fun startOverlay(
            context: Context,
            targetPackage: String? = null,
            expandedByDefault: Boolean = false,
        ) {
            ContextCompat.startForegroundService(
                context,
                startIntent(context, targetPackage, expandedByDefault),
            )
        }

        fun stopOverlay(context: Context) {
            context.startService(stopIntent(context))
        }
    }
}
