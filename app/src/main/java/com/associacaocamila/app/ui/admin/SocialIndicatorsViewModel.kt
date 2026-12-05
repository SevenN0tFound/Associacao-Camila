package com.associacaocamila.app.ui.admin

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.associacaocamila.app.data.model.BeneficiaryOptions
import com.associacaocamila.app.data.model.BeneficiaryProfile
import com.associacaocamila.app.data.model.InstitutionalAttendanceSummary
import com.associacaocamila.app.data.repository.AttendanceRepository
import com.associacaocamila.app.data.repository.AttendanceRepositoryImpl
import com.associacaocamila.app.data.repository.BeneficiaryParticipant
import com.associacaocamila.app.data.repository.BeneficiaryRepository
import com.associacaocamila.app.data.repository.BeneficiaryRepositoryImpl
import com.associacaocamila.app.util.InstitutionalReportData
import com.associacaocamila.app.util.InstitutionalReportPeriod
import com.associacaocamila.app.util.PdfGenerator
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Atendido consolidado: participante + ficha do CadÚnico (se existir) + vínculo com oficinas. */
data class BeneficiaryRecord(
    val participant: BeneficiaryParticipant,
    val profile: BeneficiaryProfile?,
    val workshopCount: Int,
) {
    val id: String get() = participant.id
    val name: String get() = participant.name
    val hasProfile: Boolean get() = profile != null

    val programs: List<String> get() = profile?.enrolledPrograms.orEmpty()

    val effectiveBirthDate: String
        get() = profile?.birthDate?.takeIf { it.isNotBlank() } ?: participant.birthDate

    val effectiveAge: Int?
        get() = BeneficiaryOptions.calculateAge(effectiveBirthDate)
            ?: profile?.age?.takeIf { it > 0 }

    val ageBracket: String get() = BeneficiaryOptions.ageBracketOf(effectiveAge)
    val genderLabel: String
        get() = profile?.gender?.ifBlank { null } ?: BeneficiaryOptions.NOT_INFORMED_GENDER
    val raceLabel: String
        get() = profile?.race?.ifBlank { null } ?: BeneficiaryOptions.NOT_INFORMED_RACE
    val socioLabel: String
        get() = profile?.socioeconomicStatus?.ifBlank { null } ?: BeneficiaryOptions.NOT_INFORMED_SOCIO
    val educationLabel: String
        get() = profile?.educationLevel?.ifBlank { null } ?: BeneficiaryOptions.NOT_INFORMED_EDUCATION
}

/** Filtros dinâmicos. `null` significa "Todos". */
data class SocialFilters(
    val program: String? = null,
    val ageBracket: String? = null,
    val gender: String? = null,
    val race: String? = null,
    val education: String? = null,
) {
    val hasAny: Boolean
        get() = program != null || ageBracket != null || gender != null || race != null || education != null
}

data class CrossResult(
    val programA: String,
    val programB: String,
    val uniqueTotal: Int,
    val both: Int,
    val onlyA: Int,
    val onlyB: Int,
)

/** Família que recebe somente Cesta Básica e não possui vínculo com oficinas (busca ativa). */
data class ActiveSearchFamily(
    val familyKey: String,
    val familyName: String,
    val members: List<BeneficiaryRecord>,
)

