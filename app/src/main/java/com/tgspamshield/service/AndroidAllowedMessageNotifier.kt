package com.tgspamshield.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tgspamshield.MainActivity
import com.tgspamshield.R
import com.tgspamshield.ShieldApplication
import com.tgspamshield.domain.notifier.AllowedMessageNotification
import com.tgspamshield.domain.notifier.AllowedMessageNotifier

class AndroidAllowedMessageNotifier(context: Context) : AllowedMessageNotifier {

    private val appContext: Context = context.applicationContext

    private val largeIconBitmap: Bitmap? by lazy {
        BitmapFactory.decodeResource(appContext.resources, R.drawable.ic_notification_large_shield)
    }

    private fun ensureChannel() {
        val notificationManager = appContext.getSystemService(NotificationManager::class.java) ?: return
        if (notificationManager.getNotificationChannel(ShieldApplication.ALLOWED_DM_CHANNEL_ID) != null) {
            return
        }
        val channel = NotificationChannel(
            ShieldApplication.ALLOWED_DM_CHANNEL_ID,
            ShieldApplication.ALLOWED_DM_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Notifications for direct messages from contacts and allowed senders."
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    override fun notifyAllowedMessage(notification: AllowedMessageNotification) {
        val notificationManagerCompat = NotificationManagerCompat.from(appContext)
        if (!notificationManagerCompat.areNotificationsEnabled()) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannel()

        val notificationId = notificationIdForChat(notification.chatId)
        val launchIntent = Intent(appContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN_TG_CHAT_ID, notification.chatId)
            .putExtra(EXTRA_OPEN_TG_TITLE, notification.senderDisplayName)
            .putExtra(EXTRA_OPEN_TG_PEER_ID, notification.senderUserId)

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builtNotification = NotificationCompat.Builder(
            appContext,
            ShieldApplication.ALLOWED_DM_CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setColor(TELEGRAM_SHIELD_BLUE)
            .apply { largeIconBitmap?.let { setLargeIcon(it) } }
            .setContentTitle(notification.senderDisplayName)
            .setContentText(notification.messageSnippet)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.messageSnippet))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setWhen(notification.timestampEpochSec * 1000L)
            .setContentIntent(pendingIntent)
            .build()

        try {
            notificationManagerCompat.notify(notificationId, builtNotification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently between check and post.
        }
    }

    companion object {
        const val NOTIFICATION_ID_BASE = 20_000
        const val TELEGRAM_SHIELD_BLUE = 0xFF38BDF8.toInt()
        const val EXTRA_OPEN_TG_CHAT_ID = "extra_open_tg_chat_id"
        const val EXTRA_OPEN_TG_TITLE = "extra_open_tg_title"
        const val EXTRA_OPEN_TG_PEER_ID = "extra_open_tg_peer_id"

        fun notificationIdForChat(chatId: Long): Int =
            NOTIFICATION_ID_BASE + ((chatId xor (chatId ushr 32)).toInt() and 0x7FFF)
    }
}
