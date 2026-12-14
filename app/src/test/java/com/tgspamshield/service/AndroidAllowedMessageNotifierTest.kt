package com.tgspamshield.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.MainActivity
import com.tgspamshield.R
import com.tgspamshield.ShieldApplication
import com.tgspamshield.domain.notifier.AllowedMessageNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidAllowedMessageNotifierTest {

    private lateinit var app: ShieldApplication
    private lateinit var notificationManager: NotificationManager
    private lateinit var notifier: AndroidAllowedMessageNotifier

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        notificationManager = app.getSystemService(NotificationManager::class.java)!!
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Shadows.shadowOf(notificationManager).setNotificationsEnabled(true)
        notifier = AndroidAllowedMessageNotifier(app)
    }

    @Test
    fun shieldApplicationCreatesProtectionAndAllowedDmChannels() {
        val protectionChannel = notificationManager.getNotificationChannel(
            ShieldApplication.PROTECTION_CHANNEL_ID,
        )
        assertNotNull(protectionChannel)
        assertEquals(ShieldApplication.PROTECTION_CHANNEL_NAME, protectionChannel!!.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_MIN, protectionChannel.importance)

        val allowedDmChannel = notificationManager.getNotificationChannel(
            ShieldApplication.ALLOWED_DM_CHANNEL_ID,
        )
        assertNotNull(allowedDmChannel)
        assertEquals(ShieldApplication.ALLOWED_DM_CHANNEL_NAME, allowedDmChannel!!.name.toString())
        assertEquals(NotificationManager.IMPORTANCE_HIGH, allowedDmChannel.importance)
        assertTrue(allowedDmChannel.canShowBadge())
    }

    @Test
    fun notifyAllowedMessagePostsHighPriorityMessageNotificationWithNonCollidingId() {
        val message = sampleNotification(
            chatId = 1001L,
            senderUserId = 424242L,
            senderDisplayName = "Alice",
            messageSnippet = "Hey, are we still on for lunch?",
            timestampEpochSec = 1_735_000_123L,
        )

        notifier.notifyAllowedMessage(message)

        val expectedId = AndroidAllowedMessageNotifier.notificationIdForChat(message.chatId)
        assertTrue(expectedId >= AndroidAllowedMessageNotifier.NOTIFICATION_ID_BASE)
        assertNotEquals(ShieldForegroundService.NOTIFICATION_ID, expectedId)

        val posted = Shadows.shadowOf(notificationManager).getNotification(expectedId)
        assertNotNull(posted)
        assertEquals(ShieldApplication.ALLOWED_DM_CHANNEL_ID, posted!!.channelId)
        assertEquals(
            "Alice",
            posted.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        assertEquals(
            "Hey, are we still on for lunch?",
            posted.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        )
        assertEquals(
            "Hey, are we still on for lunch?",
            posted.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
        )
        assertEquals(NotificationCompat.CATEGORY_MESSAGE, posted.category)
        assertEquals(AndroidAllowedMessageNotifier.TELEGRAM_SHIELD_BLUE, posted.color)
        assertEquals(0xFF2AABEE.toInt(), posted.color)
        assertEquals(R.drawable.ic_shield_notification, posted.smallIcon?.resId)
        assertNotNull(posted.getLargeIcon())
        assertTrue((posted.flags and Notification.FLAG_AUTO_CANCEL) != 0)
        assertEquals(1_735_000_123L * 1000L, posted.`when`)
        assertNull(
            Shadows.shadowOf(notificationManager).getNotification(ShieldForegroundService.NOTIFICATION_ID),
        )
    }

    @Test
    fun notifyAllowedMessageRecreatesChannelIfMissing() {
        notificationManager.deleteNotificationChannel(ShieldApplication.ALLOWED_DM_CHANNEL_ID)
        assertNull(notificationManager.getNotificationChannel(ShieldApplication.ALLOWED_DM_CHANNEL_ID))

        val message = sampleNotification(chatId = 555L, senderUserId = 555L)
        notifier.notifyAllowedMessage(message)

        val recreated = notificationManager.getNotificationChannel(ShieldApplication.ALLOWED_DM_CHANNEL_ID)
        assertNotNull(recreated)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, recreated!!.importance)
        assertNotNull(
            Shadows.shadowOf(notificationManager).getNotification(
                AndroidAllowedMessageNotifier.notificationIdForChat(message.chatId),
            ),
        )
    }

    @Test
    fun contentIntentDeepLinksToTelegramWhenResolvedAndFallsBackToMainActivityOtherwise() {
        val message = sampleNotification(chatId = 888L, senderUserId = 987654L)
        val notificationId = AndroidAllowedMessageNotifier.notificationIdForChat(message.chatId)

        // Case 1: No Telegram activity resolves tg://openmessage -> fallback to MainActivity.
        notifier.notifyAllowedMessage(message)
        val fallbackNotification = Shadows.shadowOf(notificationManager).getNotification(notificationId)
        assertNotNull(fallbackNotification)
        val fallbackIntent = Shadows.shadowOf(fallbackNotification!!.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, fallbackIntent.component?.className)
        assertTrue((fallbackIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((fallbackIntent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0)

        // Case 2: An activity resolves tg://openmessage?user_id=... -> deep-link directly to Telegram.
        val tgComponent = ComponentName("org.telegram.messenger", "org.telegram.ui.LaunchActivity")
        val shadowPackageManager = Shadows.shadowOf(app.packageManager)
        shadowPackageManager.addActivityIfNotPresent(tgComponent)
        shadowPackageManager.addIntentFilterForActivity(
            tgComponent,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("tg")
                addDataAuthority("openmessage", null)
            },
        )

        notifier.notifyAllowedMessage(message)
        val deepLinkNotification = Shadows.shadowOf(notificationManager).getNotification(notificationId)
        assertNotNull(deepLinkNotification)
        val deepLinkIntent = Shadows.shadowOf(deepLinkNotification!!.contentIntent).savedIntent
        assertEquals(Intent.ACTION_VIEW, deepLinkIntent.action)
        assertEquals(Uri.parse("tg://openmessage?user_id=987654"), deepLinkIntent.data)
        assertTrue((deepLinkIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun notifyAllowedMessageDoesNotPostOrThrowWhenPostNotificationsDeniedOnApi33Plus() {
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val message = sampleNotification(chatId = 777L, senderUserId = 777L)

        notifier.notifyAllowedMessage(message)

        val expectedId = AndroidAllowedMessageNotifier.notificationIdForChat(message.chatId)
        assertNull(Shadows.shadowOf(notificationManager).getNotification(expectedId))
    }

    @Test
    fun notifyAllowedMessageDoesNotPostWhenNotificationsDisabledInSystemSettings() {
        Shadows.shadowOf(notificationManager).setNotificationsEnabled(false)
        val message = sampleNotification(chatId = 778L, senderUserId = 778L)

        notifier.notifyAllowedMessage(message)

        val expectedId = AndroidAllowedMessageNotifier.notificationIdForChat(message.chatId)
        assertNull(Shadows.shadowOf(notificationManager).getNotification(expectedId))
    }

    @Test
    fun notificationIdForChatIsDeterministicAndNeverCollidesWithForegroundServiceId() {
        val sampleChatIds = listOf(
            0L,
            1L,
            1001L,
            -1L,
            -1001234567890L,
            Long.MAX_VALUE,
            Long.MIN_VALUE,
        )
        for (chatId in sampleChatIds) {
            val id = AndroidAllowedMessageNotifier.notificationIdForChat(chatId)
            assertEquals(id, AndroidAllowedMessageNotifier.notificationIdForChat(chatId))
            assertTrue(id >= AndroidAllowedMessageNotifier.NOTIFICATION_ID_BASE)
            assertNotEquals(ShieldForegroundService.NOTIFICATION_ID, id)
        }
    }

    private fun sampleNotification(
        chatId: Long,
        senderUserId: Long,
        senderDisplayName: String = "Contact",
        messageSnippet: String = "Hello there",
        timestampEpochSec: Long = 1_700_000_000L,
    ): AllowedMessageNotification {
        return AllowedMessageNotification(
            chatId = chatId,
            senderUserId = senderUserId,
            senderDisplayName = senderDisplayName,
            senderUsername = "contact_user",
            messageSnippet = messageSnippet,
            allowReason = "contact",
            timestampEpochSec = timestampEpochSec,
        )
    }
}
