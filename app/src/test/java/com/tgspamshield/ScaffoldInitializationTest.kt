package com.tgspamshield

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.data.local.BlockedEventEntity
import com.tgspamshield.data.local.SettingsStore
import com.tgspamshield.data.local.ShieldDatabase
import com.tgspamshield.data.repository.RoomAllowlistRepository
import com.tgspamshield.data.repository.RoomBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.TdLibClientImpl
import com.tgspamshield.data.telegram.TdRawClientFactory
import com.tgspamshield.di.DefaultAppContainer
import com.tgspamshield.domain.repository.BlockedEventRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ScaffoldInitializationTest {

    @Test
    fun buildConfigDefaultsAreSafeForUnitTests() {
        assertTrue(BuildConfig.TELEGRAM_API_ID >= 0)
        assertTrue(BuildConfig.TELEGRAM_API_HASH.isNotBlank())
        if (BuildConfig.TELEGRAM_API_ID == 0) {
            assertEquals("debug_dummy_hash", BuildConfig.TELEGRAM_API_HASH)
        } else {
            assertTrue(BuildConfig.TELEGRAM_API_HASH.isNotBlank())
        }
    }

    @Test
    fun defaultAppContainerInitializesAndCancelsScope() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val container = DefaultAppContainer(
            context = ApplicationProvider.getApplicationContext(),
            mainDispatcher = dispatcher,
        )

        var completed = false
        val job = container.applicationScope.launch {
            completed = true
        }

        testScheduler.advanceUntilIdle()
        assertTrue(job.isCompleted)
        assertTrue(completed)

        container.close()
        assertFalse(container.applicationScope.isActive)
    }

    @Test
    fun defaultAppContainerWiresPersistenceImplementationsAndPrunesExpiredOnStartup() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = ShieldDatabase.createInMemory(context)
        val nowMs = System.currentTimeMillis()
        val expiredEpochMs = nowMs - (BlockedEventRepository.DEFAULT_RETENTION_DAYS + 2L) * BlockedEventRepository.MILLIS_PER_DAY

        try {
            val dao = db.blockedEventDao()
            dao.insert(
                BlockedEventEntity(
                    eventType = "STRANGER_DM",
                    chatId = 1001L,
                    senderUserId = 1001L,
                    senderDisplayName = "Expired One",
                    messageSnippet = "old spam",
                    actionTaken = "BLOCKED_AND_DELETED",
                    reason = "stranger_dm",
                    createdAtEpochMs = expiredEpochMs,
                ),
            )
            for (i in 1..505) {
                dao.insert(
                    BlockedEventEntity(
                        eventType = "STRANGER_DM",
                        chatId = 2000L + i,
                        senderUserId = 2000L + i,
                        senderDisplayName = "Recent $i",
                        messageSnippet = "recent $i",
                        actionTaken = "BLOCKED_AND_DELETED",
                        reason = "stranger_dm",
                        createdAtEpochMs = nowMs - 10_000L + i,
                    ),
                )
            }
            assertEquals(506, dao.getAll().size)

            val container = DefaultAppContainer(
                context = context,
                mainDispatcher = Dispatchers.Default,
                database = db,
            )
            try {
                assertTrue(container.settingsRepository is SettingsStore)
                assertTrue(container.allowlistRepository is RoomAllowlistRepository)
                assertTrue(container.blockedEventRepository is RoomBlockedEventRepository)
                assertTrue(container.telegramClient is TdLibClientImpl)
                assertTrue(container.database === db)

                withTimeout(5_000L) {
                    container.blockedEventRepository.observeTotalCount().first { it == 500 }
                }

                val remaining = container.blockedEventRepository.getAll()
                assertEquals(500, remaining.size)
                assertFalse(remaining.any { it.senderUserId == 1001L })
                assertEquals(2505L, remaining.first().senderUserId)
                assertEquals(2006L, remaining.last().senderUserId)
            } finally {
                container.close()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun shieldApplicationInitializesContainerAndProtectionChannel() {
        val app = ApplicationProvider.getApplicationContext<ShieldApplication>()
        assertNotNull(app.container)
        assertTrue(app.container.applicationScope.isActive)

        val notificationManager = app.getSystemService(NotificationManager::class.java)
        assertNotNull(notificationManager)

        val channel = notificationManager!!.getNotificationChannel(
            ShieldApplication.PROTECTION_CHANNEL_ID,
        )
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_MIN, channel!!.importance)
    }

    @Test
    fun tdLibClientInitializeHandlesUnsatisfiedLinkErrorCleanly() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = TdLibClientImpl(
            appContext = context,
            settingsRepository = InMemorySettingsRepository(),
            externalScope = this,
            rawClientFactory = TdRawClientFactory { _, _ ->
                throw UnsatisfiedLinkError("libtdjni.so not found in JVM test")
            },
        )

        client.initialize()

        val state = client.authState.value
        assertTrue(state is AuthState.Error)
        assertTrue((state as AuthState.Error).message.contains("TDLib native library unavailable"))
    }
}
