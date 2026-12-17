package com.frameboost.app.ui.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.ui.components.ObsidianCard
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.FrameBoostTheme
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.ObsidianElevated
import com.frameboost.app.ui.theme.ObsidianOutlineSubtle
import com.frameboost.app.ui.theme.ThermalRed
import java.util.Locale

/**
 * Stateful Compare Sessions route wired to [CompareSessionsViewModel].
 */
@Composable
fun CompareSessionsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CompareSessionsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    CompareSessionsScreen(
        uiState = uiState,
        onBack = onBack,
        modifier = modifier,
    )
}

/**
 * Stateless side-by-side comparison screen showing run conditions, measured deltas,
 * and honest warnings against assuming causation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareSessionsScreen(
    uiState: CompareSessionsUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.session_compare_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("compare_back")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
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

        val left = uiState.leftReport
        val right = uiState.rightReport
        val metrics = uiState.metrics
        if (left == null || right == null || metrics == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
            ) {
                ObsidianCard {
                    Text(
                        text = uiState.errorMessage ?: stringResource(R.string.session_compare_pick_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ThermalRed,
                    )
                }
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("compare_sessions_list"),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "honest_warning") {
                ObsidianCard(borderColor = AmberWarning.copy(alpha = 0.6f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = AmberWarning)
                        Text(
                            text = "Observational Comparison",
                            style = MaterialTheme.typography.titleMedium,
                            color = AmberWarning,
                        )
                    }
                    Text(
                        text = stringResource(R.string.session_compare_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    metrics.conditionWarnings.forEach { warning ->
                        Text(
                            text = "• $warning",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning,
                        )
                    }
                }
            }

            item(key = "headers") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SessionHeaderPill(title = "Run A", report = left, modifier = Modifier.weight(1f))
                    SessionHeaderPill(title = "Run B", report = right, modifier = Modifier.weight(1f))
                }
            }

            item(key = "side_by_side_metrics") {
                ObsidianCard {
                    Text(text = "Side-by-Side Measurements (B vs A)", style = MaterialTheme.typography.titleMedium)
                    HorizontalDivider(color = ObsidianOutlineSubtle)
                    ComparisonMetricRow(
                        label = "Avg FPS",
                        leftValue = if (left.hasFpsData) String.format(Locale.US, "%.1f", left.avgFps) else "Unavailable",
                        rightValue = if (right.hasFpsData) String.format(Locale.US, "%.1f", right.avgFps) else "Unavailable",
                        deltaValue = SessionComparisonMetrics.formatSignedDelta(metrics.avgFpsDelta, "fps"),
                    )
                    ComparisonMetricRow(
                        label = "1% Low FPS",
                        leftValue = if (left.hasFpsData) String.format(Locale.US, "%.1f", left.onePercentLowFps) else "Unavailable",
                        rightValue = if (right.hasFpsData) String.format(Locale.US, "%.1f", right.onePercentLowFps) else "Unavailable",
                        deltaValue = SessionComparisonMetrics.formatSignedDelta(metrics.onePercentLowDelta, "fps"),
                    )
                    ComparisonMetricRow(
                        label = "Frame Time StdDev",
                        leftValue = metrics.leftFrameTimeStdDevMs?.let {
                            String.format(Locale.US, "%.1f ms", it)
                        } ?: "Unavailable",
                        rightValue = metrics.rightFrameTimeStdDevMs?.let {
                            String.format(Locale.US, "%.1f ms", it)
                        } ?: "Unavailable",
                        deltaValue = if (metrics.leftFrameTimeStdDevMs != null && metrics.rightFrameTimeStdDevMs != null) {
                            SessionComparisonMetrics.formatSignedDelta(
                                metrics.rightFrameTimeStdDevMs - metrics.leftFrameTimeStdDevMs,
                                "ms",
                            )
                        } else {
                            "Unavailable"
                        },
                    )
                    ComparisonMetricRow(
                        label = "Peak Temperature",
                        leftValue = String.format(Locale.US, "%.1f°C", left.maxTempCelsius),
                        rightValue = String.format(Locale.US, "%.1f°C", right.maxTempCelsius),
                        deltaValue = SessionComparisonMetrics.formatSignedDelta(metrics.maxTempDeltaCelsius, "°C"),
                    )
                    ComparisonMetricRow(
                        label = "Avg GPU Load",
                        leftValue = left.avgGpuLoadPercent?.let {
                            String.format(Locale.US, "%.1f%%", it)
                        } ?: "Unavailable",
                        rightValue = right.avgGpuLoadPercent?.let {
                            String.format(Locale.US, "%.1f%%", it)
                        } ?: "Unavailable",
                        deltaValue = SessionComparisonMetrics.formatSignedDelta(metrics.avgGpuLoadDeltaPercent, "%"),
                    )
                    ComparisonMetricRow(
                        label = "Avg RAM Used",
                        leftValue = "${left.avgRamUsedMb} MB",
                        rightValue = "${right.avgRamUsedMb} MB",
                        deltaValue = "${if (metrics.avgRamDeltaMb >= 0) "+" else ""}${metrics.avgRamDeltaMb} MB",
                    )
                    ComparisonMetricRow(
                        label = "Duration",
                        leftValue = formatSessionDuration(left.durationMillis),
                        rightValue = formatSessionDuration(right.durationMillis),
                        deltaValue = SessionComparisonMetrics.formatSignedDurationDelta(metrics.durationDeltaSeconds),
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionHeaderPill(
    title: String,
    report: SessionReport,
    modifier: Modifier = Modifier,
) {
    ObsidianCard(modifier = modifier, contentPadding = 12.dp, verticalSpacing = 4.dp) {
        Text(text = title, style = MaterialTheme.typography.labelLarge, color = ElectricCyan)
        Text(text = report.gameName, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Text(
            text = "${report.profileUsed.displayName} · ${report.displayScaleLabel ?: "1.0x"}",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = if (report.superBoostUsed) "Super Boost: ${report.superBoostMbFreedTotal} MB" else "Super Boost Off",
            style = MaterialTheme.typography.labelSmall,
            color = if (report.superBoostUsed) NeonMint else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ComparisonMetricRow(
    label: String,
    leftValue: String,
    rightValue: String,
    deltaValue: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "A: $leftValue",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "B: $rightValue",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = deltaValue,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = ElectricCyan,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun CompareSessionsPreview() {
    val left = SessionReport(
        id = 1L,
        packageName = "com.supercell.clashroyale",
        gameName = "Clash Royale",
        profileUsed = PerformanceProfile.BALANCED,
        startedAtMillis = 0L,
        endedAtMillis = 120_000L,
        avgFps = 55.2f,
        onePercentLowFps = 43.0f,
        minTempCelsius = 31.0f,
        maxTempCelsius = 34.5f,
        batteryStartPercent = 85,
        batteryEndPercent = 83,
        batteryDrainPercent = 2,
        avgRamUsedMb = 4600,
        peakRamUsedMb = 4800,
        ramFreedBeforeLaunchMb = 80,
        thermalThrottled = false,
        displayScaleLabel = "1.0x",
        avgGpuLoadPercent = 88f,
        fpsAvailableSamplesCount = 120,
    )
    val right = left.copy(
        id = 2L,
        avgFps = 59.4f,
        onePercentLowFps = 51.2f,
        maxTempCelsius = 33.1f,
        displayScaleLabel = "0.8x",
        avgGpuLoadPercent = 66f,
        superBoostUsed = true,
        superBoostMbFreedTotal = 90,
    )
    FrameBoostTheme {
        CompareSessionsScreen(
            uiState = CompareSessionsUiState(
                isLoading = false,
                leftReport = left,
                rightReport = right,
                metrics = SessionComparisonMetrics.compute(left, right),
            ),
            onBack = {},
        )
    }
}
