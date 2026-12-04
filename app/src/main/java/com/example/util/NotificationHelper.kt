package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.BroadcastNotification

object NotificationHelper {

    const val OVERLAY_CHANNEL_ID = "aerox_overlay_channel"
    const val ALERTS_CHANNEL_ID = "aerox_alerts_channel"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val overlayChannel = NotificationChannel(
                OVERLAY_CHANNEL_ID,
                context.getString(R.string.overlay_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls active floating portal window and audio playback"
                setShowBadge(false)
            }

            val alertsChannel = NotificationChannel(
                ALERTS_CHANNEL_ID,
                context.getString(R.string.alerts_notification_channel),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Live announcements and updates from admin"
            }

            manager.createNotificationChannel(overlayChannel)
            manager.createNotificationChannel(alertsChannel)
        }
    }

    fun showBroadcastNotification(context: Context, alert: BroadcastNotification) {
        ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            alert.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = when (alert.priority) {
            "urgent" -> NotificationCompat.PRIORITY_HIGH
            "alert" -> NotificationCompat.PRIORITY_DEFAULT
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, ALERTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aerox)
            .setContentTitle(alert.title.ifBlank { context.getString(R.string.app_name) })
            .setContentText(alert.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.message))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(
            (alert.id.hashCode() and 0x7FFFFFFF).coerceAtLeast(1001),
            notification
        )
    }
}
