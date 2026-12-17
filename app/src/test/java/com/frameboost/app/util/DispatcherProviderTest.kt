package com.frameboost.app.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Unit tests verifying [DefaultDispatcherProvider] exposes expected Kotlin
 * coroutine dispatchers cleanly in JVM test environments.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DispatcherProviderTest {

    private val dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()

    @Test
    fun `io returns Dispatchers IO`() {
        assertSame(Dispatchers.IO, dispatcherProvider.io)
    }

    @Test
    fun `default returns Dispatchers Default`() {
        assertSame(Dispatchers.Default, dispatcherProvider.default)
    }

    @Test
    fun `main resolves active Dispatchers Main override`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            assertSame(Dispatchers.Main, dispatcherProvider.main)
            val result = withContext(dispatcherProvider.main) { "main-ok" }
            assertEquals("main-ok", result)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `default and io dispatchers execute suspending blocks`() = runBlocking {
        val computed = withContext(dispatcherProvider.default) { 21 * 2 }
        val ioResult = withContext(dispatcherProvider.io) { "io-ok" }

        assertEquals(42, computed)
        assertEquals("io-ok", ioResult)
    }
}
