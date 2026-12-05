package com.associacaocamila.app.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.associacaocamila.app.data.model.ActiveSearchLog
import com.associacaocamila.app.data.model.ActiveSearchResolution
import com.associacaocamila.app.data.model.AlertSeverity
import com.associacaocamila.app.data.model.AttendanceAlert
import com.associacaocamila.app.data.repository.AttendanceRepository
import com.associacaocamila.app.data.repository.AttendanceRepositoryImpl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AlertSeverityFilter(val label: String) {
    ALL("Todos"),
    CRITICAL("Críticos (30+ dias)"),
    WARNING("Atenção"),
}

data class ActiveSearchAlertsUiState(
    val isLoading: Boolean = true,
    val isSavingLog: Boolean = false,
    val alerts: List<AttendanceAlert> = emptyList(),
    val selectedFilter: AlertSeverityFilter = AlertSeverityFilter.ALL,
    val searchQuery: String = "",
    val alertBeingHandled: AttendanceAlert? = null,
    val userMessage: String? = null,
    val errorMessage: String? = null,
) {
    val criticalCount: Int
        get() = alerts.count { it.alertLevel == AlertSeverity.CRITICAL }

    val warningCount: Int
        get() = alerts.count { it.alertLevel == AlertSeverity.WARNING }

    val filteredAlerts: List<AttendanceAlert>
        get() {
            val bySeverity = when (selectedFilter) {
                AlertSeverityFilter.ALL -> alerts
                AlertSeverityFilter.CRITICAL -> alerts.filter { it.alertLevel == AlertSeverity.CRITICAL }
                AlertSeverityFilter.WARNING -> alerts.filter { it.alertLevel == AlertSeverity.WARNING }
            }
            val query = searchQuery.trim().lowercase()
            val byQuery = if (query.isBlank()) {
                bySeverity
            } else {
                bySeverity.filter { alert ->
                    alert.studentName.lowercase().contains(query) ||
                        alert.workshopName.lowercase().contains(query) ||
                        alert.guardianName.lowercase().contains(query)
                }
            }
            return byQuery.distinctBy { "${it.workshopId}_${it.studentId}" }
        }
}

class ActiveSearchAlertsViewModel(
    private val repository: AttendanceRepository = AttendanceRepositoryImpl(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(ActiveSearchAlertsUiState())
    val uiState: StateFlow<ActiveSearchAlertsUiState> = _uiState.asStateFlow()

    init {
        loadAlerts()
    }

    fun loadAlerts() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.calculateAlertsForAllWorkshops(includeNormal = false)
                .onSuccess { alerts ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            alerts = alerts.distinctBy { a -> "${a.workshopId}_${a.studentId}" },
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.localizedMessage ?: "Erro ao calcular alertas de frequência.",
                        )
                    }
                }
        }
    }

    fun setFilter(filter: AlertSeverityFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun startHandling(alert: AttendanceAlert?) {
        _uiState.update { it.copy(alertBeingHandled = alert) }
    }

    fun registerActiveSearchLog(
        alert: AttendanceAlert,
        note: String,
        resolution: ActiveSearchResolution,
        recordedBy: String,
    ) {
        val cleanNote = note.trim()
        if (cleanNote.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Descreva a tratativa realizada antes de salvar.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingLog = true, errorMessage = null) }
            val log = ActiveSearchLog(
                studentId = alert.studentId,
                studentName = alert.studentName,
                workshopId = alert.workshopId,
                workshopName = alert.workshopName,
                note = cleanNote,
                resolutionType = resolution.name,
                recordedBy = recordedBy,
                timestamp = System.currentTimeMillis(),
            )

            repository.saveActiveSearchLog(log)
                .onSuccess {
                    _uiState.update { state ->
                        val updatedAlerts = when (resolution) {
                            ActiveSearchResolution.DISMISS -> state.alerts.filterNot {
                                it.studentId == alert.studentId && it.workshopId == alert.workshopId
                            }
                            ActiveSearchResolution.DOWNGRADE -> state.alerts.map { item ->
                                if (item.studentId == alert.studentId && item.workshopId == alert.workshopId) {
                                    item.copy(
                                        alertLevel = if (item.alertLevel == AlertSeverity.CRITICAL) {
                                            AlertSeverity.WARNING
                                        } else {
                                            item.alertLevel
                                        },
                                        lastActionNote = cleanNote,
                                    )
                                } else {
                                    item
                                }
                            }
                        }

                        state.copy(
                            isSavingLog = false,
                            alerts = updatedAlerts,
                            alertBeingHandled = null,
                            userMessage = if (resolution == ActiveSearchResolution.DISMISS) {
                                "Tratativa salva e alerta encerrado."
                            } else {
                                "Tratativa salva e alerta rebaixado para acompanhamento."
                            },
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingLog = false,
                            errorMessage = error.localizedMessage ?: "Erro ao registrar busca ativa.",
                        )
                    }
                }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(userMessage = null, errorMessage = null) }
    }
}
