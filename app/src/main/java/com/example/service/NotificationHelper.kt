package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.NtfyMessageEntity

object NotificationHelper {

    const val SERVICE_CHANNEL_ID = "ntfy_background_service"
    const val MESSAGES_CHANNEL_ID = "ntfy_messages_default"
    const val URGENT_CHANNEL_ID = "ntfy_messages_urgent"
    const val FOREGROUND_NOTIFICATION_ID = 1001
    const val EXTRA_OPEN_TOPIC = "extra_open_topic"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val serviceChannel = NotificationChannel(
            SERVICE_CHANNEL_ID,
            context.getString(R.string.service_notification_channel_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = context.getString(R.string.service_notification_channel_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }

        val messagesChannel = NotificationChannel(
            MESSAGES_CHANNEL_ID,
            context.getString(R.string.messages_notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.messages_notification_channel_desc)
        }

        val urgentChannel = NotificationChannel(
            URGENT_CHANNEL_ID,
            context.getString(R.string.messages_urgent_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.messages_urgent_channel_desc)
        }

        manager.createNotificationChannel(serviceChannel)
        manager.createNotificationChannel(messagesChannel)
        manager.createNotificationChannel(urgentChannel)
    }

    fun buildServiceNotification(context: Context, statusText: String): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, SERVICE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(contentPending)
            .build()
    }

    fun showMessageNotification(
        context: Context,
        channelDisplayName: String,
        message: NtfyMessageEntity
    ) {
        ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val channelId = if (message.priority >= 4) URGENT_CHANNEL_ID else MESSAGES_CHANNEL_ID
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TOPIC, message.topic)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            message.topic.hashCode(),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = message.title?.takeIf { it.isNotBlank() } ?: channelDisplayName
        val body = buildString {
            if (message.message.isNotBlank()) {
                append(message.message)
            } else if (!message.attachmentName.isNullOrBlank()) {
                append("Attachment: ${message.attachmentName}")
            }
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setSubText(channelDisplayName)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setWhen(message.timestamp * 1000L)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(
                when (message.priority) {
                    5 -> NotificationCompat.PRIORITY_MAX
                    4 -> NotificationCompat.PRIORITY_HIGH
                    2 -> NotificationCompat.PRIORITY_LOW
                    1 -> NotificationCompat.PRIORITY_MIN
                    else -> NotificationCompat.PRIORITY_DEFAULT
                }
            )

        val actionUrl = message.clickUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: message.attachmentUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

        if (actionUrl != null) {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(actionUrl))
            val actionPending = PendingIntent.getActivity(
                context,
                (message.id.hashCode() and 0x7FFFFFFF) xor 17,
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val label = if (!message.clickUrl.isNullOrBlank()) {
                context.getString(R.string.detail_open_link)
            } else {
                context.getString(R.string.detail_open_attachment)
            }
            builder.addAction(0, label, actionPending)
        }

        val notificationId = (message.id.hashCode() and 0x7FFFFFFF).coerceAtLeast(2000)
        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        }
    }
}
