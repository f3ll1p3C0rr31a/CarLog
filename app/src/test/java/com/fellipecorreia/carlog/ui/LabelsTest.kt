package com.fellipecorreia.carlog.ui

import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class LabelsTest {
    private val car = Vehicle(type = VehicleType.CAR, brand = "Marca", model = "Modelo", fuel = FuelType.GASOLINE)

    @Test
    fun `ano mostra fabricacao e modelo so quando diferem`() {
        assertEquals("2010/2011", car.copy(year = 2010, modelYear = 2011).yearText)
        assertEquals("2013", car.copy(year = 2013, modelYear = 2013).yearText)
        assertEquals("2013", car.copy(year = 2013).yearText)
        assertEquals("2014", car.copy(modelYear = 2014).yearText)
        assertNull(car.yearText)
    }

    @Test
    fun `subtitulo usa ano de fabricacao e modelo`() {
        assertEquals("2010/2011 · Gasolina · AAA0A00", car.copy(year = 2010, modelYear = 2011, plate = "AAA0A00").subtitle)
    }

    @Test
    fun `dados do documento so com o que esta preenchido`() {
        val filled = car.copy(
            year = 2010, modelYear = 2011, plate = "AAA0A00", color = "Prata",
            renavam = "01234567890", chassis = "ABC12345678901234",
        )
        assertEquals(
            listOf(
                "Placa" to "AAA0A00",
                "RENAVAM" to "01234567890",
                "Chassi" to "ABC12345678901234",
                "Ano" to "2010/2011",
                "Cor" to "Prata",
            ),
            filled.documentFields,
        )
        assertEquals(emptyList<Pair<String, String>>(), car.copy(plate = " ").documentFields)
    }
}

class LicenseLabelsTest {
    private val today = LocalDate.of(2026, 12, 17)

    @Test
    fun `tempo ate a validade em anos e meses quando longe`() {
        assertEquals("faltam 6 anos e 5 meses", licenseRemainingText(LocalDate.of(2033, 5, 23), today))
        assertEquals("faltam 2 anos", licenseRemainingText(LocalDate.of(2028, 12, 17), today))
        assertEquals("faltam 1 ano e 1 mês", licenseRemainingText(LocalDate.of(2028, 1, 20), today))
        assertEquals("faltam 3 meses", licenseRemainingText(LocalDate.of(2027, 3, 20), today))
    }

    @Test
    fun `tempo ate a validade em dias quando perto ou vencida`() {
        assertEquals("faltam 45 dias", licenseRemainingText(today.plusDays(45), today))
        assertEquals("falta 1 dia", licenseRemainingText(today.plusDays(1), today))
        assertEquals("vence hoje", licenseRemainingText(today, today))
        assertEquals("venceu ontem", licenseRemainingText(today.minusDays(1), today))
        assertEquals("venceu há 10 dias", licenseRemainingText(today.minusDays(10), today))
    }

    @Test
    fun `subtitulo da cnh`() {
        val license = DriverLicense(holder = "Titular", number = "01234567890", categories = "AB", expiresOn = today)
        assertEquals("Categoria AB · registro 01234567890", license.subtitle)
        assertEquals("", license.copy(number = null, categories = " ").subtitle)
    }
}
