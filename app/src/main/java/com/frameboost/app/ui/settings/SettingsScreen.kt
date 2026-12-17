package com.frameboost.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DisplaySettings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.SuperBoostModePreference
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.superboost.InstalledAppSummary
import com.frameboost.app.domain.superboost.SuperBoostCycleRecord
import com.frameboost.app.domain.superboost.SuperBoostMode
import com.frameboost.app.domain.superboost.SuperBoostState
import com.frameboost.app.domain.telemetry.LiveDeviceStatus
import com.frameboost.app.ui.components.AppIconThumbnail
import com.frameboost.app.ui.components.ObsidianCard
import com.frameboost.app.ui.components.ProfilePresetSelector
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
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Stateful Settings route wired to [SettingsViewModel].
 */
@Composable
fun SettingsRoute(
    onOpenShizukuSetup: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshLiveDiagnostics()
    }

    SettingsScreen(
        uiState = uiState,
        onSelectDefaultProfile = viewModel::setDefaultProfile,
        onReplayOnboarding = viewModel::replayOnboarding,
        onRequestResetPreferences = viewModel::requestResetPreferences,
        onDismissResetPreferences = viewModel::dismissResetPreferences,
        onConfirmResetPreferences = viewModel::confirmResetPreferences,
        onThermalThresholdChanged = viewModel::setThermalThresholdCelsius,
        onAutoBrightnessChanged = viewModel::setAutoLowerBrightnessOnThermal,
        onOverlayEnabledChanged = viewModel::setOverlayEnabled,
        onOverlayCompactDefaultChanged = { compact -> viewModel.setOverlayExpandedByDefault(!compact) },
        onResetOverlayPosition = viewModel::resetOverlayPosition,
        onMetricVisibilityChanged = viewModel::setOverlayMetricVisibility,
        onToggleSuperBoost = viewModel::onToggleSuperBoost,
        onConfirmSuperBoostDeepWarning = viewModel::confirmSuperBoostDeepWarning,
        onDismissSuperBoostDeepWarning = viewModel::dismissSuperBoostDeepWarning,
        onSelectSuperBoostInterval = viewModel::setSuperBoostIntervalSeconds,
        onSelectSuperBoostThreshold = viewModel::setSuperBoostRamThresholdPercent,
        onSelectSuperBoostMode = viewModel::setSuperBoostModePreference,
        onOpenProtectedAppsPicker = viewModel::openProtectedAppsPicker,
        onCloseProtectedAppsPicker = viewModel::closeProtectedAppsPicker,
        onProtectedSearchChanged = viewModel::onProtectedAppSearchChanged,
        onToggleProtectedPackage = viewModel::toggleProtectedPackage,
        onOpenShizukuSetup = onOpenShizukuSetup,
        onRequestShizukuPermission = viewModel::requestShizukuPermission,
        onApplyAnimationScale = viewModel::applyAnimationScale,
        onResetDisplayScale = viewModel::resetDisplayScale,
        modifier = modifier,
    )
}

