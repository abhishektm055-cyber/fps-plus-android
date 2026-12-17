package com.frameboost.app.ui.debug

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.CpuClusterSummary
import com.frameboost.app.domain.model.HardwareProbeSnapshot
import com.frameboost.app.domain.model.OptimizationReport
import com.frameboost.app.domain.model.OverlayServiceState
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.SystemPrompt
import com.frameboost.app.domain.model.TweakOutcome
import com.frameboost.app.domain.shizuku.DisplayMetricsInfo
import com.frameboost.app.domain.shizuku.PendingDisplayConfirm
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.superboost.InstalledAppSummary
import com.frameboost.app.domain.superboost.SuperBoostState
import com.frameboost.app.domain.telemetry.FrameRateSample
import com.frameboost.app.ui.shizuku.ShizukuSetupScreen
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.ObsidianOutlineSubtle
import com.frameboost.app.ui.theme.ThermalRed
import java.util.Locale

private const val BYTES_PER_MB: Long = 1024L * 1024L

/**
 * Stateful Stage 3 temporary debug screen entry wired to [OptimizerDebugViewModel].
 */
@Composable
fun OptimizerDebugScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OptimizerDebugViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showShizukuSetup by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = {
        if (showShizukuSetup) {
            showShizukuSetup = false
        } else {
            onBack()
        }
    })

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshConditions()
    }

    if (showShizukuSetup) {
        ShizukuSetupScreen(
            connectionState = uiState.shizukuState,
            onRequestPermission = viewModel::requestShizukuPermission,
            onOpenShizukuApp = viewModel::openShizukuApp,
            onRefreshStatus = viewModel::refreshShizukuStatus,
            onBack = { showShizukuSetup = false },
            modifier = modifier,
        )
        return
    }

    OptimizerDebugContent(
        uiState = uiState,
        onBack = onBack,
        onSelectProfile = viewModel::selectProfile,
        onToggleTestBrightness = viewModel::setTestBrightnessEnabled,
        onRunOptimizer = viewModel::runOptimizer,
        onRestoreSystemState = viewModel::restoreSystemState,
        onRefreshHardwareProbe = viewModel::refreshHardwareProbe,
        onOpenWriteSettingsPermission = { viewModel.openWriteSettingsPermission(context) },
        onOpenDndPermission = { viewModel.openDndAccessPermission(context) },
        onOpenOverlayPermission = { viewModel.openOverlayPermission(context) },
        onOpenNotificationPermission = { viewModel.openNotificationPermission(context) },
        onStartOverlay = { viewModel.startOverlay(context) },
        onStopOverlay = { viewModel.stopOverlay(context) },
        onToggleLogSession = viewModel::setLogSessionEnabled,
        onShareCsv = { path ->
            val file = File(path)
            if (file.exists()) {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Export Session CSV"))
            }
        },
        onRefreshShizuku = viewModel::refreshShizukuStatus,
        onRequestShizukuPermission = viewModel::requestShizukuPermission,
        onOpenShizukuSetup = { showShizukuSetup = true },
        onApplyResolution08x = viewModel::applyResolution08x,
        onConfirmDisplayChange = viewModel::confirmDisplayChange,
        onResetDisplay = viewModel::resetDisplay,
        onApplyAnimation05x = viewModel::applyAnimationScale05x,
        onTestGameModeCommand = viewModel::testGameModeCommand,
        onSampleFpsOnce = viewModel::sampleLiveFpsOnce,
        onDumpFpsDiagnostics = viewModel::dumpFpsDiagnostics,
        onShareDiagnostics = { path ->
            val file = File(path)
            if (file.exists()) {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share FPS Diagnostics"))
            }
        },
        onToggleLiveFpsPolling = viewModel::setLiveFpsPolling,
        onToggleSuperBoost = viewModel::setSuperBoostEnabled,
        onConfirmSuperBoostDeepWarning = viewModel::confirmSuperBoostDeepWarning,
        onDismissSuperBoostDeepWarning = viewModel::dismissSuperBoostDeepWarning,
        onSelectSuperBoostInterval = viewModel::setSuperBoostIntervalSeconds,
        onSelectSuperBoostRamThreshold = viewModel::setSuperBoostAvailRamThresholdPercent,
        onOpenProtectedAppsPicker = viewModel::openProtectedAppsPicker,
        onCloseProtectedAppsPicker = viewModel::closeProtectedAppsPicker,
        onToggleProtectedPackage = viewModel::toggleProtectedPackage,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun OptimizerDebugContent(
    uiState: OptimizerDebugUiState,
    onBack: () -> Unit,
    onSelectProfile: (PerformanceProfile) -> Unit,
    onToggleTestBrightness: (Boolean) -> Unit,
    onRunOptimizer: () -> Unit,
    onRestoreSystemState: () -> Unit,
    onRefreshHardwareProbe: () -> Unit,
    onOpenWriteSettingsPermission: () -> Unit,
    onOpenDndPermission: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenNotificationPermission: () -> Unit,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit,
    onToggleLogSession: (Boolean) -> Unit,
    onShareCsv: (String) -> Unit,
    onRefreshShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuSetup: () -> Unit,
    onApplyResolution08x: () -> Unit,
    onConfirmDisplayChange: () -> Unit,
    onResetDisplay: () -> Unit,
    onApplyAnimation05x: () -> Unit,
    onTestGameModeCommand: () -> Unit,
    onSampleFpsOnce: () -> Unit,
    onDumpFpsDiagnostics: () -> Unit,
    onShareDiagnostics: (String) -> Unit,
    onToggleLiveFpsPolling: (Boolean) -> Unit,
    onToggleSuperBoost: (Boolean) -> Unit = {},
    onConfirmSuperBoostDeepWarning: () -> Unit = {},
    onDismissSuperBoostDeepWarning: () -> Unit = {},
    onSelectSuperBoostInterval: (Int) -> Unit = {},
    onSelectSuperBoostRamThreshold: (Int) -> Unit = {},
    onOpenProtectedAppsPicker: () -> Unit = {},
    onCloseProtectedAppsPicker: () -> Unit = {},
    onToggleProtectedPackage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    uiState.pendingDisplayConfirm?.let { confirm ->
        DisplayScaleConfirmDialog(
            confirm = confirm,
            onConfirm = onConfirmDisplayChange,
            onRevert = onResetDisplay,
        )
    }
    if (uiState.showSuperBoostDeepWarningDialog) {
        SuperBoostDeepWarningDialog(
            onConfirm = onConfirmSuperBoostDeepWarning,
            onDismiss = onDismissSuperBoostDeepWarning,
        )
    }
    if (uiState.showProtectedAppsPicker) {
        ProtectedAppsPickerDialog(
            apps = uiState.installedUserApps,
            selectedPackages = uiState.superBoostProtectedPackages,
            isLoading = uiState.isLoadingInstalledApps,
            onTogglePackage = onToggleProtectedPackage,
            onDismiss = onCloseProtectedAppsPicker,
        )
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Optimizer Debug Tool",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        DebugBadge(label = "DEBUG BUILD ONLY")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.isBusy || uiState.isProbingHardware) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = NeonMint,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            Text(
                text = "Temporary Stage 3 verification harness. Reports measured device values and exact reversible state snapshots only.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // 1. Controls & target profile configuration
            DebugSectionCard(title = "Test Controls") {
                Text(
                    text = "Target Preset (${OptimizerDebugViewModel.DEBUG_TARGET_PACKAGE})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PerformanceProfile.entries.forEach { preset ->
                        FilterChip(
                            selected = uiState.selectedProfile == preset,
                            onClick = { onSelectProfile(preset) },
                            label = {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Test brightness override (102/255)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Forces brightness tweak on top of selected preset",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiState.testBrightnessEnabled,
                        onCheckedChange = onToggleTestBrightness,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onRunOptimizer,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "Run optimizer")
                    }
                    OutlinedButton(
                        onClick = onRestoreSystemState,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = ElectricCyan,
                        ),
                    ) {
                        Text(text = "Restore system state")
                    }
                }
            }

            // 2. Permissions
            DebugSectionCard(title = "Permission Status") {
                PermissionStatusRow(
                    label = "WRITE_SETTINGS",
                    granted = uiState.hasWriteSettingsAccess,
                )
                PermissionStatusRow(
                    label = "DND policy access",
                    granted = uiState.hasDndAccess,
                )
                PermissionStatusRow(
                    label = "SYSTEM_ALERT_WINDOW",
                    granted = uiState.hasOverlayAccess,
                )
                PermissionStatusRow(
                    label = "POST_NOTIFICATIONS",
                    granted = uiState.hasPostNotificationsAccess,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenOverlayPermission,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "Open Display over other apps")
                    }
                    OutlinedButton(
                        onClick = onOpenWriteSettingsPermission,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "Open WRITE_SETTINGS permission")
                    }
                    OutlinedButton(
                        onClick = onOpenDndPermission,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "Open DND access permission")
                    }
                    if (!uiState.hasPostNotificationsAccess) {
                        OutlinedButton(
                            onClick = onOpenNotificationPermission,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = "Open Notification settings")
                        }
                    }
                }
            }

            // 2b. Floating Performance Overlay & 2s CSV Session Logger
            DebugSectionCard(title = "Floating Performance Overlay (Stage 4)") {
                OverlayControlsContent(
                    overlayState = uiState.overlayState,
                    logSessionEnabled = uiState.logSessionEnabled,
                    hasOverlayAccess = uiState.hasOverlayAccess,
                    onStartOverlay = onStartOverlay,
                    onStopOverlay = onStopOverlay,
                    onToggleLogSession = onToggleLogSession,
                    onShareCsv = onShareCsv,
                )
            }

            // 2c. Super Boost Periodic Background Cleanup
            DebugSectionCard(title = "Super Boost (Periodic Background Cleanup)") {
                SuperBoostDebugContent(
                    enabled = uiState.superBoostEnabled,
                    intervalSeconds = uiState.superBoostIntervalSeconds,
                    ramThresholdPercent = uiState.superBoostAvailRamThresholdPercent,
                    protectedPackagesCount = uiState.superBoostProtectedPackages.size,
                    shizukuState = uiState.shizukuState,
                    superBoostState = uiState.overlayState.superBoost,
                    onToggleEnabled = onToggleSuperBoost,
                    onSelectInterval = onSelectSuperBoostInterval,
                    onSelectRamThreshold = onSelectSuperBoostRamThreshold,
                    onOpenProtectedPicker = onOpenProtectedAppsPicker,
                )
            }

            // 3. Shizuku Advanced Mode & Live FPS
            DebugSectionCard(title = "Shizuku Advanced Mode & Live FPS") {
                ShizukuDebugContent(
                    shizukuState = uiState.shizukuState,
                    displayMetrics = uiState.displayMetrics,
                    liveFpsSample = uiState.liveFpsSample,
                    isLiveFpsPolling = uiState.isLiveFpsPolling,
                    lastDiagnosticsPath = uiState.lastDiagnosticsPath,
                    isBusy = uiState.isBusy,
                    onRefreshShizuku = onRefreshShizuku,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenSetupGuide = onOpenShizukuSetup,
                    onApplyResolution08x = onApplyResolution08x,
                    onResetDisplay = onResetDisplay,
                    onApplyAnimation05x = onApplyAnimation05x,
                    onTestGameModeCommand = onTestGameModeCommand,
                    onSampleFpsOnce = onSampleFpsOnce,
                    onDumpFpsDiagnostics = onDumpFpsDiagnostics,
                    onShareDiagnostics = onShareDiagnostics,
                    onToggleLiveFpsPolling = onToggleLiveFpsPolling,
                )
            }

            // 4. Hardware & Sysfs Probe (Exynos / Mali)
            DebugSectionCard(title = "Hardware & Sysfs Probe (Exynos / Mali)") {
                HardwareProbeContent(
                    hardwareProbe = uiState.hardwareProbe,
                    startupSysfsLog = uiState.startupSysfsLog,
                    isProbing = uiState.isProbingHardware,
                    onRefreshHardwareProbe = onRefreshHardwareProbe,
                )
            }

            // 4. RAM & Cache metrics
            DebugSectionCard(title = "RAM & Cache Metrics") {
                RamMetricsContent(report = uiState.lastReport)
            }

            // 5. Storage Health
            DebugSectionCard(title = "Storage Health") {
                StorageHealthContent(storageHealth = uiState.storageHealth)
            }

            // 6. System Prompts
            if (uiState.systemPrompts.isNotEmpty()) {
                DebugSectionCard(title = "Advisory System Prompts") {
                    uiState.systemPrompts.forEach { prompt ->
                        SystemPromptRow(prompt = prompt)
                    }
                }
            }

            // 7. Tweak Outcomes
            DebugSectionCard(title = "Tweak Outcomes") {
                TweakOutcomesContent(report = uiState.lastReport)
            }

            // 8. Reversible State Snapshot
            DebugSectionCard(title = "ReversibleStateSnapshot") {
                SnapshotContent(snapshot = uiState.snapshot)
            }

            // 9. Plain-text Log
            DebugSectionCard(title = "Plain-Text Execution Log") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, ObsidianOutlineSubtle),
                ) {
                    SelectionContainer {
                        Text(
                            text = uiState.logText,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareProbeContent(
    hardwareProbe: HardwareProbeSnapshot?,
    startupSysfsLog: String,
    isProbing: Boolean,
    onRefreshHardwareProbe: () -> Unit,
) {
    if (hardwareProbe == null) {
        Text(
            text = "Hardware sysfs probe in progress...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        MetricRow(
            label = "CPU cores readable",
            value = "${hardwareProbe.readableCoreCount} / ${hardwareProbe.totalCoresDetected}",
        )

        if (hardwareProbe.clusters.isEmpty()) {
            Text(
                text = "No CPU frequency clusters readable from sysfs.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            hardwareProbe.clusters.forEach { cluster ->
                CpuClusterRow(cluster = cluster)
            }
        }

        val gpu = hardwareProbe.gpu
        val gpuLoadText = if (gpu.isAvailable && gpu.loadPercent != null) {
            String.format(Locale.US, "%.1f%%", gpu.loadPercent)
        } else {
            "unavailable"
        }
        MetricRow(
            label = "GPU load",
            value = gpuLoadText,
            valueColor = if (gpu.isAvailable) NeonMint else AmberWarning,
        )
        gpu.clockMhz?.let { clockMhz ->
            MetricRow(label = "GPU clock", value = "$clockMhz MHz")
        }
        gpu.sourcePath?.let { sourcePath ->
            MetricRow(label = "GPU sysfs source", value = sourcePath)
        }

        MetricRow(
            label = "GameManager mode",
            value = hardwareProbe.gameMode.mode.name,
            valueColor = if (hardwareProbe.gameMode.apiSupported) ElectricCyan else AmberWarning,
        )
        Text(
            text = hardwareProbe.gameMode.detail,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    OutlinedButton(
        onClick = onRefreshHardwareProbe,
        enabled = !isProbing,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = "Re-probe CPU / GPU")
    }

    Text(
        text = "Startup Sysfs Readability Log",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 240.dp),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, ObsidianOutlineSubtle),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            SelectionContainer {
                Text(
                    text = startupSysfsLog,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun CpuClusterRow(cluster: CpuClusterSummary) {
    val avgText = cluster.avgCurrentFreqMhz?.let { "$it MHz" } ?: "unavailable"
    val perCoreText = cluster.currentFreqsMhz.joinToString(", ") { it?.toString() ?: "?" }
    val governorText = cluster.governor ?: "unavailable"
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Cluster ${cluster.clusterIndex}: ${cluster.coreIndices.size}x @ ${cluster.maxFreqMhz} MHz",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "avg $avgText",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonMint,
                )
            }
            Text(
                text = "Cores [${cluster.coreIndices.joinToString(",")}]: [$perCoreText] MHz | gov: $governorText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DebugBadge(
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(1.dp, AmberWarning),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun DebugSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ObsidianOutlineSubtle),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan,
            )
            HorizontalDivider(color = ObsidianOutlineSubtle)
            content()
        }
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    granted: Boolean,
) {
    val dotColor = if (granted) NeonMint else ThermalRed
    val statusText = if (granted) "GRANTED" else "DENIED"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Text(
                text = statusText,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = dotColor,
            )
        }
    }
}

