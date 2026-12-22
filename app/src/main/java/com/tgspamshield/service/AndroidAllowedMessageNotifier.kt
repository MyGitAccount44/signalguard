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
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.notifier.AllowedMessageNotification
import com.tgspamshield.domain.notifier.AllowedMessageNotifier
import java.io.File

class AndroidAllowedMessageNotifier(context: Context) : AllowedMessageNotifier {

    private val appContext: Context = context.applicationContext

    @Volatile
    override var activeChatId: Long? = null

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
            description = "Notifications for incoming Telegram DMs and group messages."
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
    }

    override fun cancelChatNotification(chatId: Long) {
        val notificationId = notificationIdForChat(chatId)
        NotificationManagerCompat.from(appContext).cancel(notificationId)
    }

    @SuppressLint("MissingPermission")
    override fun notifyAllowedMessage(notification: AllowedMessageNotification) {
        if (activeChatId == notification.chatId) {
            return
        }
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

        val contentTitle = if (notification.isGroup) {
            notification.chatTitle?.takeIf { it.isNotBlank() } ?: "Group Chat"
        } else {
            notification.senderDisplayName
        }
        val contentText = if (notification.isGroup && notification.senderDisplayName.isNotBlank()) {
            "${notification.senderDisplayName}: ${notification.messageSnippet}"
        } else {
            notification.messageSnippet
        }

        val notificationId = notificationIdForChat(notification.chatId)
        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
            putExtra(EXTRA_OPEN_TG_CHAT_ID, notification.chatId)
            putExtra(EXTRA_OPEN_TG_TITLE, contentTitle)
            if (notification.isGroup) {
                val kind = if (notification.isSupergroup) {
                    TelegramChatKind.SUPERGROUP
                } else {
                    TelegramChatKind.BASIC_GROUP
                }
                putExtra(EXTRA_OPEN_TG_KIND, kind.name)
            } else {
                putExtra(EXTRA_OPEN_TG_PEER_ID, notification.senderUserId)
                putExtra(EXTRA_OPEN_TG_KIND, TelegramChatKind.PRIVATE.name)
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val mediaBitmap = decodeNotificationThumbnail(notification.mediaThumbnailPath)
        val builtNotification = NotificationCompat.Builder(
            appContext,
            ShieldApplication.ALLOWED_DM_CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setColor(TELEGRAM_SHIELD_BLUE)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .apply {
                if (mediaBitmap != null) {
                    setLargeIcon(mediaBitmap)
                    setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(mediaBitmap)
                            .bigLargeIcon(null as Bitmap?)
                            .setSummaryText(contentText),
                    )
                } else {
                    largeIconBitmap?.let { setLargeIcon(it) }
                    setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
                }
            }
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
        const val EXTRA_OPEN_TG_KIND = "extra_open_tg_kind"

        fun notificationIdForChat(chatId: Long): Int =
            NOTIFICATION_ID_BASE + ((chatId xor (chatId ushr 32)).toInt() and 0x7FFF)

        internal fun decodeNotificationThumbnail(
            path: String?,
            maxDimensionPx: Int = 512,
        ): Bitmap? {
            if (path.isNullOrBlank()) return null
            return try {
                val file = File(path)
                if (!file.exists() || !file.isFile || file.length() <= 0L) {
                    return null
                }
                val bounds = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeFile(path, bounds)
                val outW = bounds.outWidth
                val outH = bounds.outHeight
                if (outW <= 0 || outH <= 0) {
                    return null
                }
                var sampleSize = 1
                while (outW / sampleSize > maxDimensionPx || outH / sampleSize > maxDimensionPx) {
                    sampleSize *= 2
                }
                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                }
                BitmapFactory.decodeFile(path, decodeOptions)
            } catch (_: Throwable) {
                null
            }
        }
    }
}
