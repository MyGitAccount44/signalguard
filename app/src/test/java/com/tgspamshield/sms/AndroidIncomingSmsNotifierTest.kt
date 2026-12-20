package com.tgspamshield.sms

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.ShieldApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidIncomingSmsNotifierTest {

    private lateinit var app: ShieldApplication
    private lateinit var notificationManager: NotificationManager
    private lateinit var notifier: AndroidIncomingSmsNotifier

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        notificationManager = app.getSystemService(NotificationManager::class.java)!!
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Shadows.shadowOf(notificationManager).setNotificationsEnabled(true)
        notifier = AndroidIncomingSmsNotifier(app)
    }

    @Test
    fun cancelThreadNotificationCancelsDeterministicThreadNotificationAndPreservesOthers() {
        notifier.notifyIncomingSms(
            threadId = 10L,
            address = "+15550101",
            displayName = "Alex",
            body = "First",
            timestampEpochMs = 1_735_000_000_000L,
        )
        notifier.notifyIncomingSms(
            threadId = 20L,
            address = "+15550102",
            displayName = "Sam",
            body = "Second",
            timestampEpochMs = 1_735_000_001_000L,
        )

        val id1 = AndroidIncomingSmsNotifier.notificationIdForThread(10L)
        val id2 = AndroidIncomingSmsNotifier.notificationIdForThread(20L)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id1))
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id2))

        notifier.cancelThreadNotification(10L)

        assertNull(Shadows.shadowOf(notificationManager).getNotification(id1))
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id2))
    }

    @Test
    fun activeThreadIdSuppressesNotificationForOpenThreadUntilCleared() {
        val id1 = AndroidIncomingSmsNotifier.notificationIdForThread(55L)
        val id2 = AndroidIncomingSmsNotifier.notificationIdForThread(56L)

        notifier.activeThreadId = 55L
        notifier.notifyIncomingSms(
            threadId = 55L,
            address = "+15550155",
            displayName = "Alex",
            body = "While open",
            timestampEpochMs = 1_735_000_000_000L,
        )
        notifier.notifyIncomingSms(
            threadId = 56L,
            address = "+15550156",
            displayName = "Sam",
            body = "Other thread",
            timestampEpochMs = 1_735_000_001_000L,
        )

        assertNull(Shadows.shadowOf(notificationManager).getNotification(id1))
        val posted2 = Shadows.shadowOf(notificationManager).getNotification(id2)
        assertNotNull(posted2)
        assertEquals("Sam", posted2!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())

        notifier.activeThreadId = null
        notifier.notifyIncomingSms(
            threadId = 55L,
            address = "+15550155",
            displayName = "Alex",
            body = "After closing",
            timestampEpochMs = 1_735_000_002_000L,
        )
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id1))
    }
}
