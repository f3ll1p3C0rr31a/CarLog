package com.fellipecorreia.carlog.domain

import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.ServiceCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PlanStatusTest {
    private val today = LocalDate.of(2026, 12, 17)

    private fun plan(km: Int? = null, months: Int? = null) = MaintenancePlan(
        id = 1, vehicleId = 1, title = "Troca de óleo", category = ServiceCategory.OIL,
        intervalKm = km, intervalMonths = months, warnKm = 500, warnDays = 30,
    )

    @Test
    fun `troca de oleo recem feita vence 6000 km depois`() {
        val status = planStatus(plan(km = 6_000), LastDone(today, 33_651), currentKm = 33_651, today = today)
        assertEquals(39_651, status.dueKm)
        assertEquals(6_000, status.kmLeft)
        assertNull(status.dueDate)
        assertEquals(DueLevel.OK, status.level)
    }

    @Test
    fun `dentro da antecedencia de km fica proxima`() {
        val status = planStatus(plan(km = 6_000), LastDone(today, 33_651), currentKm = 39_200, today = today)
        assertEquals(451, status.kmLeft)
        assertEquals(DueLevel.SOON, status.level)
    }

    @Test
    fun `passou do km fica atrasada`() {
        val status = planStatus(plan(km = 6_000), LastDone(today, 33_651), currentKm = 39_700, today = today)
        assertEquals(-49, status.kmLeft)
        assertEquals(DueLevel.OVERDUE, status.level)
    }

    @Test
    fun `por tempo vence no dia exato`() {
        val status = planStatus(plan(months = 6), LastDone(LocalDate.of(2026, 6, 17), 30_000), currentKm = 31_000, today = today)
        assertEquals(today, status.dueDate)
        assertEquals(0L, status.daysLeft)
        assertEquals(DueLevel.OVERDUE, status.level)
    }

    @Test
    fun `vale o que vencer primeiro entre km e tempo`() {
        // Rodou pouco (OK por km), mas o prazo de 6 meses (03/01/2027) está a 17 dias (SOON).
        val status = planStatus(
            plan(km = 6_000, months = 6), LastDone(LocalDate.of(2026, 7, 3), 30_000),
            currentKm = 31_000, today = today,
        )
        assertEquals(5_000, status.kmLeft)
        assertEquals(17L, status.daysLeft)
        assertEquals(DueLevel.SOON, status.level)
    }

    @Test
    fun `sem registro anterior nao ha como calcular`() {
        val status = planStatus(plan(km = 6_000), lastDone = null, currentKm = 10_000, today = today)
        assertNull(status.dueKm)
        assertEquals(DueLevel.UNKNOWN, status.level)
    }

    @Test
    fun `sem km atual o vencimento por km fica desconhecido`() {
        val status = planStatus(plan(km = 6_000), LastDone(today, 33_651), currentKm = null, today = today)
        assertEquals(39_651, status.dueKm)
        assertNull(status.kmLeft)
        assertEquals(DueLevel.UNKNOWN, status.level)
    }

    @Test
    fun `ordena do mais urgente para o menos urgente`() {
        val last = LastDone(today, 10_000)
        val ok = planStatus(plan(km = 6_000), last, currentKm = 10_000, today = today)
        val soon = planStatus(plan(km = 6_000), last, currentKm = 15_800, today = today)
        val overdue = planStatus(plan(km = 6_000), last, currentKm = 16_500, today = today)
        val unknown = planStatus(plan(km = 6_000), null, currentKm = 10_000, today = today)
        assertEquals(
            listOf(DueLevel.OVERDUE, DueLevel.SOON, DueLevel.OK, DueLevel.UNKNOWN),
            listOf(ok, unknown, overdue, soon).sortedWith(urgencyOrder).map { it.level },
        )
    }
}
