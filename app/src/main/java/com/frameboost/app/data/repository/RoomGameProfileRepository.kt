package com.frameboost.app.data.repository

import com.frameboost.app.data.local.dao.GameProfileDao
import com.frameboost.app.data.mapper.toDomain
import com.frameboost.app.data.mapper.toEntity
import com.frameboost.app.domain.model.GameProfile
import com.frameboost.app.domain.model.PerformanceProfile
import com.frameboost.app.domain.repository.GameProfileRepository
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room-backed implementation of [GameProfileRepository].
 */
@Singleton
class RoomGameProfileRepository @Inject constructor(
    private val gameProfileDao: GameProfileDao,
    private val dispatchers: DispatcherProvider,
) : GameProfileRepository {

    override fun observeAllProfiles(): Flow<List<GameProfile>> =
        gameProfileDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun observeProfile(packageName: String): Flow<GameProfile?> =
        gameProfileDao.observeByPackage(packageName).map { entity -> entity?.toDomain() }

    override suspend fun getProfile(packageName: String): GameProfile? =
        withContext(dispatchers.io) {
            gameProfileDao.getByPackage(packageName)?.toDomain()
        }

    override suspend fun upsertProfile(profile: GameProfile) {
        withContext(dispatchers.io) {
            gameProfileDao.upsert(profile.toEntity())
        }
    }

    override suspend fun upsertProfiles(profiles: List<GameProfile>) {
        if (profiles.isEmpty()) return
        withContext(dispatchers.io) {
            gameProfileDao.upsertAll(profiles.map { it.toEntity() })
        }
    }

    override suspend fun updateProfilePreset(
        packageName: String,
        profile: PerformanceProfile,
        updatedAtMillis: Long,
    ) {
        withContext(dispatchers.io) {
            gameProfileDao.updateProfilePreset(
                packageName = packageName,
                profile = profile,
                updatedAtMillis = updatedAtMillis,
            )
        }
    }

    override suspend fun markPlayed(packageName: String, timestampMillis: Long) {
        withContext(dispatchers.io) {
            gameProfileDao.updateLastPlayed(
                packageName = packageName,
                timestampMillis = timestampMillis,
            )
        }
    }

    override suspend fun deleteProfile(packageName: String) {
        withContext(dispatchers.io) {
            gameProfileDao.deleteByPackage(packageName)
        }
    }
}
