package com.frameboost.app.ui.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.frameboost.app.ui.components.ObsidianCard
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.ObsidianOutlineSubtle
import com.frameboost.app.util.MemoryPressureRegistry
import java.util.Locale
import kotlin.math.max

/**
 * Lightweight, allocation-conscious Compose Canvas line chart with explicit Y min/max bounds,
 * horizontal grid lines, units, and honest unavailable state when samples are absent.
 */
@Composable
fun TelemetryLineChartCard(
    title: String,
    unit: String,
    samples: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    durationSeconds: Long = 0L,
    fixedRange: ClosedFloatingPointRange<Float>? = null,
) {
    ObsidianCard(
        modifier = modifier,
        contentPadding = 14.dp,
        verticalSpacing = 8.dp,
    ) {
        val finiteSamples = samples.filter { it.isFinite() }
        val rejectedOutOfRangeCount = if (fixedRange != null) {
            finiteSamples.count { it !in fixedRange }
        } else {
            0
        }
        val plottedSamples = if (fixedRange != null) {
            finiteSamples.filter { it in fixedRange }
        } else {
            finiteSamples
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (plottedSamples.isNotEmpty()) {
                val avg = plottedSamples.average().toFloat()
                Text(
                    text = "Avg ${String.format(Locale.US, "%.1f", avg)} $unit",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    color = lineColor,
                )
            } else {
                Text(
                    text = "Unavailable",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (rejectedOutOfRangeCount > 0) {
            Text(
                text = "Excluded $rejectedOutOfRangeCount raw reading(s) outside ${fixedRange?.start?.toInt()}–${fixedRange?.endInclusive?.toInt()} $unit.",
                style = MaterialTheme.typography.bodySmall,
                color = AmberWarning,
            )
        }

        if (plottedSamples.isEmpty()) {
            Text(
                text = "No valid $title telemetry samples captured in this session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@ObsidianCard
        }

        val maxRenderPoints = if (MemoryPressureRegistry.isLowRamProfile) 60 else 96
        val displaySamples = remember(plottedSamples, maxRenderPoints) {
            decimateSamplesForChart(plottedSamples, maxRenderPoints)
        }
        val linePath = remember { Path() }
        val fillPath = remember { Path() }

        val axisMin: Float
        val axisMax: Float
        if (fixedRange != null) {
            axisMin = fixedRange.start
            axisMax = fixedRange.endInclusive
        } else {
            val minRaw = plottedSamples.minOrNull() ?: 0f
            val maxRaw = plottedSamples.maxOrNull() ?: 0f
            val pad = max((maxRaw - minRaw) * 0.15f, 1.0f)
            axisMin = (minRaw - pad).coerceAtLeast(0f)
            axisMax = maxRaw + pad
        }
        val range = (axisMax - axisMin).coerceAtLeast(0.01f)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.height(132.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = String.format(Locale.US, "%.0f %s", axisMax, unit),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = String.format(Locale.US, "%.0f %s", axisMin, unit),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(132.dp),
            ) {
                val width = size.width
                val height = size.height

                // Horizontal reference gridlines (top, mid, bottom)
                listOf(0.0f, 0.5f, 1.0f).forEach { fraction ->
                    val y = height * fraction
                    drawLine(
                        color = ObsidianOutlineSubtle,
                        start = Offset(0f, y),
                        end = Offset(width, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                if (displaySamples.size == 1) {
                    val norm = ((displaySamples.first() - axisMin) / range).coerceIn(0f, 1f)
                    val y = height * (1f - norm)
                    drawLine(
                        color = lineColor,
                        start = Offset(0f, y),
                        end = Offset(width, y),
                        strokeWidth = 2.5.dp.toPx(),
                    )
                    drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(width / 2f, y))
                } else {
                    linePath.reset()
                    fillPath.reset()
                    val denom = (displaySamples.size - 1).toFloat()
                    displaySamples.forEachIndexed { index, value ->
                        val x = width * (index / denom)
                        val norm = ((value - axisMin) / range).coerceIn(0f, 1f)
                        val y = height * (1f - norm)
                        if (index == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, height)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                        if (index == displaySamples.lastIndex) {
                            fillPath.lineTo(x, height)
                            fillPath.close()
                        }
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lineColor.copy(alpha = 0.28f),
                                lineColor.copy(alpha = 0.02f),
                            ),
                        ),
                    )
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "0s",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${plottedSamples.size} samples",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (durationSeconds > 0L) "${durationSeconds}s" else "End",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun decimateSamplesForChart(
    samples: List<Float>,
    maxRenderPoints: Int,
): List<Float> {
    if (samples.size <= maxRenderPoints || maxRenderPoints <= 2) return samples
    val out = ArrayList<Float>(maxRenderPoints)
    val lastIdx = samples.lastIndex
    val step = lastIdx.toDouble() / (maxRenderPoints - 1).toDouble()
    for (i in 0 until maxRenderPoints - 1) {
        out += samples[(i * step).toInt().coerceIn(0, lastIdx)]
    }
    out += samples[lastIdx]
    return out
}
