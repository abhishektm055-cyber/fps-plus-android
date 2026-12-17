package com.frameboost.app.ui.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.ui.components.AppIconThumbnail
import com.frameboost.app.ui.components.ObsidianCard
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.FrameBoostTheme
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.ObsidianElevated
import com.frameboost.app.ui.theme.ThermalRed
import java.util.Locale

/**
 * Stateful Session Details route wired to [SessionDetailsViewModel].
 */
@Composable
fun SessionDetailsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SessionDetailsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(uiState.deleted) {
        if (uiState.deleted) onBack()
    }

    SessionDetailsScreen(
        uiState = uiState,
        onBack = onBack,
        onExportCsv = { viewModel.exportCsv(context) },
        onRequestDelete = viewModel::requestDelete,
        onDismissDelete = viewModel::dismissDelete,
        onConfirmDelete = viewModel::confirmDelete,
        modifier = modifier,
    )
}

/**
 * Stateless Session Details analytics view displaying scalar telemetry stats,
 * FPS / Frame Time / Temperature / GPU charts, Super Boost totals, and CSV export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailsScreen(
    uiState: SessionDetailsUiState,
    onBack: () -> Unit,
    onExportCsv: () -> Unit,
    onRequestDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text(text = stringResource(R.string.session_delete)) },
            text = { Text(text = "Remove this session report permanently from FPS + history?") },
            confirmButton = {
                Button(
                    onClick = onConfirmDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = ThermalRed),
                ) {
                    Text(text = stringResource(R.string.session_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.session_details_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("session_details_back")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        val report = uiState.report
        if (uiState.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(innerPadding),
                color = NeonMint,
                trackColor = ObsidianElevated,
            )
            return@Scaffold
        }
        if (report == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
            ) {
                ObsidianCard {
                    Text(
                        text = uiState.errorMessage ?: "Session report not found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ThermalRed,
                    )
                }
            }
            return@Scaffold
        }

        val durationSec = report.durationMillis / 1000L
        val validSampleCount = maxOf(
            report.fpsAvailableSamplesCount,
            report.tempSamplesCelsius.size,
            report.gpuLoadSamplesPercent.size,
        )
        val isShortSession = durationSec < MIN_RELIABLE_DURATION_SECONDS ||
            validSampleCount < MIN_RELIABLE_SAMPLES

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("session_details_list"),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isShortSession) {
                item(key = "short_session_warning") {
                    ObsidianCard(borderColor = AmberWarning.copy(alpha = 0.65f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = AmberWarning)
                            Text(
                                text = "Short Recording (${formatSessionDuration(report.durationMillis)} · $validSampleCount samples)",
                                style = MaterialTheme.typography.titleMedium,
                                color = AmberWarning,
                            )
                        }
                        Text(
                            text = "Sessions under ${MIN_RELIABLE_DURATION_SECONDS}s or $MIN_RELIABLE_SAMPLES samples reflect menu or launch transients and are not reliable performance benchmarks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item(key = "header") {
                ObsidianCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppIconThumbnail(
                            packageName = report.packageName,
                            contentDescription = report.gameName,
                            size = 48.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = report.gameName, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "${formatSessionDateTime(report.startedAtMillis)} · ${formatSessionDuration(report.durationMillis)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${report.profileUsed.displayName} · ${report.displayResolutionLabel ?: "Native"} (${report.displayScaleLabel ?: "1.0x"})",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                color = ElectricCyan,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onExportCsv,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("session_export_csv_btn"),
                        ) {
                            Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(text = stringResource(R.string.session_export_csv))
                        }
                        OutlinedButton(
                            onClick = onRequestDelete,
                            modifier = Modifier.heightIn(min = 44.dp).testTag("session_delete_btn"),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.session_delete), tint = ThermalRed)
                        }
                    }
                    uiState.feedbackMessage?.let {
                        Text(text = it, style = MaterialTheme.typography.bodySmall, color = NeonMint)
                    }
                    uiState.errorMessage?.let {
                        Text(text = it, style = MaterialTheme.typography.bodySmall, color = ThermalRed)
                    }
                }
            }

            item(key = "metrics_summary") {
                ObsidianCard {
                    Text(text = "Session Summary", style = MaterialTheme.typography.titleMedium)
                    MetricRow(
                        "Recorded",
                        "${formatSessionDuration(report.durationMillis)} · ${report.fpsAvailableSamplesCount} FPS / ${report.tempSamplesCelsius.size} temp / ${report.gpuLoadSamplesPercent.size} GPU",
                        ElectricCyan,
                    )
                    MetricRow("Avg FPS", if (report.hasFpsData) String.format(Locale.US, "%.1f fps", report.avgFps) else "Unavailable", NeonMint)
                    MetricRow("1% Low FPS", if (report.hasFpsData) String.format(Locale.US, "%.1f fps", report.onePercentLowFps) else "Unavailable", ElectricCyan)
                    MetricRow(
                        "Min / Max FPS",
                        if (report.hasFpsData && report.minFps != null && report.maxFps != null) {
                            String.format(Locale.US, "%.1f / %.1f fps", report.minFps, report.maxFps)
                        } else {
                            "Unavailable"
                        },
                        MaterialTheme.colorScheme.onSurface,
                    )
                    MetricRow(
                        "Temperature (Min / Peak)",
                        String.format(Locale.US, "%.1f°C / %.1f°C", report.minTempCelsius, report.maxTempCelsius),
                        if (report.thermalThrottled) ThermalRed else AmberWarning,
                    )
                    MetricRow(
                        "GPU Utilization (Avg / Peak)",
                        if (report.avgGpuLoadPercent != null) {
                            String.format(
                                Locale.US,
                                "%.1f%% / %.1f%%",
                                report.avgGpuLoadPercent,
                                report.peakGpuLoadPercent ?: report.avgGpuLoadPercent,
                            )
                        } else {
                            "Unavailable"
                        },
                        ElectricCyan,
                    )
                    MetricRow(
                        "RAM Used (Avg / Peak)",
                        "${report.avgRamUsedMb} MB / ${report.peakRamUsedMb} MB",
                        MaterialTheme.colorScheme.onSurface,
                    )
                    MetricRow(
                        "Pre-launch RAM Freed",
                        "${report.ramFreedBeforeLaunchMb} MB",
                        NeonMint,
                    )
                    MetricRow(
                        "Battery Drain",
                        "${report.batteryStartPercent}% -> ${report.batteryEndPercent}% (-${report.batteryDrainPercent}%)",
                        AmberWarning,
                    )
                    MetricRow(
                        "Super Boost Totals",
                        if (report.superBoostUsed) {
                            "${report.superBoostCyclesRun} cycles · ${report.superBoostAppsStopped} stopped · ${report.superBoostMbFreedTotal} MB"
                        } else {
                            "Off"
                        },
                        if (report.superBoostUsed) NeonMint else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "chart_fps") {
                TelemetryLineChartCard(
                    title = "FPS Over Time",
                    unit = "FPS",
                    samples = report.fpsSamples,
                    lineColor = NeonMint,
                    durationSeconds = durationSec,
                )
            }
            item(key = "chart_frametime") {
                TelemetryLineChartCard(
                    title = "Frame Time",
                    unit = "ms",
                    samples = report.frameTimeSamplesMs,
                    lineColor = ElectricCyan,
                    durationSeconds = durationSec,
                )
            }
            item(key = "chart_temp") {
                TelemetryLineChartCard(
                    title = "Battery Temperature",
                    unit = "°C",
                    samples = report.tempSamplesCelsius,
                    lineColor = AmberWarning,
                    durationSeconds = durationSec,
                )
            }
            item(key = "chart_gpu") {
                TelemetryLineChartCard(
                    title = "GPU Load",
                    unit = "%",
                    samples = report.gpuLoadSamplesPercent,
                    lineColor = ElectricCyan,
                    durationSeconds = durationSec,
                    fixedRange = 0f..100f,
                    modifier = Modifier.testTag("chart_gpu_card"),
                )
            }
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun SessionDetailsPreview() {
    FrameBoostTheme {
        SessionDetailsScreen(
            uiState = SessionDetailsUiState(
                isLoading = false,
                report = SessionReport(
                    id = 1L,
                    packageName = "com.supercell.clashroyale",
                    gameName = "Clash Royale",
                    profileUsed = PerformanceProfile.BALANCED,
                    startedAtMillis = 1_700_000_000_000L,
                    endedAtMillis = 1_700_000_120_000L,
                    avgFps = 59.1f,
                    onePercentLowFps = 50.4f,
                    minFps = 46f,
                    maxFps = 60.2f,
                    minTempCelsius = 31.2f,
                    maxTempCelsius = 33.4f,
                    batteryStartPercent = 82,
                    batteryEndPercent = 80,
                    batteryDrainPercent = 2,
                    avgRamUsedMb = 4400,
                    peakRamUsedMb = 4600,
                    ramFreedBeforeLaunchMb = 140,
                    thermalThrottled = false,
                    fpsSamples = listOf(58f, 60f, 59f, 57f, 60f),
                    frameTimeSamplesMs = listOf(17.2f, 16.6f, 16.9f, 17.5f, 16.6f),
                    tempSamplesCelsius = listOf(31.2f, 32.0f, 32.6f, 33.4f),
                    gpuLoadSamplesPercent = listOf(52f, 60f, 58f, 63f),
                    avgGpuLoadPercent = 58.2f,
                    peakGpuLoadPercent = 63f,
                    displayResolutionLabel = "864x1926",
                    displayScaleLabel = "0.8x",
                    superBoostUsed = true,
                    superBoostCyclesRun = 2,
                    superBoostAppsStopped = 3,
                    superBoostMbFreedTotal = 98,
                ),
            ),
            onBack = {},
            onExportCsv = {},
            onRequestDelete = {},
            onDismissDelete = {},
            onConfirmDelete = {},
        )
    }
}
