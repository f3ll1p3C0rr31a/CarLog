@file:OptIn(ExperimentalMaterial3Api::class)

package com.fellipecorreia.carlog.ui.vehicle

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.HistoryItem
import com.fellipecorreia.carlog.data.VehicleDetail
import com.fellipecorreia.carlog.data.VehicleOverview
import com.fellipecorreia.carlog.data.db.OdometerReading
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.domain.Parse
import com.fellipecorreia.carlog.domain.PlanStatus
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.color
import com.fellipecorreia.carlog.ui.components.BackButton
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.DateField
import com.fellipecorreia.carlog.ui.displayName
import com.fellipecorreia.carlog.ui.dueText
import com.fellipecorreia.carlog.ui.icon
import com.fellipecorreia.carlog.ui.intervalText
import com.fellipecorreia.carlog.ui.label
import com.fellipecorreia.carlog.ui.remainingText
import com.fellipecorreia.carlog.ui.subtitle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class VehicleDetailViewModel(
    private val repository: CarLogRepository,
    private val vehicleId: Long,
) : ViewModel() {
    val detail: StateFlow<VehicleDetail?> = repository.observeVehicleDetail(vehicleId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun addReading(km: Int, date: LocalDate) {
        viewModelScope.launch { repository.addReading(vehicleId, km, date) }
    }

    fun deleteReading(id: Long) {
        viewModelScope.launch { repository.deleteReading(id) }
    }
}

@Composable
fun VehicleDetailScreen(
    vehicleId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddService: () -> Unit,
    onOpenService: (Long) -> Unit,
    onAddPlan: () -> Unit,
    onOpenPlan: (Long) -> Unit,
) {
    val viewModel = carLogViewModel { VehicleDetailViewModel(it.repository, vehicleId) }
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    var showKmDialog by remember { mutableStateOf(false) }
    var readingToDelete by remember { mutableStateOf<OdometerReading?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(detail?.overview?.vehicle?.displayName ?: "") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Editar veículo")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddService,
                icon = { Icon(Icons.Outlined.Build, contentDescription = null) },
                text = { Text("Manutenção") },
            )
        },
    ) { padding ->
        val current = detail ?: return@Scaffold
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { HeaderCard(current.overview, onUpdateKm = { showKmDialog = true }) }

            item { SectionHeader("Manutenções programadas", actionLabel = "Plano", onAction = onAddPlan) }
            if (current.overview.plans.isEmpty()) {
                item { Hint("Nenhuma ainda. Ex.: troca de óleo a cada 6.000 km ou 6 meses.") }
            }
            items(current.overview.plans, key = { "plan-${it.plan.id}" }) { status ->
                PlanCard(status, onClick = { onOpenPlan(status.plan.id) })
            }

            item {
                SectionHeader(
                    "Histórico",
                    trailing = current.totalSpentCents.takeIf { it > 0 }?.let { "Total: ${Format.money(it)}" },
                )
            }
            if (current.history.isEmpty()) {
                item { Hint("Nenhum registro ainda. Use o botão \"Manutenção\".") }
            }
            items(
                current.history,
                key = {
                    when (it) {
                        is HistoryItem.Service -> "s-${it.record.id}"
                        is HistoryItem.Km -> "k-${it.reading.id}"
                    }
                },
            ) { item ->
                when (item) {
                    is HistoryItem.Service -> ServiceCard(item, onClick = { onOpenService(item.record.id) })
                    is HistoryItem.Km -> KmRow(item.reading, onClick = { readingToDelete = item.reading })
                }
            }
        }
    }

    if (showKmDialog) {
        UpdateKmDialog(
            currentKm = detail?.overview?.currentKm,
            onConfirm = { km, date ->
                viewModel.addReading(km, date)
                showKmDialog = false
            },
            onDismiss = { showKmDialog = false },
        )
    }
    readingToDelete?.let { reading ->
        ConfirmDialog(
            title = "Excluir leitura?",
            text = "${Format.km(reading.km)} em ${Format.date(reading.date)}. Use para corrigir um km digitado errado.",
            confirmLabel = "Excluir",
            onConfirm = {
                viewModel.deleteReading(reading.id)
                readingToDelete = null
            },
            onDismiss = { readingToDelete = null },
        )
    }
}

@Composable
private fun HeaderCard(overview: VehicleOverview, onUpdateKm: () -> Unit) {
    val vehicle = overview.vehicle
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    vehicle.icon,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    vehicle.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                overview.currentKm?.let(Format::km) ?: "Km não informado",
                style = MaterialTheme.typography.headlineMedium,
            )
            val initial = vehicle.initialOdometerKm
            val current = overview.currentKm
            if (initial != null && current != null && current > initial) {
                Text(
                    "${Format.km(current - initial)} rodados desde a compra",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onUpdateKm) {
                Icon(Icons.Outlined.Speed, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Atualizar km")
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    trailing: String? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PlanCard(status: PlanStatus, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(status.plan.title, style = MaterialTheme.typography.titleSmall)
            Text(
                status.plan.intervalText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            status.dueText?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text(status.remainingText, style = MaterialTheme.typography.bodyMedium, color = status.level.color())
        }
    }
}

@Composable
private fun ServiceCard(item: HistoryItem.Service, onClick: () -> Unit) {
    val record = item.record
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(record.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(
                        Format.date(record.date),
                        record.odometerKm?.let(Format::km),
                        record.shop,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    record.category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            if (item.totalCents > 0) {
                Text(Format.money(item.totalCents), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun KmRow(reading: OdometerReading, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Speed,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Km atualizado para ${Format.km(reading.km)} em ${Format.date(reading.date)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UpdateKmDialog(
    currentKm: Int?,
    onConfirm: (Int, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    val km = Parse.km(text)
    val error = when {
        text.isBlank() -> null
        km == null -> "Número inválido"
        currentKm != null && km < currentKm ->
            "Menor que o km atual (${Format.km(currentKm)}). Para corrigir, exclua a leitura errada no histórico."
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Atualizar km") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Km no painel") },
                    suffix = { Text("km") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                DateField("Data", date, onDateChange = { date = it })
            }
        },
        confirmButton = {
            TextButton(
                enabled = km != null && error == null,
                onClick = { if (km != null) onConfirm(km, date) },
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
