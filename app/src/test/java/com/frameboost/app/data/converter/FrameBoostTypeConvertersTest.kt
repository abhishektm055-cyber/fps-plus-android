package com.frameboost.app.data.converter

import com.frameboost.app.data.local.converter.FrameBoostTypeConverters
import com.frameboost.app.domain.model.PerformanceProfile
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests verifying [FrameBoostTypeConverters] enum and telemetry list conversions.
 */
class FrameBoostTypeConvertersTest {

    private val converters = FrameBoostTypeConverters()

    @Test
    fun `performance profile round-trips for all enum entries`() {
        PerformanceProfile.entries.forEach { profile ->
            val encoded = converters.fromPerformanceProfile(profile)
            val decoded = converters.toPerformanceProfile(encoded)
            assertEquals(profile.name, encoded)
            assertEquals(profile, decoded)
        }
    }

    @Test
    fun `toPerformanceProfile falls back to BALANCED on null blank or unrecognized values`() {
        assertEquals(PerformanceProfile.BALANCED, converters.toPerformanceProfile(null))
        assertEquals(PerformanceProfile.BALANCED, converters.toPerformanceProfile(""))
        assertEquals(PerformanceProfile.BALANCED, converters.toPerformanceProfile("   "))
        assertEquals(PerformanceProfile.BALANCED, converters.toPerformanceProfile("EXTREME_OVERCLOCK"))
    }

    @Test
    fun `toPerformanceProfile handles whitespace and case variations`() {
        assertEquals(
            PerformanceProfile.MAX_PERFORMANCE,
            converters.toPerformanceProfile(" max_performance "),
        )
        assertEquals(
            PerformanceProfile.BATTERY_SAVER,
            converters.toPerformanceProfile("Battery_Saver"),
        )
    }

    @Test
    fun `fromPerformanceProfile handles null safely`() {
        assertEquals(PerformanceProfile.BALANCED.name, converters.fromPerformanceProfile(null))
    }

    @Test
    fun `float list round-trips compact comma-separated samples`() {
        val samples = listOf(59.5f, 60.0f, 48.25f, 0.0f, -1.5f)
        val encoded = converters.fromFloatList(samples)
        val decoded = converters.toFloatList(encoded)

        assertEquals("59.5,60.0,48.25,0.0,-1.5", encoded)
        assertEquals(samples.size, decoded.size)
        samples.indices.forEach { index ->
            assertEquals(samples[index], decoded[index], 0.0001f)
        }
    }

    @Test
    fun `float list encodes and decodes empty or null collections safely`() {
        assertEquals("", converters.fromFloatList(emptyList()))
        assertEquals("", converters.fromFloatList(null))
        assertEquals(emptyList<Float>(), converters.toFloatList(null))
        assertEquals(emptyList<Float>(), converters.toFloatList(""))
        assertEquals(emptyList<Float>(), converters.toFloatList("   "))
        assertEquals(emptyList<Float>(), converters.toFloatList(",,,"))
    }

    @Test
    fun `float list filters non-finite inputs and malformed tokens safely`() {
        val encoded = converters.fromFloatList(
            listOf(60.0f, Float.NaN, Float.POSITIVE_INFINITY, 55.5f, Float.NEGATIVE_INFINITY),
        )
        assertEquals("60.0,55.5", encoded)

        val decoded = converters.toFloatList(" 60.0 , , invalid, NaN, Infinity, -Infinity, 44.25 , ")
        assertEquals(2, decoded.size)
        assertEquals(60.0f, decoded[0], 0.0001f)
        assertEquals(44.25f, decoded[1], 0.0001f)
    }
}
