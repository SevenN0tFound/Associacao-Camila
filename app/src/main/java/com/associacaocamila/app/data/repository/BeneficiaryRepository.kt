package com.associacaocamila.app.data.repository

import com.associacaocamila.app.data.model.BeneficiaryProfile
import com.associacaocamila.app.data.model.User
import com.associacaocamila.app.data.model.UserRole
import com.associacaocamila.app.data.model.UserStatus
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Pessoa atendida pela ONG (ALUNO com conta própria ou Dependente de um RESPONSAVEL).
 * O [id] é único em toda a lista, evitando contagem duplicada.
 */
data class BeneficiaryParticipant(
    val id: String,
    val name: String,
    val birthDate: String = "",
    val isDependent: Boolean = false,
    val responsibleId: String? = null,
    val responsibleName: String? = null,
) {
    /** Chave da família: o responsável quando existir; caso contrário a própria pessoa. */
    val familyKey: String get() = responsibleId ?: id
    val familyName: String get() = responsibleName ?: name
}

interface BeneficiaryRepository {
    suspend fun loadParticipants(): Result<List<BeneficiaryParticipant>>
    suspend fun loadProfiles(): Result<Map<String, BeneficiaryProfile>>

    /** Retorna participantId -> quantidade de oficinas em que está matriculado. */
    suspend fun loadWorkshopEnrollmentCounts(): Result<Map<String, Int>>
    suspend fun saveProfile(profile: BeneficiaryProfile): Result<Unit>
}

class BeneficiaryRepositoryImpl(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
) : BeneficiaryRepository {

    private val usersCollection get() = firestore.collection(USERS_COLLECTION)

    override suspend fun loadParticipants(): Result<List<BeneficiaryParticipant>> = runCatching {
        val students = usersCollection
            .whereEqualTo("role", UserRole.ALUNO.name)
            .whereEqualTo("status", UserStatus.APPROVED.name)
            .get()
            .await()
            .documents
            .mapNotNull { doc ->
                runCatching { doc.toObject(User::class.java)?.copy(id = doc.id) }.getOrNull()
            }

        val guardians = usersCollection
            .whereEqualTo("role", UserRole.RESPONSAVEL.name)
            .whereEqualTo("status", UserStatus.APPROVED.name)
            .get()
            .await()
            .documents
            .mapNotNull { doc ->
                runCatching { doc.toObject(User::class.java)?.copy(id = doc.id) }.getOrNull()
            }

        // Vínculo aluno -> responsável (por ID de dependente ou de aluno associado)
        val guardianByMemberId = mutableMapOf<String, User>()
        guardians.forEach { guardian ->
            guardian.associatedStudentIds.filter { it.isNotBlank() }.forEach { guardianByMemberId[it] = guardian }
            guardian.dependents.filter { it.id.isNotBlank() }.forEach { guardianByMemberId[it.id] = guardian }
        }

        val studentParticipants = students.map { student ->
            val guardian = guardianByMemberId[student.id]
            BeneficiaryParticipant(
                id = student.id,
                name = student.name.ifBlank { "Sem nome" },
                birthDate = student.birthDate,
                isDependent = guardian != null,
                responsibleId = guardian?.id,
                responsibleName = guardian?.name?.ifBlank { "Responsável" },
            )
        }

        val studentIds = students.map { it.id }.toSet()
        val studentNames = students.map { it.name.trim().lowercase() }.filter { it.isNotBlank() }.toSet()

        // Dependentes que ainda não possuem conta própria de ALUNO
        val dependentParticipants = guardians.flatMap { guardian ->
            guardian.dependents
                .filter { dep ->
                    dep.id.isNotBlank() &&
                        dep.id !in studentIds &&
                        dep.name.trim().lowercase() !in studentNames
                }
                .map { dep ->
                    BeneficiaryParticipant(
                        id = dep.id,
                        name = dep.name.ifBlank { "Sem nome" },
                        birthDate = dep.birthDate,
                        isDependent = true,
                        responsibleId = guardian.id,
                        responsibleName = guardian.name.ifBlank { "Responsável" },
                    )
                }
        }

        // Garantia final: cada indivíduo aparece uma única vez
        (studentParticipants + dependentParticipants)
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
    }

    override suspend fun loadProfiles(): Result<Map<String, BeneficiaryProfile>> = runCatching {
        firestore.collection(PROFILES_COLLECTION)
            .get()
            .await()
            .documents
            .mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                doc.id to BeneficiaryProfile.fromFirestoreMap(doc.id, data)
            }
            .toMap()
    }

    override suspend fun loadWorkshopEnrollmentCounts(): Result<Map<String, Int>> = runCatching {
        val counts = mutableMapOf<String, Int>()
        firestore.collection(WORKSHOPS_COLLECTION)
            .get()
            .await()
            .documents
            .forEach { doc ->
                val ids = (doc.get("enrolledStudentIds") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    .orEmpty()
                ids.forEach { id -> counts[id] = (counts[id] ?: 0) + 1 }
            }
        counts
    }

    override suspend fun saveProfile(profile: BeneficiaryProfile): Result<Unit> = runCatching {
        require(profile.userId.isNotBlank()) { "ID do atendido não pode ser vazio." }
        // Documento com ID = userId: reescrever a ficha nunca cria uma segunda pessoa.
        firestore.collection(PROFILES_COLLECTION)
            .document(profile.userId)
            .set(profile.copy(updatedAt = System.currentTimeMillis()).toFirestoreMap())
            .await()
    }

    private companion object {
        const val USERS_COLLECTION = "users"
        const val WORKSHOPS_COLLECTION = "workshops"
        const val PROFILES_COLLECTION = "beneficiary_profiles"
    }
}
