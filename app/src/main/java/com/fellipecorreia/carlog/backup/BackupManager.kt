package com.fellipecorreia.carlog.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.edit
import androidx.room.withTransaction
import com.fellipecorreia.carlog.data.db.CarLogDatabase
import com.fellipecorreia.carlog.data.db.MaintenancePlan
import com.fellipecorreia.carlog.data.db.OdometerReading
import com.fellipecorreia.carlog.data.db.PartItem
import com.fellipecorreia.carlog.data.db.ServicePlanRef
import com.fellipecorreia.carlog.data.db.ServiceRecord
import com.fellipecorreia.carlog.data.db.Vehicle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate

@Serializable
data class BackupData(
    val app: String = BackupCodec.APP_ID,
    val format: Int = BackupCodec.FORMAT,
    val exportedAt: String,
    val vehicles: List<Vehicle>,
    val odometerReadings: List<OdometerReading>,
    val services: List<ServiceRecord>,
    val parts: List<PartItem>,
    val plans: List<MaintenancePlan>,
    val servicePlans: List<ServicePlanRef>,
)

data class BackupSummary(val vehicles: Int, val services: Int)

/** O formato do arquivo, separado do Android para poder ser testado na JVM. */
object BackupCodec {
    const val APP_ID = "CarLog"

    /**
     * Suba ao mudar o formato de um jeito que versões antigas não entendam.
     * 2 (v0.2.1): categorias ENGINE e ACCESSORIES.
     */
    const val FORMAT = 2

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(data: BackupData): String = json.encodeToString(BackupData.serializer(), data)

    fun decode(text: String): BackupData {
        val data = try {
            json.decodeFromString(BackupData.serializer(), text)
        } catch (e: SerializationException) {
            throw IllegalArgumentException("O arquivo não é um backup do CarLog.", e)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("O arquivo não é um backup do CarLog.", e)
        }
        require(data.app == APP_ID) { "O arquivo não é um backup do CarLog." }
        require(data.format <= FORMAT) { "Backup feito por uma versão mais nova do CarLog. Atualize o app." }
        return data
    }
}

class BackupManager(
    private val context: Context,
    private val db: CarLogDatabase,
    private val prefs: SharedPreferences,
) {
    private val dao = db.backupDao()

    suspend fun export(uri: Uri): BackupSummary {
        val data = db.withTransaction {
            BackupData(
                exportedAt = Instant.now().toString(),
                vehicles = dao.vehicles(),
                odometerReadings = dao.readings(),
                services = dao.services(),
                parts = dao.parts(),
                plans = dao.plans(),
                servicePlans = dao.servicePlans(),
            )
        }
        val bytes = BackupCodec.encode(data).toByteArray()
        withContext(Dispatchers.IO) {
            // "wt" trunca: sem isso, sobrescrever um backup maior deixa lixo no fim.
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Não foi possível abrir o arquivo para escrita.")
            stream.use { it.write(bytes) }
        }
        prefs.edit { putLong(KEY_LAST_BACKUP, LocalDate.now().toEpochDay()) }
        return BackupSummary(data.vehicles.size, data.services.size)
    }

    /** Substitui **todos** os dados atuais pelos do arquivo. */
    suspend fun restore(uri: Uri): BackupSummary {
        val text = withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Não foi possível abrir o arquivo.")
            stream.use { it.readBytes().decodeToString() }
        }
        val data = BackupCodec.decode(text)
        db.withTransaction {
            dao.clearServicePlans()
            dao.clearParts()
            dao.clearServices()
            dao.clearReadings()
            dao.clearPlans()
            dao.clearVehicles()
            dao.insertVehicles(data.vehicles)
            dao.insertReadings(data.odometerReadings)
            dao.insertServices(data.services)
            dao.insertParts(data.parts)
            dao.insertPlans(data.plans)
            dao.insertServicePlans(data.servicePlans)
        }
        return BackupSummary(data.vehicles.size, data.services.size)
    }

    fun lastBackupDate(): LocalDate? =
        prefs.getLong(KEY_LAST_BACKUP, -1).takeIf { it >= 0 }?.let(LocalDate::ofEpochDay)

    private companion object {
        const val KEY_LAST_BACKUP = "last_backup_epoch_day"
    }
}
