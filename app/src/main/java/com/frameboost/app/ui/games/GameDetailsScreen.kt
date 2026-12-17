package com.frameboost.app.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.service.PerformanceOverlayService
import com.frameboost.app.ui.components.AppIconThumbnail
import com.frameboost.app.ui.components.ObsidianCard
import com.frameboost.app.ui.components.ProfilePresetSelector
import com.frameboost.app.ui.components.SharedDisplayScaleConfirmDialog
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.ElectricCyanContainer
import com.frameboost.app.ui.theme.FrameBoostTheme
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.TextOnAccent
import com.frameboost.app.ui.theme.ThermalRed
import java.util.Locale

/**
 * Stateful per-game configuration route wired to [GameDetailsViewModel].
 */
@Composable
fun GameDetailsRoute(
    onBack: () -> Unit,
    onOpenShizukuSetup: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GameDetailsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    GameDetailsContent(
        uiState = uiState,
        onBack = onBack,
        onSelectProfile = viewModel::selectProfilePreset,
        onSetSuperBoostOverride = viewModel::setSuperBoostOverride,
        onSetOverlayOverride = viewModel::setOverlayOverride,
        onSetResolutionScale = viewModel::setResolutionScaleOverride,
        onSetBrightnessOverride = viewModel::setBrightnessOverride,
        onClearOverrides = viewModel::clearAllOverrides,
        onApplyResolutionNow = viewModel::applyConfiguredResolutionNow,
        onConfirmDisplayScale = viewModel::confirmDisplayScale,
        onResetDisplayScale = viewModel::resetDisplayScale,
        onOpenShizukuSetup = onOpenShizukuSetup,
        onRemoveFromLibrary = { viewModel.removeFromLibrary(onRemoved = onBack) },
        onLaunchGame = {
            viewModel.launchGame { pkg, expanded ->
                PerformanceOverlayService.startOverlay(
                    context = context,
                    targetPackage = pkg,
                    expandedByDefault = expanded,
                )
            }
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun GameDetailsContent(
    uiState: GameDetailsUiState,
    onBack: () -> Unit,
    onSelectProfile: (PerformanceProfile) -> Unit,
    onSetSuperBoostOverride: (Boolean?) -> Unit,
    onSetOverlayOverride: (Boolean?) -> Unit,
    onSetResolutionScale: (Int?) -> Unit,
    onSetBrightnessOverride: (Int?) -> Unit,
    onClearOverrides: () -> Unit,
    onApplyResolutionNow: () -> Unit,
    onConfirmDisplayScale: () -> Unit,
    onResetDisplayScale: () -> Unit,
    onOpenShizukuSetup: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
    onLaunchGame: () -> Unit,
    modifier: Modifier = Modifier,
) {
    uiState.pendingDisplayConfirm?.let { confirm ->
        SharedDisplayScaleConfirmDialog(
            confirm = confirm,
            onConfirm = onConfirmDisplayScale,
            onRevert = onResetDisplayScale,
        )
    }

    val profile = uiState.profile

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
                    Text(
                        text = profile?.displayName ?: stringResource(R.string.game_details_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    if (profile != null) {
                        IconButton(onClick = onRemoveFromLibrary) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.game_details_remove),
                                tint = ThermalRed,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(innerPadding),
                color = NeonMint,
            )
            return@Scaffold
        }

        if (profile == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                ObsidianCard {
                    Text(
                        text = stringResource(R.string.game_details_not_found),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "identity") {
                ObsidianCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppIconThumbnail(
                            packageName = profile.packageName,
                            contentDescription = profile.displayName,
                            size = 52.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.displayName,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = profile.packageName,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                color = ElectricCyan,
                            )
                        }
                    }
                    Button(
                        onClick = onLaunchGame,
                        enabled = !uiState.isLaunching,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("details_launch_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonMint,
                            contentColor = TextOnAccent,
                        ),
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.home_cta_optimize_and_launch),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                    uiState.feedbackMessage?.let {
                        Text(text = it, style = MaterialTheme.typography.bodyMedium, color = NeonMint)
                    }
                    uiState.errorMessage?.let {
                        Text(text = it, style = MaterialTheme.typography.bodyMedium, color = ThermalRed)
                    }
                }
            }

            item(key = "profile") {
                ObsidianCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.game_details_profile_section),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (profile.hasCustomOverrides()) {
                            TextButton(onClick = onClearOverrides) {
                                Text(text = stringResource(R.string.game_details_reset_overrides))
                            }
                        }
                    }
                    ProfilePresetSelector(
                        selectedProfile = profile.profile,
                        onSelectProfile = onSelectProfile,
                    )
                    Text(
                        text = profile.profile.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "overrides") {
                ObsidianCard {
                    Text(
                        text = stringResource(R.string.game_details_overrides_section),
                        style = MaterialTheme.typography.titleMedium,
                    )

                    Text(
                        text = stringResource(R.string.game_details_super_boost_pref),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    TriStateChips(
                        current = profile.superBoostOverride,
                        defaultLabel = "Global (${if (uiState.appSettings.superBoostEnabled) "On" else "Off"})",
                        onSelect = onSetSuperBoostOverride,
                        testTagPrefix = "details_sb",
                    )

                    Text(
                        text = stringResource(R.string.game_details_overlay_pref),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    TriStateChips(
                        current = profile.autoOverlayOverride,
                        defaultLabel = "Global (${if (uiState.appSettings.overlayEnabled) "On" else "Off"})",
                        onSelect = onSetOverlayOverride,
                        testTagPrefix = "details_overlay",
                    )

                    Text(
                        text = stringResource(R.string.game_details_brightness_pref),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            null to "Preset Default",
                            77 to "30%",
                            128 to "50%",
                            204 to "80%",
                        ).forEach { (level, label) ->
                            FilterChip(
                                selected = profile.brightnessOverride == level,
                                onClick = { onSetBrightnessOverride(level) },
                                label = { Text(text = label) },
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.game_details_resolution_pref),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            null to "Native (1.0x)",
                            90 to "0.9x",
                            80 to "0.8x",
                        ).forEach { (pct, label) ->
                            FilterChip(
                                selected = profile.resolutionScalePercentOverride == pct,
                                onClick = { onSetResolutionScale(pct) },
                                label = { Text(text = label) },
                            )
                        }
                    }

                    if (profile.resolutionScalePercentOverride != null && profile.resolutionScalePercentOverride < 100) {
                        Text(
                            text = stringResource(R.string.game_details_resolution_safety_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (uiState.shizukuState == ShizukuConnectionState.GRANTED) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = onApplyResolutionNow,
                                    enabled = !uiState.isApplyingDisplay,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricCyanContainer,
                                        contentColor = ElectricCyan,
                                    ),
                                ) {
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Apply %.1fx (15s confirm)",
                                            profile.resolutionScalePercentOverride / 100f,
                                        ),
                                    )
                                }
                                OutlinedButton(
                                    onClick = onResetDisplayScale,
                                    border = BorderStroke(1.dp, AmberWarning),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning),
                                ) {
                                    Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(text = stringResource(R.string.home_display_reset))
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenShizukuSetup,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = stringResource(R.string.home_display_requires_shizuku))
                            }
                        }
                    }
                }
            }

            item(key = "last_session") {
                val report = uiState.latestReport
                ObsidianCard {
                    Text(
                        text = stringResource(R.string.home_card_last_session),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (report == null) {
                        Text(
                            text = stringResource(R.string.game_details_no_report),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val fpsStr = if (report.hasFpsData) {
                            String.format(Locale.US, "%.1f FPS", report.avgFps)
                        } else {
                            "Unavailable"
                        }
                        val lowStr = if (report.hasFpsData) {
                            String.format(Locale.US, "%.1f FPS", report.onePercentLowFps)
                        } else {
                            "Unavailable"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = "Avg FPS / 1% Low", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "$fpsStr / $lowStr",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                color = NeonMint,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = "Max Temp", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = if (report.maxTempCelsius > 0f) {
                                    String.format(Locale.US, "%.1f °C", report.maxTempCelsius)
                                } else {
                                    "Unavailable"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                color = AmberWarning,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TriStateChips(
    current: Boolean?,
    defaultLabel: String,
    onSelect: (Boolean?) -> Unit,
    testTagPrefix: String,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterChip(
            selected = current == null,
            onClick = { onSelect(null) },
            label = { Text(text = defaultLabel) },
            modifier = Modifier.testTag("${testTagPrefix}_default"),
        )
        FilterChip(
            selected = current == true,
            onClick = { onSelect(true) },
            label = { Text(text = "On") },
            modifier = Modifier.testTag("${testTagPrefix}_on"),
        )
        FilterChip(
            selected = current == false,
            onClick = { onSelect(false) },
            label = { Text(text = "Off") },
            modifier = Modifier.testTag("${testTagPrefix}_off"),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun GameDetailsPreview() {
    FrameBoostTheme {
        GameDetailsContent(
            uiState = GameDetailsUiState(
                isLoading = false,
                profile = GameProfile(
                    packageName = "com.supercell.clashroyale",
                    displayName = "Clash Royale",
                    profile = PerformanceProfile.BALANCED,
                    superBoostOverride = true,
                    resolutionScalePercentOverride = 80,
                ),
                shizukuState = ShizukuConnectionState.GRANTED,
            ),
            onBack = {},
            onSelectProfile = {},
            onSetSuperBoostOverride = {},
            onSetOverlayOverride = {},
            onSetResolutionScale = {},
            onSetBrightnessOverride = {},
            onClearOverrides = {},
            onApplyResolutionNow = {},
            onConfirmDisplayScale = {},
            onResetDisplayScale = {},
            onOpenShizukuSetup = {},
            onRemoveFromLibrary = {},
            onLaunchGame = {},
        )
    }
}
