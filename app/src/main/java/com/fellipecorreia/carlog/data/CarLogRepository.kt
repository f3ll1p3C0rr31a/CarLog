package com.fellipecorreia.carlog.data

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.room.withTransaction
import com.fellipecorreia.carlog.data.db.Attachment
import com.fellipecorreia.carlog.data.db.CarLogDatabase
import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.data.db.FuelEntry
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.OdometerPoint
import com.fellipecorreia.carlog.data.db.OdometerReading
import com.fellipecorreia.carlog.data.db.PartItem
import com.fellipecorreia.carlog.data.db.ServicePlanRef
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.domain.Consumption
import com.fellipecorreia.carlog.domain.Expense
import com.fellipecorreia.carlog.domain.LastDone
import com.fellipecorreia.carlog.domain.Ownership
import com.fellipecorreia.carlog.domain.PlanStatus
import com.fellipecorreia.carlog.domain.consumption
import com.fellipecorreia.carlog.domain.ownedPoints
import com.fellipecorreia.carlog.domain.ownership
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

    data class Service(val record: ServiceRecord, val totalCents: Long, val attachmentCount: Int) : HistoryItem {
        override val date: LocalDate get() = record.date
        override val km: Int? get() = record.odometerKm
    }

    data class Km(val reading: OdometerReading) : HistoryItem {
        override val date: LocalDate get() = reading.date
        override val km: Int get() = reading.km
    }

    /** A compra do veículo, com o km de então: vem do cadastro, não é um registro. */
    data class Purchase(override val date: LocalDate, override val km: Int?) : HistoryItem
}

data class VehicleDetail(
    val overview: VehicleOverview,
    val history: List<HistoryItem>,
    /** Só manutenções; o combustível está em [fuel]. */
    val totalSpentCents: Long,
    val fuel: Consumption,
    val documents: List<Attachment>,
    /** Null sem km na compra ou sem ter rodado desde ela. */
    val ownership: Ownership?,
)

data class ServiceWithDetails(
    val record: ServiceRecord,
    val parts: List<PartItem>,
    val planIds: Set<Long>,
    val attachments: List<Attachment>,
)

/** Anexo num formulário, antes de salvar. */
data class AttachmentDraft(val fileName: String, val title: String? = null)

data class ReportInput(
    val vehicles: List<Vehicle>,
    val expenses: List<Expense>,
    val points: List<OdometerPoint>,
)

