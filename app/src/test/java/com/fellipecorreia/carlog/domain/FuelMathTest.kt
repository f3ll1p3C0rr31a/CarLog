package com.fellipecorreia.carlog.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FuelMathTest {
    @Test
    fun `litros e total dao o preco`() {
        val a = completeFuel(40.0, null, 25_196)!!
        assertEquals(6.299, a.pricePerLiter, 1e-9)
    }

    @Test
    fun `litros e preco dao o total`() {
        assertEquals(25_196, completeFuel(40.0, 6.299, null)!!.totalCents)
    }

    @Test
    fun `preco e total dao os litros`() {
        assertEquals(40.0, completeFuel(null, 5.0, 20_000)!!.liters, 1e-9)
    }

    @Test
    fun `com os tres, valem litros e total`() {
        val a = completeFuel(40.0, 9.99, 20_000)!!
        assertEquals(5.0, a.pricePerLiter, 1e-9)
        assertEquals(20_000, a.totalCents)
    }

    @Test
    fun `um so ou zero nao basta`() {
        assertNull(completeFuel(40.0, null, null))
        assertNull(completeFuel(0.0, 5.0, null))
    }
}
