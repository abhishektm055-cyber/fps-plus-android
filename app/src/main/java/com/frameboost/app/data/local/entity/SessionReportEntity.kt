package com.frameboost.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.frameboost.app.domain.model.PerformanceProfile

/**
 * Room entity persisting telemetry summaries and time-series samples for a completed game session.
 */
@Entity(
    tableName = "session_reports",
    indices = [
        Index(value = ["packageName"]),
        Index(value = ["startedAtMillis"]),
        Index(value = ["profileUsed"]),
    ],
)
data class SessionReportEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val packageName: String,
    val gameName: String,
    val profileUsed: PerformanceProfile,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val avgFps: Float,
    val onePercentLowFps: Float,
    val minTempCelsius: Float,
    val maxTempCelsius: Float,
    val batteryStartPercent: Int,
    val batteryEndPercent: Int,
    val batteryDrainPercent: Int,
    val avgRamUsedMb: Int,
    val peakRamUsedMb: Int,
    val ramFreedBeforeLaunchMb: Int,
    val thermalThrottled: Boolean,
    val fpsSamples: List<Float> = emptyList(),
    val tempSamplesCelsius: List<Float> = emptyList(),
    val minFps: Float? = null,
    val maxFps: Float? = null,
    val frameTimeSamplesMs: List<Float> = emptyList(),
    val gpuLoadSamplesPercent: List<Float> = emptyList(),
    val avgGpuLoadPercent: Float? = null,
    val peakGpuLoadPercent: Float? = null,
    val displayResolutionLabel: String? = null,
    val displayScaleLabel: String? = null,
    val superBoostUsed: Boolean = false,
    val superBoostCyclesRun: Int = 0,
    val superBoostAppsStopped: Int = 0,
    val superBoostMbFreedTotal: Int = 0,
    val fpsAvailableSamplesCount: Int = 0,
)
