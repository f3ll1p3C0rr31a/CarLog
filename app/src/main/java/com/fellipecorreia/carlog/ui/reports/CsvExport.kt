package com.fellipecorreia.carlog.ui.reports

import com.fellipecorreia.carlog.backup.BackupData
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.ui.displayName
import com.fellipecorreia.carlog.ui.label
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.math.roundToLong

/**
 * Planilha com um registro por linha (manutenção ou abastecimento), no jeito
 * que o Excel e o LibreOffice em português abrem direto: `;` separa colunas,
 * vírgula é decimal, e o arquivo começa com o BOM do UTF-8.
 */
object CsvExport {
    private const val BOM = "﻿"

    fun build(data: BackupData): String {
        val vehicles = data.vehicles.associateBy { it.id }
        val partsByService = data.parts.groupBy { it.serviceId }
        data class Row(val date: LocalDate, val cells: List<String>)

        val rows = data.services.map { s ->
            val parts = partsByService[s.id].orEmpty()
            val total = s.laborCents + parts.sumOf { (it.quantity * it.unitPriceCents).roundToLong() }
            val description = if (parts.isEmpty()) s.title else s.title + ": " + parts.joinToString(", ") { it.name }
            Row(
                s.date,
                listOf(
                    vehicles[s.vehicleId]?.displayName.orEmpty(),
                    Format.date(s.date),
                    s.odometerKm?.toString().orEmpty(),
                    "Manutenção",
                    s.category.label,
                    description,
                    s.shop.orEmpty(),
                    "",
                    money(total),
                ),
            )
        } + data.fuelEntries.map { f ->
            Row(
                f.date,
                listOf(
                    vehicles[f.vehicleId]?.displayName.orEmpty(),
                    Format.date(f.date),
                    f.odometerKm.toString(),
                    "Abastecimento",
                    f.fuel.label,
                    if (f.fullTank) "Tanque cheio" else "Parcial",
                    f.station.orEmpty(),
                    Format.decimal(f.liters, 3),
                    money(f.totalCents),
                ),
            )
        }

        val header = listOf("Veículo", "Data", "Km", "Tipo", "Categoria", "Descrição", "Local", "Litros", "Valor (R$)")
        return BOM + (listOf(header) + rows.sortedBy { it.date }.map { it.cells })
            .joinToString("\r\n", postfix = "\r\n") { cells -> cells.joinToString(";") { quote(it) } }
    }

    private fun money(cents: Long) = BigDecimal.valueOf(cents, 2).toPlainString().replace('.', ',')

    private fun quote(value: String): String =
        if (value.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}
