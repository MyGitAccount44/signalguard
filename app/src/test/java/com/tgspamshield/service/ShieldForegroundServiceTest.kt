package com.tgspamshield.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.MainActivity
import com.tgspamshield.R
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.di.AppContainer
import com.tgspamshield.di.DefaultAppContainer
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.fakes.FakeTelegramClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.android.controller.ServiceController

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShieldForegroundServiceTest {

    private lateinit var app: ShieldApplication
    private lateinit var originalContainer: AppContainer
    private lateinit var testScheduler: TestCoroutineScheduler
    private lateinit var testDispatcher: TestDispatcher

    private val createdContainers = mutableListOf<AppContainer>()
    private val createdServiceControllers = mutableListOf<ServiceController<ShieldForegroundService>>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        originalContainer = app.container
        testScheduler = TestCoroutineScheduler()
        testDispatcher = StandardTestDispatcher(testScheduler)
        ShieldForegroundService.dispatcherOverride = testDispatcher
        ShieldForegroundService.pruneIntervalMsOverride = null
        ShieldForegroundService.nowEpochMsProvider = System::currentTimeMillis
    }

    @After
    fun tearDown() {
        createdServiceControllers.asReversed().forEach { controller ->
            runCatching { controller.destroy() }
        }
        createdServiceControllers.clear()

        createdContainers.asReversed().forEach { container ->
            runCatching { container.close() }
        }
        createdContainers.clear()

        app.container = originalContainer
        ShieldForegroundService.dispatcherOverride = null
        ShieldForegroundService.pruneIntervalMsOverride = null
        ShieldForegroundService.nowEpochMsProvider = System::currentTimeMillis
    }

    @Test
    fun startCommandReturnsStickyPostsImportanceMinOngoingNotificationWithSpecialUseTypeAndMainActivityIntent() {
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(protectionEnabled = true, activatedAtEpochSec = 100L),
        )
        val telegramClient = FakeTelegramClient().apply {
            authStateFlow.value = AuthState.Ready(currentUser)
            connectionStateFlow.value = ConnectionState.CONNECTED
        }
        installTestContainer(
            settingsRepository = settingsRepo,
            telegramClient = telegramClient,
        )

        val startIntent = ShieldForegroundService.createStartIntent(app)
        val serviceController = Robolectric.buildService(ShieldForegroundService::class.java, startIntent)
            .also { createdServiceControllers.add(it) }
        val service = serviceController.create().get()

        val startResult = service.onStartCommand(startIntent, 0, 1)
        assertEquals(Service.START_STICKY, startResult)

        val notificationManager = app.getSystemService(NotificationManager::class.java)
        assertNotNull(notificationManager)
        val channel = notificationManager!!.getNotificationChannel(ShieldApplication.PROTECTION_CHANNEL_ID)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_MIN, channel!!.importance)

        val shadowService = Shadows.shadowOf(service)
        assertEquals(ShieldForegroundService.NOTIFICATION_ID, shadowService.lastForegroundNotificationId)
        assertFalse(shadowService.isForegroundStopped)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, service.foregroundServiceType)

        val foregroundNotification = shadowService.lastForegroundNotification
        assertNotNull(foregroundNotification)
        assertEquals(0xFF2AABEE.toInt(), foregroundNotification.color)
        assertEquals(R.drawable.ic_shield_notification, foregroundNotification.smallIcon?.resId)
        assertTrue((foregroundNotification.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertNotNull(foregroundNotification.contentIntent)
        val savedIntent = Shadows.shadowOf(foregroundNotification.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, savedIntent.component?.className)

        val postedNotification = Shadows.shadowOf(notificationManager)
            .getNotification(ShieldForegroundService.NOTIFICATION_ID)
        assertNotNull(postedNotification)
    }

    @Test
    fun repeatedOnStartCommandCallsAreIdempotentAndStartSingleEventProcessorSubscription() {
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                activatedAtEpochSec = 100L,
            ),
        )
        val telegramClient = FakeTelegramClient().apply {
            authStateFlow.value = AuthState.Ready(currentUser)
            connectionStateFlow.value = ConnectionState.CONNECTED
            users[9001L] = UserProfile(
                id = 9001L,
                firstName = "Spammer",
                isContact = false,
            )
        }
        installTestContainer(
            settingsRepository = settingsRepo,
            telegramClient = telegramClient,
        )

        val serviceController = buildServiceController()
            .create()
            .startCommand(0, 1)
            .startCommand(0, 2)
            .startCommand(0, 3)

        testScheduler.runCurrent()

        assertEquals(1, telegramClient.operations.count { it == "initialize" })

        val emitted = telegramClient.incomingEventsFlow.tryEmit(
            PrivateMessageEvent(
                chatId = 9001L,
                messageId = 10L,
                senderUserId = 9001L,
                messageEpochSec = 200L,
                isOutgoing = false,
                messageText = "Limited crypto offer",
            ),
        )
        assertTrue(emitted)

        testScheduler.runCurrent()

        assertEquals(1, telegramClient.callRecords.count { it.method == "blockSender" })
        assertEquals(listOf(9001L), telegramClient.blockedUserIds)

        serviceController.get()
    }

    @Test
    fun prunesExpiredEventsOnStartupAndPeriodicallyEvery24Hours() = runBlocking {
        val baseNowMs = System.currentTimeMillis()
        var fakeNowMs = baseNowMs
        ShieldForegroundService.nowEpochMsProvider = { fakeNowMs }

        val blockedRepo = InMemoryBlockedEventRepository()
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(protectionEnabled = true, activatedAtEpochSec = 100L),
        )
        val telegramClient = FakeTelegramClient().apply {
            authStateFlow.value = AuthState.Ready(currentUser)
            connectionStateFlow.value = ConnectionState.CONNECTED
        }
        installTestContainer(
            settingsRepository = settingsRepo,
            blockedEventRepository = blockedRepo,
            telegramClient = telegramClient,
        )
        // Let DefaultAppContainer's initial startup prune run before seeding test rows.
        testScheduler.runCurrent()

        blockedRepo.insert(
            sampleBlockedEvent(
                senderUserId = 101L,
                createdAtEpochMs = baseNowMs - 31L * BlockedEventRepository.MILLIS_PER_DAY,
            ),
        )
        blockedRepo.insert(
            sampleBlockedEvent(
                senderUserId = 102L,
                createdAtEpochMs = baseNowMs - 1_000L,
            ),
        )

        buildServiceController()
            .create()
            .startCommand(0, 1)

        testScheduler.runCurrent()

        assertEquals(listOf(102L), blockedRepo.getAll().map { it.senderUserId })

        // 29.5 days old at baseNowMs -> still retained initially, expires after +24h.
        blockedRepo.insert(
            sampleBlockedEvent(
                senderUserId = 103L,
                createdAtEpochMs = baseNowMs - 29L * BlockedEventRepository.MILLIS_PER_DAY - 12L * 60L * 60L * 1000L,
            ),
        )
        assertEquals(setOf(102L, 103L), blockedRepo.getAll().map { it.senderUserId }.toSet())

        fakeNowMs += ShieldForegroundService.DEFAULT_PRUNE_INTERVAL_MS
        testScheduler.advanceTimeBy(ShieldForegroundService.DEFAULT_PRUNE_INTERVAL_MS)
        testScheduler.runCurrent()

        assertEquals(listOf(102L), blockedRepo.getAll().map { it.senderUserId })
    }

    @Test
    fun updatesOngoingNotificationStatusDynamicallyForConnectionAndEnforcementMode() = runBlocking {
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                activatedAtEpochSec = 100L,
            ),
        )
        val telegramClient = FakeTelegramClient().apply {
            authStateFlow.value = AuthState.Uninitialized
            connectionStateFlow.value = ConnectionState.WAITING_FOR_NETWORK
        }
        installTestContainer(
            settingsRepository = settingsRepo,
            telegramClient = telegramClient,
        )

        buildServiceController()
            .create()
            .startCommand(0, 1)

        testScheduler.runCurrent()

        val notificationManager = app.getSystemService(NotificationManager::class.java)!!
        val shadowNotificationManager = Shadows.shadowOf(notificationManager)

        fun currentNotificationText(): String? {
            val notification = shadowNotificationManager.getNotification(ShieldForegroundService.NOTIFICATION_ID)
            return notification?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        }

        assertEquals(ShieldForegroundService.STATUS_RECONNECTING, currentNotificationText())

        telegramClient.authStateFlow.value = AuthState.Ready(telegramClient.currentUser)
        telegramClient.connectionStateFlow.value = ConnectionState.CONNECTED
        testScheduler.runCurrent()

        assertEquals(ShieldForegroundService.STATUS_CONNECTED, currentNotificationText())

        settingsRepo.setEnforcementMode(EnforcementMode.SHADOW)
        testScheduler.runCurrent()

        assertEquals(ShieldForegroundService.STATUS_SHADOW, currentNotificationText())
    }

    @Test
    fun stopsCleanlyAndRemovesForegroundNotificationWhenProtectionDisabled() = runBlocking {
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(protectionEnabled = true, activatedAtEpochSec = 100L),
        )
        val telegramClient = FakeTelegramClient().apply {
            authStateFlow.value = AuthState.Ready(currentUser)
            connectionStateFlow.value = ConnectionState.CONNECTED
        }
        installTestContainer(
            settingsRepository = settingsRepo,
            telegramClient = telegramClient,
        )

        val service = buildServiceController()
            .create()
            .startCommand(0, 1)
            .get()

        testScheduler.runCurrent()

        val shadowService = Shadows.shadowOf(service)
        val notificationManager = app.getSystemService(NotificationManager::class.java)!!
        assertFalse(shadowService.isStoppedBySelf)
        assertFalse(shadowService.isForegroundStopped)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(ShieldForegroundService.NOTIFICATION_ID))

        settingsRepo.setProtectionEnabled(false)
        testScheduler.runCurrent()

        assertTrue(shadowService.isStoppedBySelf)
        assertTrue(shadowService.isForegroundStopped)
        assertNull(Shadows.shadowOf(notificationManager).getNotification(ShieldForegroundService.NOTIFICATION_ID))
    }

    @Test
    fun stopsCleanlyWhenAuthStateEntersLoggingOutOrClosed() {
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(protectionEnabled = true, activatedAtEpochSec = 100L),
        )
        val telegramClient = FakeTelegramClient().apply {
            authStateFlow.value = AuthState.Ready(currentUser)
            connectionStateFlow.value = ConnectionState.CONNECTED
        }
        installTestContainer(
            settingsRepository = settingsRepo,
            telegramClient = telegramClient,
        )

        val loggingOutServiceController = buildServiceController()
            .create()
            .startCommand(0, 1)
        val loggingOutService = loggingOutServiceController.get()
        testScheduler.runCurrent()

        assertFalse(Shadows.shadowOf(loggingOutService).isStoppedBySelf)
        telegramClient.authStateFlow.value = AuthState.LoggingOut
        testScheduler.runCurrent()
        assertTrue(Shadows.shadowOf(loggingOutService).isStoppedBySelf)
        assertTrue(Shadows.shadowOf(loggingOutService).isForegroundStopped)
        loggingOutServiceController.destroy()

        telegramClient.authStateFlow.value = AuthState.Ready(telegramClient.currentUser)
        val closedServiceController = buildServiceController()
            .create()
            .startCommand(0, 2)
        val closedService = closedServiceController.get()
        testScheduler.runCurrent()

        assertFalse(Shadows.shadowOf(closedService).isStoppedBySelf)
        telegramClient.authStateFlow.value = AuthState.Closed
        testScheduler.runCurrent()
        assertTrue(Shadows.shadowOf(closedService).isStoppedBySelf)
        assertTrue(Shadows.shadowOf(closedService).isForegroundStopped)
    }

    @Test
    fun defaultAppContainerAutoStartsAndStopsServiceControllerOnAuthAndSettingsTransitions() = runBlocking {
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(protectionEnabled = true, activatedAtEpochSec = 100L),
        )
        val telegramClient = FakeTelegramClient()
        val recordingController = RecordingShieldServiceController()

        installTestContainer(
            settingsRepository = settingsRepo,
            telegramClient = telegramClient,
            serviceController = recordingController,
        )

        testScheduler.runCurrent()
        assertEquals(0, recordingController.startCalls)
        assertEquals(0, recordingController.stopCalls)

        telegramClient.authStateFlow.value = AuthState.Ready(telegramClient.currentUser)
        testScheduler.runCurrent()
        assertEquals(1, recordingController.startCalls)
        assertEquals(0, recordingController.stopCalls)

        settingsRepo.setProtectionEnabled(false)
        testScheduler.runCurrent()
        assertEquals(1, recordingController.startCalls)
        assertEquals(1, recordingController.stopCalls)

        settingsRepo.setProtectionEnabled(true)
        testScheduler.runCurrent()
        assertEquals(2, recordingController.startCalls)
        assertEquals(1, recordingController.stopCalls)

        telegramClient.authStateFlow.value = AuthState.LoggingOut
        testScheduler.runCurrent()
        assertEquals(2, recordingController.startCalls)
        assertEquals(2, recordingController.stopCalls)

        telegramClient.authStateFlow.value = AuthState.Ready(telegramClient.currentUser)
        testScheduler.runCurrent()
        assertEquals(3, recordingController.startCalls)
        assertEquals(2, recordingController.stopCalls)

        telegramClient.authStateFlow.value = AuthState.Closed
        testScheduler.runCurrent()
        assertEquals(3, recordingController.startCalls)
        assertEquals(3, recordingController.stopCalls)
    }

    @Test
    fun androidShieldServiceControllerCatchesForegroundStartExceptionsSafely() {
        val fgNotAllowedController = AndroidShieldServiceController(
            appContext = app,
            serviceStarter = { _, _ -> throw ForegroundServiceStartNotAllowedException("bg blocked") },
        )
        assertFalse(fgNotAllowedController.startProtectionService())

        val securityExceptionController = AndroidShieldServiceController(
            appContext = app,
            serviceStarter = { _, _ -> throw SecurityException("permission denied") },
        )
        assertFalse(securityExceptionController.startProtectionService())

        var startedIntent: Intent? = null
        val successController = AndroidShieldServiceController(
            appContext = app,
            serviceStarter = { _, intent -> startedIntent = intent },
            serviceStopper = { _, _ -> throw IllegalStateException("stop error") },
        )
        assertTrue(successController.startProtectionService())
        assertEquals(ShieldForegroundService.ACTION_START, startedIntent?.action)
        successController.stopProtectionService()
    }

    @Test
    fun actionStopIntentStopsRunningServiceCleanlyAndHandlesColdStopWithoutStartingRuntime() {
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                activatedAtEpochSec = 100L,
            ),
        )
        val telegramClient = FakeTelegramClient().apply {
            authStateFlow.value = AuthState.Ready(currentUser)
            connectionStateFlow.value = ConnectionState.CONNECTED
            users[9002L] = UserProfile(
                id = 9002L,
                firstName = "Spammer2",
                isContact = false,
            )
        }
        installTestContainer(
            settingsRepository = settingsRepo,
            telegramClient = telegramClient,
        )

        val runningController = buildServiceController()
            .create()
            .startCommand(0, 1)
        val runningService = runningController.get()
        testScheduler.runCurrent()

        val shadowRunning = Shadows.shadowOf(runningService)
        val notificationManager = app.getSystemService(NotificationManager::class.java)!!
        assertFalse(shadowRunning.isStoppedBySelf)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(ShieldForegroundService.NOTIFICATION_ID))

        val stopIntent = ShieldForegroundService.createStopIntent(app)
        val stopResult = runningService.onStartCommand(stopIntent, 0, 2)
        assertEquals(Service.START_STICKY, stopResult)
        testScheduler.runCurrent()

        assertTrue(shadowRunning.isStoppedBySelf)
        assertTrue(shadowRunning.isForegroundStopped)
        assertNull(Shadows.shadowOf(notificationManager).getNotification(ShieldForegroundService.NOTIFICATION_ID))

        // Event emitted after ACTION_STOP should not be processed by stopped service.
        telegramClient.incomingEventsFlow.tryEmit(
            PrivateMessageEvent(
                chatId = 9002L,
                messageId = 20L,
                senderUserId = 9002L,
                messageEpochSec = 200L,
                isOutgoing = false,
                messageText = "Post-stop spam",
            ),
        )
        testScheduler.runCurrent()
        assertTrue(telegramClient.blockedUserIds.isEmpty())
        runningController.destroy()

        // Cold start directly with ACTION_STOP must still promote to foreground before stopping,
        // and must not initialize TDLib or start EventProcessor.
        val coldController = Robolectric.buildService(ShieldForegroundService::class.java, stopIntent)
            .also { createdServiceControllers.add(it) }
        val coldService = coldController.create().get()
        val coldResult = coldService.onStartCommand(stopIntent, 0, 1)
        assertEquals(Service.START_STICKY, coldResult)
        testScheduler.runCurrent()

        val shadowCold = Shadows.shadowOf(coldService)
        assertEquals(ShieldForegroundService.NOTIFICATION_ID, shadowCold.lastForegroundNotificationId)
        assertTrue(shadowCold.isStoppedBySelf)
        assertTrue(shadowCold.isForegroundStopped)
        assertEquals(1, telegramClient.operations.count { it == "initialize" })
    }

    @Test
    fun defaultAppContainerRetriesStartIfInitialStartProtectionServiceReturnsFalse() = runBlocking {
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(protectionEnabled = true, activatedAtEpochSec = 100L),
        )
        val telegramClient = FakeTelegramClient()
        val recordingController = RecordingShieldServiceController(startResult = false)

        installTestContainer(
            settingsRepository = settingsRepo,
            telegramClient = telegramClient,
            serviceController = recordingController,
        )

        telegramClient.authStateFlow.value = AuthState.Ready(telegramClient.currentUser)
        testScheduler.runCurrent()
        assertEquals(1, recordingController.startCalls)
        assertEquals(0, recordingController.stopCalls)

        // Since initial start returned false (wasAutoStarted stayed false), disabling should not call stop.
        settingsRepo.setProtectionEnabled(false)
        testScheduler.runCurrent()
        assertEquals(1, recordingController.startCalls)
        assertEquals(0, recordingController.stopCalls)

        // Re-enabling should retry starting the service and succeed when allowed.
        recordingController.startResult = true
        settingsRepo.setProtectionEnabled(true)
        testScheduler.runCurrent()
        assertEquals(2, recordingController.startCalls)
        assertEquals(0, recordingController.stopCalls)
    }

    private fun installTestContainer(
        settingsRepository: InMemorySettingsRepository = InMemorySettingsRepository(),
        allowlistRepository: InMemoryAllowlistRepository = InMemoryAllowlistRepository(),
        blockedEventRepository: InMemoryBlockedEventRepository = InMemoryBlockedEventRepository(),
        telegramClient: FakeTelegramClient = FakeTelegramClient(),
        serviceController: ShieldServiceController = RecordingShieldServiceController(),
    ): DefaultAppContainer {
        val container = DefaultAppContainer(
            context = app,
            mainDispatcher = testDispatcher,
            settingsRepository = settingsRepository,
            allowlistRepository = allowlistRepository,
            blockedEventRepository = blockedEventRepository,
            telegramClient = telegramClient,
            actionThrottler = ActionThrottler(jitterDelayMsProvider = { 0L }),
            serviceControllerOverride = serviceController,
        )
        createdContainers.add(container)
        app.container = container
        return container
    }

    private fun buildServiceController(): ServiceController<ShieldForegroundService> {
        return Robolectric.buildService(
            ShieldForegroundService::class.java,
            ShieldForegroundService.createStartIntent(app),
        ).also { createdServiceControllers.add(it) }
    }

    private fun sampleBlockedEvent(
        senderUserId: Long,
        createdAtEpochMs: Long,
    ): BlockedEvent {
        return BlockedEvent(
            eventType = EventType.STRANGER_DM,
            chatId = senderUserId,
            senderUserId = senderUserId,
            senderDisplayName = "User $senderUserId",
            messageSnippet = "spam",
            actionTaken = ActionTaken.BLOCKED_AND_DELETED,
            reason = "stranger_dm",
            createdAtEpochMs = createdAtEpochMs,
        )
    }

    private class RecordingShieldServiceController(
        var startResult: Boolean = true,
    ) : ShieldServiceController {
        var startCalls: Int = 0
        var stopCalls: Int = 0

        override fun startProtectionService(): Boolean {
            startCalls++
            return startResult
        }

        override fun stopProtectionService() {
            stopCalls++
        }
    }
}
