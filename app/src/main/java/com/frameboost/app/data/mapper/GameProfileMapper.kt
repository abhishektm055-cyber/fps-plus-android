package com.frameboost.app.data.mapper

import com.frameboost.app.data.local.entity.GameProfileEntity
import com.frameboost.app.domain.model.GameProfile

/**
 * Maps a persisted [GameProfileEntity] to the domain [GameProfile] model.
 */
fun GameProfileEntity.toDomain(): GameProfile = GameProfile(
    packageName = packageName,
    displayName = displayName,
    profile = profile,
    isUserAdded = isUserAdded,
    isPinned = isPinned,
    brightnessOverride = brightnessOverride,
    enableDndOverride = enableDndOverride,
    keepScreenOnOverride = keepScreenOnOverride,
    killBackgroundAppsOverride = killBackgroundAppsOverride,
    autoOverlayOverride = autoOverlayOverride,
    animationScaleOverride = animationScaleOverride,
    resolutionScalePercentOverride = resolutionScalePercentOverride,
    usePerformanceGameModeOverride = usePerformanceGameModeOverride,
    superBoostOverride = superBoostOverride,
    lastPlayedAtMillis = lastPlayedAtMillis,
    updatedAtMillis = updatedAtMillis,
)

/**
 * Maps a domain [GameProfile] to a Room [GameProfileEntity].
 */
fun GameProfile.toEntity(): GameProfileEntity = GameProfileEntity(
    packageName = packageName,
    displayName = displayName,
    profile = profile,
    isUserAdded = isUserAdded,
    isPinned = isPinned,
    brightnessOverride = brightnessOverride,
    enableDndOverride = enableDndOverride,
    keepScreenOnOverride = keepScreenOnOverride,
    killBackgroundAppsOverride = killBackgroundAppsOverride,
    autoOverlayOverride = autoOverlayOverride,
    animationScaleOverride = animationScaleOverride,
    resolutionScalePercentOverride = resolutionScalePercentOverride,
    usePerformanceGameModeOverride = usePerformanceGameModeOverride,
    superBoostOverride = superBoostOverride,
    lastPlayedAtMillis = lastPlayedAtMillis,
    updatedAtMillis = updatedAtMillis,
)
