package com.fellipecorreia.carlog.ui.service

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.data.AttachmentDraft
import com.fellipecorreia.carlog.data.AttachmentStore
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.PartItem
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.domain.Parse
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.components.AttachmentSection
import com.fellipecorreia.carlog.ui.components.AttachmentViewer
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.DateField
import com.fellipecorreia.carlog.ui.components.FormError
import com.fellipecorreia.carlog.ui.components.FormScaffold
import com.fellipecorreia.carlog.ui.components.FormTextField
import com.fellipecorreia.carlog.ui.components.SelectField
import com.fellipecorreia.carlog.ui.defaultTitle
import com.fellipecorreia.carlog.ui.intervalText
import com.fellipecorreia.carlog.ui.label
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToLong

/** Uma linha editável de peça; os valores ficam como texto até salvar. */
class PartForm(
    name: String = "",
    brand: String = "",
    quantity: String = "1",
    unitPrice: String = "",
    position: String = "",
    partNumber: String = "",
) {
    var name by mutableStateOf(name)
    var brand by mutableStateOf(brand)
    var quantity by mutableStateOf(quantity)
    var unitPrice by mutableStateOf(unitPrice)
    var position by mutableStateOf(position)
    var partNumber by mutableStateOf(partNumber)
}

class ServiceFormViewModel(
    private val repository: CarLogRepository,
    private val files: AttachmentStore,
    private val vehicleId: Long,
    private val serviceId: Long,
) : ViewModel() {
    val isNew = serviceId == 0L
    var category by mutableStateOf(ServiceCategory.OIL)
        private set
    var title by mutableStateOf(ServiceCategory.OIL.defaultTitle)
    var date by mutableStateOf(LocalDate.now())
    var km by mutableStateOf("")
    var shop by mutableStateOf("")
    var labor by mutableStateOf("")
    var notes by mutableStateOf("")
    val parts = mutableStateListOf<PartForm>()
    val attachments = mutableStateListOf<AttachmentDraft>()
    var importing by mutableStateOf(false)
        private set
    var plans by mutableStateOf<List<MaintenancePlan>>(emptyList())
        private set
    var selectedPlanIds by mutableStateOf<Set<Long>>(emptySet())
        private set
    var loaded by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var saving = false

    init {
        viewModelScope.launch {
            plans = repository.plansFor(vehicleId)
            if (isNew) {
                km = repository.currentKm(vehicleId)?.toString().orEmpty()
                selectedPlanIds = plansOf(category)
            } else {
                repository.getService(serviceId)?.let { s ->
                    category = s.record.category
                    title = s.record.title
                    date = s.record.date
                    km = s.record.odometerKm?.toString().orEmpty()
                    shop = s.record.shop.orEmpty()
                    labor = Format.moneyInput(s.record.laborCents)
                    notes = s.record.notes.orEmpty()
                    parts.addAll(
                        s.parts.map {
                            PartForm(
                                name = it.name,
                                brand = it.brand.orEmpty(),
                                quantity = Format.decimalInput(it.quantity),
                                unitPrice = Format.moneyInput(it.unitPriceCents),
                                position = it.position.orEmpty(),
                                partNumber = it.partNumber.orEmpty(),
                            )
                        },
                    )
                    selectedPlanIds = s.planIds
                    attachments.addAll(s.attachments.map { AttachmentDraft(it.fileName, it.title) })
                }
            }
            loaded = true
        }
    }

    private fun plansOf(category: ServiceCategory): Set<Long> =
        plans.filter { it.category == category }.map { it.id }.toSet()

    fun changeCategory(new: ServiceCategory) {
        if (title.isBlank() || title == category.defaultTitle) title = new.defaultTitle
        // Num registro novo, marca sozinho os planos da categoria escolhida.
        if (isNew) selectedPlanIds = selectedPlanIds - plansOf(category) + plansOf(new)
        category = new
    }

    fun togglePlan(id: Long) {
        selectedPlanIds = if (id in selectedPlanIds) selectedPlanIds - id else selectedPlanIds + id
    }

    fun addPart() {
        parts.add(PartForm())
    }

    fun removePart(part: PartForm) {
        parts.remove(part)
    }

    fun addAttachment(uri: Uri) {
        viewModelScope.launch {
            importing = true
            try {
                attachments.add(AttachmentDraft(files.import(uri)))
            } catch (e: Exception) {
                fail("Não foi possível anexar: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                importing = false
            }
        }
    }

    /** O arquivo só é apagado ao salvar; cancelar o formulário mantém tudo como estava. */
    fun removeAttachment(item: AttachmentDraft) {
        attachments.remove(item)
    }

    /** Null se algum valor digitado for inválido. */
    val totalCents: Long?
        get() {
            val laborCents = if (labor.isBlank()) 0L else Parse.cents(labor) ?: return null
            val partsCents = parts.sumOf { part -> partCents(part) ?: return null }
            return laborCents + partsCents
        }

    private fun partCents(part: PartForm): Long? {
        val quantity = if (part.quantity.isBlank()) 1.0 else Parse.decimal(part.quantity) ?: return null
        val price = if (part.unitPrice.isBlank()) 0L else Parse.cents(part.unitPrice) ?: return null
        return (quantity * price).roundToLong()
    }

    fun save(onSaved: () -> Unit) {
        if (saving || importing) return
        if (title.isBlank()) return fail("Informe um título.")
        val kmValue = km.takeIf { it.isNotBlank() }?.let { Parse.km(it) ?: return fail("Km inválido.") }
        val laborCents = labor.takeIf { it.isNotBlank() }
            ?.let { Parse.cents(it) ?: return fail("Valor da mão de obra inválido.") } ?: 0L
        val partItems = parts.filter { it.name.isNotBlank() }.map { p ->
            val quantity = p.quantity.takeIf { it.isNotBlank() }
                ?.let { Parse.decimal(it)?.takeIf { q -> q > 0 } ?: return fail("Quantidade inválida em \"${p.name}\".") }
                ?: 1.0
            val price = p.unitPrice.takeIf { it.isNotBlank() }
                ?.let { Parse.cents(it) ?: return fail("Preço inválido em \"${p.name}\".") }
                ?: 0L
            PartItem(
                serviceId = serviceId,
                name = p.name.trim(),
                brand = p.brand.trim().ifEmpty { null },
                partNumber = p.partNumber.trim().ifEmpty { null },
                quantity = quantity,
                unitPriceCents = price,
                position = p.position.trim().ifEmpty { null },
            )
        }
        val record = ServiceRecord(
            id = serviceId,
            vehicleId = vehicleId,
            date = date,
            odometerKm = kmValue,
            category = category,
            title = title.trim(),
            shop = shop.trim().ifEmpty { null },
            laborCents = laborCents,
            notes = notes.trim().ifEmpty { null },
        )
        // Só conta plano que ainda existe neste veículo.
        val planIds = selectedPlanIds intersect plans.map { it.id }.toSet()
        saving = true
        error = null
        viewModelScope.launch {
            repository.saveService(record, partItems, planIds, attachments.toList())
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteService(serviceId)
            onDeleted()
        }
    }

    private fun fail(message: String) {
        error = message
    }
}

@Composable
fun ServiceFormScreen(vehicleId: Long, serviceId: Long, onDone: () -> Unit) {
    val vm = carLogViewModel { ServiceFormViewModel(it.repository, it.files, vehicleId, serviceId) }
    var confirmDelete by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<AttachmentDraft?>(null) }

    FormScaffold(
        title = if (vm.isNew) "Nova manutenção" else "Editar manutenção",
        onBack = onDone,
        actions = {
            if (!vm.isNew) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Excluir manutenção")
                }
            }
        },
    ) {
        if (vm.loaded) {
            SelectField("Categoria", vm.category, ServiceCategory.entries, { it.label }, vm::changeCategory)
            FormTextField(vm.title, { vm.title = it }, "Título")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DateField("Data", vm.date, { vm.date = it }, Modifier.weight(1f))
                FormTextField(
                    vm.km, { vm.km = it }, "Km", Modifier.weight(1f),
                    keyboardType = KeyboardType.Number,
                )
            }
            FormTextField(
                vm.shop, { vm.shop = it }, "Oficina ou local (opcional)",
                capitalization = KeyboardCapitalization.Words,
            )

            Text("Peças", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            vm.parts.forEach { part -> PartEditor(part, onRemove = { vm.removePart(part) }) }
            TextButton(onClick = vm::addPart) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Adicionar peça")
            }

            FormTextField(
                vm.labor, { vm.labor = it }, "Mão de obra (opcional)",
                keyboardType = KeyboardType.Decimal,
                prefix = "R$ ",
            )

            if (vm.plans.isNotEmpty()) {
                Text(
                    "Conta como feito para",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                vm.plans.forEach { plan ->
                    PlanCheckbox(plan, checked = plan.id in vm.selectedPlanIds, onToggle = { vm.togglePlan(plan.id) })
                }
            }

            Text(
                "Notas, recibos e fotos",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            AttachmentSection(vm.attachments, vm.importing, onAdd = vm::addAttachment, onOpen = { viewing = it })

            FormTextField(vm.notes, { vm.notes = it }, "Observações", singleLine = false)

            Text(
                vm.totalCents?.let { "Total: ${Format.money(it)}" } ?: "Total: confira os valores",
                style = MaterialTheme.typography.titleMedium,
            )
            FormError(vm.error)
            Button(onClick = { vm.save(onDone) }, modifier = Modifier.fillMaxWidth()) { Text("Salvar") }
        }
    }

    viewing?.let { item ->
        AttachmentViewer(
            item,
            onDismiss = { viewing = null },
            onDelete = {
                vm.removeAttachment(item)
                viewing = null
            },
        )
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Excluir manutenção?",
            text = "Apaga o registro, as peças e os anexos dele. Não dá para desfazer.",
            confirmLabel = "Excluir",
            onConfirm = {
                confirmDelete = false
                vm.delete(onDone)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun PartEditor(part: PartForm, onRemove: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FormTextField(part.name, { part.name = it }, "Peça", Modifier.weight(1f))
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remover peça")
                }
            }
            FormTextField(
                part.brand, { part.brand = it }, "Marca (opcional)",
                capitalization = KeyboardCapitalization.Words,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormTextField(part.position, { part.position = it }, "Posição", Modifier.weight(1f))
                FormTextField(
                    part.partNumber, { part.partNumber = it }, "Código", Modifier.weight(1f),
                    capitalization = KeyboardCapitalization.Characters,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormTextField(
                    part.quantity, { part.quantity = it }, "Qtd.", Modifier.weight(0.4f),
                    keyboardType = KeyboardType.Decimal,
                )
                FormTextField(
                    part.unitPrice, { part.unitPrice = it }, "Preço unitário", Modifier.weight(0.6f),
                    keyboardType = KeyboardType.Decimal,
                    prefix = "R$ ",
                )
            }
        }
    }
}

@Composable
private fun PlanCheckbox(plan: MaintenancePlan, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column {
            Text(plan.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                plan.intervalText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
