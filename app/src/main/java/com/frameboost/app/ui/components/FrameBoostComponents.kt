package com.frameboost.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frameboost.app.R
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.shizuku.PendingDisplayConfirm
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.ElectricCyanContainer
import com.frameboost.app.ui.theme.ObsidianElevated
import com.frameboost.app.ui.theme.ObsidianOutline
import com.frameboost.app.ui.theme.ObsidianOutlineSubtle
import com.frameboost.app.ui.theme.ObsidianSurface

/**
 * Standard dark obsidian rounded container used across FrameBoost screens.
 */
@Composable
fun ObsidianCard(
    modifier: Modifier = Modifier,
    borderColor: Color = ObsidianOutlineSubtle,
    containerColor: Color = ObsidianSurface,
    contentPadding: Dp = 16.dp,
    verticalSpacing: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
    }
}

/**
 * Equal-width 3-tile preset selector for Battery Saver / Balanced / Max Performance.
 */
@Composable
fun ProfilePresetSelector(
    selectedProfile: PerformanceProfile,
    onSelectProfile: (PerformanceProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PerformanceProfile.entries.forEach { preset ->
            val isSelected = selectedProfile == preset
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 48.dp)
                    .semantics { selected = isSelected }
                    .clickable(role = Role.RadioButton) {
                        onSelectProfile(preset)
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
                        text = preset.displayName,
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
}

/**
 * Shared 15-second confirmation + auto-revert dialog for Shizuku display resolution changes.
 */
@Composable
fun SharedDisplayScaleConfirmDialog(
    confirm: PendingDisplayConfirm,
    onConfirm: () -> Unit,
    onRevert: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onRevert,
        title = { Text(text = stringResource(R.string.display_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.display_confirm_detail,
                        confirm.target.width,
                        confirm.target.height,
                        confirm.target.density,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.display_confirm_countdown, confirm.secondsRemaining),
                    style = MaterialTheme.typography.labelLarge,
                    color = AmberWarning,
                )
                Text(
                    text = stringResource(R.string.display_confirm_adb),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(text = stringResource(R.string.display_confirm_keep, confirm.secondsRemaining))
            }
        },
        dismissButton = {
            TextButton(onClick = onRevert) {
                Text(text = stringResource(R.string.display_confirm_revert))
            }
        },
    )
}

/**
 * Accessible status pill pairing an icon and explicit text label so status is never
 * communicated by color alone.
 */
@Composable
fun StatusPill(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    contentDescription: String = label,
) {
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(50),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = accentColor,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accentColor,
            )
        }
    }
}
