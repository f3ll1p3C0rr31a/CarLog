@file:UseSerializers(LocalDateSerializer::class)

package com.fellipecorreia.carlog.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// As entidades também são o formato do backup (JSON). Renomear um campo quebra
// a restauração de backups antigos: prefira adicionar campo com valor padrão.
// Os enums são gravados pelo nome, então também não se renomeia uma constante.

enum class VehicleType { CAR, MOTORCYCLE }

enum class FuelType { GASOLINE, ETHANOL, FLEX, DIESEL }

// A ordem aqui é a ordem do menu. Constante nova vai antes de OTHER; o banco e
// o backup guardam o nome, não a posição.
enum class ServiceCategory {
    OIL, FILTERS, TIRES, BRAKES, ENGINE, TRANSMISSION, SUSPENSION, ELECTRICAL, COOLING, REVIEW, BODY,
    ACCESSORIES, OTHER,
}

@Serializable
@Entity(tableName = "vehicle")
data class Vehicle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: VehicleType,
    val brand: String,
    val model: String,
    /** Ano de fabricação. */
    val year: Int? = null,
    val nickname: String? = null,
    val plate: String? = null,
    val fuel: FuelType = FuelType.FLEX,
    /** Km de quando o veículo passou a ser acompanhado (ex.: na compra). */
    val initialOdometerKm: Int? = null,
    val notes: String? = null,
    // Do documento do veículo (CRLV). Banco 3, backup formato 4.
    val modelYear: Int? = null,
    val color: String? = null,
    /** Só os dígitos: 11, com zeros à esquerda. */
    val renavam: String? = null,
    val chassis: String? = null,
    /** Data da compra: com [initialOdometerKm], é a base do "quanto rodei". Banco 5, backup formato 6. */
    val purchasedOn: LocalDate? = null,
)

/**
 * Uma leitura do painel feita à mão, ou de um documento (ex.: vistoria do
 * DETRAN). Serviços e abastecimentos têm o próprio km.
 */
@Serializable
@Entity(
    tableName = "odometer_reading",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class, parentColumns = ["id"], childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("vehicleId")],
)
data class OdometerReading(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val date: LocalDate,
    val km: Int,
    /** De onde veio, quando não foi o painel: "Vistoria do DETRAN". Banco 5, backup formato 6. */
    val note: String? = null,
)

@Serializable
@Entity(
    tableName = "service_record",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class, parentColumns = ["id"], childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("vehicleId")],
)
data class ServiceRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val date: LocalDate,
    /** Nulo para registros antigos em que o km não é conhecido. */
    val odometerKm: Int? = null,
    val category: ServiceCategory,
    val title: String,
    val shop: String? = null,
    val laborCents: Long = 0,
    val notes: String? = null,
)

@Serializable
@Entity(
    tableName = "part_item",
    foreignKeys = [
        ForeignKey(
            entity = ServiceRecord::class, parentColumns = ["id"], childColumns = ["serviceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("serviceId")],
)
data class PartItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serviceId: Long,
    val name: String,
    val brand: String? = null,
    val partNumber: String? = null,
    val quantity: Double = 1.0,
    val unitPriceCents: Long = 0,
    /** Ex.: "dianteiro", "traseiro esquerdo". */
    val position: String? = null,
)

/** Regra de lembrete: "troca de óleo a cada 6.000 km ou 6 meses". */
@Serializable
@Entity(
    tableName = "maintenance_plan",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class, parentColumns = ["id"], childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("vehicleId")],
)
data class MaintenancePlan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val title: String,
    val category: ServiceCategory,
    val intervalKm: Int? = null,
    val intervalMonths: Int? = null,
    /** Avisar quando faltar isto ou menos. */
    val warnKm: Int = 500,
    val warnDays: Int = 30,
)

/** Quais planos uma manutenção cumpriu. É daqui que sai a "última vez" de cada plano. */
@Serializable
@Entity(
    tableName = "service_plan",
    primaryKeys = ["serviceId", "planId"],
    foreignKeys = [
        ForeignKey(
            entity = ServiceRecord::class, parentColumns = ["id"], childColumns = ["serviceId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MaintenancePlan::class, parentColumns = ["id"], childColumns = ["planId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("planId")],
)
data class ServicePlanRef(
    val serviceId: Long,
    val planId: Long,
)

/** Um abastecimento. O km é obrigatório: é dele que sai o consumo. */
@Serializable
@Entity(
    tableName = "fuel_entry",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class, parentColumns = ["id"], childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("vehicleId")],
)
data class FuelEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val date: LocalDate,
    val odometerKm: Int,
    val liters: Double,
    val totalCents: Long,
    /** O que entrou no tanque: gasolina, etanol ou diesel (nunca FLEX). */
    val fuel: FuelType,
    /** Tanque cheio fecha um trecho de consumo; parcial só soma litros. */
    val fullTank: Boolean = true,
    val station: String? = null,
    val notes: String? = null,
)

/**
 * Foto ou PDF guardado no app: nota e recibo de uma manutenção ([serviceId]) ou
 * documento do veículo, como o contrato de compra ([serviceId] nulo). O arquivo
 * fica em `filesDir/attachments/<fileName>`.
 */
@Serializable
@Entity(
    tableName = "attachment",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class, parentColumns = ["id"], childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ServiceRecord::class, parentColumns = ["id"], childColumns = ["serviceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("vehicleId"), Index("serviceId")],
)
data class Attachment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val serviceId: Long? = null,
    /** Só o nome, sem pasta. A extensão diz o tipo: `.jpg` ou `.pdf`. */
    val fileName: String,
    /** Ex.: "Contrato de compra", "Garantia da bateria". */
    val title: String? = null,
    val addedOn: LocalDate,
)

/**
 * Uma CNH da casa. Não é de um veículo: aparece na garagem, e o app avisa
 * quando a validade se aproxima. O arquivo (PDF da CNH digital ou foto) fica
 * na mesma pasta dos anexos. Banco 4, backup formato 5.
 */
@Serializable
@Entity(tableName = "driver_license")
data class DriverLicense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Nome do titular, como no documento. */
    val holder: String,
    /** Número de registro: é com ele que se consultam pontos e multas. */
    val number: String? = null,
    /** Ex.: "AB". */
    val categories: String? = null,
    val expiresOn: LocalDate,
    /** Só o nome, em `filesDir/attachments`, como [Attachment.fileName]. */
    val fileName: String? = null,
    val notes: String? = null,
)
