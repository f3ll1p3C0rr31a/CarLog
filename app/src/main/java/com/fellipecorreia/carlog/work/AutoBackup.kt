package com.fellipecorreia.carlog.work

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.documentfile.provider.DocumentFile
import com.fellipecorreia.carlog.R
import com.fellipecorreia.carlog.backup.BackupCodec
import com.fellipecorreia.carlog.backup.BackupManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Uma vez por dia, grava `carlog-auto-AAAA-MM-DD.zip` na pasta escolhida, se
 * algo mudou desde o último. Guarda os [KEEP] mais recentes e apaga os mais
 * velhos (só os automáticos; um backup salvo à mão nunca é apagado).
 */
class AutoBackup(
    private val context: Context,
    private val backup: BackupManager,
    private val prefs: SharedPreferences,
) {
    sealed interface Outcome {
        data object Disabled : Outcome
        data object Unchanged : Outcome
        data class Saved(val fileName: String) : Outcome
        data class Failed(val message: String) : Outcome
    }

    val folder: Uri? get() = prefs.getString(KEY_FOLDER, null)?.let(Uri::parse)

    fun folderName(): String? = folder?.let { runCatching { DocumentFile.fromTreeUri(context, it)?.name }.getOrNull() }

    val lastSaved: LocalDate?
        get() = prefs.getLong(KEY_LAST_SAVED, -1).takeIf { it >= 0 }?.let(LocalDate::ofEpochDay)

    val lastError: String? get() = prefs.getString(KEY_ERROR, null)

    fun enable(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        folder?.takeIf { it != uri }?.let(::release)
        prefs.edit {
            putString(KEY_FOLDER, uri.toString())
            remove(KEY_HASH)
            remove(KEY_ERROR)
        }
    }

    fun disable() {
        folder?.let(::release)
        prefs.edit {
            remove(KEY_FOLDER)
            remove(KEY_HASH)
            remove(KEY_ERROR)
        }
    }

    suspend fun run(): Outcome {
        val uri = folder ?: return Outcome.Disabled
        return try {
            val data = backup.snapshot()
            val hash = BackupCodec.contentHash(data)
            val name = withContext(Dispatchers.IO) {
                val dir = DocumentFile.fromTreeUri(context, uri)
                if (dir == null || !dir.canWrite()) error("Sem acesso à pasta. Escolha a pasta de novo.")
                val existing = dir.listFiles().filter { it.isAutoBackup() }
                if (hash == prefs.getString(KEY_HASH, null) && existing.isNotEmpty()) return@withContext null
                val name = "$PREFIX${LocalDate.now()}.zip"
                existing.find { it.name == name }?.delete()
                val file = dir.createFile("application/zip", name) ?: error("Não foi possível criar o arquivo.")
                val stream = context.contentResolver.openOutputStream(file.uri, "wt")
                    ?: error("Não foi possível gravar o arquivo.")
                stream.use { backup.write(it, data) }
                dir.listFiles().filter { it.isAutoBackup() }
                    .sortedByDescending { it.name }
                    .drop(KEEP)
                    .forEach { it.delete() }
                name
            } ?: return Outcome.Unchanged
            prefs.edit {
                putString(KEY_HASH, hash)
                putLong(KEY_LAST_SAVED, LocalDate.now().toEpochDay())
                remove(KEY_ERROR)
            }
            backup.markBackedUp()
            NotificationManagerCompat.from(context).cancel(Notifications.ID_BACKUP_FAILED)
            Outcome.Saved(name)
        } catch (e: Exception) {
            val message = e.message ?: e.javaClass.simpleName
            val previous = lastError
            prefs.edit { putString(KEY_ERROR, message) }
            if (message != previous) notifyFailure(message)
            Outcome.Failed(message)
        }
    }

    @SuppressLint("MissingPermission") // canPost() confere a permissão.
    private fun notifyFailure(message: String) {
        if (!Notifications.canPost(context)) return
        val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("O backup automático falhou")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(Notifications.openSettings(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(Notifications.ID_BACKUP_FAILED, notification)
    }

    private fun release(uri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    private fun DocumentFile.isAutoBackup() = name?.let { it.startsWith(PREFIX) && it.endsWith(".zip") } == true

    private companion object {
        const val PREFIX = "carlog-auto-"
        const val KEEP = 10
        const val KEY_FOLDER = "auto_backup_folder"
        const val KEY_HASH = "auto_backup_hash"
        const val KEY_LAST_SAVED = "auto_backup_last_epoch_day"
        const val KEY_ERROR = "auto_backup_error"
    }
}
