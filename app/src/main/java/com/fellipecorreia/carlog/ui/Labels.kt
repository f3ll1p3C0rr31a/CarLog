package com.fellipecorreia.carlog.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import com.fellipecorreia.carlog.domain.DueLevel
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.domain.LICENSE_WARN_DAYS
import com.fellipecorreia.carlog.domain.PlanStatus
import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit

val VehicleType.label: String
    get() = when (this) {
        VehicleType.CAR -> "Carro"
        VehicleType.MOTORCYCLE -> "Moto"
    }

val FuelType.label: String
    get() = when (this) {
        FuelType.GASOLINE -> "Gasolina"
        FuelType.ETHANOL -> "Etanol"
        FuelType.FLEX -> "Flex"
        FuelType.DIESEL -> "Diesel"
    }

val ServiceCategory.label: String
    get() = when (this) {
        ServiceCategory.OIL -> "Óleo do motor"
        ServiceCategory.FILTERS -> "Filtros"
        ServiceCategory.TIRES -> "Pneus"
        ServiceCategory.BRAKES -> "Freios"
        ServiceCategory.ENGINE -> "Motor"
        ServiceCategory.TRANSMISSION -> "Transmissão, relação, correia"
        ServiceCategory.SUSPENSION -> "Suspensão"
        ServiceCategory.ELECTRICAL -> "Elétrica e bateria"
        ServiceCategory.COOLING -> "Arrefecimento"
        ServiceCategory.REVIEW -> "Revisão"
        ServiceCategory.BODY -> "Funilaria e pintura"
        ServiceCategory.ACCESSORIES -> "Acessórios"
        ServiceCategory.OTHER -> "Outros"
    }

/** Título sugerido ao escolher a categoria. */
val ServiceCategory.defaultTitle: String
    get() = if (this == ServiceCategory.OIL) "Troca de óleo" else label

val Vehicle.displayName: String
    get() = nickname?.takeIf { it.isNotBlank() } ?: "$brand $model"

/** "Honda ADV · 2021 · Gasolina · ABC1D23", sem repetir o que já está no nome. */
val Vehicle.subtitle: String
    get() = listOfNotNull(
        if (nickname.isNullOrBlank()) null else "$brand $model",
        yearText,
        fuel.label,
        plate?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

/** "2010/2011" (fabricação/modelo), ou um ano só quando são iguais ou falta um. */
val Vehicle.yearText: String?
    get() = when {
        year != null && modelYear != null && modelYear != year -> "$year/$modelYear"
        else -> (year ?: modelYear)?.toString()
    }

/** Os dados do documento (CRLV) que estão preenchidos, como rótulo e valor. */
val Vehicle.documentFields: List<Pair<String, String>>
    get() = listOfNotNull(
        plate?.takeIf { it.isNotBlank() }?.let { "Placa" to it },
        renavam?.takeIf { it.isNotBlank() }?.let { "RENAVAM" to it },
        chassis?.takeIf { it.isNotBlank() }?.let { "Chassi" to it },
        yearText?.let { "Ano" to it },
        color?.takeIf { it.isNotBlank() }?.let { "Cor" to it },
    )

val Vehicle.icon: ImageVector
    get() = if (type == VehicleType.MOTORCYCLE) Icons.Outlined.TwoWheeler else Icons.Outlined.DirectionsCar

/** "a cada 6.000 km ou 6 meses". */
val MaintenancePlan.intervalText: String
    get() {
        val parts = listOfNotNull(
            intervalKm?.let(Format::km),
            intervalMonths?.let { if (it == 1) "1 mês" else "$it meses" },
        )
        return if (parts.isEmpty()) "sem intervalo definido" else "a cada " + parts.joinToString(" ou ")
    }

/** "Próxima: 39.651 km ou 17/06/2027". */
val PlanStatus.dueText: String?
    get() = listOfNotNull(dueKm?.let(Format::km), dueDate?.let(Format::date))
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" ou ", prefix = "Próxima: ")

/** "faltam 6.000 km · faltam 120 dias". */
val PlanStatus.remainingText: String
    get() {
        if (lastDone == null) return "sem registro anterior"
        val kmPart = kmLeft?.let {
            when {
                it > 0 -> "faltam ${Format.km(it)}"
                it == 0 -> "chegou a hora"
                else -> "passou ${Format.km(-it)}"
            }
        }
        val dayPart = daysLeft?.let {
            when {
                it > 1 -> "faltam $it dias"
                it == 1L -> "falta 1 dia"
                it == 0L -> "vence hoje"
                it == -1L -> "venceu ontem"
                else -> "venceu há ${-it} dias"
            }
        }
        return listOfNotNull(kmPart, dayPart).joinToString(" · ").ifEmpty {
            if (dueKm != null) "atualize o km do veículo" else "sem intervalo definido"
        }
    }

/** "Categoria AB · registro 01234567890". */
val DriverLicense.subtitle: String
    get() = listOfNotNull(
        categories?.takeIf { it.isNotBlank() }?.let { "Categoria $it" },
        number?.takeIf { it.isNotBlank() }?.let { "registro $it" },
    ).joinToString(" · ")

/** "faltam 6 anos e 5 meses", "faltam 45 dias", "vence hoje", "venceu há 3 dias". */
fun licenseRemainingText(expiresOn: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, expiresOn)
    if (days <= LICENSE_WARN_DAYS) {
        return when {
            days > 1 -> "faltam $days dias"
            days == 1L -> "falta 1 dia"
            days == 0L -> "vence hoje"
            days == -1L -> "venceu ontem"
            else -> "venceu há ${-days} dias"
        }
    }
    val period = Period.between(today, expiresOn)
    val years = period.years.takeIf { it > 0 }?.let { if (it == 1) "1 ano" else "$it anos" }
    val months = period.months.takeIf { it > 0 }?.let { if (it == 1) "1 mês" else "$it meses" }
    val parts = listOfNotNull(years, months).ifEmpty { listOf("$days dias") }
    val verb = if (years == null && period.months == 1) "falta" else "faltam"
    return "$verb " + parts.joinToString(" e ")
}

@Composable
fun DueLevel.color(): Color = when (this) {
    DueLevel.OVERDUE -> MaterialTheme.colorScheme.error
    DueLevel.SOON -> if (isSystemInDarkTheme()) Color(0xFFFFB960) else Color(0xFF9A5B00)
    DueLevel.OK -> MaterialTheme.colorScheme.primary
    DueLevel.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}
