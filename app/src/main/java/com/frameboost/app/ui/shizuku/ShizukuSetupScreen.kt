package com.frameboost.app.ui.shizuku

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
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
import com.frameboost.app.ui.theme.OnAmberWarningContainer
import com.frameboost.app.ui.theme.OnElectricCyanContainer
import com.frameboost.app.ui.theme.OnNeonMintContainer
import com.frameboost.app.ui.theme.OnThermalRedContainer
import com.frameboost.app.ui.theme.ThermalRed
import com.frameboost.app.ui.theme.ThermalRedContainer

private const val ADB_DISPLAY_RECOVERY_COMMAND =
    "adb shell wm size reset && adb shell wm density reset"

/**
 * Reusable Material 3 dark gaming setup guide for connecting Shizuku via Wireless Debugging
 * on Android 11+, handling post-reboot recovery, and providing an ADB display reset fallback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShizukuSetupScreen(
    connectionState: ShizukuConnectionState,
    onRequestPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRefreshStatus: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val statusPresentation = remember(connectionState) {
        statusPresentationFor(connectionState)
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
                    Column {
                        Text(
                            text = "Shizuku Setup Guide",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "Wireless Debugging (Android 11+)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
            ShizukuStatusCard(
                connectionState = connectionState,
                presentation = statusPresentation,
                onRequestPermission = onRequestPermission,
                onOpenShizukuApp = onOpenShizukuApp,
                onRefreshStatus = onRefreshStatus,
            )

            SetupGuideCard()

            RebootBehaviorCard()

            AdbDisplayRecoveryCard()

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ShizukuStatusCard(
    connectionState: ShizukuConnectionState,
    presentation: ShizukuStatusPresentation,
    onRequestPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRefreshStatus: () -> Unit,
) {
    GuideSectionCard(title = "Connection Status") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Shizuku Bridge",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ShizukuStatusBadge(presentation = presentation)
        }

        Text(
            text = presentation.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(2.dp))

        Button(
            onClick = onRequestPermission,
            enabled = connectionState == ShizukuConnectionState.PERMISSION_NEEDED,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Text(text = "Request Shizuku Permission")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onOpenShizukuApp,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = ElectricCyan,
                ),
            ) {
                Text(text = "Open Shizuku App")
            }

            OutlinedButton(
                onClick = onRefreshStatus,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Refresh Status")
            }
        }
    }
}

@Composable
private fun ShizukuStatusBadge(presentation: ShizukuStatusPresentation) {
    Surface(
        shape = RoundedCornerShape(50),
        color = presentation.containerColor,
        border = BorderStroke(1.dp, presentation.accentColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(presentation.accentColor),
            )
            Text(
                text = presentation.badgeLabel,
                style = MaterialTheme.typography.labelMedium,
                color = presentation.onContainerColor,
            )
        }
    }
}

@Composable
private fun SetupGuideCard() {
    GuideSectionCard(title = "Wireless Debugging Setup (Android 11+)") {
        Text(
            text = "Shizuku enables non-root SurfaceFlinger FPS sampling, reversible display scaling, and animation scale control without connecting a PC after pairing.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SetupStepItem(
            stepNumber = 1,
            title = "Install Shizuku",
            description = "Install the official Shizuku app from Google Play Store or GitHub Releases (moe.shizuku.privileged.api).",
        )
        SetupStepItem(
            stepNumber = 2,
            title = "Enable Developer Options",
            description = "Open system settings and unlock Developer options using this path:",
            commandHint = "Settings -> About phone -> Software information -> tap Build number 7 times",
        )
        SetupStepItem(
            stepNumber = 3,
            title = "Enable Wireless Debugging",
            description = "Connect to Wi-Fi, then turn on Wireless debugging inside Developer options:",
            commandHint = "Developer options -> Wireless debugging -> ON",
        )
        SetupStepItem(
            stepNumber = 4,
            title = "Pair Shizuku",
            description = "Pair Shizuku with Android's Wireless debugging service on the device:",
            commandHint = "Open Shizuku -> Start via Wireless debugging -> Pairing -> enter 6-digit pairing code in notification",
        )
        SetupStepItem(
            stepNumber = 5,
            title = "Start Shizuku & Grant Permission",
            description = "Tap Start in Shizuku, return to FPS +, tap \"Refresh Status\", and tap \"Request Shizuku Permission\" to grant permission to FPS +.",
        )
    }
}

@Composable
private fun SetupStepItem(
    stepNumber: Int,
    title: String,
    description: String,
    commandHint: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            modifier = Modifier.size(26.dp),
            shape = CircleShape,
            color = ElectricCyanContainer,
            border = BorderStroke(1.dp, ElectricCyan),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stepNumber.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = OnElectricCyanContainer,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (commandHint != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianElevated,
                    border = BorderStroke(1.dp, ObsidianOutlineSubtle),
                ) {
                    Text(
                        text = commandHint,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = OnElectricCyanContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun RebootBehaviorCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.RestartAlt,
                    contentDescription = null,
                    tint = AmberWarning,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "After a Device Reboot",
                    style = MaterialTheme.typography.titleMedium,
                    color = AmberWarning,
                )
            }
            HorizontalDivider(color = ObsidianOutlineSubtle)
            Text(
                text = "Android automatically turns off Wireless Debugging every time the device reboots, so Shizuku stops running after a restart.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "To restart it without a PC: open Shizuku and tap Start via Wireless debugging (re-toggle Developer options -> Wireless debugging off and back on if needed), then return here and tap \"Refresh Status\".",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AdbDisplayRecoveryCard() {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    GuideSectionCard(
        title = "Manual Display Recovery (ADB Fallback)",
        leadingIcon = {
            Icon(
                imageVector = Icons.Outlined.Terminal,
                contentDescription = null,
                tint = ElectricCyan,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            text = "If a resolution or density override ever remains active after Shizuku stops or disconnects, connect your device to a computer with USB debugging enabled and run:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = ObsidianElevated,
            border = BorderStroke(1.dp, ObsidianOutline),
        ) {
            SelectionContainer {
                Text(
                    text = ADB_DISPLAY_RECOVERY_COMMAND,
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = NeonMint,
                )
            }
        }

        OutlinedButton(
            onClick = {
                clipboardManager.setText(AnnotatedString(ADB_DISPLAY_RECOVERY_COMMAND))
                copied = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (copied) NeonMint else ElectricCyan,
            ),
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = if (copied) "ADB Command Copied" else "Copy ADB Recovery Command")
        }
    }
}

@Composable
private fun GuideSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricCyan,
                )
            }
            HorizontalDivider(color = ObsidianOutlineSubtle)
            content()
        }
    }
}

@Immutable
private data class ShizukuStatusPresentation(
    val badgeLabel: String,
    val summary: String,
    val accentColor: Color,
    val containerColor: Color,
    val onContainerColor: Color,
)

private fun statusPresentationFor(state: ShizukuConnectionState): ShizukuStatusPresentation =
    when (state) {
        ShizukuConnectionState.NOT_INSTALLED -> ShizukuStatusPresentation(
            badgeLabel = "Not Installed",
            summary = "Shizuku is not installed on this device. Install it from Google Play or GitHub Releases, then follow the Wireless Debugging steps below.",
            accentColor = ThermalRed,
            containerColor = ThermalRedContainer,
            onContainerColor = OnThermalRedContainer,
        )

        ShizukuConnectionState.NOT_RUNNING -> ShizukuStatusPresentation(
            badgeLabel = "Not Running",
            summary = "Shizuku is installed, but its background service is stopped. Open the Shizuku app and start it via Wireless Debugging, then tap \"Refresh Status\".",
            accentColor = AmberWarning,
            containerColor = AmberWarningContainer,
            onContainerColor = OnAmberWarningContainer,
        )

        ShizukuConnectionState.PERMISSION_NEEDED -> ShizukuStatusPresentation(
            badgeLabel = "Permission Needed",
            summary = "Shizuku is running and ready. Tap \"Request Shizuku Permission\" to authorize FPS +.",
            accentColor = ElectricCyan,
            containerColor = ElectricCyanContainer,
            onContainerColor = OnElectricCyanContainer,
        )

        ShizukuConnectionState.GRANTED -> ShizukuStatusPresentation(
            badgeLabel = "Granted",
            summary = "Shizuku is active and authorized. Real frame-rate sampling and reversible shell commands are available.",
            accentColor = NeonMint,
            containerColor = NeonMintContainer,
            onContainerColor = OnNeonMintContainer,
        )
    }

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun ShizukuSetupScreenPreviewPermissionNeeded() {
    FrameBoostTheme {
        ShizukuSetupScreen(
            connectionState = ShizukuConnectionState.PERMISSION_NEEDED,
            onRequestPermission = {},
            onOpenShizukuApp = {},
            onRefreshStatus = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0E14)
@Composable
private fun ShizukuSetupScreenPreviewNotRunning() {
    FrameBoostTheme {
        ShizukuSetupScreen(
            connectionState = ShizukuConnectionState.NOT_RUNNING,
            onRequestPermission = {},
            onOpenShizukuApp = {},
            onRefreshStatus = {},
            onBack = {},
        )
    }
}
