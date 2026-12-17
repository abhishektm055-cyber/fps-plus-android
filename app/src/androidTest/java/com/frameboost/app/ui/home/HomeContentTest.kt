package com.frameboost.app.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.ThermalLevel
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.telemetry.LiveDeviceStatus
import com.frameboost.app.ui.theme.FrameBoostTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeContentTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun homeContent_displaysPrimaryActionsAndFiresLaunchAndSuperBoostCallbacks() {
        var launched = false
        var superBoostToggled = false

        composeTestRule.setContent {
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
                        ),
                        selectedGame = GameProfile(
                            packageName = "com.supercell.clashroyale",
                            displayName = "Clash Royale",
                            profile = PerformanceProfile.BALANCED,
                        ),
                        deviceStatus = LiveDeviceStatus(
                            availableRamMb = 2800,
                            totalRamMb = 7462,
                            batteryPercent = 80,
                            batteryTempCelsius = 32.0f,
                            thermalLevel = ThermalLevel.LIGHT,
                            displayWidthPx = 1080,
                            displayHeightPx = 2408,
                            displayDensityDpi = 450,
                        ),
                        shizukuState = ShizukuConnectionState.GRANTED,
                        appSettings = AppSettings(superBoostEnabled = false),
                    ),
                    onSelectGame = {},
                    onSelectProfilePreset = {},
                    onOptimizeAndLaunch = { launched = true },
                    onEndSession = {},
                    onToggleSuperBoost = { superBoostToggled = true },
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

        composeTestRule.onNodeWithTag("optimize_launch_button").assertIsDisplayed().performClick()
        assertTrue(launched)

        composeTestRule.onNodeWithTag("home_super_boost_switch").assertIsDisplayed().performClick()
        assertTrue(superBoostToggled)
    }

    @Test
    fun homeContent_emptyGamesShowsHonestEmptyState() {
        composeTestRule.setContent {
            FrameBoostTheme {
                HomeContent(
                    uiState = HomeUiState(
                        isLoading = false,
                        games = emptyList(),
                        selectedGame = null,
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

        composeTestRule.onNodeWithText("No games selected").assertIsDisplayed()
    }
}
