package com.fellipecorreia.carlog.work

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.fellipecorreia.carlog.R
import com.fellipecorreia.carlog.data.CarLogRepository
import com.fellipecorreia.carlog.domain.DueLevel
import com.fellipecorreia.carlog.ui.displayName
import com.fellipecorreia.carlog.ui.dueText
import com.fellipecorreia.carlog.ui.remainingText
import kotlinx.coroutines.flow.first

/**
 * Notifica os planos perto de vencer ou vencidos. Cada plano avisa uma vez
 * por situação: de novo só se ela mudar (de "perto" para "vencido", ou um
 * vencimento novo depois de a manutenção ser feita).
 */
class Reminders(
    private val context: Context,
    private val repository: CarLogRepository,
    private val prefs: SharedPreferences,
) {
    @SuppressLint("MissingPermission") // canPost() confere a permissão.
    suspend fun check() {
        if (!Notifications.canPost(context)) return
        val manager = NotificationManagerCompat.from(context)
        val notified = prefs.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty()
        val current = mutableSetOf<String>()

        for (overview in repository.observeOverviews().first()) {
            for (status in overview.plans) {
                if (status.level != DueLevel.SOON && status.level != DueLevel.OVERDUE) continue
                val key = "${status.plan.id}|${status.level}|${status.dueKm}|${status.dueDate}"
                current += key
                if (key in notified) continue
                val title = if (status.level == DueLevel.OVERDUE) "Vencida: ${status.plan.title}" else status.plan.title
                val text = listOfNotNull(status.remainingText, status.dueText).joinToString(" · ")
                val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_REMINDERS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("${overview.vehicle.displayName}: $title")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(Notifications.openVehicle(context, overview.vehicle.id))
                    .setAutoCancel(true)
                    .build()
                manager.notify(Notifications.planNotificationId(status.plan.id), notification)
            }
        }
        // O que saiu da lista foi feito (ou o plano foi apagado): a notificação some.
        val stillDue = current.map { it.substringBefore('|') }.toSet()
        notified.map { it.substringBefore('|') }.filter { it !in stillDue }
            .mapNotNull { it.toLongOrNull() }
            .forEach { manager.cancel(Notifications.planNotificationId(it)) }
        prefs.edit { putStringSet(KEY_NOTIFIED, current) }
    }

    private companion object {
        const val KEY_NOTIFIED = "notified_plans"
    }
}
