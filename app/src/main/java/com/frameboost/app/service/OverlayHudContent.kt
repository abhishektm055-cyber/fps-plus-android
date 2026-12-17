package com.frameboost.app.service

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frameboost.app.domain.model.OverlayMetricVisibility
import com.frameboost.app.domain.model.OverlayServiceState
import com.frameboost.app.domain.model.OverlayTelemetrySnapshot
import com.frameboost.app.domain.model.ThermalLevel
import com.frameboost.app.domain.superboost.SuperBoostState
import com.frameboost.app.ui.theme.AmberWarning
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.FrameBoostTheme
import com.frameboost.app.ui.theme.NeonMint
import com.frameboost.app.ui.theme.ThermalRed
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Lightweight floating HUD composable rendered inside `WindowManager`.
 * Supports dragging, compact/expanded toggle, CSV logging indicator, stale FPS
 * labelling, `unavailable_reason`, separate battery/thermal rows, and Stop action.
 */
@Composable
internal fun OverlayHudContent(
    serviceState: OverlayServiceState,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDrag: (dxPx: Int, dyPx: Int) -> Unit,
    onStopClick: () -> Unit,
    onToggleSuperBoost: () -> Unit = {},
) {
    val snapshot = serviceState.latestTelemetry
    val superBoost = serviceState.superBoost
    val borderColor = when {
        snapshot?.thermalThresholdExceeded == true -> ThermalRed
        snapshot?.thermalLevel == ThermalLevel.MODERATE -> AmberWarning
        else -> ElectricCyan.copy(alpha = 0.7f)
    }

    FrameBoostTheme {
        Surface(
            modifier = Modifier
                .widthIn(min = 196.dp, max = 300.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDrag(dragAmount.x.roundToInt(), dragAmount.y.roundToInt())
                    }
                },
            shape = RoundedCornerShape(12.dp),
            color = Color(0xDD0A0E14),
            border = BorderStroke(1.dp, borderColor),
        ) {
            if (!isExpanded) {
                CompactOverlayBody(
                    snapshot = snapshot,
                    superBoost = superBoost,
                    isLogging = serviceState.isLoggingSession,
                    onToggleExpanded = onToggleExpanded,
                    onToggleSuperBoost = onToggleSuperBoost,
                    onStopClick = onStopClick,
                )
            } else {
                ExpandedOverlayBody(
                    serviceState = serviceState,
                    snapshot = snapshot,
                    superBoost = superBoost,
                    onToggleExpanded = onToggleExpanded,
                    onToggleSuperBoost = onToggleSuperBoost,
                    onStopClick = onStopClick,
                )
            }
        }
    }
}

@Composable
private fun CompactOverlayBody(
    snapshot: OverlayTelemetrySnapshot?,
    superBoost: SuperBoostState,
    isLogging: Boolean,
    onToggleExpanded: () -> Unit,
    onToggleSuperBoost: () -> Unit,
    onStopClick: () -> Unit,
) {
    val fpsText = remember(snapshot?.fps, snapshot?.isFpsStale) { formatFpsValue(snapshot) }
    val lowText = remember(snapshot?.onePercentLowFps) { formatLowFpsValue(snapshot) }
    val tempText = remember(snapshot?.batteryTempCelsius) {
        snapshot?.batteryTempCelsius?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--"
    }
    val resText = snapshot?.displayResolutionLabel ?: "--"

    Column(
        modifier = Modifier
            .clickable(onClick = onToggleExpanded)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "FPS $fpsText",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                ),
                color = fpsColor(snapshot),
            )
            Text(
                text = "1% $lowText",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                color = Color(0xFFE2E8F0),
            )
            Text(
                text = tempText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                color = if (snapshot?.thermalThresholdExceeded == true) ThermalRed else ElectricCyan,
            )
            if (isLogging) {
                Text(
                    text = "REC",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = ThermalRed,
                )
            }
            Text(
                text = if (superBoost.enabled) "SB:ON" else "SB:OFF",
                modifier = Modifier
                    .clickable(onClick = onToggleSuperBoost)
                    .padding(horizontal = 3.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                ),
                color = if (superBoost.enabled) NeonMint else Color(0xFF94A3B8),
            )
            Text(
                text = "[×]",
                modifier = Modifier
                    .clickable(onClick = onStopClick)
                    .padding(horizontal = 2.dp),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = Color(0xFF94A3B8),
            )
        }
        Text(
            text = "$resText · ${snapshot?.fpsSourceLabel ?: "unavailable"}",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            ),
            color = Color(0xFF94A3B8),
        )
    }
}

