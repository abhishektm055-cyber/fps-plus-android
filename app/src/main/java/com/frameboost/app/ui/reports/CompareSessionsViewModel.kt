package com.frameboost.app.ui.reports

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.sqrt

internal const val MIN_RELIABLE_DURATION_SECONDS: Long = 30L
internal const val MIN_RELIABLE_SAMPLES: Int = 10

/**
 * Pure statistical summary computed when comparing two [SessionReport] runs.
 */
data class SessionComparisonMetrics(
    val leftFrameTimeStdDevMs: Float?,
    val rightFrameTimeStdDevMs: Float?,
    val avgFpsDelta: Float?,
    val onePercentLowDelta: Float?,
    val maxTempDeltaCelsius: Float,
    val avgGpuLoadDeltaPercent: Float?,
    val avgRamDeltaMb: Int,
    val durationDeltaSeconds: Long,
    val conditionWarnings: List<String>,
) {
    companion object {
        fun compute(
            left: SessionReport,
            right: SessionReport,
        ): SessionComparisonMetrics {
            val warnings = mutableListOf<String>()
            if (left.packageName != right.packageName) {
                warnings += "Different games (${left.gameName} vs ${right.gameName})."
            }
            if (left.profileUsed != right.profileUsed) {
                warnings += "Different profiles (${left.profileUsed.displayName} vs ${right.profileUsed.displayName})."
            }
            val leftScale = left.displayScaleLabel ?: "1.0x"
            val rightScale = right.displayScaleLabel ?: "1.0x"
            if (leftScale != rightScale) {
                warnings += "Different display scale ($leftScale vs $rightScale)."
            }
            val leftDurationSec = (left.durationMillis / 1000L).coerceAtLeast(0L)
            val rightDurationSec = (right.durationMillis / 1000L).coerceAtLeast(0L)
            val durDiffSeconds = abs(rightDurationSec - leftDurationSec)
            val maxDurSeconds = maxOf(leftDurationSec, rightDurationSec, 1L)
            if (durDiffSeconds > 60L || durDiffSeconds.toFloat() / maxDurSeconds > 0.35f) {
                warnings += "Session lengths differ notably (${formatSessionDuration(left.durationMillis)} vs ${formatSessionDuration(right.durationMillis)})."
            }
            if (leftDurationSec < MIN_RELIABLE_DURATION_SECONDS || rightDurationSec < MIN_RELIABLE_DURATION_SECONDS) {
                warnings += "At least one session is under ${MIN_RELIABLE_DURATION_SECONDS}s (${formatSessionDuration(left.durationMillis)} vs ${formatSessionDuration(right.durationMillis)}); short runs are not reliable benchmarks."
            }
            if (!left.hasFpsData || !right.hasFpsData) {
                warnings += "FPS telemetry is unavailable in at least one session."
            }
            if (left.avgGpuLoadPercent == null || right.avgGpuLoadPercent == null) {
                warnings += "GPU load telemetry is unavailable in at least one session."
            }

            return SessionComparisonMetrics(
                leftFrameTimeStdDevMs = computeStdDev(left.frameTimeSamplesMs),
                rightFrameTimeStdDevMs = computeStdDev(right.frameTimeSamplesMs),
                avgFpsDelta = if (left.hasFpsData && right.hasFpsData) right.avgFps - left.avgFps else null,
                onePercentLowDelta = if (left.hasFpsData && right.hasFpsData) {
                    right.onePercentLowFps - left.onePercentLowFps
                } else {
                    null
                },
                maxTempDeltaCelsius = right.maxTempCelsius - left.maxTempCelsius,
                avgGpuLoadDeltaPercent = if (left.avgGpuLoadPercent != null && right.avgGpuLoadPercent != null) {
                    right.avgGpuLoadPercent - left.avgGpuLoadPercent
                } else {
                    null
                },
                avgRamDeltaMb = right.avgRamUsedMb - left.avgRamUsedMb,
                durationDeltaSeconds = rightDurationSec - leftDurationSec,
                conditionWarnings = warnings,
            )
        }

        internal fun computeStdDev(values: List<Float>): Float? {
            val finite = values.filter { it.isFinite() }
            if (finite.size < 2) return null
            val mean = finite.average()
            val variance = finite.sumOf { (it - mean) * (it - mean) } / finite.size
            return sqrt(variance).toFloat()
        }

        fun formatSignedDelta(delta: Float?, unit: String): String =
            if (delta == null || !delta.isFinite()) {
                "Unavailable"
            } else {
                val sign = if (delta >= 0f) "+" else ""
                "$sign${String.format(Locale.US, "%.1f", delta)} $unit"
            }

        fun formatSignedDurationDelta(deltaSeconds: Long): String {
            if (deltaSeconds == 0L) return "0s"
            val sign = if (deltaSeconds > 0L) "+" else "-"
            return "$sign${formatSessionDuration(abs(deltaSeconds) * 1000L)}"
        }
    }
}

/**
 * Immutable UI state for [CompareSessionsScreen].
 */
data class CompareSessionsUiState(
    val isLoading: Boolean = true,
    val leftReport: SessionReport? = null,
    val rightReport: SessionReport? = null,
    val metrics: SessionComparisonMetrics? = null,
    val errorMessage: String? = null,
)

/**
 * ViewModel loading two [SessionReport] runs and computing honest side-by-side comparison deltas.
 */
@HiltViewModel
class CompareSessionsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionReportRepository: SessionReportRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val leftId: Long = savedStateHandle.get<Long>(ARG_LEFT_ID) ?: -1L
    private val rightId: Long = savedStateHandle.get<Long>(ARG_RIGHT_ID) ?: -1L

    private val _uiState = MutableStateFlow(CompareSessionsUiState())
    val uiState: StateFlow<CompareSessionsUiState> = _uiState.asStateFlow()

    init {
        loadComparison()
    }

    fun loadComparison() {
        if (leftId <= 0L || rightId <= 0L) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "Select two saved sessions to compare.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val (left, right) = withContext(dispatchers.io) {
                    sessionReportRepository.getReportById(leftId) to
                        sessionReportRepository.getReportById(rightId)
                }
                if (left == null || right == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "One or both selected sessions no longer exist.",
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        leftReport = left,
                        rightReport = right,
                        metrics = SessionComparisonMetrics.compute(left, right),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = t.message ?: "Unable to compare sessions.",
                    )
                }
            }
        }
    }

    companion object {
        const val ARG_LEFT_ID = "leftId"
        const val ARG_RIGHT_ID = "rightId"
    }
}
