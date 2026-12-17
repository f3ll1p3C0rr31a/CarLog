package com.fellipecorreia.carlog.domain

import com.fellipecorreia.carlog.data.db.OdometerPoint
import com.fellipecorreia.carlog.data.db.ServiceCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ReportsTest {
    private val today = LocalDate.of(2026, 12, 17)
    private fun d(y: Int, m: Int, day: Int = 10) = LocalDate.of(y, m, day)

    private val expenses = listOf(
        Expense(1, d(2026, 12), 10_000, ServiceCategory.OIL),
        Expense(1, d(2026, 12), 20_000, null),
        Expense(2, d(2026, 6), 264_337, ServiceCategory.TIRES),
        Expense(2, d(2025, 7), 15_000, ServiceCategory.SUSPENSION),
    )

    @Test
    fun `doze meses tem doze barras e deixa de fora o ano anterior`() {
        val r = buildReport(expenses, emptyList(), Period.lastTwelveMonths(today), null)
        assertTrue(r.monthly)
        assertEquals(12, r.buckets.size)
        assertEquals(YearMonth.of(2026, 1), r.buckets.first().month)
        assertEquals(294_337, r.totalCents)
        assertEquals(20_000, r.fuelCents)
        assertEquals(30_000, r.buckets.last().totalCents)
    }

    @Test
    fun `filtra por veiculo`() {
        val r = buildReport(expenses, emptyList(), Period.ALL, 1)
        assertEquals(30_000, r.totalCents)
        assertEquals(listOf(1L), r.byVehicle.map { it.vehicleId })
    }

    @Test
    fun `categorias do maior para o menor, combustivel com categoria nula`() {
        val r = buildReport(expenses, emptyList(), Period.year(2026), null)
        assertEquals(listOf(ServiceCategory.TIRES, null, ServiceCategory.OIL), r.byCategory.map { it.category })
    }

    @Test
    fun `periodo longo vira barras por ano`() {
        val old = expenses + Expense(1, d(2022, 1), 5_000, ServiceCategory.OTHER)
        val r = buildReport(old, emptyList(), Period.ALL, null)
        assertFalse(r.monthly)
        assertEquals((2022..2026).map { YearMonth.of(it, 1) }, r.buckets.map { it.month })
    }

    @Test
    fun `km rodados usa o ultimo km antes do periodo como base`() {
        val points = listOf(
            OdometerPoint(1, d(2025, 12, 20), 30_000),
            OdometerPoint(1, d(2026, 3), 31_000),
            OdometerPoint(1, d(2026, 12), 33_651),
        )
        assertEquals(3_651, kmDriven(points, Period.year(2026)))
        // Sem nada antes, a base é o menor km do período.
        assertEquals(2_651, kmDriven(points.drop(1), Period.year(2026)))
        assertNull(kmDriven(points, Period.year(2024)))
    }

    @Test
    fun `custo por km so conta veiculos com km conhecido`() {
        val points = listOf(OdometerPoint(1, d(2026, 1), 30_000), OdometerPoint(1, d(2026, 12), 31_000))
        val r = buildReport(expenses, points, Period.year(2026), null)
        assertEquals(1_000, r.kmDriven)
        assertEquals(30.0, r.centsPerKm!!, 1e-9) // só o veículo 1: R$ 300 / 1000 km
        assertFalse(r.kmCoversAll) // o veículo 2 teve gasto e ficou de fora
        assertTrue(buildReport(expenses, points, Period.year(2026), 1).kmCoversAll)
    }

    @Test
    fun `sem gastos fica vazio`() {
        assertTrue(buildReport(emptyList(), emptyList(), Period.ALL, null).isEmpty)
    }
}
