package com.fellipecorreia.carlog.backup

import com.fellipecorreia.carlog.data.db.BackupDao
import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.data.db.ServicePlanRef
import com.fellipecorreia.carlog.data.db.Vehicle

/** Importação que soma: ver [BackupManager.importAdding]. Roda dentro de uma transação. */
internal class BackupMerge(private val dao: BackupDao) {
    class Result(val summary: BackupSummary, val fileNames: List<String>)

    suspend fun merge(data: BackupData): Result {
        val vehicles = dao.vehicles().toMutableList()
        val vehicleIds = mutableMapOf<Long, Long>()
        var newVehicles = 0
        for (incoming in data.vehicles) {
            val match = vehicles.find { sameVehicle(it, incoming) }
            if (match != null) {
                // Só completa o que está vazio: nada do que o usuário editou é sobrescrito.
                val filled = match.copy(
                    year = match.year ?: incoming.year,
                    nickname = match.nickname ?: incoming.nickname,
                    plate = match.plate?.takeIf { it.isNotBlank() } ?: incoming.plate,
                    initialOdometerKm = match.initialOdometerKm ?: incoming.initialOdometerKm,
                    notes = match.notes?.takeIf { it.isNotBlank() } ?: incoming.notes,
                    modelYear = match.modelYear ?: incoming.modelYear,
                    color = match.color?.takeIf { it.isNotBlank() } ?: incoming.color,
                    renavam = match.renavam?.takeIf { it.isNotBlank() } ?: incoming.renavam,
                    chassis = match.chassis?.takeIf { it.isNotBlank() } ?: incoming.chassis,
                    purchasedOn = match.purchasedOn ?: incoming.purchasedOn,
                )
                if (filled != match) dao.updateVehicle(filled)
                vehicleIds[incoming.id] = match.id
            } else {
                val id = dao.insertVehicle(incoming.copy(id = 0))
                vehicles += incoming.copy(id = id)
                vehicleIds[incoming.id] = id
                newVehicles++
            }
        }
        fun vehicleId(old: Long) = vehicleIds[old] ?: throw IllegalArgumentException("Arquivo inconsistente (veículo $old).")

        val readings = dao.readings()
        for (r in data.odometerReadings) {
            val vid = vehicleId(r.vehicleId)
            if (readings.none { it.vehicleId == vid && it.date == r.date && it.km == r.km }) {
                dao.insertReading(r.copy(id = 0, vehicleId = vid))
            }
        }

        val plans = dao.plans().toMutableList()
        val planIds = mutableMapOf<Long, Long>()
        for (p in data.plans) {
            val vid = vehicleId(p.vehicleId)
            val match = plans.find { it.vehicleId == vid && it.title.equals(p.title, ignoreCase = true) }
            planIds[p.id] = match?.id ?: dao.insertPlan(p.copy(id = 0, vehicleId = vid)).also { id ->
                plans += p.copy(id = id, vehicleId = vid)
            }
        }

        val services = dao.services()
        val serviceIds = mutableMapOf<Long, Long>()
        val inserted = mutableSetOf<Long>() // ids do arquivo que viraram registro novo
        for (s in data.services) {
            val vid = vehicleId(s.vehicleId)
            val match = services.find {
                it.vehicleId == vid && it.date == s.date && it.category == s.category &&
                    it.title.equals(s.title, ignoreCase = true)
            }
            if (match != null) {
                serviceIds[s.id] = match.id
            } else {
                serviceIds[s.id] = dao.insertService(s.copy(id = 0, vehicleId = vid))
                inserted += s.id
            }
        }
        dao.insertParts(
            data.parts.filter { it.serviceId in inserted }
                .map { it.copy(id = 0, serviceId = serviceIds.getValue(it.serviceId)) },
        )
        dao.insertServicePlans(
            data.servicePlans.filter { it.serviceId in inserted && it.planId in planIds }
                .map { ServicePlanRef(serviceIds.getValue(it.serviceId), planIds.getValue(it.planId)) }
                .distinct(),
        )

        val fuel = dao.fuelEntries()
        var newFuel = 0
        for (f in data.fuelEntries) {
            val vid = vehicleId(f.vehicleId)
            if (fuel.none { it.vehicleId == vid && it.date == f.date && it.odometerKm == f.odometerKm }) {
                dao.insertFuelEntry(f.copy(id = 0, vehicleId = vid))
                newFuel++
            }
        }

        // O nome do arquivo é único (UUID): se já existe, o anexo já foi importado.
        val existingFiles = dao.attachments().map { it.fileName }.toSet()
        val attachments = data.attachments.filter { it.fileName !in existingFiles }.map { a ->
            a.copy(
                id = 0,
                vehicleId = vehicleId(a.vehicleId),
                serviceId = a.serviceId?.let {
                    serviceIds[it] ?: throw IllegalArgumentException("Arquivo inconsistente (manutenção $it).")
                },
            )
        }
        dao.insertAttachments(attachments)

        val licenses = dao.licenses().toMutableList()
        val licenseFiles = mutableListOf<String>()
        var newLicenses = 0
        for (incoming in data.licenses) {
            val match = licenses.find { sameLicense(it, incoming) }
            if (match == null) {
                val id = dao.insertLicense(incoming.copy(id = 0))
                licenses += incoming.copy(id = id)
                incoming.fileName?.let { licenseFiles += it }
                newLicenses++
                continue
            }
            // Validade mais longa = documento renovado: ele passa a valer. Fora
            // isso, como no veículo, só completa o que está vazio.
            val renewed = incoming.expiresOn > match.expiresOn
            val filled = match.copy(
                number = match.number?.takeIf { it.isNotBlank() } ?: incoming.number,
                categories = if (renewed && !incoming.categories.isNullOrBlank()) incoming.categories
                else match.categories?.takeIf { it.isNotBlank() } ?: incoming.categories,
                expiresOn = maxOf(match.expiresOn, incoming.expiresOn),
                fileName = if (renewed && incoming.fileName != null) incoming.fileName else match.fileName ?: incoming.fileName,
                notes = match.notes?.takeIf { it.isNotBlank() } ?: incoming.notes,
            )
            if (filled != match) dao.updateLicense(filled)
            filled.fileName?.takeIf { it != match.fileName }?.let { licenseFiles += it }
        }

        return Result(
            BackupSummary(newVehicles, inserted.size, newFuel, attachments.size, newLicenses),
            (attachments.map { it.fileName } + licenseFiles).distinct(),
        )
    }

    /** Mesmo número de registro; sem número, mesmo titular. */
    private fun sameLicense(a: DriverLicense, b: DriverLicense): Boolean {
        val numberA = a.number?.filter(Char::isLetterOrDigit).orEmpty()
        val numberB = b.number?.filter(Char::isLetterOrDigit).orEmpty()
        if (numberA.isNotEmpty() && numberB.isNotEmpty()) return numberA == numberB
        return a.holder.trim().equals(b.holder.trim(), ignoreCase = true)
    }

    private fun sameVehicle(a: Vehicle, b: Vehicle): Boolean {
        val plateA = a.plate?.normalizedPlate().orEmpty()
        val plateB = b.plate?.normalizedPlate().orEmpty()
        if (plateA.isNotEmpty() && plateB.isNotEmpty()) return plateA == plateB
        return a.type == b.type && a.brand.trim().equals(b.brand.trim(), ignoreCase = true) &&
            a.model.trim().equals(b.model.trim(), ignoreCase = true)
    }

    private fun String.normalizedPlate() = uppercase().filter { it.isLetterOrDigit() }
}
