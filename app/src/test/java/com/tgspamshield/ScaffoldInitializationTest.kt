package com.tgspamshield

import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.di.DefaultAppContainer
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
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
        assertEquals(0, BuildConfig.TELEGRAM_API_ID)
        assertEquals("debug_dummy_hash", BuildConfig.TELEGRAM_API_HASH)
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
}
