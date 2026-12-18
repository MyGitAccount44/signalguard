package com.tgspamshield

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.tgspamshield.di.AppContainer
import com.tgspamshield.di.DefaultAppContainer

class ShieldApplication : Application() {
    lateinit var container: AppContainer
        internal set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val notificationManager = getSystemService(NotificationManager::class.java) ?: return
        val protectionChannel = NotificationChannel(
            PROTECTION_CHANNEL_ID,
            PROTECTION_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = "Keeps background spam protection active."
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(protectionChannel)

        val allowedDmChannel = NotificationChannel(
            ALLOWED_DM_CHANNEL_ID,
            ALLOWED_DM_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Notifications for direct messages from contacts and allowed senders."
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(allowedDmChannel)

        val allowedSmsChannel = NotificationChannel(
            ALLOWED_SMS_CHANNEL_ID,
            ALLOWED_SMS_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Notifications for incoming SMS text messages."
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(allowedSmsChannel)
    }

    companion object {
        const val PROTECTION_CHANNEL_ID = "spam_shield_protection"
        const val PROTECTION_CHANNEL_NAME = "Spam Shield Protection"
        const val ALLOWED_DM_CHANNEL_ID = "allowed_dm_notifications"
        const val ALLOWED_DM_CHANNEL_NAME = "Allowed Messages"
        const val ALLOWED_SMS_CHANNEL_ID = "allowed_sms_notifications"
        const val ALLOWED_SMS_CHANNEL_NAME = "Text Messages"
    }
}
