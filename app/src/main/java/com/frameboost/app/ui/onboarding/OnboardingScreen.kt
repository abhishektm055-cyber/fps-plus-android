package com.frameboost.app.ui.onboarding

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DisplaySettings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameboost.app.R
import com.frameboost.app.domain.model.PreLaunchConditions
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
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
import com.frameboost.app.ui.theme.ObsidianSurface
import com.frameboost.app.ui.theme.TextOnAccent
import com.frameboost.app.ui.theme.ThermalRed
import com.frameboost.app.util.PermissionIntentFactory

/**
 * Stateful first-run Onboarding route backed by [OnboardingViewModel].
 */
@Composable
fun OnboardingRoute(
    onOpenShizukuSetup: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionsAndShizuku()
    }

    OnboardingScreen(
        uiState = uiState,
        onNextStep = viewModel::nextStep,
        onPreviousStep = viewModel::previousStep,
        onSkip = viewModel::skipOnboarding,
        onFinish = viewModel::finishOnboarding,
        onOpenPermissionSettings = { permission ->
            val intent = PermissionIntentFactory().intentForPermission(
                permission = permission,
                packageName = context.packageName,
            )
            PermissionIntentFactory().openSafely(context, intent)
        },
        onOpenShizukuSetup = onOpenShizukuSetup,
        onSearchQueryChanged = viewModel::onAppSearchQueryChanged,
        onTogglePackage = viewModel::togglePackageSelection,
        modifier = modifier,
    )
}

/**
 * Stateless 4-step Onboarding screen:
 * 1. Honest Overview
 * 2. Optional Permissions (one by one)
 * 3. Shizuku Advanced Mode
 * 4. Pick Games
 */
