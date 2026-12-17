package com.fellipecorreia.carlog.data

import com.fellipecorreia.carlog.data.db.CarLogDatabase
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.data.db.ServicePlanRef
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import java.time.LocalDate

/**
 * Os veículos da casa, gravados na primeira abertura do app (ver
 * [CarLogRepository.applyInitialDataIfNeeded]). Tudo é editável depois.
 *
 * O repositório é público: aqui entra só modelo, ano e km — nunca placa,
 * nome de pessoa ou outro dado que identifique alguém.
 */
internal object InitialData {
    suspend fun insert(db: CarLogDatabase) {
        val vehicles = db.vehicleDao()
        val services = db.serviceDao()
        val plans = db.planDao()

        val adv = vehicles.insert(
            Vehicle(
                type = VehicleType.MOTORCYCLE,
                brand = "Honda",
                model = "ADV",
                year = 2021,
                fuel = FuelType.GASOLINE,
                initialOdometerKm = 17_000, // km na compra
            ),
        )
        val oilPlan = plans.insert(
            MaintenancePlan(
                vehicleId = adv,
                title = "Troca de óleo",
                category = ServiceCategory.OIL,
                intervalKm = 6_000,
            ),
        )
        val oilChange = services.insert(
            ServiceRecord(
                vehicleId = adv,
                date = LocalDate.of(2026, 12, 17),
                odometerKm = 33_651,
                category = ServiceCategory.OIL,
                title = "Troca de óleo",
            ),
        )
        services.insertPlanRefs(listOf(ServicePlanRef(serviceId = oilChange, planId = oilPlan)))

        vehicles.insert(
            Vehicle(
                type = VehicleType.CAR,
                brand = "Nissan",
                model = "March 1.0",
                year = 2013,
                fuel = FuelType.FLEX,
            ),
        )
        vehicles.insert(
            Vehicle(
                type = VehicleType.CAR,
                brand = "Suzuki",
                model = "SX4",
                year = 2010,
                fuel = FuelType.GASOLINE,
            ),
        )
    }
}
