package com.fellipecorreia.carlog.data.db

import android.content.Context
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
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class CarLogDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun odometerDao(): OdometerDao
    abstract fun serviceDao(): ServiceDao
    abstract fun planDao(): PlanDao
    abstract fun backupDao(): BackupDao

    companion object {
        fun build(context: Context): CarLogDatabase =
            Room.databaseBuilder(context, CarLogDatabase::class.java, "carlog.db").build()
    }
}
