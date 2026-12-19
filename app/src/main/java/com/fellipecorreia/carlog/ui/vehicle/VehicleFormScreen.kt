package com.fellipecorreia.carlog.ui.vehicle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import com.fellipecorreia.carlog.domain.Parse
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.components.ConfirmDialog
import com.fellipecorreia.carlog.ui.components.FormError
import com.fellipecorreia.carlog.ui.components.FormScaffold
import com.fellipecorreia.carlog.ui.components.FormTextField
import com.fellipecorreia.carlog.ui.components.OptionalDateField
import com.fellipecorreia.carlog.ui.components.SelectField
import com.fellipecorreia.carlog.ui.label
import kotlinx.coroutines.launch
import java.time.LocalDate

class VehicleFormViewModel(
    private val repository: CarLogRepository,
    private val vehicleId: Long,
) : ViewModel() {
    val isNew = vehicleId == 0L
    var type by mutableStateOf(VehicleType.CAR)
    var brand by mutableStateOf("")
    var model by mutableStateOf("")
    var year by mutableStateOf("")
    var modelYear by mutableStateOf("")
    var nickname by mutableStateOf("")
    var plate by mutableStateOf("")
    var fuel by mutableStateOf(FuelType.FLEX)
    var initialKm by mutableStateOf("")
    var purchasedOn by mutableStateOf<LocalDate?>(null)
    var notes by mutableStateOf("")
    var color by mutableStateOf("")
    var renavam by mutableStateOf("")
    var chassis by mutableStateOf("")
    var loaded by mutableStateOf(isNew)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var saving = false

    init {
        if (!isNew) {
            viewModelScope.launch {
                repository.getVehicle(vehicleId)?.let { v ->
                    type = v.type
                    brand = v.brand
                    model = v.model
                    year = v.year?.toString().orEmpty()
                    modelYear = v.modelYear?.toString().orEmpty()
                    nickname = v.nickname.orEmpty()
                    plate = v.plate.orEmpty()
                    fuel = v.fuel
                    initialKm = v.initialOdometerKm?.toString().orEmpty()
                    purchasedOn = v.purchasedOn
                    notes = v.notes.orEmpty()
                    color = v.color.orEmpty()
                    renavam = v.renavam.orEmpty()
                    chassis = v.chassis.orEmpty()
                }
                loaded = true
            }
        }
    }

    fun save(onSaved: (Long) -> Unit) {
        if (saving) return
        if (brand.isBlank() || model.isBlank()) return fail("Informe marca e modelo.")
        val maxYear = LocalDate.now().year + 1
        val yearValue = year.trim().takeIf { it.isNotEmpty() }?.let {
            it.toIntOrNull()?.takeIf { y -> y in 1900..maxYear } ?: return fail("Ano de fabricação inválido.")
        }
        val modelYearValue = modelYear.trim().takeIf { it.isNotEmpty() }?.let {
            it.toIntOrNull()?.takeIf { y -> y in 1900..maxYear } ?: return fail("Ano modelo inválido.")
        }
        val renavamValue = renavam.takeIf { it.isNotBlank() }?.let {
            Parse.renavam(it) ?: return fail("RENAVAM inválido: são 11 dígitos.")
        }
        val kmValue = initialKm.takeIf { it.isNotBlank() }?.let { Parse.km(it) ?: return fail("Km inválido.") }
        if (purchasedOn?.isAfter(LocalDate.now()) == true) return fail("A data da compra está no futuro.")
        val vehicle = Vehicle(
            id = vehicleId,
            type = type,
            brand = brand.trim(),
            model = model.trim(),
            year = yearValue,
            nickname = nickname.trim().ifEmpty { null },
            plate = plate.trim().uppercase().ifEmpty { null },
            fuel = fuel,
            initialOdometerKm = kmValue,
            notes = notes.trim().ifEmpty { null },
            modelYear = modelYearValue,
            color = color.trim().ifEmpty { null },
            renavam = renavamValue,
            chassis = Parse.chassis(chassis).ifEmpty { null },
            purchasedOn = purchasedOn,
        )
        saving = true
        error = null
        viewModelScope.launch { onSaved(repository.saveVehicle(vehicle)) }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteVehicle(vehicleId)
            onDeleted()
        }
    }

    private fun fail(message: String) {
        error = message
    }
}

@Composable
fun VehicleFormScreen(
    vehicleId: Long,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    onDeleted: () -> Unit,
) {
    val vm = carLogViewModel { VehicleFormViewModel(it.repository, vehicleId) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormScaffold(
        title = if (vm.isNew) "Novo veículo" else "Editar veículo",
        onBack = onBack,
        actions = {
            if (!vm.isNew) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Excluir veículo")
                }
            }
        },
    ) {
        if (vm.loaded) {
            SelectField("Tipo", vm.type, VehicleType.entries, { it.label }, { vm.type = it })
            FormTextField(vm.brand, { vm.brand = it }, "Marca", capitalization = KeyboardCapitalization.Words)
            FormTextField(vm.model, { vm.model = it }, "Modelo", capitalization = KeyboardCapitalization.Words)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormTextField(
                    vm.year, { vm.year = it }, "Ano fabricação", Modifier.weight(1f),
                    keyboardType = KeyboardType.Number,
                )
                FormTextField(
                    vm.modelYear, { vm.modelYear = it }, "Ano modelo", Modifier.weight(1f),
                    keyboardType = KeyboardType.Number,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormTextField(
                    vm.plate, { vm.plate = it }, "Placa", Modifier.weight(1f),
                    capitalization = KeyboardCapitalization.Characters,
                )
                FormTextField(vm.color, { vm.color = it }, "Cor", Modifier.weight(1f))
            }
            SelectField("Combustível", vm.fuel, FuelType.entries, { it.label }, { vm.fuel = it })
            FormTextField(
                vm.nickname, { vm.nickname = it }, "Apelido (opcional)",
                supportingText = "Aparece no lugar de marca e modelo.",
            )
            FormTextField(
                vm.initialKm, { vm.initialKm = it }, "Km na compra (opcional)",
                keyboardType = KeyboardType.Number,
                suffix = "km",
                supportingText = "Para saber quanto você já rodou com ele.",
            )
            OptionalDateField(
                "Data da compra (opcional)", vm.purchasedOn, { vm.purchasedOn = it },
                supportingText = "Dá a média por mês. Km de antes dela fica no histórico, mas não conta como seu.",
            )
            FormTextField(
                vm.renavam, { vm.renavam = it }, "RENAVAM (opcional)",
                keyboardType = KeyboardType.Number,
                supportingText = "Está no documento (CRLV). Serve para IPVA, licenciamento e multas.",
            )
            FormTextField(
                vm.chassis, { vm.chassis = it }, "Chassi (opcional)",
                capitalization = KeyboardCapitalization.Characters,
            )
            FormTextField(vm.notes, { vm.notes = it }, "Observações", singleLine = false)
            FormError(vm.error)
            Button(onClick = { vm.save(onSaved) }, modifier = Modifier.fillMaxWidth()) { Text("Salvar") }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Excluir veículo?",
            text = "Apaga o veículo e todo o histórico dele: manutenções, peças, km e planos. Não dá para desfazer.",
            confirmLabel = "Excluir",
            onConfirm = {
                confirmDelete = false
                vm.delete(onDeleted)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
