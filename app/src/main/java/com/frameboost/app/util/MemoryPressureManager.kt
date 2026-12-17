package com.frameboost.app.util

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Lightweight device memory-class detector and trim-callback dispatcher.
 *
 * Adapts optional caches (`AppIconMemoryCache`, package metadata, chart decimation)
 * on 2–3 GB / `ActivityManager.isLowRamDevice` phones without weakening functionality.
 */
object MemoryPressureRegistry {

    private const val LOW_RAM_DEVICE_THRESHOLD_BYTES: Long = 3_800L * 1024L * 1024L

    @Volatile
    var isLowRamProfile: Boolean = false
        private set

    private val trimListeners = CopyOnWriteArrayList<(Int) -> Unit>()

    fun updateDeviceProfile(context: Context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val lowRamFlag = try {
            am.isLowRamDevice
        } catch (_: Throwable) {
            false
        }
        val info = ActivityManager.MemoryInfo()
        val lowTotalMem = try {
            am.getMemoryInfo(info)
            info.totalMem in 1L..LOW_RAM_DEVICE_THRESHOLD_BYTES
        } catch (_: Throwable) {
            false
        }
        isLowRamProfile = lowRamFlag || lowTotalMem
    }

    fun registerTrimListener(listener: (Int) -> Unit) {
        if (!trimListeners.contains(listener)) {
            trimListeners.add(listener)
        }
    }

    fun dispatchTrimMemory(level: Int) {
        for (listener in trimListeners) {
            try {
                listener(level)
            } catch (_: Throwable) {
                // Trim listeners must never crash system callbacks.
            }
        }
    }

    @Suppress("DEPRECATION")
    fun shouldEvictAll(level: Int): Boolean =
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
}
