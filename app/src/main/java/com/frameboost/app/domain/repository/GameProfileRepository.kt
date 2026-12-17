package com.frameboost.app.domain.repository

import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for per-game performance presets and overrides.
 */
interface GameProfileRepository {

    /**
     * Observes all saved game profiles ordered for library display.
     */
    fun observeAllProfiles(): Flow<List<GameProfile>>

    /**
     * Observes the profile for [packageName], or `null` if not stored.
     */
    fun observeProfile(packageName: String): Flow<GameProfile?>

    /**
     * Fetches the profile for [packageName], or `null` if not stored.
     */
    suspend fun getProfile(packageName: String): GameProfile?

    /**
     * Inserts or updates a single [profile].
     */
    suspend fun upsertProfile(profile: GameProfile)

    /**
     * Inserts or updates multiple [profiles] atomically where supported.
     */
    suspend fun upsertProfiles(profiles: List<GameProfile>)

    /**
     * Updates the selected [profile] preset for [packageName] and records [updatedAtMillis].
     */
    suspend fun updateProfilePreset(
        packageName: String,
        profile: PerformanceProfile,
        updatedAtMillis: Long,
    )

    /**
     * Updates the last-played timestamp for [packageName].
     */
    suspend fun markPlayed(packageName: String, timestampMillis: Long)

    /**
     * Removes the stored profile for [packageName].
     */
    suspend fun deleteProfile(packageName: String)
}
