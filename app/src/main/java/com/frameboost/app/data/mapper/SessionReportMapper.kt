package com.frameboost.app.data.mapper

import com.frameboost.app.data.local.entity.SessionReportEntity
import com.frameboost.app.domain.model.SessionReport

/**
 * Maps a persisted [SessionReportEntity] to the domain [SessionReport] model.
 */
fun SessionReportEntity.toDomain(): SessionReport = SessionReport(
    id = id,
    packageName = packageName,
    gameName = gameName,
    profileUsed = profileUsed,
    startedAtMillis = startedAtMillis,
    endedAtMillis = endedAtMillis,
    avgFps = avgFps,
    onePercentLowFps = onePercentLowFps,
    minTempCelsius = minTempCelsius,
    maxTempCelsius = maxTempCelsius,
    batteryStartPercent = batteryStartPercent,
    batteryEndPercent = batteryEndPercent,
    batteryDrainPercent = batteryDrainPercent,
    avgRamUsedMb = avgRamUsedMb,
    peakRamUsedMb = peakRamUsedMb,
    ramFreedBeforeLaunchMb = ramFreedBeforeLaunchMb,
    thermalThrottled = thermalThrottled,
    fpsSamples = fpsSamples,
    tempSamplesCelsius = tempSamplesCelsius,
    minFps = minFps,
    maxFps = maxFps,
    frameTimeSamplesMs = frameTimeSamplesMs,
    gpuLoadSamplesPercent = gpuLoadSamplesPercent,
    avgGpuLoadPercent = avgGpuLoadPercent,
    peakGpuLoadPercent = peakGpuLoadPercent,
    displayResolutionLabel = displayResolutionLabel,
    displayScaleLabel = displayScaleLabel,
    superBoostUsed = superBoostUsed,
    superBoostCyclesRun = superBoostCyclesRun,
    superBoostAppsStopped = superBoostAppsStopped,
    superBoostMbFreedTotal = superBoostMbFreedTotal,
    fpsAvailableSamplesCount = fpsAvailableSamplesCount,
)

/**
 * Maps a domain [SessionReport] to a Room [SessionReportEntity].
 */
fun SessionReport.toEntity(): SessionReportEntity = SessionReportEntity(
    id = id,
    packageName = packageName,
    gameName = gameName,
    profileUsed = profileUsed,
    startedAtMillis = startedAtMillis,
    endedAtMillis = endedAtMillis,
    avgFps = avgFps,
    onePercentLowFps = onePercentLowFps,
    minTempCelsius = minTempCelsius,
    maxTempCelsius = maxTempCelsius,
    batteryStartPercent = batteryStartPercent,
    batteryEndPercent = batteryEndPercent,
    batteryDrainPercent = batteryDrainPercent,
    avgRamUsedMb = avgRamUsedMb,
    peakRamUsedMb = peakRamUsedMb,
    ramFreedBeforeLaunchMb = ramFreedBeforeLaunchMb,
    thermalThrottled = thermalThrottled,
    fpsSamples = fpsSamples,
    tempSamplesCelsius = tempSamplesCelsius,
    minFps = minFps,
    maxFps = maxFps,
    frameTimeSamplesMs = frameTimeSamplesMs,
    gpuLoadSamplesPercent = gpuLoadSamplesPercent,
    avgGpuLoadPercent = avgGpuLoadPercent,
    peakGpuLoadPercent = peakGpuLoadPercent,
    displayResolutionLabel = displayResolutionLabel,
    displayScaleLabel = displayScaleLabel,
    superBoostUsed = superBoostUsed,
    superBoostCyclesRun = superBoostCyclesRun,
    superBoostAppsStopped = superBoostAppsStopped,
    superBoostMbFreedTotal = superBoostMbFreedTotal,
    fpsAvailableSamplesCount = fpsAvailableSamplesCount,
)
