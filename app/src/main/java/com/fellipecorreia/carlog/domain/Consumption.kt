package com.fellipecorreia.carlog.domain

import com.fellipecorreia.carlog.data.db.FuelEntry
import com.fellipecorreia.carlog.data.db.FuelType

/** Um abastecimento com o que se calcula a partir dele. */
data class FuelStat(
    val entry: FuelEntry,
    /** Km rodados desde o abastecimento anterior. */
    val kmSincePrevious: Int?,
    /**
     * Consumo do trecho que este abastecimento fecha. Só existe num tanque cheio
     * que vem depois de outro tanque cheio.
     */
    val kmPerLiter: Double?,
)

data class Consumption(
    /** Do mais recente para o mais antigo. */
    val stats: List<FuelStat>,
    /** Km rodados ÷ litros, somando todos os trechos fechados. */
    val averageKmPerLiter: Double?,
    /** Média por combustível, só com trechos em que se usou um único combustível. */
    val averageByFuel: Map<FuelType, Double>,
    /** Gasto com combustível por km, nos trechos fechados. */
    val centsPerKm: Double?,
    val totalLiters: Double,
    val totalCents: Long,
)

/**
 * Consumo = km rodados ÷ litros, entre dois abastecimentos de **tanque cheio**.
 * Os litros do trecho são os de tudo o que entrou depois do primeiro tanque
 * cheio, até o segundo inclusive (os parciais do meio somam). O combustível
 * queimado no trecho é o que entrou no primeiro e nos parciais, não no último.
 */
fun consumption(entries: List<FuelEntry>): Consumption {
    val sorted = entries.sortedWith(compareBy({ it.odometerKm }, { it.date }, { it.id }))
    val stats = ArrayList<FuelStat>(sorted.size)

    var previous: FuelEntry? = null
    var lastFull: FuelEntry? = null
    var segmentLiters = 0.0
    var segmentCents = 0L
    val segmentFuels = mutableSetOf<FuelType>()

    var totalKm = 0
    var totalLiters = 0.0
    var totalCents = 0L
    val kmByFuel = mutableMapOf<FuelType, Int>()
    val litersByFuel = mutableMapOf<FuelType, Double>()

    for (entry in sorted) {
        var kmPerLiter: Double? = null
        val start = lastFull
        if (start != null) {
            segmentLiters += entry.liters
            segmentCents += entry.totalCents
            if (entry.fullTank) {
                val km = entry.odometerKm - start.odometerKm
                if (km > 0 && segmentLiters > 0) {
                    kmPerLiter = km / segmentLiters
                    totalKm += km
                    totalLiters += segmentLiters
                    totalCents += segmentCents
                    segmentFuels.singleOrNull()?.let { fuel ->
                        kmByFuel[fuel] = (kmByFuel[fuel] ?: 0) + km
                        litersByFuel[fuel] = (litersByFuel[fuel] ?: 0.0) + segmentLiters
                    }
                }
            } else {
                segmentFuels += entry.fuel
            }
        }
        if (entry.fullTank) {
            lastFull = entry
            segmentLiters = 0.0
            segmentCents = 0L
            segmentFuels.clear()
            segmentFuels += entry.fuel
        }
        stats += FuelStat(entry, previous?.let { entry.odometerKm - it.odometerKm }, kmPerLiter)
        previous = entry
    }

    return Consumption(
        stats = stats.asReversed().toList(),
        averageKmPerLiter = if (totalLiters > 0) totalKm / totalLiters else null,
        averageByFuel = kmByFuel.mapValues { (fuel, km) -> km / litersByFuel.getValue(fuel) },
        centsPerKm = if (totalKm > 0) totalCents.toDouble() / totalKm else null,
        totalLiters = entries.sumOf { it.liters },
        totalCents = entries.sumOf { it.totalCents },
    )
}
