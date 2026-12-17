package com.frameboost.app.data.repository

import com.frameboost.app.data.local.dao.SessionReportDao
import com.frameboost.app.data.mapper.toDomain
import com.frameboost.app.data.mapper.toEntity
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room-backed implementation of [SessionReportRepository].
 */
@Singleton
class RoomSessionReportRepository @Inject constructor(
    private val sessionReportDao: SessionReportDao,
    private val dispatchers: DispatcherProvider,
) : SessionReportRepository {

    override fun observeAllReports(): Flow<List<SessionReport>> =
        sessionReportDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override fun observeReportsForGame(packageName: String): Flow<List<SessionReport>> =
        sessionReportDao.observeByPackage(packageName).map { entities -> entities.map { it.toDomain() } }

    override fun observeLatestReport(): Flow<SessionReport?> =
        sessionReportDao.observeLatest().map { entity -> entity?.toDomain() }

    override suspend fun getReportById(id: Long): SessionReport? =
        withContext(dispatchers.io) {
            sessionReportDao.getById(id)?.toDomain()
        }

    override suspend fun insertReport(report: SessionReport): Long =
        withContext(dispatchers.io) {
            sessionReportDao.insert(report.toEntity())
        }

    override suspend fun deleteReport(id: Long) {
        withContext(dispatchers.io) {
            sessionReportDao.deleteById(id)
        }
    }

    override suspend fun clearAllReports() {
        withContext(dispatchers.io) {
            sessionReportDao.deleteAll()
        }
    }
}
