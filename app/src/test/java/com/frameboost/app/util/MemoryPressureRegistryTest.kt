package com.frameboost.app.util

import android.content.ComponentCallbacks2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryPressureRegistryTest {

    @Suppress("DEPRECATION")
    @Test
    fun `dispatches trim levels to listeners and distinguishes eviction severity`() {
        val observed = mutableListOf<Int>()
        val listener: (Int) -> Unit = { level -> observed += level }
        MemoryPressureRegistry.registerTrimListener(listener)
        // Re-registering the same listener must not duplicate dispatches.
        MemoryPressureRegistry.registerTrimListener(listener)

        MemoryPressureRegistry.dispatchTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        MemoryPressureRegistry.dispatchTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)

        assertEquals(
            listOf(
                ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
                ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
            ),
            observed,
        )
        assertFalse(MemoryPressureRegistry.shouldEvictAll(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertTrue(MemoryPressureRegistry.shouldEvictAll(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertTrue(MemoryPressureRegistry.shouldEvictAll(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
    }
}