data class SocialIndicatorsUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isExportingPdf: Boolean = false,
    val records: List<BeneficiaryRecord> = emptyList(),
    val filters: SocialFilters = SocialFilters(),
    val searchQuery: String = "",
    val crossProgramA: String = BeneficiaryOptions.PROGRAMS[0],
    val crossProgramB: String = BeneficiaryOptions.PROGRAMS[1],
    val recordBeingEdited: BeneficiaryRecord? = null,
    val userMessage: String? = null,
    val errorMessage: String? = null,
) {
    /** Registros que atendem a todos os filtros (programa + demográficos). */
    val filteredRecords: List<BeneficiaryRecord>
        get() = records.filter { matchesDemographics(it, filters) && matchesProgram(it, filters.program) }

    /** Registros filtrados apenas por critérios demográficos (usado no cruzamento e na busca ativa). */
    val demographicRecords: List<BeneficiaryRecord>
        get() = records.filter { matchesDemographics(it, filters) }

    val searchedRecords: List<BeneficiaryRecord>
        get() {
            val query = searchQuery.trim().lowercase()
            return if (query.isBlank()) {
                filteredRecords
            } else {
                filteredRecords.filter {
                    it.name.lowercase().contains(query) ||
                        it.participant.responsibleName?.lowercase()?.contains(query) == true
                }
            }
        }

    val withProfileCount: Int get() = records.count { it.hasProfile }

    val crossResult: CrossResult
        get() {
            val a = demographicRecords.filter { crossProgramA in it.programs }.map { it.id }.toSet()
            val b = demographicRecords.filter { crossProgramB in it.programs }.map { it.id }.toSet()
            // Conjuntos de IDs: cada pessoa é contada uma única vez
            val union = a + b
            val both = a intersect b
            return CrossResult(
                programA = crossProgramA,
                programB = crossProgramB,
                uniqueTotal = union.size,
                both = both.size,
                onlyA = (a - b).size,
                onlyB = (b - a).size,
            )
        }

    val activeSearchFamilies: List<ActiveSearchFamily>
        get() = demographicRecords
            .filter { record ->
                record.programs.toSet() == setOf(BeneficiaryOptions.PROGRAM_CESTA_BASICA) &&
                    record.workshopCount == 0
            }
            .groupBy { it.participant.familyKey }
            .map { (key, members) ->
                ActiveSearchFamily(
                    familyKey = key,
                    familyName = members.first().participant.familyName,
                    members = members.sortedBy { it.name.lowercase() },
                )
            }
            .sortedBy { it.familyName.lowercase() }

    fun distributionBy(selector: (BeneficiaryRecord) -> String): List<Pair<String, Int>> =
        filteredRecords
            .groupBy(selector)
            .map { (label, list) -> label to list.size }
            .sortedByDescending { it.second }

    /** Participação por programa. Uma pessoa pode aparecer em vários programas; o total único vem de [filteredRecords]. */
    fun programDistribution(): List<Pair<String, Int>> =
        BeneficiaryOptions.PROGRAMS.map { program ->
            program to filteredRecords.count { program in it.programs }
        }

    private fun matchesProgram(record: BeneficiaryRecord, program: String?): Boolean =
        program == null || program in record.programs

    private fun matchesDemographics(record: BeneficiaryRecord, f: SocialFilters): Boolean =
        (f.ageBracket == null || record.ageBracket == f.ageBracket) &&
            (f.gender == null || record.genderLabel == f.gender) &&
            (f.race == null || record.raceLabel == f.race) &&
            (f.education == null || record.educationLabel == f.education)
}

