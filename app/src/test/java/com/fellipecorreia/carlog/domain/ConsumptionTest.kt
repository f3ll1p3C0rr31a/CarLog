package com.fellipecorreia.carlog.domain

import com.fellipecorreia.carlog.data.db.FuelEntry
import com.fellipecorreia.carlog.data.db.FuelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ConsumptionTest {
    private var nextId = 1L
    private fun fill(km: Int, liters: Double, full: Boolean = true, fuel: FuelType = FuelType.GASOLINE, cents: Long = (liters * 600).toLong()) =
        FuelEntry(
            id = nextId++, vehicleId = 1, date = LocalDate.of(2026, 1, 1).plusDays(km / 100L),
            odometerKm = km, liters = liters, totalCents = cents, fuel = fuel, fullTank = full,
        )

    @Test
    fun `primeiro tanque cheio nao tem consumo, o segundo tem`() {
        val result = consumption(listOf(fill(10_000, 40.0), fill(10_500, 40.0)))
        // Do mais recente para o mais antigo.
        assertEquals(12.5, result.stats[0].kmPerLiter!!, 1e-9)
        assertNull(result.stats[1].kmPerLiter)
        assertEquals(500, result.stats[0].kmSincePrevious)
        assertEquals(12.5, result.averageKmPerLiter!!, 1e-9)
    }

    @Test
    fun `parciais somam litros ao trecho e nao tem consumo proprio`() {
        val result = consumption(
            listOf(fill(10_000, 40.0), fill(10_200, 10.0, full = false), fill(10_600, 30.0)),
        )
        // 600 km com 10 + 30 litros.
        assertEquals(15.0, result.stats[0].kmPerLiter!!, 1e-9)
        assertNull(result.stats[1].kmPerLiter)
    }

    @Test
    fun `parcial antes do primeiro tanque cheio e ignorado`() {
        val result = consumption(listOf(fill(9_800, 10.0, full = false), fill(10_000, 40.0), fill(10_400, 40.0)))
        assertEquals(10.0, result.averageKmPerLiter!!, 1e-9)
    }

    @Test
    fun `media soma km e litros dos trechos, nao faz media das medias`() {
        val result = consumption(listOf(fill(0, 40.0), fill(400, 40.0), fill(1_400, 50.0)))
        // (400 + 1000) / (40 + 50)
        assertEquals(1_400 / 90.0, result.averageKmPerLiter!!, 1e-9)
    }

    @Test
    fun `media por combustivel usa o que foi queimado no trecho`() {
        val result = consumption(
            listOf(
                fill(0, 40.0, fuel = FuelType.ETHANOL),
                fill(300, 40.0, fuel = FuelType.GASOLINE), // queimou etanol: 300 km / 40 L
                fill(800, 40.0, fuel = FuelType.GASOLINE), // queimou gasolina: 500 km / 40 L
            ),
        )
        assertEquals(7.5, result.averageByFuel.getValue(FuelType.ETHANOL), 1e-9)
        assertEquals(12.5, result.averageByFuel.getValue(FuelType.GASOLINE), 1e-9)
    }

    @Test
    fun `custo por km sai dos trechos fechados`() {
        val result = consumption(listOf(fill(0, 40.0, cents = 24_000), fill(500, 40.0, cents = 25_000)))
        assertEquals(50.0, result.centsPerKm!!, 1e-9) // R$ 250 / 500 km
        assertEquals(49_000, result.totalCents)
    }

    @Test
    fun `sem abastecimentos nao quebra`() {
        val result = consumption(emptyList())
        assertNull(result.averageKmPerLiter)
        assertEquals(0, result.stats.size)
    }
}
