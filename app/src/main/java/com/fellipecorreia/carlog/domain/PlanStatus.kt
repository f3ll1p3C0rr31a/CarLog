package com.fellipecorreia.carlog.domain

import com.fellipecorreia.carlog.data.db.MaintenancePlan
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Em ordem de urgência: a ordem das constantes é usada para ordenar. */
enum class DueLevel { OVERDUE, SOON, OK, UNKNOWN }

data class LastDone(val date: LocalDate, val km: Int?)

data class PlanStatus(
    val plan: MaintenancePlan,
    val lastDone: LastDone?,
    val dueKm: Int?,
    val dueDate: LocalDate?,
    /** Negativo quando já passou. */
    val kmLeft: Int?,
    /** Negativo quando já passou. */
    val daysLeft: Long?,
    val level: DueLevel,
)

/**
 * Próximo vencimento = última execução + intervalo, em km **ou** em meses: o
 * que vier primeiro manda no [DueLevel].
 */
fun planStatus(plan: MaintenancePlan, lastDone: LastDone?, currentKm: Int?, today: LocalDate): PlanStatus {
    val dueKm = if (lastDone?.km != null && plan.intervalKm != null) lastDone.km + plan.intervalKm else null
    val dueDate = if (lastDone != null && plan.intervalMonths != null) {
        lastDone.date.plusMonths(plan.intervalMonths.toLong())
    } else {
        null
    }
    val kmLeft = if (dueKm != null && currentKm != null) dueKm - currentKm else null
    val daysLeft = dueDate?.let { ChronoUnit.DAYS.between(today, it) }

    val level = when {
        kmLeft == null && daysLeft == null -> DueLevel.UNKNOWN
        (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0) -> DueLevel.OVERDUE
        (kmLeft != null && kmLeft <= plan.warnKm) || (daysLeft != null && daysLeft <= plan.warnDays) -> DueLevel.SOON
        else -> DueLevel.OK
    }
    return PlanStatus(plan, lastDone, dueKm, dueDate, kmLeft, daysLeft, level)
}

/** O mais urgente primeiro. */
val urgencyOrder: Comparator<PlanStatus> = compareBy<PlanStatus>(
    { it.level.ordinal },
    { it.kmLeft ?: Int.MAX_VALUE },
    { it.daysLeft ?: Long.MAX_VALUE },
)
