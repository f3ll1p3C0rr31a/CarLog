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
import com.fellipecorreia.carlog.domain.Format
import com.fellipecorreia.carlog.domain.licenseStatus
import com.fellipecorreia.carlog.ui.displayName
import com.fellipecorreia.carlog.ui.dueText
import com.fellipecorreia.carlog.ui.licenseRemainingText
import com.fellipecorreia.carlog.ui.remainingText
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/**
 * Notifica os planos e as CNHs perto de vencer ou vencidos. Cada um avisa uma
 * vez por situação: de novo só se ela mudar (de "perto" para "vencido", ou um
 * vencimento novo depois de a manutenção ser feita ou a CNH renovada).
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
        checkLicenses(manager)
    }

    @SuppressLint("MissingPermission") // Só é chamado depois de canPost().
    private suspend fun checkLicenses(manager: NotificationManagerCompat) {
        val notified = prefs.getStringSet(KEY_NOTIFIED_LICENSES, emptySet()).orEmpty()
        val current = mutableSetOf<String>()
        val today = LocalDate.now()
        for (license in repository.observeLicenses().first()) {
            val status = licenseStatus(license.expiresOn, today)
            if (status.level != DueLevel.SOON && status.level != DueLevel.OVERDUE) continue
            val key = "${license.id}|${status.level}|${license.expiresOn}"
            current += key
            if (key in notified) continue
            val title = if (status.level == DueLevel.OVERDUE) "CNH vencida" else "CNH perto de vencer"
            val text = "${license.holder} · validade ${Format.date(license.expiresOn)} · " +
                licenseRemainingText(license.expiresOn, today)
            val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_REMINDERS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(Notifications.openApp(context))
                .setAutoCancel(true)
                .build()
            manager.notify(Notifications.licenseNotificationId(license.id), notification)
        }
        // Renovada ou apagada: a notificação some.
        val stillDue = current.map { it.substringBefore('|') }.toSet()
        notified.map { it.substringBefore('|') }.filter { it !in stillDue }
            .mapNotNull { it.toLongOrNull() }
            .forEach { manager.cancel(Notifications.licenseNotificationId(it)) }
        prefs.edit { putStringSet(KEY_NOTIFIED_LICENSES, current) }
    }

    private companion object {
        const val KEY_NOTIFIED = "notified_plans"
        const val KEY_NOTIFIED_LICENSES = "notified_licenses"
    }
}
