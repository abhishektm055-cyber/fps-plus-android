package com.frameboost.app.domain

import com.frameboost.app.domain.model.AppSettings
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.ReversibleStateSnapshot
import com.frameboost.app.domain.model.SessionReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying domain model defaults, override resolution precedence,
 * computed properties, and reversible snapshot state checks.
 */
class DomainModelTest {

    @Test
    fun `performance profile presets expose honest defaults`() {
        assertEquals(102, PerformanceProfile.BATTERY_SAVER.defaultBrightnessLevel)
        assertFalse(PerformanceProfile.BATTERY_SAVER.enableDnd)
        assertFalse(PerformanceProfile.BATTERY_SAVER.keepScreenOn)
        assertFalse(PerformanceProfile.BATTERY_SAVER.killBackgroundProcesses)
        assertNull(PerformanceProfile.BATTERY_SAVER.defaultAnimationScale)
        assertFalse(PerformanceProfile.BATTERY_SAVER.preferPerformanceGameMode)

        assertNull(PerformanceProfile.BALANCED.defaultBrightnessLevel)
        assertTrue(PerformanceProfile.BALANCED.enableDnd)
        assertTrue(PerformanceProfile.BALANCED.keepScreenOn)
        assertFalse(PerformanceProfile.BALANCED.killBackgroundProcesses)
        assertNull(PerformanceProfile.BALANCED.defaultAnimationScale)
        assertFalse(PerformanceProfile.BALANCED.preferPerformanceGameMode)

        assertNull(PerformanceProfile.MAX_PERFORMANCE.defaultBrightnessLevel)
        assertTrue(PerformanceProfile.MAX_PERFORMANCE.enableDnd)
        assertTrue(PerformanceProfile.MAX_PERFORMANCE.keepScreenOn)
        assertTrue(PerformanceProfile.MAX_PERFORMANCE.killBackgroundProcesses)
        assertEquals(0.0f, PerformanceProfile.MAX_PERFORMANCE.defaultAnimationScale ?: -1f, 0.0001f)
        assertTrue(PerformanceProfile.MAX_PERFORMANCE.preferPerformanceGameMode)
    }

    @Test
    fun `game profile resolves preset defaults when overrides are null`() {
        val batteryGame = GameProfile(
            packageName = "com.example.puzzle",
            displayName = "Puzzle",
            profile = PerformanceProfile.BATTERY_SAVER,
        )
        assertFalse(batteryGame.effectiveEnableDnd())
        assertFalse(batteryGame.effectiveKeepScreenOn())
        assertFalse(batteryGame.effectiveKillBackgroundApps())
        assertEquals(102, batteryGame.effectiveBrightness())
        assertEquals(0.5f, batteryGame.effectiveAnimationScale(defaultScale = 0.5f), 0.0001f)
        assertFalse(batteryGame.effectiveUsePerformanceGameMode())
        assertTrue(batteryGame.effectiveAutoOverlay(globalOverlayEnabled = true))
        assertNull(batteryGame.effectiveResolutionScalePercent())

        val balancedGame = GameProfile(
            packageName = "com.example.rpg",
            displayName = "RPG",
            profile = PerformanceProfile.BALANCED,
        )
        assertTrue(balancedGame.effectiveEnableDnd())
        assertTrue(balancedGame.effectiveKeepScreenOn())
        assertFalse(balancedGame.effectiveKillBackgroundApps())
        assertNull(balancedGame.effectiveBrightness())
        assertEquals(0.75f, balancedGame.effectiveAnimationScale(defaultScale = 0.75f), 0.0001f)
        assertFalse(balancedGame.effectiveUsePerformanceGameMode())

        val maxGame = GameProfile(
            packageName = "com.example.shooter",
            displayName = "Shooter",
            profile = PerformanceProfile.MAX_PERFORMANCE,
        )
        assertTrue(maxGame.effectiveEnableDnd())
        assertTrue(maxGame.effectiveKeepScreenOn())
        assertTrue(maxGame.effectiveKillBackgroundApps())
        assertNull(maxGame.effectiveBrightness())
        assertEquals(0.0f, maxGame.effectiveAnimationScale(defaultScale = 0.5f), 0.0001f)
        assertTrue(maxGame.effectiveUsePerformanceGameMode())
    }

    @Test
    fun `game profile overrides take precedence over preset and global defaults`() {
        val game = GameProfile(
            packageName = "com.example.moba",
            displayName = "MOBA",
            profile = PerformanceProfile.MAX_PERFORMANCE,
            brightnessOverride = 180,
            enableDndOverride = false,
            keepScreenOnOverride = false,
            killBackgroundAppsOverride = false,
            autoOverlayOverride = false,
            animationScaleOverride = 0.25f,
            resolutionScalePercentOverride = 75,
            usePerformanceGameModeOverride = false,
        )

        assertEquals(180, game.effectiveBrightness())
        assertFalse(game.effectiveEnableDnd())
        assertFalse(game.effectiveKeepScreenOn())
        assertFalse(game.effectiveKillBackgroundApps())
        assertFalse(game.effectiveAutoOverlay(globalOverlayEnabled = true))
        assertEquals(0.25f, game.effectiveAnimationScale(defaultScale = 0.5f), 0.0001f)
        assertEquals(75, game.effectiveResolutionScalePercent())
        assertFalse(game.effectiveUsePerformanceGameMode())
    }

