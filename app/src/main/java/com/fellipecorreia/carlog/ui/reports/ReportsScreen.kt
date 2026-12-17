@file:OptIn(ExperimentalMaterial3Api::class)

package com.fellipecorreia.carlog.ui.reports

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.backup.BackupManager
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.ReportInput
import com.fellipecorreia.carlog.domain.Bucket
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.domain.Period
import com.fellipecorreia.carlog.domain.Report
import com.fellipecorreia.carlog.domain.buildReport
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.components.BackButton
import com.fellipecorreia.carlog.ui.displayName
import com.fellipecorreia.carlog.ui.label
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow

/** "12 meses" (padrão), um ano, ou tudo. Guardado como texto para sobreviver à rotação. */
private const val LAST_12 = "12m"
private const val ALL = "all"

private fun periodOf(key: String, today: LocalDate): Period = when (key) {
    LAST_12 -> Period.lastTwelveMonths(today)
    ALL -> Period.ALL
    else -> Period.year(key.toInt())
}

private fun periodLabel(key: String) = when (key) {
    LAST_12 -> "12 meses"
    ALL -> "Tudo"
    else -> key
}

class ReportsViewModel(repository: CarLogRepository, private val backup: BackupManager) : ViewModel() {
    val input: StateFlow<ReportInput?> = repository.observeReportInput()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    var message by mutableStateOf<String?>(null)

    fun exportCsv(uri: Uri, context: android.content.Context) {
        viewModelScope.launch {
            message = try {
                val text = CsvExport.build(backup.snapshot())
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Não foi possível gravar.")
                    stream.use { it.write(text.toByteArray()) }
                }
                "Planilha salva."
            } catch (e: Exception) {
                "Falhou: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }
}

// Paleta categórica de referência (slots 1 e 2), com os tons próprios do modo escuro.
private val ServiceLight = Color(0xFF257DE0)
private val FuelLight = Color(0xFFF47230)
private val ServiceDark = Color(0xFF338CED)
private val FuelDark = Color(0xFFE76624)

@Composable private fun serviceColor() = if (isSystemInDarkTheme()) ServiceDark else ServiceLight
@Composable private fun fuelColor() = if (isSystemInDarkTheme()) FuelDark else FuelLight

@Composable
fun ReportsScreen(onBack: () -> Unit) {
    val vm = carLogViewModel { ReportsViewModel(it.repository, it.backup) }
    val input by vm.input.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var periodKey by rememberSaveable { mutableStateOf(LAST_12) }
    var vehicleId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { vm.exportCsv(it, context) }
    }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Relatórios") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = { csvLauncher.launch("carlog-${LocalDate.now()}.csv") }) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = "Exportar planilha (CSV)")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val data = input ?: return@Scaffold
        val today = LocalDate.now()
        val years = data.expenses.map { it.date.year }.distinct().sortedDescending()
        val periodKeys = listOf(LAST_12) + years.map { it.toString() } + ALL
        if (periodKey !in periodKeys) periodKey = LAST_12
        val names = data.vehicles.associate { it.id to it.displayName }
        val report = buildReport(data.expenses, data.points, periodOf(periodKey, today), vehicleId)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Os filtros ficam numa linha cada, acima de tudo, e valem para a tela toda.
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(periodKeys) { key ->
                        FilterChip(selected = key == periodKey, onClick = { periodKey = key }, label = { Text(periodLabel(key)) })
                    }
                }
            }
            if (data.vehicles.size > 1) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(selected = vehicleId == null, onClick = { vehicleId = null }, label = { Text("Todos") })
                        }
                        items(data.vehicles, key = { it.id }) { v ->
                            FilterChip(selected = vehicleId == v.id, onClick = { vehicleId = v.id }, label = { Text(v.displayName) })
                        }
                    }
                }
            }
            if (report.isEmpty) {
                item {
                    Text(
                        "Nenhum gasto neste período.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@LazyColumn
            }
            item { TotalCard(report) }
            item { ChartCard(report) }
            item { CategoryCard(report) }
            if (vehicleId == null && report.byVehicle.size > 1) {
                item { VehicleCard(report, names) }
            }
        }
    }
}

