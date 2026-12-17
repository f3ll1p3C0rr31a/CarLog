package com.fellipecorreia.carlog.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.domain.Parse
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.FormError
import com.fellipecorreia.carlog.ui.components.FormScaffold
import com.fellipecorreia.carlog.ui.components.FormTextField
import com.fellipecorreia.carlog.ui.components.SelectField
import com.fellipecorreia.carlog.ui.defaultTitle
import com.fellipecorreia.carlog.ui.label
import kotlinx.coroutines.launch

class PlanFormViewModel(
    private val repository: CarLogRepository,
    private val vehicleId: Long,
    private val planId: Long,
) : ViewModel() {
    val isNew = planId == 0L
    var category by mutableStateOf(ServiceCategory.OIL)
        private set
    var title by mutableStateOf(ServiceCategory.OIL.defaultTitle)
    var intervalKm by mutableStateOf("")
    var intervalMonths by mutableStateOf("")
    var warnKm by mutableStateOf("500")
    var warnDays by mutableStateOf("30")
    var loaded by mutableStateOf(isNew)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var saving = false

    init {
        if (!isNew) {
            viewModelScope.launch {
                repository.getPlan(planId)?.let { p ->
                    category = p.category
                    title = p.title
                    intervalKm = p.intervalKm?.toString().orEmpty()
                    intervalMonths = p.intervalMonths?.toString().orEmpty()
                    warnKm = p.warnKm.toString()
                    warnDays = p.warnDays.toString()
                }
                loaded = true
            }
        }
    }

    fun changeCategory(new: ServiceCategory) {
        if (title.isBlank() || title == category.defaultTitle) title = new.defaultTitle
        category = new
    }

    fun save(onSaved: () -> Unit) {
        if (saving) return
        if (title.isBlank()) return fail("Informe um título.")
        val km = intervalKm.takeIf { it.isNotBlank() }
            ?.let { Parse.km(it)?.takeIf { v -> v > 0 } ?: return fail("Intervalo em km inválido.") }
        val months = intervalMonths.takeIf { it.isNotBlank() }
            ?.let { it.trim().toIntOrNull()?.takeIf { v -> v > 0 } ?: return fail("Intervalo em meses inválido.") }
        if (km == null && months == null) return fail("Informe o intervalo em km, em meses ou os dois.")
        val warnKmValue = Parse.km(warnKm) ?: 0
        val warnDaysValue = warnDays.trim().toIntOrNull() ?: 0
        val plan = MaintenancePlan(
            id = planId,
            vehicleId = vehicleId,
            title = title.trim(),
            category = category,
            intervalKm = km,
            intervalMonths = months,
            warnKm = warnKmValue,
            warnDays = warnDaysValue,
        )
        saving = true
        error = null
        viewModelScope.launch {
            repository.savePlan(plan)
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deletePlan(planId)
            onDeleted()
        }
    }

    private fun fail(message: String) {
        error = message
    }
}

@Composable
fun PlanFormScreen(vehicleId: Long, planId: Long, onDone: () -> Unit) {
    val vm = carLogViewModel { PlanFormViewModel(it.repository, vehicleId, planId) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormScaffold(
        title = if (vm.isNew) "Novo plano" else "Editar plano",
        onBack = onDone,
        actions = {
            if (!vm.isNew) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Excluir plano")
                }
            }
        },
    ) {
        if (vm.loaded) {
            SelectField("Categoria", vm.category, ServiceCategory.entries, { it.label }, vm::changeCategory)
            FormTextField(vm.title, { vm.title = it }, "Título")
            Text("Fazer a cada", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormTextField(
                    vm.intervalKm, { vm.intervalKm = it }, "Km", Modifier.weight(1f),
                    keyboardType = KeyboardType.Number, suffix = "km",
                )
                FormTextField(
                    vm.intervalMonths, { vm.intervalMonths = it }, "Meses", Modifier.weight(1f),
                    keyboardType = KeyboardType.Number, suffix = "meses",
                )
            }
            Text(
                "Com os dois preenchidos, vale o que vencer primeiro. Confira o intervalo no manual do veículo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Avisar quando faltar", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormTextField(
                    vm.warnKm, { vm.warnKm = it }, "Km", Modifier.weight(1f),
                    keyboardType = KeyboardType.Number, suffix = "km",
                )
                FormTextField(
                    vm.warnDays, { vm.warnDays = it }, "Dias", Modifier.weight(1f),
                    keyboardType = KeyboardType.Number, suffix = "dias",
                )
            }
            Text(
                "A contagem parte da última manutenção marcada como feita para este plano.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FormError(vm.error)
            Button(onClick = { vm.save(onDone) }, modifier = Modifier.fillMaxWidth()) { Text("Salvar") }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Excluir plano?",
            text = "As manutenções já registradas continuam no histórico.",
            confirmLabel = "Excluir",
            onConfirm = {
                confirmDelete = false
                vm.delete(onDone)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
