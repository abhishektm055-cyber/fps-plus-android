package com.frameboost.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.OverlayServiceState
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.model.StorageHealth
import com.frameboost.app.domain.model.ThermalLevel
import com.frameboost.app.domain.shizuku.PendingDisplayConfirm
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.superboost.SuperBoostCycleRecord
import com.frameboost.app.domain.superboost.SuperBoostMode
import com.frameboost.app.domain.superboost.SuperBoostState
import com.frameboost.app.domain.telemetry.LiveDeviceStatus
import com.frameboost.app.service.PerformanceOverlayService
import com.frameboost.app.ui.components.ObsidianCard
import com.frameboost.app.ui.components.SharedDisplayScaleConfirmDialog
import com.frameboost.app.ui.components.StatusPill
import com.frameboost.app.ui.debug.DebugToolHomeSection
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.AmberWarningContainer
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.ElectricCyanContainer
import com.frameboost.app.ui.theme.FrameBoostTheme
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.NeonMintContainer
import com.frameboost.app.ui.theme.ObsidianElevated
import com.frameboost.app.ui.theme.ObsidianOutline
import com.frameboost.app.ui.theme.ObsidianOutlineSubtle
import com.frameboost.app.ui.theme.TextOnAccent
import com.frameboost.app.ui.theme.ThermalRed
import com.frameboost.app.ui.theme.ThermalRedContainer
import com.frameboost.app.util.PermissionIntentFactory
import java.util.Locale

private const val BYTES_PER_GB = 1024.0 * 1024.0 * 1024.0

/**
 * Stateful Home screen route wired to [HomeViewModel] and lifecycle-aware polling.
 */
@Composable
fun HomeRoute(
    onOpenShizukuSetup: () -> Unit,
    onOpenGamesTab: () -> Unit,
    onOpenDebugScreen: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        viewModel.setScreenVisible(true)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.setScreenVisible(false)
    }

    HomeContent(
        uiState = uiState,
        onSelectGame = viewModel::selectGame,
        onSelectProfilePreset = viewModel::selectProfilePreset,
        onOptimizeAndLaunch = {
            viewModel.optimizeAndLaunch { pkg, expanded ->
                PerformanceOverlayService.startOverlay(
                    context = context,
                    targetPackage = pkg,
                    expandedByDefault = expanded,
                )
            }
        },
        onEndSession = {
            viewModel.endActiveSession {
                PerformanceOverlayService.stopOverlay(context)
            }
        },
        onToggleSuperBoost = viewModel::toggleSuperBoost,
        onConfirmSuperBoostDeepWarning = viewModel::confirmSuperBoostDeepWarning,
        onDismissSuperBoostDeepWarning = viewModel::dismissSuperBoostDeepWarning,
        onRequestShizukuPermission = viewModel::requestShizukuPermission,
        onOpenShizukuSetup = onOpenShizukuSetup,
        onOpenOverlayPermission = {
            val factory = PermissionIntentFactory()
            factory.openSafely(context, factory.overlayPermissionIntent(context.packageName))
        },
        onStartOverlay = {
            PerformanceOverlayService.startOverlay(
                context = context,
                targetPackage = uiState.selectedGame?.packageName,
                expandedByDefault = uiState.appSettings.overlayExpandedByDefault,
            )
        },
        onStopOverlay = {
            PerformanceOverlayService.stopOverlay(context)
        },
        onApplyResolution08x = viewModel::applyResolution08x,
        onConfirmDisplayScale = viewModel::confirmDisplayScale,
        onResetDisplayScale = viewModel::resetDisplayScale,
        onOpenGamesTab = onOpenGamesTab,
        onOpenDebugScreen = onOpenDebugScreen,
        modifier = modifier,
    )
}

/**
 * Stateless Home screen layout built for high-contrast obsidian readability,
 * one-handed reachability, and minimal animation overhead on low-RAM devices.
 */
