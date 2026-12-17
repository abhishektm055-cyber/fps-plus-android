package com.frameboost.app.ui.reports

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameboost.app.data.telemetry.SessionReportCsvExporter
import com.frameboost.app.domain.model.SessionReport
import com.frameboost.app.domain.repository.SessionReportRepository
import com.frameboost.app.util.DispatcherProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Game chip entry shown in Reports filter row.
 */
data class ReportGameFilterOption(
    val packageName: String,
    val displayName: String,
)

/**
 * Immutable UI state for [ReportsScreen].
 */
data class ReportsUiState(
    val isLoading: Boolean = true,
    val allReports: List<SessionReport> = emptyList(),
    val visibleReports: List<SessionReport> = emptyList(),
    val availableGames: List<ReportGameFilterOption> = emptyList(),
    val selectedGamePackage: String? = null,
    val searchQuery: String = "",
    val isCompareMode: Boolean = false,
    val selectedForCompareIds: List<Long> = emptyList(),
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
)

/**
 * ViewModel backing the [ReportsScreen] session history list, game search/filtering,
 * side-by-side comparison selection, and history CSV export.
 */
@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val sessionReportRepository: SessionReportRepository,
    private val csvExporter: SessionReportCsvExporter,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReportsUiState())
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    init {
        observeReports()
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                visibleReports = filterReports(state.allReports, query, state.selectedGamePackage),
            )
        }
    }

    fun onSelectGameFilter(packageName: String?) {
        _uiState.update { state ->
            state.copy(
                selectedGamePackage = packageName,
                visibleReports = filterReports(state.allReports, state.searchQuery, packageName),
            )
        }
    }

    fun toggleCompareMode() {
        _uiState.update { state ->
            val nextMode = !state.isCompareMode
            state.copy(
                isCompareMode = nextMode,
                selectedForCompareIds = emptyList(),
                feedbackMessage = null,
            )
        }
    }

    fun toggleSessionForCompare(reportId: Long) {
        _uiState.update { state ->
            val current = state.selectedForCompareIds
            val updated = when {
                reportId in current -> current - reportId
                current.size < 2 -> current + reportId
                else -> listOf(current[1], reportId)
            }
            state.copy(selectedForCompareIds = updated)
        }
    }

    fun exportAllHistoryCsv(context: Context) {
        val reports = _uiState.value.visibleReports
        if (reports.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "No sessions available to export.") }
            return
        }
        viewModelScope.launch {
            try {
                val uri = withContext(dispatchers.io) {
                    val csv = SessionReportCsvExporter.formatHistoryCsv(reports)
                    val fileName = "frameboost_sessions_${System.currentTimeMillis()}.csv"
                    csvExporter.writeCsvToCache(context, fileName, csv)
                }
                val launched = csvExporter.shareCsvUri(
                    context = context,
                    uri = uri,
                    subject = "FPS + Session History (${reports.size} runs)",
                )
                _uiState.update {
                    it.copy(
                        feedbackMessage = if (launched) "Exported ${reports.size} sessions to CSV." else "CSV saved to cache/exports.",
                        errorMessage = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Unable to export session history CSV.")
                }
            }
        }
    }

    private fun observeReports() {
        viewModelScope.launch {
            sessionReportRepository.observeAllReports()
                .catch { t ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = t.message ?: "Unable to read session history.",
                        )
                    }
                }
                .flowOn(dispatchers.io)
                .collect { reports ->
                    _uiState.update { state ->
                        val sorted = reports.sortedByDescending { it.startedAtMillis }
                        val games = sorted
                            .distinctBy { it.packageName }
                            .map { ReportGameFilterOption(it.packageName, it.gameName) }
                            .sortedBy { it.displayName.lowercase() }
                        val validCompareIds = state.selectedForCompareIds.filter { id ->
                            sorted.any { it.id == id }
                        }
                        state.copy(
                            isLoading = false,
                            allReports = sorted,
                            availableGames = games,
                            visibleReports = filterReports(sorted, state.searchQuery, state.selectedGamePackage),
                            selectedForCompareIds = validCompareIds,
                        )
                    }
                }
        }
    }

    companion object {
        internal fun filterReports(
            reports: List<SessionReport>,
            query: String,
            selectedGamePackage: String?,
        ): List<SessionReport> {
            val trimmed = query.trim()
            return reports.filter { r ->
                val matchesPkg = selectedGamePackage == null || r.packageName == selectedGamePackage
                val matchesQuery = trimmed.isEmpty() ||
                    r.gameName.contains(trimmed, ignoreCase = true) ||
                    r.packageName.contains(trimmed, ignoreCase = true) ||
                    r.profileUsed.displayName.contains(trimmed, ignoreCase = true) ||
                    (r.displayScaleLabel?.contains(trimmed, ignoreCase = true) == true)
                matchesPkg && matchesQuery
            }
        }
    }
}
