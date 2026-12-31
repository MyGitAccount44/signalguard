package com.tgspamshield.ui.telegram

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatActionType
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramLinkPreview
import com.tgspamshield.domain.messaging.TelegramMediaInfo
import com.tgspamshield.domain.messaging.TelegramMediaKind
import com.tgspamshield.domain.messaging.TelegramUserPresence
import com.tgspamshield.domain.messaging.TelegramMessageReactor
import com.tgspamshield.domain.messaging.TelegramPinnedMessage
import com.tgspamshield.domain.messaging.TelegramReactionCount
import com.tgspamshield.domain.messaging.TelegramReactionSender
import com.tgspamshield.domain.messaging.TelegramReactionUpdate
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
import com.tgspamshield.domain.messaging.TelegramReplyPreview
import com.tgspamshield.domain.messaging.TelegramScheduledMessage
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.model.AppColorTheme
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.TelegramInlineResult
import com.tgspamshield.domain.model.TelegramMentionSuggestion
import com.tgspamshield.domain.model.ThemeMode
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import com.tgspamshield.domain.notifier.AllowedMessageNotification
import com.tgspamshield.domain.notifier.AllowedMessageNotifier
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.common.TelegramLinkPreviewCard
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class TelegramChatScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        LocalBitmapCache.clear()
        clearFileProviderCache()
    }

    @After
    fun tearDown() {
        LocalBitmapCache.clear()
        clearFileProviderCache()
    }

    private fun clearFileProviderCache() {
        val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
        field.isAccessible = true
        val cache = field.get(null) as? MutableMap<*, *>
        synchronized(cache ?: return) {
            cache.clear()
        }
    }

    private fun createTempPngFile(): File {
        val file = File.createTempFile("tg_test_", ".png")
        file.deleteOnExit()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    @Test
    fun rendersIncomingOutgoingAndMediaPlaceholderMessagesChronologically() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[701L] = mutableListOf(
                TelegramChatMessage(
                    id = 3L,
                    chatId = 701L,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Got it, thanks!",
                    timestampEpochMs = 1_735_000_300_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 1L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Hello from Telegram",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Photo]",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Alice TG").assertIsDisplayed()
        composeRule.onAllNodesWithText("Direct Message").assertCountEquals(0)
        composeRule.onNodeWithTag("tg_message_1").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_message_2").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_message_3").assertIsDisplayed()
        composeRule.onNodeWithText("Hello from Telegram").assertIsDisplayed()
        composeRule.onNodeWithText("[Photo]").assertIsDisplayed()
        composeRule.onNodeWithText("Got it, thanks!").assertIsDisplayed()

        val firstTop = composeRule.onNodeWithTag("tg_message_1").fetchSemanticsNode().boundsInRoot.top
        val secondTop = composeRule.onNodeWithTag("tg_message_2").fetchSemanticsNode().boundsInRoot.top
        val thirdTop = composeRule.onNodeWithTag("tg_message_3").fetchSemanticsNode().boundsInRoot.top
        assertTrue(firstTop < secondTop)
        assertTrue(secondTop < thirdTop)

        assertEquals(listOf(701L to listOf(1L, 2L)), fakeClient.markedReadCalls)
    }

    @Test
    fun typingMessageAndClickingSendSendsViaFakeClientAndDisplaysMessage() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[701L] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Are you free?",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("btn_voice_record").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("btn_tg_send").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("input_tg_message").performTextInput("Yes, on my way!")
        composeRule.onNodeWithTag("btn_tg_send").assertIsEnabled().performClick()

        assertEquals(listOf(701L to "Yes, on my way!"), fakeClient.sentMessages)
        composeRule.onNodeWithText("Yes, on my way!").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_voice_record").assertIsDisplayed()
    }

    @Test
    fun channelDisplaysReadOnlyFooterAndHidesComposer() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[-100401L] = mutableListOf(
                TelegramChatMessage(
                    id = 10L,
                    chatId = -100401L,
                    senderName = "Announcements",
                    senderUserId = null,
                    text = "Release v0.3.0 is live",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = -100401L,
            title = "Announcements",
            kind = TelegramChatKind.CHANNEL,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Announcements").assertIsDisplayed()
        composeRule.onNodeWithText("Channel").assertIsDisplayed()
        composeRule.onNodeWithText("Release v0.3.0 is live").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_channel_readonly_footer").assertIsDisplayed()
        composeRule.onNodeWithText("Read-only channel — open in Telegram to interact").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("input_tg_message").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("btn_tg_send").fetchSemanticsNodes().size)
    }

    @Test
    fun groupChatShowsSenderNameForIncomingBubbles() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[-100200L] = mutableListOf(
                TelegramChatMessage(
                    id = 5L,
                    chatId = -100200L,
                    senderName = "Bob Builder",
                    senderUserId = 8002L,
                    text = "Pushed the fix",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = -100200L,
            title = "Core Team",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Core Team").assertIsDisplayed()
        composeRule.onNodeWithText("Group").assertIsDisplayed()
        composeRule.onNodeWithText("Bob Builder").assertIsDisplayed()
        composeRule.onNodeWithText("Pushed the fix").assertIsDisplayed()
        composeRule.onNodeWithTag("input_tg_message").assertIsDisplayed()
    }

    @Test
    fun inlinePhotoDownloadsRendersAndOpensDismissesLightbox() {
        val tempFile = createTempPngFile()
        try {
            val fileId = 555
            val messageId = 11L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[fileId] = tempFile.absolutePath
                messagesByChat[701L] = mutableListOf(
                    TelegramChatMessage(
                        id = messageId,
                        chatId = 701L,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Photo]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.PHOTO,
                            fileId = fileId,
                            localPath = null,
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("media_photo_$messageId")
                    .fetchSemanticsNodes().isNotEmpty()
            }

            assertTrue(fakeClient.downloadedFileIds.contains(fileId))
            composeRule.onNodeWithTag("media_photo_$messageId")
                .assertIsDisplayed()
                .performClick()

            composeRule.onNodeWithTag("btn_close_lightbox").assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("lightbox_image")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("lightbox_image").assertIsDisplayed()

            composeRule.onNodeWithTag("btn_close_lightbox").performClick()
            assertEquals(0, composeRule.onAllNodesWithTag("btn_close_lightbox").fetchSemanticsNodes().size)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun richMediaCardsRenderVoiceNoteDurationAndDocumentFileName() {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[701L] = mutableListOf(
                TelegramChatMessage(
                    id = 21L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Voice note]",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.VOICE_NOTE,
                        fileId = 201,
                        durationSec = 12,
                    ),
                ),
                TelegramChatMessage(
                    id = 22L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Document]",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.DOCUMENT,
                        fileId = 202,
                        fileName = "report.pdf",
                    ),
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("media_card_21", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("btn_voice_play_21", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("slider_voice_21", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("text_voice_duration_21", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("0:00 / 0:12", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("media_card_22", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("report.pdf", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("PDF", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("document_download_icon_22", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun replyingToMessageShowsComposerBannerSendsReplyAndRendersReplyPreview() {
        val chatId = 701L
        val targetId = 1L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = targetId,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Can we ship today?",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Can we ship today?").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag("btn_reply_message").assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("reply_composer_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Replying to Alice TG").assertIsDisplayed()

        val replyText = "Yes, ready to ship!"
        composeRule.onNodeWithTag("input_tg_message").performTextInput(replyText)
        composeRule.onNodeWithTag("btn_tg_send").assertIsEnabled().performClick()

        assertTrue(fakeClient.sentReplies.contains(Triple(chatId, replyText, targetId)))
        assertEquals(0, composeRule.onAllNodesWithTag("reply_composer_banner").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("reply_preview_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(replyText).assertIsDisplayed()
    }

    @Test
    fun quickEmojiReactionTogglesOnAndOff() {
        val chatId = 701L
        val msgId = 1L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Great progress!",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Great progress!").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag("quick_react_👍").assertIsDisplayed().performClick()

        assertTrue(
            fakeClient.toggledReactions.contains(
                FakeTelegramClient.ToggledReactionRecord(
                    chatId = chatId,
                    messageId = msgId,
                    emoji = "👍",
                    currentlyChosen = false,
                ),
            ),
        )
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reaction_pill_${msgId}_👍")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reaction_pill_${msgId}_👍").assertIsDisplayed().performClick()

        assertTrue(
            fakeClient.toggledReactions.contains(
                FakeTelegramClient.ToggledReactionRecord(
                    chatId = chatId,
                    messageId = msgId,
                    emoji = "👍",
                    currentlyChosen = true,
                ),
            ),
        )
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reaction_pill_${msgId}_👍")
                .fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun sendingStagedPhotoWithCaptionDispatchesPhotoAndClearsBanner() {
        val tempFile = createTempPngFile()
        try {
            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Send the screenshot",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("btn_voice_record").assertIsDisplayed()
            composeRule.runOnUiThread {
                viewModel.attachPhoto(tempFile.absolutePath)
            }

            composeRule.onNodeWithTag("pending_photo_banner").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_tg_send").assertIsEnabled()

            val caption = "Latest build screenshot"
            composeRule.onNodeWithTag("input_tg_message").performTextInput(caption)
            composeRule.onNodeWithTag("btn_tg_send").performClick()

            assertTrue(
                fakeClient.sentPhotos.contains(
                    FakeTelegramClient.SentPhotoRecord(
                        chatId = chatId,
                        localFilePath = tempFile.absolutePath,
                        caption = caption,
                        replyToMessageId = null,
                    ),
                ),
            )
            assertEquals(0, composeRule.onAllNodesWithTag("pending_photo_banner").fetchSemanticsNodes().size)
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("media_photo_2")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("media_photo_2").assertIsDisplayed()
            composeRule.onNodeWithText(caption).assertIsDisplayed()
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun rendersTwoDateDividersWhenMessagesSpanTwoCalendarDays() {
        val dayTwoMs = 1_735_000_000_000L
        val dayOneMs = dayTwoMs - 2 * 86_400_000L

        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[701L] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Day one hello",
                    timestampEpochMs = dayOneMs,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = 701L,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Day one reply",
                    timestampEpochMs = dayOneMs + 120_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 3L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Day two follow up",
                    timestampEpochMs = dayTwoMs,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onAllNodesWithTag("chat_date_divider").assertCountEquals(2)
    }

    @Test
    fun groupChatRendersSenderAvatarAndDownloadsMissingSenderAvatarFile() {
        val avatarFile = createTempPngFile()
        try {
            val avatarFileId = 888
            val chatId = -100200L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[avatarFileId] = avatarFile.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Bob Builder",
                        senderUserId = 8002L,
                        senderAvatarFileId = avatarFileId,
                        text = "First group message",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                    ),
                    TelegramChatMessage(
                        id = 2L,
                        chatId = chatId,
                        senderName = "Bob Builder",
                        senderUserId = 8002L,
                        senderAvatarFileId = avatarFileId,
                        text = "Grouped follow-up",
                        timestampEpochMs = 1_735_000_120_000L,
                        isOutgoing = false,
                    ),
                    TelegramChatMessage(
                        id = 3L,
                        chatId = chatId,
                        senderName = "Carol Ops",
                        senderUserId = 8003L,
                        text = "Different sender",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = false,
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Core Team",
                kind = TelegramChatKind.BASIC_GROUP,
                peerUserId = null,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            assertEquals(0, composeRule.onAllNodesWithTag("sender_avatar_1").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("sender_avatar_2").assertIsDisplayed()
            composeRule.onNodeWithTag("sender_avatar_3").assertIsDisplayed()
            composeRule.onAllNodesWithText("Bob Builder", useUnmergedTree = true).assertCountEquals(1)

            val bubble1Bounds = composeRule
                .onNodeWithTag("tg_bubble_1", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            val bubble2Bounds = composeRule
                .onNodeWithTag("tg_bubble_2", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            val avatar2Bounds = composeRule
                .onNodeWithTag("sender_avatar_2", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot

            assertEquals(bubble1Bounds.left, bubble2Bounds.left, 2f)
            assertEquals(bubble2Bounds.bottom, avatar2Bounds.bottom, 2f)

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.downloadedPaths[avatarFileId] == avatarFile.absolutePath
            }
            assertTrue(fakeClient.downloadedFileIds.contains(avatarFileId))
        } finally {
            avatarFile.delete()
        }
    }

    @Test
    fun singleTapOpensActionMenuAndEditSendsUpdatedText() {
        val chatId = 701L
        val msgId = 1L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Original draft",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                    canBeEdited = true,
                    canBeDeletedForAll = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Original draft").performClick()
        composeRule.mainClock.advanceTimeBy(400L)

        composeRule.onNodeWithTag("message_action_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_react_❤").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_reply_message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_copy_message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_forward_message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_edit_message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_select_message").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_delete_message").assertIsDisplayed()

        composeRule.onNodeWithText("Reply").assertIsDisplayed()
        composeRule.onNodeWithText("Copy").assertIsDisplayed()
        composeRule.onNodeWithText("Forward").assertIsDisplayed()
        composeRule.onNodeWithText("Edit").assertIsDisplayed()
        composeRule.onNodeWithText("Select").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_edit_message").performClick()

        composeRule.onNodeWithTag("edit_composer_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Editing message").assertIsDisplayed()

        val updatedText = "Edited message text"
        composeRule.onNodeWithTag("input_tg_message").performTextReplacement(updatedText)
        composeRule.onNodeWithTag("btn_tg_send").assertIsEnabled().performClick()

        assertTrue(
            fakeClient.editedMessages.contains(
                FakeTelegramClient.EditedMessageRecord(
                    chatId = chatId,
                    messageId = msgId,
                    newText = updatedText,
                ),
            ),
        )
        assertEquals(0, composeRule.onAllNodesWithTag("edit_composer_banner").fetchSemanticsNodes().size)
        composeRule.onNodeWithText(updatedText).assertIsDisplayed()
        composeRule.onNodeWithText("edited ", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun doubleTapAppliesConfiguredDefaultReactionEmoji() {
        val chatId = 701L
        val msgId = 1L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Double tap this message",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val settingsRepository = InMemorySettingsRepository(
            ShieldSettings(defaultReactionEmoji = "🔥"),
        )
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Double tap this message").performTouchInput { doubleClick() }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeClient.toggledReactions.any {
                it.chatId == chatId && it.messageId == msgId && it.emoji == "🔥" && !it.currentlyChosen
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reaction_pill_${msgId}_🔥")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reaction_pill_${msgId}_🔥").assertIsDisplayed()
    }

    @Test
    fun longPressMultiSelectDeletesMessageForEveryoneWithRevokeTrue() {
        val chatId = 701L
        val msgId = 1L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Remove this message",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                    canBeDeletedForAll = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Remove this message").performTouchInput { longClick() }

        composeRule.onNodeWithTag("tg_chat_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_tg_multiselect_forward").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_tg_multiselect_delete").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_tg_multiselect_delete").performClick()

        composeRule.onNodeWithTag("tg_delete_message_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_delete_for_me").assertIsDisplayed()
        composeRule.onNodeWithText("Delete for me").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_delete_for_everyone").assertIsDisplayed()
        composeRule.onNodeWithText("Delete for everyone").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_delete_for_everyone").performClick()

        assertTrue(
            fakeClient.deletedMessages.contains(
                FakeTelegramClient.DeletedMessagesRecord(
                    chatId = chatId,
                    messageIds = listOf(msgId),
                    revoke = true,
                ),
            ),
        )
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("tg_message_$msgId").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun linkPreviewCardRendersMetadataAndVideoPlayIconWhenIsVideoTrue() {
        val thumbFile = createTempPngFile()
        try {
            val preview = TelegramLinkPreview(
                url = "https://example.com/watch?v=1",
                siteName = "ExampleVideo",
                title = "SignalGuard Demo",
                description = "Walkthrough of rich chat actions",
                isVideo = true,
            )
            var openedUrl: String? = null

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramLinkPreviewCard(
                        preview = preview,
                        thumbnailPath = thumbFile.absolutePath,
                        onOpenUrl = { openedUrl = it },
                    )
                }
            }

            composeRule.onNodeWithTag("telegram_link_preview_card").assertIsDisplayed()
            composeRule.onNodeWithText("ExampleVideo").assertIsDisplayed()
            composeRule.onNodeWithText("SignalGuard Demo").assertIsDisplayed()
            composeRule.onNodeWithText("Walkthrough of rich chat actions").assertIsDisplayed()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("link_preview_video_play_icon", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("link_preview_video_play_icon", useUnmergedTree = true)
                .assertIsDisplayed()

            composeRule.onNodeWithTag("telegram_link_preview_card").performClick()
            assertEquals("https://example.com/watch?v=1", openedUrl)
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun openingActionMenuLoadsDynamicAvailableReactionsIntoUiStateAndDialog() {
        val chatId = 701L
        val msgId = 1L
        val fakeClient = FakeTelegramClient().apply {
            availableReactionsByMessage[chatId to msgId] = listOf("👍", "🎉", "😱")
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Check reactions",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Check reactions").performClick()
        composeRule.mainClock.advanceTimeBy(400L)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.availableReactions == listOf("👍", "🎉", "😱")
        }
        composeRule.onNodeWithTag("quick_react_👍").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_react_🎉").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_react_😱").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("quick_react_❤").fetchSemanticsNodes().size)
    }

    @Test
    fun doubleTapWithHeartVariationSelectorMatchesServerHeartAndTogglesOff() {
        val chatId = 701L
        val msgId = 1L
        val fakeClient = FakeTelegramClient().apply {
            availableReactionsByMessage[chatId to msgId] = listOf("❤", "👍")
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Heart reaction message",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val settingsRepository = InMemorySettingsRepository(
            ShieldSettings(defaultReactionEmoji = "❤️"),
        )
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Heart reaction message").performTouchInput { doubleClick() }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeClient.toggledReactions.any {
                it.chatId == chatId && it.messageId == msgId && it.emoji == "❤" && !it.currentlyChosen
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reaction_pill_${msgId}_❤")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Heart reaction message").performTouchInput { doubleClick() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeClient.toggledReactions.any {
                it.chatId == chatId && it.messageId == msgId && it.emoji == "❤" && it.currentlyChosen
            }
        }
    }

    @Test
    fun doubleTapFallsBackToFirstAvailableReactionWhenDefaultUnavailable() {
        val chatId = 701L
        val msgId = 1L
        val fakeClient = FakeTelegramClient().apply {
            availableReactionsByMessage[chatId to msgId] = listOf("👍", "🎉")
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Restricted reactions",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val settingsRepository = InMemorySettingsRepository(
            ShieldSettings(defaultReactionEmoji = "🔥"),
        )
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Restricted reactions").performTouchInput { doubleClick() }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeClient.toggledReactions.any {
                it.chatId == chatId && it.messageId == msgId && it.emoji == "👍" && !it.currentlyChosen
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reaction_pill_${msgId}_👍")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun doubleTapRetriesNextAvailableOnErrorAndShowsFriendlyStatusWhenNoFallbackSucceeds() {
        val chatId = 701L
        val msgId = 1L
        val msg = TelegramChatMessage(
            id = msgId,
            chatId = chatId,
            senderName = "Alice TG",
            senderUserId = 9001L,
            text = "Error fallback test",
            timestampEpochMs = 1_735_000_100_000L,
            isOutgoing = false,
        )
        val fakeClient = FakeTelegramClient().apply {
            availableReactionsByMessage[chatId to msgId] = listOf("❤", "👍")
            failNextToggleReaction = IllegalStateException("400 REACTION_INVALID")
            messagesByChat[chatId] = mutableListOf(msg)
        }
        val settingsRepository = InMemorySettingsRepository(
            ShieldSettings(defaultReactionEmoji = "❤️"),
        )
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            settingsRepository = settingsRepository,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.runOnIdle {
            viewModel.applyDefaultReaction(msg)
        }

        // First attempt ("❤") failed, retried with fallback ("👍") and succeeded
        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeClient.toggledReactions.any { it.emoji == "👍" && !it.currentlyChosen }
        }
        assertEquals(null, viewModel.uiState.value.errorMessage)

        // When only one reaction is available and it fails, sets friendly statusMessage and shows snackbar without errorMessage crash
        val msg2 = msg.copy(id = 2L, text = "No fallback message")
        fakeClient.messagesByChat[chatId]?.add(msg2)
        fakeClient.availableReactionsByMessage[chatId to 2L] = listOf("👍")
        fakeClient.failNextToggleReaction = IllegalStateException("400 REACTION_INVALID")
        composeRule.runOnIdle {
            viewModel.applyDefaultReaction(msg2)
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Couldn't add reaction to this message.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(null, viewModel.uiState.value.errorMessage)
    }

    @Test
    fun backHandlerDismissesActionMenuMultiSelectEditReplyAndForwardDialogBeforeNavigatingBack() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 702L,
                    title = "Bob TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9002L,
                ),
            )
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Hello Telegram",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                    canBeEdited = true,
                    canBeDeletedForAll = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        var backDispatcher: OnBackPressedDispatcher? = null
        var backCalls = 0
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TgSpamShieldTheme {
                BackHandler(enabled = true) {
                    backCalls += 1
                }
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = { backCalls += 1 },
                )
            }
        }

        // 1. Action menu dismissed on Back
        composeRule.onNodeWithText("Hello Telegram").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag("message_action_dialog").assertIsDisplayed()

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("message_action_dialog").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)

        // 2. Multi-select + Forward dialog: Back closes dialog first, then clears selection
        composeRule.onNodeWithText("Hello Telegram").performTouchInput { longClick() }
        composeRule.onNodeWithTag("tg_chat_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_tg_multiselect_forward").performClick()
        composeRule.onNodeWithTag("forward_chat_picker_dialog").assertIsDisplayed()

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("forward_chat_picker_dialog").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("tg_chat_multiselect_bar").assertIsDisplayed()
        assertEquals(0, backCalls)

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_multiselect_bar").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)

        // 3. Edit mode dismissed on Back
        composeRule.onNodeWithText("Hello Telegram").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag("btn_edit_message").performClick()
        composeRule.onNodeWithTag("edit_composer_banner").assertIsDisplayed()

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("edit_composer_banner").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)

        // 4. Reply mode dismissed on Back
        composeRule.onNodeWithText("Hello Telegram").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag("btn_reply_message").performClick()
        composeRule.onNodeWithTag("reply_composer_banner").assertIsDisplayed()

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("reply_composer_banner").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)

        // 5. No active overlay or mode: normal back navigation fires
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, backCalls)
    }

    @Test
    fun backHandlerDismissesPhotoLightboxAndDeleteDialogBeforeMultiSelect() {
        val tempFile = createTempPngFile()
        try {
            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Test User",
                        senderUserId = 1001L,
                        text = "Delete or preview me",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = true,
                        canBeDeletedForAll = true,
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            var backDispatcher: OnBackPressedDispatcher? = null
            var backCalls = 0
            composeRule.setContent {
                backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                TgSpamShieldTheme {
                    BackHandler(enabled = true) {
                        backCalls += 1
                    }
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = { backCalls += 1 },
                    )
                }
            }

            // Lightbox dismissed on Back without navigating back
            composeRule.runOnUiThread {
                viewModel.openLightbox(tempFile.absolutePath)
            }
            composeRule.onNodeWithTag("btn_close_lightbox").assertIsDisplayed()

            composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithTag("btn_close_lightbox").fetchSemanticsNodes().size)
            assertEquals(0, backCalls)

            // Delete dialog from multi-select dismissed first, then multi-select cleared
            composeRule.onNodeWithText("Delete or preview me").performTouchInput { longClick() }
            composeRule.onNodeWithTag("btn_tg_multiselect_delete").performClick()
            composeRule.onNodeWithTag("tg_delete_message_dialog").assertIsDisplayed()

            composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithTag("tg_delete_message_dialog").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("tg_chat_multiselect_bar").assertIsDisplayed()
            assertEquals(0, backCalls)

            composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_multiselect_bar").fetchSemanticsNodes().size)
            assertEquals(0, backCalls)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun typingAtShowsQuickBotChipsAndMentionRowsAndTappingMentionInsertsUsername() {
        val chatId = -100200L
        val fakeClient = FakeTelegramClient().apply {
            mentionSuggestionsByChat[chatId] = listOf(
                TelegramMentionSuggestion(
                    userId = 9001L,
                    username = "alice_tg",
                    displayName = "Alice TG",
                ),
                TelegramMentionSuggestion(
                    userId = 9002L,
                    username = "bob_dev",
                    displayName = "Bob Developer",
                ),
            )
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Hey team!",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Core Team",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("input_tg_message").performTextInput("Hello @")

        composeRule.onNodeWithTag("mention_suggestion_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_bot_chip_gif").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_bot_chip_pic").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_bot_chip_vid").assertIsDisplayed()

        composeRule.runOnIdle {
            ShadowLooper.idleMainLooper(250, TimeUnit.MILLISECONDS)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("mention_row_alice_tg")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mention_row_alice_tg").assertIsDisplayed()
        composeRule.onNodeWithTag("mention_row_bob_dev").assertIsDisplayed()

        composeRule.onNodeWithTag("mention_row_alice_tg").performClick()

        assertEquals("Hello @alice_tg ", viewModel.uiState.value.draft)
        assertEquals(0, composeRule.onAllNodesWithTag("mention_suggestion_panel").fetchSemanticsNodes().size)
    }

    @Test
    fun typingInlineBotQueryDisplaysResultsAndTappingResultSendsAndClearsComposer() {
        val thumbFile = createTempPngFile()
        try {
            val chatId = 701L
            val thumbFileId = 777
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[thumbFileId] = thumbFile.absolutePath
                inlineResultsByBot["gif"] = listOf(
                    TelegramInlineResult(
                        queryId = 4201L,
                        id = "cat_gif_1",
                        type = "animation",
                        title = "Happy Cat",
                        description = "",
                        thumbnailFileId = thumbFileId,
                    ),
                    TelegramInlineResult(
                        queryId = 4201L,
                        id = "cat_gif_2",
                        type = "animation",
                        title = "Sleepy Cat",
                        description = "",
                    ),
                )
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Send a cat gif",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("input_tg_message").performTextInput("@gif cat")

            composeRule.onNodeWithTag("inline_bot_results_panel").assertIsDisplayed()
            composeRule.onNodeWithText("@gif").assertIsDisplayed()

            composeRule.runOnIdle {
                ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("inline_result_cat_gif_1")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(fakeClient.inlineBotQueries.contains(Triple(chatId, "gif", "cat")))
            composeRule.onNodeWithTag("inline_result_cat_gif_1").assertIsDisplayed()
            composeRule.onNodeWithTag("inline_result_cat_gif_2").assertIsDisplayed()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.downloadedPaths[thumbFileId] == thumbFile.absolutePath
            }

            composeRule.onNodeWithTag("inline_result_cat_gif_1").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                fakeClient.sentInlineResults.isNotEmpty()
            }
            assertEquals(
                listOf(
                    FakeTelegramClient.SentInlineResultRecord(
                        chatId = chatId,
                        queryId = 4201L,
                        resultId = "cat_gif_1",
                        replyToMessageId = 0L,
                    ),
                ),
                fakeClient.sentInlineResults,
            )
            assertEquals("", viewModel.uiState.value.draft)
            assertEquals(null, viewModel.uiState.value.activeInlineBotUsername)
            assertEquals(0, composeRule.onAllNodesWithTag("inline_bot_results_panel").fetchSemanticsNodes().size)
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun tappingQuickBotChipSetsInlineQueryAndDisplaysArticleResults() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            inlineResultsByBot["pic"] = listOf(
                TelegramInlineResult(
                    queryId = 900L,
                    id = "article_1",
                    type = "article",
                    title = "Sunset Photo",
                    description = "Golden hour over the bay",
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("input_tg_message").performTextInput("@p")
        composeRule.onNodeWithTag("quick_bot_chip_pic").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("quick_bot_chip_gif").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("quick_bot_chip_pic").performClick()

        assertEquals("@pic ", viewModel.uiState.value.draft)
        assertEquals("pic", viewModel.uiState.value.activeInlineBotUsername)

        composeRule.runOnIdle {
            ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("inline_result_article_1")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Sunset Photo").assertIsDisplayed()
        composeRule.onNodeWithText("Golden hour over the bay").assertIsDisplayed()
    }

    @Test
    fun telegramChatViewModelCancelsNotificationSetsActiveChatIdAndClearsOnCleared() {
        val fakeClient = FakeTelegramClient()
        val recordingNotifier = object : AllowedMessageNotifier {
            override var activeChatId: Long? = null
            val cancelledChatIds = mutableListOf<Long>()

            override fun notifyAllowedMessage(notification: AllowedMessageNotification) = Unit

            override fun cancelChatNotification(chatId: Long) {
                cancelledChatIds.add(chatId)
            }
        }
        val viewModelStore = ViewModelStore()
        val factory = TelegramChatViewModel.factory(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            allowedMessageNotifier = recordingNotifier,
        )

        ViewModelProvider(viewModelStore, factory)[TelegramChatViewModel::class.java]
        composeRule.waitForIdle()

        assertEquals(701L, recordingNotifier.activeChatId)
        assertTrue(701L in recordingNotifier.cancelledChatIds)

        viewModelStore.clear()
        assertNull(recordingNotifier.activeChatId)
    }

    @Test
    fun reactionPickerStartsCollapsedWithTop5AndExpandsToBoundedGridKeepingDeleteVisible() {
        val chatId = 701L
        val msgId = 1L
        val reactions = listOf(
            "👍", "❤", "🔥", "🎉", "😁",
            "😱", "👏", "🤯", "😢", "🙏",
            "🤩", "💯", "🚀", "👀", "⚡",
        )
        val fakeClient = FakeTelegramClient().apply {
            availableReactionsByMessage[chatId to msgId] = reactions
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Check expandable reactions",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                    canBeEdited = true,
                    canBeDeletedForAll = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Check expandable reactions").performClick()
        composeRule.mainClock.advanceTimeBy(400L)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.availableReactions == reactions
        }

        // (a) Collapsed state: top 5 shown, remaining hidden, "More reactions" and "Delete" visible
        reactions.take(5).forEach { emoji ->
            composeRule.onNodeWithTag("quick_react_$emoji").assertIsDisplayed()
        }
        reactions.drop(5).forEach { emoji ->
            assertEquals(0, composeRule.onAllNodesWithTag("quick_react_$emoji").fetchSemanticsNodes().size)
        }
        composeRule.onNodeWithContentDescription("More reactions").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Less reactions").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("btn_delete_message").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()

        // (b) Expanded state: tapping "More reactions" reveals remaining reactions + "Less reactions" + keeps "Delete" visible
        composeRule.onNodeWithContentDescription("More reactions").performClick()

        composeRule.onNodeWithContentDescription("Less reactions").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithContentDescription("More reactions").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("expanded_reactions_grid").assertIsDisplayed()
        reactions.forEach { emoji ->
            composeRule.onNodeWithTag("quick_react_$emoji").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("btn_delete_message").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
        composeRule.onNodeWithText("Reply").assertIsDisplayed()

        // Tapping "Less reactions" collapses back to top 5
        composeRule.onNodeWithContentDescription("Less reactions").performClick()
        composeRule.onNodeWithContentDescription("More reactions").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Less reactions").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("quick_react_😱").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
    }

    @Test
    fun reactionPickerResetsExpandedStateOnDismissAndMessageSwitch() {
        val chatId = 701L
        val reactions = listOf("👍", "❤", "🔥", "🎉", "😁", "😱", "👏", "🤯", "😢", "🙏")
        val fakeClient = FakeTelegramClient().apply {
            availableReactionsByMessage[chatId to 1L] = reactions
            availableReactionsByMessage[chatId to 2L] = reactions
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "First message",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Second message",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        var backDispatcher: OnBackPressedDispatcher? = null
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        // Open on first message and expand reactions
        composeRule.onNodeWithText("First message").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.availableReactions == reactions
        }
        composeRule.onNodeWithContentDescription("More reactions").performClick()
        composeRule.onNodeWithContentDescription("Less reactions").assertIsDisplayed()

        // Dismiss via back press
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("message_action_dialog").fetchSemanticsNodes().size)

        // Open on second message: must start collapsed again
        composeRule.onNodeWithText("Second message").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag("message_action_dialog").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("More reactions").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Less reactions").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("quick_react_😱").fetchSemanticsNodes().size)

        // Expand and tap a secondary reaction from the grid
        composeRule.onNodeWithContentDescription("More reactions").performClick()
        composeRule.onNodeWithTag("quick_react_😱").assertIsDisplayed().performClick()
        assertTrue(
            fakeClient.toggledReactions.contains(
                FakeTelegramClient.ToggledReactionRecord(
                    chatId = chatId,
                    messageId = 2L,
                    emoji = "😱",
                    currentlyChosen = false,
                ),
            ),
        )
    }

    @Test
    fun reactionPickerWithManyReactionsKeepsActionMenuVisible() {
        val chatId = 701L
        val msgId = 1L
        val manyReactions = listOf(
            "👍", "❤", "🔥", "🎉", "😁", "😱", "👏",
            "🤯", "😢", "🙏", "🤩", "💯", "🚀", "👀",
            "⚡", "🥳", "😎", "🤔", "😴", "🤮", "💩",
            "🤡", "👻", "👽", "🤖", "🎃", "😺", "🙈",
            "🙉", "🙊", "💋", "💘", "💝", "💖", "💗",
            "💓", "💞", "💕", "💔", "❣", "💟", "✨",
        )
        val fakeClient = FakeTelegramClient().apply {
            availableReactionsByMessage[chatId to msgId] = manyReactions
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Lots of reactions",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                    canBeEdited = true,
                    canBeDeletedForAll = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Lots of reactions").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.availableReactions == manyReactions
        }

        composeRule.onNodeWithContentDescription("More reactions").performClick()

        composeRule.onNodeWithContentDescription("Less reactions").assertIsDisplayed()
        composeRule.onNodeWithTag("expanded_reactions_grid").assertIsDisplayed()
        composeRule.onNodeWithText("Reply").assertIsDisplayed()
        composeRule.onNodeWithText("Copy").assertIsDisplayed()
        composeRule.onNodeWithText("Forward").assertIsDisplayed()
        composeRule.onNodeWithText("Edit").assertIsDisplayed()
        composeRule.onNodeWithText("Select").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
    }

    @Test
    fun animationMessageAutoDownloadsThumbnailAndVideoRendersBadgeAndOpensGifLightbox() {
        val thumbFile = createTempPngFile()
        val mp4File = File.createTempFile("tg_gif_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            val animFileId = 601
            val thumbFileId = 602
            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[animFileId] = mp4File.absolutePath
                downloadableFiles[thumbFileId] = thumbFile.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Check this GIF",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.ANIMATION,
                            fileId = animFileId,
                            localPath = null,
                            width = 320,
                            height = 240,
                            thumbnailFileId = thumbFileId,
                            thumbnailLocalPath = null,
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                val media = viewModel.uiState.value.messages.firstOrNull()?.media
                media?.localPath == mp4File.absolutePath &&
                    media.thumbnailLocalPath == thumbFile.absolutePath
            }

            assertTrue(fakeClient.downloadedFileIds.contains(animFileId))
            assertTrue(fakeClient.downloadedFileIds.contains(thumbFileId))

            composeRule.onNodeWithTag("media_animation_1").assertIsDisplayed()
            composeRule.onNodeWithTag("media_animation_badge_1", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("Check this GIF").assertIsDisplayed()

            composeRule.onNodeWithTag("media_animation_1").performClick()

            composeRule.onNodeWithTag("btn_close_lightbox").assertIsDisplayed()
            composeRule.onNodeWithTag("lightbox_animation").assertIsDisplayed()

            composeRule.onNodeWithTag("btn_close_lightbox").performClick()
            assertEquals(0, composeRule.onAllNodesWithTag("lightbox_animation").fetchSemanticsNodes().size)
        } finally {
            thumbFile.delete()
            mp4File.delete()
        }
    }

    @Test
    fun inlineGifResultsAutoDownloadMpeg4StaticAndNullThumbFallbackAndRenderPreviews() {
        val staticThumb = createTempPngFile()
        val mpeg4Thumb = File.createTempFile("tg_inline_thumb_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        val mediaMp4A = File.createTempFile("tg_inline_media_a_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        val mediaMp4B = File.createTempFile("tg_inline_media_b_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[701] = mpeg4Thumb.absolutePath
                downloadableFiles[702] = staticThumb.absolutePath
                downloadableFiles[703] = mediaMp4A.absolutePath
                downloadableFiles[704] = mediaMp4B.absolutePath
                inlineResultsByBot["gif"] = listOf(
                    TelegramInlineResult(
                        queryId = 5100L,
                        id = "gif_mpeg4",
                        type = "animation",
                        title = "MP4 Thumb",
                        thumbnailFileId = 701,
                        thumbnailIsMpeg4 = true,
                        mediaFileId = 705,
                    ),
                    TelegramInlineResult(
                        queryId = 5100L,
                        id = "gif_static",
                        type = "animation",
                        title = "Static Thumb",
                        thumbnailFileId = 702,
                        thumbnailIsMpeg4 = false,
                        mediaFileId = 703,
                    ),
                    TelegramInlineResult(
                        queryId = 5100L,
                        id = "gif_no_thumb",
                        type = "animation",
                        title = "No Thumb",
                        thumbnailFileId = null,
                        thumbnailIsMpeg4 = false,
                        mediaFileId = 704,
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("input_tg_message").performTextInput("@gif dance")
            composeRule.runOnIdle {
                ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                val results = viewModel.uiState.value.inlineResults
                results.size == 3 &&
                    results[0].thumbnailLocalPath == mpeg4Thumb.absolutePath &&
                    results[1].thumbnailLocalPath == staticThumb.absolutePath &&
                    results[1].mediaLocalPath == mediaMp4A.absolutePath &&
                    results[2].mediaLocalPath == mediaMp4B.absolutePath
            }

            assertTrue(fakeClient.downloadedFileIds.contains(701))
            assertTrue(fakeClient.downloadedFileIds.contains(702))
            assertTrue(fakeClient.downloadedFileIds.contains(703))
            assertTrue(fakeClient.downloadedFileIds.contains(704))

            composeRule.onNodeWithTag("inline_gif_preview_gif_mpeg4", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("inline_gif_preview_gif_static", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("inline_gif_preview_gif_no_thumb", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            staticThumb.delete()
            mpeg4Thumb.delete()
            mediaMp4A.delete()
            mediaMp4B.delete()
        }
    }

    @Test
    fun outgoingMessagesShowSendingSentAndReadCheckmarksAndUpdateOnOutboxRead() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            lastReadOutboxMessageIds[chatId] = 2L
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Hey there",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Already read",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = true,
                    isPending = false,
                ),
                TelegramChatMessage(
                    id = 3L,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Sent not read yet",
                    timestampEpochMs = 1_735_000_300_000L,
                    isOutgoing = true,
                    isPending = false,
                ),
                TelegramChatMessage(
                    id = 4L,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Still sending",
                    timestampEpochMs = 1_735_000_400_000L,
                    isOutgoing = true,
                    isPending = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        assertEquals(2L, viewModel.uiState.value.lastReadOutboxMessageId)

        // Incoming message has no receipt indicator
        assertEquals(0, composeRule.onAllNodesWithTag("receipt_sent_1", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("receipt_read_1", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("receipt_sending_1", useUnmergedTree = true).fetchSemanticsNodes().size)

        // Message 2 <= 2 -> READ (double check)
        composeRule.onNodeWithTag("receipt_read_2", useUnmergedTree = true).assertIsDisplayed()
        // Message 3 > 2 -> SENT (single check)
        composeRule.onNodeWithTag("receipt_sent_3", useUnmergedTree = true).assertIsDisplayed()
        // Message 4 isPending -> SENDING (clock)
        composeRule.onNodeWithTag("receipt_sending_4", useUnmergedTree = true).assertIsDisplayed()

        // Recipient reads up to message 4 in real time -> message 3 becomes READ, pending 4 stays SENDING
        composeRule.runOnIdle {
            fakeClient.emitChatReadOutboxUpdate(chatId = chatId, lastReadOutboxMessageId = 4L)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.lastReadOutboxMessageId == 4L
        }

        composeRule.onNodeWithTag("receipt_read_3", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("receipt_sent_3", useUnmergedTree = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("receipt_sending_4", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun topBarSeedsAvatarFromCachedChatsAndRendersAvatarImmediately() {
        val avatarFile = createTempPngFile()
        try {
            val chatId = -100555L
            val fakeClient = FakeTelegramClient().apply {
                val summary = TelegramChatSummary(
                    chatId = chatId,
                    title = "Dev Team",
                    kind = TelegramChatKind.SUPERGROUP,
                    avatarFileId = 42,
                    avatarLocalPath = avatarFile.absolutePath,
                )
                chats.add(summary)
                cachedChatsFlow.value = listOf(summary)
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Dev Team",
                kind = TelegramChatKind.SUPERGROUP,
                peerUserId = null,
            )

            assertEquals(avatarFile.absolutePath, viewModel.uiState.value.chatAvatarLocalPath)
            assertEquals("Group", viewModel.uiState.value.chatSubtitle)

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("chat_topbar_avatar", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("Dev Team").assertIsDisplayed()
            composeRule.onNodeWithText("Group").assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("DT", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
        } finally {
            avatarFile.delete()
        }
    }

    @Test
    fun topBarDownloadsMissingAvatarWhenDownloadFileResolves() {
        val avatarFile = createTempPngFile()
        try {
            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                chats.add(
                    TelegramChatSummary(
                        chatId = chatId,
                        title = "Alice TG",
                        kind = TelegramChatKind.PRIVATE,
                        peerUserId = 9001L,
                        avatarFileId = 88,
                        avatarLocalPath = null,
                    ),
                )
                downloadableFiles[88] = avatarFile.absolutePath
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("chat_topbar_avatar", useUnmergedTree = true).assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.chatAvatarLocalPath == avatarFile.absolutePath
            }
            assertTrue(88 in fakeClient.downloadedFileIds)
            composeRule.onNodeWithTag("chat_topbar_avatar", useUnmergedTree = true).assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("AT", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
        } finally {
            avatarFile.delete()
        }
    }

    @Test
    fun topBarRendersInitialsFallbackWhenChatHasNoAvatar() {
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("chat_topbar_avatar", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("AT", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun incomingAndOutgoingBubblesRenderWithGradientsEnabled() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Incoming gradient hello",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Outgoing gradient reply",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme(
                colorTheme = AppColorTheme.NEON_VAPOR,
                gradientBubblesEnabled = true,
            ) {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("tg_message_1").assertIsDisplayed()
        composeRule.onNodeWithText("Incoming gradient hello").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_message_2").assertIsDisplayed()
        composeRule.onNodeWithText("Outgoing gradient reply").assertIsDisplayed()
    }

    @Test
    fun viewModelReactionInspectorInspectsFiltersDismissesAndHandlesErrors() {
        val chatId = -100300L
        val msgId = 77L
        val aliceReactor = TelegramMessageReactor(
            userId = 201L,
            displayName = "Alice TG",
            username = "alice_tg",
            emoji = "👍",
            reactedAtEpochSec = 100L,
        )
        val bobReactor = TelegramMessageReactor(
            userId = 202L,
            displayName = "Bob TG",
            username = null,
            emoji = "🔥",
            reactedAtEpochSec = 200L,
        )
        val fakeClient = FakeTelegramClient().apply {
            addedReactionsByMessage[chatId to msgId] = listOf(aliceReactor, bobReactor)
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Team Chat",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.runOnUiThread {
            viewModel.inspectMessageReactions(msgId, "👍")
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            !viewModel.uiState.value.isLoadingReactors &&
                viewModel.uiState.value.reactors == listOf(aliceReactor)
        }
        assertEquals(msgId, viewModel.uiState.value.inspectingReactionMessageId)
        assertEquals("👍", viewModel.uiState.value.inspectingReactionFilterEmoji)

        composeRule.runOnUiThread {
            viewModel.filterInspectedReactions(null)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            !viewModel.uiState.value.isLoadingReactors &&
                viewModel.uiState.value.reactors == listOf(bobReactor, aliceReactor)
        }
        assertNull(viewModel.uiState.value.inspectingReactionFilterEmoji)

        fakeClient.failNextGetMessageAddedReactions = IllegalStateException("Network error")
        composeRule.runOnUiThread {
            viewModel.filterInspectedReactions("🔥")
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            !viewModel.uiState.value.isLoadingReactors &&
                viewModel.uiState.value.inspectingReactionFilterEmoji == "🔥"
        }
        assertTrue(viewModel.uiState.value.reactors.isEmpty())

        composeRule.runOnUiThread {
            viewModel.dismissReactionInspector()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.inspectingReactionMessageId == null
        }
        assertNull(viewModel.uiState.value.inspectingReactionFilterEmoji)
        assertTrue(viewModel.uiState.value.reactors.isEmpty())
        assertEquals(false, viewModel.uiState.value.isLoadingReactors)
    }

    @Test
    fun longPressReactionPillOpensReactorInspectorAndFiltersByEmoji() {
        val chatId = -100400L
        val msgId = 10L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 201L,
                    text = "Launch day!",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    reactions = listOf(
                        TelegramReactionCount(emoji = "👍", count = 2, isChosen = true),
                        TelegramReactionCount(emoji = "🔥", count = 1, isChosen = false),
                    ),
                ),
            )
            addedReactionsByMessage[chatId to msgId] = listOf(
                TelegramMessageReactor(
                    userId = 201L,
                    displayName = "Alice TG",
                    username = "alice_tg",
                    emoji = "👍",
                    reactedAtEpochSec = 300L,
                ),
                TelegramMessageReactor(
                    userId = 202L,
                    displayName = "Bob NoUser",
                    username = null,
                    emoji = "👍",
                    reactedAtEpochSec = 200L,
                ),
                TelegramMessageReactor(
                    userId = 203L,
                    displayName = "Carol TG",
                    username = "carol_tg",
                    emoji = "🔥",
                    reactedAtEpochSec = 400L,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Launch Group",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("reaction_pill_${msgId}_👍")
            .assertIsDisplayed()
            .performTouchInput { longClick() }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reactor_row_201_👍")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reaction_inspector_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Reactions").assertIsDisplayed()
        composeRule.onNodeWithTag("reactor_row_201_👍").assertIsDisplayed()
        composeRule.onNodeWithTag("reactor_row_202_👍").assertIsDisplayed()
        composeRule.onNodeWithText("@alice_tg").assertIsDisplayed()
        composeRule.onAllNodesWithTag("reactor_row_203_🔥").assertCountEquals(0)

        composeRule.onNodeWithTag("reaction_filter_all").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reactor_row_203_🔥")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reactor_row_201_👍").assertIsDisplayed()
        composeRule.onNodeWithTag("reactor_row_203_🔥").assertIsDisplayed()

        composeRule.onNodeWithTag("reaction_filter_🔥").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reactor_row_201_👍")
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("reactor_row_203_🔥").assertIsDisplayed()
        composeRule.onNodeWithText("@carol_tg").assertIsDisplayed()
    }

    @Test
    fun messageActionMenuReactionsItemOpensInspectorAndBackHandlerDismisses() {
        val chatId = -100500L
        val msgWithReactions = 1L
        val msgWithoutReactions = 2L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgWithReactions,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 201L,
                    text = "Has reactions",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    reactions = listOf(TelegramReactionCount(emoji = "❤", count = 1)),
                ),
                TelegramChatMessage(
                    id = msgWithoutReactions,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 201L,
                    text = "No reactions yet",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                    reactions = emptyList(),
                ),
            )
            addedReactionsByMessage[chatId to msgWithReactions] = listOf(
                TelegramMessageReactor(
                    userId = 201L,
                    displayName = "Alice TG",
                    username = "alice_tg",
                    emoji = "❤",
                    reactedAtEpochSec = 500L,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Group Chat",
            kind = TelegramChatKind.BASIC_GROUP,
            peerUserId = null,
        )

        var backDispatcher: OnBackPressedDispatcher? = null
        var backCalls = 0
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TgSpamShieldTheme {
                BackHandler(enabled = true) {
                    backCalls += 1
                }
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = { backCalls += 1 },
                )
            }
        }

        // Message without reactions should not show "Reactions" action item
        composeRule.onNodeWithText("No reactions yet").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag("message_action_dialog").assertIsDisplayed()
        composeRule.onAllNodesWithTag("btn_inspect_reactions").assertCountEquals(0)

        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("message_action_dialog").fetchSemanticsNodes().size)

        // Message with reactions shows "Reactions" action item and opens inspector on tap
        composeRule.onNodeWithText("Has reactions")
            .performTouchInput { click(Offset(centerX, 20f)) }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag("btn_inspect_reactions").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reactor_row_201_❤")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("message_action_dialog").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("reaction_inspector_dialog").assertIsDisplayed()
        assertNull(viewModel.uiState.value.inspectingReactionFilterEmoji)

        // BackHandler dismisses reactor sheet without leaving chat
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("reaction_inspector_dialog").fetchSemanticsNodes().size)
        assertNull(viewModel.uiState.value.inspectingReactionMessageId)
        assertEquals(0, backCalls)
    }

    @Test
    fun stickerViewModelAutoDownloadsFileAndThumbnailAndUpdatesPathsReactively() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            downloadableFiles[811] = "/cache/sticker_811.webm"
            downloadableFiles[812] = "/cache/sticker_thumb_812.webp"
            downloadableFiles[813] = "/cache/sticker_tgs_thumb_813.webp"
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Media]",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.STICKER,
                        fileId = 811,
                        localPath = null,
                        thumbnailFileId = 812,
                        thumbnailLocalPath = null,
                        stickerFormat = TelegramStickerFormat.WEBM,
                        stickerEmoji = "🕺",
                    ),
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Media]",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.STICKER,
                        fileId = 813,
                        localPath = null,
                        thumbnailFileId = 813,
                        thumbnailLocalPath = null,
                        stickerFormat = TelegramStickerFormat.TGS,
                        stickerEmoji = "🚀",
                    ),
                ),
            )
        }

        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        val state = viewModel.uiState.value
        assertEquals("/cache/sticker_811.webm", state.downloadedPaths[811])
        assertEquals("/cache/sticker_thumb_812.webp", state.downloadedPaths[812])
        assertEquals("/cache/sticker_tgs_thumb_813.webp", state.downloadedPaths[813])
        assertTrue(811 in fakeClient.downloadedFileIds)
        assertTrue(812 in fakeClient.downloadedFileIds)
        assertTrue(813 in fakeClient.downloadedFileIds)

        val webmMedia = state.messages[0].media!!
        assertEquals("/cache/sticker_811.webm", webmMedia.localPath)
        assertEquals("/cache/sticker_thumb_812.webp", webmMedia.thumbnailLocalPath)

        val tgsMedia = state.messages[1].media!!
        assertEquals("/cache/sticker_tgs_thumb_813.webp", tgsMedia.localPath)
        assertEquals("/cache/sticker_tgs_thumb_813.webp", tgsMedia.thumbnailLocalPath)
    }

    @Test
    fun webpStickerDownloadsRendersInlineImageAndOpensLightbox() {
        val stickerFile = File.createTempFile("tg_sticker_", ".webp").apply {
            deleteOnExit()
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            try {
                outputStream().use { out ->
                    @Suppress("DEPRECATION")
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP, 100, out))
                }
            } finally {
                bitmap.recycle()
            }
        }
        try {
            val chatId = 701L
            val fileId = 910
            val messageId = 1L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[fileId] = stickerFile.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = messageId,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Media]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.STICKER,
                            fileId = fileId,
                            localPath = null,
                            width = 512,
                            height = 512,
                            stickerFormat = TelegramStickerFormat.WEBP,
                            stickerEmoji = "😎",
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("media_sticker_image_$messageId", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            assertTrue(fileId in fakeClient.downloadedFileIds)
            assertEquals(0, composeRule.onAllNodesWithTag("media_card_$messageId").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("media_sticker_$messageId").assertIsDisplayed()
            composeRule.onNodeWithTag("media_sticker_image_$messageId", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("media_sticker_$messageId").performClick()
            composeRule.onNodeWithTag("btn_close_lightbox").assertIsDisplayed()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("lightbox_image")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("lightbox_image").assertIsDisplayed()

            composeRule.onNodeWithTag("btn_close_lightbox").performClick()
            assertEquals(0, composeRule.onAllNodesWithTag("btn_close_lightbox").fetchSemanticsNodes().size)
        } finally {
            stickerFile.delete()
        }
    }

    @Test
    fun webmStickerRendersLoopingVideoAndOpensAnimationLightbox() {
        val thumbFile = createTempPngFile()
        val webmFile = File.createTempFile("tg_sticker_", ".webm").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0x1A, 0x45, (0xDF).toByte(), (0xA3).toByte()))
        }
        try {
            val chatId = 701L
            val fileId = 920
            val thumbFileId = 921
            val messageId = 1L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[fileId] = webmFile.absolutePath
                downloadableFiles[thumbFileId] = thumbFile.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = messageId,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Media]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.STICKER,
                            fileId = fileId,
                            localPath = null,
                            width = 512,
                            height = 512,
                            thumbnailFileId = thumbFileId,
                            thumbnailLocalPath = null,
                            stickerFormat = TelegramStickerFormat.WEBM,
                            stickerEmoji = "🕺",
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                val media = viewModel.uiState.value.messages.firstOrNull()?.media
                media?.localPath == webmFile.absolutePath &&
                    media.thumbnailLocalPath == thumbFile.absolutePath
            }

            assertTrue(fileId in fakeClient.downloadedFileIds)
            assertTrue(thumbFileId in fakeClient.downloadedFileIds)
            composeRule.onNodeWithTag("media_sticker_$messageId").assertIsDisplayed()
            composeRule.onNodeWithTag("media_sticker_video_$messageId", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("media_sticker_$messageId").performClick()
            composeRule.onNodeWithTag("btn_close_lightbox").assertIsDisplayed()
            composeRule.onNodeWithTag("lightbox_animation").assertIsDisplayed()

            composeRule.onNodeWithTag("btn_close_lightbox").performClick()
            assertEquals(0, composeRule.onAllNodesWithTag("lightbox_animation").fetchSemanticsNodes().size)
        } finally {
            thumbFile.delete()
            webmFile.delete()
        }
    }

    @Test
    fun tgsStickerDownloadsThumbnailRendersInlineAndOpensLightbox() {
        val thumbFile = createTempPngFile()
        try {
            val chatId = 701L
            val thumbFileId = 930
            val messageId = 1L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[thumbFileId] = thumbFile.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = messageId,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Media]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.STICKER,
                            fileId = thumbFileId,
                            localPath = null,
                            width = 512,
                            height = 512,
                            thumbnailFileId = thumbFileId,
                            thumbnailLocalPath = null,
                            stickerFormat = TelegramStickerFormat.TGS,
                            stickerEmoji = "🚀",
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("media_sticker_image_$messageId", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            assertTrue(thumbFileId in fakeClient.downloadedFileIds)
            composeRule.onNodeWithTag("media_sticker_$messageId").assertIsDisplayed()
            composeRule.onNodeWithTag("media_sticker_image_$messageId", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("media_sticker_$messageId").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("lightbox_image")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("lightbox_image").assertIsDisplayed()

            composeRule.onNodeWithTag("btn_close_lightbox").performClick()
            assertEquals(0, composeRule.onAllNodesWithTag("btn_close_lightbox").fetchSemanticsNodes().size)
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun downloadingOrUnavailableStickerShowsEmojiFallbackAndProgressIndicator() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Media]",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.STICKER,
                        fileId = 940,
                        localPath = null,
                        stickerFormat = TelegramStickerFormat.WEBP,
                        stickerEmoji = "🦊",
                    ),
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Media]",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.STICKER,
                        fileId = 941,
                        localPath = null,
                        stickerFormat = TelegramStickerFormat.TGS,
                        stickerEmoji = null,
                    ),
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("media_sticker_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("🦊").assertIsDisplayed()
        composeRule.onNodeWithTag("media_sticker_loading_1", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("media_card_1").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("media_sticker_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("🎭").assertIsDisplayed()
        composeRule.onNodeWithTag("media_sticker_loading_2", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("media_card_2").fetchSemanticsNodes().size)
    }

    @Test
    fun loadOlderMessagesPrependsOlderPagesAndSetsHasMoreFalseWhenExhausted() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            downloadableFiles[501] = "/cache/old_avatar.jpg"
            messagesByChat[chatId] = (1L..60L).map { id ->
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    senderAvatarFileId = if (id == 5L) 501 else null,
                    text = "Msg $id",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = id % 2L == 0L,
                )
            }.toMutableList()
        }

        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )
        ShadowLooper.idleMainLooper()

        assertEquals((11L..60L).toList(), viewModel.uiState.value.messages.map { it.id })
        assertTrue(viewModel.uiState.value.hasMoreOlderMessages)
        assertFalse(viewModel.uiState.value.isLoadingOlder)

        val gate = CompletableDeferred<Unit>()
        fakeClient.getOlderMessagesGate = gate
        viewModel.loadOlderMessages()

        assertTrue(viewModel.uiState.value.isLoadingOlder)
        // Guard against duplicate loadOlderMessages() while loading.
        viewModel.loadOlderMessages()

        fakeClient.getOlderMessagesGate = null
        gate.complete(Unit)
        ShadowLooper.idleMainLooper()

        assertFalse(viewModel.uiState.value.isLoadingOlder)
        assertEquals((1L..60L).toList(), viewModel.uiState.value.messages.map { it.id })
        assertTrue(viewModel.uiState.value.hasMoreOlderMessages)
        assertTrue(501 in fakeClient.downloadedFileIds)

        // Next page returns empty -> hasMoreOlderMessages becomes false.
        viewModel.loadOlderMessages()
        ShadowLooper.idleMainLooper()

        assertFalse(viewModel.uiState.value.isLoadingOlder)
        assertFalse(viewModel.uiState.value.hasMoreOlderMessages)
        assertEquals(60, viewModel.uiState.value.messages.size)

        val countAfterExhausted = fakeClient.callRecords.count { it.method == "getChatMessages" }
        viewModel.loadOlderMessages()
        ShadowLooper.idleMainLooper()
        assertEquals(countAfterExhausted, fakeClient.callRecords.count { it.method == "getChatMessages" })
    }

    @Test
    fun scrollingToTopPrependsOlderMessagesAndPreservesScrollPosition() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = (1L..60L).map { id ->
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "History message $id",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = false,
                )
            }.toMutableList()
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 50
        }
        composeRule.onNodeWithText("History message 60").assertIsDisplayed()
        assertEquals(11L, viewModel.uiState.value.messages.first().id)

        // In reverseLayout = true, index 49 is the oldest loaded message (History message 11).
        composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(49)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 60
        }
        composeRule.waitForIdle()

        assertEquals((1L..60L).toList(), viewModel.uiState.value.messages.map { it.id })
        composeRule.onNodeWithText("History message 11").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("History message 1").fetchSemanticsNodes().size)
    }

    @Test
    fun prependingOlderMessagesKeepsScrollPositionAndBoundsStableWithoutJumping() {
        val initialMessages = (11L..40L).map { id ->
            TelegramChatMessage(
                id = id,
                chatId = 701L,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Stable scroll msg $id",
                timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                isOutgoing = id % 2L == 0L,
            )
        }
        var uiState by mutableStateOf(
            TelegramChatUiState(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                messages = initialMessages,
                hasMoreOlderMessages = true,
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.waitForIdle()
        // Scroll mid-chat to message #25 (reversed index = 40 - 25 = 15)
        composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(15)
        composeRule.waitForIdle()
        val boundsBeforePrepend = composeRule.onNodeWithTag("tg_bubble_25").fetchSemanticsNode().boundsInRoot

        // Prepend 10 older messages (1..10) + toggle loading indicator
        val olderMessages = (1L..10L).map { id ->
            TelegramChatMessage(
                id = id,
                chatId = 701L,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Stable scroll msg $id",
                timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                isOutgoing = id % 2L == 0L,
            )
        }
        uiState = uiState.copy(
            messages = olderMessages + initialMessages,
            isLoadingOlder = true,
        )
        composeRule.waitForIdle()

        val boundsAfterPrepend = composeRule.onNodeWithTag("tg_bubble_25").fetchSemanticsNode().boundsInRoot
        assertEquals(boundsBeforePrepend.top, boundsAfterPrepend.top, 2f)
        assertEquals(boundsBeforePrepend.bottom, boundsAfterPrepend.bottom, 2f)
    }

    @Test
    fun reverseLayoutOrdersNewestAtBottomAndTriggersPaginationNearTop() {
        val chatId = 701L
        val messages = (1L..30L).map { id ->
            TelegramChatMessage(
                id = id,
                chatId = chatId,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Paged msg $id",
                timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                isOutgoing = false,
            )
        }
        var loadOlderCalls = 0
        val uiState = TelegramChatUiState(
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            messages = messages,
            hasMoreOlderMessages = true,
            isLoadingOlder = false,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                    onLoadOlderMessages = { loadOlderCalls++ },
                )
            }
        }

        composeRule.waitForIdle()
        // Opens directly at newest message (index 0 in reversed list) without premature pagination
        composeRule.onNodeWithTag("tg_bubble_30").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_bubble_29").assertIsDisplayed()
        assertEquals(0, loadOlderCalls)

        // Newest message (#30) is visually below older message (#29)
        val msg29Bounds = composeRule.onNodeWithTag("tg_bubble_29").fetchSemanticsNode().boundsInRoot
        val msg30Bounds = composeRule.onNodeWithTag("tg_bubble_30").fetchSemanticsNode().boundsInRoot
        assertTrue(msg30Bounds.top >= msg29Bounds.bottom)

        // Scrolling near the top (within last 6 items of reversed list, e.g. index 25) triggers pagination
        composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(25)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            loadOlderCalls > 0
        }
        assertTrue(loadOlderCalls >= 1)
    }

    @Test
    fun animatedEmojiWithStickerAssetDownloadsAndRendersFramelessWithoutMediaPlaceholder() {
        val thumbFile = createTempPngFile()
        try {
            val chatId = 701L
            val thumbFileId = 950
            val messageId = 1L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[thumbFileId] = thumbFile.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = messageId,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "👍",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = false,
                        isAnimatedEmoji = true,
                        isLargeEmoji = false,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.STICKER,
                            fileId = thumbFileId,
                            localPath = null,
                            width = 512,
                            height = 512,
                            thumbnailFileId = thumbFileId,
                            thumbnailLocalPath = null,
                            stickerFormat = TelegramStickerFormat.TGS,
                            stickerEmoji = "👍",
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("media_sticker_image_$messageId", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("frameless_bubble_$messageId").assertIsDisplayed()
            composeRule.onNodeWithTag("media_sticker_$messageId").assertIsDisplayed()
            composeRule.onNodeWithTag("media_sticker_image_$messageId", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithTag("media_card_$messageId").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithText("[Media]").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithText("👍").fetchSemanticsNodes().size)
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun animatedEmojiFallbackAndLargeEmojiRenderAtLargeSizeFramelessWithoutMediaPlaceholder() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "👍",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = false,
                    isAnimatedEmoji = true,
                    isLargeEmoji = true,
                    media = null,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "🎉",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = true,
                    isMediaPlaceholder = false,
                    isAnimatedEmoji = true,
                    isLargeEmoji = false,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.STICKER,
                        fileId = 951,
                        localPath = null,
                        stickerFormat = TelegramStickerFormat.TGS,
                        stickerEmoji = "🎉",
                    ),
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("frameless_bubble_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("animated_emoji_fallback_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("👍").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("media_card_1").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("frameless_bubble_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("animated_emoji_fallback_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("🎉").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("media_sticker_loading_2", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("media_card_2").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("[Media]").fetchSemanticsNodes().size)
    }

    @Test
    fun loadingOlderIndicatorShowsWhileLoadingOlderAndHidesWhenFinished() {
        var state by mutableStateOf(
            TelegramChatUiState(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                messages = listOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = 701L,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "First",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                    ),
                    TelegramChatMessage(
                        id = 2L,
                        chatId = 701L,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Second",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = false,
                    ),
                ),
                isLoadingOlder = true,
                hasMoreOlderMessages = true,
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = state,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.onNodeWithTag("loading_older_indicator").assertIsDisplayed()

        state = state.copy(isLoadingOlder = false, hasMoreOlderMessages = false)
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("loading_older_indicator").assertCountEquals(0)
    }

    @Test
    fun realTimeReactionUpdatesSyncIncomingAndOutgoingMessages() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 10L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Incoming message",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 20L,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Outgoing message",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onAllNodesWithTag("reaction_pill_10_🔥").assertCountEquals(0)
        composeRule.onAllNodesWithTag("reaction_pill_20_👍").assertCountEquals(0)

        // Emit reaction update for another chat -> ignored
        fakeClient.reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(
                chatId = 999L,
                messageId = 10L,
                reactions = listOf(TelegramReactionCount(emoji = "😱", count = 1)),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("reaction_pill_10_😱").assertCountEquals(0)

        // Emit real-time reaction updates for incoming and outgoing messages
        fakeClient.reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(
                chatId = chatId,
                messageId = 10L,
                reactions = listOf(
                    TelegramReactionCount(
                        emoji = "🔥",
                        count = 2,
                        isChosen = false,
                        recentReactorUserIds = listOf(9001L),
                    ),
                ),
            ),
        )
        fakeClient.reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(
                chatId = chatId,
                messageId = 20L,
                reactions = listOf(
                    TelegramReactionCount(
                        emoji = "👍",
                        count = 1,
                        isChosen = true,
                        recentReactorUserIds = listOf(1001L),
                    ),
                ),
            ),
        )

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reaction_pill_10_🔥").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("reaction_pill_20_👍").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("reaction_pill_10_🔥").assertIsDisplayed()
        composeRule.onNodeWithTag("reaction_pill_20_👍").assertIsDisplayed()

        // Removing reaction in real time clears the pill
        fakeClient.reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(
                chatId = chatId,
                messageId = 20L,
                reactions = emptyList(),
            ),
        )
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reaction_pill_20_👍").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun onlineIndicatorAndOnlineSubtitleRenderInDmTopAppBarAndRevertWhenOffline() {
        val chatId = 701L
        val peerUserId = 9001L
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = chatId,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = peerUserId,
                ),
            )
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = peerUserId,
                    text = "Hey!",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = peerUserId,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        // Initially offline with unknown presence: no "Online", no "Direct Message", no online_indicator
        composeRule.onAllNodesWithText("Direct Message").assertCountEquals(0)
        composeRule.onAllNodesWithText("Online").assertCountEquals(0)
        composeRule.onAllNodesWithTag("online_indicator", useUnmergedTree = true).assertCountEquals(0)

        // Peer comes online -> green dot and "Online" subtitle
        fakeClient.setUserOnline(peerUserId, true)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.isPeerOnline
        }
        composeRule.onNodeWithTag("online_indicator", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("text_chat_subtitle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Online").assertIsDisplayed()

        // Peer goes offline -> hides dot and shows last seen status
        fakeClient.setUserPresence(peerUserId, TelegramUserPresence.Recently)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            !viewModel.uiState.value.isPeerOnline
        }
        composeRule.onAllNodesWithTag("online_indicator", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithText("last seen recently").assertIsDisplayed()
        composeRule.onAllNodesWithText("Online").assertCountEquals(0)
    }

    @Test
    fun sendingTextPhotoAndInlineResultIncrementsScrollToBottomNonceAndScrollsToBottomFromTop() {
        val tempFile = createTempPngFile()
        try {
            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                inlineResultsByBot["gif"] = listOf(
                    TelegramInlineResult(
                        queryId = 4201L,
                        id = "cat_gif_1",
                        type = "article",
                        title = "Happy Cat",
                        description = "Cat gif result",
                    ),
                )
                messagesByChat[chatId] = (1L..35L).map { id ->
                    TelegramChatMessage(
                        id = id,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Scroll history $id",
                        timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                        isOutgoing = id % 2L == 0L,
                    )
                }.toMutableList()
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.messages.size == 35
            }
            assertEquals(0, viewModel.uiState.value.scrollToBottomNonce)
            composeRule.onNodeWithText("Scroll history 35").assertIsDisplayed()

            // 1. Scroll to top (reversed index 34), send text -> scrollToBottomNonce increments & scrolls to bottom
            composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(34)
            composeRule.onNodeWithText("Scroll history 1").assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithText("Scroll history 35").fetchSemanticsNodes().size)

            composeRule.onNodeWithTag("input_tg_message").performTextInput("Hello from top")
            composeRule.onNodeWithTag("btn_tg_send").assertIsEnabled().performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.scrollToBottomNonce == 1 &&
                    composeRule.onAllNodesWithText("Hello from top").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Hello from top").assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithText("Scroll history 1").fetchSemanticsNodes().size)

            // 2. Scroll to top (reversed index 35), send photo -> scrollToBottomNonce increments & scrolls to bottom
            composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(35)
            composeRule.onNodeWithText("Scroll history 1").assertIsDisplayed()

            composeRule.runOnUiThread {
                viewModel.attachPhoto(tempFile.absolutePath)
            }
            composeRule.onNodeWithTag("input_tg_message").performTextInput("Photo from top")
            composeRule.onNodeWithTag("btn_tg_send").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.scrollToBottomNonce == 2 &&
                    composeRule.onAllNodesWithText("Photo from top").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Photo from top").assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithText("Scroll history 1").fetchSemanticsNodes().size)

            // 3. Scroll to top (reversed index 36), send inline result -> scrollToBottomNonce increments & scrolls to bottom
            composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(36)
            composeRule.onNodeWithText("Scroll history 1").assertIsDisplayed()

            composeRule.onNodeWithTag("input_tg_message").performTextInput("@gif cat")
            composeRule.runOnIdle {
                ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("inline_result_cat_gif_1").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("inline_result_cat_gif_1").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.scrollToBottomNonce == 3 &&
                    composeRule.onAllNodesWithText("[Inline result cat_gif_1]").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("[Inline result cat_gif_1]").assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithText("Scroll history 1").fetchSemanticsNodes().size)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun newIncomingMessageAutoScrollsOnlyWhenNearBottomAndNotWhenScrolledUp() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = (1L..35L).map { id ->
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Thread message $id",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = false,
                )
            }.toMutableList()
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 35
        }

        // Scroll up to top (reversed index 34) -> new incoming message must NOT yank user back to bottom
        composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(34)
        composeRule.onNodeWithText("Thread message 1").assertIsDisplayed()

        fakeClient.messagesByChat[chatId]?.add(
            TelegramChatMessage(
                id = 36L,
                chatId = chatId,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Incoming while scrolled up",
                timestampEpochMs = 1_735_000_036_000L,
                isOutgoing = false,
            ),
        )
        composeRule.runOnUiThread {
            viewModel.refresh()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 36
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Thread message 1").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Incoming while scrolled up").fetchSemanticsNodes().size)

        // Scroll near bottom (reversed index 0) -> next incoming message MUST auto-scroll into view
        composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(0)
        composeRule.onNodeWithText("Incoming while scrolled up").assertIsDisplayed()

        fakeClient.messagesByChat[chatId]?.add(
            TelegramChatMessage(
                id = 37L,
                chatId = chatId,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Incoming near bottom",
                timestampEpochMs = 1_735_000_037_000L,
                isOutgoing = false,
            ),
        )
        composeRule.runOnUiThread {
            viewModel.refresh()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Incoming near bottom").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Incoming near bottom").assertIsDisplayed()
    }

    @Test
    fun tappingQuotedReplyBannerJumpsToLoadedTargetAndHighlightsBriefly() {
        val chatId = 701L
        val messages = (1L..50L).map { id ->
            if (id == 50L) {
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Replying back to #2",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = true,
                    replyToMessageId = 2L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 2L,
                        senderName = "Alice TG",
                        snippet = "Target quote message #2",
                    ),
                )
            } else {
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = if (id == 2L) "Target quote message #2" else "Chat message $id",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = false,
                )
            }
        }
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = messages.toMutableList()
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 50
        }
        composeRule.onNodeWithText("Replying back to #2").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_message_2").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("reply_quote_50").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("highlighted_message_2", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tg_message_2").assertIsDisplayed()
        composeRule.onNodeWithTag("highlighted_message_2", useUnmergedTree = true).assertIsDisplayed()

        // Highlight automatically clears after ~1500ms
        composeRule.mainClock.advanceTimeBy(1600L)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("highlighted_message_2", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun tappingQuotedReplyBannerLoadsOlderMessagesWhenTargetNotLoadedAndJumps() {
        val chatId = 701L
        val messages = (1L..60L).map { id ->
            if (id == 60L) {
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Quoting older message #3",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = true,
                    replyToMessageId = 3L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 3L,
                        senderName = "Alice TG",
                        snippet = "Older target #3",
                    ),
                )
            } else {
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = if (id == 3L) "Older target #3" else "History msg $id",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = false,
                )
            }
        }
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = messages.toMutableList()
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.size == 50
        }
        assertTrue(viewModel.uiState.value.messages.none { it.id == 3L })
        assertTrue(viewModel.uiState.value.hasMoreOlderMessages)

        composeRule.onNodeWithTag("reply_quote_60").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.messages.any { it.id == 3L } &&
                composeRule.onAllNodesWithTag("highlighted_message_3", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tg_message_3").assertIsDisplayed()
        composeRule.onNodeWithText("Older target #3").assertIsDisplayed()
        composeRule.onNodeWithTag("highlighted_message_3", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun computeTelegramMessageLazyIndexMapsToReversedIndexWithoutHeaderOffset() {
        val messages = (1L..3L).map { id ->
            TelegramChatMessage(
                id = id,
                chatId = 701L,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Msg $id",
                timestampEpochMs = id * 1_000L,
                isOutgoing = false,
            )
        }
        // In reverseLayout = true: newest (#3) is at index 0, middle (#2) at 1, oldest (#1) at 2
        assertEquals(0, computeTelegramMessageLazyIndex(messages, targetMessageId = 3L))
        assertEquals(1, computeTelegramMessageLazyIndex(messages, targetMessageId = 2L))
        assertEquals(2, computeTelegramMessageLazyIndex(messages, targetMessageId = 1L))
        assertNull(computeTelegramMessageLazyIndex(messages, targetMessageId = 999L))
    }

    @Test
    fun reactionPillRendersMiniReactorAvatarsInsteadOfCountWhenAtMostThreeWithAvatars() {
        val avatar1 = createTempPngFile()
        val avatar2 = createTempPngFile()
        try {
            val chatId = -100600L
            val msgId = 10L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = msgId,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 201L,
                        text = "Shipped!",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        reactions = listOf(
                            TelegramReactionCount(
                                emoji = "👍",
                                count = 3,
                                isChosen = true,
                                recentReactorAvatarPaths = listOf(
                                    avatar1.absolutePath,
                                    avatar2.absolutePath,
                                    "/nonexistent/fallback_avatar.png",
                                    avatar1.absolutePath,
                                ),
                            ),
                            TelegramReactionCount(
                                emoji = "🎉",
                                count = 1,
                                isChosen = false,
                                recentReactorAvatarPaths = listOf(avatar1.absolutePath),
                            ),
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Release Group",
                kind = TelegramChatKind.SUPERGROUP,
                peerUserId = null,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("reaction_pill_${msgId}_👍").assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msgId}_👍_0", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msgId}_👍_1", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msgId}_👍_2", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("reaction_avatar_${msgId}_👍_3", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithText("👍", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithText("👍 3", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithText("👍 3").assertCountEquals(0)

            composeRule.onNodeWithTag("reaction_pill_${msgId}_🎉").assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msgId}_🎉_0", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("🎉", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithText("🎉 1", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithText("🎉 1").assertCountEquals(0)

            composeRule.onNodeWithTag("reaction_pill_${msgId}_🎉").performClick()
            assertTrue(
                fakeClient.toggledReactions.contains(
                    FakeTelegramClient.ToggledReactionRecord(
                        chatId = chatId,
                        messageId = msgId,
                        emoji = "🎉",
                        currentlyChosen = false,
                    ),
                ),
            )
        } finally {
            avatar1.delete()
            avatar2.delete()
        }
    }

    @Test
    fun reactionPillFallsBackToNumericCountWhenCountExceedsThreeOrAvatarsEmpty() {
        val avatar1 = createTempPngFile()
        try {
            val chatId = -100601L
            val msgId = 11L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = msgId,
                        chatId = chatId,
                        senderName = "Bob TG",
                        senderUserId = 202L,
                        text = "Big thread",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = false,
                        reactions = listOf(
                            TelegramReactionCount(
                                emoji = "🔥",
                                count = 4,
                                isChosen = false,
                                recentReactorAvatarPaths = listOf(avatar1.absolutePath),
                            ),
                            TelegramReactionCount(
                                emoji = "❤",
                                count = 2,
                                isChosen = true,
                                recentReactorAvatarPaths = emptyList(),
                            ),
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Release Group",
                kind = TelegramChatKind.SUPERGROUP,
                peerUserId = null,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("reaction_pill_${msgId}_🔥").assertIsDisplayed()
            composeRule.onNodeWithText("🔥 4").assertIsDisplayed()
            composeRule.onAllNodesWithTag("reaction_avatar_${msgId}_🔥_0", useUnmergedTree = true).assertCountEquals(0)

            composeRule.onNodeWithTag("reaction_pill_${msgId}_❤").assertIsDisplayed()
            composeRule.onNodeWithText("❤ 2").assertIsDisplayed()
            composeRule.onAllNodesWithTag("reaction_avatar_${msgId}_❤_0", useUnmergedTree = true).assertCountEquals(0)
        } finally {
            avatar1.delete()
        }
    }

    @Test
    fun tuckedReactionsRenderInsideBubbleBottomAndRemainClickableAndLongClickable() {
        val avatar1 = createTempPngFile()
        try {
            val chatId = -100700L
            val singleReactionMsgId = 10L
            val multiReactionMsgId = 11L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = singleReactionMsgId,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 201L,
                        text = "Got em",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        reactions = listOf(
                            TelegramReactionCount(
                                emoji = "👍",
                                count = 1,
                                isChosen = false,
                                recentReactorAvatarPaths = listOf(avatar1.absolutePath),
                            ),
                        ),
                    ),
                    TelegramChatMessage(
                        id = multiReactionMsgId,
                        chatId = chatId,
                        senderName = "Me",
                        senderUserId = 1001L,
                        text = "Multi reaction message",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = true,
                        reactions = listOf(
                            TelegramReactionCount(
                                emoji = "🔥",
                                count = 2,
                                isChosen = false,
                            ),
                            TelegramReactionCount(
                                emoji = "❤",
                                count = 3,
                                isChosen = true,
                            ),
                        ),
                    ),
                )
                addedReactionsByMessage[chatId to singleReactionMsgId] = listOf(
                    TelegramMessageReactor(
                        userId = 201L,
                        displayName = "Alice TG",
                        username = "alice_tg",
                        emoji = "👍",
                        reactedAtEpochSec = 300L,
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Release Group",
                kind = TelegramChatKind.SUPERGROUP,
                peerUserId = null,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            val singleBubbleBounds = composeRule
                .onNodeWithTag("tg_bubble_$singleReactionMsgId", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            val singlePillBounds = composeRule
                .onNodeWithTag("reaction_pill_${singleReactionMsgId}_👍", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            assertTrue(singlePillBounds.left >= singleBubbleBounds.left)
            assertTrue(singlePillBounds.right <= singleBubbleBounds.right)
            assertTrue(singlePillBounds.top >= singleBubbleBounds.top)
            assertTrue(singlePillBounds.bottom <= singleBubbleBounds.bottom)
            composeRule.onNodeWithTag("reaction_avatar_${singleReactionMsgId}_👍_0", useUnmergedTree = true)
                .assertIsDisplayed()

            val multiBubbleBounds = composeRule
                .onNodeWithTag("tg_bubble_$multiReactionMsgId", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            val firePillBounds = composeRule
                .onNodeWithTag("reaction_pill_${multiReactionMsgId}_🔥", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            val heartPillBounds = composeRule
                .onNodeWithTag("reaction_pill_${multiReactionMsgId}_❤", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            assertTrue(firePillBounds.top >= multiBubbleBounds.top)
            assertTrue(firePillBounds.bottom <= multiBubbleBounds.bottom)
            assertTrue(heartPillBounds.top >= multiBubbleBounds.top)
            assertTrue(heartPillBounds.bottom <= multiBubbleBounds.bottom)

            composeRule.onNodeWithTag("reaction_pill_${singleReactionMsgId}_👍")
                .performTouchInput { longClick() }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("reactor_row_201_👍")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("btn_close_reaction_inspector").performClick()

            composeRule.onNodeWithTag("reaction_pill_${singleReactionMsgId}_👍").performClick()
            assertTrue(
                fakeClient.toggledReactions.contains(
                    FakeTelegramClient.ToggledReactionRecord(
                        chatId = chatId,
                        messageId = singleReactionMsgId,
                        emoji = "👍",
                        currentlyChosen = false,
                    ),
                ),
            )
        } finally {
            avatar1.delete()
        }
    }

    @Test
    fun plainTextBubbleUsesInlineTimestampForShortTextAndStackedForMultiline() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            lastReadOutboxMessageIds[chatId] = 2L
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Got em",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Line one\nLine two",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        val shortTextBounds = composeRule
            .onNodeWithText("Got em", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val shortReceiptBounds = composeRule
            .onNodeWithTag("receipt_read_1", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(shortReceiptBounds.left >= shortTextBounds.right)
        assertTrue(shortReceiptBounds.top < shortTextBounds.bottom)

        val multiTextBounds = composeRule
            .onNodeWithText("Line one\nLine two", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val multiReceiptBounds = composeRule
            .onNodeWithTag("receipt_read_2", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(multiReceiptBounds.top >= multiTextBounds.bottom)
    }

    @Test
    fun documentCardRendersDownloadDownloadingAndOpenStatesAndTriggersDownloadOnTap() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val cacheDocsDir = File(context.cacheDir, "tdlib_files").apply { mkdirs() }
        val downloadedInspection = File(cacheDocsDir, "inspection.pdf").apply {
            writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46))
        }
        val localManual = File(cacheDocsDir, "manual.pdf").apply {
            writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46))
        }
        try {
            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[301] = downloadedInspection.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 31L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Media]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.DOCUMENT,
                            fileId = 301,
                            fileName = "inspection.pdf",
                            mimeType = "application/pdf",
                            fileSizeBytes = 2_516_582L,
                        ),
                    ),
                    TelegramChatMessage(
                        id = 32L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Media]",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.DOCUMENT,
                            fileId = 302,
                            fileName = "notes.docx",
                            mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            fileSizeBytes = 1024L,
                            isDownloading = true,
                        ),
                    ),
                    TelegramChatMessage(
                        id = 33L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Media]",
                        timestampEpochMs = 1_735_000_300_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.DOCUMENT,
                            fileId = 303,
                            fileName = "manual.pdf",
                            mimeType = "application/pdf",
                            fileSizeBytes = 512L,
                            localPath = localManual.absolutePath,
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("media_card_31").assertIsDisplayed()
            composeRule.onNodeWithText("inspection.pdf", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("2.4 MB • PDF", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("document_download_icon_31", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithText("notes.docx", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("1.0 KB • DOCX", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("document_downloading_32", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithText("manual.pdf", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("512 B • PDF", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("document_open_icon_33", useUnmergedTree = true).assertIsDisplayed()

            // Document should NOT auto-download before user tap
            assertFalse(301 in fakeClient.downloadedFileIds)

            composeRule.onNodeWithTag("media_card_31").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                301 in fakeClient.downloadedFileIds &&
                    composeRule.onAllNodesWithTag("document_open_icon_31", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("document_open_icon_31", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            downloadedInspection.delete()
            localManual.delete()
        }
    }

    @Test
    fun tappingLocalDocumentCardOpensFileViaFileProviderChooserIntent() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val cacheDocsDir = File(context.cacheDir, "tdlib_files").apply { mkdirs() }
        val pdfFile = File(cacheDocsDir, "inspection.pdf").apply {
            writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46))
        }
        try {
            val shadowPm = org.robolectric.Shadows.shadowOf(context.packageManager)
            val component = android.content.ComponentName("com.example.pdf", "com.example.pdf.ViewerActivity")
            val activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = component.packageName
                name = component.className
                exported = true
            }
            @Suppress("DEPRECATION")
            shadowPm.addOrUpdateActivity(activityInfo)
            val filter = android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply {
                addCategory(android.content.Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataType("application/pdf")
            }
            shadowPm.addIntentFilterForActivity(component, filter)

            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 41L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Media]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.DOCUMENT,
                            fileId = 401,
                            localPath = pdfFile.absolutePath,
                            fileName = "inspection.pdf",
                            mimeType = "application/pdf",
                            fileSizeBytes = 2_516_582L,
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("media_card_41").assertIsDisplayed().performClick()

            val startedIntent = org.robolectric.Shadows.shadowOf(context).nextStartedActivity
            assertEquals(android.content.Intent.ACTION_CHOOSER, startedIntent?.action)
            @Suppress("DEPRECATION")
            val targetIntent = startedIntent?.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)
            assertEquals(android.content.Intent.ACTION_VIEW, targetIntent?.action)
            assertEquals("application/pdf", targetIntent?.type)
            assertEquals("${context.packageName}.fileprovider", targetIntent?.data?.authority)
            assertTrue((targetIntent?.flags ?: 0) and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        } finally {
            pdfFile.delete()
        }
    }

    @Test
    fun gifBubbleRemainsBelowSenderNameAndInsideBubbleBoundsInGroupChat() {
        val thumbFile = createTempPngFile()
        val mp4File = File.createTempFile("tg_group_gif_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            val chatId = -100900L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Animation]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.ANIMATION,
                            fileId = 801,
                            localPath = mp4File.absolutePath,
                            width = 320,
                            height = 240,
                            thumbnailFileId = 802,
                            thumbnailLocalPath = thumbFile.absolutePath,
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "GIF Group",
                kind = TelegramChatKind.BASIC_GROUP,
                peerUserId = null,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            composeRule.onNodeWithTag("media_animation_1").assertIsDisplayed()
            val senderBounds = composeRule
                .onNodeWithText("Alice TG", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            val bubbleBounds = composeRule
                .onNodeWithTag("tg_bubble_1", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            val gifBounds = composeRule
                .onNodeWithTag("media_animation_1", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot

            assertTrue(gifBounds.top >= senderBounds.bottom)
            assertTrue(gifBounds.top >= bubbleBounds.top)
            assertTrue(gifBounds.bottom <= bubbleBounds.bottom)
            assertTrue(gifBounds.left >= bubbleBounds.left)
            assertTrue(gifBounds.right <= bubbleBounds.right)
        } finally {
            thumbFile.delete()
            mp4File.delete()
        }
    }

    @Test
    fun videoMessageAutoDownloadsThumbnailOnlyRendersCardTapPlaysInlineAndFullscreenOpensLightbox() {
        val thumbFile = createTempPngFile()
        val videoFile = File.createTempFile("tg_video_msg_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            val chatId = 701L
            val videoFileId = 910
            val thumbFileId = 911
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[videoFileId] = videoFile.absolutePath
                downloadableFiles[thumbFileId] = thumbFile.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Watch this clip",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.VIDEO,
                            fileId = videoFileId,
                            localPath = null,
                            width = 1280,
                            height = 720,
                            durationSec = 10,
                            thumbnailFileId = thumbFileId,
                            thumbnailLocalPath = null,
                            fileSizeBytes = 2_500_000L,
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            var backDispatcher: OnBackPressedDispatcher? = null
            var backCalls = 0
            composeRule.setContent {
                backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                TgSpamShieldTheme {
                    BackHandler(enabled = true) {
                        backCalls += 1
                    }
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = { backCalls += 1 },
                    )
                }
            }

            // Thumbnail is auto-downloaded; full video file is NOT auto-downloaded
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("media_video_thumbnail_1", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(fakeClient.downloadedFileIds.contains(thumbFileId))
            assertFalse(fakeClient.downloadedFileIds.contains(videoFileId))

            composeRule.onNodeWithTag("media_video_1").assertIsDisplayed()
            composeRule.onNodeWithTag("media_video_thumbnail_1", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("media_video_duration_1", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("0:10", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("media_video_play_1", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("Watch this clip").assertIsDisplayed()

            // Tap video -> downloads video file and auto-plays inline (does NOT open VideoLightboxDialog)
            composeRule.onNodeWithTag("media_video_1").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("media_video_inline_player_1", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(fakeClient.downloadedFileIds.contains(videoFileId))
            assertEquals(0, composeRule.onAllNodesWithTag("video_lightbox_dialog").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("btn_inline_video_mute", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("btn_inline_video_fullscreen", useUnmergedTree = true).assertIsDisplayed()

            // Tapping fullscreen button pauses inline player and opens VideoLightboxDialog without re-downloading
            val downloadCountBefore = fakeClient.downloadedFileIds.count { it == videoFileId }
            composeRule.onNodeWithTag("btn_inline_video_fullscreen", useUnmergedTree = true).performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("video_lightbox_dialog")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(downloadCountBefore, fakeClient.downloadedFileIds.count { it == videoFileId })
            composeRule.onNodeWithTag("video_lightbox_player").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_close_video_lightbox").assertIsDisplayed()

            // Back button closes video lightbox without navigating away
            composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithTag("video_lightbox_dialog").fetchSemanticsNodes().size)
            assertEquals(0, backCalls)

            // Re-opening fullscreen and dismissing with close button works cleanly
            composeRule.onNodeWithTag("btn_inline_video_fullscreen", useUnmergedTree = true).performClick()
            composeRule.onNodeWithTag("video_lightbox_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_close_video_lightbox").performClick()
            assertEquals(0, composeRule.onAllNodesWithTag("video_lightbox_dialog").fetchSemanticsNodes().size)
        } finally {
            thumbFile.delete()
            videoFile.delete()
        }
    }

    @Test
    fun videoMessageShowsDownloadingSpinnerWhileVideoFileDownloads() {
        val videoMessage = TelegramChatMessage(
            id = 1L,
            chatId = 701L,
            senderName = "Alice TG",
            senderUserId = 9001L,
            text = "[Video]",
            timestampEpochMs = 1_735_000_100_000L,
            isOutgoing = false,
            isMediaPlaceholder = true,
            media = TelegramMediaInfo(
                kind = TelegramMediaKind.VIDEO,
                fileId = 910,
                localPath = null,
                width = 1280,
                height = 720,
                durationSec = 25,
                isDownloading = true,
            ),
        )
        val uiState = TelegramChatUiState(
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            messages = listOf(videoMessage),
            downloadingFileIds = setOf(910),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.onNodeWithTag("media_video_1").assertIsDisplayed()
        composeRule.onNodeWithText("0:25", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("media_video_downloading_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("media_video_play_1", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun reactionPillWithTwoReactorsAlwaysRendersTwoMiniAvatarsEvenWhenOneHasNoPhotoOrIsDownloading() {
        val avatar1 = createTempPngFile()
        val avatar2 = createTempPngFile()
        try {
            val chatId = -100750L
            val msg1Id = 10L
            val msg2Id = 11L
            val gate = CompletableDeferred<Unit>()
            val fakeClient = FakeTelegramClient().apply {
                downloadFileGate = gate
                downloadableFiles[802] = avatar2.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = msg1Id,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 201L,
                        text = "Funny meme",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        reactions = listOf(
                            TelegramReactionCount(
                                emoji = "🤣",
                                count = 2,
                                isChosen = false,
                                recentReactorAvatarPaths = listOf(avatar1.absolutePath),
                                recentReactorUserIds = listOf(201L, 202L),
                                recentReactors = listOf(
                                    TelegramReactionSender(
                                        userId = 201L,
                                        displayName = "Alice TG",
                                        avatarLocalPath = avatar1.absolutePath,
                                        avatarFileId = 801,
                                    ),
                                    TelegramReactionSender(
                                        userId = 202L,
                                        displayName = "Bob Smith",
                                        avatarLocalPath = null,
                                        avatarFileId = 802,
                                    ),
                                ),
                            ),
                        ),
                    ),
                    TelegramChatMessage(
                        id = msg2Id,
                        chatId = chatId,
                        senderName = "Elena",
                        senderUserId = 205L,
                        text = "No photos at all",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = false,
                        reactions = listOf(
                            TelegramReactionCount(
                                emoji = "👍",
                                count = 2,
                                isChosen = true,
                                recentReactorAvatarPaths = emptyList(),
                                recentReactorUserIds = listOf(203L, 204L),
                                recentReactors = listOf(
                                    TelegramReactionSender(
                                        userId = 203L,
                                        displayName = "Carol",
                                        avatarLocalPath = null,
                                        avatarFileId = null,
                                    ),
                                    TelegramReactionSender(
                                        userId = 204L,
                                        displayName = "Dave",
                                        avatarLocalPath = null,
                                        avatarFileId = null,
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Team Chat",
                kind = TelegramChatKind.SUPERGROUP,
                peerUserId = null,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            // Message 1: 2 reactors -> BOTH mini avatars render immediately (Bob falls back to monogram "BS")
            composeRule.onNodeWithTag("reaction_pill_${msg1Id}_🤣").assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msg1Id}_🤣_0", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msg1Id}_🤣_1", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("BS", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithText("🤣 2").assertCountEquals(0)

            // Message 2: both reactors have no profile photo -> BOTH render monogram mini avatars ("C" and "D")
            composeRule.onNodeWithTag("reaction_pill_${msg2Id}_👍").assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msg2Id}_👍_0", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msg2Id}_👍_1", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("C", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("D", useUnmergedTree = true).assertIsDisplayed()

            // Complete Bob's avatar download -> downloadedPaths updates and both avatars remain rendered
            gate.complete(Unit)
            composeRule.waitUntil(timeoutMillis = 5_000) {
                viewModel.uiState.value.downloadedPaths[802] == avatar2.absolutePath
            }
            composeRule.onNodeWithTag("reaction_avatar_${msg1Id}_🤣_0", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("reaction_avatar_${msg1Id}_🤣_1", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            avatar1.delete()
            avatar2.delete()
        }
    }

    @Test
    fun olderPaginatedMessagesRetainAndReceiveLiveReactionUpdatesAcrossPaginationAndRefresh() {
        val chatId = -100760L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = (1L..60L).map { id ->
                val initialReactions = if (id == 5L) {
                    listOf(
                        TelegramReactionCount(
                            emoji = "🔥",
                            count = 1,
                            isChosen = false,
                            recentReactorUserIds = listOf(9001L),
                            recentReactors = listOf(TelegramReactionSender(9001L, "Alice")),
                        ),
                    )
                } else {
                    emptyList()
                }
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Alice",
                    senderUserId = 9001L,
                    text = "History $id",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = false,
                    reactions = initialReactions,
                )
            }.toMutableList()
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Team",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )
        ShadowLooper.idleMainLooper()

        // Initial load: latest 50 messages (11..60)
        assertEquals((11L..60L).toList(), viewModel.uiState.value.messages.map { it.id })

        // Live reaction arrives for older message 4 BEFORE it is paginated (while fakeClient storage still has empty reactions for msg 4)
        val liveReactionForMsg4 = listOf(
            TelegramReactionCount(
                emoji = "🎉",
                count = 2,
                isChosen = true,
                recentReactorUserIds = listOf(9001L, 9002L),
                recentReactors = listOf(
                    TelegramReactionSender(9001L, "Alice"),
                    TelegramReactionSender(9002L, "Bob"),
                ),
            ),
        )
        fakeClient.reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(chatId = chatId, messageId = 4L, reactions = liveReactionForMsg4),
        )
        ShadowLooper.idleMainLooper()

        // Paginate older messages (1..10)
        viewModel.loadOlderMessages()
        ShadowLooper.idleMainLooper()

        assertEquals((1L..60L).toList(), viewModel.uiState.value.messages.map { it.id })
        val msg4 = viewModel.uiState.value.messages.first { it.id == 4L }
        assertEquals(liveReactionForMsg4, msg4.reactions)
        val msg5 = viewModel.uiState.value.messages.first { it.id == 5L }
        assertEquals("🔥", msg5.reactions.single().emoji)

        // Live reaction arrives for older paginated message 6 AND recent message 55 (without mutating fakeClient.messagesByChat)
        val liveReactionForMsg6 = listOf(
            TelegramReactionCount(
                emoji = "🤣",
                count = 2,
                isChosen = false,
                recentReactorUserIds = listOf(9001L, 9002L),
                recentReactors = listOf(
                    TelegramReactionSender(9001L, "Alice"),
                    TelegramReactionSender(9002L, "Bob"),
                ),
            ),
        )
        val liveReactionForMsg55 = listOf(
            TelegramReactionCount(
                emoji = "👍",
                count = 1,
                isChosen = true,
                recentReactorUserIds = listOf(1001L),
                recentReactors = listOf(TelegramReactionSender(1001L, "Test User")),
            ),
        )
        fakeClient.reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(chatId = chatId, messageId = 6L, reactions = liveReactionForMsg6),
        )
        fakeClient.reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(chatId = chatId, messageId = 55L, reactions = liveReactionForMsg55),
        )
        ShadowLooper.idleMainLooper()

        assertEquals(liveReactionForMsg6, viewModel.uiState.value.messages.first { it.id == 6L }.reactions)
        assertEquals(liveReactionForMsg55, viewModel.uiState.value.messages.first { it.id == 55L }.reactions)

        // Refresh runs (e.g., from chatUpdates) -> must NOT drop older paginated messages OR wipe live reactions!
        viewModel.refresh()
        ShadowLooper.idleMainLooper()

        assertEquals((1L..60L).toList(), viewModel.uiState.value.messages.map { it.id })
        assertEquals(liveReactionForMsg4, viewModel.uiState.value.messages.first { it.id == 4L }.reactions)
        assertEquals("🔥", viewModel.uiState.value.messages.first { it.id == 5L }.reactions.single().emoji)
        assertEquals(liveReactionForMsg6, viewModel.uiState.value.messages.first { it.id == 6L }.reactions)
        assertEquals(liveReactionForMsg55, viewModel.uiState.value.messages.first { it.id == 55L }.reactions)
    }

    @Test
    fun quotedReplyBubblesUseFullWidthAndAlignTimestampToBottomRightCorner() {
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            lastReadOutboxMessageIds[chatId] = 10L
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Got em",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Ok",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = true,
                    replyToMessageId = 1L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 1L,
                        senderName = "Alice TG",
                        snippet = "I bought two echo shows for the kitchen and living room",
                    ),
                ),
                TelegramChatMessage(
                    id = 3L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Only one way to find out for sure",
                    timestampEpochMs = 1_735_000_300_000L,
                    isOutgoing = false,
                    replyToMessageId = 2L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 2L,
                        senderName = "Me",
                        snippet = "I bought two echo shows for the kitchen and living room",
                    ),
                ),
                TelegramChatMessage(
                    id = 4L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Only one way to find out for sure",
                    timestampEpochMs = 1_735_000_400_000L,
                    isOutgoing = true,
                    replyToMessageId = 3L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 3L,
                        senderName = "Alice TG",
                        snippet = "Hi",
                    ),
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        // Message 1: plain short text without quoted reply stays compact inline
        val shortTextBounds = composeRule
            .onNodeWithText("Got em", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val shortMetaBounds = composeRule
            .onNodeWithTag("tg_message_meta_1", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(shortMetaBounds.left >= shortTextBounds.right)
        assertTrue(shortMetaBounds.top < shortTextBounds.bottom)

        // Message 2: wide quoted reply + short text ("Ok") -> stacked meta snapped to reply right edge
        val reply2Bounds = composeRule
            .onNodeWithTag("reply_preview_2", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val body2Bounds = composeRule
            .onNodeWithText("Ok", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val meta2Bounds = composeRule
            .onNodeWithTag("tg_message_meta_2", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(meta2Bounds.top >= body2Bounds.bottom)
        assertEquals(reply2Bounds.left, body2Bounds.left, 2f)
        assertEquals(reply2Bounds.right, body2Bounds.right, 2f)
        assertEquals(reply2Bounds.right, meta2Bounds.right, 2f)

        val matchingBodyNodes = composeRule
            .onAllNodesWithText("Only one way to find out for sure", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
        assertEquals(2, matchingBodyNodes.size)

        // Message 3: incoming wide quoted reply + body text -> text uses full inner bubble width & meta aligns right
        val reply3Bounds = composeRule
            .onNodeWithTag("reply_preview_3", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val body3Bounds = matchingBodyNodes[0].boundsInRoot
        val meta3Bounds = composeRule
            .onNodeWithTag("tg_message_meta_3", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(meta3Bounds.top >= body3Bounds.bottom)
        assertEquals(reply3Bounds.left, body3Bounds.left, 2f)
        assertEquals(reply3Bounds.right, body3Bounds.right, 2f)
        assertEquals(reply3Bounds.right, meta3Bounds.right, 2f)

        // Message 4: short quoted reply ("Hi") stretches to match wider body & meta aligns right
        val reply4Bounds = composeRule
            .onNodeWithTag("reply_preview_4", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val body4Bounds = matchingBodyNodes[1].boundsInRoot
        val meta4Bounds = composeRule
            .onNodeWithTag("tg_message_meta_4", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertEquals(body4Bounds.left, reply4Bounds.left, 2f)
        assertEquals(body4Bounds.right, reply4Bounds.right, 2f)
        assertEquals(body4Bounds.right, meta4Bounds.right, 2f)
    }

    @Test
    fun quotedReplyWithReactionsUsesSpaceBetweenAndBottomRightTimestampAlignment() {
        val chatId = 701L
        val messages = listOf(
            TelegramChatMessage(
                id = 1L,
                chatId = chatId,
                senderName = "Me",
                senderUserId = 1001L,
                text = "Sounds good!",
                timestampEpochMs = 1_735_000_100_000L,
                isOutgoing = true,
                replyToMessageId = 100L,
                replyPreview = TelegramReplyPreview(
                    messageId = 100L,
                    senderName = "Alice TG",
                    snippet = "I bought two echo shows for the kitchen and living room",
                ),
                reactions = listOf(
                    TelegramReactionCount(emoji = "👍", count = 1, isChosen = true),
                ),
            ),
            TelegramChatMessage(
                id = 2L,
                chatId = chatId,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Only one way to find out for sure",
                timestampEpochMs = 1_735_000_200_000L,
                isOutgoing = false,
                replyToMessageId = 1L,
                replyPreview = TelegramReplyPreview(
                    messageId = 1L,
                    senderName = "Me",
                    snippet = "Sounds good!",
                ),
                reactions = listOf(
                    TelegramReactionCount(emoji = "👍", count = 2, isChosen = true),
                    TelegramReactionCount(emoji = "🔥", count = 3, isChosen = false),
                    TelegramReactionCount(emoji = "❤", count = 4, isChosen = false),
                    TelegramReactionCount(emoji = "🎉", count = 1, isChosen = false),
                    TelegramReactionCount(emoji = "🤣", count = 5, isChosen = false),
                ),
            ),
        )
        val uiState = TelegramChatUiState(
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            messages = messages,
            lastReadOutboxMessageId = 1L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        // Message 1: single reaction pill on bottom-left, timestamp/receipt on bottom-right
        val reply1Bounds = composeRule
            .onNodeWithTag("reply_preview_1", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val pill1Bounds = composeRule
            .onNodeWithTag("reaction_pill_1_👍", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val meta1Bounds = composeRule
            .onNodeWithTag("tg_message_meta_1", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertEquals(reply1Bounds.left, pill1Bounds.left, 2f)
        assertTrue(pill1Bounds.right <= meta1Bounds.left)
        assertEquals(reply1Bounds.right, meta1Bounds.right, 2f)

        // Message 2: wrapped FlowRow of 5 reactions + bottom-right timestamp inside bubble
        val bubble2Bounds = composeRule
            .onNodeWithTag("tg_bubble_2", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val reply2Bounds = composeRule
            .onNodeWithTag("reply_preview_2", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val meta2Bounds = composeRule
            .onNodeWithTag("tg_message_meta_2", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val lastPillBounds = composeRule
            .onNodeWithTag("reaction_pill_2_🤣", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertEquals(reply2Bounds.right, meta2Bounds.right, 2f)
        assertTrue(lastPillBounds.left >= bubble2Bounds.left)
        assertTrue(lastPillBounds.right <= bubble2Bounds.right)
        assertTrue(lastPillBounds.bottom <= bubble2Bounds.bottom)
    }

    @Test
    fun intrinsicSizeMaxSafetyAcrossAllQuotedReplyAndMediaBubbleContentTypes() {
        val photoFile = createTempPngFile()
        val thumbFile = createTempPngFile()
        val mp4File = File.createTempFile("tg_intrinsic_gif_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            val chatId = 701L
            val longMultilineText =
                "First line of a much longer quoted reply response that spans across lines\n" +
                    "Second line with https://example.com/docs?q=1 linkified"
            val messages = listOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Plain short",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Ok",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = true,
                    replyToMessageId = 1L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 1L,
                        senderName = "Alice TG",
                        snippet = "Quoted message with short response",
                    ),
                ),
                TelegramChatMessage(
                    id = 3L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = longMultilineText,
                    timestampEpochMs = 1_735_000_300_000L,
                    isOutgoing = false,
                    replyToMessageId = 2L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 2L,
                        senderName = "Me",
                        snippet = "Ok",
                    ),
                ),
                TelegramChatMessage(
                    id = 4L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Quoted with reactions",
                    timestampEpochMs = 1_735_000_400_000L,
                    isOutgoing = false,
                    replyToMessageId = 3L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 3L,
                        senderName = "Me",
                        snippet = "Parent text",
                    ),
                    reactions = listOf(
                        TelegramReactionCount(emoji = "👍", count = 2, isChosen = true),
                        TelegramReactionCount(emoji = "🔥", count = 1, isChosen = false),
                    ),
                ),
                TelegramChatMessage(
                    id = 5L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Quoted photo caption",
                    timestampEpochMs = 1_735_000_500_000L,
                    isOutgoing = true,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.PHOTO,
                        fileId = 501,
                        localPath = photoFile.absolutePath,
                    ),
                    replyToMessageId = 4L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 4L,
                        senderName = "Alice TG",
                        snippet = "Send photo",
                    ),
                ),
                TelegramChatMessage(
                    id = 6L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Quoted GIF caption",
                    timestampEpochMs = 1_735_000_600_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.ANIMATION,
                        fileId = 502,
                        localPath = mp4File.absolutePath,
                        width = 320,
                        height = 240,
                        thumbnailFileId = 503,
                        thumbnailLocalPath = thumbFile.absolutePath,
                    ),
                    replyToMessageId = 5L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 5L,
                        senderName = "Me",
                        snippet = "Send GIF",
                    ),
                ),
                TelegramChatMessage(
                    id = 7L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Quoted video caption",
                    timestampEpochMs = 1_735_000_700_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.VIDEO,
                        fileId = 504,
                        localPath = mp4File.absolutePath,
                        width = 1280,
                        height = 720,
                        durationSec = 15,
                        thumbnailFileId = 505,
                        thumbnailLocalPath = thumbFile.absolutePath,
                    ),
                    replyToMessageId = 6L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 6L,
                        senderName = "Me",
                        snippet = "Watch video",
                    ),
                ),
                TelegramChatMessage(
                    id = 8L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "Quoted document caption",
                    timestampEpochMs = 1_735_000_800_000L,
                    isOutgoing = true,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.DOCUMENT,
                        fileId = 506,
                        fileName = "specs.pdf",
                        mimeType = "application/pdf",
                        fileSizeBytes = 1024L,
                    ),
                    replyToMessageId = 7L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 7L,
                        senderName = "Alice TG",
                        snippet = "Send specs",
                    ),
                ),
                TelegramChatMessage(
                    id = 9L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Check https://example.com/article",
                    timestampEpochMs = 1_735_000_900_000L,
                    isOutgoing = false,
                    linkPreview = TelegramLinkPreview(
                        url = "https://example.com/article",
                        siteName = "Example",
                        title = "Quoted Link Preview",
                        description = "Detailed link preview description",
                        thumbnailLocalPath = thumbFile.absolutePath,
                    ),
                    replyToMessageId = 8L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 8L,
                        senderName = "Me",
                        snippet = "Got a link?",
                    ),
                ),
                TelegramChatMessage(
                    id = 10L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "[Voice note]",
                    timestampEpochMs = 1_735_001_000_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.VOICE_NOTE,
                        fileId = 507,
                        durationSec = 8,
                    ),
                    replyToMessageId = 9L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 9L,
                        senderName = "Me",
                        snippet = "Voice reply",
                    ),
                ),
                TelegramChatMessage(
                    id = 11L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "[Sticker]",
                    timestampEpochMs = 1_735_001_100_000L,
                    isOutgoing = true,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.STICKER,
                        fileId = 508,
                        localPath = thumbFile.absolutePath,
                        width = 512,
                        height = 512,
                        stickerFormat = TelegramStickerFormat.WEBP,
                        stickerEmoji = "🎉",
                    ),
                    replyToMessageId = 10L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 10L,
                        senderName = "Alice TG",
                        snippet = "Quoted sticker",
                    ),
                ),
                TelegramChatMessage(
                    id = 12L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "🔥",
                    timestampEpochMs = 1_735_001_200_000L,
                    isOutgoing = false,
                    isLargeEmoji = true,
                ),
            )
            val uiState = TelegramChatUiState(
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                messages = messages,
                lastReadOutboxMessageId = 12L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatContent(
                        uiState = uiState,
                        onBack = {},
                        onOpenInTelegram = {},
                        onDraftChange = {},
                        onSend = {},
                        onDismissError = {},
                    )
                }
            }

            // Scroll through every message to ensure all bubble types measure/draw under IntrinsicSize.Max
            for (index in messages.indices) {
                val msg = messages[index]
                val reversedIndex = messages.lastIndex - index
                composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(reversedIndex)
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("tg_message_${msg.id}").assertIsDisplayed()
                composeRule.onNodeWithTag("tg_message_meta_${msg.id}", useUnmergedTree = true).assertIsDisplayed()
                if (msg.replyPreview != null) {
                    val replyBounds = composeRule
                        .onNodeWithTag("reply_preview_${msg.id}", useUnmergedTree = true)
                        .fetchSemanticsNode()
                        .boundsInRoot
                    val metaBounds = composeRule
                        .onNodeWithTag("tg_message_meta_${msg.id}", useUnmergedTree = true)
                        .fetchSemanticsNode()
                        .boundsInRoot
                    assertEquals(replyBounds.right, metaBounds.right, 2f)
                }
            }

            // Verify photo, GIF, and video did not collapse to tiny widths under IntrinsicSize.Max
            composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(messages.lastIndex - 4)
            val photoBounds = composeRule.onNodeWithTag("media_photo_5", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(photoBounds.width > 150f)

            composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(messages.lastIndex - 5)
            val gifBounds = composeRule.onNodeWithTag("media_animation_6", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(gifBounds.width > 150f)

            composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(messages.lastIndex - 6)
            val videoBounds = composeRule.onNodeWithTag("media_video_7", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(videoBounds.width > 150f)
        } finally {
            photoFile.delete()
            thumbFile.delete()
            mp4File.delete()
        }
    }

    @Test
    fun editedMessagesRenderEditedTimestampInInlineAndBottomMetaWhileUneditedOmitEdited() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val originalSetting = Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)
        val originalTz = TimeZone.getDefault()
        val originalLocale = Locale.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            Locale.setDefault(Locale.US)
            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
            val chatId = 701L
            val editedInlineMs = Instant.parse("2026-12-20T13:18:00Z").toEpochMilli()
            val uneditedMs = Instant.parse("2026-12-20T13:19:00Z").toEpochMilli()
            val editedReplyMs = Instant.parse("2026-12-20T13:20:00Z").toEpochMilli()

            val uiState = TelegramChatUiState(
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                lastReadOutboxMessageId = 3L,
                messages = listOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Me",
                        senderUserId = 1001L,
                        text = "Short edit",
                        timestampEpochMs = editedInlineMs,
                        isOutgoing = true,
                        isEdited = true,
                    ),
                    TelegramChatMessage(
                        id = 2L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Unedited message",
                        timestampEpochMs = uneditedMs,
                        isOutgoing = false,
                        isEdited = false,
                    ),
                    TelegramChatMessage(
                        id = 3L,
                        chatId = chatId,
                        senderName = "Me",
                        senderUserId = 1001L,
                        text = "Edited quoted reply with longer content to use bottom metadata row",
                        timestampEpochMs = editedReplyMs,
                        isOutgoing = true,
                        isEdited = true,
                        replyToMessageId = 2L,
                        replyPreview = TelegramReplyPreview(
                            messageId = 2L,
                            senderName = "Alice TG",
                            snippet = "Unedited message",
                        ),
                    ),
                ),
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatContent(
                        uiState = uiState,
                        onBack = {},
                        onOpenInTelegram = {},
                        onDraftChange = {},
                        onSend = {},
                        onDismissError = {},
                    )
                }
            }

            composeRule.onNodeWithText("edited 13:18", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("receipt_read_1", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithText("13:19", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithText("edited 13:19", useUnmergedTree = true)
                    .fetchSemanticsNodes().size,
            )

            composeRule.onNodeWithText("edited 13:20", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("receipt_read_3", useUnmergedTree = true).assertIsDisplayed()

            // Verify quoted-reply bottom-right alignment is preserved for edited messages
            val reply3Bounds = composeRule
                .onNodeWithTag("reply_preview_3", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            val meta3Bounds = composeRule
                .onNodeWithTag("tg_message_meta_3", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
            assertEquals(reply3Bounds.right, meta3Bounds.right, 2f)
        } finally {
            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, originalSetting)
            TimeZone.setDefault(originalTz)
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun tappingMentionOpensResolvableDmOrCopiesUnresolvableMentionWithSnackbar() {
        val groupChatId = -100200L
        val fakeClient = FakeTelegramClient(
            users = mutableMapOf(
                9002L to UserProfile(
                    id = 9002L,
                    firstName = "Alice",
                    lastName = "Smith",
                    username = "alice",
                ),
            ),
        ).apply {
            messagesByChat[groupChatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = groupChatId,
                    senderName = "Bob",
                    senderUserId = 9003L,
                    text = "@alice",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = groupChatId,
                    senderName = "Bob",
                    senderUserId = 9003L,
                    text = "@ghost_user",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = groupChatId,
            title = "Team Chat",
            kind = TelegramChatKind.BASIC_GROUP,
            peerUserId = null,
        )
        val openedChats = mutableListOf<TelegramChatSummary>()
        lateinit var clipboardManager: androidx.compose.ui.platform.ClipboardManager

        composeRule.setContent {
            clipboardManager = LocalClipboardManager.current
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                    onOpenChat = { summary -> openedChats.add(summary) },
                )
            }
        }

        // Tapping @alice resolves her private DM and invokes onOpenChat
        composeRule.onNodeWithText("@alice", useUnmergedTree = true).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            openedChats.isNotEmpty()
        }
        assertEquals(9002L, openedChats.single().chatId)
        assertEquals("Alice Smith", openedChats.single().title)
        assertEquals(TelegramChatKind.PRIVATE, openedChats.single().kind)

        // Tapping @ghost_user cannot resolve a DM, copies @ghost_user, and shows snackbar
        composeRule.onNodeWithText("@ghost_user", useUnmergedTree = true).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Copied @ghost_user")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val clipText = composeRule.runOnIdle { clipboardManager.getText()?.text }
        assertEquals("@ghost_user", clipText)
    }

    @Test
    fun viewModelCallsOpenChatViewMessagesOnInitialAndOlderLoadsCloseChatOnClearedAndSyncsMultiEmojiReactions() {
        val chatId = -100777L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = (1L..60L).map { id ->
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Message $id",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = false,
                )
            }.toMutableList()
        }

        val viewModelStore = ViewModelStore()
        val factory = TelegramChatViewModel.factory(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Team Chat",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        val viewModel = ViewModelProvider(viewModelStore, factory)[TelegramChatViewModel::class.java]
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        assertEquals(listOf(chatId), fakeClient.openedChatIds)
        assertEquals(listOf(chatId to (11L..60L).toList()), fakeClient.viewedMessages)

        // Incoming multi-emoji reaction update (🌭 + 🤣) updates the message in uiState
        val multiEmojiReactions = listOf(
            TelegramReactionCount(
                emoji = "🌭",
                count = 1,
                isChosen = false,
                recentReactorUserIds = listOf(9001L),
                recentReactors = listOf(TelegramReactionSender(9001L, "Alice")),
            ),
            TelegramReactionCount(
                emoji = "🤣",
                count = 2,
                isChosen = true,
                recentReactorUserIds = listOf(9001L, 1001L),
                recentReactors = listOf(
                    TelegramReactionSender(9001L, "Alice"),
                    TelegramReactionSender(1001L, "Test User"),
                ),
            ),
        )
        fakeClient.reactionUpdatesFlow.tryEmit(
            TelegramReactionUpdate(
                chatId = chatId,
                messageId = 55L,
                reactions = multiEmojiReactions,
            ),
        )
        ShadowLooper.idleMainLooper()

        val updatedMsg55 = viewModel.uiState.value.messages.first { it.id == 55L }
        assertEquals(listOf("🌭", "🤣"), updatedMsg55.reactions.map { it.emoji })
        assertEquals(multiEmojiReactions, updatedMsg55.reactions)

        // Load older messages -> calls viewMessages for older page IDs (1L..10L)
        viewModel.loadOlderMessages()
        ShadowLooper.idleMainLooper()

        assertEquals(
            listOf(
                chatId to (11L..60L).toList(),
                chatId to (1L..10L).toList(),
            ),
            fakeClient.viewedMessages,
        )

        // Subsequent refresh does not re-send viewMessages for already-viewed messages
        viewModel.refresh()
        ShadowLooper.idleMainLooper()
        assertEquals(2, fakeClient.viewedMessages.size)

        // Clearing ViewModel calls closeChat(chatId) even after viewModelScope is cancelled
        viewModelStore.clear()
        ShadowLooper.idleMainLooper()
        assertEquals(listOf(chatId), fakeClient.closedChatIds)
    }

    @Test
    fun downloadedVideoTapPlaysInlineAndSupportsMuteAndFullscreenToggle() {
        val thumbFile = createTempPngFile()
        val videoFile = File.createTempFile("tg_inline_vid_", ".mp4").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 0, 0, 24))
        }
        try {
            val chatId = 701L
            val messageId = 42L
            val uiState = TelegramChatUiState(
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                messages = listOf(
                    TelegramChatMessage(
                        id = messageId,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Video]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.VIDEO,
                            fileId = 999,
                            localPath = videoFile.absolutePath,
                            width = 1280,
                            height = 720,
                            durationSec = 14,
                            thumbnailFileId = 998,
                            thumbnailLocalPath = thumbFile.absolutePath,
                        ),
                    ),
                ),
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatContent(
                        uiState = uiState,
                        onBack = {},
                        onOpenInTelegram = {},
                        onDraftChange = {},
                        onSend = {},
                        onDismissError = {},
                    )
                }
            }

            // Initially displays video thumbnail/play overlay, not inline player or lightbox
            composeRule.onNodeWithTag("media_video_$messageId").assertIsDisplayed()
            composeRule.onNodeWithTag("media_video_play_$messageId", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("media_video_inline_player_$messageId", useUnmergedTree = true)
                    .fetchSemanticsNodes().size,
            )
            assertEquals(0, composeRule.onAllNodesWithTag("video_lightbox_dialog").fetchSemanticsNodes().size)

            // Tapping downloaded video plays inline instead of opening VideoLightboxDialog
            composeRule.onNodeWithTag("media_video_$messageId").performClick()
            composeRule.onNodeWithTag("media_video_inline_player_$messageId", useUnmergedTree = true)
                .assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithTag("video_lightbox_dialog").fetchSemanticsNodes().size)

            // Default unmuted when user explicitly taps Play; tapping mute toggles Mute <-> Unmute
            composeRule.onNodeWithContentDescription("Mute video", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("btn_inline_video_mute", useUnmergedTree = true).performClick()
            composeRule.onNodeWithContentDescription("Unmute video", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("btn_inline_video_mute", useUnmergedTree = true).performClick()
            composeRule.onNodeWithContentDescription("Mute video", useUnmergedTree = true).assertIsDisplayed()

            // Tapping inline video surface pauses playback (shows play icon), tapping again resumes
            composeRule.onNodeWithTag("media_video_inline_player_$messageId", useUnmergedTree = true)
                .performClick()
            composeRule.onNodeWithTag("inline_video_paused_icon", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("media_video_inline_player_$messageId", useUnmergedTree = true)
                .performClick()
            assertEquals(
                0,
                composeRule.onAllNodesWithTag("inline_video_paused_icon", useUnmergedTree = true)
                    .fetchSemanticsNodes().size,
            )

            // Tapping fullscreen pauses inline playback and opens VideoLightboxDialog
            composeRule.onNodeWithTag("btn_inline_video_fullscreen", useUnmergedTree = true).performClick()
            composeRule.onNodeWithTag("video_lightbox_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("inline_video_paused_icon", useUnmergedTree = true).assertIsDisplayed()

            // Closing lightbox keeps inline video visible in paused state
            composeRule.onNodeWithTag("btn_close_video_lightbox").performClick()
            assertEquals(0, composeRule.onAllNodesWithTag("video_lightbox_dialog").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("media_video_inline_player_$messageId", useUnmergedTree = true)
                .assertIsDisplayed()
        } finally {
            thumbFile.delete()
            videoFile.delete()
        }
    }

    @Test
    fun floatingScrollToBottomButtonAppearsWhenScrolledUpAndScrollsToNewestMessage() {
        val chatId = 701L
        val messages = (1L..40L).map { id ->
            TelegramChatMessage(
                id = id,
                chatId = chatId,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Scrollable telegram msg $id",
                timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                isOutgoing = id % 2L == 0L,
            )
        }
        val uiState = TelegramChatUiState(
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            messages = messages,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.onNodeWithText("Scrollable telegram msg 40").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("btn_scroll_to_bottom").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(39)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Scrollable telegram msg 1").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Scrollable telegram msg 40").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("btn_scroll_to_bottom").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Scrollable telegram msg 40").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Scrollable telegram msg 40").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("btn_scroll_to_bottom").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun groupChatRendersSenderAvatarOnLastMessageInConsecutiveBurst() {
        val chatId = -100200L
        val uiState = TelegramChatUiState(
            chatId = chatId,
            title = "Core Team",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
            messages = listOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Bob Builder",
                    senderUserId = 8002L,
                    text = "Burst message one",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Bob Builder",
                    senderUserId = 8002L,
                    text = "Burst message two",
                    timestampEpochMs = 1_735_000_110_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 3L,
                    chatId = chatId,
                    senderName = "Bob Builder",
                    senderUserId = 8002L,
                    text = "Burst message three",
                    timestampEpochMs = 1_735_000_120_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 4L,
                    chatId = chatId,
                    senderName = "Carol Ops",
                    senderUserId = 8003L,
                    text = "Single message from Carol",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                ),
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        assertEquals(0, composeRule.onAllNodesWithTag("sender_avatar_1").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("sender_avatar_2").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("sender_avatar_3").assertIsDisplayed()
        composeRule.onNodeWithTag("sender_avatar_4").assertIsDisplayed()
    }

    @Test
    fun viewModelResolvesMissingReplyPreviewsAcrossMergedPagesOnLoadOlderAndRefresh() {
        val chatId = -100778L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = (1L..60L).map { id ->
                TelegramChatMessage(
                    id = id,
                    chatId = chatId,
                    senderName = if (id == 5L) "Alice TG" else "Bob TG",
                    senderUserId = if (id == 5L) 9001L else 9002L,
                    text = if (id == 5L) "Original target 5" else "Message $id",
                    timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                    isOutgoing = false,
                    replyToMessageId = if (id == 55L) 5L else null,
                    replyPreview = null,
                )
            }.toMutableList()
        }

        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Team Chat",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        // Initial page (11..60) does not contain message 5L yet
        val beforeOlderLoad = viewModel.uiState.value.messages.first { it.id == 55L }
        assertEquals(5L, beforeOlderLoad.replyToMessageId)
        assertNull(beforeOlderLoad.replyPreview)

        // Loading older page (1..10) merges message 5L and resolves 55L's replyPreview
        viewModel.loadOlderMessages()
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        val afterOlderLoad = viewModel.uiState.value.messages.first { it.id == 55L }
        assertEquals(
            TelegramReplyPreview(
                messageId = 5L,
                senderName = "Alice TG",
                snippet = "Original target 5",
            ),
            afterOlderLoad.replyPreview,
        )

        // New message 61L arrives in latest page replying to preserved older message 5L without replyPreview
        fakeClient.messagesByChat[chatId]!!.add(
            TelegramChatMessage(
                id = 61L,
                chatId = chatId,
                senderName = "Bob TG",
                senderUserId = 9002L,
                text = "Late reply to 5",
                timestampEpochMs = 1_735_000_061_000L,
                isOutgoing = false,
                replyToMessageId = 5L,
                replyPreview = null,
            ),
        )
        viewModel.refresh()
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        val afterRefresh = viewModel.uiState.value.messages.first { it.id == 61L }
        assertEquals(
            TelegramReplyPreview(
                messageId = 5L,
                senderName = "Alice TG",
                snippet = "Original target 5",
            ),
            afterRefresh.replyPreview,
        )
    }

    @Test
    fun groupChatRendersSenderNameInsideIncomingBubbleAndAboveFramelessWhileHidingGroupedAndOutgoing() {
        val chatId = -100301L
        val uiState = TelegramChatUiState(
            chatId = chatId,
            title = "Design Review",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
            messages = listOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Bob Builder",
                    senderUserId = 8002L,
                    text = "First reply",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    replyToMessageId = 99L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 99L,
                        senderName = "Alice TG",
                        snippet = "Initial question",
                    ),
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Bob Builder",
                    senderUserId = 8002L,
                    text = "Follow-up from Bob",
                    timestampEpochMs = 1_735_000_110_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 3L,
                    chatId = chatId,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "My outgoing message",
                    timestampEpochMs = 1_735_000_120_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 4L,
                    chatId = chatId,
                    senderName = "Carol Ops",
                    senderUserId = 8003L,
                    text = "🔥",
                    timestampEpochMs = 1_735_000_130_000L,
                    isOutgoing = false,
                    isLargeEmoji = true,
                ),
                TelegramChatMessage(
                    id = 5L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Hello everyone",
                    timestampEpochMs = 1_735_000_140_000L,
                    isOutgoing = false,
                ),
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme(themeMode = ThemeMode.DARK) {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        // Non-grouped incoming bubble renders sender name inside ChatBubbleBox above reply quote and body
        composeRule.onNode(
            hasTestTag("sender_name_1") and hasAnyAncestor(hasTestTag("tg_bubble_1")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val sender1Bounds = composeRule
            .onNodeWithTag("sender_name_1", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val bubble1Bounds = composeRule
            .onNodeWithTag("tg_bubble_1", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val reply1Bounds = composeRule
            .onNodeWithTag("reply_preview_1", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val body1Bounds = composeRule
            .onNodeWithText("First reply", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(sender1Bounds.top >= bubble1Bounds.top)
        assertTrue(sender1Bounds.bottom <= bubble1Bounds.bottom)
        assertTrue(sender1Bounds.left >= bubble1Bounds.left)
        assertTrue(sender1Bounds.right <= bubble1Bounds.right)
        assertTrue(sender1Bounds.bottom <= reply1Bounds.top)
        assertTrue(reply1Bounds.bottom <= body1Bounds.top)

        // Grouped follow-up from the same sender and outgoing message do not render sender names
        composeRule.onAllNodesWithTag("sender_name_2", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sender_name_3", useUnmergedTree = true).assertCountEquals(0)

        // Frameless emoji keeps sender name cleanly above the frameless media
        composeRule.onNodeWithTag("sender_name_4", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(
            0,
            composeRule.onAllNodes(
                hasTestTag("sender_name_4") and hasAnyAncestor(hasTestTag("frameless_bubble_4")),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().size,
        )
        val sender4Bounds = composeRule
            .onNodeWithTag("sender_name_4", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val frameless4Bounds = composeRule
            .onNodeWithTag("frameless_bubble_4", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(sender4Bounds.bottom <= frameless4Bounds.top)

        // Subsequent distinct incoming sender renders sender name inside its bubble above body
        composeRule.onNode(
            hasTestTag("sender_name_5") and hasAnyAncestor(hasTestTag("tg_bubble_5")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        val sender5Bounds = composeRule
            .onNodeWithTag("sender_name_5", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val bubble5Bounds = composeRule
            .onNodeWithTag("tg_bubble_5", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val body5Bounds = composeRule
            .onNodeWithText("Hello everyone", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(sender5Bounds.top >= bubble5Bounds.top)
        assertTrue(sender5Bounds.bottom <= body5Bounds.top)
    }

    @Test
    fun groupChatRendersInBubbleSenderNameAndQuotedReplyInLightTheme() {
        val chatId = -100302L
        val uiState = TelegramChatUiState(
            chatId = chatId,
            title = "Light Mode Group",
            kind = TelegramChatKind.BASIC_GROUP,
            peerUserId = null,
            messages = listOf(
                TelegramChatMessage(
                    id = 10L,
                    chatId = chatId,
                    senderName = "Dana QA",
                    senderUserId = 8010L,
                    text = "Looks good in light mode",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                    replyToMessageId = 9L,
                    replyPreview = TelegramReplyPreview(
                        messageId = 9L,
                        senderName = "Eve Dev",
                        snippet = "Check contrast",
                    ),
                ),
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme(
                colorTheme = AppColorTheme.DAYLIGHT_BLUE,
                themeMode = ThemeMode.LIGHT,
            ) {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.onNode(
            hasTestTag("sender_name_10") and hasAnyAncestor(hasTestTag("tg_bubble_10")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("reply_preview_10", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Eve Dev", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Looks good in light mode", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun groupChatTopBarDisplaysRealMemberCountAndSingularPluralFallback() {
        val chatId = -100990L
        val fakeClient = FakeTelegramClient().apply {
            val summary = TelegramChatSummary(
                chatId = chatId,
                title = "Core Team",
                kind = TelegramChatKind.SUPERGROUP,
                memberCount = 4,
            )
            chats.add(summary)
            cachedChatsFlow.value = listOf(summary)
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Core Team",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        assertEquals(4, viewModel.uiState.value.memberCount)
        assertEquals("4 members", viewModel.uiState.value.chatSubtitle)

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Core Team").assertIsDisplayed()
        composeRule.onNodeWithText("4 members").assertIsDisplayed()

        // Update summary to singular member count -> "1 member"
        composeRule.runOnIdle {
            fakeClient.chats.clear()
            fakeClient.chats.add(
                TelegramChatSummary(
                    chatId = chatId,
                    title = "Core Team",
                    kind = TelegramChatKind.SUPERGROUP,
                    memberCount = 1,
                ),
            )
            viewModel.refresh()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.memberCount == 1
        }
        assertEquals("1 member", viewModel.uiState.value.chatSubtitle)
        composeRule.onNodeWithText("1 member").assertIsDisplayed()
    }

    @Test
    fun telegramChatMessagesFormatTimestampsUsingSystem12hOr24hPreference() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val originalSetting = Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)
        val originalTz = TimeZone.getDefault()
        val originalLocale = Locale.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            Locale.setDefault(Locale.US)
            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")

            val eveningMs = Instant.parse("2026-12-19T19:43:00Z").toEpochMilli()
            val uiState = TelegramChatUiState(
                chatId = 701L,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                messages = listOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = 701L,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Evening check-in",
                        timestampEpochMs = eveningMs,
                        isOutgoing = false,
                    ),
                ),
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatContent(
                        uiState = uiState,
                        onBack = {},
                        onOpenInTelegram = {},
                        onDraftChange = {},
                        onSend = {},
                        onDismissError = {},
                    )
                }
            }

            composeRule.onNodeWithText("7:43 PM", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, originalSetting)
            TimeZone.setDefault(originalTz)
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun floatingTopBarShowsInNormalModeSwitchesToContextualTopBarInMultiSelectAndRestoresOnClear() {
        var backClicks = 0
        var openInTelegramClicks = 0
        val chatId = 701L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "First message below floating bar",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            val uiState by viewModel.uiState.collectAsState()
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = { backClicks++ },
                    onOpenInTelegram = { openInTelegramClicks++ },
                    onDraftChange = viewModel::onDraftChange,
                    onSend = viewModel::sendMessage,
                    onDismissError = viewModel::dismissError,
                    onEnterSelectionMode = viewModel::enterSelectionMode,
                    onToggleMessageSelection = viewModel::toggleMessageSelection,
                    onClearSelection = viewModel::clearSelection,
                )
            }
        }

        composeRule.onNodeWithTag("floating_chat_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_tg_chat_back").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_topbar_avatar", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("btn_tg_chat_more").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_multiselect_bar").fetchSemanticsNodes().size)

        val floatingBarBounds = composeRule.onNodeWithTag("floating_chat_top_bar").fetchSemanticsNode().boundsInRoot
        val bubbleBounds = composeRule.onNodeWithTag("tg_bubble_1").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected first bubble top (${bubbleBounds.top}) to clear floating bar bottom (${floatingBarBounds.bottom})",
            bubbleBounds.top >= floatingBarBounds.bottom,
        )

        composeRule.onNodeWithTag("btn_tg_chat_back").performClick()
        composeRule.onNodeWithTag("btn_tg_chat_more").performClick()
        composeRule.onNodeWithTag("menu_tg_chat_overflow").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_tg_open_telegram").assertIsDisplayed().performClick()
        assertEquals(1, backClicks)
        assertEquals(1, openInTelegramClicks)

        // Enter multi-select mode -> solid contextual TopAppBar replaces floating pill bar
        composeRule.onNodeWithText("First message below floating bar").performTouchInput { longClick() }
        composeRule.onNodeWithTag("tg_chat_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("floating_chat_top_bar").fetchSemanticsNodes().size)

        // Clear selection -> floating pill bar returns
        composeRule.onNodeWithTag("btn_tg_multiselect_close").performClick()
        composeRule.onNodeWithTag("floating_chat_top_bar").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_multiselect_bar").fetchSemanticsNodes().size)
    }

    @Test
    fun linkPreviewCardRendersInsideMessageBubbleWithHostFallbackWhenSiteNameBlank() {
        val uiState = TelegramChatUiState(
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            messages = listOf(
                TelegramChatMessage(
                    id = 50L,
                    chatId = 701L,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Check this repo https://www.github.com/org/repo",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    linkPreview = TelegramLinkPreview(
                        url = "https://www.github.com/org/repo",
                        siteName = "",
                        title = "Repo Title",
                        description = "Repo summary",
                        isVideo = false,
                    ),
                ),
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.onNodeWithTag("telegram_link_preview_card", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("github.com", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Repo Title", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Repo summary", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun attachButtonOpensMenuWithTakePhotoPhotoAndDocumentOptionsAndTakePhotoTriggersCallback() {
        var photoPickerCalls = 0
        var takePhotoCalls = 0
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                    onPickPhotoOverride = { photoPickerCalls++ },
                    onTakePhotoOverride = { takePhotoCalls++ },
                )
            }
        }

        assertEquals(0, composeRule.onAllNodesWithTag("attach_menu").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("btn_attach_photo").assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("attach_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("attach_option_camera").assertIsDisplayed()
        composeRule.onNodeWithText("Take Photo").assertIsDisplayed()
        composeRule.onNodeWithTag("attach_menu_photo").assertIsDisplayed()
        composeRule.onNodeWithText("Photo / Video").assertIsDisplayed()
        composeRule.onNodeWithTag("attach_menu_document").assertIsDisplayed()
        composeRule.onNodeWithText("File / Document").assertIsDisplayed()

        composeRule.onNodeWithTag("attach_option_camera").performClick()

        assertEquals(1, takePhotoCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("attach_menu").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("btn_attach_photo").performClick()
        composeRule.onNodeWithTag("attach_menu_photo").performClick()

        assertEquals(1, photoPickerCalls)
        assertEquals(0, composeRule.onAllNodesWithTag("attach_menu").fetchSemanticsNodes().size)
    }

    @Test
    fun selectingFileDocumentCopiesOriginalFilenameAndSendsDocument() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val pdfBytes = "%PDF-1.7\nQuarterly revenue report".toByteArray()
        val sourceFile = File.createTempFile("doc_source_", ".bin")
        sourceFile.writeBytes(pdfBytes)
        val authority = "com.tgspamshield.test.chat.document"
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ): Cursor {
                val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                val cursor = MatrixCursor(cols)
                val row = cols.map { col ->
                    when (col) {
                        OpenableColumns.DISPLAY_NAME -> "quarterly-report.pdf"
                        OpenableColumns.SIZE -> pdfBytes.size.toLong()
                        else -> null
                    }
                }.toTypedArray()
                cursor.addRow(row)
                return cursor
            }

            override fun getType(uri: Uri): String = "application/pdf"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(
                uri: Uri,
                values: ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?,
            ): Int = 0

            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
                ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.apply {
            attachInfo(context, ProviderInfo().apply { this.authority = authority })
        }
        ShadowContentResolver.registerProviderInternal(authority, provider)
        val documentUri = Uri.parse("content://$authority/docs/99")

        var copiedFileToDelete: File? = null
        try {
            val chatId = 701L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "Please send the PDF",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                        onPickDocumentOverride = { onUriPicked ->
                            onUriPicked(documentUri)
                        },
                    )
                }
            }

            composeRule.onNodeWithTag("btn_attach_photo").assertIsDisplayed().performClick()
            composeRule.onNodeWithText("Photo / Video").assertIsDisplayed()
            composeRule.onNodeWithText("File / Document").assertIsDisplayed().performClick()

            assertEquals(0, composeRule.onAllNodesWithTag("attach_menu").fetchSemanticsNodes().size)

            composeRule.waitUntil(timeoutMillis = 5_000) {
                ShadowLooper.idleMainLooper()
                fakeClient.sentDocuments.isNotEmpty()
            }

            val sentRecord = fakeClient.sentDocuments.single()
            assertEquals(chatId, sentRecord.chatId)
            val copiedFile = File(sentRecord.filePath)
            copiedFileToDelete = copiedFile
            assertTrue(copiedFile.exists())
            assertEquals("quarterly-report.pdf", copiedFile.name)
            assertEquals("shared", copiedFile.parentFile?.parentFile?.name)
            assertArrayEquals(pdfBytes, copiedFile.readBytes())

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("quarterly-report.pdf", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("quarterly-report.pdf", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            sourceFile.delete()
            copiedFileToDelete?.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun longPressOutgoingDmShowsMultiselectEditAndEntersPrefilledEditModeAndSaves() {
        val chatId = 701L
        val msgId = 1L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = msgId,
                    chatId = chatId,
                    senderName = "Test User",
                    senderUserId = 1001L,
                    text = "Typo in message",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                    canBeEdited = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Alice TG",
                    senderUserId = 9001L,
                    text = "Incoming reply",
                    timestampEpochMs = 1_735_000_200_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        // Selecting an incoming message does NOT show multi-select edit
        composeRule.onNodeWithText("Incoming reply").performTouchInput { longClick() }
        composeRule.onNodeWithTag("tg_chat_multiselect_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("btn_tg_multiselect_edit").fetchSemanticsNodes().size)

        // Selecting a second message (outgoing) -> 2 Selected -> still no multi-select edit
        composeRule.onNodeWithText("Typo in message").performClick()
        composeRule.onNodeWithText("2 Selected").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("btn_tg_multiselect_edit").fetchSemanticsNodes().size)

        // Deselect incoming message -> 1 Selected (outgoing) -> multi-select edit appears
        composeRule.onNodeWithText("Incoming reply").performClick()
        composeRule.onNodeWithText("1 Selected").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_tg_multiselect_edit").assertIsDisplayed().performClick()

        // Multi-select exited, edit banner shown, composer pre-filled with original text
        assertEquals(0, composeRule.onAllNodesWithTag("tg_chat_multiselect_bar").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("edit_composer_banner").assertIsDisplayed()
        assertEquals("Typo in message", viewModel.uiState.value.draft)

        val fixedText = "Fixed message text"
        composeRule.onNodeWithTag("input_tg_message").performTextReplacement(fixedText)
        composeRule.onNodeWithTag("btn_tg_send").assertIsEnabled().performClick()

        assertTrue(
            fakeClient.editedMessages.contains(
                FakeTelegramClient.EditedMessageRecord(
                    chatId = chatId,
                    messageId = msgId,
                    newText = fixedText,
                ),
            ),
        )
        assertEquals(0, composeRule.onAllNodesWithTag("edit_composer_banner").fetchSemanticsNodes().size)
        composeRule.onNodeWithText(fixedText).assertIsDisplayed()
        composeRule.onNodeWithText("edited ", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun singleTapOutgoingGroupAndCaptionedMediaShowsEditAndUpdatesCaption() {
        val tempFile = createTempPngFile()
        try {
            val chatId = -100555L
            val textMsgId = 1L
            val photoMsgId = 2L
            val fakeClient = FakeTelegramClient().apply {
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = textMsgId,
                        chatId = chatId,
                        senderName = "Test User",
                        senderUserId = 1001L,
                        text = "Group text draft",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = true,
                        canBeEdited = false,
                    ),
                    TelegramChatMessage(
                        id = photoMsgId,
                        chatId = chatId,
                        senderName = "Test User",
                        senderUserId = 1001L,
                        text = "Old photo caption",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = true,
                        isMediaPlaceholder = true,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.PHOTO,
                            fileId = 777,
                            localPath = tempFile.absolutePath,
                        ),
                        canBeEdited = false,
                    ),
                )
            }
            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Core Team",
                kind = TelegramChatKind.BASIC_GROUP,
                peerUserId = null,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatRoute(
                        viewModel = viewModel,
                        onBack = {},
                    )
                }
            }

            // Single-tap outgoing group text message -> Edit button shown
            composeRule.onNodeWithText("Group text draft").performClick()
            composeRule.mainClock.advanceTimeBy(400L)
            composeRule.onNodeWithTag("message_action_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_edit_message").assertIsDisplayed()

            // Dismiss and tap captioned photo message -> Edit button shown and edits caption
            composeRule.runOnIdle { viewModel.closeMessageActions() }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Old photo caption", useUnmergedTree = true).performClick()
            composeRule.mainClock.advanceTimeBy(400L)
            composeRule.onNodeWithTag("message_action_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_edit_message").assertIsDisplayed().performClick()

            composeRule.onNodeWithTag("edit_composer_banner").assertIsDisplayed()
            assertEquals("Old photo caption", viewModel.uiState.value.draft)

            val updatedCaption = "Updated photo caption"
            composeRule.onNodeWithTag("input_tg_message").performTextReplacement(updatedCaption)
            composeRule.onNodeWithTag("btn_tg_send").assertIsEnabled().performClick()

            assertTrue(
                fakeClient.editedMessages.contains(
                    FakeTelegramClient.EditedMessageRecord(
                        chatId = chatId,
                        messageId = photoMsgId,
                        newText = updatedCaption,
                    ),
                ),
            )
            composeRule.onNodeWithText(updatedCaption).assertIsDisplayed()
            composeRule.onNodeWithText("edited ", substring = true, useUnmergedTree = true).assertIsDisplayed()
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun floatingBottomComposerOverlayPositionsNewestMessageAndScrollButtonAbovePill() {
        val chatId = 701L
        val messages = (1L..40L).map { id ->
            TelegramChatMessage(
                id = id,
                chatId = chatId,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "Overlay spacing msg $id",
                timestampEpochMs = 1_735_000_000_000L + id * 1_000L,
                isOutgoing = id % 2L == 0L,
            )
        }
        val uiState = TelegramChatUiState(
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            messages = messages,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }

        composeRule.waitForIdle()
        val listBounds = composeRule.onNodeWithTag("tg_chat_message_list").fetchSemanticsNode().boundsInRoot
        val composerBounds = composeRule.onNodeWithTag("input_tg_message").fetchSemanticsNode().boundsInRoot
        val newestBubbleBounds = composeRule.onNodeWithTag("tg_bubble_40").fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Expected full-bleed LazyColumn bottom (${listBounds.bottom}) to extend behind composer top (${composerBounds.top})",
            listBounds.bottom > composerBounds.top,
        )
        assertTrue(
            "Expected newest message bottom (${newestBubbleBounds.bottom}) to clear composer top (${composerBounds.top})",
            newestBubbleBounds.bottom <= composerBounds.top,
        )

        composeRule.onNodeWithTag("tg_chat_message_list").performScrollToIndex(39)
        composeRule.waitForIdle()

        val scrollButtonBounds = composeRule.onNodeWithTag("btn_scroll_to_bottom").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Expected scroll-to-bottom button bottom (${scrollButtonBounds.bottom}) to clear composer top (${composerBounds.top})",
            scrollButtonBounds.bottom <= composerBounds.top,
        )
    }

    @Test
    fun viewModelResolvesMediaReplyDescriptiveLabelsAndDownloadsMissingReplyThumbnails() {
        val chatId = 702L
        val thumbFileId = 9901
        val thumbFile = createTempPngFile()
        try {
            val fakeClient = FakeTelegramClient().apply {
                downloadableFiles[thumbFileId] = thumbFile.absolutePath
                messagesByChat[chatId] = mutableListOf(
                    TelegramChatMessage(
                        id = 1L,
                        chatId = chatId,
                        senderName = "Alice TG",
                        senderUserId = 9001L,
                        text = "[Media]",
                        timestampEpochMs = 1_735_000_100_000L,
                        isOutgoing = false,
                        media = TelegramMediaInfo(
                            kind = TelegramMediaKind.PHOTO,
                            fileId = thumbFileId,
                            localPath = null,
                        ),
                    ),
                    TelegramChatMessage(
                        id = 2L,
                        chatId = chatId,
                        senderName = "Me",
                        senderUserId = 1001L,
                        text = "Nice shot!",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = true,
                        replyToMessageId = 1L,
                        replyPreview = null,
                    ),
                )
            }

            val viewModel = TelegramChatViewModel(
                telegramClient = fakeClient,
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
            )

            composeRule.waitUntil(timeoutMillis = 5_000) {
                ShadowLooper.idleMainLooper()
                val reply = viewModel.uiState.value.messages.firstOrNull { it.id == 2L }?.replyPreview
                reply?.thumbnailPath == thumbFile.absolutePath
            }

            val resolvedReply = viewModel.uiState.value.messages.first { it.id == 2L }.replyPreview!!
            assertEquals("Photo", resolvedReply.snippet)
            assertEquals(thumbFileId, resolvedReply.thumbnailFileId)
            assertEquals(thumbFile.absolutePath, resolvedReply.thumbnailPath)
            assertTrue(thumbFileId in fakeClient.downloadedFileIds)
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun quotedReplyToPhotoRendersPhotoLabelAndThumbnail() {
        val chatId = 703L
        val thumbFile = createTempPngFile()
        try {
            val uiState = TelegramChatUiState(
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                messages = listOf(
                    TelegramChatMessage(
                        id = 10L,
                        chatId = chatId,
                        senderName = "Me",
                        senderUserId = 1001L,
                        text = "Looks great!",
                        timestampEpochMs = 1_735_000_200_000L,
                        isOutgoing = true,
                        replyToMessageId = 5L,
                        replyPreview = TelegramReplyPreview(
                            messageId = 5L,
                            senderName = "Alice TG",
                            snippet = "Photo",
                            thumbnailPath = thumbFile.absolutePath,
                            thumbnailFileId = 505,
                        ),
                    ),
                ),
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatContent(
                        uiState = uiState,
                        onBack = {},
                        onOpenInTelegram = {},
                        onDraftChange = {},
                        onSend = {},
                        onDismissError = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("reply_preview_thumb_10", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("reply_preview_10", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("reply_preview_thumb_10", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("Photo", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithText("[Media]", useUnmergedTree = true).fetchSemanticsNodes().size)
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun composerReplyBannerToPhotoRendersPhotoLabelAndThumbnail() {
        val chatId = 704L
        val thumbFile = createTempPngFile()
        try {
            val photoMsg = TelegramChatMessage(
                id = 42L,
                chatId = chatId,
                senderName = "Alice TG",
                senderUserId = 9001L,
                text = "[Media]",
                timestampEpochMs = 1_735_000_100_000L,
                isOutgoing = false,
                media = TelegramMediaInfo(
                    kind = TelegramMediaKind.PHOTO,
                    fileId = 4201,
                    localPath = thumbFile.absolutePath,
                ),
            )
            val uiState = TelegramChatUiState(
                chatId = chatId,
                title = "Alice TG",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 9001L,
                messages = listOf(photoMsg),
                replyingTo = photoMsg,
            )

            composeRule.setContent {
                TgSpamShieldTheme {
                    TelegramChatContent(
                        uiState = uiState,
                        onBack = {},
                        onOpenInTelegram = {},
                        onDraftChange = {},
                        onSend = {},
                        onDismissError = {},
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("composer_reply_thumb", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("reply_composer_banner").assertIsDisplayed()
            composeRule.onNodeWithTag("composer_reply_thumb", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("Photo", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithText("[Media]", useUnmergedTree = true).fetchSemanticsNodes().size)
        } finally {
            thumbFile.delete()
        }
    }

    @Test
    fun botInlineKeyboardRendersBeneathMessageTriggersCallbackAlertAndUrlWithoutOpeningActionMenu() {
        val chatId = 850L
        val fakeClient = FakeTelegramClient().apply {
            onlineUserIdsFlow.value = setOf(850L)
            chats.add(
                TelegramChatSummary(
                    chatId = chatId,
                    title = "OrderBot",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 850L,
                    isOnline = false,
                    isBot = true,
                ),
            )
            users[850L] = UserProfile(id = 850L, firstName = "OrderBot", type = UserType.BOT)
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 501L,
                    chatId = chatId,
                    senderName = "OrderBot",
                    senderUserId = 850L,
                    text = "Select an action:",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    inlineKeyboard = listOf(
                        listOf(
                            TelegramInlineKeyboardButton(
                                text = "Confirm",
                                type = TelegramInlineButtonType.Callback("Y29uZmlybQ=="),
                            ),
                            TelegramInlineKeyboardButton(
                                text = "Cancel",
                                type = TelegramInlineButtonType.Callback("Y2FuY2Vs"),
                            ),
                        ),
                        listOf(
                            TelegramInlineKeyboardButton(
                                text = "Open Store",
                                type = TelegramInlineButtonType.Url("https://shop.example.com"),
                            ),
                        ),
                    ),
                ),
            )
            callbackQueryAnswer = TelegramCallbackAnswer(
                text = "Order confirmed!",
                showAlert = true,
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "OrderBot",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 850L,
        )
        val openedUrls = mutableListOf<String>()

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUrlOverride = { url -> openedUrls.add(url) },
                )
            }
        }

        // Bot header displays "bot" subtitle and not "Online"
        composeRule.onNodeWithText("OrderBot").assertIsDisplayed()
        composeRule.onNodeWithText("bot").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Online").fetchSemanticsNodes().size)

        // Multi-row inline keyboard renders beneath the bubble
        composeRule.onNodeWithTag("inline_keyboard_501").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_btn_501_0_0").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_btn_501_0_1").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_btn_501_1_0").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_btn_link_icon_501_1_0", useUnmergedTree = true).assertIsDisplayed()

        val bubbleBottom = composeRule.onNodeWithTag("tg_bubble_501").fetchSemanticsNode().boundsInRoot.bottom
        val keyboardTop = composeRule.onNodeWithTag("inline_keyboard_501").fetchSemanticsNode().boundsInRoot.top
        assertTrue(keyboardTop >= bubbleBottom)

        // Tapping callback button invokes callback query and displays alert dialog (without opening action menu)
        composeRule.onNodeWithTag("inline_btn_501_0_0").performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(FakeTelegramClient.CallbackQueryRecord(chatId, 501L, "Y29uZmlybQ==")),
            fakeClient.callbackQueries,
        )
        composeRule.onNodeWithTag("callback_alert_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Order confirmed!").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_message_actions_dialog").fetchSemanticsNodes().size)

        // Dismiss alert dialog
        composeRule.onNodeWithTag("btn_callback_alert_ok").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("callback_alert_dialog").fetchSemanticsNodes().size)

        // Tapping URL button triggers URL handler
        composeRule.onNodeWithTag("inline_btn_501_1_0").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("https://shop.example.com"), openedUrls)
    }

    @Test
    fun botReplyKeyboardPanelTogglesAndSendsOneTimeMessage() {
        val chatId = 851L
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = chatId,
                    title = "MenuBot",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 851L,
                    isBot = true,
                ),
            )
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 601L,
                    chatId = chatId,
                    senderName = "MenuBot",
                    senderUserId = 851L,
                    text = "Pick an option:",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    replyKeyboard = TelegramReplyKeyboard(
                        rows = listOf(listOf("Status", "Help")),
                        isOneTime = true,
                        placeholder = "Choose command",
                    ),
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "MenuBot",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 851L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("btn_toggle_reply_keyboard").assertIsDisplayed()
        composeRule.onNodeWithTag("reply_keyboard_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("reply_kb_btn_0_0").assertIsDisplayed()
        composeRule.onNodeWithTag("reply_kb_btn_0_1").assertIsDisplayed()

        // Toggle collapse and expand
        composeRule.onNodeWithTag("btn_toggle_reply_keyboard").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("reply_keyboard_panel").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("btn_toggle_reply_keyboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reply_keyboard_panel").assertIsDisplayed()

        // Clicking one-time reply keyboard button sends message and hides panel
        composeRule.onNodeWithTag("reply_kb_btn_0_0").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(chatId to "Status"), fakeClient.sentMessages)
        assertEquals(0, composeRule.onAllNodesWithTag("reply_keyboard_panel").fetchSemanticsNodes().size)
    }

    @Test
    fun selectingGifChipInsertsTrailingSpaceAndPlacesCursorAtEnd() {
        assertQuickBotChipPlacesCursorAtEnd(
            chipTag = "quick_bot_chip_gif",
            expectedPrefix = "@gif ",
            chatId = 900L,
        )
    }

    @Test
    fun selectingPicChipInsertsTrailingSpaceAndPlacesCursorAtEnd() {
        assertQuickBotChipPlacesCursorAtEnd(
            chipTag = "quick_bot_chip_pic",
            expectedPrefix = "@pic ",
            chatId = 901L,
        )
    }

    @Test
    fun selectingVidChipInsertsTrailingSpaceAndPlacesCursorAtEnd() {
        assertQuickBotChipPlacesCursorAtEnd(
            chipTag = "quick_bot_chip_vid",
            expectedPrefix = "@vid ",
            chatId = 902L,
        )
    }

    private fun assertQuickBotChipPlacesCursorAtEnd(
        chipTag: String,
        expectedPrefix: String,
        chatId: Long,
    ) {
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("input_tg_message").performTextInput("@")
        composeRule.onNodeWithTag(chipTag).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(expectedPrefix, viewModel.uiState.value.draft)
        val selectionAfterChip = composeRule.onNodeWithTag("input_tg_message")
            .fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]
        assertEquals(
            TextRange(expectedPrefix.length, expectedPrefix.length),
            selectionAfterChip,
        )

        composeRule.onNodeWithTag("input_tg_message").performTextInput("cat")
        composeRule.waitForIdle()
        assertEquals("${expectedPrefix}cat", viewModel.uiState.value.draft)
    }

    @Test
    fun typingPartialGifPrefixThenTappingGifChipAppendsCatAtEndNotMiddle() {
        val chatId = 950L
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("input_tg_message").performTextInput("@g")
        composeRule.onNodeWithTag("quick_bot_chip_gif").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("@gif ", viewModel.uiState.value.draft)
        val selection = composeRule.onNodeWithTag("input_tg_message")
            .fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]
        assertEquals(TextRange(5, 5), selection)

        composeRule.onNodeWithTag("input_tg_message").performTextInput("cat")
        composeRule.waitForIdle()
        assertEquals("@gif cat", viewModel.uiState.value.draft)
    }

    @Test
    fun selectingMentionSuggestionInsertsSingleTrailingSpaceAndPlacesCursorAtEnd() {
        val chatId = 951L
        val fakeClient = FakeTelegramClient().apply {
            mentionSuggestionsByChat[chatId] = listOf(
                TelegramMentionSuggestion(
                    userId = 2001L,
                    username = "alice_tg",
                    displayName = "Alice TG",
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Core Team",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("input_tg_message").performTextInput("@al")
        composeRule.runOnIdle {
            ShadowLooper.idleMainLooper(250, TimeUnit.MILLISECONDS)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("mention_row_alice_tg")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("mention_row_alice_tg").performClick()
        composeRule.waitForIdle()

        assertEquals("@alice_tg ", viewModel.uiState.value.draft)
        val selection = composeRule.onNodeWithTag("input_tg_message")
            .fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]
        assertEquals(TextRange(10, 10), selection)

        composeRule.onNodeWithTag("input_tg_message").performTextInput("hi")
        composeRule.waitForIdle()
        assertEquals("@alice_tg hi", viewModel.uiState.value.draft)
    }

    @Test
    fun swipeLeftOnTelegramMessageTriggersReplyBannerAndDisabledInMultiSelect() {
        val chatId = 952L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 88L,
                    chatId = chatId,
                    senderName = "Alice",
                    text = "Swipe me to reply",
                    timestampEpochMs = 1_735_000_000_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 952L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }

        composeRule.waitForIdle()

        // Swipe left on message 88 -> triggers reply banner
        composeRule.onNodeWithTag("tg_bubble_88").performTouchInput {
            down(centerRight - Offset(12.dp.toPx(), 0f))
            moveBy(Offset(-80.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reply_composer_banner").assertIsDisplayed()
        assertEquals(88L, viewModel.uiState.value.replyingTo?.id)

        // Cancel reply, enter multi-select mode, and verify swipe-to-reply is disabled
        composeRule.onNodeWithTag("btn_cancel_reply").performClick()
        composeRule.waitForIdle()
        assertNull(viewModel.uiState.value.replyingTo)

        viewModel.enterSelectionMode(88L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tg_bubble_88").performTouchInput {
            down(centerRight - Offset(12.dp.toPx(), 0f))
            moveBy(Offset(-80.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        assertNull(viewModel.uiState.value.replyingTo)
    }

    @Test
    fun inChatSearchOpensSearchesNavigatesAndClosesWithBackHandler() {
        val chatId = 953L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice",
                    text = "Hello old message",
                    timestampEpochMs = 1_735_000_001_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Me",
                    text = "Middle unrelated text",
                    timestampEpochMs = 1_735_000_002_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 3L,
                    chatId = chatId,
                    senderName = "Alice",
                    text = "Hello newest message",
                    timestampEpochMs = 1_735_000_003_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 953L,
        )
        var backCalls = 0
        lateinit var backDispatcher: OnBackPressedDispatcher

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = { backCalls++ },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_tg_chat_more").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("menu_tg_chat_search").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("in_chat_search_bar").assertIsDisplayed()

        composeRule.onNodeWithTag("input_in_chat_search").performTextInput("hello")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("text_search_match_count").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_search_next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2 / 2").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_search_next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 / 2").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_search_close").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("in_chat_search_bar").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("floating_chat_top_bar").assertIsDisplayed()

        // Re-open search and verify BackHandler closes search without exiting chat
        composeRule.onNodeWithTag("btn_tg_chat_more").performClick()
        composeRule.onNodeWithTag("menu_tg_chat_search").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("in_chat_search_bar").assertIsDisplayed()

        composeRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("in_chat_search_bar").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)
    }

    @Test
    fun pinnedMessageBannerVisibleJumpsUnpinsAndActionMenuPinsMessage() {
        val chatId = 954L
        val messages = (1L..25L).map { id ->
            TelegramChatMessage(
                id = id,
                chatId = chatId,
                senderName = if (id % 2L == 0L) "Me" else "Alice",
                text = "Message #$id",
                timestampEpochMs = 1_735_000_000_000L + id * 1000L,
                isOutgoing = id % 2L == 0L,
                isPinned = id == 1L,
            )
        }.toMutableList()
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = messages
            pinnedMessageByChat[chatId] = TelegramPinnedMessage(
                messageId = 1L,
                senderName = "Alice",
                snippet = "Message #1",
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 954L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pinned_message_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Pinned Message").assertIsDisplayed()
        composeRule.onNodeWithText("Message #1").assertIsDisplayed()

        // Tap banner -> jumps to older message 1
        composeRule.onNodeWithTag("pinned_message_banner").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tg_message_1").assertIsDisplayed()

        // Tap X to unpin
        composeRule.onNodeWithTag("btn_unpin_message").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("pinned_message_banner").fetchSemanticsNodes().size)
        assertEquals(listOf(chatId to 1L), fakeClient.unpinChatMessageCalls)

        // Scroll back to bottom (newest message 25) and pin via action menu
        composeRule.onNodeWithTag("btn_scroll_to_bottom").performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tg_bubble_25").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("message_action_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("action_pin_message").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pin_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_pin_for_both").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(Triple(chatId, 25L, false)), fakeClient.pinChatMessageCalls)
        assertEquals(listOf(false), fakeClient.pinChatMessageOnlyForSelfCalls)
        composeRule.onNodeWithTag("pinned_message_banner").assertIsDisplayed()
        composeRule.onNode(
            hasText("Message #25") and hasAnyAncestor(hasTestTag("pinned_message_banner")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }

    @Test
    fun longPressSendOpensScheduleMessageDialogSelectsPresetAndConfirms() {
        val chatId = 955L
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 955L,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("input_tg_message").performTextInput("Scheduled check-in")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_tg_send").performTouchInput { longClick() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_message_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_preset_30m").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_preset_tomorrow").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_preset_1h").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_confirm_schedule").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithTag("schedule_message_dialog").fetchSemanticsNodes().size)
        assertEquals("", viewModel.uiState.value.draft)
        assertEquals(1, fakeClient.scheduledTextMessages.size)
        assertEquals("Scheduled check-in", fakeClient.scheduledTextMessages.single().text)
    }

    @Test
    fun voiceRecordingBarRendersTimerCancelSendAndVoiceMessageBubbleRendersPlayerControls() {
        var isRecording by mutableStateOf(false)
        var startClicks = 0
        var cancelClicks = 0
        var sendClicks = 0

        val uiState = TelegramChatUiState(
            chatId = 960L,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 960L,
            messages = listOf(
                TelegramChatMessage(
                    id = 301L,
                    chatId = 960L,
                    senderName = "Alice",
                    senderUserId = 960L,
                    text = "[Voice note]",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                    isMediaPlaceholder = true,
                    media = TelegramMediaInfo(
                        kind = TelegramMediaKind.VOICE_NOTE,
                        fileId = 7001,
                        localPath = "/tmp/voice_301.ogg",
                        durationSec = 18,
                        waveformBars = listOf(0.2f, 0.6f, 0.9f, 0.4f),
                    ),
                ),
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                    isRecordingVoice = isRecording,
                    voiceRecordingElapsedSec = 5,
                    voiceRecordingAmplitudes = listOf(0.3f, 0.7f, 0.5f),
                    onStartVoiceRecord = {
                        startClicks++
                        isRecording = true
                    },
                    onCancelVoiceRecord = {
                        cancelClicks++
                        isRecording = false
                    },
                    onSendVoiceRecord = {
                        sendClicks++
                        isRecording = false
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // Voice message bubble renders inline player controls
        composeRule.onNodeWithTag("btn_voice_play_301", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("slider_voice_301", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("text_voice_duration_301", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("0:00 / 0:18", useUnmergedTree = true).assertIsDisplayed()

        // Mic button shown when draft is empty -> clicking starts recording bar
        composeRule.onNodeWithTag("btn_voice_record").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, startClicks)

        composeRule.onNodeWithTag("voice_recording_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("text_voice_rec_timer", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("0:05", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("btn_voice_cancel", useUnmergedTree = true).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, cancelClicks)
        assertEquals(0, composeRule.onAllNodesWithTag("voice_recording_bar").fetchSemanticsNodes().size)

        // Start again and tap Send
        composeRule.onNodeWithTag("btn_voice_record").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_voice_send", useUnmergedTree = true).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, sendClicks)
        assertEquals(0, composeRule.onAllNodesWithTag("voice_recording_bar").fetchSemanticsNodes().size)
    }

    @Test
    fun scheduledMessagesBannerOpensSheetAndSupportsSendNowCancelAndBackHandler() {
        val chatId = 961L
        val fakeClient = FakeTelegramClient().apply {
            scheduledMessagesByChat[chatId] = mutableListOf(
                TelegramScheduledMessage(
                    messageId = 801L,
                    text = "First reminder",
                    sendDateEpochSec = 1_800_000_000,
                ),
                TelegramScheduledMessage(
                    messageId = 802L,
                    text = "Second reminder",
                    sendDateEpochSec = 1_800_003_600,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 961L,
        )
        var backCalls = 0
        lateinit var backDispatcher: OnBackPressedDispatcher

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = { backCalls++ },
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.scheduledMessages.size == 2
        }
        composeRule.waitForIdle()

        // 2+ scheduled messages -> summary banner
        composeRule.onNodeWithTag("scheduled_messages_banner").assertIsDisplayed()
        composeRule.onNodeWithText("2 scheduled messages — Tap to view").assertIsDisplayed()

        // Tap banner -> opens scheduled_messages_sheet
        composeRule.onNodeWithTag("scheduled_messages_banner").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scheduled_messages_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("First reminder").assertIsDisplayed()
        composeRule.onNodeWithText("Second reminder").assertIsDisplayed()

        // BackHandler dismisses sheet without navigating away
        composeRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("scheduled_messages_sheet").fetchSemanticsNodes().size)
        assertEquals(0, backCalls)

        // Re-open sheet and cancel first message
        composeRule.onNodeWithTag("scheduled_messages_banner").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_scheduled_cancel_801").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.scheduledMessages.size == 1
        }
        composeRule.waitForIdle()
        assertEquals(listOf(chatId to 801L), fakeClient.cancelledScheduledMessages)

        // Dismiss sheet and verify 1-message banner text includes formatted time + snippet
        composeRule.onNodeWithTag("btn_close_scheduled_sheet").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scheduled_messages_banner").assertIsDisplayed()
        composeRule.onNode(
            hasText("Scheduled for ", substring = true) and
                hasText("Second reminder", substring = true) and
                hasAnyAncestor(hasTestTag("scheduled_messages_banner")),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        // Re-open sheet and tap Send Now on remaining message
        composeRule.onNodeWithTag("scheduled_messages_banner").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_scheduled_send_now_802").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.scheduledMessages.isEmpty()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(chatId to 802L), fakeClient.sentScheduledMessagesNow)
        assertEquals(0, composeRule.onAllNodesWithTag("scheduled_messages_sheet").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("scheduled_messages_banner").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Second reminder").assertIsDisplayed()
    }

    @Test
    fun serviceMessageRendersAsCenteredPillInsteadOfChatBubble() {
        val uiState = TelegramChatUiState(
            chatId = 962L,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 962L,
            messages = listOf(
                TelegramChatMessage(
                    id = 401L,
                    chatId = 962L,
                    senderName = "Me",
                    senderUserId = 1001L,
                    text = "You pinned a message",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = true,
                    isServiceMessage = true,
                ),
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatContent(
                    uiState = uiState,
                    onBack = {},
                    onOpenInTelegram = {},
                    onDraftChange = {},
                    onSend = {},
                    onDismissError = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("service_message_401").assertIsDisplayed()
        composeRule.onNodeWithText("You pinned a message").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tg_bubble_401", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun dmPinShowsConfirmationDialogWithSelfAndBothOptionsWhileGroupPinsDirectly() {
        val dmChatId = 963L
        val dmClient = FakeTelegramClient().apply {
            messagesByChat[dmChatId] = mutableListOf(
                TelegramChatMessage(
                    id = 10L,
                    chatId = dmChatId,
                    senderName = "Alice",
                    senderUserId = 963L,
                    text = "Pin me in DM",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val dmViewModel = TelegramChatViewModel(
            telegramClient = dmClient,
            chatId = dmChatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 963L,
        )

        var useGroup by mutableStateOf(false)
        val groupChatId = -100964L
        val groupClient = FakeTelegramClient().apply {
            messagesByChat[groupChatId] = mutableListOf(
                TelegramChatMessage(
                    id = 20L,
                    chatId = groupChatId,
                    senderName = "Bob",
                    senderUserId = 964L,
                    text = "Pin me in group",
                    timestampEpochMs = 1_735_000_100_000L,
                    isOutgoing = false,
                ),
            )
        }
        val groupViewModel = TelegramChatViewModel(
            telegramClient = groupClient,
            chatId = groupChatId,
            title = "Dev Group",
            kind = TelegramChatKind.SUPERGROUP,
            peerUserId = null,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = if (useGroup) groupViewModel else dmViewModel,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        // 1. DM: Tap Pin -> shows pin_confirm_dialog -> Cancel does not pin
        composeRule.onNodeWithTag("tg_bubble_10").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("action_pin_message").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pin_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Pin message").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Do you want to pin this message for yourself only or for Alice too?",
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("btn_pin_cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("pin_confirm_dialog").fetchSemanticsNodes().size)
        assertTrue(dmClient.pinChatMessageCalls.isEmpty())

        // 2. DM: Tap Pin -> Pin for me only -> onlyForSelf = true
        composeRule.onNodeWithTag("tg_bubble_10").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("action_pin_message").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_pin_for_self").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(Triple(dmChatId, 10L, false)), dmClient.pinChatMessageCalls)
        assertEquals(listOf(true), dmClient.pinChatMessageOnlyForSelfCalls)

        // 3. Group: Tap Pin -> pins directly with onlyForSelf = false without confirmation dialog
        useGroup = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tg_bubble_20").performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("action_pin_message").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("pin_confirm_dialog").fetchSemanticsNodes().size)
        assertEquals(listOf(Triple(groupChatId, 20L, false)), groupClient.pinChatMessageCalls)
        assertEquals(listOf(false), groupClient.pinChatMessageOnlyForSelfCalls)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun telegramChatTopBarToggleMuteUpdatesClientAndShowsSnackbar() {
        val chatId = 716L
        val fakeClient = FakeTelegramClient().apply {
            chats += TelegramChatSummary(
                chatId = chatId,
                title = "Alice",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = chatId,
                isMuted = false,
            )
            cachedChatsFlow.value = chats.toList()
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = chatId,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_tg_chat_more").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("menu_tg_toggle_mute").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertTrue(viewModel.uiState.value.isMuted)
        assertEquals(listOf(chatId to true), fakeClient.chatMutedCalls)
        composeRule.onNodeWithText("Notifications muted").assertIsDisplayed()

        composeRule.onNodeWithTag("btn_tg_chat_more").performClick()
        composeRule.onNodeWithTag("menu_tg_toggle_mute").performClick()
        composeRule.waitForIdle()

        assertFalse(viewModel.uiState.value.isMuted)
        assertEquals(listOf(chatId to true, chatId to false), fakeClient.chatMutedCalls)
        composeRule.onNodeWithText("Notifications unmuted").assertIsDisplayed()
    }

    @Test
    fun topBarRendersTypingAndLastSeenSubtitlesLive() {
        val chatId = 980L
        val peerUserId = 980L
        val nowSec = (System.currentTimeMillis() / 1000L).toInt()
        val fakeClient = FakeTelegramClient().apply {
            setUserPresence(peerUserId, TelegramUserPresence.Offline(nowSec - 300))
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Remy",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = peerUserId,
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                TelegramChatRoute(
                    viewModel = viewModel,
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("text_chat_subtitle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("last seen 5m ago").assertIsDisplayed()

        fakeClient.setActiveChatAction(
            chatId = chatId,
            senderUserId = peerUserId,
            senderName = "Remy",
            action = TelegramChatActionType.TYPING,
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("typing…").assertIsDisplayed()

        fakeClient.clearActiveChatAction(chatId)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("last seen 5m ago").assertIsDisplayed()
    }
}

