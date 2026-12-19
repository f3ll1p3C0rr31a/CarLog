package com.fellipecorreia.carlog.server

import com.fellipecorreia.carlog.backup.BackupData
import com.fellipecorreia.carlog.data.db.Attachment
import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DocumentMirrorTest {
    private val day = LocalDate.of(2026, 12, 19)
    private val moto = Vehicle(
        id = 1, type = VehicleType.MOTORCYCLE, brand = "Marca", model = "Moto", year = 2021, modelYear = 2022,
        fuel = FuelType.GASOLINE, plate = "AAA0A00", renavam = "01234567890", initialOdometerKm = 16_481,
        purchasedOn = LocalDate.of(2024, 12, 30),
    )
    private val car = Vehicle(id = 2, type = VehicleType.CAR, brand = "Outra", model = "Carro", nickname = "Carro: da casa")

    private fun data(
        attachments: List<Attachment>,
        services: List<ServiceRecord> = emptyList(),
        licenses: List<DriverLicense> = emptyList(),
    ) = BackupData(
        exportedAt = "", vehicles = listOf(moto, car), odometerReadings = emptyList(), services = services,
        parts = emptyList(), plans = emptyList(), servicePlans = emptyList(), attachments = attachments, licenses = licenses,
    )

    @Test
    fun `um arquivo por anexo com nome legivel`() {
        val services = listOf(
            ServiceRecord(id = 10, vehicleId = 2, date = LocalDate.of(2026, 10, 30), category = ServiceCategory.ENGINE, title = "Retentores"),
            ServiceRecord(id = 11, vehicleId = 2, date = LocalDate.of(2026, 11, 17), category = ServiceCategory.BRAKES, title = "Freios"),
        )
        val plan = DocumentMirror.plan(
            data(
                attachments = listOf(
                    Attachment(vehicleId = 1, fileName = "u1.pdf", title = "CRLV-e 2024", addedOn = day),
                    Attachment(vehicleId = 1, fileName = "u2.jpg", title = null, addedOn = day),
                    // O mesmo orçamento em duas manutenções: vai uma vez só.
                    Attachment(vehicleId = 2, serviceId = 11, fileName = "u3.jpg", title = "Orçamento", addedOn = day),
                    Attachment(vehicleId = 2, serviceId = 10, fileName = "u3.jpg", title = "Orçamento", addedOn = day),
                    Attachment(vehicleId = 2, serviceId = 11, fileName = "u4.jpg", title = null, addedOn = day),
                ),
                services = services,
                licenses = listOf(DriverLicense(id = 1, holder = "Titular", expiresOn = day, fileName = "u5.pdf")),
            ),
        )
        assertEquals(
            mapOf(
                "Marca Moto/Dados do veículo.txt" to "text",
                "Marca Moto/CRLV-e 2024.pdf" to "u1.pdf",
                "Marca Moto/Documento 2026-12-19.jpg" to "u2.jpg",
                "Carro- da casa/Dados do veículo.txt" to "text",
                "Carro- da casa/Manutenções/2026-10-30 Orçamento.jpg" to "u3.jpg",
                "Carro- da casa/Manutenções/2026-11-17 Freios.jpg" to "u4.jpg",
                "Habilitação/CNH Titular.pdf" to "u5.pdf",
            ),
            plan.mapValues { (_, s) -> if (s is MirrorSource.File) s.fileName else "text" },
        )
    }

    @Test
    fun `nomes repetidos ganham numero`() {
        val plan = DocumentMirror.plan(
            data(
                listOf(
                    Attachment(vehicleId = 1, fileName = "b.pdf", title = "Recibo", addedOn = day),
                    Attachment(vehicleId = 1, fileName = "a.pdf", title = "recibo", addedOn = day),
                ),
            ),
        )
        assertTrue("Marca Moto/recibo.pdf" in plan)
        assertTrue("Marca Moto/Recibo (2).pdf" in plan)
    }

    @Test
    fun `veiculos com o mesmo nome nao dividem pasta`() {
        val twin = moto.copy(id = 3, plate = "BBB1B11")
        val data = data(emptyList()).copy(vehicles = listOf(moto, twin))
        val folders = DocumentMirror.plan(data).keys.map { it.substringBefore('/') }.toSet()
        assertEquals(setOf("Marca Moto (AAA0A00)", "Marca Moto (BBB1B11)"), folders)
    }

    @Test
    fun `dados do veiculo em texto e chave que muda com o conteudo`() {
        val text = DocumentMirror.vehicleInfo(moto)
        assertTrue(text, "Placa: AAA0A00" in text)
        assertTrue(text, "RENAVAM: 01234567890" in text)
        assertTrue(text, "Compra: 30/12/2024, com 16.481 km" in text)
        assertTrue(text, "Moto · 2021/2022 · Gasolina" in text)
        assertNotEquals(
            MirrorSource.Text(text).key,
            MirrorSource.Text(DocumentMirror.vehicleInfo(moto.copy(color = "Vermelha"))).key,
        )
        assertEquals("file:a.pdf", MirrorSource.File("a.pdf").key)
    }

    @Test
    fun `nome seguro para arquivo`() {
        assertEquals("a-b- c", DocumentMirror.safeName("a/b:  c..."))
        assertEquals(120, DocumentMirror.safeName("x".repeat(300)).length)
    }
}
