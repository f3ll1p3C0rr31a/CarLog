package com.fellipecorreia.carlog.ui.fuel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.db.FuelEntry
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.domain.Parse
import com.fellipecorreia.carlog.domain.completeFuel
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.DateField
import com.fellipecorreia.carlog.ui.components.FormError
import com.fellipecorreia.carlog.ui.components.FormScaffold
import com.fellipecorreia.carlog.ui.components.FormTextField
import com.fellipecorreia.carlog.ui.components.SelectField
import com.fellipecorreia.carlog.ui.label
import kotlinx.coroutines.launch
import java.time.LocalDate

/** O que pode entrar no tanque (FLEX é do veículo, não do abastecimento). */
private val pumpFuels = FuelType.entries - FuelType.FLEX

class FuelFormViewModel(
    private val repository: CarLogRepository,
    private val vehicleId: Long,
    private val fuelId: Long,
) : ViewModel() {
    val isNew = fuelId == 0L
    var date by mutableStateOf(LocalDate.now())
    var km by mutableStateOf("")
    var fuel by mutableStateOf(FuelType.GASOLINE)
    var liters by mutableStateOf("")
    var pricePerLiter by mutableStateOf("")
    var total by mutableStateOf("")
    var fullTank by mutableStateOf(true)
    var station by mutableStateOf("")
    var notes by mutableStateOf("")
    var currentKm by mutableStateOf<Int?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var saving = false

    init {
        viewModelScope.launch {
            currentKm = repository.currentKm(vehicleId)
            if (isNew) {
                // Repete o combustível e o posto do último abastecimento: costuma ser o mesmo.
                val last = repository.lastFuel(vehicleId)
                val vehicleFuel = repository.getVehicle(vehicleId)?.fuel
                fuel = last?.fuel ?: vehicleFuel?.takeIf { it != FuelType.FLEX } ?: FuelType.GASOLINE
                station = last?.station.orEmpty()
            } else {
                repository.getFuel(fuelId)?.let { e ->
                    date = e.date
                    km = e.odometerKm.toString()
                    fuel = e.fuel
                    liters = Format.decimal(e.liters, 3)
                    total = Format.moneyInput(e.totalCents)
                    fullTank = e.fullTank
                    station = e.station.orEmpty()
                    notes = e.notes.orEmpty()
                }
            }
            loaded = true
        }
    }

    private fun parsedTotal() = total.takeIf { it.isNotBlank() }?.let(Parse::cents)

    val amounts get() = completeFuel(Parse.decimal(liters), Parse.decimal(pricePerLiter), parsedTotal())

    /** Aviso (não impede salvar: o abastecimento pode ser de uma data antiga). */
    val kmWarning: String?
        get() {
            val value = Parse.km(km) ?: return null
            val current = currentKm ?: return null
            return if (isNew && date == LocalDate.now() && value < current) {
                "Menor que o km atual (${Format.km(current)}). Confira."
            } else {
                null
            }
        }

    fun save(onSaved: () -> Unit) {
        if (saving) return
        val kmValue = Parse.km(km)?.takeIf { it > 0 } ?: return fail("Informe o km do painel.")
        val amounts = amounts ?: return fail("Preencha dois destes: litros, preço por litro, total.")
        val entry = FuelEntry(
            id = fuelId,
            vehicleId = vehicleId,
            date = date,
            odometerKm = kmValue,
            liters = amounts.liters,
            totalCents = amounts.totalCents,
            fuel = fuel,
            fullTank = fullTank,
            station = station.trim().ifEmpty { null },
            notes = notes.trim().ifEmpty { null },
        )
        saving = true
        error = null
        viewModelScope.launch {
            repository.saveFuel(entry)
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteFuel(fuelId)
            onDeleted()
        }
    }

    private fun fail(message: String) {
        error = message
    }
}

@Composable
fun FuelFormScreen(vehicleId: Long, fuelId: Long, onDone: () -> Unit) {
    val vm = carLogViewModel { FuelFormViewModel(it.repository, vehicleId, fuelId) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormScaffold(
        title = if (vm.isNew) "Novo abastecimento" else "Editar abastecimento",
        onBack = onDone,
        actions = {
            if (!vm.isNew) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Excluir abastecimento")
                }
            }
        },
    ) {
        if (!vm.loaded) return@FormScaffold
        val amounts = vm.amounts
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DateField("Data", vm.date, { vm.date = it }, Modifier.weight(1f))
            FormTextField(
                vm.km, { vm.km = it }, "Km no painel", Modifier.weight(1f),
                keyboardType = KeyboardType.Number,
            )
        }
        vm.kmWarning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        SelectField("Combustível", vm.fuel, pumpFuels, { it.label }, { vm.fuel = it })

        Text(
            "Preencha dois; o terceiro é calculado.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FormTextField(
                vm.liters, { vm.liters = it }, "Litros", Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                suffix = "L",
                supportingText = if (vm.liters.isBlank()) amounts?.let { "= ${Format.decimal(it.liters, 3)}" } else null,
            )
            FormTextField(
                vm.pricePerLiter, { vm.pricePerLiter = it }, "Preço por litro", Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal,
                prefix = "R$ ",
                supportingText = if (vm.pricePerLiter.isBlank()) amounts?.let { "= ${Format.pricePerLiter(it.pricePerLiter)}" } else null,
            )
        }
        FormTextField(
            vm.total, { vm.total = it }, "Total pago",
            keyboardType = KeyboardType.Decimal,
            prefix = "R$ ",
            supportingText = if (vm.total.isBlank()) amounts?.let { "= ${Format.money(it.totalCents)}" } else null,
        )

        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = vm.fullTank, role = Role.Switch, onValueChange = { vm.fullTank = it }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Encheu o tanque", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "O consumo é calculado entre dois tanques cheios. Desligue se colocou só uma parte.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = vm.fullTank, onCheckedChange = null)
        }

        FormTextField(
            vm.station, { vm.station = it }, "Posto (opcional)",
            capitalization = KeyboardCapitalization.Words,
        )
        FormTextField(vm.notes, { vm.notes = it }, "Observações", singleLine = false)
        FormError(vm.error)
        Button(onClick = { vm.save(onDone) }, modifier = Modifier.fillMaxWidth()) { Text("Salvar") }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Excluir abastecimento?",
            text = "Não dá para desfazer. O consumo é recalculado sem ele.",
            confirmLabel = "Excluir",
            onConfirm = {
                confirmDelete = false
                vm.delete(onDone)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
