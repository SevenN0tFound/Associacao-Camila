package com.associacaocamila.app.data.repository

import com.associacaocamila.app.data.model.ActiveSearchLog
import com.associacaocamila.app.data.model.ActiveSearchResolution
import com.associacaocamila.app.data.model.AlertSeverity
import com.associacaocamila.app.data.model.AttendanceAlert
import com.associacaocamila.app.data.model.AttendanceAlertCalculator
import com.associacaocamila.app.data.model.AttendanceRecord
import com.associacaocamila.app.data.model.AttendanceStatus
import com.associacaocamila.app.data.model.EligibleParticipant
import com.associacaocamila.app.data.model.InstitutionalAttendanceSummary
import com.associacaocamila.app.data.model.User
import com.associacaocamila.app.data.model.UserRole
import com.associacaocamila.app.data.model.UserStatus
import com.associacaocamila.app.data.model.Workshop
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Locale

interface AttendanceRepository {
    fun getTeacherWorkshops(teacherId: String): Flow<List<Workshop>>
    suspend fun getStudentsForWorkshop(studentIds: List<String>): Result<List<User>>
    suspend fun getParticipantsForWorkshop(participantIds: List<String>): Result<List<EligibleParticipant>>
    suspend fun saveAttendanceRecord(record: AttendanceRecord): Result<Unit>
    suspend fun getAttendanceRecordsForWorkshop(workshopId: String): Result<List<AttendanceRecord>>
    suspend fun calculateAlertsForAllWorkshops(includeNormal: Boolean = false): Result<List<AttendanceAlert>>
    suspend fun saveActiveSearchLog(log: ActiveSearchLog): Result<Unit>
    suspend fun getActiveSearchLogs(): Result<List<ActiveSearchLog>>
    suspend fun getInstitutionalAttendanceSummary(
        startMillis: Long,
        endMillis: Long,
    ): Result<InstitutionalAttendanceSummary>
}

