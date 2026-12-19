@file:OptIn(ExperimentalMaterial3Api::class)

package com.fellipecorreia.carlog.ui.vehicle

import android.net.Uri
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocalGasStation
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.data.AttachmentDraft
import com.fellipecorreia.carlog.data.AttachmentStore
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.HistoryItem
import com.fellipecorreia.carlog.data.VehicleDetail
import com.fellipecorreia.carlog.data.VehicleOverview
import com.fellipecorreia.carlog.data.db.Attachment
import com.fellipecorreia.carlog.data.db.OdometerReading
import com.fellipecorreia.carlog.domain.Consumption
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.domain.Ownership
import com.fellipecorreia.carlog.domain.FuelStat
import com.fellipecorreia.carlog.domain.Parse
import com.fellipecorreia.carlog.domain.PlanStatus
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.color
import com.fellipecorreia.carlog.ui.components.AttachmentSection
import com.fellipecorreia.carlog.ui.components.AttachmentViewer
import com.fellipecorreia.carlog.ui.components.BackButton
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.DateField
import com.fellipecorreia.carlog.ui.displayName
import com.fellipecorreia.carlog.ui.documentFields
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
    private val files: AttachmentStore,
    private val vehicleId: Long,
) : ViewModel() {
    val detail: StateFlow<VehicleDetail?> = repository.observeVehicleDetail(vehicleId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var importing by mutableStateOf(false)
        private set
    var documentError by mutableStateOf<String?>(null)
        private set

    fun addDocument(uri: Uri) {
        viewModelScope.launch {
            importing = true
            documentError = null
            try {
                repository.addVehicleDocument(vehicleId, files.import(uri), title = null)
            } catch (e: Exception) {
                documentError = "Não foi possível anexar: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                importing = false
            }
        }
    }

    fun deleteDocument(id: Long) {
        viewModelScope.launch { repository.deleteAttachment(id) }
    }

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
    onAddFuel: () -> Unit,
    onOpenFuel: (Long) -> Unit,
) {
    val viewModel = carLogViewModel { VehicleDetailViewModel(it.repository, it.files, vehicleId) }
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    var showKmDialog by remember { mutableStateOf(false) }
    var readingToDelete by remember { mutableStateOf<OdometerReading?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(TAB_SERVICES) }
    var viewing by remember { mutableStateOf<Attachment?>(null) }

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
            when (tab) {
                TAB_SERVICES -> ExtendedFloatingActionButton(
                    onClick = onAddService,
                    icon = { Icon(Icons.Outlined.Build, contentDescription = null) },
                    text = { Text("Manutenção") },
                )
                TAB_FUEL -> ExtendedFloatingActionButton(
                    onClick = onAddFuel,
                    icon = { Icon(Icons.Outlined.LocalGasStation, contentDescription = null) },
                    text = { Text("Abastecimento") },
                )
            }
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
            item { HeaderCard(current.overview, current.ownership, onUpdateKm = { showKmDialog = true }) }

            item {
                PrimaryTabRow(selectedTabIndex = tab) {
                    TABS.forEachIndexed { index, label ->
                        Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label) })
                    }
                }
            }

            when (tab) {
                TAB_FUEL -> {
                    item { ConsumptionCard(current.fuel) }
                    if (current.fuel.stats.isEmpty()) {
                        item { Hint("Nenhum abastecimento ainda. Use o botão \"Abastecimento\".") }
                    }
                    items(current.fuel.stats, key = { "f-${it.entry.id}" }) { stat ->
                        FuelCard(stat, onClick = { onOpenFuel(stat.entry.id) })
                    }
                    return@LazyColumn
                }
                TAB_DOCUMENTS -> {
                    val fields = current.overview.vehicle.documentFields
                    if (fields.isNotEmpty()) {
                        item { DocumentDataCard(fields) }
                    }
                    item {
                        Hint(
                            "Contrato de compra, documento do veículo, manual, apólice do seguro. " +
                                "Notas e recibos de uma manutenção ficam na própria manutenção.",
                        )
                    }
                    item {
                        AttachmentSection(
                            current.documents.map { AttachmentDraft(it.fileName, it.title) },
                            busy = viewModel.importing,
                            onAdd = viewModel::addDocument,
                            onOpen = { draft -> viewing = current.documents.find { it.fileName == draft.fileName } },
                        )
                    }
                    viewModel.documentError?.let { message ->
                        item { Text(message, color = MaterialTheme.colorScheme.error) }
                    }
                    return@LazyColumn
                }
            }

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
                        is HistoryItem.Purchase -> "purchase"
                    }
                },
            ) { item ->
                when (item) {
                    is HistoryItem.Service -> ServiceCard(item, onClick = { onOpenService(item.record.id) })
                    is HistoryItem.Km -> KmRow(item.reading, onClick = { readingToDelete = item.reading })
                    is HistoryItem.Purchase -> PurchaseRow(item, onClick = onEdit)
                }
            }
        }
    }

    viewing?.let { attachment ->
        AttachmentViewer(
            AttachmentDraft(attachment.fileName, attachment.title),
            onDismiss = { viewing = null },
            onDelete = {
                viewModel.deleteDocument(attachment.id)
                viewing = null
            },
        )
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
private fun HeaderCard(overview: VehicleOverview, ownership: Ownership?, onUpdateKm: () -> Unit) {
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
            if (ownership != null) {
                Text(
                    "${Format.km(ownership.kmDriven)} rodados desde a compra" +
                        (ownership.since?.let { ", em ${Format.date(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
                ownership.kmPerMonth?.let {
                    Text(
                        "Média de ${Format.km(it)} por mês",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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

/** Placa, RENAVAM, chassi: dá para selecionar e copiar (ex.: para pagar o IPVA). */
@Composable
private fun DocumentDataCard(fields: List<Pair<String, String>>) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        SelectionContainer {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Dados do documento", style = MaterialTheme.typography.titleSmall)
                fields.forEach { (label, value) ->
                    Row {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(96.dp),
                        )
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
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
            Column(horizontalAlignment = Alignment.End) {
                if (item.totalCents > 0) {
                    Text(Format.money(item.totalCents), style = MaterialTheme.typography.bodyMedium)
                }
                if (item.attachmentCount > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.AttachFile,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.outline,
                        )
                        Text(
                            item.attachmentCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.semantics {
                                contentDescription = "${item.attachmentCount} anexo(s)"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsumptionCard(fuel: Consumption) {
    val average = fuel.averageKmPerLiter
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Consumo médio", style = MaterialTheme.typography.titleSmall)
            if (average == null) {
                Text(
                    "Aparece a partir do segundo abastecimento com tanque cheio.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(Format.kmPerLiter(average), style = MaterialTheme.typography.headlineMedium)
                if (fuel.averageByFuel.size > 1) {
                    Text(
                        fuel.averageByFuel.entries.joinToString(" · ") { (type, value) ->
                            "${type.label}: ${Format.kmPerLiter(value)}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                fuel.centsPerKm?.let {
                    Text(
                        "Combustível: ${Format.moneyPerKm(it)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (fuel.stats.isNotEmpty()) {
                Text(
                    "${Format.liters(fuel.totalLiters)} · ${Format.money(fuel.totalCents)} em ${fuel.stats.size} abastecimento(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FuelCard(stat: FuelStat, onClick: () -> Unit) {
    val entry = stat.entry
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${Format.date(entry.date)} · ${Format.km(entry.odometerKm)}",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    listOfNotNull(
                        entry.fuel.label,
                        Format.liters(entry.liters),
                        Format.pricePerLiter(entry.totalCents / 100.0 / entry.liters),
                        if (entry.fullTank) null else "parcial",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                entry.station?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Format.money(entry.totalCents), style = MaterialTheme.typography.bodyMedium)
                stat.kmPerLiter?.let {
                    Text(Format.kmPerLiter(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private const val TAB_SERVICES = 0
private const val TAB_FUEL = 1
private const val TAB_DOCUMENTS = 2
private val TABS = listOf("Manutenção", "Combustível", "Documentos")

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
            reading.note?.takeIf { it.isNotBlank() }
                ?.let { "$it: ${Format.km(reading.km)} em ${Format.date(reading.date)}" }
                ?: "Km atualizado para ${Format.km(reading.km)} em ${Format.date(reading.date)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A compra, no histórico. Tocar abre o cadastro, onde ficam a data e o km. */
@Composable
private fun PurchaseRow(item: HistoryItem.Purchase, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Editar veículo", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Key,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Compra em ${Format.date(item.date)}" + (item.km?.let { ", com ${Format.km(it)}" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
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
