package com.frameboost.app.domain.optimizer

import com.frameboost.app.domain.model.CpuClusterSummary
import com.frameboost.app.domain.model.GameModeStatus
import com.frameboost.app.domain.model.GpuTelemetry
import com.frameboost.app.domain.model.HardwareProbeSnapshot

/**
 * Domain gateway for probing device CPU cluster frequencies, optional GPU
 * sysfs utilization/clocks, and Android Game Mode status.
 */
interface HardwareTelemetryGateway {
    suspend fun probeHardware(): HardwareProbeSnapshot
    suspend fun readCpuClusters(): List<CpuClusterSummary>
    suspend fun readGpuTelemetry(): GpuTelemetry
    fun readGameModeStatus(): GameModeStatus
}
