package com.associacaocamila.app.data.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Ficha do CadÚnico interno da ONG, vinculada ao [userId] do atendido
 * (ALUNO com conta própria ou Dependente de um RESPONSAVEL).
 *
 * O documento é salvo na coleção "beneficiary_profiles" usando o próprio [userId]
 * como ID, o que garante que cada indivíduo exista uma única vez, mesmo que
 * participe de vários programas sociais.
 */
data class BeneficiaryProfile(
    val userId: String = "",
    val birthDate: String = "",
    val age: Int = 0,
    val gender: String = "", // "Masculino", "Feminino", "Outro", "Não informado"
    val race: String = "", // "Branca", "Preta", "Parda", "Amarela", "Indígena"
    val socioeconomicStatus: String = "", // "Extrema Pobreza", "Baixa Renda", "Vulnerabilidade Moderada", "Estável"
    val educationLevel: String = "",
    val isStudying: Boolean = true,
    val schoolName: String = "",
    val enrolledPrograms: List<String> = emptyList(), // Ex: ["SCFV", "Famílias Fortes", "Cesta Básica"]
    val updatedAt: Long = System.currentTimeMillis(),
) {
    /** Converte para Map explícito (evita ambiguidade do mapeador JavaBean com propriedades "isXxx"). */
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "birthDate" to birthDate.trim(),
        "age" to age,
        "gender" to gender,
        "race" to race,
        "socioeconomicStatus" to socioeconomicStatus,
        "educationLevel" to educationLevel,
        "isStudying" to isStudying,
        "schoolName" to schoolName.trim(),
        "enrolledPrograms" to enrolledPrograms.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
        "updatedAt" to updatedAt,
    )

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun fromFirestoreMap(userId: String, data: Map<String, Any?>): BeneficiaryProfile = BeneficiaryProfile(
            userId = userId,
            birthDate = data["birthDate"] as? String ?: "",
            age = (data["age"] as? Number)?.toInt() ?: 0,
            gender = data["gender"] as? String ?: "",
            race = data["race"] as? String ?: "",
            socioeconomicStatus = data["socioeconomicStatus"] as? String ?: "",
            educationLevel = data["educationLevel"] as? String ?: "",
            isStudying = data["isStudying"] as? Boolean ?: true,
            schoolName = data["schoolName"] as? String ?: "",
            enrolledPrograms = (data["enrolledPrograms"] as? List<*>)
                ?.filterIsInstance<String>()
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                .orEmpty(),
            updatedAt = (data["updatedAt"] as? Number)?.toLong() ?: 0L,
        )
    }
}

/** Opções oficiais dos seletores do CadÚnico e dos filtros de indicadores. */
object BeneficiaryOptions {
    const val NOT_INFORMED_GENDER = "Não informado"
    const val NOT_INFORMED_RACE = "Não informada"
    const val NOT_INFORMED_SOCIO = "Não informada"
    const val NOT_INFORMED_EDUCATION = "Não informada"
    const val NOT_INFORMED_AGE = "Não informada"

    const val PROGRAM_CESTA_BASICA = "Cesta Básica"

    val GENDERS = listOf("Masculino", "Feminino", "Outro", NOT_INFORMED_GENDER)
    val RACES = listOf("Branca", "Preta", "Parda", "Amarela", "Indígena")
    val SOCIOECONOMIC = listOf("Extrema Pobreza", "Baixa Renda", "Vulnerabilidade Moderada", "Estável")
    val EDUCATION_LEVELS = listOf(
        "Educação Infantil",
        "Ensino Fundamental I",
        "Ensino Fundamental II",
        "Ensino Médio",
        "Ensino Técnico / Superior",
        "EJA",
        "Sem escolaridade",
    )
    val PROGRAMS = listOf("SCFV", "Famílias Fortes", PROGRAM_CESTA_BASICA, "Viva Leite", "Inclusão Digital")
    val AGE_BRACKETS = listOf("0 a 5", "6 a 11", "12 a 17", "18 a 29", "30 a 59", "60+")

    fun ageBracketOf(age: Int?): String = when {
        age == null || age < 0 -> NOT_INFORMED_AGE
        age <= 5 -> "0 a 5"
        age <= 11 -> "6 a 11"
        age <= 17 -> "12 a 17"
        age <= 29 -> "18 a 29"
        age <= 59 -> "30 a 59"
        else -> "60+"
    }

    /**
     * Calcula a idade a partir de datas "dd/MM/yyyy" ou "yyyy-MM-dd".
     * Retorna null quando a data é vazia, inválida ou futura.
     */
    fun calculateAge(birthDate: String, now: Calendar = Calendar.getInstance()): Int? {
        val text = birthDate.trim()
        if (text.isBlank()) return null
        val patterns = listOf("dd/MM/yyyy", "yyyy-MM-dd")
        val parsed = patterns.firstNotNullOfOrNull { pattern ->
            runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(text)
            }.getOrNull()
        } ?: return null
        val birth = Calendar.getInstance().apply { time = parsed }
        var age = now.get(Calendar.YEAR) - birth.get(Calendar.YEAR)
        if (now.get(Calendar.DAY_OF_YEAR) < birth.get(Calendar.DAY_OF_YEAR)) age--
        return age.takeIf { it in 0..120 }
    }
}
