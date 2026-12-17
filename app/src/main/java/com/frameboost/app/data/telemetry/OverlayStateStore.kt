package com.frameboost.app.data.telemetry

import com.frameboost.app.domain.model.OverlayMetricVisibility
import com.frameboost.app.domain.model.OverlayServiceState
import com.frameboost.app.domain.model.OverlayTelemetrySnapshot
import com.frameboost.app.domain.superboost.SuperBoostState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared singleton runtime state store coordinating [PerformanceOverlayService],
 * CSV session logging toggle, and UI / DebugScreen consumers.
 */
@Singleton
class OverlayStateStore @Inject constructor() {

    private val _serviceState = MutableStateFlow(OverlayServiceState())
    val serviceState: StateFlow<OverlayServiceState> = _serviceState.asStateFlow()

    private val _logSessionEnabled = MutableStateFlow(false)
    val logSessionEnabled: StateFlow<Boolean> = _logSessionEnabled.asStateFlow()

    fun setLogSessionEnabled(enabled: Boolean) {
        _logSessionEnabled.value = enabled
        _serviceState.update { it.copy(isLoggingSession = enabled && it.isRunning) }
    }

    fun setRunning(
        running: Boolean,
        error: String? = null,
    ) {
        _serviceState.update { current ->
            current.copy(
                isRunning = running,
                isLoggingSession = running && _logSessionEnabled.value,
                lastError = error,
            )
        }
    }

    fun updateTelemetry(
        snapshot: OverlayTelemetrySnapshot,
        isLogging: Boolean,
        csvPath: String?,
        rowCount: Int,
    ) {
        _serviceState.update {
            it.copy(
                isLoggingSession = isLogging,
                activeCsvPath = csvPath ?: it.activeCsvPath,
                loggedRowCount = rowCount,
                latestTelemetry = snapshot,
            )
        }
    }

    fun updateCsvFile(
        isLogging: Boolean,
        csvPath: String?,
        rowCount: Int,
    ) {
        _serviceState.update {
            it.copy(
                isLoggingSession = isLogging,
                activeCsvPath = csvPath ?: it.activeCsvPath,
                loggedRowCount = rowCount,
            )
        }
    }

    fun updateSuperBoost(superBoost: SuperBoostState) {
        _serviceState.update {
            it.copy(superBoost = superBoost)
        }
    }

    fun updateMetricVisibility(visibility: OverlayMetricVisibility) {
        _serviceState.update {
            it.copy(metricVisibility = visibility)
        }
    }
}