@Composable
fun OnboardingScreen(
    uiState: OnboardingUiState,
    onNextStep: () -> Unit,
    onPreviousStep: () -> Unit,
    onSkip: () -> Unit,
    onFinish: () -> Unit,
    onOpenPermissionSettings: (RequiredPermission) -> Unit,
    onOpenShizukuSetup: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onTogglePackage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = ObsidianSurface) {
                Column {
                    HorizontalDivider(color = ObsidianOutlineSubtle)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (uiState.currentStep > 0) {
                            OutlinedButton(
                                onClick = onPreviousStep,
                                enabled = !uiState.isCompleting,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_back"),
                            ) {
                                Text(text = stringResource(R.string.onboarding_back))
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        if (uiState.currentStep < ONBOARDING_TOTAL_STEPS - 1) {
                            TextButton(
                                onClick = onSkip,
                                enabled = !uiState.isCompleting,
                                modifier = Modifier.testTag("onboarding_skip"),
                            ) {
                                Text(text = stringResource(R.string.onboarding_skip))
                            }
                            Button(
                                onClick = onNextStep,
                                enabled = !uiState.isCompleting,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_next"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeonMint,
                                    contentColor = TextOnAccent,
                                ),
                            ) {
                                Text(
                                    text = if (uiState.currentStep == 2) {
                                        stringResource(R.string.onboarding_skip_for_now)
                                    } else {
                                        stringResource(R.string.onboarding_next)
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else {
                            Button(
                                onClick = onFinish,
                                enabled = !uiState.isCompleting,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("onboarding_finish"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeonMint,
                                    contentColor = TextOnAccent,
                                ),
                            ) {
                                Text(
                                    text = stringResource(R.string.onboarding_finish),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                StatusPill(
                    label = stringResource(
                        R.string.onboarding_step_counter,
                        uiState.currentStep + 1,
                        ONBOARDING_TOTAL_STEPS,
                    ),
                    icon = Icons.Outlined.Bolt,
                    accentColor = ElectricCyan,
                    containerColor = ElectricCyanContainer,
                )
            }
            LinearProgressIndicator(
                progress = { (uiState.currentStep + 1).toFloat() / ONBOARDING_TOTAL_STEPS.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = NeonMint,
                trackColor = ObsidianElevated,
            )
            uiState.errorMessage?.let { err ->
                Text(text = err, style = MaterialTheme.typography.bodyMedium, color = ThermalRed)
            }

            when (uiState.currentStep) {
                0 -> OnboardingIntroStep(modifier = Modifier.weight(1f))
                1 -> OnboardingPermissionsStep(
                    uiState = uiState,
                    onOpenPermissionSettings = onOpenPermissionSettings,
                    modifier = Modifier.weight(1f),
                )
                2 -> OnboardingShizukuStep(
                    shizukuState = uiState.shizukuState,
                    onOpenShizukuSetup = onOpenShizukuSetup,
                    modifier = Modifier.weight(1f),
                )
                else -> OnboardingSelectGamesStep(
                    uiState = uiState,
                    onSearchQueryChanged = onSearchQueryChanged,
                    onTogglePackage = onTogglePackage,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun OnboardingIntroStep(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 12.dp),
    ) {
        item {
            ObsidianCard(borderColor = NeonMint.copy(alpha = 0.45f)) {
                Text(
                    text = stringResource(R.string.onboarding_intro_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = NeonMint,
                )
                Text(
                    text = stringResource(R.string.onboarding_intro_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        item {
            FeatureCapabilityRow(
                icon = Icons.Outlined.Tune,
                title = "Performance Configuration",
                description = "Apply reversible per-game brightness, DND, and process-trim presets before launching.",
            )
        }
        item {
            FeatureCapabilityRow(
                icon = Icons.Outlined.Memory,
                title = "Background App Management",
                description = "Request standard background process trims before play and report actual MB freed.",
            )
        }
        item {
            FeatureCapabilityRow(
                icon = Icons.Outlined.Layers,
                title = "Live Performance & Thermal Monitoring",
                description = "Inspect FPS (with Shizuku), 1% lows, CPU clocks, GPU load where exposed, RAM, and temperature.",
            )
        }
        item {
            FeatureCapabilityRow(
                icon = Icons.Outlined.DisplaySettings,
                title = "Advanced Display Controls (Optional)",
                description = "With Shizuku, scale render resolution to 0.8x with a 15-second auto-revert safety guard.",
            )
        }
        item {
            ObsidianCard(borderColor = AmberWarning.copy(alpha = 0.55f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = AmberWarning)
                    Text(
                        text = "Honest Expectations",
                        style = MaterialTheme.typography.titleMedium,
                        color = AmberWarning,
                    )
                }
                Text(
                    text = "FPS + never fakes telemetry or overclocks hardware. Lowering resolution or in-game graphics typically impacts GPU-limited games far more than RAM trimming.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FeatureCapabilityRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    ObsidianCard(contentPadding = 14.dp, verticalSpacing = 6.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = title, tint = ElectricCyan, modifier = Modifier.size(20.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium)
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class PermissionGuideItem(
    val permission: RequiredPermission,
    val title: String,
    val enables: String,
    val withoutIt: String,
)

@Composable
private fun OnboardingPermissionsStep(
    uiState: OnboardingUiState,
    onOpenPermissionSettings: (RequiredPermission) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        PermissionGuideItem(
            permission = RequiredPermission.OVERLAY_SYSTEM_ALERT_WINDOW,
            title = stringResource(R.string.permission_overlay_title),
            enables = "Shows the floating FPS, 1% low, CPU, GPU, and thermal HUD above games and records session reports.",
            withoutIt = "You can still pre-optimize and launch games, but the in-game floating HUD will not appear.",
        ),
        PermissionGuideItem(
            permission = RequiredPermission.WRITE_SETTINGS_BRIGHTNESS,
            title = stringResource(R.string.permission_write_settings_title),
            enables = "Applies per-game brightness caps and thermal auto-dimming, restoring your original brightness afterwards.",
            withoutIt = "FPS + leaves system brightness untouched.",
        ),
        PermissionGuideItem(
            permission = RequiredPermission.NOTIFICATION_POLICY_DND,
            title = stringResource(R.string.permission_dnd_title),
            enables = "Enables Do Not Disturb during active sessions and restores your prior DND filter when finished.",
            withoutIt = "Notifications continue arriving normally during gameplay.",
        ),
        PermissionGuideItem(
            permission = RequiredPermission.POST_NOTIFICATIONS,
            title = stringResource(R.string.permission_notifications_title),
            enables = "Displays the required Android 13+ foreground service notification with a quick Stop Overlay action.",
            withoutIt = "Android hides the persistent overlay notification; overlay start still notifies internally.",
        ),
    )

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 12.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.onboarding_perms_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.onboarding_perms_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(items, key = { it.permission.name }) { item ->
            val granted = uiState.isPermissionGranted(item.permission)
            ObsidianCard(
                borderColor = if (granted) NeonMint.copy(alpha = 0.5f) else ObsidianOutlineSubtle,
                contentPadding = 14.dp,
                verticalSpacing = 8.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        label = stringResource(
                            if (granted) R.string.onboarding_perm_granted else R.string.onboarding_perm_not_granted,
                        ),
                        icon = if (granted) Icons.Outlined.CheckCircle else Icons.Outlined.NotificationsOff,
                        accentColor = if (granted) NeonMint else AmberWarning,
                        containerColor = if (granted) NeonMintContainer else AmberWarningContainer,
                    )
                }
                Text(
                    text = "Enables: ${item.enables}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Without it: ${item.withoutIt}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!granted) {
                    OutlinedButton(
                        onClick = { onOpenPermissionSettings(item.permission) },
                        modifier = Modifier.heightIn(min = 44.dp).testTag("perm_btn_${item.permission.name}"),
                    ) {
                        Text(text = stringResource(R.string.permission_action_open_settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingShizukuStep(
    shizukuState: ShizukuConnectionState,
    onOpenShizukuSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isGranted = shizukuState == ShizukuConnectionState.GRANTED
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 12.dp),
    ) {
        item {
            ObsidianCard(borderColor = ElectricCyan.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Terminal, contentDescription = null, tint = ElectricCyan)
                        Text(
                            text = stringResource(R.string.onboarding_shizuku_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    StatusPill(
                        label = when (shizukuState) {
                            ShizukuConnectionState.GRANTED -> "Granted"
                            ShizukuConnectionState.PERMISSION_NEEDED -> "Grant Needed"
                            ShizukuConnectionState.NOT_RUNNING -> "Not Running"
                            ShizukuConnectionState.NOT_INSTALLED -> "Optional"
                        },
                        icon = if (isGranted) Icons.Outlined.CheckCircle else Icons.Outlined.Info,
                        accentColor = if (isGranted) NeonMint else AmberWarning,
                        containerColor = if (isGranted) NeonMintContainer else AmberWarningContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.onboarding_shizuku_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        item {
            ObsidianCard(contentPadding = 14.dp, verticalSpacing = 8.dp) {
                Text(
                    text = "Wireless Debugging & Reboot Behavior",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "• On Android 11+, Shizuku pairs via Developer Options -> Wireless Debugging with no PC required.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "• Whenever you reboot your phone, Android stops the Shizuku background service so you simply tap Start in the Shizuku app again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onOpenShizukuSetup,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = TextOnAccent,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_shizuku_setup_btn),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingSelectGamesStep(
    uiState: OnboardingUiState,
    onSearchQueryChanged: (String) -> Unit,
    onTogglePackage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.onboarding_games_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = stringResource(R.string.onboarding_games_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = uiState.appSearchQuery,
            onValueChange = onSearchQueryChanged,
            modifier = Modifier.fillMaxWidth().testTag("onboarding_games_search"),
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text(text = stringResource(R.string.games_search_hint)) },
            shape = RoundedCornerShape(14.dp),
        )
        if (uiState.isLoadingApps) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = NeonMint,
                trackColor = ObsidianElevated,
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            items(uiState.filteredApps, key = { it.packageName }) { app ->
                val checked = app.packageName in uiState.selectedPackages
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTogglePackage(app.packageName) }
                        .testTag("onboarding_app_${app.packageName}"),
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(
                        1.dp,
                        if (checked) NeonMint.copy(alpha = 0.6f) else ObsidianOutlineSubtle,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AppIconThumbnail(
                            packageName = app.packageName,
                            contentDescription = app.displayName,
                            size = 38.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = app.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (app.packageName in uiState.detectedGamePackages) {
                                    StatusPill(
                                        label = "Game",
                                        icon = Icons.Outlined.SportsEsports,
                                        accentColor = NeonMint,
                                        containerColor = NeonMintContainer,
                                    )
                                }
                            }
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onTogglePackage(app.packageName) },
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun OnboardingStepIntroPreview() {
    FrameBoostTheme {
        OnboardingScreen(
            uiState = OnboardingUiState(
                currentStep = 0,
                availableApps = listOf(DetectedGameApp("com.supercell.clashroyale", "Clash Royale")),
            ),
            onNextStep = {},
            onPreviousStep = {},
            onSkip = {},
            onFinish = {},
            onOpenPermissionSettings = {},
            onOpenShizukuSetup = {},
            onSearchQueryChanged = {},
            onTogglePackage = {},
        )
    }
}
