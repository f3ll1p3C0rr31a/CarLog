package com.fellipecorreia.carlog.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fellipecorreia.carlog.CarLogApplication
import com.fellipecorreia.carlog.server.ServerSync
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as CarLogApplication).container.reminders.check()
        return Result.success()
    }
}

class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as CarLogApplication).container.autoBackup.run()
        // Falha fica registrada e avisada; tentar de novo na hora não resolve falta de acesso à pasta.
        return Result.success()
    }
}

class ServerSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val outcome = (applicationContext as CarLogApplication).container.serverSync.sync()
        // Servidor fora de alcance (fora de casa, Tailscale desligado): tenta de
        // novo mais tarde. Outra falha fica registrada e avisada.
        return if (outcome is ServerSync.Outcome.Failed && outcome.unreachable) Result.retry() else Result.success()
    }
}

object Work {
    /** Agenda os trabalhos diários. Chamado a cada abertura; o que já está agendado não muda. */
    fun schedule(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.enqueueUniquePeriodicWork(
            "reminders",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(LocalTime.of(9, 0)).toMinutes(), TimeUnit.MINUTES)
                .build(),
        )
        manager.enqueueUniquePeriodicWork(
            "auto-backup",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(LocalTime.of(21, 0)).toMinutes(), TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build(),
        )
        // Sem servidor configurado, o trabalho roda e não faz nada.
        manager.enqueueUniquePeriodicWork(
            "server-sync",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ServerSyncWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntil(LocalTime.of(21, 30)).toMinutes(), TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build(),
        )
    }

    private fun delayUntil(time: LocalTime): Duration {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(time)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }
}
