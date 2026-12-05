package com.associacaocamila.app.ui.admin

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.associacaocamila.app.data.model.ActiveSearchResolution
import com.associacaocamila.app.data.model.AlertSeverity
import com.associacaocamila.app.data.model.AttendanceAlert
import com.associacaocamila.app.data.model.User
import com.associacaocamila.app.data.model.UserRole
import com.associacaocamila.app.ui.theme.BackgroundLight
import com.associacaocamila.app.ui.theme.CamilaGray
import com.associacaocamila.app.ui.theme.CamilaGreen
import com.associacaocamila.app.ui.theme.CamilaGreenDark
import com.associacaocamila.app.ui.theme.CamilaOrange
import kotlin.math.roundToInt

private val COLOR_CRITICAL = Color(0xFFD32F2F)
private val COLOR_CRITICAL_BG = Color(0xFFFFEBEE)

/**
 * Painel de Sinais de Alerta e Busca Ativa (exclusivo para ADMIN).
 */
@Composable
fun ActiveSearchAlertsScreen(
    currentUser: User,
    modifier: Modifier = Modifier,
    viewModel: ActiveSearchAlertsViewModel = viewModel(),
    onAlertsChanged: () -> Unit = {},
) {
    if (currentUser.role != UserRole.ADMIN) {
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
                    text = "Acesso restrito à coordenação/administração.",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = CamilaGray,
                )
            }
        }
        return
    }

    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var contactTarget by remember { mutableStateOf<AttendanceAlert?>(null) }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
            onAlertsChanged()
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { err ->
            snackbarHostState.showSnackbar(err)
            viewModel.clearMessages()
        }
    }

    contactTarget?.let { alert ->
        ContactGuardianDialog(
            alert = alert,
            onDismiss = { contactTarget = null },
            onWhatsApp = {
                openWhatsApp(context, alert)
                contactTarget = null
            },
            onDial = {
                openDialer(context, alert.guardianPhone)
                contactTarget = null
            },
        )
    }

    uiState.alertBeingHandled?.let { alert ->
        RegisterActiveSearchDialog(
            alert = alert,
            isSaving = uiState.isSavingLog,
            onDismiss = { if (!uiState.isSavingLog) viewModel.startHandling(null) },
            onConfirm = { note, resolution ->
                viewModel.registerActiveSearchLog(
                    alert = alert,
                    note = note,
                    resolution = resolution,
                    recordedBy = currentUser.name.ifBlank { currentUser.email },
                )
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = BackgroundLight,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AlertsPanelHeader(
                criticalCount = uiState.criticalCount,
                warningCount = uiState.warningCount,
                onRefresh = viewModel::loadAlerts,
            )

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Buscar por aluno, oficina ou responsável...") },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = CamilaGreen)
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotBlank()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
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

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AlertSeverityFilter.entries.forEach { filter ->
                    val countSuffix = when (filter) {
                        AlertSeverityFilter.ALL -> " (${uiState.alerts.size})"
                        AlertSeverityFilter.CRITICAL -> " (${uiState.criticalCount})"
                        AlertSeverityFilter.WARNING -> " (${uiState.warningCount})"
                    }
                    val accent = when (filter) {
                        AlertSeverityFilter.ALL -> CamilaGreen
                        AlertSeverityFilter.CRITICAL -> COLOR_CRITICAL
                        AlertSeverityFilter.WARNING -> CamilaOrange
                    }
                    FilterChip(
                        selected = uiState.selectedFilter == filter,
                        onClick = { viewModel.setFilter(filter) },
                        label = { Text("${filter.label}$countSuffix") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent.copy(alpha = 0.14f),
                            selectedLabelColor = accent,
                        ),
                    )
                }
            }

            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = CamilaGreen)
                    }
                }

                uiState.filteredAlerts.isEmpty() -> {
                    EmptyAlertsState(
                        hasAnyAlerts = uiState.alerts.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = uiState.filteredAlerts,
                            key = { "${it.workshopId}_${it.studentId}" },
                        ) { alert ->
                            AttendanceAlertCard(
                                alert = alert,
                                onContactClick = {
                                    if (alert.guardianPhone.filter { it.isDigit() }.isBlank()) {
                                        Toast.makeText(
                                            context,
                                            "Nenhum telefone cadastrado para o responsável ou atendido.",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    } else {
                                        contactTarget = alert
                                    }
                                },
                                onRegisterActionClick = { viewModel.startHandling(alert) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertsPanelHeader(
    criticalCount: Int,
    warningCount: Int,
    onRefresh: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
        border = BorderStroke(1.dp, CamilaOrange.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(CamilaOrange.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = CamilaOrange,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Painel de Busca Ativa",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = CamilaGreenDark,
                        )
                        Text(
                            text = "Monitoramento automático de faltas e evasão",
                            style = MaterialTheme.typography.bodySmall,
                            color = CamilaGray,
                        )
                    }
                }

                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Atualizar alertas",
                        tint = CamilaGreen,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AlertSummaryTile(
                    count = criticalCount,
                    label = "Críticos (30+ dias)",
                    textColor = COLOR_CRITICAL,
                    bgColor = COLOR_CRITICAL_BG,
                    modifier = Modifier.weight(1f),
                )
                AlertSummaryTile(
                    count = warningCount,
                    label = "Sinais de Atenção",
                    textColor = CamilaOrange,
                    bgColor = CamilaOrange.copy(alpha = 0.12f),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AlertSummaryTile(
    count: Int,
    label: String,
    textColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = textColor,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AttendanceAlertCard(
    alert: AttendanceAlert,
    onContactClick: () -> Unit,
    onRegisterActionClick: () -> Unit,
) {
    val isCritical = alert.alertLevel == AlertSeverity.CRITICAL
    val accentColor = if (isCritical) COLOR_CRITICAL else CamilaOrange
    val badgeBg = if (isCritical) COLOR_CRITICAL_BG else CamilaOrange.copy(alpha = 0.14f)
    val badgeText = if (isCritical) "Crítico (30+ dias / <50%)" else "Atenção"

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Cabeçalho com Nome do Aluno e Severidade
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = alert.studentName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeBg,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            // Oficina
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.School,
                    contentDescription = null,
                    tint = CamilaGreen,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = alert.workshopName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = CamilaGreenDark,
                )
            }

            // Métricas de Frequência e Dias sem aparecer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val rateInt = alert.attendanceRate.roundToInt()
                MetricBadge(
                    label = "Frequência",
                    value = "$rateInt%",
                    color = accentColor,
                    modifier = Modifier.weight(1f),
                )
                MetricBadge(
                    label = "Dias sem aparecer",
                    value = "${alert.daysSinceLastPresence} dia(s)",
                    color = if (alert.daysSinceLastPresence >= 30) COLOR_CRITICAL else CamilaGray,
                    modifier = Modifier.weight(1f),
                )
                MetricBadge(
                    label = "Faltas seguidas",
                    value = "${alert.consecutiveAbsences}",
                    color = if (alert.consecutiveAbsences >= 2) CamilaOrange else CamilaGray,
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(color = CamilaGray.copy(alpha = 0.15f))

            // Dados do Responsável
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = CamilaGray,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    val guardianLabel = alert.guardianName.ifBlank { "Contato direto do atendido" }
                    val phoneLabel = alert.guardianPhone.ifBlank { "Telefone não cadastrado" }
                    Text(
                        text = "Responsável: $guardianLabel",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = "Telefone: $phoneLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = CamilaGray,
                    )
                }
            }

            if (alert.lastActionNote.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CamilaGreen.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Última tratativa: ${alert.lastActionNote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CamilaGreenDark,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            // Botões de Ação Rápida
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onContactClick,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CamilaGreen),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.Phone,
                        contentDescription = null,
                        tint = CamilaGreen,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Contatar",
                        color = CamilaGreen,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }

                Button(
                    onClick = onRegisterActionClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CamilaOrange),
                    modifier = Modifier.weight(1.3f),
                ) {
                    Icon(
                        imageVector = Icons.Default.EditNote,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Registrar Busca Ativa",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricBadge(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BackgroundLight,
        border = BorderStroke(1.dp, CamilaGray.copy(alpha = 0.15f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = color,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = CamilaGray,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyAlertsState(
    hasAnyAlerts: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = CamilaGreen,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = if (hasAnyAlerts) {
                    "Nenhum alerta encontrado com o filtro aplicado."
                } else {
                    "Nenhum sinal de alerta no momento!"
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = CamilaGreenDark,
            )
            Text(
                text = "Todos os atendidos estão dentro da frequência esperada.",
                style = MaterialTheme.typography.bodySmall,
                color = CamilaGray,
            )
        }
    }
}

@Composable
private fun ContactGuardianDialog(
    alert: AttendanceAlert,
    onDismiss: () -> Unit,
    onWhatsApp: () -> Unit,
    onDial: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Contatar Responsável",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = CamilaGreenDark,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${alert.guardianName.ifBlank { alert.studentName }} • ${alert.guardianPhone}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = onWhatsApp,
                    colors = ButtonDefaults.buttonColors(containerColor = CamilaGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enviar WhatsApp", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDial,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CamilaOrange),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Phone, contentDescription = null, tint = CamilaOrange, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Fazer Ligação", color = CamilaOrange, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar", color = CamilaGray)
            }
        },
        shape = RoundedCornerShape(16.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegisterActiveSearchDialog(
    alert: AttendanceAlert,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (note: String, resolution: ActiveSearchResolution) -> Unit,
) {
    val presets = listOf(
        "Contato telefônico realizado",
        "Visita domiciliar agendada",
        "Falta justificada por saúde",
    )

    var note by remember(alert.studentId, alert.workshopId) { mutableStateOf(presets.first()) }
    var resolution by remember(alert.studentId, alert.workshopId) {
        mutableStateOf(
            if (alert.alertLevel == AlertSeverity.CRITICAL) {
                ActiveSearchResolution.DOWNGRADE
            } else {
                ActiveSearchResolution.DISMISS
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Registrar Busca Ativa / Visita",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = CamilaGreenDark,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${alert.studentName} • ${alert.workshopName}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = CamilaGray,
                )

                Text(
                    text = "Tratativas rápidas:",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = note == preset,
                            onClick = {
                                note = preset
                                if (preset == "Falta justificada por saúde") {
                                    resolution = ActiveSearchResolution.DISMISS
                                }
                            },
                            label = { Text(preset) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CamilaGreen.copy(alpha = 0.15f),
                                selectedLabelColor = CamilaGreen,
                            ),
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Observação da tratativa") },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CamilaGreen,
                        unfocusedBorderColor = CamilaGray.copy(alpha = 0.35f),
                        focusedLabelColor = CamilaGreen,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Status do alerta após salvar:",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = resolution == ActiveSearchResolution.DOWNGRADE,
                        onClick = { resolution = ActiveSearchResolution.DOWNGRADE },
                        colors = RadioButtonDefaults.colors(selectedColor = CamilaOrange),
                    )
                    Text(
                        text = "Rebaixar para Atenção (acompanhamento)",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = resolution == ActiveSearchResolution.DISMISS,
                        onClick = { resolution = ActiveSearchResolution.DISMISS },
                        colors = RadioButtonDefaults.colors(selectedColor = CamilaGreen),
                    )
                    Text(
                        text = "Remover alerta ativo (concluído)",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(note, resolution) },
                enabled = !isSaving && note.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = CamilaGreen),
                shape = RoundedCornerShape(10.dp),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Text("Salvar", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancelar", color = CamilaGray)
            }
        },
        shape = RoundedCornerShape(16.dp),
    )
}

private fun openWhatsApp(context: Context, alert: AttendanceAlert) {
    val digits = alert.guardianPhone.filter { it.isDigit() }
    if (digits.isBlank()) {
        Toast.makeText(context, "Telefone inválido.", Toast.LENGTH_SHORT).show()
        return
    }
    val phoneWithCountry = if (digits.startsWith("55")) digits else "55$digits"
    val guardianDisplay = alert.guardianName.ifBlank { "responsável" }
    val message = "Olá $guardianDisplay! Aqui é da equipe da Associação Camila. " +
        "Notamos a ausência de ${alert.studentName} na oficina ${alert.workshopName} " +
        "e gostaríamos de saber se está tudo bem."
    val url = "https://wa.me/$phoneWithCountry?text=${Uri.encode(message)}"
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Não foi possível abrir o WhatsApp.", Toast.LENGTH_SHORT).show()
    }
}

private fun openDialer(context: Context, phone: String) {
    val digits = phone.filter { it.isDigit() }
    if (digits.isBlank()) {
        Toast.makeText(context, "Telefone inválido.", Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Não foi possível abrir o discador.", Toast.LENGTH_SHORT).show()
    }
}
