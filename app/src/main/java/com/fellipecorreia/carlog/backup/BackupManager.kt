package com.fellipecorreia.carlog.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.edit
import androidx.room.withTransaction
import com.fellipecorreia.carlog.data.AttachmentStore
import com.fellipecorreia.carlog.data.db.Attachment
import com.fellipecorreia.carlog.data.db.CarLogDatabase
import com.fellipecorreia.carlog.data.db.DriverLicense
import com.fellipecorreia.carlog.data.db.FuelEntry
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
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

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
    // Formato 3. Com valor padrão, para ler os backups antigos.
    val fuelEntries: List<FuelEntry> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    // Formato 5.
    val licenses: List<DriverLicense> = emptyList(),
) {
    /** Os arquivos que o backup leva: os anexos e os das CNHs. */
    fun fileNames(): List<String> =
        (attachments.map { it.fileName } + licenses.mapNotNull { it.fileName }).distinct()
}

data class BackupSummary(
    val vehicles: Int,
    val services: Int,
    val fuelEntries: Int,
    val attachments: Int,
    val licenses: Int = 0,
) {
    val isEmpty: Boolean get() = vehicles + services + fuelEntries + attachments + licenses == 0
    val text: String
        get() = "$vehicles veículo(s), $services manutenção(ões), $fuelEntries abastecimento(s), $attachments anexo(s)" +
            if (licenses > 0) ", $licenses CNH" else ""
}

private fun BackupData.summary() =
    BackupSummary(vehicles.size, services.size, fuelEntries.size, attachments.size, licenses.size)

/** O JSON do backup, separado do Android para poder ser testado na JVM. */
object BackupCodec {
    const val APP_ID = "CarLog"

    /**
     * Suba ao mudar o formato de um jeito que versões antigas não entendam.
     * 2 (v0.2.1): categorias ENGINE e ACCESSORIES.
     * 3 (v0.3.0): abastecimentos e fotos; o arquivo passa a ser um .zip.
     * 4 (v0.4.0): dados do documento no veículo. A 0.3.0 os ignoraria em silêncio.
     * 5 (v0.5.0): habilitações (CNH), com o arquivo de cada uma.
     * 6 (v0.6.0): data da compra no veículo e observação na leitura de km.
     */
    const val FORMAT = 6

    const val NOT_A_BACKUP = "O arquivo não é um backup do CarLog."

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
            throw IllegalArgumentException(NOT_A_BACKUP, e)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException(NOT_A_BACKUP, e)
        }
        require(data.app == APP_ID) { NOT_A_BACKUP }
        require(data.format <= FORMAT) { "Backup feito por uma versão mais nova do CarLog. Atualize o app." }
        return data
    }

    /** Muda só quando os dados mudam (ignora a hora da exportação). */
    fun contentHash(data: BackupData): String =
        MessageDigest.getInstance("SHA-256")
            .digest(encode(data.copy(exportedAt = "")).toByteArray())
            .joinToString("") { "%02x".format(it) }
}

/**
 * O arquivo de backup: um .zip com `carlog.json` e `attachments/<arquivo>`. Os
 * backups das versões 0.2.x eram só o JSON, e continuam sendo aceitos.
 */
object BackupArchive {
    const val JSON_ENTRY = "carlog.json"
    const val FILE_PREFIX = "attachments/"
    private val safeName = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,99}")

    /** Barra nomes que escapariam da pasta de anexos, como `../banco.db`. */
    fun isSafeFileName(name: String): Boolean = safeName.matches(name) && ".." !in name

    fun write(out: OutputStream, data: BackupData, fileDir: File) {
        ZipOutputStream(BufferedOutputStream(out)).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_ENTRY))
            zip.write(BackupCodec.encode(data).toByteArray())
            zip.closeEntry()
            data.fileNames().forEach { name ->
                val file = File(fileDir, name)
                if (file.isFile) {
                    zip.putNextEntry(ZipEntry(FILE_PREFIX + name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    /** Lê um backup (.zip ou o .json antigo). Os anexos são gravados em [fileTarget]. */
    fun read(input: InputStream, fileTarget: File): BackupData {
        val buffered = BufferedInputStream(input)
        if (!startsWithZipMagic(buffered)) return BackupCodec.decode(buffered.readBytes().decodeToString())

        var json: String? = null
        ZipInputStream(buffered).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.isDirectory -> Unit
                    entry.name == JSON_ENTRY -> json = zip.readBytes().decodeToString()
                    entry.name.startsWith(FILE_PREFIX) -> {
                        val name = entry.name.removePrefix(FILE_PREFIX)
                        require(isSafeFileName(name)) { "Backup com nome de anexo inválido: $name" }
                        File(fileTarget, name).outputStream().use { zip.copyTo(it) }
                    }
                    else -> Unit // Algo de uma versão futura: ignora.
                }
            }
        }
        val data = BackupCodec.decode(json ?: throw IllegalArgumentException(BackupCodec.NOT_A_BACKUP))
        require(data.fileNames().all { isSafeFileName(it) }) { "Backup com nome de anexo inválido." }
        return data
    }

    private fun startsWithZipMagic(stream: BufferedInputStream): Boolean {
        stream.mark(4)
        val head = ByteArray(4)
        var read = 0
        while (read < 4) {
            val n = stream.read(head, read, 4 - read)
            if (n < 0) break
            read += n
        }
        stream.reset()
        return read == 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            head[2] == 3.toByte() && head[3] == 4.toByte()
    }
}