class CarLogRepository(
    private val db: CarLogDatabase,
    private val prefs: SharedPreferences,
    private val files: AttachmentStore,
) {
    private val vehicleDao = db.vehicleDao()
    private val odometerDao = db.odometerDao()
    private val serviceDao = db.serviceDao()
    private val planDao = db.planDao()
    private val fuelDao = db.fuelDao()
    private val licenseDao = db.licenseDao()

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
        combine(
            fuelDao.observeForVehicle(vehicleId),
            serviceDao.observeAttachmentCounts(),
            serviceDao.observeVehicleDocuments(vehicleId),
            ::Triple,
        ),
    ) { overview, services, costs, readings, (fuel, attachmentCounts, documents) ->
        if (overview == null) return@combine null
        val partsByService = costs.associate { it.serviceId to it.partsCents }
        val countByService = attachmentCounts.associate { it.serviceId to it.count }
        val serviceItems = services.map {
            HistoryItem.Service(it, it.laborCents + (partsByService[it.id] ?: 0), countByService[it.id] ?: 0)
        }
        val vehicle = overview.vehicle
        val purchase = vehicle.purchasedOn?.let { HistoryItem.Purchase(it, vehicle.initialOdometerKm) }
        val history = (serviceItems + readings.map { HistoryItem.Km(it) } + listOfNotNull(purchase))
            .sortedWith(compareByDescending<HistoryItem> { it.date }.thenByDescending { it.km ?: 0 })
        // A data do km atual: a do registro com o maior km.
        val kmDate = (
            services.mapNotNull { s -> s.odometerKm?.let { it to s.date } } +
                readings.map { it.km to it.date } +
                fuel.map { it.odometerKm to it.date }
            ).maxWithOrNull(compareBy({ it.first }, { it.second }))?.second
        VehicleDetail(
            overview,
            history,
            serviceItems.sumOf { it.totalCents },
            consumption(fuel),
            documents,
            ownership(vehicle, overview.currentKm, kmDate),
        )
    }

    fun observeReportInput(): Flow<ReportInput> = combine(
        vehicleDao.observeAll(),
        serviceDao.observeTotals(),
        fuelDao.observeAll(),
        vehicleDao.observeOdometerPoints(),
    ) { vehicles, services, fuel, points ->
        val expenses = services.map { Expense(it.vehicleId, it.date, it.totalCents, it.category) } +
            fuel.map { Expense(it.vehicleId, it.date, it.totalCents, null) }
        ReportInput(vehicles, expenses, ownedPoints(vehicles, points))
    }

    suspend fun currentKm(vehicleId: Long): Int? =
        vehicleDao.observeCurrentKm().first().find { it.vehicleId == vehicleId }?.km

    // Veículos

    suspend fun getVehicle(id: Long): Vehicle? = vehicleDao.get(id)

    suspend fun saveVehicle(vehicle: Vehicle): Long =
        if (vehicle.id == 0L) vehicleDao.insert(vehicle) else vehicle.id.also { vehicleDao.update(vehicle) }

    /** Apaga o veículo e, em cascata, todo o histórico e os anexos dele. */
    suspend fun deleteVehicle(id: Long) {
        val names = serviceDao.attachmentNamesForVehicle(id)
        vehicleDao.delete(id)
        deleteUnreferenced(names)
    }

    // Km

    suspend fun addReading(vehicleId: Long, km: Int, date: LocalDate) {
        odometerDao.insert(OdometerReading(vehicleId = vehicleId, date = date, km = km))
    }

    suspend fun deleteReading(id: Long) = odometerDao.delete(id)

    // Manutenções

    suspend fun getService(id: Long): ServiceWithDetails? {
        val record = serviceDao.get(id) ?: return null
        return ServiceWithDetails(
            record,
            serviceDao.getParts(id),
            serviceDao.getPlanIds(id).toSet(),
            serviceDao.getAttachments(id),
        )
    }

    suspend fun saveService(
        record: ServiceRecord,
        parts: List<PartItem>,
        planIds: Set<Long>,
        attachments: List<AttachmentDraft>,
    ): Long {
        var removed = emptyList<String>()
        val id = db.withTransaction {
            val id = if (record.id == 0L) serviceDao.insert(record) else record.id.also { serviceDao.update(record) }
            serviceDao.deleteParts(id)
            serviceDao.insertParts(parts.map { it.copy(id = 0, serviceId = id) })
            serviceDao.deletePlanRefs(id)
            serviceDao.insertPlanRefs(planIds.map { ServicePlanRef(serviceId = id, planId = it) })
            val old = serviceDao.getAttachments(id)
            val addedOn = old.associate { it.fileName to it.addedOn }
            serviceDao.deleteAttachments(id)
            serviceDao.insertAttachments(
                attachments.map {
                    Attachment(
                        vehicleId = record.vehicleId,
                        serviceId = id,
                        fileName = it.fileName,
                        title = it.title,
                        addedOn = addedOn[it.fileName] ?: LocalDate.now(),
                    )
                },
            )
            removed = old.map { it.fileName } - attachments.map { it.fileName }.toSet()
            id
        }
        deleteUnreferenced(removed)
        return id
    }

    suspend fun deleteService(id: Long) {
        val names = serviceDao.getAttachments(id).map { it.fileName }
        serviceDao.delete(id)
        deleteUnreferenced(names)
    }

    // Documentos do veículo

    suspend fun addVehicleDocument(vehicleId: Long, fileName: String, title: String?) {
        serviceDao.insertAttachment(
            Attachment(vehicleId = vehicleId, fileName = fileName, title = title, addedOn = LocalDate.now()),
        )
    }

    suspend fun deleteAttachment(id: Long) {
        val attachment = serviceDao.getAttachment(id) ?: return
        serviceDao.deleteAttachment(id)
        deleteUnreferenced(listOf(attachment.fileName))
    }

    /** Um mesmo arquivo pode estar em mais de um registro: só sai do disco quando ninguém mais o usa. */
    private suspend fun deleteUnreferenced(names: Collection<String>) {
        if (names.isEmpty()) return
        val stillUsed = referencedFiles()
        files.delete(names.filter { it !in stillUsed })
    }

    private suspend fun referencedFiles(): Set<String> =
        (serviceDao.allAttachmentNames() + licenseDao.fileNames()).toSet()

    suspend fun sweepAttachments() = files.sweep(referencedFiles())

    // Habilitação (CNH)

    fun observeLicenses(): Flow<List<DriverLicense>> = licenseDao.observeAll()

    suspend fun getLicense(id: Long): DriverLicense? = licenseDao.get(id)

    /** O arquivo antigo sai do disco se foi trocado ou removido. */
    suspend fun saveLicense(license: DriverLicense): Long {
        val oldFile = if (license.id == 0L) null else licenseDao.get(license.id)?.fileName
        val id = if (license.id == 0L) licenseDao.insert(license) else license.id.also { licenseDao.update(license) }
        oldFile?.takeIf { it != license.fileName }?.let { deleteUnreferenced(listOf(it)) }
        return id
    }

    suspend fun deleteLicense(id: Long) {
        val file = licenseDao.get(id)?.fileName
        licenseDao.delete(id)
        file?.let { deleteUnreferenced(listOf(it)) }
    }

    // Abastecimentos

    suspend fun getFuel(id: Long): FuelEntry? = fuelDao.get(id)

    suspend fun lastFuel(vehicleId: Long): FuelEntry? = fuelDao.last(vehicleId)

    suspend fun saveFuel(entry: FuelEntry): Long =
        if (entry.id == 0L) fuelDao.insert(entry) else entry.id.also { fuelDao.update(entry) }

    suspend fun deleteFuel(id: Long) = fuelDao.delete(id)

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
