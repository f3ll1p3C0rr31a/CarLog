package com.fellipecorreia.carlog.data

import com.fellipecorreia.carlog.data.db.CarLogDatabase
import com.fellipecorreia.carlog.data.db.FuelType
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.OdometerReading
import com.fellipecorreia.carlog.data.db.PartItem
import com.fellipecorreia.carlog.data.db.ServiceCategory
import com.fellipecorreia.carlog.data.db.ServicePlanRef
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import com.fellipecorreia.carlog.data.db.VehicleType
import java.time.LocalDate

/**
 * Os veículos da casa e o histórico que já existia antes do app, gravados em
 * passos (ver [CarLogRepository.applyInitialDataIfNeeded]). Tudo é editável depois.
 *
 * Cada passo roda uma única vez por instalação. Um passo que já saiu numa
 * release não se altera: dado novo entra como passo novo, no fim da lista.
 *
 * O repositório é público: aqui entra modelo, ano, km, peças e preços — nunca
 * placa, nome de pessoa, número de pedido ou outro dado que identifique alguém.
 */
internal object InitialData {
    val steps: List<suspend (CarLogDatabase) -> Unit> = listOf(
        ::vehicles,        // 1 — v0.2.0
        ::onlinePurchases, // 2 — v0.2.1
        ::advPurchaseAndInspections, // 3 — v0.6.0
    )

    /** Só com o banco vazio: quem já cadastrou veículos não recebe estes. */
    private suspend fun vehicles(db: CarLogDatabase) {
        val vehicles = db.vehicleDao()
        if (vehicles.count() > 0) return
        val services = db.serviceDao()
        val plans = db.planDao()

        val adv = vehicles.insert(
            Vehicle(
                type = VehicleType.MOTORCYCLE,
                brand = "Honda",
                model = "ADV",
                year = 2021,
                fuel = FuelType.GASOLINE,
                initialOdometerKm = 17_000, // km na compra
            ),
        )
        val oilPlan = plans.insert(
            MaintenancePlan(
                vehicleId = adv,
                title = "Troca de óleo",
                category = ServiceCategory.OIL,
                intervalKm = 6_000,
            ),
        )
        val oilChange = services.insert(
            ServiceRecord(
                vehicleId = adv,
                date = LocalDate.of(2026, 12, 17),
                odometerKm = 33_651,
                category = ServiceCategory.OIL,
                title = "Troca de óleo",
            ),
        )
        services.insertPlanRefs(listOf(ServicePlanRef(serviceId = oilChange, planId = oilPlan)))

        vehicles.insert(
            Vehicle(
                type = VehicleType.CAR,
                brand = "Nissan",
                model = "March 1.0",
                year = 2013,
                fuel = FuelType.FLEX,
            ),
        )
        vehicles.insert(
            Vehicle(
                type = VehicleType.CAR,
                brand = "Suzuki",
                model = "SX4",
                year = 2010,
                fuel = FuelType.GASOLINE,
            ),
        )
    }

