package com.fellipecorreia.carlog.domain

import kotlin.math.roundToLong

/** Litros, preço por litro e total de um abastecimento, já completos. */
data class FuelAmounts(val liters: Double, val pricePerLiter: Double, val totalCents: Long)

/**
 * Na bomba aparecem os três, mas basta digitar dois: o terceiro sai deles.
 * Com os três preenchidos, valem litros e total (o preço é o que mais se
 * digita arredondado). Null quando falta informação ou algum valor é zero.
 */
fun completeFuel(liters: Double?, pricePerLiter: Double?, totalCents: Long?): FuelAmounts? {
    val l = liters?.takeIf { it > 0 }
    val p = pricePerLiter?.takeIf { it > 0 }
    val t = totalCents?.takeIf { it > 0 }
    return when {
        l != null && t != null -> FuelAmounts(l, t / 100.0 / l, t)
        l != null && p != null -> FuelAmounts(l, p, (l * p * 100).roundToLong())
        p != null && t != null -> FuelAmounts(t / 100.0 / p, p, t)
        else -> null
    }
}