@Composable
private fun ExpandedOverlayBody(
    serviceState: OverlayServiceState,
    snapshot: OverlayTelemetrySnapshot?,
    superBoost: SuperBoostState,
    onToggleExpanded: () -> Unit,
    onToggleSuperBoost: () -> Unit,
    onStopClick: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (serviceState.isLoggingSession) "HUD · REC (${serviceState.loggedRowCount})" else "HUD · COMPACT",
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onToggleExpanded),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = ElectricCyan,
            )
            Text(
                text = if (superBoost.enabled) "[SB:ON]" else "[SB:OFF]",
                modifier = Modifier.clickable(onClick = onToggleSuperBoost),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = if (superBoost.enabled) NeonMint else Color(0xFF94A3B8),
            )
            Text(
                text = "[STOP]",
                modifier = Modifier.clickable(onClick = onStopClick),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = ThermalRed,
            )
        }

        val vis = serviceState.metricVisibility
        val fpsText = formatFpsValue(snapshot)
        val lowText = formatLowFpsValue(snapshot)
        if (vis.showFps || vis.showOnePercentLow) {
            val label = when {
                vis.showFps && vis.showOnePercentLow -> "FPS / 1%:"
                vis.showFps -> "FPS:"
                else -> "1% Low:"
            }
            val value = when {
                vis.showFps && vis.showOnePercentLow -> "$fpsText / $lowText"
                vis.showFps -> fpsText
                else -> lowText
            }
            HudLine(
                label = label,
                value = value,
                valueColor = fpsColor(snapshot),
            )
        }
        if (vis.showFrameTime) {
            val ftText = remember(snapshot?.latestFrameTimeMs) {
                snapshot?.latestFrameTimeMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--"
            }
            HudLine(label = "Frame time:", value = ftText)
        }
        HudLine(
            label = "Source:",
            value = snapshot?.fpsSourceLabel ?: "unavailable",
        )
        snapshot?.unavailableReason?.takeIf { it.isNotBlank() }?.let { reason ->
            HudLine(
                label = "Reason:",
                value = reason,
                valueColor = AmberWarning,
            )
        }
        HudLine(
            label = "FG Pkg:",
            value = snapshot?.foregroundPackage ?: "unavailable",
        )
        snapshot?.targetLayer?.takeIf { it.isNotBlank() }?.let { layer ->
            HudLine(
                label = "Layer:",
                value = layer,
            )
        }

        val displayValue = if (snapshot?.displayDensityDpi != null) {
            "${snapshot.displayResolutionLabel} @ ${snapshot.displayDensityDpi}dpi"
        } else {
            snapshot?.displayResolutionLabel ?: "unavailable"
        }
        HudLine(
            label = "Display:",
            value = displayValue,
            valueColor = ElectricCyan,
        )

        if (vis.showRam) {
            val ramText = if (snapshot?.availRamMb != null && snapshot.totalRamMb != null && snapshot.totalRamMb > 0) {
                val used = (snapshot.totalRamMb - snapshot.availRamMb).coerceAtLeast(0)
                "$used/${snapshot.totalRamMb} MB (${snapshot.availRamMb} free)"
            } else if (snapshot?.availRamMb != null) {
                "${snapshot.availRamMb} MB free"
            } else {
                "unavailable"
            }
            HudLine(label = "RAM:", value = ramText)
        }

        if (vis.showGpu) {
            val gpuValue = remember(snapshot?.gpuLoadPercent, snapshot?.gpuClockMhz) {
                when {
                    snapshot?.gpuLoadPercent != null && snapshot.gpuClockMhz != null ->
                        String.format(Locale.US, "%.0f%% @ %dMHz", snapshot.gpuLoadPercent, snapshot.gpuClockMhz)
                    snapshot?.gpuLoadPercent != null ->
                        String.format(Locale.US, "%.0f%%", snapshot.gpuLoadPercent)
                    snapshot?.gpuClockMhz != null ->
                        "load unavail @ ${snapshot.gpuClockMhz}MHz"
                    else -> "unavailable"
                }
            }
            HudLine(
                label = "GPU:",
                value = gpuValue,
                valueColor = if (snapshot?.gpuLoadPercent != null) NeonMint else AmberWarning,
            )
        }

        if (vis.showCpu) {
            val cpuClusters = snapshot?.cpuClusters
            val cpuText = remember(cpuClusters) {
                if (cpuClusters.isNullOrEmpty()) {
                    "unavailable"
                } else {
                    cpuClusters.joinToString(" | ") { cluster ->
                        val avg = cluster.avgCurrentFreqMhz?.let { "${it}MHz" } ?: "?"
                        "C${cluster.clusterIndex}:$avg"
                    }
                }
            }
            HudLine(label = "CPU:", value = cpuText)
        }

        val batText = snapshot?.batteryPercent?.let { "$it%" } ?: "unavailable"
        HudLine(
            label = "Battery:",
            value = batText,
        )

        if (vis.showBatteryTemp || vis.showThermalStatus) {
            val tempText = remember(snapshot?.batteryTempCelsius) {
                snapshot?.batteryTempCelsius?.let {
                    String.format(Locale.US, "%.1f°C", it)
                } ?: "unavailable"
            }
            val thermalLabel = snapshot?.thermalLevel?.label ?: ThermalLevel.UNAVAILABLE.label
            val thermalWithRaw = snapshot?.rawThermalStatus?.let { "$thermalLabel ($it)" } ?: thermalLabel
            val thermalRowValue = when {
                vis.showBatteryTemp && vis.showThermalStatus -> "$tempText · $thermalWithRaw"
                vis.showBatteryTemp -> tempText
                else -> thermalWithRaw
            }
            HudLine(
                label = "Thermal:",
                value = thermalRowValue,
                valueColor = if (snapshot?.thermalThresholdExceeded == true) ThermalRed else Color(0xFFE2E8F0),
            )
        }

        val lastMbText = superBoost.lastMbFreed?.let { mb ->
            if (mb > 0) "+${mb}MB" else "${mb}MB"
        } ?: "--"
        val sbStatusText = when {
            !superBoost.enabled -> "Off"
            superBoost.shizukuDisconnectedFallback -> "Shizuku lost -> Standard"
            superBoost.littleToGain -> "little to gain (${superBoost.activeIntervalSeconds}s)"
            superBoost.isLoopActive -> "${superBoost.effectiveMode.name.lowercase()} · ${superBoost.activeIntervalSeconds}s"
            else -> superBoost.statusMessage
        }
        HudLine(
            label = "SB:",
            value = "$sbStatusText | cyc=${superBoost.cyclesRun} stop=${superBoost.totalAppsStopped} last=$lastMbText",
            valueColor = when {
                superBoost.shizukuDisconnectedFallback || superBoost.littleToGain -> AmberWarning
                superBoost.enabled -> NeonMint
                else -> Color(0xFF94A3B8)
            },
        )
        if (superBoost.enabled && superBoost.skippedRestartedTooOftenCount > 0) {
            HudLine(
                label = "SB Skip:",
                value = "restarted too often=${superBoost.skippedRestartedTooOftenCount}",
                valueColor = AmberWarning,
            )
        }
    }
}