@Composable
private fun TotalCard(report: Report) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Total gasto", style = MaterialTheme.typography.titleSmall)
            Text(Format.money(report.totalCents), style = MaterialTheme.typography.headlineMedium)
            Text(
                "Manutenção ${Format.money(report.serviceCents)} · Combustível ${Format.money(report.fuelCents)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            val km = report.kmDriven
            val perKm = report.centsPerKm
            Text(
                if (km != null && perKm != null) {
                    val base = "${Format.moneyPerKm(perKm)} em ${Format.km(km)} rodados"
                    if (report.kmCoversAll) base else "$base (só nos veículos com km registrado no período)"
                } else {
                    "Custo por km: atualize o km ou registre abastecimentos para calcular."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChartCard(report: Report) {
    val buckets = report.buckets
    // Começa no último mês com gasto: é o que a pessoa costuma querer ver.
    var selected by remember(buckets) {
        mutableStateOf(buckets.indexOfLast { it.totalCents > 0 }.takeIf { it >= 0 })
    }
    var showTable by rememberSaveable { mutableStateOf(false) }
    val bucketLabel: (Bucket) -> String =
        if (report.monthly) { b -> Format.monthYear(b.month) } else { b -> b.month.year.toString() }

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (report.monthly) "Gastos por mês" else "Gastos por ano", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendItem(serviceColor(), "Manutenção")
                LegendItem(fuelColor(), "Combustível")
            }
            // A leitura da barra tocada faz o papel da dica de "passar o mouse".
            val current = selected?.let { buckets.getOrNull(it) }
            Text(
                current?.let {
                    "${bucketLabel(it)}: ${Format.money(it.totalCents)} " +
                        "(manutenção ${Format.money(it.serviceCents)}, combustível ${Format.money(it.fuelCents)})"
                } ?: "Toque numa barra para ver os valores.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StackedColumns(buckets, selected, onSelect = { selected = it }, bucketLabel = bucketLabel, monthly = report.monthly)
            TextButton(onClick = { showTable = !showTable }) {
                Text(if (showTable) "Esconder tabela" else "Ver tabela")
            }
            if (showTable) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TableRow("Período", "Manutenção", "Combustível", "Total", header = true)
                    buckets.asReversed().forEach { b ->
                        TableRow(bucketLabel(b), Format.money(b.serviceCents), Format.money(b.fuelCents), Format.money(b.totalCents))
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun TableRow(a: String, b: String, c: String, d: String, header: Boolean = false) {
    val style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall
    Row(Modifier.fillMaxWidth()) {
        Text(a, style = style, modifier = Modifier.weight(1.1f))
        Text(b, style = style, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text(c, style = style, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text(d, style = style, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/**
 * Colunas empilhadas: manutenção embaixo, combustível em cima, 2dp de vão
 * entre os segmentos e entre as colunas, canto arredondado só na ponta de
 * cima. Grade discreta com 3 linhas e o valor delas à esquerda.
 */
@Composable
private fun StackedColumns(
    buckets: List<Bucket>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    bucketLabel: (Bucket) -> String,
    monthly: Boolean,
) {
    val serviceColor = serviceColor()
    val fuelColor = fuelColor()
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val highlight = MaterialTheme.colorScheme.surfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val maxCents = buckets.maxOfOrNull { it.totalCents } ?: 0
    val step = niceStep(maxCents)
    val levels = gridLevels(maxCents, step)
    val top = step * levels
    val description = buildString {
        append(if (monthly) "Gráfico de gastos por mês. " else "Gráfico de gastos por ano. ")
        buckets.maxByOrNull { it.totalCents }?.let { append("Maior: ${bucketLabel(it)}, ${Format.money(it.totalCents)}. ") }
        append("Use Ver tabela para todos os valores.")
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            .semantics { contentDescription = description }
            .pointerInput(buckets) {
                detectTapGestures { offset ->
                    val gutter = 44.dp.toPx()
                    val slot = (size.width - gutter) / buckets.size
                    val index = ((offset.x - gutter) / slot).toInt()
                    if (index in buckets.indices) onSelect(index)
                }
            },
    ) {
        val gutter = 44.dp.toPx()
        val labelHeight = 18.dp.toPx()
        val plotTop = 6.dp.toPx()
        val plotBottom = size.height - labelHeight
        val plotHeight = plotBottom - plotTop
        val gap = 2.dp.toPx()
        val corner = 4.dp.toPx()
        val slot = (size.width - gutter) / buckets.size
        val barWidth = (slot - gap).coerceIn(2.dp.toPx(), 28.dp.toPx())
        fun y(cents: Long) = plotBottom - plotHeight * (cents.toFloat() / top)

        // Grade: linha de base e um nível por passo até passar do maior valor.
        for (level in 0..levels) {
            val yy = y(step * level)
            drawLine(gridColor, Offset(gutter, yy), Offset(size.width, yy), strokeWidth = 1.dp.toPx())
            if (level > 0) {
                val text = measurer.measure(Format.moneyShort(step * level), labelStyle)
                drawText(text, topLeft = Offset(0f, yy - text.size.height / 2f))
            }
        }

        // Rótulos do eixo x: todos se couberem, senão um sim, outro não.
        val every = if (slot < 26.dp.toPx()) 2 else 1
        buckets.forEachIndexed { index, bucket ->
            val center = gutter + slot * index + slot / 2
            if (index == selected) {
                drawRect(highlight, topLeft = Offset(center - slot / 2, plotTop), size = Size(slot, plotHeight))
            }
            // Conta a partir do último mês, que sempre aparece, para não encavalar com o vizinho.
            if ((buckets.lastIndex - index) % every == 0) {
                val label = if (monthly) Format.monthShort(bucket.month) else bucket.month.year.toString()
                val text = measurer.measure(label, labelStyle)
                drawText(text, topLeft = Offset(center - text.size.width / 2f, plotBottom + 2.dp.toPx()))
            }
            if (bucket.totalCents <= 0) return@forEachIndexed

            val left = center - barWidth / 2
            val serviceTop = y(bucket.serviceCents)
            val totalTop = y(bucket.totalCents)
            val hasService = bucket.serviceCents > 0
            val hasFuel = bucket.fuelCents > 0
            // Só o segmento de cima ganha a ponta arredondada.
            if (hasService) {
                val rect = Rect(left, serviceTop, left + barWidth, plotBottom)
                drawPath(Path().apply { addRoundRect(topRounded(rect, if (hasFuel) 0f else corner)) }, serviceColor)
            }
            if (hasFuel) {
                val bottom = if (hasService) serviceTop - gap else plotBottom
                if (bottom - totalTop > 0.5f) {
                    val rect = Rect(left, totalTop, left + barWidth, bottom)
                    drawPath(Path().apply { addRoundRect(topRounded(rect, corner)) }, fuelColor)
                }
            }
        }
    }
}

private fun topRounded(rect: Rect, radius: Float) = RoundRect(
    rect,
    topLeft = CornerRadius(radius),
    topRight = CornerRadius(radius),
    bottomLeft = CornerRadius.Zero,
    bottomRight = CornerRadius.Zero,
)

/** Passo "redondo" da grade (1, 2, 2,5 ou 5 × 10ⁿ reais), mirando umas quatro linhas. */
internal fun niceStep(maxCents: Long): Long {
    val raw = maxCents / 4.0 / 100.0
    if (raw <= 0) return 100_00
    val magnitude = 10.0.pow(kotlin.math.floor(log10(raw)))
    val nice = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * magnitude >= raw } * magnitude
    return ceil(nice).toLong() * 100
}

/** Quantas linhas de grade de [step] cobrem [maxCents] (de 1 a 5). */
internal fun gridLevels(maxCents: Long, step: Long): Int =
    ceil(maxCents.toDouble() / step).toInt().coerceIn(1, 5)

@Composable
private fun CategoryCard(report: Report) {
    val serviceColor = serviceColor()
    val fuelColor = fuelColor()
    val max = report.byCategory.maxOfOrNull { it.cents } ?: 1
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Por categoria", style = MaterialTheme.typography.titleSmall)
            report.byCategory.forEach { item ->
                val name = item.category?.label ?: "Combustível"
                val share = item.cents * 100.0 / report.totalCents
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${Format.money(item.cents)} · ${Format.decimal(share, 0)}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    ProportionBar(item.cents.toFloat() / max, if (item.category == null) fuelColor else serviceColor)
                }
            }
        }
    }
}

/** Barra fina (8dp, pontas redondas) proporcional ao maior valor da lista. */
@Composable
private fun ProportionBar(fraction: Float, color: Color) {
    Box(
        Modifier
            .fillMaxWidth(fraction.coerceIn(0.01f, 1f))
            .height(8.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun VehicleCard(report: Report, names: Map<Long, String>) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Por veículo", style = MaterialTheme.typography.titleSmall)
            report.byVehicle.forEach { v ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(names[v.vehicleId].orEmpty(), style = MaterialTheme.typography.bodyMedium)
                        val perKm = v.centsPerKm
                        Text(
                            if (perKm != null && v.kmDriven != null) {
                                "${Format.moneyPerKm(perKm)} · ${Format.km(v.kmDriven)} rodados"
                            } else {
                                "km rodados no período: sem dados"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(Format.money(v.cents), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
