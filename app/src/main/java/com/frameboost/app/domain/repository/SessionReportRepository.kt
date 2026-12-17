package com.frameboost.app.domain.repository

import com.frameboost.app.domain.model.SessionReport
import kotlinx.coroutines.flow.Flow

/**
 * Persistence contract for historical gaming telemetry [SessionReport] records.
 */
interface SessionReportRepository {

    /**
     * Observes all recorded session reports, newest first.
     */
    fun observeAllReports(): Flow<List<SessionReport>>

    /**
     * Observes session reports filtered to [packageName], newest first.
     */
    fun observeReportsForGame(packageName: String): Flow<List<SessionReport>>

    /**
     * Observes the most recent session report, or `null` when none exist.
     */
    fun observeLatestReport(): Flow<SessionReport?>

    /**
     * Fetches a single session report by its database [id], or `null` if missing.
     */
    suspend fun getReportById(id: Long): SessionReport?

    /**
     * Persists [report] and returns the generated row identifier.
     */
    suspend fun insertReport(report: SessionReport): Long

    /**
     * Deletes the session report matching [id].
     */
    suspend fun deleteReport(id: Long)

    /**
     * Deletes all persisted session reports.
     */
    suspend fun clearAllReports()
}
