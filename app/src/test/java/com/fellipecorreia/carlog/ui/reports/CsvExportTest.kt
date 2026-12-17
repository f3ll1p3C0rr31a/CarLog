package com.fellipecorreia.carlog.ui.reports

import com.fellipecorreia.carlog.backup.BackupData
import com.fellipecorreia.carlog.data.db.FuelEntry
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.PartItem
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CsvExportTest {
    private val csv = CsvExport.build(
        BackupData(
            exportedAt = "",
            vehicles = listOf(Vehicle(id = 1, type = VehicleType.CAR, brand = "Marca", model = "Modelo")),
            odometerReadings = emptyList(),
            services = listOf(
                ServiceRecord(id = 1, vehicleId = 1, date = LocalDate.of(2026, 11, 17), category = ServiceCategory.BRAKES, title = "Freios; dianteiros", laborCents = 30_000),
            ),
            parts = listOf(PartItem(id = 1, serviceId = 1, name = "Pastilhas", unitPriceCents = 18_000)),
            plans = emptyList(),
            servicePlans = emptyList(),
            fuelEntries = listOf(
                FuelEntry(id = 1, vehicleId = 1, date = LocalDate.of(2026, 1, 2), odometerKm = 1_000, liters = 40.5, totalCents = 25_000, fuel = FuelType.ETHANOL, fullTank = false),
            ),
        ),
    )
    private val lines = csv.removePrefix("﻿").trimEnd().split("\r\n")

    @Test
    fun `comeca com BOM e cabecalho`() {
        assertTrue(csv.startsWith("﻿Veículo;Data;"))
    }

    @Test
    fun `ordena por data e usa virgula decimal`() {
        assertEquals(3, lines.size)
        assertEquals("Marca Modelo;02/01/2026;1000;Abastecimento;Etanol;Parcial;;40,5;250,00", lines[1])
    }

    @Test
    fun `soma pecas e mao de obra e protege o ponto e virgula`() {
        assertEquals("Marca Modelo;17/11/2026;;Manutenção;Freios;\"Freios; dianteiros: Pastilhas\";;;480,00", lines[2])
    }
}
