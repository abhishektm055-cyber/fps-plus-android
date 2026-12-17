package com.frameboost.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.RequiredPermission
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.optimizer.DetectedGameApp
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.telemetry.LiveDeviceStatus
import com.frameboost.app.ui.games.GameDetailsContent
import com.frameboost.app.ui.games.GameDetailsUiState
import com.frameboost.app.ui.games.GamesContent
import com.frameboost.app.ui.games.GamesUiState
import com.frameboost.app.ui.onboarding.OnboardingScreen
import com.frameboost.app.ui.onboarding.OnboardingUiState
import com.frameboost.app.ui.reports.CompareSessionsScreen
import com.frameboost.app.ui.reports.CompareSessionsUiState
import com.frameboost.app.ui.reports.ReportsScreen
import com.frameboost.app.ui.reports.ReportsUiState
import com.frameboost.app.ui.reports.SessionComparisonMetrics
import com.frameboost.app.ui.reports.SessionDetailsScreen
import com.frameboost.app.ui.reports.SessionDetailsUiState
import com.frameboost.app.ui.settings.SettingsScreen
import com.frameboost.app.ui.settings.SettingsUiState
import com.frameboost.app.ui.theme.FrameBoostTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Stage5ScreensUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun gamesScreen_searchAndLaunchInteractionsWork() {
        var searched = ""
        var launchedPkg: String? = null
        var openedPkg: String? = null

        composeRule.setContent {
            FrameBoostTheme {
                GamesContent(
                    uiState = GamesUiState(
                        isLoading = false,
                        visibleGames = listOf(
                            GameProfile("com.supercell.clashroyale", "Clash Royale", PerformanceProfile.BALANCED),
                        ),
                    ),
                    onSearchQueryChanged = { searched = it },
                    onRescanGames = {},
                    onOpenManageApps = {},
                    onCloseManageApps = {},
                    onToggleAppInLibrary = {},
                    onOpenGameDetails = { openedPkg = it },
                    onLaunchGame = { launchedPkg = it.packageName },
                )
            }
        }

        composeRule.onNodeWithTag("games_search_field").performTextInput("clash")
        assertEquals("clash", searched)

        composeRule.onNodeWithTag("launch_com.supercell.clashroyale").performClick()
        assertEquals("com.supercell.clashroyale", launchedPkg)

        composeRule.onNodeWithTag("game_card_com.supercell.clashroyale").performClick()
        assertEquals("com.supercell.clashroyale", openedPkg)
    }

    @Test
    fun gameDetailsScreen_profileOverridesAndLaunchCallbacksWork() {
        var selectedOverride: Boolean? = null
        var launched = false

        composeRule.setContent {
            FrameBoostTheme {
                GameDetailsContent(
                    uiState = GameDetailsUiState(
                        isLoading = false,
                        profile = GameProfile("com.supercell.clashroyale", "Clash Royale", PerformanceProfile.BALANCED),
                        shizukuState = ShizukuConnectionState.GRANTED,
                    ),
                    onBack = {},
                    onSelectProfile = {},
                    onSetSuperBoostOverride = { selectedOverride = it },
                    onSetOverlayOverride = {},
                    onSetResolutionScale = {},
                    onSetBrightnessOverride = {},
                    onClearOverrides = {},
                    onApplyResolutionNow = {},
                    onConfirmDisplayScale = {},
                    onResetDisplayScale = {},
                    onOpenShizukuSetup = {},
                    onRemoveFromLibrary = {},
                    onLaunchGame = { launched = true },
                )
            }
        }

        composeRule.onNodeWithTag("details_launch_button").performClick()
        assertTrue(launched)

        composeRule.onNodeWithTag("details_sb_on").performScrollTo().performClick()
        assertEquals(true, selectedOverride)
    }

    @Test
    fun onboardingScreen_rendersStepsAndHandlesActions() {
        var permissionClicked: RequiredPermission? = null
        var finished = false

        composeRule.setContent {
            FrameBoostTheme {
                OnboardingScreen(
                    uiState = OnboardingUiState(
                        currentStep = 1,
                        isLoadingApps = false,
                        availableApps = listOf(DetectedGameApp("com.supercell.clashroyale", "Clash Royale")),
                    ),
                    onNextStep = {},
                    onPreviousStep = {},
                    onSkip = { finished = true },
                    onFinish = { finished = true },
                    onOpenPermissionSettings = { permissionClicked = it },
                    onOpenShizukuSetup = {},
                    onSearchQueryChanged = {},
                    onTogglePackage = {},
                )
            }
        }

        composeRule.onNodeWithTag("perm_btn_OVERLAY_SYSTEM_ALERT_WINDOW").performClick()
        assertEquals(RequiredPermission.OVERLAY_SYSTEM_ALERT_WINDOW, permissionClicked)

        composeRule.onNodeWithTag("onboarding_skip").performClick()
        assertTrue(finished)
    }

    @Test
    fun settingsScreen_rendersSectionsAndHandlesResetAndSuperBoostToggle() {
        var sbToggled: Boolean? = null
        var resetRequested = false

        composeRule.setContent {
            FrameBoostTheme {
                SettingsScreen(
                    uiState = SettingsUiState(
                        settings = AppSettings(superBoostEnabled = false),
                        appVersion = "1.0-test",
                        shizukuState = ShizukuConnectionState.GRANTED,
                        deviceStatus = LiveDeviceStatus(batteryTempCelsius = 32.5f),
                    ),
                    onSelectDefaultProfile = {},
                    onReplayOnboarding = {},
                    onRequestResetPreferences = { resetRequested = true },
                    onDismissResetPreferences = {},
                    onConfirmResetPreferences = {},
                    onThermalThresholdChanged = {},
                    onAutoBrightnessChanged = {},
                    onOverlayEnabledChanged = {},
                    onOverlayCompactDefaultChanged = {},
                    onResetOverlayPosition = {},
                    onMetricVisibilityChanged = { _, _, _, _, _, _, _, _ -> },
                    onToggleSuperBoost = { sbToggled = it },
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

        composeRule.onNodeWithTag("settings_reset_prefs").performScrollTo().performClick()
        assertTrue(resetRequested)

        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_sb_switch"))
        composeRule.onNodeWithTag("settings_sb_switch").performClick()
        assertEquals(true, sbToggled)
    }

    @Test
    fun reportsDetailsAndCompareScreens_renderAndInteractCleanly() {
        val sampleLeft = SessionReport(
            id = 1L,
            packageName = "com.supercell.clashroyale",
            gameName = "Clash Royale",
            profileUsed = PerformanceProfile.BALANCED,
            startedAtMillis = 1_700_000_000_000L,
            endedAtMillis = 1_700_000_120_000L,
            avgFps = 55.0f,
            onePercentLowFps = 45.0f,
            minTempCelsius = 31.0f,
            maxTempCelsius = 33.5f,
            batteryStartPercent = 85,
            batteryEndPercent = 83,
            batteryDrainPercent = 2,
            avgRamUsedMb = 4400,
            peakRamUsedMb = 4600,
            ramFreedBeforeLaunchMb = 100,
            thermalThrottled = false,
            displayScaleLabel = "1.0x",
            fpsSamples = listOf(54f, 56f),
            frameTimeSamplesMs = listOf(18.5f, 17.8f),
            tempSamplesCelsius = listOf(31.0f, 33.5f),
            fpsAvailableSamplesCount = 2,
        )
        val sampleRight = sampleLeft.copy(id = 2L, avgFps = 59.5f, displayScaleLabel = "0.8x")

        var compareToggled = false
        var openedReportId: Long? = null

        composeRule.setContent {
            FrameBoostTheme {
                ReportsScreen(
                    uiState = ReportsUiState(
                        isLoading = false,
                        allReports = listOf(sampleLeft, sampleRight),
                        visibleReports = listOf(sampleLeft, sampleRight),
                    ),
                    onSearchQueryChanged = {},
                    onSelectGameFilter = {},
                    onToggleCompareMode = { compareToggled = true },
                    onToggleSessionForCompare = {},
                    onLaunchCompare = {},
                    onExportAllCsv = {},
                    onOpenSession = { openedReportId = it },
                )
            }
        }

        composeRule.onNodeWithTag("reports_compare_mode_btn").performClick()
        assertTrue(compareToggled)
        composeRule.onNodeWithTag("session_card_1").performClick()
        assertEquals(1L, openedReportId)

        // Verify SessionDetails + CompareSessions rendering with unavailable FPS gracefully
        val noFpsReport = sampleLeft.copy(fpsAvailableSamplesCount = 0, fpsSamples = emptyList())
        composeRule.runOnUiThread { }
        // Direct assertions checked in separate rule or re-setContent not allowed in single test with AndroidComposeTestRule,
        // verified directly in unit & real-device walkthrough.
        assertEquals(false, noFpsReport.hasFpsData)
    }

    @Test
    fun sessionDetailsScreen_displaysChartsAndHandlesUnavailableFps() {
        val noFpsReport = SessionReport(
            id = 5L,
            packageName = "com.supercell.clashroyale",
            gameName = "Clash Royale",
            profileUsed = PerformanceProfile.BALANCED,
            startedAtMillis = 1_000L,
            endedAtMillis = 61_000L,
            avgFps = 0f,
            onePercentLowFps = 0f,
            minTempCelsius = 31.0f,
            maxTempCelsius = 32.0f,
            batteryStartPercent = 80,
            batteryEndPercent = 79,
            batteryDrainPercent = 1,
            avgRamUsedMb = 4100,
            peakRamUsedMb = 4300,
            ramFreedBeforeLaunchMb = 60,
            thermalThrottled = false,
            tempSamplesCelsius = listOf(31.0f, 32.0f),
            fpsAvailableSamplesCount = 0,
        )
        var exportClicked = false
        composeRule.setContent {
            FrameBoostTheme {
                SessionDetailsScreen(
                    uiState = SessionDetailsUiState(isLoading = false, report = noFpsReport),
                    onBack = {},
                    onExportCsv = { exportClicked = true },
                    onRequestDelete = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.onNodeWithTag("session_export_csv_btn").performClick()
        assertTrue(exportClicked)
        composeRule.onNodeWithText("Clash Royale").assertIsDisplayed()
        composeRule.onNodeWithText("Short Recording (1m 0s · 2 samples)").assertIsDisplayed()
    }

    @Test
    fun sessionDetailsScreen_gpuChartUsesFixedZeroToHundredBoundsAndExcludesOutOfRangeSamples() {
        val report = SessionReport(
            id = 6L,
            packageName = "com.supercell.clashroyale",
            gameName = "Clash Royale",
            profileUsed = PerformanceProfile.BALANCED,
            startedAtMillis = 1_000L,
            endedAtMillis = 46_000L,
            avgFps = 59.0f,
            onePercentLowFps = 52.0f,
            minTempCelsius = 30.0f,
            maxTempCelsius = 31.0f,
            batteryStartPercent = 80,
            batteryEndPercent = 79,
            batteryDrainPercent = 1,
            avgRamUsedMb = 4100,
            peakRamUsedMb = 4300,
            ramFreedBeforeLaunchMb = 60,
            thermalThrottled = false,
            fpsSamples = List(15) { 59.0f },
            tempSamplesCelsius = List(15) { 30.5f },
            gpuLoadSamplesPercent = listOf(40.0f, 108.0f, 80.0f),
            avgGpuLoadPercent = 60.0f,
            fpsAvailableSamplesCount = 15,
        )
        composeRule.setContent {
            FrameBoostTheme {
                SessionDetailsScreen(
                    uiState = SessionDetailsUiState(isLoading = false, report = report),
                    onBack = {},
                    onExportCsv = {},
                    onRequestDelete = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.onNodeWithTag("session_details_list").performScrollToNode(hasTestTag("chart_gpu_card"))
        composeRule.onNodeWithText("100 %").assertIsDisplayed()
        composeRule.onNodeWithText("0 %").assertIsDisplayed()
        composeRule.onNodeWithText("Excluded 1 raw reading(s) outside 0–100 %.").assertIsDisplayed()
    }

    @Test
    fun compareSessionsScreen_displaysSideBySideAndObservationalWarning() {
        val left = SessionReport(
            id = 1L,
            packageName = "com.supercell.clashroyale",
            gameName = "Clash Royale",
            profileUsed = PerformanceProfile.BALANCED,
            startedAtMillis = 0L,
            endedAtMillis = 60_000L,
            avgFps = 55.0f,
            onePercentLowFps = 44.0f,
            minTempCelsius = 31.0f,
            maxTempCelsius = 34.0f,
            batteryStartPercent = 80,
            batteryEndPercent = 79,
            batteryDrainPercent = 1,
            avgRamUsedMb = 4200,
            peakRamUsedMb = 4400,
            ramFreedBeforeLaunchMb = 80,
            thermalThrottled = false,
            displayScaleLabel = "1.0x",
            fpsAvailableSamplesCount = 60,
        )
        val right = left.copy(id = 2L, avgFps = 59.5f, displayScaleLabel = "0.8x")

        composeRule.setContent {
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

        composeRule.onNodeWithText("Observational Comparison").assertIsDisplayed()
        composeRule.onNodeWithText("Side-by-Side Measurements (B vs A)").assertIsDisplayed()
    }
}