@Composable
private fun HudLine(
    label: String,
    value: String,
    valueColor: Color = Color(0xFFE2E8F0),
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            ),
            color = Color(0xFF94A3B8),
        )
        Text(
            text = value,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            ),
            color = valueColor,
        )
    }
}

private fun fpsColor(snapshot: OverlayTelemetrySnapshot?): Color = when {
    snapshot == null || snapshot.fps == null -> AmberWarning
    snapshot.isFpsStale -> AmberWarning
    else -> NeonMint
}

private fun formatFpsValue(snapshot: OverlayTelemetrySnapshot?): String = when {
    snapshot == null -> "unavailable"
    snapshot.skippedSelfMeasurement -> "skipped"
    snapshot.fps != null && snapshot.isFpsStale -> String.format(Locale.US, "%.1f stale", snapshot.fps)
    snapshot.fps != null -> String.format(Locale.US, "%.1f", snapshot.fps)
    else -> "unavailable"
}

private fun formatLowFpsValue(snapshot: OverlayTelemetrySnapshot?): String = when {
    snapshot == null -> "--"
    snapshot.skippedSelfMeasurement -> "self"
    snapshot.onePercentLowFps != null -> String.format(Locale.US, "%.1f", snapshot.onePercentLowFps)
    else -> "--"
}
