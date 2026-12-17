package com.frameboost.app.data.mapper

import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.model.SessionReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying bidirectional domain-to-Room entity mappings.
 */
class MapperTest {

    @Test
    fun `game profile maps all fields to entity and back cleanly`() {
        val domain = GameProfile(
            packageName = "com.example.shooter",
            displayName = "Tactical Shooter",
            profile = PerformanceProfile.MAX_PERFORMANCE,
            isUserAdded = true,
            isPinned = true,
            brightnessOverride = 210,
            enableDndOverride = true,
            keepScreenOnOverride = true,
            killBackgroundAppsOverride = false,
            autoOverlayOverride = true,
            animationScaleOverride = 0.25f,
            resolutionScalePercentOverride = 85,
            usePerformanceGameModeOverride = true,
            lastPlayedAtMillis = 1_700_000_500_000L,
            updatedAtMillis = 1_700_000_600_000L,
        )

        val entity = domain.toEntity()
        assertEquals(domain.packageName, entity.packageName)
        assertEquals(domain.displayName, entity.displayName)
        assertEquals(domain.profile, entity.profile)
        assertTrue(entity.isUserAdded)
        assertTrue(entity.isPinned)
        assertEquals(210, entity.brightnessOverride)
        assertEquals(true, entity.enableDndOverride)
        assertEquals(true, entity.keepScreenOnOverride)
        assertEquals(false, entity.killBackgroundAppsOverride)
        assertEquals(true, entity.autoOverlayOverride)
        assertEquals(0.25f, entity.animationScaleOverride ?: -1f, 0.0001f)
        assertEquals(85, entity.resolutionScalePercentOverride)
        assertEquals(true, entity.usePerformanceGameModeOverride)
        assertEquals(1_700_000_500_000L, entity.lastPlayedAtMillis)
        assertEquals(1_700_000_600_000L, entity.updatedAtMillis)

        assertEquals(domain, entity.toDomain())
    }

    @Test
    fun `game profile preserves null overrides and default values across round-trip`() {
        val domain = GameProfile(
            packageName = "com.example.casual",
            displayName = "Casual Puzzle",
        )

        val roundTripped = domain.toEntity().toDomain()
        assertEquals(domain, roundTripped)
        assertEquals(PerformanceProfile.BALANCED, roundTripped.profile)
        assertFalse(roundTripped.isUserAdded)
        assertFalse(roundTripped.isPinned)
        assertNull(roundTripped.brightnessOverride)
        assertNull(roundTripped.enableDndOverride)
        assertNull(roundTripped.keepScreenOnOverride)
        assertNull(roundTripped.killBackgroundAppsOverride)
        assertNull(roundTripped.autoOverlayOverride)
        assertNull(roundTripped.animationScaleOverride)
        assertNull(roundTripped.resolutionScalePercentOverride)
        assertNull(roundTripped.usePerformanceGameModeOverride)
        assertNull(roundTripped.lastPlayedAtMillis)
        assertEquals(0L, roundTripped.updatedAtMillis)
    }

    @Test
    fun `session report maps all fields and sample series to entity and back cleanly`() {
        val domain = SessionReport(
            id = 42L,
            packageName = "com.example.rpg",
            gameName = "Open World RPG",
            profileUsed = PerformanceProfile.BATTERY_SAVER,
            startedAtMillis = 1_700_000_000_000L,
            endedAtMillis = 1_700_000_900_000L,
            avgFps = 45.2f,
            onePercentLowFps = 36.8f,
            minTempCelsius = 34.0f,
            maxTempCelsius = 43.5f,
            batteryStartPercent = 90,
            batteryEndPercent = 78,
            batteryDrainPercent = 12,
            avgRamUsedMb = 3450,
            peakRamUsedMb = 3890,
            ramFreedBeforeLaunchMb = 520,
            thermalThrottled = true,
            fpsSamples = listOf(48.0f, 45.5f, 42.1f),
            tempSamplesCelsius = listOf(34.0f, 39.2f, 43.5f),
        )

        val entity = domain.toEntity()
        assertEquals(42L, entity.id)
        assertEquals("com.example.rpg", entity.packageName)
        assertEquals("Open World RPG", entity.gameName)
        assertEquals(PerformanceProfile.BATTERY_SAVER, entity.profileUsed)
        assertEquals(1_700_000_000_000L, entity.startedAtMillis)
        assertEquals(1_700_000_900_000L, entity.endedAtMillis)
        assertEquals(45.2f, entity.avgFps, 0.0001f)
        assertEquals(36.8f, entity.onePercentLowFps, 0.0001f)
        assertEquals(34.0f, entity.minTempCelsius, 0.0001f)
        assertEquals(43.5f, entity.maxTempCelsius, 0.0001f)
        assertEquals(90, entity.batteryStartPercent)
        assertEquals(78, entity.batteryEndPercent)
        assertEquals(12, entity.batteryDrainPercent)
        assertEquals(3450, entity.avgRamUsedMb)
        assertEquals(3890, entity.peakRamUsedMb)
        assertEquals(520, entity.ramFreedBeforeLaunchMb)
        assertTrue(entity.thermalThrottled)
        assertEquals(domain.fpsSamples, entity.fpsSamples)
        assertEquals(domain.tempSamplesCelsius, entity.tempSamplesCelsius)

        val roundTripped = entity.toDomain()
        assertEquals(domain, roundTripped)
        assertEquals(900_000L, roundTripped.durationMillis)
    }
}
