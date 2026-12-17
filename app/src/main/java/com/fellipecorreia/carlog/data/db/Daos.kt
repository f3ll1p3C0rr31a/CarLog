package com.fellipecorreia.carlog.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

data class VehicleKm(val vehicleId: Long, val km: Int?)

data class PlanExecution(val planId: Long, val serviceId: Long, val date: LocalDate, val km: Int?)

data class ServiceCost(val serviceId: Long, val partsCents: Long)

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicle ORDER BY id")
    fun observeAll(): Flow<List<Vehicle>>

    @Query("SELECT * FROM vehicle WHERE id = :id")
    suspend fun get(id: Long): Vehicle?

    @Query("SELECT * FROM vehicle ORDER BY id")
    suspend fun getAll(): List<Vehicle>

    @Query("SELECT COUNT(*) FROM vehicle")
    suspend fun count(): Int

    @Insert
    suspend fun insert(vehicle: Vehicle): Long

    @Update
    suspend fun update(vehicle: Vehicle)

    @Query("DELETE FROM vehicle WHERE id = :id")
    suspend fun delete(id: Long)

    /**
     * Km atual = o maior km conhecido, venha de onde vier: leitura manual,
     * manutenção ou o km inicial do cadastro.
     */
    @Query(
        """
        SELECT v.id AS vehicleId, MAX(k.km) AS km
        FROM vehicle v
        LEFT JOIN (
            SELECT vehicleId, km FROM odometer_reading
            UNION ALL
            SELECT vehicleId, odometerKm AS km FROM service_record WHERE odometerKm IS NOT NULL
            UNION ALL
            SELECT id AS vehicleId, initialOdometerKm AS km FROM vehicle WHERE initialOdometerKm IS NOT NULL
        ) k ON k.vehicleId = v.id
        GROUP BY v.id
        """,
    )
    fun observeCurrentKm(): Flow<List<VehicleKm>>
}

@Dao
interface OdometerDao {
    @Query("SELECT * FROM odometer_reading WHERE vehicleId = :vehicleId ORDER BY date DESC, km DESC")
    fun observeForVehicle(vehicleId: Long): Flow<List<OdometerReading>>

    @Insert
    suspend fun insert(reading: OdometerReading): Long

    @Query("DELETE FROM odometer_reading WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ServiceDao {
    @Query("SELECT * FROM service_record WHERE vehicleId = :vehicleId ORDER BY date DESC, odometerKm DESC, id DESC")
    fun observeForVehicle(vehicleId: Long): Flow<List<ServiceRecord>>

    @Query(
        """
        SELECT s.id AS serviceId,
               COALESCE(CAST(ROUND(SUM(p.quantity * p.unitPriceCents)) AS INTEGER), 0) AS partsCents
        FROM service_record s LEFT JOIN part_item p ON p.serviceId = s.id
        WHERE s.vehicleId = :vehicleId
        GROUP BY s.id
        """,
    )
    fun observePartsCost(vehicleId: Long): Flow<List<ServiceCost>>

    /** Todas as execuções de planos, da mais recente para a mais antiga. */
    @Query(
        """
        SELECT sp.planId AS planId, s.id AS serviceId, s.date AS date, s.odometerKm AS km
        FROM service_plan sp JOIN service_record s ON s.id = sp.serviceId
        ORDER BY s.date DESC, s.odometerKm DESC
        """,
    )
    fun observePlanExecutions(): Flow<List<PlanExecution>>

    @Query("SELECT * FROM service_record WHERE id = :id")
    suspend fun get(id: Long): ServiceRecord?

    @Query("SELECT COUNT(*) FROM service_record WHERE vehicleId = :vehicleId AND category = :category AND date = :date")
    suspend fun countOn(vehicleId: Long, category: ServiceCategory, date: LocalDate): Int

    @Query("SELECT * FROM part_item WHERE serviceId = :serviceId ORDER BY id")
    suspend fun getParts(serviceId: Long): List<PartItem>

    @Query("SELECT planId FROM service_plan WHERE serviceId = :serviceId")
    suspend fun getPlanIds(serviceId: Long): List<Long>

    @Insert
    suspend fun insert(record: ServiceRecord): Long

    @Update
    suspend fun update(record: ServiceRecord)

    @Query("DELETE FROM service_record WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert
    suspend fun insertParts(parts: List<PartItem>)

    @Query("DELETE FROM part_item WHERE serviceId = :serviceId")
    suspend fun deleteParts(serviceId: Long)

    @Insert
    suspend fun insertPlanRefs(refs: List<ServicePlanRef>)

    @Query("DELETE FROM service_plan WHERE serviceId = :serviceId")
    suspend fun deletePlanRefs(serviceId: Long)
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM maintenance_plan ORDER BY vehicleId, title")
    fun observeAll(): Flow<List<MaintenancePlan>>

    @Query("SELECT * FROM maintenance_plan WHERE vehicleId = :vehicleId ORDER BY title")
    suspend fun getForVehicle(vehicleId: Long): List<MaintenancePlan>

    @Query("SELECT * FROM maintenance_plan WHERE id = :id")
    suspend fun get(id: Long): MaintenancePlan?

    @Insert
    suspend fun insert(plan: MaintenancePlan): Long

    @Update
    suspend fun update(plan: MaintenancePlan)

    @Query("DELETE FROM maintenance_plan WHERE id = :id")
    suspend fun delete(id: Long)
}

/** Leitura e escrita em bloco, só para backup e restauração. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM vehicle") suspend fun vehicles(): List<Vehicle>
    @Query("SELECT * FROM odometer_reading") suspend fun readings(): List<OdometerReading>
    @Query("SELECT * FROM service_record") suspend fun services(): List<ServiceRecord>
    @Query("SELECT * FROM part_item") suspend fun parts(): List<PartItem>
    @Query("SELECT * FROM maintenance_plan") suspend fun plans(): List<MaintenancePlan>
    @Query("SELECT * FROM service_plan") suspend fun servicePlans(): List<ServicePlanRef>

    // Apagados dos filhos para o pai, sem depender do ON DELETE CASCADE.
    @Query("DELETE FROM service_plan") suspend fun clearServicePlans()
    @Query("DELETE FROM part_item") suspend fun clearParts()
    @Query("DELETE FROM service_record") suspend fun clearServices()
    @Query("DELETE FROM odometer_reading") suspend fun clearReadings()
    @Query("DELETE FROM maintenance_plan") suspend fun clearPlans()
    @Query("DELETE FROM vehicle") suspend fun clearVehicles()

    @Insert suspend fun insertVehicles(items: List<Vehicle>)
    @Insert suspend fun insertReadings(items: List<OdometerReading>)
    @Insert suspend fun insertServices(items: List<ServiceRecord>)
    @Insert suspend fun insertParts(items: List<PartItem>)
    @Insert suspend fun insertPlans(items: List<MaintenancePlan>)
    @Insert suspend fun insertServicePlans(items: List<ServicePlanRef>)
}