class SocialIndicatorsViewModel(
    private val repository: BeneficiaryRepository = BeneficiaryRepositoryImpl(),
    private val attendanceRepository: AttendanceRepository = AttendanceRepositoryImpl(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(SocialIndicatorsUiState())
    val uiState: StateFlow<SocialIndicatorsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            val participantsDeferred = async { repository.loadParticipants() }
            val profilesDeferred = async { repository.loadProfiles() }
            val enrollmentsDeferred = async { repository.loadWorkshopEnrollmentCounts() }

            val participantsResult = participantsDeferred.await()
            val profilesResult = profilesDeferred.await()
            val enrollmentsResult = enrollmentsDeferred.await()

            val participants = participantsResult.getOrElse { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.localizedMessage ?: "Erro ao carregar atendidos.",
                    )
                }
                return@launch
            }
            val profiles = profilesResult.getOrDefault(emptyMap())
            val enrollments = enrollmentsResult.getOrDefault(emptyMap())

            _uiState.update {
                it.copy(
                    isLoading = false,
                    records = buildRecords(participants, profiles, enrollments),
                    errorMessage = profilesResult.exceptionOrNull()?.localizedMessage
                        ?: enrollmentsResult.exceptionOrNull()?.localizedMessage,
                )
            }
        }
    }

    private fun buildRecords(
        participants: List<BeneficiaryParticipant>,
        profiles: Map<String, BeneficiaryProfile>,
        enrollments: Map<String, Int>,
    ): List<BeneficiaryRecord> =
        participants
            .distinctBy { it.id }
            .map { p ->
                BeneficiaryRecord(
                    participant = p,
                    profile = profiles[p.id],
                    workshopCount = enrollments[p.id] ?: 0,
                )
            }

    fun setProgramFilter(value: String?) = updateFilters { it.copy(program = value) }
    fun setAgeFilter(value: String?) = updateFilters { it.copy(ageBracket = value) }
    fun setGenderFilter(value: String?) = updateFilters { it.copy(gender = value) }
    fun setRaceFilter(value: String?) = updateFilters { it.copy(race = value) }
    fun setEducationFilter(value: String?) = updateFilters { it.copy(education = value) }
    fun clearFilters() = updateFilters { SocialFilters() }

    private fun updateFilters(transform: (SocialFilters) -> SocialFilters) {
        _uiState.update { it.copy(filters = transform(it.filters)) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setCrossProgramA(program: String) {
        _uiState.update { it.copy(crossProgramA = program) }
    }

    fun setCrossProgramB(program: String) {
        _uiState.update { it.copy(crossProgramB = program) }
    }

    fun startEditing(record: BeneficiaryRecord?) {
        _uiState.update { it.copy(recordBeingEdited = record) }
    }

    fun saveProfile(profile: BeneficiaryProfile) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            repository.saveProfile(profile)
                .onSuccess {
                    _uiState.update { state ->
                        val updated = state.records.map { record ->
                            if (record.id == profile.userId) record.copy(profile = profile) else record
                        }
                        state.copy(
                            isSaving = false,
                            records = updated,
                            recordBeingEdited = null,
                            userMessage = "Ficha do CadÚnico salva com sucesso!",
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            errorMessage = error.localizedMessage ?: "Falha ao salvar a ficha. Tente novamente.",
                        )
                    }
                }
        }
    }

    fun exportInstitutionalPdf(
        context: Context,
        period: InstitutionalReportPeriod,
    ) {
        val currentState = _uiState.value
        if (currentState.isExportingPdf) return

        viewModelScope.launch {
            _uiState.update { it.copy(isExportingPdf = true, errorMessage = null) }

            val (startMillis, endMillis) = PdfGenerator.calculatePeriodRange(period)
            val attendanceSummary = attendanceRepository
                .getInstitutionalAttendanceSummary(startMillis, endMillis)
                .getOrElse {
                    InstitutionalAttendanceSummary()
                }

            // Garante contagem única por ID individual no relatório gerencial (Bloco 1)
            val uniqueRecords = currentState.records.distinctBy { it.id }
            val withProfileCount = uniqueRecords.count { it.hasProfile }

            val programDistribution = BeneficiaryOptions.PROGRAMS.map { program ->
                program to uniqueRecords.count { program in it.programs }
            }

            val ageOrder = BeneficiaryOptions.AGE_BRACKETS + BeneficiaryOptions.NOT_INFORMED_AGE
            val ageDistribution = ageOrder
                .map { bracket -> bracket to uniqueRecords.count { it.ageBracket == bracket } }
                .filter { it.second > 0 }
                .ifEmpty { ageOrder.map { it to 0 } }

            val genderDistribution = BeneficiaryOptions.GENDERS
                .map { gender -> gender to uniqueRecords.count { it.genderLabel == gender } }
                .filter { it.second > 0 }
                .ifEmpty { BeneficiaryOptions.GENDERS.map { it to 0 } }

            val reportData = InstitutionalReportData(
                period = period,
                startMillis = startMillis,
                endMillis = endMillis,
                totalUniqueBeneficiaries = uniqueRecords.size,
                withProfileCount = withProfileCount,
                programDistribution = programDistribution,
                ageDistribution = ageDistribution,
                genderDistribution = genderDistribution,
                attendanceSummary = attendanceSummary,
            )

            runCatching {
                PdfGenerator.generateInstitutionalReportPdf(context, reportData)
            }.onSuccess { file ->
                _uiState.update {
                    it.copy(
                        isExportingPdf = false,
                        userMessage = "Relatório Gerencial (${period.label}) gerado com sucesso!",
                    )
                }
                PdfGenerator.sharePdf(context, file)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isExportingPdf = false,
                        errorMessage = "Erro ao gerar relatório PDF: ${error.localizedMessage}",
                    )
                }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(userMessage = null, errorMessage = null) }
    }
}
