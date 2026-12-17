package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.model.ThermalLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [ThermalAndBatteryReader] raw status 0..6 mapping and thermal guard rules.
 */
class ThermalAndBatteryReaderTest {

    @Test
    fun `maps Android PowerManager thermal status integers 0 through 6 accurately`() {
        assertEquals(ThermalLevel.NONE, ThermalAndBatteryReader.mapThermalStatus(0))
        assertEquals(ThermalLevel.LIGHT, ThermalAndBatteryReader.mapThermalStatus(1))
        assertEquals(ThermalLevel.MODERATE, ThermalAndBatteryReader.mapThermalStatus(2))
        assertEquals(ThermalLevel.SEVERE, ThermalAndBatteryReader.mapThermalStatus(3))
        assertEquals(ThermalLevel.CRITICAL, ThermalAndBatteryReader.mapThermalStatus(4))
        assertEquals(ThermalLevel.EMERGENCY, ThermalAndBatteryReader.mapThermalStatus(5))
        assertEquals(ThermalLevel.SHUTDOWN, ThermalAndBatteryReader.mapThermalStatus(6))
        assertEquals(ThermalLevel.UNAVAILABLE, ThermalAndBatteryReader.mapThermalStatus(null))
        assertEquals(ThermalLevel.UNAVAILABLE, ThermalAndBatteryReader.mapThermalStatus(-1))
    }

    @Test
    fun `thermal guard triggers on threshold temperature or raw status at least 3 only`() {
        // Light (1) and Moderate (2) below threshold do NOT trigger thermal guard
        assertFalse(
            ThermalAndBatteryReader.shouldTriggerThermalGuard(
                batteryTempCelsius = 33.2f,
                thresholdCelsius = 42.0f,
                rawThermalStatus = 1,
            ),
        )
        assertFalse(
            ThermalAndBatteryReader.shouldTriggerThermalGuard(
                batteryTempCelsius = 33.2f,
                thresholdCelsius = 42.0f,
                rawThermalStatus = 2,
            ),
        )

        // Raw status 3 (Severe) from HAL triggers guard even if battery sensor reads 33.2C
        assertTrue(
            ThermalAndBatteryReader.shouldTriggerThermalGuard(
                batteryTempCelsius = 33.2f,
                thresholdCelsius = 42.0f,
                rawThermalStatus = 3,
            ),
        )

        // Battery temp >= threshold triggers guard even if HAL raw status is 1 (Light)
        assertTrue(
            ThermalAndBatteryReader.shouldTriggerThermalGuard(
                batteryTempCelsius = 42.5f,
                thresholdCelsius = 42.0f,
                rawThermalStatus = 1,
            ),
        )
    }
}
