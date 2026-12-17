package com.fellipecorreia.carlog.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import com.fellipecorreia.carlog.MainActivity

/** Canais e o toque na notificação, que abre o app no lugar certo. */
object Notifications {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_BACKUP = "backup"

    const val EXTRA_VEHICLE_ID = "com.fellipecorreia.carlog.VEHICLE_ID"
    const val EXTRA_OPEN_SETTINGS = "com.fellipecorreia.carlog.OPEN_SETTINGS"

    /** Ids fixos; os dos planos começam acima destes. */
    const val ID_BACKUP_FAILED = 1
    fun planNotificationId(planId: Long): Int = 1_000 + planId.toInt()

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, "Lembretes de manutenção", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Aviso quando uma manutenção programada está perto de vencer ou vencida." },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_BACKUP, "Backup automático", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Aviso quando o backup automático não consegue gravar." },
        )
    }

    fun canPost(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun openVehicle(context: Context, vehicleId: Long): PendingIntent =
        pending(context, vehicleId.toInt(), Intent(context, MainActivity::class.java).putExtra(EXTRA_VEHICLE_ID, vehicleId))

    fun openSettings(context: Context): PendingIntent =
        pending(context, -1, Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN_SETTINGS, true))

    private fun pending(context: Context, requestCode: Int, intent: Intent): PendingIntent {
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
