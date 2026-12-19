package com.fellipecorreia.carlog

import android.app.Application
import android.content.Context
import com.fellipecorreia.carlog.backup.BackupManager
import com.fellipecorreia.carlog.data.AttachmentStore
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.db.CarLogDatabase
import com.fellipecorreia.carlog.server.ServerSync
import com.fellipecorreia.carlog.work.AutoBackup
import com.fellipecorreia.carlog.work.Notifications
import com.fellipecorreia.carlog.work.Reminders
import com.fellipecorreia.carlog.work.Work
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Injeção de dependência manual: o app é pequeno demais para precisar de Hilt. */
class AppContainer(context: Context) {
    val prefs = context.getSharedPreferences("carlog", Context.MODE_PRIVATE)!!
    private val database = CarLogDatabase.build(context)
    val files = AttachmentStore(context)
    val repository = CarLogRepository(database, prefs, files)
    val backup = BackupManager(context, database, prefs, files)
    val reminders = Reminders(context, repository, prefs)
    val autoBackup = AutoBackup(context, backup, prefs)
    val serverSync = ServerSync(
        context, backup, files,
        context.getSharedPreferences(ServerSync.PREFS_NAME, Context.MODE_PRIVATE),
    )
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

class CarLogApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
        Work.schedule(this)
        container.applicationScope.launch {
            container.repository.applyInitialDataIfNeeded()
            container.repository.sweepAttachments()
        }
    }
}
