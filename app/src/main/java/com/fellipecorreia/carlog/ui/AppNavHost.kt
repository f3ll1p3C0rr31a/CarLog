package com.fellipecorreia.carlog.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.fellipecorreia.carlog.AppContainer
import com.fellipecorreia.carlog.CarLogApplication
import com.fellipecorreia.carlog.ui.fuel.FuelFormScreen
import com.fellipecorreia.carlog.ui.garage.GarageScreen
import com.fellipecorreia.carlog.ui.license.LicenseFormScreen
import com.fellipecorreia.carlog.ui.plan.PlanFormScreen
import com.fellipecorreia.carlog.ui.reports.ReportsScreen
import com.fellipecorreia.carlog.ui.service.ServiceFormScreen
import com.fellipecorreia.carlog.ui.settings.SettingsScreen
import com.fellipecorreia.carlog.ui.vehicle.VehicleDetailScreen
import com.fellipecorreia.carlog.ui.vehicle.VehicleFormScreen
import com.fellipecorreia.carlog.work.Notifications
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

// Id 0 nas rotas de formulário = criar um novo.
@Serializable object GarageRoute
@Serializable object SettingsRoute
@Serializable data class VehicleDetailRoute(val vehicleId: Long)
@Serializable data class VehicleFormRoute(val vehicleId: Long = 0)
@Serializable data class ServiceFormRoute(val vehicleId: Long, val serviceId: Long = 0)
@Serializable data class PlanFormRoute(val vehicleId: Long, val planId: Long = 0)
@Serializable data class FuelFormRoute(val vehicleId: Long, val fuelId: Long = 0)
@Serializable object ReportsRoute
@Serializable data class LicenseFormRoute(val licenseId: Long = 0)

/** Onde abrir quando o app vem de uma notificação. */
sealed interface Destination {
    data class Vehicle(val id: Long) : Destination
    data object Settings : Destination
}

/** ViewModel com acesso às dependências do app, preso à tela atual da navegação. */
@Composable
inline fun <reified VM : ViewModel> carLogViewModel(crossinline create: (AppContainer) -> VM): VM {
    val container = (LocalContext.current.applicationContext as CarLogApplication).container
    return viewModel { create(container) }
}

@Composable
fun AppNavHost(destination: MutableStateFlow<Destination?>) {
    val nav = rememberNavController()
    val pending by destination.collectAsState()
    LaunchedEffect(pending) {
        when (val target = pending) {
            is Destination.Vehicle -> nav.navigate(VehicleDetailRoute(target.id)) { popUpTo<GarageRoute>() }
            Destination.Settings -> nav.navigate(SettingsRoute) { popUpTo<GarageRoute>() }
            null -> return@LaunchedEffect
        }
        destination.value = null
    }
    AskNotificationPermissionOnce()

    NavHost(navController = nav, startDestination = GarageRoute) {
        composable<GarageRoute> {
            GarageScreen(
                onOpenVehicle = { nav.navigate(VehicleDetailRoute(it)) },
                onAddVehicle = { nav.navigate(VehicleFormRoute()) },
                onOpenSettings = { nav.navigate(SettingsRoute) },
                onOpenReports = { nav.navigate(ReportsRoute) },
                onOpenLicense = { nav.navigate(LicenseFormRoute(it)) },
                onAddLicense = { nav.navigate(LicenseFormRoute()) },
            )
        }
        composable<LicenseFormRoute> { entry ->
            LicenseFormScreen(
                licenseId = entry.toRoute<LicenseFormRoute>().licenseId,
                onDone = { nav.popBackStack() },
            )
        }
        composable<VehicleDetailRoute> { entry ->
            val vehicleId = entry.toRoute<VehicleDetailRoute>().vehicleId
            VehicleDetailScreen(
                vehicleId = vehicleId,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(VehicleFormRoute(vehicleId)) },
                onAddService = { nav.navigate(ServiceFormRoute(vehicleId)) },
                onOpenService = { nav.navigate(ServiceFormRoute(vehicleId, it)) },
                onAddPlan = { nav.navigate(PlanFormRoute(vehicleId)) },
                onOpenPlan = { nav.navigate(PlanFormRoute(vehicleId, it)) },
                onAddFuel = { nav.navigate(FuelFormRoute(vehicleId)) },
                onOpenFuel = { nav.navigate(FuelFormRoute(vehicleId, it)) },
            )
        }
        composable<VehicleFormRoute> { entry ->
            val vehicleId = entry.toRoute<VehicleFormRoute>().vehicleId
            VehicleFormScreen(
                vehicleId = vehicleId,
                onBack = { nav.popBackStack() },
                onSaved = { savedId ->
                    if (vehicleId == 0L) {
                        // Veículo novo: abre a página dele no lugar do formulário.
                        nav.navigate(VehicleDetailRoute(savedId)) { popUpTo<GarageRoute>() }
                    } else {
                        nav.popBackStack()
                    }
                },
                onDeleted = { nav.popBackStack<GarageRoute>(inclusive = false) },
            )
        }
        composable<ServiceFormRoute> { entry ->
            val route = entry.toRoute<ServiceFormRoute>()
            ServiceFormScreen(
                vehicleId = route.vehicleId,
                serviceId = route.serviceId,
                onDone = { nav.popBackStack() },
            )
        }
        composable<PlanFormRoute> { entry ->
            val route = entry.toRoute<PlanFormRoute>()
            PlanFormScreen(
                vehicleId = route.vehicleId,
                planId = route.planId,
                onDone = { nav.popBackStack() },
            )
        }
        composable<FuelFormRoute> { entry ->
            val route = entry.toRoute<FuelFormRoute>()
            FuelFormScreen(
                vehicleId = route.vehicleId,
                fuelId = route.fuelId,
                onDone = { nav.popBackStack() },
            )
        }
        composable<ReportsRoute> {
            ReportsScreen(onBack = { nav.popBackStack() })
        }
        composable<SettingsRoute> {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}

/**
 * No Android 13+, notificação precisa de permissão. Pede uma vez, na primeira
 * abertura; depois disso, só pelas Configurações (o Android não deixa insistir).
 */
@Composable
private fun AskNotificationPermissionOnce() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val prefs = (context.applicationContext as CarLogApplication).container.prefs
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) Notifications.createChannels(context)
    }
    LaunchedEffect(Unit) {
        if (!prefs.getBoolean(KEY_ASKED, false) && !Notifications.canPost(context)) {
            prefs.edit { putBoolean(KEY_ASKED, true) }
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private const val KEY_ASKED = "asked_notification_permission"
