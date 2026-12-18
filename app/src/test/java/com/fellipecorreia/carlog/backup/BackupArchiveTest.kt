package com.fellipecorreia.carlog.backup

import com.fellipecorreia.carlog.data.db.Attachment
import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.data.db.FuelEntry
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveTest {
    @get:Rule val tmp = TemporaryFolder()

    private val data = BackupData(
        exportedAt = "2026-12-17T12:00:00Z",
        vehicles = listOf(Vehicle(id = 1, type = VehicleType.CAR, brand = "Marca", model = "Modelo")),
        odometerReadings = emptyList(),
        services = listOf(
            ServiceRecord(id = 1, vehicleId = 1, date = LocalDate.of(2026, 11, 17), category = ServiceCategory.BRAKES, title = "Freios"),
        ),
        parts = emptyList(),
        plans = emptyList(),
        servicePlans = emptyList(),
        fuelEntries = listOf(
            FuelEntry(id = 1, vehicleId = 1, date = LocalDate.of(2026, 12, 1), odometerKm = 180_000, liters = 40.5, totalCents = 25_000, fuel = FuelType.GASOLINE),
        ),
        attachments = listOf(
            Attachment(id = 1, vehicleId = 1, serviceId = 1, fileName = "recibo.jpg", addedOn = LocalDate.of(2026, 12, 17)),
            Attachment(id = 2, vehicleId = 1, fileName = "contrato.pdf", title = "Contrato", addedOn = LocalDate.of(2026, 12, 17)),
        ),
    )

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun `ida e volta leva os dados e os arquivos`() {
        val source = tmp.newFolder("origem")
        File(source, "recibo.jpg").writeBytes(byteArrayOf(1, 2, 3))
        File(source, "contrato.pdf").writeBytes("%PDF-1.4".toByteArray())
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, data, source)

        val target = tmp.newFolder("destino")
        val read = BackupArchive.read(ByteArrayInputStream(out.toByteArray()), target)
        assertEquals(data, read)
        assertArrayEquals(byteArrayOf(1, 2, 3), File(target, "recibo.jpg").readBytes())
        assertTrue(File(target, "contrato.pdf").isFile)
    }

    @Test
    fun `cnh vai com o arquivo dela`() {
        val withLicense = data.copy(
            licenses = listOf(
                DriverLicense(id = 1, holder = "Titular", number = "01234567890", categories = "AB", expiresOn = LocalDate.of(2033, 5, 23), fileName = "cnh.pdf"),
            ),
        )
        val source = tmp.newFolder("origem")
        File(source, "cnh.pdf").writeBytes("%PDF-1.4".toByteArray())
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, withLicense, source)

        val target = tmp.newFolder("destino")
        val read = BackupArchive.read(ByteArrayInputStream(out.toByteArray()), target)
        assertEquals(withLicense, read)
        assertTrue(File(target, "cnh.pdf").isFile)
    }

    @Test
    fun `recusa cnh com nome de arquivo perigoso`() {
        val bad = data.copy(
            licenses = listOf(DriverLicense(holder = "Titular", expiresOn = LocalDate.of(2033, 5, 23), fileName = "../carlog.db")),
        )
        val zip = zipOf(BackupArchive.JSON_ENTRY to BackupCodec.encode(bad).toByteArray())
        assertThrows(IllegalArgumentException::class.java) {
            BackupArchive.read(ByteArrayInputStream(zip), tmp.newFolder("destino"))
        }
    }

    @Test
    fun `arquivo que sumiu do disco nao impede o backup`() {
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, data, tmp.newFolder("vazia"))
        val read = BackupArchive.read(ByteArrayInputStream(out.toByteArray()), tmp.newFolder("destino"))
        assertEquals(2, read.attachments.size)
    }

    @Test
    fun `aceita o backup antigo, so em JSON`() {
        val old = BackupCodec.encode(data.copy(format = 1, fuelEntries = emptyList(), attachments = emptyList()))
            .replace(Regex(",\\s*\"fuelEntries\": \\[\\s*]"), "")
            .replace(Regex(",\\s*\"attachments\": \\[\\s*]"), "")
        val read = BackupArchive.read(ByteArrayInputStream(old.toByteArray()), tmp.newFolder())
        assertEquals(1, read.services.size)
        assertTrue(read.fuelEntries.isEmpty())
    }

    @Test
    fun `recusa nome de arquivo que sairia da pasta`() {
        val zip = zipOf(
            BackupArchive.JSON_ENTRY to BackupCodec.encode(data.copy(attachments = emptyList())).toByteArray(),
            "attachments/../carlog.db" to byteArrayOf(0),
        )
        val target = tmp.newFolder("destino")
        assertThrows(IllegalArgumentException::class.java) {
            BackupArchive.read(ByteArrayInputStream(zip), target)
        }
        assertFalse(File(target.parentFile, "carlog.db").exists())
    }

    @Test
    fun `zip sem o json nao e backup`() {
        val zip = zipOf("outra-coisa.txt" to byteArrayOf(1))
        val error = assertThrows(IllegalArgumentException::class.java) {
            BackupArchive.read(ByteArrayInputStream(zip), tmp.newFolder())
        }
        assertEquals(BackupCodec.NOT_A_BACKUP, error.message)
    }

    @Test
    fun `nomes seguros`() {
        assertTrue(BackupArchive.isSafeFileName("3f2a9c1e-0b7d-4c1a-9e55-1c2b3d4e5f60.jpg"))
        assertFalse(BackupArchive.isSafeFileName("../x.jpg"))
        assertFalse(BackupArchive.isSafeFileName("pasta/x.jpg"))
        assertFalse(BackupArchive.isSafeFileName(".oculto"))
        assertFalse(BackupArchive.isSafeFileName(""))
    }

    @Test
    fun `hash ignora a hora da exportacao e muda com os dados`() {
        val later = data.copy(exportedAt = "2027-01-01T00:00:00Z")
        assertEquals(BackupCodec.contentHash(data), BackupCodec.contentHash(later))
        val changed = data.copy(services = data.services.map { it.copy(title = "Outro") })
        assertFalse(BackupCodec.contentHash(data) == BackupCodec.contentHash(changed))
    }
}
