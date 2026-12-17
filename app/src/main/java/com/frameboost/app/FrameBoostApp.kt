package com.frameboost.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.frameboost.app.domain.usecase.RecoverInterruptedSessionUseCase
import com.frameboost.app.util.DispatcherProvider
import com.frameboost.app.util.MemoryPressureRegistry
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Application entry point for FrameBoost.
 *
 * Keeps startup work minimal to preserve memory and cold-start speed on
 * low-RAM and budget Android devices, while non-blockingly checking for any
 * pending reversible-state recovery left behind by an interrupted session.
 */
@HiltAndroidApp
class FrameBoostApp : Application() {

    @Inject
    lateinit var recoverInterruptedSessionUseCase: RecoverInterruptedSessionUseCase

    @Inject
    lateinit var dispatcherProvider: DispatcherProvider

    private val applicationScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + dispatcherProvider.io)
    }

    override fun onCreate() {
        super.onCreate()
        MemoryPressureRegistry.updateDeviceProfile(this)
        if (::recoverInterruptedSessionUseCase.isInitialized && ::dispatcherProvider.isInitialized) {
            applicationScope.launch {
                try {
                    recoverInterruptedSessionUseCase()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // Best-effort crash/process-death recovery must never crash cold start.
                }
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        MemoryPressureRegistry.dispatchTrimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        @Suppress("DEPRECATION")
        MemoryPressureRegistry.dispatchTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }
}
