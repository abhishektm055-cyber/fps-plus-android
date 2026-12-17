package com.frameboost.app.data.telemetry

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import com.frameboost.app.data.shizuku.DisplayScaleCalculator
import com.frameboost.app.domain.shizuku.ShellExecutor
import com.frameboost.app.domain.shizuku.ShizukuConnectionState
import com.frameboost.app.domain.shizuku.ShizukuGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Active display resolution and density read for overlay HUD and CSV session comparison.
 */
data class ActiveDisplayInfo(
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val isOverride: Boolean,
) {
    fun formatLabel(): String = "${widthPx}x${heightPx}"

    fun formatCsvResolution(): String = "${widthPx}x${heightPx}@${densityDpi}dpi"
}

/**
 * Process-local invalidation hook so display scaling mutations invalidate cached
 * [DisplayMetricsReader] entries immediately without coupling constructors.
 */
object DisplayMetricsCacheHooks {
    @Volatile
    internal var onInvalidate: (() -> Unit)? = null

    fun invalidate() {
        onInvalidate?.invoke()
    }
}

/**
 * Reads the current active display resolution and density. Uses a single batched
 * Shizuku `wm size && wm density` command when granted and caches the result for
 * [CACHE_TTL_MS] (invalidated immediately upon scale/reset changes) to minimize
 * subprocess creation during live overlay polling.
 */
@Singleton
class DisplayMetricsReader private constructor(
    private val context: Context?,
    private val shizukuGateway: ShizukuGateway,
    private val shellExecutor: ShellExecutor,
    private val elapsedRealtimeMillis: () -> Long,
    private val fallbackDisplayReader: (() -> ActiveDisplayInfo?)?,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        shizukuGateway: ShizukuGateway,
        shellExecutor: ShellExecutor,
    ) : this(
        context = context,
        shizukuGateway = shizukuGateway,
        shellExecutor = shellExecutor,
        elapsedRealtimeMillis = { SystemClock.elapsedRealtime() },
        fallbackDisplayReader = null,
    )

    internal constructor(
        shizukuGateway: ShizukuGateway,
        shellExecutor: ShellExecutor,
        elapsedRealtimeMillis: () -> Long,
        fallbackDisplayReader: () -> ActiveDisplayInfo?,
    ) : this(
        context = null,
        shizukuGateway = shizukuGateway,
        shellExecutor = shellExecutor,
        elapsedRealtimeMillis = elapsedRealtimeMillis,
        fallbackDisplayReader = fallbackDisplayReader,
    )

    @Volatile
    private var cachedDisplay: ActiveDisplayInfo? = null

    @Volatile
    private var cachedAtElapsedMs: Long = Long.MIN_VALUE

    @Volatile
    private var cachedWasGranted: Boolean? = null

    init {
        DisplayMetricsCacheHooks.onInvalidate = ::invalidateCache
    }

    fun invalidateCache() {
        cachedDisplay = null
        cachedAtElapsedMs = Long.MIN_VALUE
        cachedWasGranted = null
    }

    suspend fun readActiveDisplay(allowRemoteShell: Boolean = true): ActiveDisplayInfo? {
        val shizukuGranted = allowRemoteShell &&
            shizukuGateway.connectionState.value == ShizukuConnectionState.GRANTED
        val now = elapsedRealtimeMillis()
        val cached = cachedDisplay
        if (cached != null &&
            cachedWasGranted == shizukuGranted &&
            cachedAtElapsedMs != Long.MIN_VALUE &&
            (now - cachedAtElapsedMs) in 0L until CACHE_TTL_MS
        ) {
            return cached
        }

        val fresh = if (shizukuGranted) {
            val combinedOut = shellExecutor.execute("wm size && wm density")
            if (combinedOut.isSuccess) {
                val parsed = DisplayScaleCalculator.parseDisplayMetrics(
                    wmSizeStdout = combinedOut.stdout,
                    wmDensityStdout = combinedOut.stdout,
                )
                if (parsed != null) {
                    ActiveDisplayInfo(
                        widthPx = parsed.activeWidth,
                        heightPx = parsed.activeHeight,
                        densityDpi = parsed.activeDensity,
                        isOverride = parsed.hasOverrideSize || parsed.hasOverrideDensity,
                    )
                } else {
                    fallbackDisplayReader?.invoke() ?: readFrameworkDisplay()
                }
            } else {
                fallbackDisplayReader?.invoke() ?: readFrameworkDisplay()
            }
        } else {
            fallbackDisplayReader?.invoke() ?: readFrameworkDisplay()
        }

        if (fresh != null) {
            cachedDisplay = fresh
            cachedAtElapsedMs = elapsedRealtimeMillis()
            cachedWasGranted = shizukuGranted
        }
        return fresh
    }

    companion object {
        private const val CACHE_TTL_MS = 5_000L
    }

    private fun readFrameworkDisplay(): ActiveDisplayInfo? = try {
        val ctx = context ?: return null
        val windowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
            val bounds = windowManager.currentWindowMetrics.bounds
            val densityDpi = ctx.resources.displayMetrics.densityDpi
            if (bounds.width() > 0 && bounds.height() > 0) {
                ActiveDisplayInfo(
                    widthPx = bounds.width(),
                    heightPx = bounds.height(),
                    densityDpi = densityDpi,
                    isOverride = isFrameworkSizeOverridden(ctx, bounds.width(), bounds.height()),
                )
            } else {
                readLegacyDisplay()
            }
        } else {
            readLegacyDisplay()
        }
    } catch (_: Exception) {
        readLegacyDisplay()
    }

    private fun isFrameworkSizeOverridden(
        ctx: Context,
        activeWidthPx: Int,
        activeHeightPx: Int,
    ): Boolean = try {
        val displayManager = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val mode = display?.mode
        if (mode != null && mode.physicalWidth > 0 && mode.physicalHeight > 0) {
            val activeShort = minOf(activeWidthPx, activeHeightPx)
            val activeLong = maxOf(activeWidthPx, activeHeightPx)
            val modeShort = minOf(mode.physicalWidth, mode.physicalHeight)
            val modeLong = maxOf(mode.physicalWidth, mode.physicalHeight)
            activeShort != modeShort || activeLong != modeLong
        } else {
            false
        }
    } catch (_: Throwable) {
        false
    }

    @Suppress("DEPRECATION")
    private fun readLegacyDisplay(): ActiveDisplayInfo? = try {
        val ctx = context ?: return null
        val displayManager = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = DisplayMetrics()
        if (display != null) {
            display.getRealMetrics(metrics)
        } else {
            metrics.setTo(ctx.resources.displayMetrics)
        }
        if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
            ActiveDisplayInfo(
                widthPx = metrics.widthPixels,
                heightPx = metrics.heightPixels,
                densityDpi = metrics.densityDpi,
                isOverride = isFrameworkSizeOverridden(ctx, metrics.widthPixels, metrics.heightPixels),
            )
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }
}
