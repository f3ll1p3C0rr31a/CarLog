package com.fellipecorreia.carlog.ui.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartScaleTest {
    private fun top(maxCents: Long): Long {
        val step = niceStep(maxCents)
        return step * gridLevels(maxCents, step)
    }

    @Test
    fun `topo da grade fica perto do maior valor`() {
        assertEquals(4_000_00L, top(3_200_00)) // antes ia até R$ 6 mil
        assertEquals(1_000_00L, top(1_000_00))
        assertEquals(300_00L, top(252_00))
        assertEquals(10_000_00L, top(8_922_68))
    }

    @Test
    fun `grade tem de uma a cinco linhas e cobre o maximo`() {
        for (max in listOf(1L, 99L, 150_00L, 2_643_37L, 54_552_00L, 999_999_99L)) {
            val step = niceStep(max)
            val levels = gridLevels(max, step)
            assertTrue("max=$max levels=$levels", levels in 1..5)
            assertTrue("max=$max step=$step", step * levels >= max)
        }
    }

    @Test
    fun `sem gasto usa passo minimo`() {
        assertEquals(100_00L, niceStep(0))
        assertEquals(1, gridLevels(0, 100_00))
    }
}
