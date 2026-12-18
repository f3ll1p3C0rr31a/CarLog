package com.fellipecorreia.carlog.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class LicenseStatusTest {
    private val today = LocalDate.of(2026, 12, 17)

    @Test
    fun `avisa a partir de 60 dias antes`() {
        assertEquals(DueLevel.OK, licenseStatus(today.plusDays(61), today).level)
        assertEquals(DueLevel.SOON, licenseStatus(today.plusDays(60), today).level)
        assertEquals(DueLevel.SOON, licenseStatus(today, today).level)
        assertEquals(DueLevel.OVERDUE, licenseStatus(today.minusDays(1), today).level)
    }

    @Test
    fun `conta os dias que faltam`() {
        assertEquals(100L, licenseStatus(today.plusDays(100), today).daysLeft)
        assertEquals(-3L, licenseStatus(today.minusDays(3), today).daysLeft)
    }
}
