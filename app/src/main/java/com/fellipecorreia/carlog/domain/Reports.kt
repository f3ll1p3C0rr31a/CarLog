package com.fellipecorreia.carlog.domain

import com.fellipecorreia.carlog.data.db.OdometerPoint
import com.fellipecorreia.carlog.data.db.ServiceCategory
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Um gasto: manutenção (com categoria) ou abastecimento (categoria nula). */
data class Expense(
    val vehicleId: Long,
    val date: LocalDate,
    val cents: Long,
    val category: ServiceCategory?,
) {
    val isFuel: Boolean get() = category == null
}

/** Intervalo de datas, inclusive nas duas pontas; null = sem limite. */
data class Period(val from: LocalDate?, val to: LocalDate?) {
    operator fun contains(date: LocalDate): Boolean =
        (from == null || date >= from) && (to == null || date <= to)

    companion object {
        val ALL = Period(null, null)

        /** Do primeiro dia de 11 meses atrás até hoje: 12 meses completos no gráfico. */
        fun lastTwelveMonths(today: LocalDate) = Period(today.withDayOfMonth(1).minusMonths(11), today)

        fun year(year: Int) = Period(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
    }
}

/** Uma barra do gráfico: um mês ou, em períodos longos, um ano. */
data class Bucket(val month: YearMonth, val serviceCents: Long, val fuelCents: Long) {
    val totalCents: Long get() = serviceCents + fuelCents
}

/** [category] nula = combustível. */
data class CategoryTotal(val category: ServiceCategory?, val cents: Long)

data class VehicleTotal(val vehicleId: Long, val cents: Long, val kmDriven: Int?) {
    val centsPerKm: Double? get() = kmDriven?.let { cents.toDouble() / it }
}

data class Report(
    val totalCents: Long,
    val serviceCents: Long,
    val fuelCents: Long,
    val buckets: List<Bucket>,
    /** true: uma barra por mês; false: uma por ano. */
    val monthly: Boolean,
    /** Do maior para o menor. */
    val byCategory: List<CategoryTotal>,
    /** Do maior para o menor. */
    val byVehicle: List<VehicleTotal>,
    val kmDriven: Int?,
    /** Só com os veículos de km conhecido no período, para não inflar o valor. */
    val centsPerKm: Double?,
    /** false quando algum veículo com gasto ficou fora do custo por km (sem km no período). */
    val kmCoversAll: Boolean = true,
) {
    val isEmpty: Boolean get() = totalCents == 0L && byCategory.isEmpty()
}

/** Períodos de até este tanto de meses viram barras por mês; acima, por ano. */
private const val MAX_MONTHLY_BARS = 24

/**
 * Junta os gastos do [period] (e de um veículo só, se [vehicleId] não for nulo).
 * Km rodados = maior km no período − último km antes dele (ou o menor km do
 * período, se não houver nada antes).
 */
fun buildReport(
    expenses: List<Expense>,
    points: List<OdometerPoint>,
    period: Period,
    vehicleId: Long?,
): Report {
    val selected = expenses.filter { it.date in period && (vehicleId == null || it.vehicleId == vehicleId) }
    val serviceCents = selected.filterNot { it.isFuel }.sumOf { it.cents }
    val fuelCents = selected.filter { it.isFuel }.sumOf { it.cents }

    val byCategory = selected.groupBy { it.category }
        .map { (category, list) -> CategoryTotal(category, list.sumOf { it.cents }) }
        .filter { it.cents > 0 }
        .sortedByDescending { it.cents }

    val vehicleIds = (selected.map { it.vehicleId } + points.map { it.vehicleId })
        .toSet()
        .filter { vehicleId == null || it == vehicleId }
    val pointsByVehicle = points.groupBy { it.vehicleId }
    val byVehicle = vehicleIds.map { id ->
        VehicleTotal(
            vehicleId = id,
            cents = selected.filter { it.vehicleId == id }.sumOf { it.cents },
            kmDriven = kmDriven(pointsByVehicle[id].orEmpty(), period),
        )
    }.filter { it.cents > 0 || it.kmDriven != null }.sortedByDescending { it.cents }

    val withKm = byVehicle.filter { it.kmDriven != null }
    val kmDriven = withKm.sumOf { it.kmDriven ?: 0 }.takeIf { withKm.isNotEmpty() }
    val centsPerKm = kmDriven?.let { km -> withKm.sumOf { it.cents }.toDouble() / km }

    val (buckets, monthly) = buckets(selected, period)
    return Report(
        totalCents = serviceCents + fuelCents,
        serviceCents = serviceCents,
        fuelCents = fuelCents,
        buckets = buckets,
        monthly = monthly,
        byCategory = byCategory,
        byVehicle = byVehicle,
        kmDriven = kmDriven,
        centsPerKm = centsPerKm,
        kmCoversAll = byVehicle.all { it.kmDriven != null || it.cents == 0L },
    )
}

internal fun kmDriven(points: List<OdometerPoint>, period: Period): Int? {
    val inside = points.filter { it.date in period }
    if (inside.isEmpty()) return null
    val before = period.from?.let { from -> points.filter { it.date < from }.maxOfOrNull { it.km } }
    val driven = inside.maxOf { it.km } - (before ?: inside.minOf { it.km })
    return driven.takeIf { it > 0 }
}

private fun buckets(expenses: List<Expense>, period: Period): Pair<List<Bucket>, Boolean> {
    val first = period.from?.let(YearMonth::from) ?: expenses.minOfOrNull { YearMonth.from(it.date) }
    val last = period.to?.let(YearMonth::from) ?: expenses.maxOfOrNull { YearMonth.from(it.date) }
    if (first == null || last == null || last < first) return emptyList<Bucket>() to true

    val monthly = ChronoUnit.MONTHS.between(first, last) < MAX_MONTHLY_BARS
    val keyOf: (LocalDate) -> YearMonth =
        if (monthly) YearMonth::from else { date -> YearMonth.of(date.year, 1) }
    val grouped = expenses.groupBy { keyOf(it.date) }

    val keys = generateSequence(keyOf(first.atDay(1))) { if (monthly) it.plusMonths(1) else it.plusYears(1) }
        .takeWhile { it <= keyOf(last.atDay(1)) }
        .toList()
    return keys.map { key ->
        val list = grouped[key].orEmpty()
        Bucket(key, list.filterNot { it.isFuel }.sumOf { it.cents }, list.filter { it.isFuel }.sumOf { it.cents })
    } to monthly
}