    /**
     * Peças compradas online antes do app, com o preço como referência. A data é
     * a da compra e o km do serviço não é conhecido. O veículo é achado pela
     * marca e pelo modelo: se foi apagado ou renomeado, os registros dele não
     * são criados.
     */
    private suspend fun onlinePurchases(db: CarLogDatabase) {
        val all = db.vehicleDao().getAll()
        val sx4 = all.find { it.brand.equals("Suzuki", ignoreCase = true) && it.model.contains("SX4", ignoreCase = true) }
        val adv = all.find { it.brand.equals("Honda", ignoreCase = true) && it.model.contains("ADV", ignoreCase = true) }

        if (adv != null) {
            // Na ADV 150 o 110/80-14 é o dianteiro e o 130/70-13, o traseiro.
            purchase(
                db, adv, LocalDate.of(2025, 11, 6), ServiceCategory.TIRES, "Troca dos 2 pneus",
                part("Pneu 110/80-14", 48_936, brand = "Michelin City Grip 2", position = "dianteiro"),
                part("Pneu 130/70-13", 56_411, brand = "Michelin City Grip 2", position = "traseiro"),
            )
        }

        if (sx4 != null) {
            purchase(
                db, sx4, LocalDate.of(2026, 6, 6), ServiceCategory.TIRES, "Troca dos 4 pneus",
                part("Kit com 4 pneus 215/65 R16 103/100R 8 lonas", 264_337, brand = "Xbri Brutus T/A"),
            )
            purchase(
                db, sx4, LocalDate.of(2026, 10, 11), ServiceCategory.ACCESSORIES, "Instalação do rádio PX com antena",
                part("Rádio PX RP-40 Plus, 80 canais", 35_600, brand = "Aquário"),
                part("Antena PX Base Max bobinada 100 W, com kit de parafusos", 20_970, brand = "Canarinho"),
                part("Suporte de antena articulado para porta-malas M-600", 7_750, brand = "Aquário"),
                part("Cabo coaxial RG58 5,5 m com conector UHF macho", 13_890),
                part("Alto-falante para rádio PX RP-05, 3 W, P2", 10_890, brand = "Aquário"),
                notes = "Peças compradas de 02/10 a 11/10/2026; a data é a da última compra. " +
                    "O km da instalação não foi registrado.",
            )
            purchase(
                db, sx4, LocalDate.of(2026, 10, 20), ServiceCategory.ACCESSORIES, "Localizador GPS",
                part("Localizador smart tag (Android)", 2_998),
            )
            purchase(
                db, sx4, LocalDate.of(2026, 10, 30), ServiceCategory.ENGINE, "Retentores do virabrequim, polia e correia",
                part("Polia do virabrequim (2.0 16V)", 35_090),
                part("Retentor dianteiro do virabrequim (J20A)", 2_908),
                part("Retentor traseiro (J20A)", 6_192, brand = "Takao"),
                part("Correia do alternador e de serviço (Poly V)", 11_800),
            )
            purchase(
                db, sx4, LocalDate.of(2026, 10, 30), ServiceCategory.SUSPENSION, "Batentes e coifas traseiros",
                part("Par de batentes com coifa, traseiros", 15_588, position = "traseiro"),
            )
            purchase(
                db, sx4, LocalDate.of(2026, 11, 23), ServiceCategory.COOLING, "Radiador e válvula termostática",
                part("Radiador", 54_552),
                part("Válvula termostática 82 °C", 7_486),
            )
        }
    }

    /**
     * A compra da ADV, pelo pedido de venda (16.481 km em 30/12/2024; o passo 1
     * tinha só uma estimativa, 17.000), e os km das vistorias do DETRAN. As duas
     * primeiras são do dono anterior: ficam no histórico, mas não contam como km
     * rodado por ele. O km da compra só muda se ainda for a estimativa.
     */
    private suspend fun advPurchaseAndInspections(db: CarLogDatabase) {
        val vehicles = db.vehicleDao()
        val adv = vehicles.getAll().find {
            it.brand.equals("Honda", ignoreCase = true) && it.model.contains("ADV", ignoreCase = true)
        } ?: return
        vehicles.update(
            adv.copy(
                purchasedOn = adv.purchasedOn ?: LocalDate.of(2024, 12, 30),
                initialOdometerKm = if (adv.initialOdometerKm == null || adv.initialOdometerKm == 17_000) {
                    16_481
                } else {
                    adv.initialOdometerKm
                },
            ),
        )
        val odometer = db.odometerDao()
        val existing = odometer.getForVehicle(adv.id)
        listOf(
            OdometerReading(vehicleId = adv.id, date = LocalDate.of(2022, 9, 1), km = 4_183, note = "Vistoria do DETRAN"),
            OdometerReading(vehicleId = adv.id, date = LocalDate.of(2023, 3, 6), km = 9_890, note = "Vistoria do DETRAN"),
            OdometerReading(
                vehicleId = adv.id, date = LocalDate.of(2025, 1, 13), km = 17_808,
                note = "Vistoria do DETRAN, na transferência",
            ),
        ).filter { r -> existing.none { it.date == r.date && it.km == r.km } }
            .forEach { odometer.insert(it) }
    }

    private fun part(name: String, priceCents: Long, brand: String? = null, position: String? = null) =
        PartItem(serviceId = 0, name = name, brand = brand, unitPriceCents = priceCents, position = position)

    private suspend fun purchase(
        db: CarLogDatabase,
        vehicle: Vehicle,
        date: LocalDate,
        category: ServiceCategory,
        title: String,
        vararg parts: PartItem,
        notes: String = "Data e preço da compra. O km do serviço não foi registrado.",
    ) = insertService(
        db,
        ServiceRecord(
            vehicleId = vehicle.id,
            date = date,
            category = category,
            title = title,
            shop = "Compra online",
            notes = notes,
        ),
        parts.toList(),
    )

    /** Não duplica: pula se o veículo já tem um registro da mesma categoria no mesmo dia. */
    private suspend fun insertService(db: CarLogDatabase, record: ServiceRecord, parts: List<PartItem>) {
        val services = db.serviceDao()
        if (services.countOn(record.vehicleId, record.category, record.date) > 0) return
        val id = services.insert(record)
        services.insertParts(parts.map { it.copy(serviceId = id) })
    }
}
