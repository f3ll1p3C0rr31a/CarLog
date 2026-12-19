package com.fellipecorreia.carlog.domain

import com.fellipecorreia.carlog.data.db.OdometerPoint
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class OwnershipTest {
    private val bought = LocalDate.of(2024, 12, 30)
    private val moto = Vehicle(
        id = 1, type = VehicleType.MOTORCYCLE, brand = "Marca", model = "Modelo",
        initialOdometerKm = 16_481, purchasedOn = bought,
    )

    @Test
    fun `km rodados e media mensal desde a compra`() {
        val o = ownership(moto, 33_651, LocalDate.of(2026, 12, 17))!!
        assertEquals(17_170, o.kmDriven)
        assertEquals(bought, o.since)
        // 717 dias de posse: 17.170 / 717 × 30,4375 ≈ 729 km por mês.
        assertEquals(729, o.kmPerMonth)
    }

    @Test
    fun `sem data da compra mostra so os km`() {
        val o = ownership(moto.copy(purchasedOn = null), 33_651, LocalDate.of(2026, 12, 17))!!
        assertEquals(17_170, o.kmDriven)
        assertNull(o.since)
        assertNull(o.kmPerMonth)
    }

    @Test
    fun `menos de um mes de dados nao tem media`() {
        assertNull(ownership(moto, 17_000, bought.plusDays(10))!!.kmPerMonth)
    }

    @Test
    fun `sem km na compra ou sem rodar nao ha o que mostrar`() {
        assertNull(ownership(moto.copy(initialOdometerKm = null), 33_651, LocalDate.of(2026, 12, 17)))
        assertNull(ownership(moto, 16_481, LocalDate.of(2026, 12, 17)))
        assertNull(ownership(moto, null, null))
    }

    @Test
    fun `leituras do dono anterior saem e a compra vira ponto`() {
        val other = Vehicle(id = 2, type = VehicleType.CAR, brand = "Outra", model = "Sem data")
        val points = listOf(
            OdometerPoint(1, LocalDate.of(2022, 9, 1), 4_183),
            OdometerPoint(1, LocalDate.of(2025, 1, 13), 17_808),
            OdometerPoint(1, bought, 16_500),
            OdometerPoint(2, LocalDate.of(2020, 1, 1), 100_000),
        )
        val owned = ownedPoints(listOf(moto, other), points)
        assertEquals(
            setOf(
                OdometerPoint(1, LocalDate.of(2025, 1, 13), 17_808),
                OdometerPoint(1, bought, 16_500), // do próprio dia da compra: fica
                OdometerPoint(1, bought, 16_481), // a compra
                OdometerPoint(2, LocalDate.of(2020, 1, 1), 100_000), // sem data da compra: tudo fica
            ),
            owned.toSet(),
        )
    }

    @Test
    fun `relatorio de todo o periodo conta a partir da compra`() {
        val points = ownedPoints(
            listOf(moto),
            listOf(
                OdometerPoint(1, LocalDate.of(2022, 9, 1), 4_183),
                OdometerPoint(1, LocalDate.of(2026, 12, 17), 33_651),
            ),
        )
        assertEquals(17_170, kmDriven(points, Period.ALL))
    }
}
