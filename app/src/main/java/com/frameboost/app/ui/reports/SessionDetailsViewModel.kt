package com.frameboost.app.ui.reports

import android.content.Context
import androidx.lifecycle.SavedStateHandle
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Immutable UI state for [SessionDetailsScreen].
 */
data class SessionDetailsUiState(
    val isLoading: Boolean = true,
    val report: SessionReport? = null,
    val showDeleteConfirm: Boolean = false,
    val deleted: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
)

/**
 * ViewModel loading a single recorded [SessionReport] for detailed charts and CSV export.
 */
@HiltViewModel
class SessionDetailsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionReportRepository: SessionReportRepository,
    private val csvExporter: SessionReportCsvExporter,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val reportId: Long = savedStateHandle.get<Long>(ARG_REPORT_ID) ?: -1L

    private val _uiState = MutableStateFlow(SessionDetailsUiState())
    val uiState: StateFlow<SessionDetailsUiState> = _uiState.asStateFlow()

    init {
        loadReport()
    }

    fun loadReport() {
        if (reportId <= 0L) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "Invalid session ID.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val found = withContext(dispatchers.io) {
                    sessionReportRepository.getReportById(reportId)
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        report = found,
                        errorMessage = if (found == null) "Session report not found." else null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = t.message ?: "Unable to load session details.",
                    )
                }
            }
        }
    }

    fun exportCsv(context: Context) {
        val report = _uiState.value.report ?: return
        viewModelScope.launch {
            try {
                val uri = withContext(dispatchers.io) {
                    val csv = SessionReportCsvExporter.formatSingleSessionCsv(report)
                    val safePkg = report.packageName.replace('.', '_')
                    val fileName = "frameboost_${safePkg}_${report.id}.csv"
                    csvExporter.writeCsvToCache(context, fileName, csv)
                }
                val shared = csvExporter.shareCsvUri(
                    context = context,
                    uri = uri,
                    subject = "FPS + Session · ${report.gameName}",
                )
                _uiState.update {
                    it.copy(
                        feedbackMessage = if (shared) "Exported session CSV." else "Saved CSV to cache/exports.",
                        errorMessage = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.message ?: "CSV export failed.") }
            }
        }
    }

    fun requestDelete() {
        _uiState.update { it.copy(showDeleteConfirm = true) }
    }

    fun dismissDelete() {
        _uiState.update { it.copy(showDeleteConfirm = false) }
    }

    fun confirmDelete() {
        val id = _uiState.value.report?.id ?: return
        _uiState.update { it.copy(showDeleteConfirm = false) }
        viewModelScope.launch {
            runCatching {
                withContext(dispatchers.io) {
                    sessionReportRepository.deleteReport(id)
                }
            }.onSuccess {
                _uiState.update { it.copy(deleted = true) }
            }.onFailure { t ->
                _uiState.update { it.copy(errorMessage = t.message ?: "Delete failed.") }
            }
        }
    }

    companion object {
        const val ARG_REPORT_ID = "reportId"
    }
}
