package com.associacaocamila.app.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.associacaocamila.app.data.model.BeneficiaryOptions
import com.associacaocamila.app.data.model.User
import com.associacaocamila.app.data.model.UserRole
import com.associacaocamila.app.ui.theme.BackgroundLight
import com.associacaocamila.app.ui.theme.CamilaGray
import com.associacaocamila.app.ui.theme.CamilaGreen
import com.associacaocamila.app.ui.theme.CamilaGreenDark
import com.associacaocamila.app.ui.theme.CamilaOrange
import com.associacaocamila.app.util.InstitutionalReportPeriod
import com.associacaocamila.app.util.PdfGenerator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_ACTIVE_SEARCH_FAMILIES = 20

/**
 * Tela "Indicadores & CadÚnico" (exclusiva para ADMIN):
 * filtros dinâmicos, cruzamento de programas, busca ativa e acesso à ficha de cada atendido.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialIndicatorsScreen(
    currentUser: User,
    modifier: Modifier = Modifier,
    viewModel: SocialIndicatorsViewModel = viewModel(),
) {
    if (currentUser.role != UserRole.ADMIN) {
        AccessDeniedState(modifier = modifier)
        return
    }

    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var showExportDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.userMessage) {
        state.userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
    }
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
    }

    state.recordBeingEdited?.let { record ->
        BeneficiaryFormSheet(
            record = record,
            isSaving = state.isSaving,
            onDismiss = { viewModel.startEditing(null) },
            onSave = viewModel::saveProfile,
        )
    }

    if (showExportDialog) {
        InstitutionalReportPeriodDialog(
            isExporting = state.isExportingPdf,
            onDismiss = { showExportDialog = false },
            onConfirm = { selectedPeriod ->
                showExportDialog = false
                viewModel.exportInstitutionalPdf(context, selectedPeriod)
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = BackgroundLight,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!state.isLoading) {
                Surface(
                    color = Color.White,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, CamilaGray.copy(alpha = 0.14f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Button(
                            onClick = { showExportDialog = true },
                            enabled = !state.isExportingPdf,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CamilaGreen,
                                disabledContainerColor = CamilaGreen.copy(alpha = 0.55f),
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            if (state.isExportingPdf) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Gerando Relatório PDF...",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Gerar Relatório Institucional (PDF)",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = CamilaGreen)
            }
            return@Scaffold
        }

        val filtered = state.filteredRecords
        val searched = state.searchedRecords
        val cross = state.crossResult
        val families = state.activeSearchFamilies

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "header") {
                IndicatorsHeader(
                    total = state.records.size,
                    withProfile = state.withProfileCount,
                )
            }

            item(key = "filters") {
                FiltersCard(
                    state = state,
                    viewModel = viewModel,
                    resultCount = filtered.size,
                )
            }

            item(key = "distribution") {
                DistributionCard(
                    uniqueTotal = filtered.size,
                    programs = state.programDistribution(),
                    gender = state.distributionBy { it.genderLabel },
                    race = state.distributionBy { it.raceLabel },
                    socio = state.distributionBy { it.socioLabel },
                    age = state.distributionBy { it.ageBracket },
                )
            }

            item(key = "cross") {
                CrossProgramsCard(
                    programA = state.crossProgramA,
                    programB = state.crossProgramB,
                    result = cross,
                    hasDemographicFilters = state.filters.hasAny,
                    onProgramA = viewModel::setCrossProgramA,
                    onProgramB = viewModel::setCrossProgramB,
                )
            }

            item(key = "active_search") {
                ActiveSearchCard(
                    families = families,
                    onOpenRecord = viewModel::startEditing,
                )
            }

            item(key = "list_header") {
                BeneficiariesListHeader(
                    query = state.searchQuery,
                    onQueryChange = viewModel::setSearchQuery,
                    shown = searched.size,
                )
            }

            if (searched.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "Nenhum atendido encontrado com os filtros atuais.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CamilaGray,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            } else {
                items(items = searched, key = { it.id }) { record ->
                    BeneficiaryRow(record = record, onClick = { viewModel.startEditing(record) })
                }
            }
        }
    }
}

@Composable
private fun AccessDeniedState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundLight),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = CamilaGray, modifier = Modifier.size(40.dp))
            Text(
                text = "Acesso restrito à administração da ONG.",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = CamilaGray,
            )
        }
    }
}

@Composable
private fun IndicatorsHeader(total: Int, withProfile: Int) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CamilaGreen),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PieChart, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Indicadores & CadÚnico",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                    Text(
                        text = "Cadastro Único interno e cruzamento de programas",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeaderKpi("Atendidos únicos", total.toString(), Modifier.weight(1f))
                HeaderKpi("Com ficha", withProfile.toString(), Modifier.weight(1f))
                HeaderKpi("Ficha pendente", (total - withProfile).toString(), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeaderKpi(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.18f),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, CamilaGray.copy(alpha = 0.15f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (accent == CamilaGreen) CamilaGreenDark else accent,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = CamilaGray,
                        )
                    }
                }
            }
            content()
        }
    }
}

// region Filtros

@Composable
private fun FiltersCard(
    state: SocialIndicatorsUiState,
    viewModel: SocialIndicatorsViewModel,
    resultCount: Int,
) {
    SectionCard(
        title = "Filtros dinâmicos",
        icon = Icons.Default.FilterList,
        accent = CamilaGreen,
        subtitle = "$resultCount atendido(s) único(s) com os filtros atuais",
    ) {
        FilterChipRow(
            label = "Programa social",
            options = BeneficiaryOptions.PROGRAMS,
            selected = state.filters.program,
            onSelect = viewModel::setProgramFilter,
        )
        FilterChipRow(
            label = "Faixa etária",
            options = BeneficiaryOptions.AGE_BRACKETS + BeneficiaryOptions.NOT_INFORMED_AGE,
            selected = state.filters.ageBracket,
            onSelect = viewModel::setAgeFilter,
        )
        FilterChipRow(
            label = "Gênero",
            options = BeneficiaryOptions.GENDERS,
            selected = state.filters.gender,
            onSelect = viewModel::setGenderFilter,
        )
        FilterChipRow(
            label = "Raça / Cor",
            options = BeneficiaryOptions.RACES + BeneficiaryOptions.NOT_INFORMED_RACE,
            selected = state.filters.race,
            onSelect = viewModel::setRaceFilter,
        )
        FilterChipRow(
            label = "Escolaridade",
            options = BeneficiaryOptions.EDUCATION_LEVELS + BeneficiaryOptions.NOT_INFORMED_EDUCATION,
            selected = state.filters.education,
            onSelect = viewModel::setEducationFilter,
        )

        if (state.filters.hasAny) {
            TextButton(onClick = viewModel::clearFilters) {
                Icon(Icons.Default.Clear, contentDescription = null, tint = CamilaOrange, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Limpar filtros", color = CamilaOrange, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FilterChipRow(
    label: String,
    options: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = CamilaGray,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("Todos") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CamilaGreen.copy(alpha = 0.15f),
                    selectedLabelColor = CamilaGreen,
                ),
            )
            options.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { onSelect(if (selected == option) null else option) },
                    label = { Text(option) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CamilaGreen.copy(alpha = 0.15f),
                        selectedLabelColor = CamilaGreen,
                    ),
                )
            }
        }
    }
}

// endregion

// region Distribuição

@Composable
private fun DistributionCard(
    uniqueTotal: Int,
    programs: List<Pair<String, Int>>,
    gender: List<Pair<String, Int>>,
    race: List<Pair<String, Int>>,
    socio: List<Pair<String, Int>>,
    age: List<Pair<String, Int>>,
) {
    SectionCard(
        title = "Perfil dos atendidos",
        icon = Icons.Default.Groups,
        accent = CamilaGreen,
        subtitle = "Total único: $uniqueTotal pessoa(s)",
    ) {
        if (uniqueTotal == 0) {
            Text("Sem dados para exibir.", style = MaterialTheme.typography.bodyMedium, color = CamilaGray)
        } else {
            DistributionBlock(
                title = "Participação por programa (uma pessoa pode estar em vários)",
                data = programs,
                total = uniqueTotal,
                color = CamilaGreen,
            )
            DistributionBlock("Faixa etária", age, uniqueTotal, CamilaOrange)
            DistributionBlock("Gênero", gender, uniqueTotal, CamilaGreen)
            DistributionBlock("Raça / Cor", race, uniqueTotal, CamilaOrange)
            DistributionBlock("Situação socioeconômica", socio, uniqueTotal, CamilaGreen)
        }
    }
}

@Composable
private fun DistributionBlock(
    title: String,
    data: List<Pair<String, Int>>,
    total: Int,
    color: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = CamilaGray,
        )
        data.forEach { (label, count) ->
            val fraction = if (total > 0) (count.toFloat() / total).coerceIn(0f, 1f) else 0f
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(120.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(CamilaGray.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .clip(RoundedCornerShape(5.dp))
                            .background(color),
                    )
                }
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .width(36.dp)
                        .padding(start = 8.dp),
                )
            }
        }
    }
}

// endregion

// region Cruzamento

@Composable
private fun CrossProgramsCard(
    programA: String,
    programB: String,
    result: CrossResult,
    hasDemographicFilters: Boolean,
    onProgramA: (String) -> Unit,
    onProgramB: (String) -> Unit,
) {
    SectionCard(
        title = "Cruzamento rápido de programas",
        icon = Icons.Default.PieChart,
        accent = CamilaOrange,
        subtitle = if (hasDemographicFilters) {
            "Considera os filtros de faixa etária, gênero, raça e escolaridade"
        } else {
            "Selecione dois programas para comparar"
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OptionDropdown(
                label = "Programa A",
                options = BeneficiaryOptions.PROGRAMS,
                selected = programA,
                onSelected = onProgramA,
                modifier = Modifier.weight(1f),
            )
            OptionDropdown(
                label = "Programa B",
                options = BeneficiaryOptions.PROGRAMS,
                selected = programB,
                onSelected = onProgramB,
                modifier = Modifier.weight(1f),
            )
        }

        if (programA == programB) {
            Text(
                text = "Escolha programas diferentes para ver o cruzamento.",
                style = MaterialTheme.typography.bodySmall,
                color = CamilaOrange,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Total único", result.uniqueTotal.toString(), CamilaGreen, Modifier.weight(1f))
            StatTile("Em ambos", result.both.toString(), CamilaOrange, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Só $programA", result.onlyA.toString(), CamilaGray, Modifier.weight(1f))
            StatTile("Só $programB", result.onlyB.toString(), CamilaGray, Modifier.weight(1f))
        }
        Text(
            text = "O total único conta cada pessoa uma só vez (use-o para compra de kits e eventos).",
            style = MaterialTheme.typography.bodySmall,
            color = CamilaGray,
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.1f),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = color,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// endregion

// region Busca ativa

@Composable
private fun ActiveSearchCard(
    families: List<ActiveSearchFamily>,
    onOpenRecord: (BeneficiaryRecord) -> Unit,
) {
    val peopleCount = families.sumOf { it.members.size }
    SectionCard(
        title = "Busca ativa",
        icon = Icons.Default.Warning,
        accent = CamilaOrange,
        subtitle = "Recebem apenas Cesta Básica e não têm vínculo com oficinas",
    ) {
        if (families.isEmpty()) {
            Text(
                text = "Nenhuma família nesta situação. Todas as famílias com Cesta Básica têm outro vínculo.",
                style = MaterialTheme.typography.bodyMedium,
                color = CamilaGray,
            )
        } else {
            Text(
                text = "${families.size} família(s) • $peopleCount pessoa(s)",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = CamilaOrange,
            )
            families.take(MAX_ACTIVE_SEARCH_FAMILIES).forEachIndexed { index, family ->
                if (index > 0) HorizontalDivider(color = CamilaGray.copy(alpha = 0.15f))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = family.familyName,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                    family.members.forEach { member ->
                        Text(
                            text = "• ${member.name}" + (member.effectiveAge?.let { " ($it anos)" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = CamilaGray,
                            modifier = Modifier
                                .clickable { onOpenRecord(member) }
                                .padding(vertical = 2.dp),
                        )
                    }
                }
            }
            if (families.size > MAX_ACTIVE_SEARCH_FAMILIES) {
                Text(
                    text = "e mais ${families.size - MAX_ACTIVE_SEARCH_FAMILIES} família(s)…",
                    style = MaterialTheme.typography.bodySmall,
                    color = CamilaGray,
                )
            }
        }
    }
}

// endregion

// region Lista de atendidos

@Composable
private fun BeneficiariesListHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    shown: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Fichas do CadÚnico ($shown)",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = CamilaGreenDark,
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Buscar por nome do atendido ou responsável...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = CamilaGreen) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Limpar busca", tint = CamilaGray)
                    }
                }
            },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CamilaGreen,
                unfocusedBorderColor = CamilaGray.copy(alpha = 0.35f),
                cursorColor = CamilaGreen,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BeneficiaryRow(record: BeneficiaryRecord, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, CamilaGray.copy(alpha = 0.15f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = record.name,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildList {
                    record.effectiveAge?.let { add("$it anos") }
                    if (record.participant.isDependent && !record.participant.responsibleName.isNullOrBlank()) {
                        add("Dependente de ${record.participant.responsibleName}")
                    } else {
                        add("Aluno(a)")
                    }
                }.joinToString(" • ")
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = CamilaGray)

                if (record.hasProfile && record.programs.isNotEmpty()) {
                    Text(
                        text = record.programs.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = CamilaGreen,
                    )
                } else if (!record.hasProfile) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = CamilaOrange.copy(alpha = 0.12f),
                    ) {
                        Text(
                            text = "Ficha pendente",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = CamilaOrange,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Icon(Icons.Default.Edit, contentDescription = "Editar ficha", tint = CamilaGreen)
        }
    }
}

// endregion

@Composable
private fun InstitutionalReportPeriodDialog(
    isExporting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (InstitutionalReportPeriod) -> Unit,
) {
    var selectedPeriod by rememberSaveable { mutableStateOf(InstitutionalReportPeriod.MONTHLY) }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("pt-BR")) }

    AlertDialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        icon = {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(CamilaGreen.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.PictureAsPdf,
                    contentDescription = null,
                    tint = CamilaGreen,
                    modifier = Modifier.size(26.dp),
                )
            }
        },
        title = {
            Text(
                text = "Relatório Gerencial (PDF)",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = CamilaGreenDark,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Selecione o período de prestação de contas para consolidar o CadÚnico, a assiduidade e os registros de Busca Ativa:",
                    style = MaterialTheme.typography.bodySmall,
                    color = CamilaGray,
                )

                InstitutionalReportPeriod.entries.forEach { period ->
                    val (startMillis, endMillis) = remember(period) {
                        PdfGenerator.calculatePeriodRange(period)
                    }
                    val rangeLabel = "${dateFormat.format(Date(startMillis))} a ${dateFormat.format(Date(endMillis))}"
                    val isSelected = selectedPeriod == period

                    Surface(
                        onClick = { selectedPeriod = period },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) CamilaGreen.copy(alpha = 0.1f) else Color.White,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) CamilaGreen else CamilaGray.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedPeriod = period },
                                colors = RadioButtonDefaults.colors(selectedColor = CamilaGreen),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = period.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) CamilaGreenDark else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${period.description} ($rangeLabel)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CamilaGray,
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isExporting,
            ) {
                Text("Cancelar", color = CamilaGray, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedPeriod) },
                enabled = !isExporting,
                colors = ButtonDefaults.buttonColors(containerColor = CamilaGreen),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Exportar PDF", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        shape = RoundedCornerShape(20.dp),
    )
}

