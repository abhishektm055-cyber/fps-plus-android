package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.optimizer.MemoryOptimizerGateway
import com.frameboost.app.domain.telemetry.LiveDeviceStatus
import com.frameboost.app.domain.telemetry.LiveDeviceStatusReader
import com.frameboost.app.util.DispatcherProvider
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Combines [MemoryOptimizerGateway], [ThermalAndBatteryReader], and [DisplayMetricsReader]
 * on [DispatcherProvider.io] for Home live cards.
 */
@Singleton
class AndroidLiveDeviceStatusReader @Inject constructor(
    private val memoryOptimizerGateway: MemoryOptimizerGateway,
    private val thermalAndBatteryReader: ThermalAndBatteryReader,
    private val displayMetricsReader: DisplayMetricsReader,
    private val dispatchers: DispatcherProvider,
) : LiveDeviceStatusReader {

    override suspend fun readStatus(): LiveDeviceStatus = withContext(dispatchers.io) {
        val availMb = memoryOptimizerGateway.getAvailableRamMb()
        val totalMb = memoryOptimizerGateway.getTotalRamMb()
        val thermal = thermalAndBatteryReader.read()
        // Home cards use the in-process framework display query so idle Home polling
        // never spawns the 160 MB :shizuku UserService process just to check resolution.
        val display = displayMetricsReader.readActiveDisplay(allowRemoteShell = false)

        LiveDeviceStatus(
            availableRamMb = availMb,
            totalRamMb = totalMb,
            batteryPercent = thermal.batteryPercent,
            batteryTempCelsius = thermal.batteryTempCelsius,
            rawThermalStatus = thermal.rawThermalStatus,
            thermalLevel = thermal.thermalLevel,
            displayWidthPx = display?.widthPx,
            displayHeightPx = display?.heightPx,
            displayDensityDpi = display?.densityDpi,
            isDisplayScaledOverride = display?.isOverride == true,
        )
    }
}
