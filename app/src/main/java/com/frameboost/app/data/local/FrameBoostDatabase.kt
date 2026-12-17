package com.frameboost.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.frameboost.app.data.local.converter.FrameBoostTypeConverters
import com.frameboost.app.data.local.dao.GameProfileDao
import com.frameboost.app.data.local.dao.SessionReportDao
import com.frameboost.app.data.local.entity.GameProfileEntity
import com.frameboost.app.data.local.entity.SessionReportEntity

/**
 * Primary Room database storing per-game optimization profiles and historical session telemetry reports.
 */
@Database(
    entities = [
        GameProfileEntity::class,
        SessionReportEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(FrameBoostTypeConverters::class)
abstract class FrameBoostDatabase : RoomDatabase() {

    abstract fun gameProfileDao(): GameProfileDao

    abstract fun sessionReportDao(): SessionReportDao

    companion object {
        const val DATABASE_NAME: String = "frameboost.db"

        /**
         * Preserves existing user profiles and session reports across the Stage 5/7 schema extension.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE game_profiles ADD COLUMN superBoostOverride INTEGER")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN minFps REAL")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN maxFps REAL")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN frameTimeSamplesMs TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN gpuLoadSamplesPercent TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN avgGpuLoadPercent REAL")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN peakGpuLoadPercent REAL")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN displayResolutionLabel TEXT")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN displayScaleLabel TEXT")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN superBoostUsed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN superBoostCyclesRun INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN superBoostAppsStopped INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN superBoostMbFreedTotal INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE session_reports ADD COLUMN fpsAvailableSamplesCount INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
