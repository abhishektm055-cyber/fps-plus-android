package com.frameboost.app.ui.reports

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.ui.components.AppIconThumbnail
import com.frameboost.app.ui.components.ObsidianCard
import com.frameboost.app.ui.components.StatusPill
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.AmberWarningContainer
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.ElectricCyanContainer
import com.frameboost.app.ui.theme.FrameBoostTheme
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.NeonMintContainer
import com.frameboost.app.ui.theme.ObsidianElevated
import com.frameboost.app.ui.theme.ObsidianOutlineSubtle
import com.frameboost.app.ui.theme.TextOnAccent
import com.frameboost.app.ui.theme.ThermalRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stateful Reports history route wired to [ReportsViewModel].
 */
@Composable
fun ReportsRoute(
    onOpenSessionDetails: (Long) -> Unit,
    onCompareSessions: (Long, Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReportsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    ReportsScreen(
        uiState = uiState,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onSelectGameFilter = viewModel::onSelectGameFilter,
        onToggleCompareMode = viewModel::toggleCompareMode,
        onToggleSessionForCompare = viewModel::toggleSessionForCompare,
        onLaunchCompare = {
            if (uiState.selectedForCompareIds.size == 2) {
                onCompareSessions(
                    uiState.selectedForCompareIds[0],
                    uiState.selectedForCompareIds[1],
                )
            }
        },
        onExportAllCsv = { viewModel.exportAllHistoryCsv(context) },
        onOpenSession = onOpenSessionDetails,
        modifier = modifier,
    )
}

/**
 * Stateless Reports history list showing recorded sessions, search & game filtering,
 * side-by-side compare selector, and CSV export.
 */
@Composable
fun ReportsScreen(
    uiState: ReportsUiState,
    onSearchQueryChanged: (String) -> Unit,
    onSelectGameFilter: (String?) -> Unit,
    onToggleCompareMode: () -> Unit,
    onToggleSessionForCompare: (Long) -> Unit,
    onLaunchCompare: () -> Unit,
    onExportAllCsv: () -> Unit,
    onOpenSession: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("reports_list"),
        contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.nav_reports),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.reports_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onToggleCompareMode,
                        enabled = uiState.allReports.size >= 2,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("reports_compare_mode_btn"),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (uiState.isCompareMode) {
                                "Cancel Compare (${uiState.selectedForCompareIds.size}/2)"
                            } else {
                                stringResource(R.string.reports_compare_btn)
                            },
                        )
                    }
                    OutlinedButton(
                        onClick = onExportAllCsv,
                        enabled = uiState.visibleReports.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("reports_export_all_btn"),
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(text = stringResource(R.string.reports_export_all))
                    }
                }
            }
        }

        if (uiState.isCompareMode) {
            item(key = "compare_banner") {
                ObsidianCard(borderColor = ElectricCyan.copy(alpha = 0.6f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Select 2 sessions (${uiState.selectedForCompareIds.size}/2)",
                            style = MaterialTheme.typography.titleSmall,
                            color = ElectricCyan,
                        )
                        Button(
                            onClick = onLaunchCompare,
                            enabled = uiState.selectedForCompareIds.size == 2,
                            modifier = Modifier.heightIn(min = 40.dp).testTag("reports_compare_go_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonMint,
                                contentColor = TextOnAccent,
                            ),
                        ) {
                            Text(text = "Compare Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item(key = "search_filter") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChanged,
                    modifier = Modifier.fillMaxWidth().testTag("reports_search_field"),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    placeholder = { Text(text = "Filter by game, preset, or scale") },
                    shape = RoundedCornerShape(14.dp),
                )
                if (uiState.availableGames.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = uiState.selectedGamePackage == null,
                                onClick = { onSelectGameFilter(null) },
                                label = { Text(text = stringResource(R.string.reports_filter_all)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonMintContainer,
                                    selectedLabelColor = NeonMint,
                                ),
                            )
                        }
                        items(uiState.availableGames, key = { it.packageName }) { game ->
                            FilterChip(
                                selected = uiState.selectedGamePackage == game.packageName,
                                onClick = { onSelectGameFilter(game.packageName) },
                                label = { Text(text = game.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricCyanContainer,
                                    selectedLabelColor = ElectricCyan,
                                ),
                            )
                        }
                    }
                }
            }
        }

        uiState.feedbackMessage?.let { msg ->
            item(key = "feedback") {
                Text(text = msg, style = MaterialTheme.typography.bodySmall, color = NeonMint)
            }
        }
        uiState.errorMessage?.let { err ->
            item(key = "error") {
                ObsidianCard(borderColor = ThermalRed.copy(alpha = 0.6f)) {
                    Text(text = err, style = MaterialTheme.typography.bodyMedium, color = ThermalRed)
                }
            }
        }

        if (uiState.isLoading) {
            item(key = "loading") {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = NeonMint,
                    trackColor = ObsidianElevated,
                )
            }
        } else if (uiState.visibleReports.isEmpty()) {
            item(key = "empty") {
                ObsidianCard {
                    Icon(
                        imageVector = Icons.Outlined.Assessment,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = if (uiState.allReports.isEmpty()) {
                            stringResource(R.string.reports_empty_title)
                        } else {
                            "No matching sessions"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (uiState.allReports.isEmpty()) {
                            stringResource(R.string.reports_empty_body)
                        } else {
                            "Try clearing the game filter or search query."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(uiState.visibleReports, key = { it.id }) { report ->
                val isSelectedForCompare = report.id in uiState.selectedForCompareIds
                SessionReportCard(
                    report = report,
                    isCompareMode = uiState.isCompareMode,
                    isSelectedForCompare = isSelectedForCompare,
                    onClick = {
                        if (uiState.isCompareMode) {
                            onToggleSessionForCompare(report.id)
                        } else {
                            onOpenSession(report.id)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SessionReportCard(
    report: SessionReport,
    isCompareMode: Boolean,
    isSelectedForCompare: Boolean,
    onClick: () -> Unit,
) {
    ObsidianCard(
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("session_card_${report.id}"),
        borderColor = if (isSelectedForCompare) NeonMint else ObsidianOutlineSubtle,
        contentPadding = 14.dp,
        verticalSpacing = 10.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isCompareMode) {
                Checkbox(
                    checked = isSelectedForCompare,
                    onCheckedChange = { onClick() },
                )
            }
            AppIconThumbnail(
                packageName = report.packageName,
                contentDescription = report.gameName,
                size = 42.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = report.gameName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sampleCount = maxOf(
                    report.fpsAvailableSamplesCount,
                    report.tempSamplesCelsius.size,
                    report.gpuLoadSamplesPercent.size,
                )
                val shortNote = if (report.durationMillis < MIN_RELIABLE_DURATION_SECONDS * 1000L || sampleCount < MIN_RELIABLE_SAMPLES) {
                    " · Short ($sampleCount pts)"
                } else {
                    " · $sampleCount pts"
                }
                Text(
                    text = "${formatSessionDateTime(report.startedAtMillis)} · ${formatSessionDuration(report.durationMillis)}$shortNote",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill(
                label = report.displayScaleLabel ?: "Native",
                icon = Icons.Outlined.Assessment,
                accentColor = if (report.displayScaleLabel != null && report.displayScaleLabel != "1.0x") {
                    ElectricCyan
                } else {
                    NeonMint
                },
                containerColor = ElectricCyanContainer,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetricMiniCell(
                label = stringResource(R.string.home_metric_avg_fps),
                value = if (report.hasFpsData) String.format(Locale.US, "%.1f", report.avgFps) else "Unavailable",
                color = if (report.hasFpsData) NeonMint else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            MetricMiniCell(
                label = stringResource(R.string.home_metric_one_percent_low),
                value = if (report.hasFpsData) String.format(Locale.US, "%.1f", report.onePercentLowFps) else "Unavailable",
                color = if (report.hasFpsData) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            MetricMiniCell(
                label = stringResource(R.string.home_metric_max_temp),
                value = String.format(Locale.US, "%.1f°C", report.maxTempCelsius),
                color = AmberWarning,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = report.profileUsed.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatusPill(
                label = if (report.superBoostUsed) {
                    "Super Boost: ${report.superBoostMbFreedTotal} MB"
                } else {
                    "Super Boost Off"
                },
                icon = Icons.Outlined.Bolt,
                accentColor = if (report.superBoostUsed) NeonMint else AmberWarning,
                containerColor = if (report.superBoostUsed) NeonMintContainer else AmberWarningContainer,
            )
        }
    }
}

@Composable
private fun MetricMiniCell(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun formatSessionDateTime(epochMillis: Long): String =
    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMillis))

internal fun formatSessionDuration(durationMillis: Long): String {
    val totalSeconds = (durationMillis / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun ReportsScreenPreview() {
    FrameBoostTheme {
        ReportsScreen(
            uiState = ReportsUiState(
                isLoading = false,
                visibleReports = listOf(
                    SessionReport(
                        id = 1L,
                        packageName = "com.supercell.clashroyale",
                        gameName = "Clash Royale",
                        profileUsed = PerformanceProfile.BALANCED,
                        startedAtMillis = 1_700_000_000_000L,
                        endedAtMillis = 1_700_000_180_000L,
                        avgFps = 59.3f,
                        onePercentLowFps = 51.0f,
                        minTempCelsius = 31.4f,
                        maxTempCelsius = 33.8f,
                        batteryStartPercent = 85,
                        batteryEndPercent = 83,
                        batteryDrainPercent = 2,
                        avgRamUsedMb = 4500,
                        peakRamUsedMb = 4700,
                        ramFreedBeforeLaunchMb = 120,
                        thermalThrottled = false,
                        displayScaleLabel = "0.8x",
                        superBoostUsed = true,
                        superBoostMbFreedTotal = 95,
                        fpsAvailableSamplesCount = 180,
                    ),
                ),
            ),
            onSearchQueryChanged = {},
            onSelectGameFilter = {},
            onToggleCompareMode = {},
            onToggleSessionForCompare = {},
            onLaunchCompare = {},
            onExportAllCsv = {},
            onOpenSession = {},
        )
    }
}
