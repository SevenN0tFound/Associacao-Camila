package com.associacaocamila.app.data.model

/**
 * Nível de severidade de frequência para acompanhamento preventivo e Busca Ativa.
 */
enum class AlertSeverity {
    NORMAL,
    WARNING,  // Atenção - CamilaOrange (#F68A1E)
    CRITICAL, // Crítico 30+ dias ou < 50% - Vermelho
}

/**
 * Ação aplicada sobre o alerta após registro de tratativa no histórico (`active_search_logs`).
 */
enum class ActiveSearchResolution {
    DOWNGRADE, // Rebaixa alerta CRITICAL para WARNING (em acompanhamento)
    DISMISS,   // Remove o alerta ativo (tratativa concluída / falta justificada)
}

/**
 * Alerta de frequência calculado por aluno e oficina (desduplicado por studentId na mesma oficina).
 */
data class AttendanceAlert(
    val studentId: String = "",
    val studentName: String = "",
    val workshopId: String = "",
    val workshopName: String = "",
    val guardianName: String = "",
    val guardianPhone: String = "",
    val attendanceRate: Float = 100f, // percentual de presença no período (0f a 100f)
    val consecutiveAbsences: Int = 0, // faltas seguidas não justificadas
    val daysSinceLastPresence: Int = 0, // dias corridos desde a última presença (ou desde a matrícula)
    val alertLevel: AlertSeverity = AlertSeverity.NORMAL,
    val lastActionNote: String = "",
)

/**
 * Registro de tratativa de Busca Ativa / Visita Domiciliar salvo em `active_search_logs`.
 */
data class ActiveSearchLog(
    val id: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val workshopId: String = "",
    val workshopName: String = "",
    val note: String = "",
    val resolutionType: String = ActiveSearchResolution.DOWNGRADE.name,
    val recordedBy: String = "",
    val timestamp: Long = System.currentTimeMillis(),
)

/**
 * Resumo consolidado de assiduidade e busca ativa para o Relatório Gerencial Institucional (PDF).
 */
data class InstitutionalAttendanceSummary(
    val averageAttendanceRate: Float = 0f,
    val totalSessionsInPeriod: Int = 0,
    val totalPresencesInPeriod: Int = 0,
    val totalAbsencesInPeriod: Int = 0,
    val warningAlertsCount: Int = 0,
    val criticalAlertsCount: Int = 0,
    val activeSearchLogsInPeriodCount: Int = 0,
    val totalActiveSearchLogsCount: Int = 0,
)

/**
 * Motor puro de cálculo e classificação automática de frequência.
 */
object AttendanceAlertCalculator {
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L
    private const val THIRTY_DAYS_MILLIS = 30L * DAY_MILLIS

    fun calculateAlert(
        studentId: String,
        studentName: String,
        workshopId: String,
        workshopName: String,
        guardianName: String = "",
        guardianPhone: String = "",
        records: List<AttendanceRecord>,
        workshopFirstRecordMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): AttendanceAlert {
        val evaluated = records
            .filter { record ->
                record.attendanceMap.containsKey(studentId) || record.statusMap.containsKey(studentId)
            }
            .sortedBy { it.dateMillis }

        // 1. Faltas seguidas não justificadas (da chamada mais recente para trás)
        var consecutiveAbsences = 0
        for (record in evaluated.asReversed()) {
            if (record.getParticipantStatus(studentId) == AttendanceStatus.FALTA) {
                consecutiveAbsences++
            } else {
                break
            }
        }

        // 2. Taxa de presença no período (últimos 30 dias / mês; fallback para histórico da oficina)
        val periodStart = nowMillis - THIRTY_DAYS_MILLIS
        val monthRecords = evaluated.filter { it.dateMillis in periodStart..nowMillis }
        val rateSource = if (monthRecords.isNotEmpty()) monthRecords else evaluated

        var presences = 0
        var absences = 0
        for (record in rateSource) {
            when (record.getParticipantStatus(studentId)) {
                AttendanceStatus.PRESENTE -> presences++
                AttendanceStatus.FALTA -> absences++
                AttendanceStatus.JUSTIFICADO -> Unit // Falta justificada não penaliza frequência
            }
        }
        val totalEvaluated = presences + absences
        val attendanceRate = if (totalEvaluated > 0) {
            ((presences.toFloat() / totalEvaluated) * 100f).coerceIn(0f, 100f)
        } else {
            100f
        }

        // 3. Dias corridos desde a última presença (ou desde o primeiro registro da matrícula/oficina)
        val lastPresenceMillis = evaluated
            .lastOrNull { it.getParticipantStatus(studentId) == AttendanceStatus.PRESENTE }
            ?.dateMillis

        val referenceMillis = lastPresenceMillis
            ?: evaluated.firstOrNull()?.dateMillis
            ?: workshopFirstRecordMillis

        val daysSinceLastPresence = if (referenceMillis != null && nowMillis >= referenceMillis) {
            ((nowMillis - referenceMillis) / DAY_MILLIS).toInt()
        } else {
            0
        }

        // 4. Regras de Classificação Automática
        val alertLevel = when {
            daysSinceLastPresence >= 30 || (totalEvaluated > 0 && attendanceRate < 50f) ->
                AlertSeverity.CRITICAL
            consecutiveAbsences >= 2 || (totalEvaluated > 0 && attendanceRate < 75f) ->
                AlertSeverity.WARNING
            else ->
                AlertSeverity.NORMAL
        }

        return AttendanceAlert(
            studentId = studentId,
            studentName = studentName,
            workshopId = workshopId,
            workshopName = workshopName,
            guardianName = guardianName,
            guardianPhone = guardianPhone,
            attendanceRate = attendanceRate,
            consecutiveAbsences = consecutiveAbsences,
            daysSinceLastPresence = daysSinceLastPresence,
            alertLevel = alertLevel,
        )
    }
}
