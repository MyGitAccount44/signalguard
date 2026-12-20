package com.tgspamshield.sms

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
import com.tgspamshield.domain.sms.IncomingSmsNotifier

class AndroidIncomingSmsNotifier(context: Context) : IncomingSmsNotifier {

    private val appContext: Context = context.applicationContext

    @Volatile
    override var activeThreadId: Long? = null

    private val largeIconBitmap: Bitmap? by lazy {
        BitmapFactory.decodeResource(appContext.resources, R.drawable.ic_notification_large_shield)
    }

    private fun ensureChannel() {
        val notificationManager = appContext.getSystemService(NotificationManager::class.java) ?: return
        if (notificationManager.getNotificationChannel(ShieldApplication.ALLOWED_SMS_CHANNEL_ID) != null) {
            return
        }
        val channel = NotificationChannel(
            ShieldApplication.ALLOWED_SMS_CHANNEL_ID,
            ShieldApplication.ALLOWED_SMS_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Notifications for incoming SMS text messages."
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
    }

    override fun cancelThreadNotification(threadId: Long) {
        val notificationId = notificationIdForThread(threadId)
        NotificationManagerCompat.from(appContext).cancel(notificationId)
    }

    @SuppressLint("MissingPermission")
    override fun notifyIncomingSms(
        threadId: Long,
        address: String,
        displayName: String?,
        body: String,
        timestampEpochMs: Long,
    ) {
        if (activeThreadId == threadId) {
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

        val notificationId = notificationIdForThread(threadId)
        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
            putExtra(EXTRA_OPEN_SMS_THREAD_ID, threadId)
            putExtra(EXTRA_OPEN_SMS_ADDRESS, address)
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = displayName?.takeIf { it.isNotBlank() } ?: address
        val builtNotification = NotificationCompat.Builder(
            appContext,
            ShieldApplication.ALLOWED_SMS_CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setColor(TELEGRAM_SHIELD_BLUE)
            .apply { largeIconBitmap?.let { setLargeIcon(it) } }
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setWhen(timestampEpochMs)
            .setContentIntent(pendingIntent)
            .build()

        try {
            notificationManagerCompat.notify(notificationId, builtNotification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently between check and post.
        }
    }

    companion object {
        const val NOTIFICATION_ID_BASE = 40_000
        const val TELEGRAM_SHIELD_BLUE = 0xFF2AABEE.toInt()
        const val EXTRA_OPEN_SMS_THREAD_ID = "extra_open_sms_thread_id"
        const val EXTRA_OPEN_SMS_ADDRESS = "extra_open_sms_address"

        fun notificationIdForThread(threadId: Long): Int =
            NOTIFICATION_ID_BASE + ((threadId xor (threadId ushr 32)).toInt() and 0x7FFF)
    }
}