@Composable
internal fun HomeContent(
    uiState: HomeUiState,
    onSelectGame: (String) -> Unit,
    onSelectProfilePreset: (PerformanceProfile) -> Unit,
    onOptimizeAndLaunch: () -> Unit,
    onEndSession: () -> Unit,
    onToggleSuperBoost: (Boolean) -> Unit,
    onConfirmSuperBoostDeepWarning: () -> Unit,
    onDismissSuperBoostDeepWarning: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuSetup: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit,
    onApplyResolution08x: () -> Unit,
    onConfirmDisplayScale: () -> Unit,
    onResetDisplayScale: () -> Unit,
    onOpenGamesTab: () -> Unit,
    onOpenDebugScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    uiState.pendingDisplayConfirm?.let { confirm ->
        SharedDisplayScaleConfirmDialog(
            confirm = confirm,
            onConfirm = onConfirmDisplayScale,
            onRevert = onResetDisplayScale,
        )
    }

    if (uiState.showSuperBoostDeepWarningDialog) {
        AlertDialog(
            onDismissRequest = onDismissSuperBoostDeepWarning,
            title = { Text(text = stringResource(R.string.super_boost_deep_warning_title)) },
            text = { Text(text = stringResource(R.string.super_boost_deep_warning_message)) },
            confirmButton = {
                Button(onClick = onConfirmSuperBoostDeepWarning) {
                    Text(text = stringResource(R.string.super_boost_title))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSuperBoostDeepWarning) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_list"),
        contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            HomeHeader(isSessionActive = uiState.activeSession != null)
        }

        if (uiState.isLoading) {
            item(key = "loading") {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = NeonMint,
                    trackColor = ObsidianElevated,
                )
            }
        }

        item(key = "launch_card") {
            PrimaryLaunchCard(
                uiState = uiState,
                onSelectGame = onSelectGame,
                onSelectProfilePreset = onSelectProfilePreset,
                onOptimizeAndLaunch = onOptimizeAndLaunch,
                onEndSession = onEndSession,
                onOpenGamesTab = onOpenGamesTab,
            )
        }

        item(key = "super_boost_card") {
            SuperBoostHomeCard(
                enabled = uiState.appSettings.superBoostEnabled,
                ramThresholdPercent = uiState.appSettings.superBoostAvailRamThresholdPercent,
                superBoostState = uiState.overlayState.superBoost,
                onToggle = onToggleSuperBoost,
            )
        }

        item(key = "telemetry_row_1") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RamTelemetryCard(
                    status = uiState.deviceStatus,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                ThermalTelemetryCard(
                    status = uiState.deviceStatus,
                    thresholdCelsius = uiState.appSettings.thermalThresholdCelsius,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }

        item(key = "telemetry_row_2") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StorageTelemetryCard(
                    storageHealth = uiState.preLaunchConditions?.storageHealth,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                ShizukuStatusCard(
                    shizukuState = uiState.shizukuState,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenSetup = onOpenShizukuSetup,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }

        item(key = "overlay_and_display") {
            OverlayAndDisplayCard(
                overlayState = uiState.overlayState,
                hasOverlayPermission = uiState.preLaunchConditions?.hasOverlayAccess ?: true,
                deviceStatus = uiState.deviceStatus,
                shizukuState = uiState.shizukuState,
                isApplyingDisplayScale = uiState.isApplyingDisplayScale,
                onOpenOverlayPermission = onOpenOverlayPermission,
                onStartOverlay = onStartOverlay,
                onStopOverlay = onStopOverlay,
                onApplyResolution08x = onApplyResolution08x,
                onResetDisplayScale = onResetDisplayScale,
                onOpenShizukuSetup = onOpenShizukuSetup,
            )
        }

        item(key = "last_session") {
            LastSessionSummaryCard(latestReport = uiState.latestReport)
        }

        item(key = "debug_entry") {
            DebugToolHomeSection(onOpenDebugScreen = onOpenDebugScreen)
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HomeHeader(isSessionActive: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StatusPill(
            label = stringResource(
                if (isSessionActive) R.string.home_status_active_session else R.string.home_status_idle,
            ),
            icon = if (isSessionActive) Icons.Outlined.CheckCircle else Icons.Outlined.Speed,
            accentColor = if (isSessionActive) NeonMint else ElectricCyan,
            containerColor = if (isSessionActive) NeonMintContainer else ElectricCyanContainer,
        )
    }
}

@Composable
private fun PrimaryLaunchCard(
    uiState: HomeUiState,
    onSelectGame: (String) -> Unit,
    onSelectProfilePreset: (PerformanceProfile) -> Unit,
    onOptimizeAndLaunch: () -> Unit,
    onEndSession: () -> Unit,
    onOpenGamesTab: () -> Unit,
) {
    val selectedGame = uiState.selectedGame
    val isReadyBorder = uiState.activeSession == null &&
        !uiState.overlayState.isRunning &&
        !uiState.isLaunching &&
        selectedGame != null

    ObsidianCard(
        borderColor = if (isReadyBorder) NeonMint.copy(alpha = 0.72f) else ObsidianOutlineSubtle,
    ) {
        if (selectedGame == null) {
            Text(
                text = stringResource(R.string.home_no_game_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.home_no_game_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onOpenGamesTab,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(text = stringResource(R.string.nav_games))
            }
        } else {
            Text(
                text = stringResource(R.string.home_select_game_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                uiState.games.forEach { game ->
                    FilterChip(
                        selected = game.packageName == selectedGame.packageName,
                        onClick = { onSelectGame(game.packageName) },
                        label = {
                            Text(
                                text = game.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonMintContainer,
                            selectedLabelColor = NeonMint,
                        ),
                    )
                }
            }

            Text(
                text = stringResource(R.string.home_profile_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PerformanceProfile.entries.forEach { preset ->
                    val isSelected = selectedGame.profile == preset
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 48.dp)
                            .semantics { selected = isSelected }
                            .clickable(role = Role.RadioButton) {
                                onSelectProfilePreset(preset)
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) ElectricCyanContainer else ObsidianElevated,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) ElectricCyan else ObsidianOutline,
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = preset.displayLabel(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (isSelected) ElectricCyan else MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (uiState.activeSession == null) {
                Button(
                    onClick = onOptimizeAndLaunch,
                    enabled = !uiState.isLaunching,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("optimize_launch_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonMint,
                        contentColor = TextOnAccent,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (uiState.isLaunching) R.string.home_cta_launching else R.string.home_cta_optimize_and_launch,
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onEndSession,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AmberWarning),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.home_cta_end_session))
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.feedbackMessage != null || uiState.errorMessage != null,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(180)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                uiState.feedbackMessage?.let { msg ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Status",
                            tint = NeonMint,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = NeonMint,
                        )
                    }
                }
                uiState.errorMessage?.let { err ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Error",
                            tint = ThermalRed,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ThermalRed,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SuperBoostHomeCard(
    enabled: Boolean,
    ramThresholdPercent: Int,
    superBoostState: SuperBoostState,
    onToggle: (Boolean) -> Unit,
) {
    val oneLineStatus = when {
        !enabled -> stringResource(R.string.home_sb_status_off)
        superBoostState.lastCycleRecord == null -> stringResource(
            R.string.home_sb_status_waiting,
            superBoostState.activeIntervalSeconds,
        )
        superBoostState.lastCycleRecord.skippedReason != null -> stringResource(
            R.string.home_sb_status_skipped,
            superBoostState.lastCycleRecord.skippedReason,
        )
        superBoostState.lastCycleRecord.ramFreedMb > 0 -> stringResource(
            R.string.home_sb_status_freed,
            superBoostState.lastCycleRecord.ramFreedMb,
            superBoostState.lastCycleRecord.appsStoppedCount,
        )
        else -> stringResource(
            R.string.home_sb_status_delta,
            superBoostState.lastCycleRecord.ramFreedMb,
            superBoostState.lastCycleRecord.appsStoppedCount,
        )
    }

    ObsidianCard(
        borderColor = if (enabled) NeonMint.copy(alpha = 0.55f) else ObsidianOutlineSubtle,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.super_boost_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = oneLineStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) NeonMint else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("home_super_boost_switch"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = TextOnAccent,
                    checkedTrackColor = NeonMint,
                ),
            )
        }
        Text(
            text = stringResource(R.string.home_sb_description, ramThresholdPercent),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RamTelemetryCard(
    status: LiveDeviceStatus,
    modifier: Modifier = Modifier,
) {
    val animatedUsedMb by animateIntAsState(
        targetValue = status.usedRamMb,
        animationSpec = tween(durationMillis = 250),
        label = "ram_used_mb",
    )
    ObsidianCard(
        modifier = modifier,
        contentPadding = 12.dp,
        verticalSpacing = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Memory,
                contentDescription = stringResource(R.string.home_card_ram),
                tint = ElectricCyan,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.home_card_ram),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val mainReadout = if (status.totalRamMb > 0) {
            String.format(
                Locale.US,
                "%.1f/%.1f GB",
                animatedUsedMb / 1024.0,
                status.totalRamMb / 1024.0,
            )
        } else {
            "--"
        }
        Text(
            text = mainReadout,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 18.sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (status.totalRamMb > 0) {
                "${status.availableRamMb} MB free (${status.availRamPercent}%)"
            } else {
                "Unavailable"
            },
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
            color = if (status.totalRamMb > 0 && status.availRamPercent <= 20) AmberWarning else ElectricCyan,
        )
    }
}

@Composable
private fun ThermalTelemetryCard(
    status: LiveDeviceStatus,
    thresholdCelsius: Float,
    modifier: Modifier = Modifier,
) {
    val tempExceeded = status.batteryTempCelsius != null && status.batteryTempCelsius >= thresholdCelsius
    val accent = when {
        tempExceeded || status.thermalLevel == ThermalLevel.SEVERE || status.thermalLevel == ThermalLevel.CRITICAL -> ThermalRed
        status.thermalLevel == ThermalLevel.MODERATE -> AmberWarning
        else -> NeonMint
    }
    ObsidianCard(
        modifier = modifier,
        borderColor = if (tempExceeded) ThermalRed.copy(alpha = 0.7f) else ObsidianOutlineSubtle,
        contentPadding = 12.dp,
        verticalSpacing = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Thermostat,
                contentDescription = stringResource(R.string.home_card_thermal),
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.home_card_thermal),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val tempText = status.batteryTempCelsius?.let { String.format(Locale.US, "%.1f °C", it) } ?: "--"
        Text(
            text = tempText,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
            color = accent,
        )
        val batteryPart = status.batteryPercent?.let { "$it% · " } ?: ""
        Text(
            text = "$batteryPart${status.thermalLevel.label}",
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StorageTelemetryCard(
    storageHealth: StorageHealth?,
    modifier: Modifier = Modifier,
) {
    val isLow = storageHealth?.isLowStorage == true
    val accent = if (isLow) AmberWarning else NeonMint
    ObsidianCard(
        modifier = modifier,
        borderColor = if (isLow) AmberWarning.copy(alpha = 0.7f) else ObsidianOutlineSubtle,
        contentPadding = 12.dp,
        verticalSpacing = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (isLow) Icons.Outlined.WarningAmber else Icons.Outlined.Storage,
                contentDescription = stringResource(R.string.home_card_storage),
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.home_card_storage),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val pctText = storageHealth?.let { String.format(Locale.US, "%.1f%% free", it.freePercent) } ?: "--"
        Text(
            text = pctText,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
            color = accent,
        )
        val subText = storageHealth?.let {
            val gb = String.format(Locale.US, "%.1f GB free", it.availableBytes / BYTES_PER_GB)
            if (it.isLowStorage) "Low (<15%) · $gb" else gb
        } ?: "Checking..."
        Text(
            text = subText,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShizukuStatusCard(
    shizukuState: ShizukuConnectionState,
    onRequestPermission: () -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (labelRes, color) = when (shizukuState) {
        ShizukuConnectionState.GRANTED -> R.string.home_shizuku_granted to NeonMint
        ShizukuConnectionState.PERMISSION_NEEDED -> R.string.home_shizuku_permission_needed to AmberWarning
        ShizukuConnectionState.NOT_RUNNING -> R.string.home_shizuku_not_running to AmberWarning
        ShizukuConnectionState.NOT_INSTALLED -> R.string.home_shizuku_not_installed to MaterialTheme.colorScheme.onSurfaceVariant
    }

    ObsidianCard(
        modifier = modifier,
        contentPadding = 12.dp,
        verticalSpacing = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Terminal,
                contentDescription = stringResource(R.string.home_card_shizuku),
                tint = color,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.home_card_shizuku),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.titleMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (shizukuState == ShizukuConnectionState.PERMISSION_NEEDED) {
            OutlinedButton(
                onClick = onRequestPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_shizuku_grant),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        } else {
            OutlinedButton(
                onClick = onOpenSetup,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_shizuku_open_setup),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun OverlayAndDisplayCard(
    overlayState: OverlayServiceState,
    hasOverlayPermission: Boolean,
    deviceStatus: LiveDeviceStatus,
    shizukuState: ShizukuConnectionState,
    isApplyingDisplayScale: Boolean,
    onOpenOverlayPermission: () -> Unit,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit,
    onApplyResolution08x: () -> Unit,
    onResetDisplayScale: () -> Unit,
    onOpenShizukuSetup: () -> Unit,
) {
    ObsidianCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Layers,
                    contentDescription = stringResource(R.string.home_card_overlay),
                    tint = if (overlayState.isRunning) NeonMint else ElectricCyan,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = stringResource(R.string.home_card_overlay),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            !hasOverlayPermission -> stringResource(R.string.home_overlay_permission_missing)
                            overlayState.isRunning -> stringResource(R.string.home_overlay_running)
                            else -> stringResource(R.string.home_overlay_stopped)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            !hasOverlayPermission -> AmberWarning
                            overlayState.isRunning -> NeonMint
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            if (!hasOverlayPermission) {
                OutlinedButton(
                    onClick = onOpenOverlayPermission,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(text = stringResource(R.string.home_overlay_enable_permission))
                }
            } else if (overlayState.isRunning) {
                OutlinedButton(
                    onClick = onStopOverlay,
                    modifier = Modifier.heightIn(min = 44.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ThermalRed),
                    border = BorderStroke(1.dp, ThermalRed),
                ) {
                    Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(text = stringResource(R.string.home_overlay_stop))
                }
            } else {
                OutlinedButton(
                    onClick = onStartOverlay,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(text = stringResource(R.string.home_overlay_start))
                }
            }
        }

        HorizontalDivider(color = ObsidianOutlineSubtle)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.AspectRatio,
                contentDescription = stringResource(R.string.home_card_display_scale),
                tint = ElectricCyan,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_card_display_scale),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = deviceStatus.displayLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (deviceStatus.isDisplayScaledOverride) NeonMint else ElectricCyan,
                )
            }
        }

        if (shizukuState != ShizukuConnectionState.GRANTED) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.home_display_requires_shizuku),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onOpenShizukuSetup) {
                    Text(text = stringResource(R.string.home_shizuku_open_setup))
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onApplyResolution08x,
                    enabled = !isApplyingDisplayScale,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyanContainer,
                        contentColor = ElectricCyan,
                    ),
                ) {
                    Text(text = stringResource(R.string.home_display_apply_08x))
                }
                if (deviceStatus.isDisplayScaledOverride) {
                    OutlinedButton(
                        onClick = onResetDisplayScale,
                        enabled = !isApplyingDisplayScale,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, AmberWarning),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning),
                    ) {
                        Text(text = stringResource(R.string.home_display_reset))
                    }
                }
            }
        }
    }
}

@Composable
private fun LastSessionSummaryCard(latestReport: SessionReport?) {
    ObsidianCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.BatteryChargingFull,
                    contentDescription = stringResource(R.string.home_card_last_session),
                    tint = ElectricCyan,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.home_card_last_session),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            latestReport?.let {
                StatusPill(
                    label = it.profileUsed.displayLabel(),
                    icon = Icons.Outlined.Info,
                    accentColor = ElectricCyan,
                    containerColor = ElectricCyanContainer,
                )
            }
        }

        if (latestReport == null) {
            Text(
                text = stringResource(R.string.home_last_session_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = latestReport.gameName,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SummaryStatColumn(
                    label = stringResource(R.string.home_metric_avg_fps),
                    value = if (latestReport.hasFpsData) {
                        String.format(Locale.US, "%.1f", latestReport.avgFps)
                    } else {
                        "Unavailable"
                    },
                    color = if (latestReport.hasFpsData) NeonMint else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                SummaryStatColumn(
                    label = stringResource(R.string.home_metric_one_percent_low),
                    value = if (latestReport.hasFpsData) {
                        String.format(Locale.US, "%.1f", latestReport.onePercentLowFps)
                    } else {
                        "Unavailable"
                    },
                    color = if (latestReport.hasFpsData) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                SummaryStatColumn(
                    label = stringResource(R.string.home_metric_max_temp),
                    value = String.format(Locale.US, "%.1f°C", latestReport.maxTempCelsius),
                    color = AmberWarning,
                    modifier = Modifier.weight(1f),
                )
                SummaryStatColumn(
                    label = stringResource(R.string.home_metric_ram_freed),
                    value = "${latestReport.ramFreedBeforeLaunchMb} MB",
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SummaryStatColumn(
    label: String,
    value: String,
    color: Color,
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
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
            color = color,
        )
    }
}

private fun PerformanceProfile.displayLabel(): String = when (this) {
    PerformanceProfile.BATTERY_SAVER -> "Battery Saver"
    PerformanceProfile.BALANCED -> "Balanced"
    PerformanceProfile.MAX_PERFORMANCE -> "Max Performance"
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun HomeContentPopulatedPreview() {
    FrameBoostTheme {
        HomeContent(
            uiState = HomeUiState(
                isLoading = false,
                games = listOf(
                    GameProfile(
                        packageName = "com.supercell.clashroyale",
                        displayName = "Clash Royale",
                        profile = PerformanceProfile.BALANCED,
                    ),
                    GameProfile(
                        packageName = "com.Psyonix.RL2D",
                        displayName = "RL Sideswipe",
                        profile = PerformanceProfile.MAX_PERFORMANCE,
                    ),
                ),
                selectedGame = GameProfile(
                    packageName = "com.supercell.clashroyale",
                    displayName = "Clash Royale",
                    profile = PerformanceProfile.BALANCED,
                ),
                deviceStatus = LiveDeviceStatus(
                    availableRamMb = 2810,
                    totalRamMb = 7462,
                    batteryPercent = 82,
                    batteryTempCelsius = 32.4f,
                    rawThermalStatus = 1,
                    thermalLevel = ThermalLevel.LIGHT,
                    displayWidthPx = 864,
                    displayHeightPx = 1926,
                    displayDensityDpi = 360,
                    isDisplayScaledOverride = true,
                ),
                shizukuState = ShizukuConnectionState.GRANTED,
                appSettings = AppSettings(
                    superBoostEnabled = true,
                    superBoostAvailRamThresholdPercent = 35,
                ),
                overlayState = OverlayServiceState(
                    superBoost = SuperBoostState(
                        enabled = true,
                        lastCycleRecord = SuperBoostCycleRecord(
                            cycleNumber = 2,
                            timestampMillis = 0L,
                            mode = SuperBoostMode.DEEP,
                            appsStoppedCount = 2,
                            ramBeforeMb = 2630,
                            ramAfterMb = 2813,
                            ramFreedMb = 183,
                            availRamPercentBefore = 35.2f,
                        ),
                    ),
                ),
                latestReport = SessionReport(
                    id = 1L,
                    packageName = "com.supercell.clashroyale",
                    gameName = "Clash Royale",
                    profileUsed = PerformanceProfile.BALANCED,
                    startedAtMillis = 0L,
                    endedAtMillis = 300_000L,
                    avgFps = 59.3f,
                    onePercentLowFps = 50.1f,
                    minTempCelsius = 31.0f,
                    maxTempCelsius = 32.9f,
                    batteryStartPercent = 84,
                    batteryEndPercent = 82,
                    batteryDrainPercent = 2,
                    avgRamUsedMb = 4650,
                    peakRamUsedMb = 4900,
                    ramFreedBeforeLaunchMb = 140,
                    thermalThrottled = false,
                ),
            ),
            onSelectGame = {},
            onSelectProfilePreset = {},
            onOptimizeAndLaunch = {},
            onEndSession = {},
            onToggleSuperBoost = {},
            onConfirmSuperBoostDeepWarning = {},
            onDismissSuperBoostDeepWarning = {},
            onRequestShizukuPermission = {},
            onOpenShizukuSetup = {},
            onOpenOverlayPermission = {},
            onStartOverlay = {},
            onStopOverlay = {},
            onApplyResolution08x = {},
            onConfirmDisplayScale = {},
            onResetDisplayScale = {},
            onOpenGamesTab = {},
            onOpenDebugScreen = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun HomeContentEmptyPreview() {
    FrameBoostTheme {
        HomeContent(
            uiState = HomeUiState(
                isLoading = false,
                games = emptyList(),
                selectedGame = null,
                shizukuState = ShizukuConnectionState.NOT_RUNNING,
            ),
            onSelectGame = {},
            onSelectProfilePreset = {},
            onOptimizeAndLaunch = {},
            onEndSession = {},
            onToggleSuperBoost = {},
            onConfirmSuperBoostDeepWarning = {},
            onDismissSuperBoostDeepWarning = {},
            onRequestShizukuPermission = {},
            onOpenShizukuSetup = {},
            onOpenOverlayPermission = {},
            onStartOverlay = {},
            onStopOverlay = {},
            onApplyResolution08x = {},
            onConfirmDisplayScale = {},
            onResetDisplayScale = {},
            onOpenGamesTab = {},
            onOpenDebugScreen = {},
        )
    }
}
