package com.associacaocamila.app.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.associacaocamila.app.data.model.BeneficiaryOptions
import com.associacaocamila.app.data.model.BeneficiaryProfile
import com.associacaocamila.app.ui.theme.CamilaGray
import com.associacaocamila.app.ui.theme.CamilaGreen
import com.associacaocamila.app.ui.theme.CamilaGreenDark
import com.associacaocamila.app.ui.theme.CamilaOrange

/**
 * Ficha completa do CadÚnico interno (exclusiva para ADMIN).
 * Pode ser aberta para qualquer atendido (aluno ou dependente) da lista de [BeneficiaryRecord].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BeneficiaryFormSheet(
    record: BeneficiaryRecord,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (BeneficiaryProfile) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initial = record.profile

    var birthDate by remember(record.id) { mutableStateOf(record.effectiveBirthDate) }
    var gender by remember(record.id) { mutableStateOf(initial?.gender.orEmpty()) }
    var race by remember(record.id) { mutableStateOf(initial?.race.orEmpty()) }
    var socio by remember(record.id) { mutableStateOf(initial?.socioeconomicStatus.orEmpty()) }
    var education by remember(record.id) { mutableStateOf(initial?.educationLevel.orEmpty()) }
    var isStudying by remember(record.id) { mutableStateOf(initial?.isStudying ?: true) }
    var schoolName by remember(record.id) { mutableStateOf(initial?.schoolName.orEmpty()) }
    val programs = remember(record.id) {
        mutableStateListOf<String>().apply { addAll(initial?.enrolledPrograms.orEmpty().distinct()) }
    }

    val computedAge = BeneficiaryOptions.calculateAge(birthDate)
    val birthDateInvalid = birthDate.isNotBlank() && computedAge == null && birthDate.length >= 10

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Cabeçalho
            Column {
                Text(
                    text = "Ficha CadÚnico",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = CamilaGreenDark,
                )
                Text(
                    text = record.participant.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    text = if (record.participant.isDependent && !record.participant.responsibleName.isNullOrBlank()) {
                        "Dependente de ${record.participant.responsibleName}"
                    } else {
                        "Aluno(a)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = CamilaGray,
                )
            }

            HorizontalDivider(color = CamilaGray.copy(alpha = 0.2f))

            // Data de nascimento e idade
            FormSectionTitle("Dados pessoais")
            OutlinedTextField(
                value = birthDate,
                onValueChange = { birthDate = formatBirthDateInput(it) },
                label = { Text("Data de nascimento (dd/mm/aaaa)") },
                singleLine = true,
                isError = birthDateInvalid,
                supportingText = {
                    when {
                        birthDateInvalid -> Text("Data inválida")
                        computedAge != null -> Text("Idade: $computedAge ano(s)")
                        else -> Text("Informe a data para calcular a idade automaticamente")
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = formFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // Gênero (FilterChips)
            FormSectionTitle("Gênero")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BeneficiaryOptions.GENDERS.forEach { option ->
                    FilterChip(
                        selected = gender == option,
                        onClick = { gender = if (gender == option) "" else option },
                        label = { Text(option) },
                        colors = chipColors(),
                    )
                }
            }

            // Raça / Cor (Dropdown)
            OptionDropdown(
                label = "Raça / Cor",
                options = BeneficiaryOptions.RACES,
                selected = race,
                onSelected = { race = it },
            )

            // Escolaridade (Dropdown)
            FormSectionTitle("Educação")
            OptionDropdown(
                label = "Escolaridade",
                options = BeneficiaryOptions.EDUCATION_LEVELS,
                selected = education,
                onSelected = { education = it },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Está estudando atualmente?",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Switch(
                    checked = isStudying,
                    onCheckedChange = { isStudying = it },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = CamilaGreen,
                        checkedThumbColor = Color.White,
                    ),
                )
            }

            OutlinedTextField(
                value = schoolName,
                onValueChange = { schoolName = it },
                label = { Text("Nome da escola") },
                singleLine = true,
                enabled = isStudying,
                colors = formFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // Situação socioeconômica (FilterChips)
            FormSectionTitle("Situação socioeconômica")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BeneficiaryOptions.SOCIOECONOMIC.forEach { option ->
                    FilterChip(
                        selected = socio == option,
                        onClick = { socio = if (socio == option) "" else option },
                        label = { Text(option) },
                        colors = chipColors(accent = CamilaOrange),
                    )
                }
            }

            // Programas sociais (Checkboxes)
            FormSectionTitle("Programas sociais em que participa")
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = CamilaGreen.copy(alpha = 0.05f),
                border = BorderStroke(1.dp, CamilaGreen.copy(alpha = 0.2f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    BeneficiaryOptions.PROGRAMS.forEach { program ->
                        val checked = program in programs
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked && program !in programs) programs.add(program)
                                    if (!isChecked) programs.remove(program)
                                },
                                colors = CheckboxDefaults.colors(checkedColor = CamilaGreen),
                            )
                            Text(text = program, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            Text(
                text = "A pessoa é contada uma única vez nos indicadores, mesmo participando de vários programas.",
                style = MaterialTheme.typography.bodySmall,
                color = CamilaGray,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    onSave(
                        BeneficiaryProfile(
                            userId = record.id,
                            birthDate = birthDate.trim(),
                            age = computedAge ?: 0,
                            gender = gender,
                            race = race,
                            socioeconomicStatus = socio,
                            educationLevel = education,
                            isStudying = isStudying,
                            schoolName = if (isStudying) schoolName.trim() else "",
                            enrolledPrograms = programs.distinct(),
                        ),
                    )
                },
                enabled = !isSaving && !birthDateInvalid,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CamilaGreen,
                    disabledContainerColor = CamilaGreen.copy(alpha = 0.5f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Icon(imageVector = Icons.Default.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Salvar ficha", fontWeight = FontWeight.Bold)
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Cancelar", color = CamilaGray)
            }
        }
    }
}

@Composable
private fun FormSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = CamilaGreenDark,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OptionDropdown(
    label: String,
    options: List<String>,
    selected: String,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Selecione",
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = formFieldColors(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** Mantém apenas dígitos e aplica a máscara dd/MM/yyyy. */
internal fun formatBirthDateInput(raw: String): String {
    val digits = raw.filter { it.isDigit() }.take(8)
    return buildString {
        digits.forEachIndexed { index, c ->
            if (index == 2 || index == 4) append('/')
            append(c)
        }
    }
}

@Composable
private fun formFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CamilaGreen,
    unfocusedBorderColor = CamilaGray.copy(alpha = 0.35f),
    focusedLabelColor = CamilaGreen,
    cursorColor = CamilaGreen,
)

@Composable
private fun chipColors(accent: Color = CamilaGreen) = FilterChipDefaults.filterChipColors(
    selectedContainerColor = accent.copy(alpha = 0.15f),
    selectedLabelColor = accent,
)