class BackupManager(
    private val context: Context,
    private val db: CarLogDatabase,
    private val prefs: SharedPreferences,
    private val files: AttachmentStore,
) {
    private val dao = db.backupDao()

    /** Tudo o que o banco tem agora, lido numa transação só. */
    suspend fun snapshot(): BackupData = db.withTransaction {
        BackupData(
            exportedAt = Instant.now().toString(),
            vehicles = dao.vehicles(),
            odometerReadings = dao.readings(),
            services = dao.services(),
            parts = dao.parts(),
            plans = dao.plans(),
            servicePlans = dao.servicePlans(),
            fuelEntries = dao.fuelEntries(),
            attachments = dao.attachments(),
            licenses = dao.licenses(),
        )
    }

    suspend fun export(uri: Uri): BackupSummary {
        val data = snapshot()
        withContext(Dispatchers.IO) {
            // "wt" trunca: sem isso, sobrescrever um backup maior deixa lixo no fim.
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Não foi possível abrir o arquivo para escrita.")
            stream.use { BackupArchive.write(it, data, files.dir) }
        }
        markBackedUp()
        return data.summary()
    }

    /** Usado pelo backup automático, que cria o arquivo por conta própria. */
    suspend fun write(out: OutputStream, data: BackupData) = withContext(Dispatchers.IO) {
        BackupArchive.write(out, data, files.dir)
    }

    /** Substitui **todos** os dados atuais (e os anexos) pelos do arquivo. */
    suspend fun restore(uri: Uri): BackupSummary = withStaged(uri) { data, staging ->
        db.withTransaction {
            dao.clearAttachments()
            dao.clearFuelEntries()
            dao.clearServicePlans()
            dao.clearParts()
            dao.clearServices()
            dao.clearReadings()
            dao.clearPlans()
            dao.clearVehicles()
            dao.clearLicenses()
            dao.insertVehicles(data.vehicles)
            dao.insertReadings(data.odometerReadings)
            dao.insertServices(data.services)
            dao.insertParts(data.parts)
            dao.insertPlans(data.plans)
            dao.insertServicePlans(data.servicePlans)
            dao.insertFuelEntries(data.fuelEntries)
            dao.insertAttachments(data.attachments)
            dao.insertLicenses(data.licenses)
        }
        withContext(Dispatchers.IO) { files.replaceAll(staging) }
        data.summary()
    }

    /**
     * Acrescenta os registros do arquivo aos atuais, sem apagar nada. Veículo
     * igual (mesma placa, ou mesma marca e modelo) é reaproveitado e só ganha
     * os campos que estavam vazios; registro que já existe é pulado. Serve para
     * juntar dados de outro celular ou um pacote de documentos preparado à parte.
     */
    suspend fun importAdding(uri: Uri): BackupSummary = withStaged(uri) { data, staging ->
        val added = db.withTransaction { BackupMerge(dao).merge(data) }
        withContext(Dispatchers.IO) { files.addAll(staging, added.fileNames) }
        added.summary
    }

    private suspend fun <T> withStaged(uri: Uri, block: suspend (BackupData, File) -> T): T {
        val staging = File(context.cacheDir, "import")
        try {
            val data = withContext(Dispatchers.IO) {
                staging.deleteRecursively()
                staging.mkdirs()
                val stream = context.contentResolver.openInputStream(uri) ?: error("Não foi possível abrir o arquivo.")
                stream.use { BackupArchive.read(it, staging) }
            }
            return block(data, staging)
        } finally {
            withContext(Dispatchers.IO) { staging.deleteRecursively() }
        }
    }

    fun markBackedUp() {
        prefs.edit { putLong(KEY_LAST_BACKUP, LocalDate.now().toEpochDay()) }
    }

    fun lastBackupDate(): LocalDate? =
        prefs.getLong(KEY_LAST_BACKUP, -1).takeIf { it >= 0 }?.let(LocalDate::ofEpochDay)

    private companion object {
        const val KEY_LAST_BACKUP = "last_backup_epoch_day"
    }
}
