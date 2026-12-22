package com.tgspamshield.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.MainActivity
import com.tgspamshield.R
import com.tgspamshield.ShieldApplication
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.notifier.AllowedMessageNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import android.graphics.Bitmap
import android.graphics.Color
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBitmapFactory
import java.io.File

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
        assertEquals(0xFF38BDF8.toInt(), posted.color)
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
    fun contentIntentRoutesDirectlyToMainActivityWithTelegramChatExtras() {
        val message = sampleNotification(
            chatId = 888L,
            senderUserId = 987654L,
            senderDisplayName = "Bob",
        )
        val notificationId = AndroidAllowedMessageNotifier.notificationIdForChat(message.chatId)

        notifier.notifyAllowedMessage(message)

        val notification = Shadows.shadowOf(notificationManager).getNotification(notificationId)
        assertNotNull(notification)
        val contentIntent = Shadows.shadowOf(notification!!.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, contentIntent.component?.className)
        assertTrue((contentIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((contentIntent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0)
        assertEquals(
            888L,
            contentIntent.getLongExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_CHAT_ID, -1L),
        )
        assertEquals(
            "Bob",
            contentIntent.getStringExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_TITLE),
        )
        assertEquals(
            987654L,
            contentIntent.getLongExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_PEER_ID, -1L),
        )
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

    @Test
    fun cancelChatNotificationCancelsDeterministicNotificationForChatAndPreservesOthers() {
        val msg1 = sampleNotification(chatId = 1001L, senderUserId = 1001L, senderDisplayName = "Alice")
        val msg2 = sampleNotification(chatId = 1002L, senderUserId = 1002L, senderDisplayName = "Bob")
        notifier.notifyAllowedMessage(msg1)
        notifier.notifyAllowedMessage(msg2)

        val id1 = AndroidAllowedMessageNotifier.notificationIdForChat(1001L)
        val id2 = AndroidAllowedMessageNotifier.notificationIdForChat(1002L)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id1))
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id2))

        notifier.cancelChatNotification(1001L)

        assertNull(Shadows.shadowOf(notificationManager).getNotification(id1))
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id2))
    }

    @Test
    fun activeChatIdSuppressesNotificationForOpenChatUntilCleared() {
        val msg1 = sampleNotification(chatId = 3001L, senderUserId = 3001L, senderDisplayName = "Alice")
        val msg2 = sampleNotification(chatId = 3002L, senderUserId = 3002L, senderDisplayName = "Bob")
        val id1 = AndroidAllowedMessageNotifier.notificationIdForChat(3001L)
        val id2 = AndroidAllowedMessageNotifier.notificationIdForChat(3002L)

        notifier.activeChatId = 3001L
        notifier.notifyAllowedMessage(msg1)
        notifier.notifyAllowedMessage(msg2)

        assertNull(Shadows.shadowOf(notificationManager).getNotification(id1))
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id2))

        notifier.activeChatId = null
        notifier.notifyAllowedMessage(msg1)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(id1))
    }

    @Test
    fun groupNotificationFormatsTitleBodyAndDeepLinksDirectlyToGroupChat() {
        val groupNotification = AllowedMessageNotification(
            chatId = -100555666L,
            senderUserId = 777L,
            senderDisplayName = "Alice",
            senderUsername = "alice",
            messageSnippet = "Deploy looks good!",
            allowReason = "group_message",
            timestampEpochSec = 1_735_000_200L,
            chatTitle = "Engineering Team",
            isGroup = true,
            isSupergroup = true,
        )

        notifier.notifyAllowedMessage(groupNotification)

        val expectedId = AndroidAllowedMessageNotifier.notificationIdForChat(-100555666L)
        val posted = Shadows.shadowOf(notificationManager).getNotification(expectedId)
        assertNotNull(posted)
        assertEquals(
            "Engineering Team",
            posted!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        assertEquals(
            "Alice: Deploy looks good!",
            posted.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        )
        assertEquals(
            "Alice: Deploy looks good!",
            posted.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
        )

        val contentIntent = Shadows.shadowOf(posted.contentIntent).savedIntent
        assertEquals(
            -100555666L,
            contentIntent.getLongExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_CHAT_ID, 0L),
        )
        assertEquals(
            "Engineering Team",
            contentIntent.getStringExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_TITLE),
        )
        assertEquals(
            TelegramChatKind.SUPERGROUP.name,
            contentIntent.getStringExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_KIND),
        )
    }

    @Test
    fun groupNotificationWithBlankSenderNameFallsBackToMessageSnippetWithoutColon() {
        val groupNotification = AllowedMessageNotification(
            chatId = -100777888L,
            senderUserId = 0L,
            senderDisplayName = "   ",
            senderUsername = null,
            messageSnippet = "Anonymous announcement",
            allowReason = "group_message",
            timestampEpochSec = 1_735_000_300L,
            chatTitle = "Community",
            isGroup = true,
            isSupergroup = false,
        )

        notifier.notifyAllowedMessage(groupNotification)

        val expectedId = AndroidAllowedMessageNotifier.notificationIdForChat(-100777888L)
        val posted = Shadows.shadowOf(notificationManager).getNotification(expectedId)
        assertNotNull(posted)
        assertEquals(
            "Community",
            posted!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        assertEquals(
            "Anonymous announcement",
            posted.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        )
        val contentIntent = Shadows.shadowOf(posted.contentIntent).savedIntent
        assertEquals(
            TelegramChatKind.BASIC_GROUP.name,
            contentIntent.getStringExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_KIND),
        )
    }

    @Test
    fun notifyAllowedMessageAttachesBigPictureStyleAndLargeIconWhenMediaThumbnailIsValidImage() {
        val thumbFile = File.createTempFile("notif_thumb_", ".png")
        thumbFile.deleteOnExit()
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.CYAN)
        try {
            thumbFile.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
        } finally {
            bitmap.recycle()
        }

        val message = sampleNotification(
            chatId = 9001L,
            senderUserId = 9001L,
            senderDisplayName = "Alice",
            messageSnippet = "📷 Photo · Beach",
            mediaThumbnailPath = thumbFile.absolutePath,
        )

        try {
            notifier.notifyAllowedMessage(message)

            val expectedId = AndroidAllowedMessageNotifier.notificationIdForChat(9001L)
            val posted = Shadows.shadowOf(notificationManager).getNotification(expectedId)
            assertNotNull(posted)
            assertEquals(
                Notification.BigPictureStyle::class.java.name,
                posted!!.extras.getString(Notification.EXTRA_TEMPLATE),
            )
            assertNotNull(posted.getLargeIcon())
            @Suppress("DEPRECATION")
            val bigPicture = posted.extras.getParcelable<Bitmap>(Notification.EXTRA_PICTURE)
            assertNotNull(bigPicture)
            assertEquals(32, bigPicture!!.width)
            assertEquals(32, bigPicture.height)
            assertEquals(
                "📷 Photo · Beach",
                posted.extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString(),
            )
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun notifyAllowedMessageFallsBackToBigTextStyleWhenMediaThumbnailPathIsMissingOrInvalid() {
        val badFile = File.createTempFile("bad_thumb_", ".bin")
        badFile.deleteOnExit()
        badFile.writeText("not a valid bitmap")

        ShadowBitmapFactory.setAllowInvalidImageData(false)
        try {
            val message = sampleNotification(
                chatId = 9002L,
                senderUserId = 9002L,
                senderDisplayName = "Bob",
                messageSnippet = "🎬 GIF",
                mediaThumbnailPath = badFile.absolutePath,
            )

            notifier.notifyAllowedMessage(message)

            val expectedId = AndroidAllowedMessageNotifier.notificationIdForChat(9002L)
            val posted = Shadows.shadowOf(notificationManager).getNotification(expectedId)
            assertNotNull(posted)
            assertEquals(
                Notification.BigTextStyle::class.java.name,
                posted!!.extras.getString(Notification.EXTRA_TEMPLATE),
            )
            assertEquals(
                "🎬 GIF",
                posted.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            )
            assertNotNull(posted.getLargeIcon())

            val missingMessage = sampleNotification(
                chatId = 9003L,
                senderUserId = 9003L,
                senderDisplayName = "Cara",
                messageSnippet = "📷 Photo",
                mediaThumbnailPath = "${badFile.parent}/does_not_exist_${System.nanoTime()}.jpg",
            )
            notifier.notifyAllowedMessage(missingMessage)
            val missingPosted = Shadows.shadowOf(notificationManager).getNotification(
                AndroidAllowedMessageNotifier.notificationIdForChat(9003L),
            )
            assertNotNull(missingPosted)
            assertEquals(
                Notification.BigTextStyle::class.java.name,
                missingPosted!!.extras.getString(Notification.EXTRA_TEMPLATE),
            )
        } finally {
            ShadowBitmapFactory.setAllowInvalidImageData(true)
            badFile.delete()
        }
    }

    private fun sampleNotification(
        chatId: Long,
        senderUserId: Long,
        senderDisplayName: String = "Contact",
        messageSnippet: String = "Hello there",
        timestampEpochSec: Long = 1_700_000_000L,
        mediaThumbnailPath: String? = null,
    ): AllowedMessageNotification {
        return AllowedMessageNotification(
            chatId = chatId,
            senderUserId = senderUserId,
            senderDisplayName = senderDisplayName,
            senderUsername = "contact_user",
            messageSnippet = messageSnippet,
            allowReason = "contact",
            timestampEpochSec = timestampEpochSec,
            mediaThumbnailPath = mediaThumbnailPath,
        )
    }
}
