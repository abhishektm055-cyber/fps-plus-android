package com.frameboost.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val FrameBoostDarkColorScheme = darkColorScheme(
    primary = NeonMint,
    onPrimary = TextOnAccent,
    primaryContainer = NeonMintContainer,
    onPrimaryContainer = OnNeonMintContainer,
    secondary = ElectricCyan,
    onSecondary = TextOnAccent,
    secondaryContainer = ElectricCyanContainer,
    onSecondaryContainer = OnElectricCyanContainer,
    tertiary = AmberWarning,
    onTertiary = TextOnAccent,
    tertiaryContainer = AmberWarningContainer,
    onTertiaryContainer = OnAmberWarningContainer,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = TextSecondary,
    surfaceDim = ObsidianVoid,
    surfaceBright = ObsidianElevated,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = ObsidianElevated,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = ThermalRed,
    onError = TextOnAccent,
    errorContainer = ThermalRedContainer,
    onErrorContainer = OnThermalRedContainer,
    inverseSurface = TextPrimary,
    inverseOnSurface = ObsidianVoid,
    inversePrimary = NeonMintContainer,
    surfaceTint = NeonMint,
    scrim = ObsidianVoid,
)

/**
 * Dark gaming Material 3 theme for FrameBoost built on high-contrast obsidian
 * surfaces and neon mint/cyan accents.
 */
@Composable
fun FrameBoostTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = FrameBoostDarkColorScheme,
        typography = FrameBoostTypography,
        content = content,
    )
}
