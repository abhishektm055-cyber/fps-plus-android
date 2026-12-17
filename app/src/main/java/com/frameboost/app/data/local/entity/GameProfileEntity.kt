package com.frameboost.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.frameboost.app.domain.model.PerformanceProfile

/**
 * Room entity persisting per-game performance presets and optional per-game overrides.
 */
@Entity(tableName = "game_profiles")
data class GameProfileEntity(
    @PrimaryKey
    val packageName: String,
    val displayName: String,
    val profile: PerformanceProfile = PerformanceProfile.BALANCED,
    val isUserAdded: Boolean = false,
    val isPinned: Boolean = false,
    val brightnessOverride: Int? = null,
    val enableDndOverride: Boolean? = null,
    val keepScreenOnOverride: Boolean? = null,
    val killBackgroundAppsOverride: Boolean? = null,
    val autoOverlayOverride: Boolean? = null,
    val animationScaleOverride: Float? = null,
    val resolutionScalePercentOverride: Int? = null,
    val usePerformanceGameModeOverride: Boolean? = null,
    val superBoostOverride: Boolean? = null,
    val lastPlayedAtMillis: Long? = null,
    val updatedAtMillis: Long = 0L,
)
