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
    }

    companion object {
        const val PROTECTION_CHANNEL_ID = "spam_shield_protection"
        const val PROTECTION_CHANNEL_NAME = "Spam Shield Protection"
    }
}
