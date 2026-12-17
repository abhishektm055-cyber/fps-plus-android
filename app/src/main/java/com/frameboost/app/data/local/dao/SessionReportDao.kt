package com.frameboost.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.frameboost.app.data.local.entity.SessionReportEntity
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for querying and persisting gaming telemetry [SessionReportEntity] records.
 */
@Dao
interface SessionReportDao {

    @Query("SELECT * FROM session_reports ORDER BY startedAtMillis DESC, id DESC")
    fun observeAll(): Flow<List<SessionReportEntity>>

    @Query(
        """
        SELECT * FROM session_reports
        WHERE packageName = :packageName
        ORDER BY startedAtMillis DESC, id DESC
        """
    )
    fun observeByPackage(packageName: String): Flow<List<SessionReportEntity>>

    @Query("SELECT * FROM session_reports ORDER BY startedAtMillis DESC, id DESC LIMIT 1")
    fun observeLatest(): Flow<SessionReportEntity?>

    @Query("SELECT * FROM session_reports WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SessionReportEntity?

    @Insert
    suspend fun insert(report: SessionReportEntity): Long

    @Query("DELETE FROM session_reports WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM session_reports")
    suspend fun deleteAll()
}
