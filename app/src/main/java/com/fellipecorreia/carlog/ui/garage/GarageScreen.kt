@file:OptIn(ExperimentalMaterial3Api::class)

package com.fellipecorreia.carlog.ui.garage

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Garage
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.VehicleOverview
import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.domain.licenseStatus
import com.fellipecorreia.carlog.ui.carLogViewModel
import com.fellipecorreia.carlog.ui.color
import com.fellipecorreia.carlog.ui.displayName
import com.fellipecorreia.carlog.ui.icon
import com.fellipecorreia.carlog.ui.licenseRemainingText
import com.fellipecorreia.carlog.ui.remainingText
import com.fellipecorreia.carlog.ui.subtitle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

class GarageViewModel(repository: CarLogRepository) : ViewModel() {
    /** Null enquanto carrega, para não piscar a tela de "nenhum veículo". */
    val vehicles: StateFlow<List<VehicleOverview>?> = repository.observeOverviews()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val licenses: StateFlow<List<DriverLicense>> = repository.observeLicenses()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun GarageScreen(
    onOpenVehicle: (Long) -> Unit,
    onAddVehicle: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenLicense: (Long) -> Unit,
    onAddLicense: () -> Unit,
) {
    val viewModel = carLogViewModel { GarageViewModel(it.repository) }
    val vehicles by viewModel.vehicles.collectAsStateWithLifecycle()
    val licenses by viewModel.licenses.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Garagem") },
                actions = {
                    IconButton(onClick = onOpenReports) {
                        Icon(Icons.Outlined.BarChart, contentDescription = "Relatórios de gastos")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Configurações e backup")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddVehicle,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Veículo") },
            )
        },
    ) { padding ->
        val list = vehicles
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyGarage(Modifier.padding(padding))
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(list, key = { it.vehicle.id }) { overview ->
                    VehicleCard(overview, onClick = { onOpenVehicle(overview.vehicle.id) })
                }
                item(key = "licenses") { LicenseHeader(empty = licenses.isEmpty(), onAdd = onAddLicense) }
                items(licenses, key = { "cnh-${it.id}" }) { license ->
                    LicenseCard(license, onClick = { onOpenLicense(license.id) })
                }
            }
        }
    }
}

@Composable
private fun VehicleCard(overview: VehicleOverview, onClick: () -> Unit) {
    val vehicle = overview.vehicle
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = vehicle.icon,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(vehicle.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    vehicle.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    overview.currentKm?.let(Format::km) ?: "Km não informado",
                    style = MaterialTheme.typography.bodyLarge,
                )
                val next = overview.plans.firstOrNull()
                if (next != null) {
                    Text(
                        "${next.plan.title}: ${next.remainingText}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = next.level.color(),
                    )
                } else {
                    Text(
                        "Nenhuma manutenção programada",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LicenseHeader(empty: Boolean, onAdd: () -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Habilitação", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("CNH")
            }
        }
        if (empty) {
            Text(
                "Cadastre a CNH para ter o documento à mão e ser avisado antes de ela vencer.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LicenseCard(license: DriverLicense, onClick: () -> Unit) {
    val today = LocalDate.now()
    val status = licenseStatus(license.expiresOn, today)
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Badge,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(license.holder, style = MaterialTheme.typography.titleMedium)
                license.subtitle.takeIf { it.isNotEmpty() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Text("Validade: ${Format.date(license.expiresOn)}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    licenseRemainingText(license.expiresOn, today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = status.level.color(),
                )
            }
        }
    }
}

@Composable
private fun EmptyGarage(modifier: Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.Garage,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(16.dp))
        Text("Nenhum veículo cadastrado", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Toque em \"Veículo\" para cadastrar o primeiro.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
