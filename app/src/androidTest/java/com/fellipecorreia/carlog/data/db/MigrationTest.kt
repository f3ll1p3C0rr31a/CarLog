package com.fellipecorreia.carlog.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun migra2para3MantendoOsDados() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL(
                "INSERT INTO vehicle (id, type, brand, model, year, plate, fuel, initialOdometerKm, notes) " +
                    "VALUES (1, 'CAR', 'Marca', 'Modelo', 2010, 'AAA0A00', 'GASOLINE', 176000, 'obs')",
            )
            db.execSQL(
                "INSERT INTO fuel_entry (vehicleId, date, odometerKm, liters, totalCents, fuel, fullTank) " +
                    "VALUES (1, 20805, 176500, 40.0, 26000, 'GASOLINE', 1)",
            )
            db.execSQL("INSERT INTO attachment (vehicleId, fileName, addedOn) VALUES (1, 'doc.pdf', 20805)")
        }

        helper.runMigrationsAndValidate(DB, 3, true).use { db ->
            db.query("SELECT plate, notes, modelYear, color, renavam, chassis FROM vehicle").use {
                it.moveToFirst()
                assertEquals("AAA0A00", it.getString(0))
                assertEquals("obs", it.getString(1))
                // As colunas novas chegam vazias.
                (2..5).forEach { col -> assertTrue(it.isNull(col)) }
            }
            db.query("SELECT COUNT(*) FROM fuel_entry").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            db.query("SELECT COUNT(*) FROM attachment").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            db.execSQL(
                "UPDATE vehicle SET modelYear = 2011, color = 'Prata', renavam = '01234567890', " +
                    "chassis = 'ABC12345678901234' WHERE id = 1",
            )
            db.query("SELECT renavam FROM vehicle").use { it.moveToFirst(); assertEquals("01234567890", it.getString(0)) }
        }
    }

    @Test
    fun migra3para4MantendoOsDados() {
        helper.createDatabase(DB, 3).use { db ->
            db.execSQL(
                "INSERT INTO vehicle (id, type, brand, model, year, fuel, renavam) " +
                    "VALUES (1, 'CAR', 'Marca', 'Modelo', 2010, 'GASOLINE', '01234567890')",
            )
            db.execSQL("INSERT INTO attachment (vehicleId, fileName, addedOn) VALUES (1, 'doc.pdf', 20805)")
        }

        helper.runMigrationsAndValidate(DB, 4, true).use { db ->
            db.query("SELECT renavam FROM vehicle").use { it.moveToFirst(); assertEquals("01234567890", it.getString(0)) }
            db.query("SELECT COUNT(*) FROM attachment").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            // A tabela nova existe e começa vazia.
            db.query("SELECT COUNT(*) FROM driver_license").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            db.execSQL(
                "INSERT INTO driver_license (holder, number, categories, expiresOn, fileName) " +
                    "VALUES ('Titular', '01234567890', 'AB', 23153, 'cnh.pdf')",
            )
            db.query("SELECT categories FROM driver_license").use { it.moveToFirst(); assertEquals("AB", it.getString(0)) }
        }
    }

    @Test
    fun migra4para5MantendoOsDados() {
        helper.createDatabase(DB, 4).use { db ->
            db.execSQL(
                "INSERT INTO vehicle (id, type, brand, model, year, fuel, initialOdometerKm, renavam) " +
                    "VALUES (1, 'MOTORCYCLE', 'Marca', 'Modelo', 2021, 'GASOLINE', 17000, '01234567890')",
            )
            db.execSQL("INSERT INTO odometer_reading (id, vehicleId, date, km) VALUES (1, 1, 20805, 33700)")
            db.execSQL(
                "INSERT INTO driver_license (holder, expiresOn) VALUES ('Titular', 23153)",
            )
        }

        helper.runMigrationsAndValidate(DB, 5, true).use { db ->
            db.query("SELECT initialOdometerKm, renavam, purchasedOn FROM vehicle").use {
                it.moveToFirst()
                assertEquals(17000, it.getInt(0))
                assertEquals("01234567890", it.getString(1))
                assertTrue(it.isNull(2)) // a coluna nova chega vazia
            }
            db.query("SELECT km, note FROM odometer_reading").use {
                it.moveToFirst()
                assertEquals(33700, it.getInt(0))
                assertTrue(it.isNull(1))
            }
            db.query("SELECT COUNT(*) FROM driver_license").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            db.execSQL("UPDATE vehicle SET purchasedOn = 20087 WHERE id = 1")
            db.execSQL(
                "INSERT INTO odometer_reading (vehicleId, date, km, note) VALUES (1, 20101, 17808, 'Vistoria do DETRAN')",
            )
            db.query("SELECT note FROM odometer_reading WHERE km = 17808").use {
                it.moveToFirst()
                assertEquals("Vistoria do DETRAN", it.getString(0))
            }
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
