package com.fellipecorreia.carlog.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.fellipecorreia.carlog.AppContainer
import com.fellipecorreia.carlog.CarLogApplication
import com.fellipecorreia.carlog.ui.garage.GarageScreen
import com.fellipecorreia.carlog.ui.plan.PlanFormScreen
import com.fellipecorreia.carlog.ui.service.ServiceFormScreen
import com.fellipecorreia.carlog.ui.settings.SettingsScreen
import com.fellipecorreia.carlog.ui.vehicle.VehicleDetailScreen
import com.fellipecorreia.carlog.ui.vehicle.VehicleFormScreen
import kotlinx.serialization.Serializable

// Id 0 nas rotas de formulário = criar um novo.
@Serializable object GarageRoute
@Serializable object SettingsRoute
@Serializable data class VehicleDetailRoute(val vehicleId: Long)
@Serializable data class VehicleFormRoute(val vehicleId: Long = 0)
@Serializable data class ServiceFormRoute(val vehicleId: Long, val serviceId: Long = 0)
@Serializable data class PlanFormRoute(val vehicleId: Long, val planId: Long = 0)

/** ViewModel com acesso às dependências do app, preso à tela atual da navegação. */
@Composable
inline fun <reified VM : ViewModel> carLogViewModel(crossinline create: (AppContainer) -> VM): VM {
    val container = (LocalContext.current.applicationContext as CarLogApplication).container
    return viewModel { create(container) }
}

@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = GarageRoute) {
        composable<GarageRoute> {
            GarageScreen(
                onOpenVehicle = { nav.navigate(VehicleDetailRoute(it)) },
                onAddVehicle = { nav.navigate(VehicleFormRoute()) },
                onOpenSettings = { nav.navigate(SettingsRoute) },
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
        composable<SettingsRoute> {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}
