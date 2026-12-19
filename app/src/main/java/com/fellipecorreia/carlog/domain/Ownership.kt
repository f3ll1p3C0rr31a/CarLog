package com.fellipecorreia.carlog.domain

import com.fellipecorreia.carlog.data.db.OdometerPoint
import com.fellipecorreia.carlog.data.db.Vehicle
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** Quanto se rodou com o veículo desde a compra. */
data class Ownership(
    val kmDriven: Int,
    /** Data da compra, quando informada. */
    val since: LocalDate?,
    /** Média mensal, só com a data da compra e ao menos [MIN_DAYS_FOR_AVERAGE] dias de dados. */
    val kmPerMonth: Int?,
)

private const val DAYS_PER_MONTH = 30.4375
private const val MIN_DAYS_FOR_AVERAGE = 30

/**
 * Km rodados = km atual − km na compra. A média usa a data do km atual, e não
 * a de hoje: sem atualizar o km por um tempo, a média não cai sozinha.
 */
fun ownership(vehicle: Vehicle, currentKm: Int?, currentKmDate: LocalDate?): Ownership? {
    val initial = vehicle.initialOdometerKm ?: return null
    if (currentKm == null || currentKm <= initial) return null
    val driven = currentKm - initial
    val since = vehicle.purchasedOn
    val days = if (since != null && currentKmDate != null) ChronoUnit.DAYS.between(since, currentKmDate) else null
    val perMonth = days?.takeIf { it >= MIN_DAYS_FOR_AVERAGE }?.let { (driven * DAYS_PER_MONTH / it).roundToInt() }
    return Ownership(driven, since, perMonth)
}

/**
 * Os km que contam como seus. Com a data da compra informada, leituras de antes
 * dela (do dono anterior, como uma vistoria do DETRAN) saem, e a própria compra
 * entra como ponto: assim "km rodados" nos relatórios começa na compra.
 */
fun ownedPoints(vehicles: List<Vehicle>, points: List<OdometerPoint>): List<OdometerPoint> {
    val purchaseDate = vehicles.mapNotNull { v -> v.purchasedOn?.let { v.id to it } }.toMap()
    val kept = points.filter { p -> purchaseDate[p.vehicleId]?.let { !p.date.isBefore(it) } ?: true }
    val purchases = vehicles.mapNotNull { v ->
        val date = v.purchasedOn ?: return@mapNotNull null
        v.initialOdometerKm?.let { OdometerPoint(v.id, date, it) }
    }
    return kept + purchases
}
