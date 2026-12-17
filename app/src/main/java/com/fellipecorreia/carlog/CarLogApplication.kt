package com.fellipecorreia.carlog

import android.app.Application
import android.content.Context
import com.fellipecorreia.carlog.backup.BackupManager
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.data.db.CarLogDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Injeção de dependência manual: o app é pequeno demais para precisar de Hilt. */
class AppContainer(context: Context) {
    private val prefs = context.getSharedPreferences("carlog", Context.MODE_PRIVATE)
    private val database = CarLogDatabase.build(context)
    val repository = CarLogRepository(database, prefs)
    val backup = BackupManager(context, database, prefs)
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

class CarLogApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.applicationScope.launch { container.repository.applyInitialDataIfNeeded() }
    }
}