class AttendanceRepositoryImpl(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
) : AttendanceRepository {

    private val workshopsCollection get() = firestore.collection(WORKSHOPS_COLLECTION)
    private val usersCollection get() = firestore.collection(USERS_COLLECTION)
    private val attendancesCollection get() = firestore.collection(ATTENDANCES_COLLECTION)
    private val activeSearchLogsCollection get() = firestore.collection(ACTIVE_SEARCH_LOGS_COLLECTION)

    override fun getTeacherWorkshops(teacherId: String): Flow<List<Workshop>> = callbackFlow {
        if (teacherId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val query = workshopsCollection.whereEqualTo("teacherId", teacherId)
        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            val workshops = snapshot?.documents?.mapNotNull { doc ->
                try {
                    val w = doc.toObject(Workshop::class.java)?.copy(id = doc.id)
                    val rawList = (doc.get("enrolledStudentIds") as? List<*>)
                        ?: (doc.get("studentIds") as? List<*>)
                        ?: w?.enrolledStudentIds
                        ?: emptyList<Any>()
                    val dedupedIds = rawList.filterIsInstance<String>().distinct().filter { it.isNotBlank() }
                    w?.copy(enrolledStudentIds = dedupedIds)
                } catch (e: Exception) {
                    try {
                        val rawList = (doc.get("enrolledStudentIds") as? List<*>)
                            ?: (doc.get("studentIds") as? List<*>)
                            ?: emptyList<Any>()
                        Workshop(
                            id = doc.id,
                            name = doc.getString("name").orEmpty(),
                            description = doc.getString("description").orEmpty(),
                            teacherId = doc.getString("teacherId").orEmpty(),
                            enrolledStudentIds = rawList.filterIsInstance<String>().distinct().filter { it.isNotBlank() },
                            isRegistrationOpen = doc.getBoolean("isRegistrationOpen") ?: true,
                            registrationDeadline = doc.getLong("registrationDeadline"),
                            maxCapacity = doc.getLong("maxCapacity")?.toInt() ?: 0,
                        )
                    } catch (_: Exception) {
                        null
                    }
                }
            }.orEmpty()
            trySend(workshops)
        }
        awaitClose { registration.remove() }
    }

    override suspend fun getStudentsForWorkshop(studentIds: List<String>): Result<List<User>> =
        runCatching {
            val distinctIds = studentIds.distinct().filter { it.isNotBlank() }
            if (distinctIds.isEmpty()) return@runCatching emptyList()

            // Consulta particionada para respeitar o limite de 30 IDs do whereIn do Firestore
            distinctIds.chunked(30).flatMap { chunk ->
                usersCollection
                    .whereIn(FieldPath.documentId(), chunk)
                    .get()
                    .await()
                    .documents
                    .mapNotNull { doc ->
                        try {
                            doc.toObject(User::class.java)?.copy(id = doc.id)
                        } catch (_: Exception) {
                            null
                        }
                    }
            }.distinctBy { it.id }
        }

    override suspend fun getParticipantsForWorkshop(participantIds: List<String>): Result<List<EligibleParticipant>> =
        runCatching {
            val distinctIds = participantIds.distinct().filter { it.isNotBlank() }
            if (distinctIds.isEmpty()) return@runCatching emptyList()

            val participantIdSet = distinctIds.toSet()

            // 1. Busca usuários correspondentes diretamente por ID (Alunos)
            val usersList = distinctIds.chunked(30).flatMap { chunk ->
                usersCollection
                    .whereIn(FieldPath.documentId(), chunk)
                    .get()
                    .await()
                    .documents
                    .mapNotNull { doc ->
                        try {
                            doc.toObject(User::class.java)?.copy(id = doc.id)
                        } catch (_: Exception) {
                            null
                        }
                    }
            }

            val studentParticipants = usersList.map { user ->
                EligibleParticipant(
                    id = user.id,
                    name = user.name.ifBlank { "Sem nome" },
                    isDependent = false,
                    email = user.email
                )
            }

            val foundIds = studentParticipants.map { it.id }.toSet()
            val remainingIds = participantIdSet - foundIds

            // 2. Se houver IDs não encontrados diretamente na coleção de usuários,
            // busca entre os dependentes de usuários com role RESPONSAVEL
            val dependentParticipants = if (remainingIds.isNotEmpty()) {
                val responsiblesSnapshot = usersCollection
                    .whereEqualTo("role", UserRole.RESPONSAVEL.name)
                    .whereEqualTo("status", UserStatus.APPROVED.name)
                    .get()
                    .await()

                responsiblesSnapshot.documents.flatMap { doc ->
                    val responsible = try {
                        doc.toObject(User::class.java)?.copy(id = doc.id)
                    } catch (_: Exception) {
                        null
                    } ?: return@flatMap emptyList()
                    responsible.dependents
                        .filter { it.id in remainingIds }
                        .map { dependent ->
                            EligibleParticipant(
                                id = dependent.id,
                                name = dependent.name.ifBlank { "Sem nome" },
                                isDependent = true,
                                responsibleName = responsible.name.ifBlank { "Responsável" },
                                relationship = dependent.relationship,
                                email = null
                            )
                        }
                }
            } else {
                emptyList()
            }

            // Preserva a ordem informada em distinctIds e desduplica
            val allMap = (studentParticipants + dependentParticipants).associateBy { it.id }
            distinctIds.mapNotNull { allMap[it] }.distinctBy { it.id }
        }

    override suspend fun saveAttendanceRecord(record: AttendanceRecord): Result<Unit> =
        runCatching {
            val docRef = if (record.id.isNotBlank()) {
                attendancesCollection.document(record.id)
            } else {
                attendancesCollection.document()
            }
            // Saneamento e desduplicação dos mapas de chamada antes de persistir no Firestore
            val sanitizedAttendanceMap = record.attendanceMap.filterKeys { it.isNotBlank() }
            val sanitizedStatusMap = record.statusMap.filterKeys { it.isNotBlank() }

            val recordToSave = record.copy(
                id = if (record.id.isBlank()) docRef.id else record.id,
                attendanceMap = sanitizedAttendanceMap,
                statusMap = sanitizedStatusMap
            )
            docRef.set(recordToSave).await()
        }

    override suspend fun getAttendanceRecordsForWorkshop(workshopId: String): Result<List<AttendanceRecord>> =
        runCatching {
            if (workshopId.isBlank()) return@runCatching emptyList()

            // 1. Consulta documentos na coleção padrão "attendances" por workshopId
            val primaryDocs = attendancesCollection
                .whereEqualTo("workshopId", workshopId)
                .get()
                .await()
                .documents

            // 2. Fallback de coleção: consulta também na coleção alternativa "attendance" se houver
            val alternativeDocs = try {
                firestore.collection("attendance")
                    .whereEqualTo("workshopId", workshopId)
                    .get()
                    .await()
                    .documents
            } catch (_: Exception) {
                emptyList()
            }

            // 3. Fallback de campo: caso registros antigos utilizem "turmaId"
            val turmaFallbackDocs = if (primaryDocs.isEmpty() && alternativeDocs.isEmpty()) {
                try {
                    attendancesCollection
                        .whereEqualTo("turmaId", workshopId)
                        .get()
                        .await()
                        .documents
                } catch (_: Exception) {
                    emptyList()
                }
            } else {
                emptyList()
            }

            val allDocs = (primaryDocs + alternativeDocs + turmaFallbackDocs).distinctBy { it.id }

            // Mapeia todos os documentos garantindo que presenças E faltas sejam extraídas integralmente
            allDocs.mapNotNull { doc -> parseAttendanceDocument(doc) }
        }

    override suspend fun calculateAlertsForAllWorkshops(includeNormal: Boolean): Result<List<AttendanceAlert>> =
        runCatching {
            val workshopsSnapshot = workshopsCollection.get().await()
            val workshops = workshopsSnapshot.documents.mapNotNull { doc ->
                runCatching {
                    val w = doc.toObject(Workshop::class.java)?.copy(id = doc.id)
                    val rawList = (doc.get("enrolledStudentIds") as? List<*>)
                        ?: (doc.get("studentIds") as? List<*>)
                        ?: w?.enrolledStudentIds
                        ?: emptyList<Any>()
                    val dedupedIds = rawList.filterIsInstance<String>().distinct().filter { it.isNotBlank() }
                    w?.copy(enrolledStudentIds = dedupedIds)
                }.getOrNull()
            }

            if (workshops.isEmpty()) return@runCatching emptyList()

            // Carrega alunos e responsáveis para resolver nome e telefone de contato
            val usersSnapshot = usersCollection.get().await()
            val allUsers = usersSnapshot.documents.mapNotNull { doc ->
                runCatching { doc.toObject(User::class.java)?.copy(id = doc.id) }.getOrNull()
            }

            val studentsById = allUsers
                .filter { it.role == UserRole.ALUNO }
                .associateBy { it.id }
            val guardians = allUsers.filter { it.role == UserRole.RESPONSAVEL }

            data class ContactMeta(
                val studentName: String,
                val guardianName: String,
                val guardianPhone: String,
            )

            val contactMap = mutableMapOf<String, ContactMeta>()

            // Mapeia dependentes e alunos vinculados a responsáveis
            guardians.forEach { guardian ->
                val gName = guardian.name.ifBlank { "Responsável" }
                val gPhone = guardian.phone.trim()

                guardian.associatedStudentIds
                    .filter { it.isNotBlank() }
                    .forEach { sId ->
                        val student = studentsById[sId]
                        contactMap[sId] = ContactMeta(
                            studentName = student?.name?.ifBlank { "Participante" } ?: "Participante",
                            guardianName = gName,
                            guardianPhone = gPhone.ifBlank { student?.phone?.trim().orEmpty() },
                        )
                    }

                guardian.dependents
                    .filter { it.id.isNotBlank() }
                    .forEach { dep ->
                        val existing = contactMap[dep.id]
                        contactMap[dep.id] = ContactMeta(
                            studentName = dep.name.ifBlank { existing?.studentName ?: "Participante" },
                            guardianName = gName,
                            guardianPhone = gPhone.ifBlank { existing?.guardianPhone.orEmpty() },
                        )
                    }
            }

            // Completa com alunos sem responsável vinculado
            studentsById.values.forEach { student ->
                if (!contactMap.containsKey(student.id)) {
                    contactMap[student.id] = ContactMeta(
                        studentName = student.name.ifBlank { "Participante" },
                        guardianName = "",
                        guardianPhone = student.phone.trim(),
                    )
                }
            }

            // Carrega registros de frequência das coleções suportadas
            val primaryAttendanceDocs = attendancesCollection.get().await().documents
            val altAttendanceDocs = runCatching {
                firestore.collection("attendance").get().await().documents
            }.getOrDefault(emptyList())

            val allRecordsByWorkshop = (primaryAttendanceDocs + altAttendanceDocs)
                .distinctBy { it.id }
                .mapNotNull { parseAttendanceDocument(it) }
                .filter { it.workshopId.isNotBlank() }
                .groupBy { it.workshopId }

            // Carrega tratativas registradas em active_search_logs
            val logsByKey = runCatching {
                activeSearchLogsCollection.get().await().documents.mapNotNull { doc ->
                    doc.toObject(ActiveSearchLog::class.java)?.copy(id = doc.id)
                }
            }.getOrDefault(emptyList())
                .groupBy { "${it.workshopId}_${it.studentId}" }
                .mapValues { (_, list) -> list.maxByOrNull { it.timestamp } }

            val nowMillis = System.currentTimeMillis()
            val allAlerts = mutableListOf<AttendanceAlert>()

            workshops.forEach { workshop ->
                val workshopRecords = allRecordsByWorkshop[workshop.id].orEmpty()
                val workshopFirstRecordMillis = workshopRecords.minOfOrNull { it.dateMillis }

                val studentIds = workshop.enrolledStudentIds
                    .distinct()
                    .filter { it.isNotBlank() }

                val workshopAlerts = studentIds.map { studentId ->
                    val meta = contactMap[studentId]
                    val baseAlert = AttendanceAlertCalculator.calculateAlert(
                        studentId = studentId,
                        studentName = meta?.studentName ?: "Aluno ($studentId)",
                        workshopId = workshop.id,
                        workshopName = workshop.name.ifBlank { "Oficina" },
                        guardianName = meta?.guardianName.orEmpty(),
                        guardianPhone = meta?.guardianPhone.orEmpty(),
                        records = workshopRecords,
                        workshopFirstRecordMillis = workshopFirstRecordMillis,
                        nowMillis = nowMillis,
                    )

                    val latestAbsenceMillis = workshopRecords
                        .filter { it.getParticipantStatus(studentId) == AttendanceStatus.FALTA }
                        .maxOfOrNull { it.dateMillis } ?: 0L

                    val latestLog = logsByKey["${workshop.id}_$studentId"]
                    if (latestLog != null && latestLog.timestamp >= latestAbsenceMillis) {
                        when (latestLog.resolutionType) {
                            ActiveSearchResolution.DISMISS.name -> baseAlert.copy(
                                alertLevel = AlertSeverity.NORMAL,
                                lastActionNote = latestLog.note,
                            )
                            ActiveSearchResolution.DOWNGRADE.name -> {
                                val downgradedLevel = if (baseAlert.alertLevel == AlertSeverity.CRITICAL) {
                                    AlertSeverity.WARNING
                                } else {
                                    baseAlert.alertLevel
                                }
                                baseAlert.copy(
                                    alertLevel = downgradedLevel,
                                    lastActionNote = latestLog.note,
                                )
                            }
                            else -> baseAlert.copy(lastActionNote = latestLog.note)
                        }
                    } else {
                        baseAlert
                    }
                }.distinctBy { it.studentId } // Desduplicação estrita por studentId na mesma oficina

                allAlerts.addAll(workshopAlerts)
            }

            allAlerts
                .filter { includeNormal || it.alertLevel != AlertSeverity.NORMAL }
                .sortedWith(
                    compareByDescending<AttendanceAlert> { it.alertLevel.ordinal }
                        .thenByDescending { it.daysSinceLastPresence }
                        .thenBy { it.attendanceRate }
                        .thenBy { it.studentName.lowercase() }
                )
        }

    override suspend fun saveActiveSearchLog(log: ActiveSearchLog): Result<Unit> =
        runCatching {
            require(log.studentId.isNotBlank()) { "ID do aluno não pode ser vazio." }
            require(log.workshopId.isNotBlank()) { "ID da oficina não pode ser vazio." }
            val docRef = if (log.id.isNotBlank()) {
                activeSearchLogsCollection.document(log.id)
            } else {
                activeSearchLogsCollection.document()
            }
            val logToSave = log.copy(
                id = if (log.id.isBlank()) docRef.id else log.id,
                timestamp = if (log.timestamp > 0L) log.timestamp else System.currentTimeMillis(),
            )
            docRef.set(logToSave).await()
        }

    override suspend fun getActiveSearchLogs(): Result<List<ActiveSearchLog>> =
        runCatching {
            activeSearchLogsCollection.get().await().documents
                .mapNotNull { doc ->
                    runCatching { doc.toObject(ActiveSearchLog::class.java)?.copy(id = doc.id) }.getOrNull()
                }
                .sortedByDescending { it.timestamp }
        }

    override suspend fun getInstitutionalAttendanceSummary(
        startMillis: Long,
        endMillis: Long,
    ): Result<InstitutionalAttendanceSummary> = runCatching {
        val primaryDocs = attendancesCollection.get().await().documents
        val altDocs = runCatching {
            firestore.collection("attendance").get().await().documents
        }.getOrDefault(emptyList())

        val periodRecords = (primaryDocs + altDocs)
            .distinctBy { it.id }
            .mapNotNull { parseAttendanceDocument(it) }
            .filter { it.dateMillis in startMillis..endMillis }

        var presencesCount = 0
        var absencesCount = 0
        periodRecords.forEach { record ->
            val participantIds = (record.statusMap.keys + record.attendanceMap.keys).distinct()
            participantIds.forEach { pId ->
                when (record.getParticipantStatus(pId)) {
                    AttendanceStatus.PRESENTE -> presencesCount++
                    AttendanceStatus.FALTA -> absencesCount++
                    AttendanceStatus.JUSTIFICADO -> Unit
                }
            }
        }

        val totalEvaluated = presencesCount + absencesCount
        val averageAttendanceRate = if (totalEvaluated > 0) {
            ((presencesCount.toFloat() / totalEvaluated) * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }

        val activeAlerts = calculateAlertsForAllWorkshops(includeNormal = false).getOrDefault(emptyList())
        val warningAlertsCount = activeAlerts.count { it.alertLevel == AlertSeverity.WARNING }
        val criticalAlertsCount = activeAlerts.count { it.alertLevel == AlertSeverity.CRITICAL }

        val logs = getActiveSearchLogs().getOrDefault(emptyList())
        val logsInPeriodCount = logs.count { it.timestamp in startMillis..endMillis }

        InstitutionalAttendanceSummary(
            averageAttendanceRate = averageAttendanceRate,
            totalSessionsInPeriod = periodRecords.size,
            totalPresencesInPeriod = presencesCount,
            totalAbsencesInPeriod = absencesCount,
            warningAlertsCount = warningAlertsCount,
            criticalAlertsCount = criticalAlertsCount,
            activeSearchLogsInPeriodCount = logsInPeriodCount,
            totalActiveSearchLogsCount = logs.size,
        )
    }

    private fun parseAttendanceDocument(doc: DocumentSnapshot): AttendanceRecord? {
        try {
            val parsed = doc.toObject(AttendanceRecord::class.java)?.copy(id = doc.id)
            if (parsed != null && parsed.attendanceMap.isNotEmpty()) {
                val fullStatus = parsed.statusMap.toMutableMap()
                parsed.attendanceMap.forEach { (sId, isPres) ->
                    if (!fullStatus.containsKey(sId)) {
                        fullStatus[sId] = if (isPres) "PRESENTE" else "FALTA"
                    }
                }
                return parsed.copy(statusMap = fullStatus)
            }
        } catch (_: Exception) { }

        // Fallback de deserialização manual detalhado (puxando TODOS os registros de presença e falta)
        return try {
            val dateMillis: Long = doc.getLong("dateMillis")
                ?: doc.getTimestamp("date")?.toDate()?.time
                ?: doc.getTimestamp("timestamp")?.toDate()?.time
                ?: doc.getLong("date")
                ?: runCatching {
                    doc.getString("date")?.let { str ->
                        SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).parse(str)?.time
                            ?: SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(str)?.time
                    }
                }.getOrNull()
                ?: System.currentTimeMillis()

            val attendanceMap = mutableMapOf<String, Boolean>()

            val rawMap = (doc.get("attendanceMap") as? Map<*, *>)
                ?: (doc.get("records") as? Map<*, *>)
                ?: (doc.get("frequencia") as? Map<*, *>)

            rawMap?.forEach { (k, v) ->
                val key = k?.toString() ?: return@forEach
                when (v) {
                    is Boolean -> attendanceMap[key] = v
                    is String -> attendanceMap[key] = (v.equals("PRESENTE", ignoreCase = true) || v.equals("true", ignoreCase = true))
                    is Number -> attendanceMap[key] = (v.toInt() == 1)
                    is Map<*, *> -> {
                        val presentVal = v["present"] ?: v["isPresent"] ?: v["status"]
                        val isPres = when (presentVal) {
                            is Boolean -> presentVal
                            is String -> presentVal.equals("PRESENTE", ignoreCase = true) || presentVal.equals("true", ignoreCase = true)
                            else -> true
                        }
                        attendanceMap[key] = isPres
                    }
                }
            }

            val rawList = (doc.get("records") as? List<*>) ?: (doc.get("students") as? List<*>)
            rawList?.filterIsInstance<Map<*, *>>()?.forEach { item ->
                val sId = (item["studentId"] ?: item["id"] ?: item["userId"])?.toString() ?: return@forEach
                val presentVal = item["present"] ?: item["isPresent"] ?: item["status"]
                val isPres = when (presentVal) {
                    is Boolean -> presentVal
                    is String -> presentVal.equals("PRESENTE", ignoreCase = true) || presentVal.equals("true", ignoreCase = true)
                    else -> true
                }
                attendanceMap[sId] = isPres
            }

            val singleStudentId = doc.getString("studentId") ?: doc.getString("userId")
            if (!singleStudentId.isNullOrBlank()) {
                val isPres = doc.getBoolean("present")
                    ?: doc.getBoolean("isPresent")
                    ?: (doc.getString("status")?.equals("PRESENTE", ignoreCase = true) == true)
                attendanceMap[singleStudentId] = isPres
            }

            val statusMap = mutableMapOf<String, String>()
            val rawStatus = (doc.get("statusMap") as? Map<*, *>)
            rawStatus?.forEach { (k, v) ->
                if (k != null && v != null) {
                    statusMap[k.toString()] = v.toString()
                }
            }
            attendanceMap.forEach { (sId, isPres) ->
                if (!statusMap.containsKey(sId)) {
                    statusMap[sId] = if (isPres) "PRESENTE" else "FALTA"
                }
            }

            AttendanceRecord(
                id = doc.id,
                workshopId = doc.getString("workshopId") ?: doc.getString("turmaId").orEmpty(),
                dateMillis = dateMillis,
                teacherId = doc.getString("teacherId").orEmpty(),
                attendanceMap = attendanceMap,
                statusMap = statusMap,
            )
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val WORKSHOPS_COLLECTION = "workshops"
        const val USERS_COLLECTION = "users"
        const val ATTENDANCES_COLLECTION = "attendances"
        const val ACTIVE_SEARCH_LOGS_COLLECTION = "active_search_logs"
    }
}