@Composable
private fun RamMetricsContent(report: OptimizationReport?) {
    if (report == null) {
        Text(
            text = "No optimization run recorded yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    MetricRow("RAM before", "${report.ramBeforeMb} MB")
    MetricRow("RAM after", "${report.ramAfterMb} MB")
    MetricRow(
        label = "Measured RAM freed",
        value = "${report.ramFreedMb} MB",
        valueColor = if (report.ramFreedMb > 0) NeonMint else MaterialTheme.colorScheme.onSurface,
    )
    MetricRow("Processes trimmed", "${report.processesTrimmedCount}")
    MetricRow("Own cache cleared", "${report.ownCacheClearedKb} KB")
}

@Composable
private fun StorageHealthContent(storageHealth: StorageHealth?) {
    if (storageHealth == null) {
        Text(
            text = "Storage telemetry pending refresh.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val availableMb = storageHealth.availableBytes / BYTES_PER_MB
    val totalMb = storageHealth.totalBytes / BYTES_PER_MB
    val freePercentFormatted = String.format(Locale.US, "%.1f%%", storageHealth.freePercent)
    MetricRow("Free space", freePercentFormatted)
    MetricRow("Available / Total", "$availableMb MB / $totalMb MB")
    MetricRow(
        label = "Low storage (<15%)",
        value = if (storageHealth.isLowStorage) "YES (WARNING)" else "NO (HEALTHY)",
        valueColor = if (storageHealth.isLowStorage) AmberWarning else NeonMint,
    )
}

@Composable
private fun SystemPromptRow(prompt: SystemPrompt) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "[${prompt.type.name}] ${prompt.title}",
            style = MaterialTheme.typography.labelLarge,
            color = AmberWarning,
        )
        Text(
            text = prompt.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TweakOutcomesContent(report: OptimizationReport?) {
    if (report == null) {
        Text(
            text = "No tweak outcomes yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    MetricRow(
        label = "dndOutcome",
        value = report.dndOutcome.toLogLabel(),
        valueColor = outcomeColor(report.dndOutcome),
    )
    MetricRow(
        label = "brightnessOutcome",
        value = report.brightnessOutcome.toLogLabel(),
        valueColor = outcomeColor(report.brightnessOutcome),
    )
}

@Composable
private fun SnapshotContent(snapshot: ReversibleStateSnapshot?) {
    if (snapshot == null) {
        Text(
            text = "No ReversibleStateSnapshot persisted.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    MetricRow("sessionId", snapshot.sessionId)
    MetricRow("restorePending", snapshot.restorePending.toString())
    MetricRow("originalBrightness", snapshot.originalBrightness?.toString() ?: "null")
    MetricRow("originalBrightnessMode", snapshot.originalBrightnessMode?.toString() ?: "null")
    MetricRow("brightnessModified", snapshot.brightnessModified.toString())
    MetricRow("originalDndFilter", snapshot.originalDndFilter?.toString() ?: "null")
    MetricRow("dndModified", snapshot.dndModified.toString())
    MetricRow("originalResolution", snapshot.originalResolution ?: "null")
    MetricRow("originalDensity", snapshot.originalDensity?.toString() ?: "null")
    MetricRow("displayModified", snapshot.displayModified.toString())
    MetricRow(
        "originalWindowAnimScale",
        snapshot.originalWindowAnimationScale?.toString() ?: "null",
    )
    MetricRow("animationScalesModified", snapshot.animationScalesModified.toString())
    MetricRow("gameModeModified", snapshot.gameModeModified.toString())
}

@Composable
private fun ShizukuDebugContent(
    shizukuState: ShizukuConnectionState,
    displayMetrics: DisplayMetricsInfo?,
    liveFpsSample: FrameRateSample?,
    isLiveFpsPolling: Boolean,
    lastDiagnosticsPath: String?,
    isBusy: Boolean,
    onRefreshShizuku: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSetupGuide: () -> Unit,
    onApplyResolution08x: () -> Unit,
    onResetDisplay: () -> Unit,
    onApplyAnimation05x: () -> Unit,
    onTestGameModeCommand: () -> Unit,
    onSampleFpsOnce: () -> Unit,
    onDumpFpsDiagnostics: () -> Unit,
    onShareDiagnostics: (String) -> Unit,
    onToggleLiveFpsPolling: (Boolean) -> Unit,
) {
    val stateColor = when (shizukuState) {
        ShizukuConnectionState.GRANTED -> NeonMint
        ShizukuConnectionState.PERMISSION_NEEDED -> ElectricCyan
        ShizukuConnectionState.NOT_RUNNING -> AmberWarning
        ShizukuConnectionState.NOT_INSTALLED -> ThermalRed
    }
    MetricRow(
        label = "Shizuku status",
        value = shizukuState.name,
        valueColor = stateColor,
    )

    displayMetrics?.let { info ->
        MetricRow(
            label = "Display size (active / physical)",
            value = "${info.activeWidth}x${info.activeHeight} / ${info.physicalWidth}x${info.physicalHeight}",
        )
        MetricRow(
            label = "Display density (active / physical)",
            value = "${info.activeDensity} / ${info.physicalDensity} dpi",
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = onRefreshShizuku,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Refresh Shizuku")
        }
        OutlinedButton(
            onClick = onRequestPermission,
            enabled = shizukuState == ShizukuConnectionState.PERMISSION_NEEDED,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Grant Shizuku")
        }
    }

    OutlinedButton(
        onClick = onOpenSetupGuide,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = "Open Shizuku Setup Guide")
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onApplyResolution08x,
            enabled = !isBusy && shizukuState == ShizukuConnectionState.GRANTED,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Apply 0.8x resolution")
        }
        OutlinedButton(
            onClick = onResetDisplay,
            enabled = !isBusy,
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning),
        ) {
            Text(text = "Reset display")
        }
    }

    SelectionContainer {
        Text(
            text = "Manual fallback: adb shell wm size reset && adb shell wm density reset",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = onApplyAnimation05x,
            enabled = !isBusy && shizukuState == ShizukuConnectionState.GRANTED,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "0.5x Animations")
        }
        OutlinedButton(
            onClick = onTestGameModeCommand,
            enabled = !isBusy && shizukuState == ShizukuConnectionState.GRANTED,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Test cmd game")
        }
    }

    HorizontalDivider(color = ObsidianOutlineSubtle)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Live FPS polling (1s)",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = isLiveFpsPolling,
            onCheckedChange = onToggleLiveFpsPolling,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = onSampleFpsOnce,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Sample Live FPS")
        }
        OutlinedButton(
            onClick = onDumpFpsDiagnostics,
            enabled = !isBusy,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Dump FPS diagnostics")
        }
    }

    lastDiagnosticsPath?.let { diagPath ->
        SelectionContainer {
            Text(
                text = "Diagnostics: $diagPath",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            onClick = { onShareDiagnostics(diagPath) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "Share FPS Diagnostics")
        }
    }

    if (liveFpsSample == null) {
        MetricRow(
            label = "Live FPS readout",
            value = "unavailable",
            valueColor = AmberWarning,
        )
    } else {
        val fpsText = if (liveFpsSample.isAvailable && liveFpsSample.fps != null) {
            String.format(Locale.US, "%.1f FPS", liveFpsSample.fps)
        } else {
            "unavailable"
        }
        val lowText = if (liveFpsSample.isAvailable && liveFpsSample.onePercentLowFps != null) {
            String.format(Locale.US, "%.1f FPS", liveFpsSample.onePercentLowFps)
        } else {
            "unavailable"
        }
        MetricRow(
            label = "Live FPS",
            value = fpsText,
            valueColor = if (liveFpsSample.isAvailable) NeonMint else AmberWarning,
        )
        MetricRow(label = "1% low FPS", value = lowText)
        MetricRow(
            label = "Foreground pkg",
            value = liveFpsSample.foregroundPackage ?: "unavailable",
        )
        MetricRow(
            label = "FPS source",
            value = "${liveFpsSample.sourceLabel} (${liveFpsSample.detail})",
        )
    }
}

@Composable
private fun DisplayScaleConfirmDialog(
    confirm: PendingDisplayConfirm,
    onConfirm: () -> Unit,
    onRevert: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onRevert,
        title = {
            Text(text = "Keep New Display Scale?")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Applied ${confirm.target.width}x${confirm.target.height} @ ${confirm.target.density} dpi.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Automatically reverting in ${confirm.secondsRemaining}s unless you confirm.",
                    style = MaterialTheme.typography.labelLarge,
                    color = AmberWarning,
                )
                Text(
                    text = "Manual ADB recovery: adb shell wm size reset && adb shell wm density reset",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(text = "Keep (${confirm.secondsRemaining}s)")
            }
        },
        dismissButton = {
            TextButton(onClick = onRevert) {
                Text(text = "Revert Now")
            }
        },
    )
}

