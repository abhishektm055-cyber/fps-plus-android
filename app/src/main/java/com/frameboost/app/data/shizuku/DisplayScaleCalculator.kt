package com.frameboost.app.data.shizuku

import com.frameboost.app.domain.shizuku.DisplayMetricsInfo
import com.frameboost.app.domain.shizuku.DisplayScaleTarget
import kotlin.math.roundToInt

/**
 * Pure resolution/density parser, safe-scaling math, and `wm` shell command builders.
 */
object DisplayScaleCalculator {

    const val MIN_SHORT_SIDE_PX: Int = 720
    const val MIN_DENSITY_DPI: Int = 120

    private val PHYSICAL_SIZE_REGEX = Regex("""Physical\s+size:\s*(\d+)\s*x\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val OVERRIDE_SIZE_REGEX = Regex("""Override\s+size:\s*(\d+)\s*x\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val PHYSICAL_DENSITY_REGEX = Regex("""Physical\s+density:\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val OVERRIDE_DENSITY_REGEX = Regex("""Override\s+density:\s*(\d+)""", RegexOption.IGNORE_CASE)

    /**
     * Parsed output of `wm size`.
     */
    data class ParsedWmSize(
        val physicalWidth: Int,
        val physicalHeight: Int,
        val overrideWidth: Int? = null,
        val overrideHeight: Int? = null,
    ) {
        val hasOverride: Boolean
            get() = overrideWidth != null && overrideHeight != null

        val activeWidth: Int
            get() = overrideWidth ?: physicalWidth

        val activeHeight: Int
            get() = overrideHeight ?: physicalHeight

        val activeSizeArg: String
            get() = "${activeWidth}x${activeHeight}"
    }

    /**
     * Parsed output of `wm density`.
     */
    data class ParsedWmDensity(
        val physicalDensity: Int,
        val overrideDensity: Int? = null,
    ) {
        val hasOverride: Boolean
            get() = overrideDensity != null

        val activeDensity: Int
            get() = overrideDensity ?: physicalDensity
    }

    /**
     * Parses `wm size` output containing `Physical size: WxH` and optional `Override size: WxH`.
     */
    fun parseWmSize(stdout: String): ParsedWmSize? {
        val physicalMatch = PHYSICAL_SIZE_REGEX.find(stdout) ?: return null
        val physicalW = physicalMatch.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val physicalH = physicalMatch.groupValues[2].toIntOrNull()?.takeIf { it > 0 } ?: return null

        val overrideMatch = OVERRIDE_SIZE_REGEX.find(stdout)
        val overrideW = overrideMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
        val overrideH = overrideMatch?.groupValues?.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 }
        val validOverride = overrideW != null && overrideH != null

        return ParsedWmSize(
            physicalWidth = physicalW,
            physicalHeight = physicalH,
            overrideWidth = if (validOverride) overrideW else null,
            overrideHeight = if (validOverride) overrideH else null,
        )
    }

    /**
     * Parses `wm density` output containing `Physical density: D` and optional `Override density: D`.
     */
    fun parseWmDensity(stdout: String): ParsedWmDensity? {
        val physicalMatch = PHYSICAL_DENSITY_REGEX.find(stdout) ?: return null
        val physicalDensity = physicalMatch.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null

        val overrideMatch = OVERRIDE_DENSITY_REGEX.find(stdout)
        val overrideDensity = overrideMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }

        return ParsedWmDensity(
            physicalDensity = physicalDensity,
            overrideDensity = overrideDensity,
        )
    }

    /**
     * Combines `wm size` and `wm density` outputs into a unified [DisplayMetricsInfo].
     */
    fun parseDisplayMetrics(
        wmSizeStdout: String,
        wmDensityStdout: String,
    ): DisplayMetricsInfo? {
        val size = parseWmSize(wmSizeStdout) ?: return null
        val density = parseWmDensity(wmDensityStdout) ?: return null
        return DisplayMetricsInfo(
            physicalWidth = size.physicalWidth,
            physicalHeight = size.physicalHeight,
            physicalDensity = density.physicalDensity,
            activeWidth = size.activeWidth,
            activeHeight = size.activeHeight,
            activeDensity = density.activeDensity,
            hasOverrideSize = size.hasOverride,
            hasOverrideDensity = density.hasOverride,
        )
    }

    /**
     * Computes an aspect-ratio-preserving, even-pixel-aligned target resolution and proportional
     * density for [requestedScale]. Never scales the short side below [MIN_SHORT_SIDE_PX] (720px)
     * or density below [MIN_DENSITY_DPI] (120 dpi).
     */
    fun computeTarget(
        physicalWidth: Int,
        physicalHeight: Int,
        physicalDensity: Int,
        requestedScale: Float,
    ): DisplayScaleTarget {
        require(physicalWidth > 0 && physicalHeight > 0) {
            "Physical display dimensions must be positive: ${physicalWidth}x$physicalHeight"
        }
        require(physicalDensity > 0) {
            "Physical display density must be positive: $physicalDensity"
        }

        val clampedScale = if (requestedScale.isNaN()) 1.0f else requestedScale.coerceIn(0.1f, 1.0f)
        val physicalShort = minOf(physicalWidth, physicalHeight)
        val physicalLong = maxOf(physicalWidth, physicalHeight)
        val minAllowedShort = minOf(MIN_SHORT_SIDE_PX, physicalShort)

        val desiredShort = physicalShort.toDouble() * clampedScale.toDouble()
        val clampedToMinShortSide = desiredShort < minAllowedShort.toDouble()
        val targetShort = if (clampedToMinShortSide) {
            roundToEven(minAllowedShort.toDouble()).coerceAtLeast(minAllowedShort)
        } else {
            roundToEven(desiredShort).coerceAtLeast(minAllowedShort)
        }

        val effectiveScale = (targetShort.toDouble() / physicalShort.toDouble()).toFloat()
        val targetLong = roundToEven(physicalLong.toDouble() * effectiveScale.toDouble())
            .coerceAtLeast(targetShort)
        val targetDensity = (physicalDensity.toDouble() * effectiveScale.toDouble())
            .roundToInt()
            .coerceAtLeast(MIN_DENSITY_DPI)

        val (width, height) = if (physicalWidth <= physicalHeight) {
            targetShort to targetLong
        } else {
            targetLong to targetShort
        }

        return DisplayScaleTarget(
            scaleFactor = effectiveScale,
            width = width,
            height = height,
            density = targetDensity,
            clampedToMinShortSide = clampedToMinShortSide,
        )
    }

    fun buildWmSizeCommand(width: Int, height: Int): String = "wm size ${width}x$height"

    fun buildWmDensityCommand(density: Int): String = "wm density $density"

    fun buildResetDisplayCommand(): String = "wm size reset && wm density reset"

    private fun roundToEven(value: Double): Int {
        val halfRounded = (value / 2.0).roundToInt()
        return (halfRounded * 2).coerceAtLeast(2)
    }
}
