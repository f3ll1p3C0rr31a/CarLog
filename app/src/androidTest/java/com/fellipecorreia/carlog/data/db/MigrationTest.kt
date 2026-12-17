package com.fellipecorreia.carlog.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cada versão do banco que já foi para o celular precisa migrar sem perder
 * dado. Roda no emulador: ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), CarLogDatabase::class.java)

    @Test
    fun migra1para2MantendoOsDados() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO vehicle (id, type, brand, model, year, fuel, initialOdometerKm) " +
                    "VALUES (1, 'MOTORCYCLE', 'Marca', 'Modelo', 2021, 'GASOLINE', 17000)",
            )
            db.execSQL(
                "INSERT INTO service_record (id, vehicleId, date, odometerKm, category, title, laborCents) " +
                    "VALUES (1, 1, 20804, 33651, 'OIL', 'Troca de óleo', 0)",
            )
            db.execSQL(
                "INSERT INTO part_item (id, serviceId, name, quantity, unitPriceCents, position) " +
                    "VALUES (1, 1, 'Pneu', 1.0, 48936, 'dianteiro')",
            )
            db.execSQL(
                "INSERT INTO maintenance_plan (id, vehicleId, title, category, intervalKm, warnKm, warnDays) " +
                    "VALUES (1, 1, 'Troca de óleo', 'OIL', 6000, 500, 30)",
            )
            db.execSQL("INSERT INTO service_plan (serviceId, planId) VALUES (1, 1)")
        }

        // Valida o schema contra app/schemas/.../2.json.
        helper.runMigrationsAndValidate(DB, 2, true).use { db ->
            db.query("SELECT COUNT(*) FROM vehicle").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            db.query("SELECT position FROM part_item").use { it.moveToFirst(); assertEquals("dianteiro", it.getString(0)) }
            db.query("SELECT COUNT(*) FROM service_plan").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            // As tabelas novas existem e aceitam dados ligados ao que já havia.
            db.execSQL(
                "INSERT INTO fuel_entry (vehicleId, date, odometerKm, liters, totalCents, fuel, fullTank) " +
                    "VALUES (1, 20805, 33700, 5.2, 3300, 'GASOLINE', 1)",
            )
            db.execSQL(
                "INSERT INTO attachment (vehicleId, serviceId, fileName, addedOn) VALUES (1, 1, 'a.jpg', 20805)",
            )
            db.query("SELECT COUNT(*) FROM attachment").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
