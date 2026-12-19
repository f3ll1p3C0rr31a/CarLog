package com.fellipecorreia.carlog.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * Com dados reais no celular, subir [version] exige migração (de preferência
 * `autoMigrations`) e teste. Nunca `fallbackToDestructiveMigration`: apagaria
 * o histórico dos veículos.
 */
@Database(
    entities = [
        Vehicle::class,
        OdometerReading::class,
        ServiceRecord::class,
        PartItem::class,
        MaintenancePlan::class,
        ServicePlanRef::class,
        FuelEntry::class,
        Attachment::class,
        DriverLicense::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        // 1 -> 2 (v0.3.0): tabelas novas de abastecimento e de fotos.
        AutoMigration(from = 1, to = 2),
        // 2 -> 3 (v0.4.0): dados do documento no veículo (ano modelo, cor, RENAVAM, chassi).
        AutoMigration(from = 2, to = 3),
        // 3 -> 4 (v0.5.0): tabela nova de habilitações (CNH).
        AutoMigration(from = 3, to = 4),
        // 4 -> 5 (v0.6.0): data da compra no veículo e observação na leitura de km.
        AutoMigration(from = 4, to = 5),
    ],
)
@TypeConverters(Converters::class)
abstract class CarLogDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun odometerDao(): OdometerDao
    abstract fun serviceDao(): ServiceDao
    abstract fun planDao(): PlanDao
    abstract fun fuelDao(): FuelDao
    abstract fun licenseDao(): LicenseDao
    abstract fun backupDao(): BackupDao

    companion object {
        fun build(context: Context): CarLogDatabase =
            Room.databaseBuilder(context, CarLogDatabase::class.java, "carlog.db").build()
    }
}