    @Test
    fun `game profile clamps brightness resolution and animation scale bounds`() {
        val outOfBoundsLow = GameProfile(
            packageName = "com.example.low",
            displayName = "Low",
            brightnessOverride = -20,
            resolutionScalePercentOverride = 30,
            animationScaleOverride = -1.0f,
        )
        assertEquals(0, outOfBoundsLow.effectiveBrightness())
        assertEquals(50, outOfBoundsLow.effectiveResolutionScalePercent())
        assertEquals(0.0f, outOfBoundsLow.effectiveAnimationScale(defaultScale = 0.5f), 0.0001f)

        val outOfBoundsHigh = GameProfile(
            packageName = "com.example.high",
            displayName = "High",
            brightnessOverride = 400,
            resolutionScalePercentOverride = 140,
        )
        assertEquals(255, outOfBoundsHigh.effectiveBrightness())
        assertEquals(100, outOfBoundsHigh.effectiveResolutionScalePercent())
    }

    @Test
    fun `session report durationMillis computes difference and clamps negative values`() {
        val validReport = createSessionReport(startedAtMillis = 1_000L, endedAtMillis = 61_000L)
        assertEquals(60_000L, validReport.durationMillis)

        val zeroReport = createSessionReport(startedAtMillis = 5_000L, endedAtMillis = 5_000L)
        assertEquals(0L, zeroReport.durationMillis)

        val invertedReport = createSessionReport(startedAtMillis = 10_000L, endedAtMillis = 4_000L)
        assertEquals(0L, invertedReport.durationMillis)
    }

    @Test
    fun `app settings uses expected defaults`() {
        val settings = AppSettings()

        assertEquals(42.0f, settings.thermalThresholdCelsius, 0.0001f)
        assertTrue(settings.autoLowerBrightnessOnThermal)
        assertTrue(settings.overlayEnabled)
        assertFalse(settings.overlayExpandedByDefault)
        assertFalse(settings.onboardingCompleted)
        assertFalse(settings.advancedModeEnabled)
        assertEquals(0.5f, settings.defaultAnimationScale, 0.0001f)
        assertEquals(15, settings.autoRevertResolutionSeconds)
    }

    @Test
    fun `reversible state snapshot detects modified state flags accurately`() {
        val baseSnapshot = ReversibleStateSnapshot(
            sessionId = "session-1",
            packageName = "com.example.game",
            capturedAtMillis = 1_700_000_000_000L,
            restorePending = true,
            originalBrightnessMode = 1,
            originalBrightness = 140,
            originalDndFilter = 1,
            originalWindowAnimationScale = 1.0f,
            originalTransitionAnimationScale = 1.0f,
            originalAnimatorDurationScale = 1.0f,
            originalResolution = "1080x2400",
            originalDensity = 420,
            originalGameMode = 1,
        )

        assertFalse(baseSnapshot.hasAnyModifiedState())
        assertTrue(baseSnapshot.copy(brightnessModified = true).hasAnyModifiedState())
        assertTrue(baseSnapshot.copy(dndModified = true).hasAnyModifiedState())
        assertTrue(baseSnapshot.copy(animationScalesModified = true).hasAnyModifiedState())
        assertTrue(baseSnapshot.copy(displayModified = true).hasAnyModifiedState())
        assertTrue(baseSnapshot.copy(gameModeModified = true).hasAnyModifiedState())
        assertTrue(
            baseSnapshot.copy(
                brightnessModified = true,
                dndModified = true,
                animationScalesModified = true,
            ).hasAnyModifiedState(),
        )
    }

    private fun createSessionReport(
        startedAtMillis: Long,
        endedAtMillis: Long,
    ): SessionReport = SessionReport(
        id = 1L,
        packageName = "com.example.game",
        gameName = "Example Game",
        profileUsed = PerformanceProfile.BALANCED,
        startedAtMillis = startedAtMillis,
        endedAtMillis = endedAtMillis,
        avgFps = 58.4f,
        onePercentLowFps = 49.2f,
        minTempCelsius = 33.5f,
        maxTempCelsius = 39.8f,
        batteryStartPercent = 82,
        batteryEndPercent = 76,
        batteryDrainPercent = 6,
        avgRamUsedMb = 3200,
        peakRamUsedMb = 3650,
        ramFreedBeforeLaunchMb = 410,
        thermalThrottled = false,
        fpsSamples = listOf(59.0f, 58.0f, 58.2f),
        tempSamplesCelsius = listOf(33.5f, 36.4f, 39.8f),
    )
}
