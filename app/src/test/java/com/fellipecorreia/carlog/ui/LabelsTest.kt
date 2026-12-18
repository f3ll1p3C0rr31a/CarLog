package com.fellipecorreia.carlog.ui

import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
