package com.tgspamshield.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.tgspamshield.MainActivity
import com.tgspamshield.R
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.di.AppContainer
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.ShieldSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ShieldForegroundService : Service() {

    private lateinit var container: AppContainer
    private lateinit var serviceScope: CoroutineScope

    private var initJob: Job? = null
    private var processorJob: Job? = null
    private var pruneJob: Job? = null
    private var monitorJob: Job? = null
    private var lastStatusText: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        container = (application as ShieldApplication).container
        serviceScope = CoroutineScope(
            SupervisorJob() + (dispatcherOverride ?: Dispatchers.Main.immediate),
        )
        ensureProtectionNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val currentSettings = container.settingsRepository.settings.value
        val currentAuthState = container.telegramClient.authState.value
        val currentConnectionState = container.telegramClient.connectionState.value
        val initialStatus = computeStatusText(
            settings = currentSettings,
            authState = currentAuthState,
            connectionState = currentConnectionState,
        )
        promoteToForeground(initialStatus)

        if (intent?.action == ACTION_STOP ||
            shouldStopForState(currentSettings, currentAuthState)
        ) {
            stopServiceCleanly()
            return START_STICKY
        }

        startRuntimeIfNeeded()
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startRuntimeIfNeeded() {
        if (processorJob?.isActive != true) {
            if (initJob == null || initJob?.isCancelled == true) {
                initJob = serviceScope.launch {
                    try {
                        container.telegramClient.initialize()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to initialize Telegram client in foreground service", t)
                    }
                }
            }
            processorJob = container.eventProcessor.start(serviceScope)
        }

        if (pruneJob?.isActive != true) {
            pruneJob = serviceScope.launch {
                while (isActive) {
                    try {
                        container.blockedEventRepository.pruneExpired(
                            nowEpochMs = nowEpochMsProvider(),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                    delay(pruneIntervalMsOverride ?: DEFAULT_PRUNE_INTERVAL_MS)
                }
            }
        }

        if (monitorJob?.isActive != true) {
            monitorJob = serviceScope.launch {
                combine(
                    container.settingsRepository.settings,
                    container.telegramClient.authState,
                    container.telegramClient.connectionState,
                ) { settings, authState, connectionState ->
                    Triple(settings, authState, connectionState)
                }.collect { (settings, authState, connectionState) ->
                    if (shouldStopForState(settings, authState)) {
                        stopServiceCleanly()
                        return@collect
                    }
                    val statusText = computeStatusText(
                        settings = settings,
                        authState = authState,
                        connectionState = connectionState,
                    )
                    if (statusText != lastStatusText) {
                        lastStatusText = statusText
                        updateNotification(statusText)
                    }
                }
            }
        }
    }

    private fun shouldStopForState(settings: ShieldSettings, authState: AuthState): Boolean {
        return !settings.protectionEnabled ||
            authState is AuthState.LoggingOut ||
            authState is AuthState.Closed
    }

    private fun computeStatusText(
        settings: ShieldSettings,
        authState: AuthState,
        connectionState: ConnectionState,
    ): String {
        return when {
            authState !is AuthState.Ready || connectionState != ConnectionState.CONNECTED -> {
                STATUS_RECONNECTING
            }
            settings.enforcementMode == EnforcementMode.SHADOW -> STATUS_SHADOW
            else -> STATUS_CONNECTED
        }
    }

    private fun ensureProtectionNotificationChannel() {
        val notificationManager = getSystemService(NotificationManager::class.java) ?: return
        val existing = notificationManager.getNotificationChannel(
            ShieldApplication.PROTECTION_CHANNEL_ID,
        )
        if (existing != null) return

        val channel = NotificationChannel(
            ShieldApplication.PROTECTION_CHANNEL_ID,
            ShieldApplication.PROTECTION_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = "Keeps background spam protection active."
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(statusText: String): Notification {
        ensureProtectionNotificationChannel()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, ShieldApplication.PROTECTION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setColor(AndroidAllowedMessageNotifier.TELEGRAM_SHIELD_BLUE)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun promoteToForeground(statusText: String) {
        val notification = buildNotification(statusText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        lastStatusText = statusText
    }

    private fun updateNotification(statusText: String) {
        val notificationManager = getSystemService(NotificationManager::class.java) ?: return
        notificationManager.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun stopServiceCleanly() {
        processorJob?.cancel()
        processorJob = null
        pruneJob?.cancel()
        pruneJob = null
        monitorJob?.cancel()
        monitorJob = null
        initJob?.cancel()
        initJob = null
        lastStatusText = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val TAG = "ShieldForegroundService"

        const val NOTIFICATION_ID = 1001
        const val DEFAULT_PRUNE_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val ACTION_START = "com.tgspamshield.action.START_SHIELD_SERVICE"
        const val ACTION_STOP = "com.tgspamshield.action.STOP_SHIELD_SERVICE"
        const val STATUS_CONNECTED = "Connected & Protecting"
        const val STATUS_SHADOW = "Shadow Mode Active"
        const val STATUS_RECONNECTING = "Reconnecting..."

        internal var dispatcherOverride: CoroutineDispatcher? = null
        internal var pruneIntervalMsOverride: Long? = null
        internal var nowEpochMsProvider: () -> Long = System::currentTimeMillis

        fun createStartIntent(context: Context): Intent =
            Intent(context, ShieldForegroundService::class.java).apply {
                action = ACTION_START
            }

        fun createStopIntent(context: Context): Intent =
            Intent(context, ShieldForegroundService::class.java).apply {
                action = ACTION_STOP
            }
    }
}
