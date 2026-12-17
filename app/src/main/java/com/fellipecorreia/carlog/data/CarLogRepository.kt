package com.fellipecorreia.carlog.data

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.room.withTransaction
import com.fellipecorreia.carlog.data.db.CarLogDatabase
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.OdometerReading
import com.fellipecorreia.carlog.data.db.PartItem
import com.fellipecorreia.carlog.data.db.ServicePlanRef
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.domain.LastDone
import com.fellipecorreia.carlog.domain.PlanStatus
import com.fellipecorreia.carlog.domain.planStatus
import com.fellipecorreia.carlog.domain.urgencyOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class VehicleOverview(
    val vehicle: Vehicle,
    val currentKm: Int?,
    /** Do mais urgente para o menos urgente. */
    val plans: List<PlanStatus>,
)

sealed interface HistoryItem {
    val date: LocalDate
    val km: Int?

    data class Service(val record: ServiceRecord, val totalCents: Long) : HistoryItem {
        override val date: LocalDate get() = record.date
        override val km: Int? get() = record.odometerKm
    }

    data class Km(val reading: OdometerReading) : HistoryItem {
        override val date: LocalDate get() = reading.date
        override val km: Int get() = reading.km
    }
}

data class VehicleDetail(
    val overview: VehicleOverview,
    val history: List<HistoryItem>,
    val totalSpentCents: Long,
)

data class ServiceWithDetails(
    val record: ServiceRecord,
    val parts: List<PartItem>,
    val planIds: Set<Long>,
)

class CarLogRepository(
    private val db: CarLogDatabase,
    private val prefs: SharedPreferences,
) {
    private val vehicleDao = db.vehicleDao()
    private val odometerDao = db.odometerDao()
    private val serviceDao = db.serviceDao()
    private val planDao = db.planDao()

    fun observeOverviews(): Flow<List<VehicleOverview>> = combine(
        vehicleDao.observeAll(),
        vehicleDao.observeCurrentKm(),
        planDao.observeAll(),
        serviceDao.observePlanExecutions(),
    ) { vehicles, kms, plans, executions ->
        val today = LocalDate.now()
        val kmByVehicle = kms.associate { it.vehicleId to it.km }
        // As execuções vêm da mais recente para a mais antiga: a primeira de
        // cada plano é a última vez que ele foi feito.
        val lastByPlan = executions.groupBy { it.planId }
            .mapValues { (_, list) -> list.first().let { LastDone(it.date, it.km) } }
        vehicles.map { vehicle ->
            val km = kmByVehicle[vehicle.id]
            VehicleOverview(
                vehicle = vehicle,
                currentKm = km,
                plans = plans.filter { it.vehicleId == vehicle.id }
                    .map { planStatus(it, lastByPlan[it.id], km, today) }
                    .sortedWith(urgencyOrder),
            )
        }
    }

    fun observeVehicleDetail(vehicleId: Long): Flow<VehicleDetail?> = combine(
        observeOverviews().map { list -> list.find { it.vehicle.id == vehicleId } },
        serviceDao.observeForVehicle(vehicleId),
        serviceDao.observePartsCost(vehicleId),
        odometerDao.observeForVehicle(vehicleId),
    ) { overview, services, costs, readings ->
        if (overview == null) return@combine null
        val partsByService = costs.associate { it.serviceId to it.partsCents }
        val serviceItems = services.map { HistoryItem.Service(it, it.laborCents + (partsByService[it.id] ?: 0)) }
        val history = (serviceItems + readings.map { HistoryItem.Km(it) })
            .sortedWith(compareByDescending<HistoryItem> { it.date }.thenByDescending { it.km ?: 0 })
        VehicleDetail(overview, history, serviceItems.sumOf { it.totalCents })
    }

    suspend fun currentKm(vehicleId: Long): Int? =
        vehicleDao.observeCurrentKm().first().find { it.vehicleId == vehicleId }?.km

    // Veículos

    suspend fun getVehicle(id: Long): Vehicle? = vehicleDao.get(id)

    suspend fun saveVehicle(vehicle: Vehicle): Long =
        if (vehicle.id == 0L) vehicleDao.insert(vehicle) else vehicle.id.also { vehicleDao.update(vehicle) }

    /** Apaga o veículo e, em cascata, todo o histórico dele. */
    suspend fun deleteVehicle(id: Long) = vehicleDao.delete(id)

    // Km

    suspend fun addReading(vehicleId: Long, km: Int, date: LocalDate) {
        odometerDao.insert(OdometerReading(vehicleId = vehicleId, date = date, km = km))
    }

    suspend fun deleteReading(id: Long) = odometerDao.delete(id)

    // Manutenções

    suspend fun getService(id: Long): ServiceWithDetails? {
        val record = serviceDao.get(id) ?: return null
        return ServiceWithDetails(record, serviceDao.getParts(id), serviceDao.getPlanIds(id).toSet())
    }

    suspend fun saveService(record: ServiceRecord, parts: List<PartItem>, planIds: Set<Long>): Long =
        db.withTransaction {
            val id = if (record.id == 0L) serviceDao.insert(record) else record.id.also { serviceDao.update(record) }
            serviceDao.deleteParts(id)
            serviceDao.insertParts(parts.map { it.copy(id = 0, serviceId = id) })
            serviceDao.deletePlanRefs(id)
            serviceDao.insertPlanRefs(planIds.map { ServicePlanRef(serviceId = id, planId = it) })
            id
        }

    suspend fun deleteService(id: Long) = serviceDao.delete(id)

    // Planos

    suspend fun plansFor(vehicleId: Long): List<MaintenancePlan> = planDao.getForVehicle(vehicleId)

    suspend fun getPlan(id: Long): MaintenancePlan? = planDao.get(id)

    suspend fun savePlan(plan: MaintenancePlan): Long =
        if (plan.id == 0L) planDao.insert(plan) else plan.id.also { planDao.update(plan) }

    suspend fun deletePlan(id: Long) = planDao.delete(id)

    // Dados iniciais

    /**
     * Roda os passos de [InitialData] que esta instalação ainda não rodou, cada
     * um uma única vez. Apagar um registro criado por eles não o traz de volta.
     */
    suspend fun applyInitialDataIfNeeded() {
        // A v0.2.0 gravava só um "já rodou", que equivale ao passo 1.
        val legacy = if (prefs.getBoolean(KEY_INITIAL_DATA_LEGACY, false)) 1 else 0
        val done = prefs.getInt(KEY_INITIAL_DATA_STEPS, legacy)
        InitialData.steps.withIndex().drop(done).forEach { (index, step) ->
            db.withTransaction { step(db) }
            prefs.edit { putInt(KEY_INITIAL_DATA_STEPS, index + 1) }
        }
    }

    private companion object {
        const val KEY_INITIAL_DATA_LEGACY = "initial_data_applied"
        const val KEY_INITIAL_DATA_STEPS = "initial_data_steps"
    }
}