@Composable
private fun OverlayControlsContent(
    overlayState: OverlayServiceState,
    logSessionEnabled: Boolean,
    hasOverlayAccess: Boolean,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit,
    onToggleLogSession: (Boolean) -> Unit,
    onShareCsv: (String) -> Unit,
) {
    MetricRow(
        label = "Overlay foreground service",
        value = if (overlayState.isRunning) "RUNNING" else "STOPPED",
        valueColor = if (overlayState.isRunning) NeonMint else AmberWarning,
    )

    overlayState.lastError?.let { error ->
        Text(
            text = error,
            style = MaterialTheme.typography.labelSmall,
            color = ThermalRed,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onStartOverlay,
            enabled = !overlayState.isRunning && hasOverlayAccess,
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Start overlay")
        }
        OutlinedButton(
            onClick = onStopOverlay,
            enabled = overlayState.isRunning,
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ThermalRed),
        ) {
            Text(text = "Stop overlay")
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Log session",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Writes CSV row every 2s (timestamp, pkg, fps, 1% low, resolution, temp)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = logSessionEnabled,
            onCheckedChange = onToggleLogSession,
        )
    }

    MetricRow(
        label = "CSV logger",
        value = if (overlayState.isLoggingSession) {
            "ACTIVE (${overlayState.loggedRowCount} rows)"
        } else {
            "IDLE (${overlayState.loggedRowCount} rows)"
        },
        valueColor = if (overlayState.isLoggingSession) NeonMint else MaterialTheme.colorScheme.onSurfaceVariant,
    )

    overlayState.activeCsvPath?.let { csvPath ->
        SelectionContainer {
            Text(
                text = "CSV: $csvPath",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            onClick = { onShareCsv(csvPath) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "Share Session CSV")
        }
    }

    overlayState.latestTelemetry?.let { tel ->
        val fpsText = when {
            tel.skippedSelfMeasurement -> "skipped (self)"
            tel.fps != null -> String.format(Locale.US, "%.1f FPS", tel.fps)
            else -> "unavailable"
        }
        MetricRow(label = "Overlay FPS", value = fpsText)
        MetricRow(
            label = "Overlay Display",
            value = tel.displayDensityDpi?.let { "${tel.displayResolutionLabel} @ ${it}dpi" }
                ?: tel.displayResolutionLabel,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuperBoostDebugContent(
    enabled: Boolean,
    intervalSeconds: Int,
    ramThresholdPercent: Int,
    protectedPackagesCount: Int,
    shizukuState: ShizukuConnectionState,
    superBoostState: SuperBoostState,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectInterval: (Int) -> Unit,
    onSelectRamThreshold: (Int) -> Unit,
    onOpenProtectedPicker: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Super Boost",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Runs every ${intervalSeconds}s while a tracked game is in foreground (overlay active).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onToggleEnabled,
        )
    }

    val modeLabel = if (shizukuState == ShizukuConnectionState.GRANTED) {
        "Deep (Shizuku am force-stop)"
    } else {
        "Standard (ActivityManager killBackgroundProcesses)"
    }
    MetricRow(
        label = "Active mode",
        value = modeLabel,
        valueColor = if (shizukuState == ShizukuConnectionState.GRANTED) NeonMint else ElectricCyan,
    )

    Text(
        text = "Cleanup interval",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(30, 60, 120).forEach { seconds ->
            FilterChip(
                selected = intervalSeconds == seconds,
                onClick = { onSelectInterval(seconds) },
                label = { Text(text = "${seconds}s") },
            )
        }
    }

    Text(
        text = "Skip cleanup if available RAM > $ramThresholdPercent%",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(25, 35, 50).forEach { pct ->
            FilterChip(
                selected = ramThresholdPercent == pct,
                onClick = { onSelectRamThreshold(pct) },
                label = { Text(text = "$pct%") },
            )
        }
    }

    OutlinedButton(
        onClick = onOpenProtectedPicker,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = "Edit Protected Apps ($protectedPackagesCount)")
    }

    HorizontalDivider(color = ObsidianOutlineSubtle)

    MetricRow(
        label = "Loop status",
        value = superBoostState.statusMessage,
        valueColor = when {
            superBoostState.shizukuDisconnectedFallback || superBoostState.littleToGain -> AmberWarning
            superBoostState.isLoopActive -> NeonMint
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
    MetricRow(
        label = "Cycles run / Apps stopped",
        value = "${superBoostState.cyclesRun} / ${superBoostState.totalAppsStopped}",
    )
    val lastMbText = superBoostState.lastMbFreed?.let { mb ->
        if (mb > 0) "+$mb MB" else "$mb MB"
    } ?: "--"
    MetricRow(
        label = "Last measured RAM freed",
        value = lastMbText,
        valueColor = when {
            (superBoostState.lastMbFreed ?: 0) > 0 -> NeonMint
            superBoostState.lastMbFreed != null -> AmberWarning
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
    MetricRow(
        label = "Skipped: restarted too often",
        value = "${superBoostState.skippedRestartedTooOftenCount}",
        valueColor = if (superBoostState.skippedRestartedTooOftenCount > 0) AmberWarning else MaterialTheme.colorScheme.onSurface,
    )
    if (superBoostState.restartedTooOftenPackages.isNotEmpty()) {
        Text(
            text = "Session-excluded thrashers: ${superBoostState.restartedTooOftenPackages.joinToString()}",
            style = MaterialTheme.typography.labelSmall,
            color = AmberWarning,
        )
    }
    superBoostState.lastCycleRecord?.let { rec ->
        val sign = if (rec.ramFreedMb > 0) "+${rec.ramFreedMb}" else "${rec.ramFreedMb}"
        Text(
            text = "Cycle #${rec.cycleNumber} (${rec.mode.name}): stopped ${rec.appsStoppedCount}, " +
                "RAM ${rec.ramBeforeMb} -> ${rec.ramAfterMb} MB ($sign MB)" +
                (rec.skippedReason?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SuperBoostDeepWarningDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.super_boost_deep_warning_title)) },
        text = { Text(text = stringResource(R.string.super_boost_deep_warning_message)) },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(text = "Enable Super Boost")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}

@Composable
private fun ProtectedAppsPickerDialog(
    apps: List<InstalledAppSummary>,
    selectedPackages: Set<String>,
    isLoading: Boolean,
    onTogglePackage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Protected Apps (${selectedPackages.size})") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Checked apps will never be trimmed or force-stopped by Super Boost. Messaging or banking apps are not assumed—choose them here.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (apps.isEmpty()) {
                    Text(
                        text = "No launchable third-party apps found.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    apps.forEach { app ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = app.packageName in selectedPackages,
                                onCheckedChange = { onTogglePackage(app.packageName) },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(text = "Done")
            }
        },
    )
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = valueColor,
        )
    }
}

private fun outcomeColor(outcome: TweakOutcome): Color = when (outcome) {
    TweakOutcome.APPLIED -> NeonMint
    TweakOutcome.SKIPPED_PERMISSION_DENIED -> AmberWarning
    TweakOutcome.SKIPPED_BY_PROFILE,
    TweakOutcome.NOT_APPLICABLE,
    -> ElectricCyan
    TweakOutcome.FAILED -> ThermalRed
}