/**
 * Stateless Settings screen containing General, Thermal & Battery, Overlay, Super Boost,
 * Shizuku Advanced Mode, Practical Tips, and Rootless Limitations sections.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onSelectDefaultProfile: (PerformanceProfile) -> Unit,
    onReplayOnboarding: () -> Unit,
    onRequestResetPreferences: () -> Unit,
    onDismissResetPreferences: () -> Unit,
    onConfirmResetPreferences: () -> Unit,
    onThermalThresholdChanged: (Float) -> Unit,
    onAutoBrightnessChanged: (Boolean) -> Unit,
    onOverlayEnabledChanged: (Boolean) -> Unit,
    onOverlayCompactDefaultChanged: (Boolean) -> Unit,
    onResetOverlayPosition: () -> Unit,
    onMetricVisibilityChanged: (
        showFps: Boolean?,
        showOnePercentLow: Boolean?,
        showFrameTime: Boolean?,
        showRam: Boolean?,
        showCpu: Boolean?,
        showGpu: Boolean?,
        showBatteryTemp: Boolean?,
        showThermalStatus: Boolean?,
    ) -> Unit,
    onToggleSuperBoost: (Boolean) -> Unit,
    onConfirmSuperBoostDeepWarning: () -> Unit,
    onDismissSuperBoostDeepWarning: () -> Unit,
    onSelectSuperBoostInterval: (Int) -> Unit,
    onSelectSuperBoostThreshold: (Int) -> Unit,
    onSelectSuperBoostMode: (SuperBoostModePreference) -> Unit,
    onOpenProtectedAppsPicker: () -> Unit,
    onCloseProtectedAppsPicker: () -> Unit,
    onProtectedSearchChanged: (String) -> Unit,
    onToggleProtectedPackage: (String) -> Unit,
    onOpenShizukuSetup: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onApplyAnimationScale: (Float) -> Unit,
    onResetDisplayScale: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissResetPreferences,
            title = { Text(text = stringResource(R.string.settings_reset_confirm_title)) },
            text = { Text(text = stringResource(R.string.settings_reset_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = onConfirmResetPreferences,
                    colors = ButtonDefaults.buttonColors(containerColor = ThermalRed),
                ) {
                    Text(text = stringResource(R.string.settings_reset_prefs))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissResetPreferences) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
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

    if (uiState.showProtectedAppsDialog) {
        ProtectedAppsPickerDialog(
            uiState = uiState,
            onSearchChanged = onProtectedSearchChanged,
            onTogglePackage = onToggleProtectedPackage,
            onDismiss = onCloseProtectedAppsPicker,
        )
    }

    val settings = uiState.settings
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_list"),
        contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                uiState.feedbackMessage?.let { msg ->
                    Text(text = msg, style = MaterialTheme.typography.bodySmall, color = NeonMint)
                }
                uiState.errorMessage?.let { err ->
                    Text(text = err, style = MaterialTheme.typography.bodySmall, color = ThermalRed)
                }
            }
        }

        // A. General
        item(key = "general") {
            ObsidianCard {
                SectionTitle(icon = Icons.Outlined.Tune, title = stringResource(R.string.settings_section_general))
                Text(
                    text = stringResource(R.string.settings_default_profile),
                    style = MaterialTheme.typography.labelLarge,
                )
                ProfilePresetSelector(
                    selectedProfile = settings.defaultProfile,
                    onSelectProfile = onSelectDefaultProfile,
                )
                HorizontalDivider(color = ObsidianOutlineSubtle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_app_version),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = uiState.appVersion,
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                        color = ElectricCyan,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onReplayOnboarding,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("settings_replay_onboarding"),
                    ) {
                        Text(text = stringResource(R.string.settings_replay_onboarding))
                    }
                    OutlinedButton(
                        onClick = onRequestResetPreferences,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("settings_reset_prefs"),
                    ) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(text = stringResource(R.string.settings_reset_prefs))
                    }
                }
            }
        }

        // B. Thermal and battery
        item(key = "thermal") {
            ObsidianCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionTitle(
                        icon = Icons.Outlined.Thermostat,
                        title = stringResource(R.string.settings_section_thermal),
                        tint = AmberWarning,
                    )
                    val tempText = uiState.deviceStatus.batteryTempCelsius?.let {
                        String.format(Locale.US, "%.1f°C · %s", it, uiState.deviceStatus.thermalLevel.label)
                    } ?: uiState.deviceStatus.thermalLevel.label
                    StatusPill(
                        label = tempText,
                        icon = Icons.Outlined.Thermostat,
                        accentColor = AmberWarning,
                        containerColor = AmberWarningContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_thermal_threshold, settings.thermalThresholdCelsius),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
                Slider(
                    value = settings.thermalThresholdCelsius,
                    onValueChange = { raw ->
                        val snapped = ((raw * 2f).roundToInt() / 2f).coerceIn(36.0f, 50.0f)
                        onThermalThresholdChanged(snapped)
                    },
                    valueRange = 36.0f..50.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = NeonMint,
                        activeTrackColor = NeonMint,
                    ),
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_brightness),
                    subtitle = stringResource(R.string.settings_auto_brightness_desc),
                    checked = settings.autoLowerBrightnessOnThermal,
                    onCheckedChange = onAutoBrightnessChanged,
                    testTag = "settings_auto_brightness_switch",
                )
                Text(
                    text = stringResource(R.string.settings_thermal_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // C. Performance overlay
        item(key = "overlay") {
            ObsidianCard {
                SectionTitle(icon = Icons.Outlined.Layers, title = stringResource(R.string.settings_section_overlay))
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_overlay_enabled),
                    subtitle = if (uiState.permissionConditions?.hasOverlayAccess == true) {
                        "Display over other apps granted."
                    } else {
                        "Requires Display over other apps permission."
                    },
                    checked = settings.overlayEnabled,
                    onCheckedChange = onOverlayEnabledChanged,
                    testTag = "settings_overlay_enabled_switch",
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_overlay_compact_default),
                    subtitle = "Shows a minimal FPS pill first; tap HUD to expand all metrics.",
                    checked = !settings.overlayExpandedByDefault,
                    onCheckedChange = onOverlayCompactDefaultChanged,
                    testTag = "settings_overlay_compact_switch",
                )
                OutlinedButton(
                    onClick = onResetOverlayPosition,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                ) {
                    Text(text = stringResource(R.string.settings_overlay_reset_pos))
                }
                HorizontalDivider(color = ObsidianOutlineSubtle)
                Text(
                    text = stringResource(R.string.settings_overlay_metrics_label),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricChip("FPS", settings.overlayShowFps) {
                        onMetricVisibilityChanged(it, null, null, null, null, null, null, null)
                    }
                    MetricChip("1% Low", settings.overlayShowOnePercentLow) {
                        onMetricVisibilityChanged(null, it, null, null, null, null, null, null)
                    }
                    MetricChip("Frame Time", settings.overlayShowFrameTime) {
                        onMetricVisibilityChanged(null, null, it, null, null, null, null, null)
                    }
                    MetricChip("RAM", settings.overlayShowRam) {
                        onMetricVisibilityChanged(null, null, null, it, null, null, null, null)
                    }
                    MetricChip("CPU", settings.overlayShowCpu) {
                        onMetricVisibilityChanged(null, null, null, null, it, null, null, null)
                    }
                    MetricChip("GPU", settings.overlayShowGpu) {
                        onMetricVisibilityChanged(null, null, null, null, null, it, null, null)
                    }
                    MetricChip("Temp", settings.overlayShowBatteryTemp) {
                        onMetricVisibilityChanged(null, null, null, null, null, null, it, null)
                    }
                    MetricChip("Thermal", settings.overlayShowThermalStatus) {
                        onMetricVisibilityChanged(null, null, null, null, null, null, null, it)
                    }
                }
            }
        }

        // D. Super Boost
        item(key = "super_boost") {
            ObsidianCard {
                SectionTitle(icon = Icons.Outlined.Bolt, title = stringResource(R.string.settings_section_sb))
                SettingsSwitchRow(
                    title = stringResource(R.string.super_boost_title),
                    subtitle = stringResource(
                        R.string.home_sb_description,
                        settings.superBoostAvailRamThresholdPercent,
                    ),
                    checked = settings.superBoostEnabled,
                    onCheckedChange = onToggleSuperBoost,
                    testTag = "settings_sb_switch",
                )

                Text(
                    text = stringResource(R.string.settings_sb_interval),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppSettings.SUPER_BOOST_ALLOWED_INTERVALS_SECONDS.forEach { sec ->
                        val selected = settings.superBoostIntervalSeconds == sec
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectSuperBoostInterval(sec) },
                            label = {
                                Text(
                                    text = "${sec}s",
                                    fontFamily = FontFamily.Monospace,
                                )
                            },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonMintContainer,
                                selectedLabelColor = NeonMint,
                            ),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.settings_sb_threshold, settings.superBoostAvailRamThresholdPercent),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
                Slider(
                    value = settings.superBoostAvailRamThresholdPercent.toFloat(),
                    onValueChange = { onSelectSuperBoostThreshold(it.roundToInt().coerceIn(15, 75)) },
                    valueRange = 15f..75f,
                    steps = 11,
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricCyan,
                        activeTrackColor = ElectricCyan,
                    ),
                )

                Text(
                    text = stringResource(R.string.settings_sb_mode),
                    style = MaterialTheme.typography.labelLarge,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SuperBoostModePreference.entries.forEach { mode ->
                        val selected = settings.superBoostModePreference == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectSuperBoostMode(mode) },
                            label = { Text(text = mode.label) },
                            modifier = Modifier.fillMaxWidth().testTag("settings_sb_mode_${mode.name}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyanContainer,
                                selectedLabelColor = ElectricCyan,
                            ),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.super_boost_deep_warning_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberWarning,
                )

                OutlinedButton(
                    onClick = onOpenProtectedAppsPicker,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_protected_apps_btn"),
                ) {
                    Icon(Icons.Outlined.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            R.string.settings_sb_protected_apps,
                            settings.superBoostProtectedPackages.size,
                        ),
                    )
                }

                val sb = uiState.overlayState.superBoost
                val sbSummary = buildString {
                    append("${sb.cyclesRun} cycles · ${sb.totalAppsStopped} apps stopped · last ")
                    val lastMb = sb.lastMbFreed
                    append(if (lastMb != null) "$lastMb MB" else "N/A")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.settings_sb_last_stats),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = sbSummary,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = ElectricCyan,
                    )
                }
            }
        }

        // E. Advanced Mode (Shizuku)
        item(key = "advanced") {
            val isGranted = uiState.shizukuState == ShizukuConnectionState.GRANTED
            ObsidianCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionTitle(
                        icon = Icons.Outlined.Terminal,
                        title = stringResource(R.string.settings_section_advanced),
                    )
                    StatusPill(
                        label = when (uiState.shizukuState) {
                            ShizukuConnectionState.GRANTED -> "Granted"
                            ShizukuConnectionState.PERMISSION_NEEDED -> "Grant Needed"
                            ShizukuConnectionState.NOT_RUNNING -> "Not Running"
                            ShizukuConnectionState.NOT_INSTALLED -> "Not Installed"
                        },
                        icon = if (isGranted) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                        accentColor = if (isGranted) NeonMint else AmberWarning,
                        containerColor = if (isGranted) NeonMintContainer else AmberWarningContainer,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenShizukuSetup,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("settings_shizuku_setup"),
                    ) {
                        Text(text = stringResource(R.string.home_shizuku_open_setup))
                    }
                    if (uiState.shizukuState == ShizukuConnectionState.PERMISSION_NEEDED) {
                        Button(
                            onClick = onRequestShizukuPermission,
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonMint,
                                contentColor = TextOnAccent,
                            ),
                        ) {
                            Text(text = stringResource(R.string.home_shizuku_grant))
                        }
                    }
                }

                PermissionSummaryLine("Display Over Apps", uiState.permissionConditions?.hasOverlayAccess == true)
                PermissionSummaryLine("Modify Settings", uiState.permissionConditions?.hasWriteSettingsAccess == true)
                PermissionSummaryLine("DND Policy Access", uiState.permissionConditions?.hasDndAccess == true)
                PermissionSummaryLine("Notifications", uiState.permissionConditions?.hasPostNotificationsAccess == true)

                HorizontalDivider(color = ObsidianOutlineSubtle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Outlined.DisplaySettings, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        Text(text = "Current display", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        text = uiState.deviceStatus.displayLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                        color = if (uiState.deviceStatus.isDisplayScaledOverride) AmberWarning else ElectricCyan,
                    )
                }
                if (uiState.deviceStatus.isDisplayScaledOverride) {
                    OutlinedButton(
                        onClick = onResetDisplayScale,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                    ) {
                        Text(text = stringResource(R.string.home_display_reset))
                    }
                }

                Text(
                    text = stringResource(R.string.settings_anim_scale),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0.0f to "Off (0x)", 0.5f to "0.5x", 1.0f to "1.0x").forEach { (scale, label) ->
                        val selected = settings.defaultAnimationScale == scale
                        FilterChip(
                            selected = selected,
                            onClick = { onApplyAnimationScale(scale) },
                            label = { Text(text = label, fontFamily = FontFamily.Monospace) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonMintContainer,
                                selectedLabelColor = NeonMint,
                            ),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.settings_shizuku_revert_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // F1. Practical Tips
        item(key = "tips") {
            ObsidianCard {
                SectionTitle(icon = Icons.Outlined.Lightbulb, title = stringResource(R.string.settings_section_tips))
                val tips = listOf(
                    "Lower in-game graphics & frame rate cap" to "Shadows, reflections, and high render scale bottleneck mobile GPUs much more than background RAM.",
                    "Test 0.8x display scaling with Shizuku" to "When GPU load hits ~99%, reducing resolution scale saves pixel fill rate and lowers heat.",
                    "Manage device temperature" to "Take short cooling breaks or remove thick cases if battery temperature exceeds your threshold.",
                    "Keep >15% free internal storage" to "Low flash headroom slows shader caching and OS swap/zRAM operations.",
                    "Close heavy background apps manually" to "Messaging, video, or browser tabs holding large assets can compete for memory bandwidth.",
                    "Understand RAM cleanup honestly" to "Devices with plenty of free RAM gain little from aggressive process killing; Android reloads needed services anyway.",
                )
                tips.forEach { (headline, detail) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(text = "• $headline", style = MaterialTheme.typography.labelLarge, color = NeonMint)
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // F2. Rootless Limitations
        item(key = "limitations") {
            ObsidianCard(borderColor = AmberWarning.copy(alpha = 0.45f)) {
                SectionTitle(
                    icon = Icons.Outlined.Lock,
                    title = stringResource(R.string.settings_section_limitations),
                    tint = AmberWarning,
                )
                val limits = listOf(
                    "No CPU/GPU frequency locking or voltage/thermal throttling overrides.",
                    "No killing persistent vendor daemons or foreground system services.",
                    "Without Shizuku, Android blocks apps from reading another app's SurfaceFlinger frame timestamps.",
                    "On some One UI / vendor builds, `cmd game mode` may report unsupported or be overridden by Samsung Game Optimizing Service.",
                    "Hardware GPU load/clock sysfs nodes are vendor-dependent and show Unavailable when unreadable.",
                )
                limits.forEach { line ->
                    Text(
                        text = "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProtectedAppsPickerDialog(
    uiState: SettingsUiState,
    onSearchChanged: (String) -> Unit,
    onTogglePackage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Protected Packages") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Checked apps are never trimmed or stopped by Super Boost.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = uiState.protectedAppSearchQuery,
                    onValueChange = onSearchChanged,
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    placeholder = { Text(text = stringResource(R.string.games_search_hint)) },
                    modifier = Modifier.fillMaxWidth().testTag("protected_apps_search"),
                )
                if (uiState.isLoadingProtectedApps) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = NeonMint,
                        trackColor = ObsidianElevated,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(uiState.filteredInstalledUserApps, key = { it.packageName }) { app ->
                            val isProtected = app.packageName in uiState.settings.superBoostProtectedPackages
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onTogglePackage(app.packageName) }
                                    .testTag("protected_pkg_${app.packageName}"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isProtected) NeonMint.copy(alpha = 0.55f) else ObsidianOutlineSubtle,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    AppIconThumbnail(
                                        packageName = app.packageName,
                                        contentDescription = app.label,
                                        size = 32.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Checkbox(
                                        checked = isProtected,
                                        onCheckedChange = { onTogglePackage(app.packageName) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(text = stringResource(R.string.ok))
            }
        },
    )
}

@Composable
private fun SectionTitle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    tint: androidx.compose.ui.graphics.Color = ElectricCyan,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = TextOnAccent,
                checkedTrackColor = NeonMint,
            ),
        )
    }
}

@Composable
private fun MetricChip(
    label: String,
    selected: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = { onToggle(!selected) },
        label = { Text(text = label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = NeonMintContainer,
            selectedLabelColor = NeonMint,
        ),
    )
}

@Composable
private fun PermissionSummaryLine(
    label: String,
    granted: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall)
        Text(
            text = if (granted) "Granted" else "Not granted",
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) NeonMint else AmberWarning,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun SettingsScreenPreview() {
    FrameBoostTheme {
        SettingsScreen(
            uiState = SettingsUiState(
                settings = AppSettings(superBoostEnabled = true),
                shizukuState = ShizukuConnectionState.GRANTED,
                deviceStatus = LiveDeviceStatus(
                    batteryTempCelsius = 33.4f,
                    displayWidthPx = 1080,
                    displayHeightPx = 2408,
                    displayDensityDpi = 450,
                ),
            ),
            onSelectDefaultProfile = {},
            onReplayOnboarding = {},
            onRequestResetPreferences = {},
            onDismissResetPreferences = {},
            onConfirmResetPreferences = {},
            onThermalThresholdChanged = {},
            onAutoBrightnessChanged = {},
            onOverlayEnabledChanged = {},
            onOverlayCompactDefaultChanged = {},
            onResetOverlayPosition = {},
            onMetricVisibilityChanged = { _, _, _, _, _, _, _, _ -> },
            onToggleSuperBoost = {},
            onConfirmSuperBoostDeepWarning = {},
            onDismissSuperBoostDeepWarning = {},
            onSelectSuperBoostInterval = {},
            onSelectSuperBoostThreshold = {},
            onSelectSuperBoostMode = {},
            onOpenProtectedAppsPicker = {},
            onCloseProtectedAppsPicker = {},
            onProtectedSearchChanged = {},
            onToggleProtectedPackage = {},
            onOpenShizukuSetup = {},
            onRequestShizukuPermission = {},
            onApplyAnimationScale = {},
            onResetDisplayScale = {},
        )
    }
}
