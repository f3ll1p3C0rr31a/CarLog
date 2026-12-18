package com.fellipecorreia.carlog.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Avisa a partir de tantos dias antes da validade: dá tempo de marcar o exame médico. */
const val LICENSE_WARN_DAYS = 60

data class LicenseStatus(val expiresOn: LocalDate, val daysLeft: Long, val level: DueLevel)

fun licenseStatus(expiresOn: LocalDate, today: LocalDate): LicenseStatus {
    val days = ChronoUnit.DAYS.between(today, expiresOn)
    val level = when {
        days < 0 -> DueLevel.OVERDUE
        days <= LICENSE_WARN_DAYS -> DueLevel.SOON
        else -> DueLevel.OK
    }
    return LicenseStatus(expiresOn, days, level)
}
