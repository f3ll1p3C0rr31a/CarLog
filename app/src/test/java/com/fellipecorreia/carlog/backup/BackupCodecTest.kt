package com.fellipecorreia.carlog.backup

import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.OdometerReading
import com.fellipecorreia.carlog.data.db.PartItem
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.data.db.ServicePlanRef
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BackupCodecTest {
    private val sample = BackupData(
        exportedAt = "2026-12-17T12:00:00Z",
        vehicles = listOf(
            Vehicle(id = 1, type = VehicleType.MOTORCYCLE, brand = "Marca", model = "Modelo", year = 2021, fuel = FuelType.GASOLINE, initialOdometerKm = 17_000, purchasedOn = LocalDate.of(2024, 12, 30)),
        ),
        odometerReadings = listOf(
            OdometerReading(id = 1, vehicleId = 1, date = LocalDate.of(2026, 12, 1), km = 33_000),
            OdometerReading(id = 2, vehicleId = 1, date = LocalDate.of(2025, 1, 13), km = 17_808, note = "Vistoria do DETRAN"),
        ),
        services = listOf(
            ServiceRecord(id = 1, vehicleId = 1, date = LocalDate.of(2026, 12, 17), odometerKm = 33_651, category = ServiceCategory.OIL, title = "Troca de óleo", laborCents = 3_000),
        ),
        parts = listOf(PartItem(id = 1, serviceId = 1, name = "Óleo 10W30", quantity = 1.2, unitPriceCents = 4_590)),
        plans = listOf(MaintenancePlan(id = 1, vehicleId = 1, title = "Troca de óleo", category = ServiceCategory.OIL, intervalKm = 6_000)),
        servicePlans = listOf(ServicePlanRef(serviceId = 1, planId = 1)),
    )

    @Test
    fun `ida e volta preserva tudo`() {
        assertEquals(sample, BackupCodec.decode(BackupCodec.encode(sample)))
    }

    @Test
    fun `datas vao como texto legivel`() {
        assertTrue(BackupCodec.encode(sample).contains("\"2026-12-17\""))
    }

    @Test
    fun `campo desconhecido de versao futura e ignorado`() {
        val withExtra = BackupCodec.encode(sample).replaceFirst("{", "{\n  \"campoNovo\": 1,")
        assertEquals(sample, BackupCodec.decode(withExtra))
    }

    @Test
    fun `backup do formato 5 chega sem data da compra e sem observacao`() {
        val old = """
            {"app": "CarLog", "format": 5, "exportedAt": "2026-12-17T12:00:00Z",
             "vehicles": [{"id": 1, "type": "CAR", "brand": "Marca", "model": "Modelo", "initialOdometerKm": 176218}],
             "odometerReadings": [{"id": 1, "vehicleId": 1, "date": "2026-12-01", "km": 180000}],
             "services": [], "parts": [], "plans": [], "servicePlans": []}
        """.trimIndent()
        val data = BackupCodec.decode(old)
        assertEquals(176_218, data.vehicles.single().initialOdometerKm)
        assertNull(data.vehicles.single().purchasedOn)
        assertNull(data.odometerReadings.single().note)
    }

    @Test
    fun `recusa arquivo que nao e backup`() {
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode("""{"nome": "outra coisa"}""") }
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode("não é json") }
        val otherApp = BackupCodec.encode(sample.copy(app = "OutroApp"))
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(otherApp) }
    }

    @Test
    fun `recusa formato mais novo que o app`() {
        val future = BackupCodec.encode(sample.copy(format = BackupCodec.FORMAT + 1))
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(future) }
    }
}
