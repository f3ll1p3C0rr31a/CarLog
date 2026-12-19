package com.fellipecorreia.carlog.server

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.fellipecorreia.carlog.R
import com.fellipecorreia.carlog.backup.BackupCodec
import com.fellipecorreia.carlog.backup.BackupManager
import com.fellipecorreia.carlog.backup.BackupSummary
import com.fellipecorreia.carlog.data.AttachmentStore
import com.fellipecorreia.carlog.work.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Sincronia com o Nextcloud do usuário, por WebDAV, numa pasta escolhida por
 * ele (`CarLog`, se não escolher):
 *
 * - `Entrada/`: pacotes (.zip no formato do backup) que entram pelo "Importar e
 *   somar" e depois vão para `Importados/`. É por aqui que chega dado pessoal
 *   preparado fora do celular, sem passar por Google Drive.
 * - `Backups/`: um backup por dia em que algo mudou (ver [BackupRetention]).
 * - `Documentos/`: cópia legível de cada anexo (ver [DocumentMirror]), para
 *   abrir no Nextcloud mesmo sem o celular.
 *
 * Só apaga do servidor o que esta instalação mesma enviou para `Documentos/`:
 * um app reinstalado, ainda vazio, não apaga a cópia que já estava lá.
 */
class ServerSync(
    private val context: Context,
    private val backup: BackupManager,
    private val files: AttachmentStore,
    private val prefs: SharedPreferences,
) {
    data class Config(val url: String, val user: String, val password: String, val folder: String) {
        val backups: String get() = "$folder/Backups"
        val docs: String get() = "$folder/Documentos"
        val inbox: String get() = "$folder/Entrada"
        val done: String get() = "$folder/Importados"
        val subfolders: List<String> get() = listOf(backups, docs, inbox, done)
    }

    data class Report(
        val imported: List<String>,
        val importedSummary: BackupSummary?,
        val backupName: String?,
        val uploaded: Int,
        val removed: Int,
    )

    sealed interface Outcome {
        data object Disabled : Outcome
        data class Done(val report: Report) : Outcome
        data class Failed(val message: String, val unreachable: Boolean) : Outcome
    }

    val config: Config?
        get() {
            val url = prefs.getString(KEY_URL, null) ?: return null
            val user = prefs.getString(KEY_USER, null) ?: return null
            val password = prefs.getString(KEY_PASSWORD, null) ?: return null
            return Config(url, user, password, prefs.getString(KEY_FOLDER, null) ?: ServerFolder.DEFAULT)
        }

    val lastSynced: Instant? get() = prefs.getLong(KEY_LAST_SYNC, -1).takeIf { it >= 0 }?.let(Instant::ofEpochMilli)

    val lastError: String? get() = prefs.getString(KEY_ERROR, null)

    /** Confere o acesso, cria as pastas e só então guarda os dados. Devolve o endereço arrumado. */
    suspend fun connect(address: String, user: String, password: String, folder: String): String {
        val url = ServerAddress.normalize(address)
        val cleanFolder = ServerFolder.normalize(folder)
        val cleanUser = user.trim()
        require(cleanUser.isNotEmpty()) { "Informe o usuário do Nextcloud." }
        require(password.isNotBlank()) { "Informe a senha de app." }
        withContext(Dispatchers.IO) {
            val dav = WebDav(url, cleanUser, password.trim())
            dav.check()
            ensureFolders(dav, Config(url, cleanUser, password.trim(), cleanFolder))
        }
        prefs.edit {
            putString(KEY_URL, url)
            putString(KEY_USER, cleanUser)
            putString(KEY_PASSWORD, password.trim())
            putString(KEY_FOLDER, cleanFolder)
            remove(KEY_ERROR)
            // Outro servidor (ou o mesmo, de novo): envia tudo na próxima vez.
            remove(KEY_BACKUP_HASH)
            remove(KEY_MIRROR)
        }
        return url
    }

    /** Esquece o servidor. O que já está lá fica. */
    fun disconnect() {
        prefs.edit { clear() }
        NotificationManagerCompat.from(context).cancel(Notifications.ID_SERVER_FAILED)
    }

    suspend fun sync(): Outcome = lock.withLock {
        val config = config ?: return@withLock Outcome.Disabled
        try {
            val dav = WebDav(config.url, config.user, config.password)
            val report = withContext(Dispatchers.IO) {
                ensureFolders(dav, config)
                val (imported, summary) = receive(dav, config)
                val backupName = uploadBackup(dav, config)
                val (uploaded, removed) = mirror(dav, config)
                Report(imported, summary, backupName, uploaded, removed)
            }
            prefs.edit {
                putLong(KEY_LAST_SYNC, System.currentTimeMillis())
                remove(KEY_ERROR)
            }
            NotificationManagerCompat.from(context).cancel(Notifications.ID_SERVER_FAILED)
            Outcome.Done(report)
        } catch (e: Exception) {
            val message = e.message ?: e.javaClass.simpleName
            val unreachable = e is ServerException && e.unreachable
            val previous = lastError
            prefs.edit { putString(KEY_ERROR, message) }
            // Fora de casa e sem Tailscale o servidor some, e isso é normal: só
            // avisa se faz dias que não dá certo.
            val stale = lastSynced?.let { ChronoUnit.DAYS.between(it, Instant.now()) >= STALE_DAYS } ?: true
            if (message != previous && (!unreachable || stale)) notifyFailure(message)
            Outcome.Failed(message, unreachable)
        }
    }

    /** Os backups do servidor, do mais novo para o mais velho. */
    suspend fun listBackups(): List<DavEntry> = withContext(Dispatchers.IO) {
        val config = config ?: return@withContext emptyList()
        WebDav(config.url, config.user, config.password).list(config.backups).orEmpty()
            .filter { !it.isFolder && it.name.endsWith(".zip") }
            .sortedByDescending { it.name }
    }

    /** Baixa um backup do servidor e restaura (troca tudo, como o "Restaurar" de arquivo). */
    suspend fun restore(name: String): BackupSummary = lock.withLock {
        val config = config ?: error("Nenhum servidor configurado.")
        val temp = File(context.cacheDir, "server-restore.zip")
        try {
            withContext(Dispatchers.IO) {
                WebDav(config.url, config.user, config.password).download("${config.backups}/$name", temp)
            }
            val summary = backup.restore(Uri.fromFile(temp))
            // Os dados mudaram: o próximo backup e a cópia dos documentos vão inteiros.
            prefs.edit {
                remove(KEY_BACKUP_HASH)
                remove(KEY_MIRROR)
            }
            summary
        } finally {
            temp.delete()
        }
    }

    /** Cria a pasta do app (e as de cima dela) e as pastas dentro dela que faltarem. */
    private fun ensureFolders(dav: WebDav, config: Config) {
        val existing = dav.list(config.folder)?.filter { it.isFolder }?.map { "${config.folder}/${it.name}" }
        if (existing == null) dav.createFolders(config.folder)
        config.subfolders.filterNot { existing.orEmpty().contains(it) }.forEach { dav.createFolder(it) }
    }

    /** Importa os pacotes de `Entrada/` e os move para `Importados/`. */
    private suspend fun receive(dav: WebDav, config: Config): Pair<List<String>, BackupSummary?> {
        val packages = dav.list(config.inbox).orEmpty().filter { !it.isFolder && it.name.endsWith(".zip", ignoreCase = true) }
        if (packages.isEmpty()) return emptyList<String>() to null
        val dir = File(context.cacheDir, "server-inbox").apply { mkdirs() }
        var total: BackupSummary? = null
        val names = mutableListOf<String>()
        try {
            for (entry in packages.sortedBy { it.name }) {
                val temp = File(dir, "pacote.zip")
                dav.download("${config.inbox}/${entry.name}", temp)
                val added = try {
                    backup.importAdding(Uri.fromFile(temp))
                } catch (e: Exception) {
                    throw ServerException("Pacote ${entry.name}: ${e.message ?: e.javaClass.simpleName}", cause = e)
                }
                dav.move("${config.inbox}/${entry.name}", "${config.done}/${entry.name}")
                names += entry.name
                total = total?.plus(added) ?: added
            }
        } finally {
            dir.deleteRecursively()
        }
        return names to total
    }

    /** Envia um backup se algo mudou desde o último (ou se não há nenhum lá). */
    private suspend fun uploadBackup(dav: WebDav, config: Config): String? {
        val data = backup.snapshot()
        val hash = BackupCodec.contentHash(data)
        val existing = dav.list(config.backups).orEmpty().filter { !it.isFolder }.map { it.name }
        val hasOne = existing.any { BackupRetention.dateOf(it) != null }
        if (hasOne && hash == prefs.getString(KEY_BACKUP_HASH, null)) return null

        val name = BackupRetention.nameFor(LocalDate.now())
        val temp = File(context.cacheDir, "server-backup.zip")
        try {
            temp.outputStream().use { backup.write(it, data) }
            dav.upload("${config.backups}/$name", temp)
        } finally {
            temp.delete()
        }
        BackupRetention.toDelete(existing + name).forEach { dav.delete("${config.backups}/$it") }
        prefs.edit { putString(KEY_BACKUP_HASH, hash) }
        backup.markBackedUp()
        return name
    }

    /** Deixa `Documentos/` igual ao app. Devolve (enviados, apagados). */
    private suspend fun mirror(dav: WebDav, config: Config): Pair<Int, Int> {
        val docs = config.docs
        val plan = DocumentMirror.plan(backup.snapshot())
        val sent = loadMirrorState().toMutableMap()
        var uploaded = 0
        var removed = 0
        try {
            val folders = plan.keys.map { it.substringBeforeLast('/') }.distinct()
            val present = folders.associateWith { folder ->
                val listing = dav.list("$docs/$folder")
                if (listing == null) {
                    // A de documentos já existe; a do veículo pode ter sido criada
                    // há pouco, para a de manutenções, e aí MKCOL só responde 405.
                    dav.createFolders("$docs/$folder", existing = docs)
                    emptySet()
                } else {
                    listing.filter { !it.isFolder }.map { it.name }.toSet()
                }
            }
            for ((path, source) in plan) {
                val name = path.substringAfterLast('/')
                val folder = path.substringBeforeLast('/')
                if (sent[path] == source.key && name in present.getValue(folder)) continue
                when (source) {
                    is MirrorSource.File -> {
                        val file = files.file(source.fileName)
                        if (!file.isFile) continue
                        dav.upload("$docs/$path", file)
                    }
                    is MirrorSource.Text ->
                        dav.upload("$docs/$path", source.content.toByteArray(), "text/plain; charset=utf-8")
                }
                sent[path] = source.key
                uploaded++
            }
            for (path in sent.keys - plan.keys) {
                dav.delete("$docs/$path")
                sent.remove(path)
                removed++
            }
        } finally {
            saveMirrorState(sent)
        }
        return uploaded to removed
    }

    private fun loadMirrorState(): Map<String, String> =
        prefs.getString(KEY_MIRROR, null)?.let { runCatching { json.decodeFromString(stateSerializer, it) }.getOrNull() }
            .orEmpty()

    private fun saveMirrorState(state: Map<String, String>) {
        prefs.edit { putString(KEY_MIRROR, json.encodeToString(stateSerializer, state)) }
    }

    @SuppressLint("MissingPermission") // canPost() confere a permissão.
    private fun notifyFailure(message: String) {
        if (!Notifications.canPost(context)) return
        val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("A cópia no servidor falhou")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(Notifications.openSettings(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(Notifications.ID_SERVER_FAILED, notification)
    }

    companion object {
        /** Arquivo próprio de preferências: a senha não se mistura com o resto. */
        const val PREFS_NAME = "server"

        private const val STALE_DAYS = 3
        private const val KEY_URL = "url"
        private const val KEY_USER = "user"
        private const val KEY_PASSWORD = "app_password"
        private const val KEY_FOLDER = "folder"
        private const val KEY_LAST_SYNC = "last_sync_millis"
        private const val KEY_ERROR = "error"
        private const val KEY_BACKUP_HASH = "backup_hash"
        private const val KEY_MIRROR = "mirror_state"

        /** Um de cada vez: o trabalho diário e o botão podem coincidir. */
        private val lock = Mutex()
        private val json = Json
        private val stateSerializer = MapSerializer(String.serializer(), String.serializer())
    }
}

private operator fun BackupSummary.plus(other: BackupSummary) = BackupSummary(
    vehicles + other.vehicles,
    services + other.services,
    fuelEntries + other.fuelEntries,
    attachments + other.attachments,
    licenses + other.licenses,
)
