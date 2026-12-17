package com.frameboost.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.frameboost.app.data.local.entity.GameProfileEntity
import com.frameboost.app.domain.model.PerformanceProfile
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for querying and mutating persisted [GameProfileEntity] rows.
 */
@Dao
interface GameProfileDao {

    @Query(
        """
        SELECT * FROM game_profiles
        ORDER BY isPinned DESC,
                 CASE WHEN lastPlayedAtMillis IS NULL THEN 1 ELSE 0 END ASC,
                 lastPlayedAtMillis DESC,
                 displayName COLLATE NOCASE ASC
        """
    )
    fun observeAll(): Flow<List<GameProfileEntity>>

    @Query("SELECT * FROM game_profiles WHERE packageName = :packageName LIMIT 1")
    fun observeByPackage(packageName: String): Flow<GameProfileEntity?>

    @Query("SELECT * FROM game_profiles WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): GameProfileEntity?

    @Upsert
    suspend fun upsert(profile: GameProfileEntity)

    @Upsert
    suspend fun upsertAll(profiles: List<GameProfileEntity>)

    @Query(
        """
        UPDATE game_profiles
        SET profile = :profile, updatedAtMillis = :updatedAtMillis
        WHERE packageName = :packageName
        """
    )
    suspend fun updateProfilePreset(
        packageName: String,
        profile: PerformanceProfile,
        updatedAtMillis: Long,
    )

    @Query(
        """
        UPDATE game_profiles
        SET lastPlayedAtMillis = :timestampMillis
        WHERE packageName = :packageName
        """
    )
    suspend fun updateLastPlayed(
        packageName: String,
        timestampMillis: Long,
    )

    @Query("DELETE FROM game_profiles WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}
