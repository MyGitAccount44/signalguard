package com.tgspamshield.ui.common

import android.graphics.Bitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.tgspamshield.PendingSharePayload
import com.tgspamshield.SharedMediaItem
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeSmsStore
import com.tgspamshield.fakes.FakeTelegramClient
import com.tgspamshield.ui.sms.SmsThreadViewModel
import com.tgspamshield.ui.telegram.LocalBitmapCache
import com.tgspamshield.ui.telegram.TelegramChatViewModel
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ShareTargetPickerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        LocalBitmapCache.clear()
    }

    @After
    fun tearDown() {
        LocalBitmapCache.clear()
    }

    @Test
    fun shareTargetPickerRendersHeaderPreviewSearchFiltersAndHandlesCallbacks() {
        val selectedTelegram = mutableListOf<Long>()
        val selectedSms = mutableListOf<Pair<Long, String>>()
        var dismissed = 0

        val telegramTargets = listOf(
            ShareTarget.Telegram(
                chatId = 701L,
                title = "Alice TG",
                lastMessagePreview = "See you soon",
                lastMessageEpochMs = 1_735_000_200_000L,
            ),
            ShareTarget.Telegram(
                chatId = -100702L,
                title = "Weekend Crew",
                kind = TelegramChatKind.SUPERGROUP,
                lastMessagePreview = "Photo from hike",
                lastMessageEpochMs = 1_735_000_100_000L,
            ),
        )
        val smsTargets = listOf(
            ShareTarget.Sms(
                threadId = 55L,
                address = "+15550100",
                title = "Alex Neighbor",
                lastMessagePreview = "Pick up milk",
                dateEpochMs = 1_735_000_150_000L,
            ),
            ShareTarget.Sms(
                threadId = 56L,
                address = "+15559999",
                title = "+15559999",
                lastMessagePreview = "Delivery code",
                dateEpochMs = 1_735_000_050_000L,
            ),
        )

        composeRule.setContent {
            TgSpamShieldTheme {
                ShareTargetPickerDialog(
                    payload = PendingSharePayload(
                        text = "https://example.com/shared-link",
                        mimeType = "text/plain",
                    ),
                    telegramTargets = telegramTargets,
                    smsTargets = smsTargets,
                    onSelectTelegram = { selectedTelegram += it },
                    onSelectSms = { threadId, address -> selectedSms += threadId to address },
                    onDismiss = { dismissed += 1 },
                )
            }
        }

        composeRule.onNodeWithTag("share_target_picker").assertIsDisplayed()
        composeRule.onNodeWithText("Share to…").assertIsDisplayed()
        composeRule.onNodeWithTag("share_payload_preview").assertIsDisplayed()
        composeRule.onNodeWithText("https://example.com/shared-link").assertIsDisplayed()

        composeRule.onNodeWithText("Alice TG").assertIsDisplayed()
        composeRule.onNodeWithText("Weekend Crew").assertIsDisplayed()
        composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()
        composeRule.onNodeWithText("+15559999").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Telegram", useUnmergedTree = true).assertCountEquals(4)
        composeRule.onAllNodesWithContentDescription("SMS", useUnmergedTree = true).assertCountEquals(4)

        // Search filters case-insensitively across both Telegram and SMS
        composeRule.onNodeWithTag("share_target_search").performTextInput("al")
        composeRule.onNodeWithText("Alice TG").assertIsDisplayed()
        composeRule.onNodeWithText("Alex Neighbor").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("share_target_tg_-100702").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("share_target_sms_56").fetchSemanticsNodes().size)

        // Clicking Telegram target invokes callback
        composeRule.onNodeWithTag("share_target_tg_701").performClick()
        assertEquals(listOf(701L), selectedTelegram)

        // Search by SMS phone number address
        composeRule.onNodeWithTag("share_target_search").performTextReplacement("9999")
        composeRule.onNodeWithTag("share_target_sms_56").assertIsDisplayed().performClick()
        assertEquals(listOf(56L to "+15559999"), selectedSms)

        // Clear search and verify dismiss button
        composeRule.onNodeWithTag("btn_clear_share_search").performClick()
        composeRule.onNodeWithText("Weekend Crew").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_close_share_picker").performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun shareTargetPickerDisplaysPhotoPreviewBadge() {
        val tempPng = File.createTempFile("share_picker_img_", ".png")
        tempPng.deleteOnExit()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            tempPng.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
        } finally {
            bitmap.recycle()
        }

        composeRule.setContent {
            TgSpamShieldTheme {
                ShareTargetPickerDialog(
                    payload = PendingSharePayload(
                        text = "Caption text",
                        mediaFilePath = tempPng.absolutePath,
                        mimeType = "image/png",
                    ),
                    telegramTargets = listOf(
                        ShareTarget.Telegram(chatId = 1L, title = "Bob"),
                    ),
                    smsTargets = emptyList(),
                    onSelectTelegram = {},
                    onSelectSms = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("share_preview_thumbnail").assertIsDisplayed()
        composeRule.onNodeWithText("Photo").assertIsDisplayed()
        composeRule.onNodeWithText("Caption text").assertIsDisplayed()
    }

    @Test
    fun shareTargetPickerDisplaysGifPreviewBadge() {
        val tempGif = File.createTempFile("share_picker_anim_", ".gif")
        tempGif.deleteOnExit()
        tempGif.writeBytes("GIF89a\u0001\u0000\u0001\u0000\u0000\u0000\u0000;".toByteArray())

        composeRule.setContent {
            TgSpamShieldTheme {
                ShareTargetPickerDialog(
                    payload = PendingSharePayload(
                        mediaFilePath = tempGif.absolutePath,
                        mimeType = "image/gif",
                    ),
                    telegramTargets = listOf(
                        ShareTarget.Telegram(chatId = 1L, title = "Bob"),
                    ),
                    smsTargets = emptyList(),
                    onSelectTelegram = {},
                    onSelectSms = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("share_preview_thumbnail").assertIsDisplayed()
        composeRule.onNodeWithText("GIF").assertIsDisplayed()
    }

    @Test
    fun telegramChatViewModelPrefillsAndStagesSharedContentIdempotently() {
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 701L,
            title = "Alice TG",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 9001L,
            initialDraft = "Initial shared link",
            initialPhotoPath = "/tmp/shared_1.jpg",
            initialShareNonce = 1L,
        )

        assertEquals("Initial shared link", viewModel.uiState.value.draft)
        assertEquals("/tmp/shared_1.jpg", viewModel.uiState.value.pendingPhotoPath)

        // Re-applying the same shareNonce is a no-op after user clears media
        viewModel.clearPendingPhoto()
        viewModel.stageSharedContent(
            text = "Initial shared link",
            mediaFilePath = "/tmp/shared_1.jpg",
            shareNonce = 1L,
        )
        assertEquals(null, viewModel.uiState.value.pendingPhotoPath)

        // New shareNonce stages new shared content
        viewModel.stageSharedContent(
            text = "Updated caption",
            mediaFilePath = "/tmp/shared_2.gif",
            shareNonce = 2L,
        )
        assertEquals("Updated caption", viewModel.uiState.value.draft)
        assertEquals("/tmp/shared_2.gif", viewModel.uiState.value.pendingPhotoPath)
    }

    @Test
    fun smsThreadViewModelPrefillsAndStagesSharedContentIdempotently() {
        val fakeSmsStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 55L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Hi",
                    dateEpochMs = 1_735_000_000_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeSmsStore,
            initialThreadId = 55L,
            initialAddress = "+15550100",
            initialDraft = "Shared SMS caption",
            initialMediaPath = "/tmp/shared_1.gif",
            initialMediaMimeType = "image/gif",
            initialShareNonce = 10L,
        )

        assertEquals("Shared SMS caption", viewModel.uiState.value.draft)
        assertEquals("/tmp/shared_1.gif", viewModel.uiState.value.stagedMediaPath)
        assertEquals("image/gif", viewModel.uiState.value.stagedMediaMimeType)

        // Re-applying same shareNonce after clearing does not re-stage
        viewModel.clearStagedMedia()
        viewModel.stageSharedContent(
            text = "Shared SMS caption",
            mediaFilePath = "/tmp/shared_1.gif",
            mimeType = "image/gif",
            shareNonce = 10L,
        )
        assertEquals(null, viewModel.uiState.value.stagedMediaPath)

        // New shareNonce stages new media & text
        viewModel.stageSharedContent(
            text = "Second share",
            mediaFilePath = "/tmp/shared_2.png",
            mimeType = "image/png",
            shareNonce = 11L,
        )
        assertEquals("Second share", viewModel.uiState.value.draft)
        assertEquals("/tmp/shared_2.png", viewModel.uiState.value.stagedMediaPath)
        assertEquals("image/png", viewModel.uiState.value.stagedMediaMimeType)
    }

    @Test
    fun shareTargetPickerDisplaysDocumentPreviewAndFiltersTargetsToTelegramOnly() {
        val tempApk = File.createTempFile("signalguard-v1.5.0_", ".apk")
        tempApk.deleteOnExit()
        tempApk.writeBytes(ByteArray(2048))

        composeRule.setContent {
            TgSpamShieldTheme {
                ShareTargetPickerDialog(
                    payload = PendingSharePayload(
                        mediaFilePath = tempApk.absolutePath,
                        mimeType = "application/vnd.android.package-archive",
                        fileName = "signalguard-v1.5.0.apk",
                        fileSizeBytes = 2048L,
                    ),
                    telegramTargets = listOf(
                        ShareTarget.Telegram(chatId = 701L, title = "Alice TG"),
                        ShareTarget.Telegram(
                            chatId = -100702L,
                            title = "Weekend Crew",
                            kind = TelegramChatKind.SUPERGROUP,
                        ),
                    ),
                    smsTargets = listOf(
                        ShareTarget.Sms(threadId = 55L, address = "+15550100", title = "Alex Neighbor"),
                        ShareTarget.Sms(threadId = 56L, address = "+15559999", title = "+15559999"),
                    ),
                    onSelectTelegram = {},
                    onSelectSms = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("share_preview_document_icon").assertIsDisplayed()
        composeRule.onNodeWithText("signalguard-v1.5.0.apk").assertIsDisplayed()
        composeRule.onNodeWithText("2.0 KB").assertIsDisplayed()
        composeRule.onNodeWithText("Files & APKs can be shared to Telegram chats").assertIsDisplayed()

        composeRule.onNodeWithTag("share_target_tg_701").assertIsDisplayed()
        composeRule.onNodeWithTag("share_target_tg_-100702").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("share_target_sms_55").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("share_target_sms_56").fetchSemanticsNodes().size)
    }

    @Test
    fun shareTargetPickerKeepsBothTelegramAndSmsForImages() {
        val tempPng = File.createTempFile("share_picker_img_both_", ".png")
        tempPng.deleteOnExit()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            tempPng.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
        } finally {
            bitmap.recycle()
        }

        composeRule.setContent {
            TgSpamShieldTheme {
                ShareTargetPickerDialog(
                    payload = PendingSharePayload(
                        mediaFilePath = tempPng.absolutePath,
                        mimeType = "image/png",
                    ),
                    telegramTargets = listOf(
                        ShareTarget.Telegram(chatId = 701L, title = "Alice TG"),
                    ),
                    smsTargets = listOf(
                        ShareTarget.Sms(threadId = 55L, address = "+15550100", title = "Alex Neighbor"),
                    ),
                    onSelectTelegram = {},
                    onSelectSms = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("share_target_tg_701").assertIsDisplayed()
        composeRule.onNodeWithTag("share_target_sms_55").assertIsDisplayed()
    }

    @Test
    fun shareTargetPickerDisplaysMultiPhotoCountAndKeepsBothTargets() {
        val tempPng = File.createTempFile("share_picker_multi_", ".png")
        tempPng.deleteOnExit()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        try {
            tempPng.outputStream().use { out ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
        } finally {
            bitmap.recycle()
        }

        composeRule.setContent {
            TgSpamShieldTheme {
                ShareTargetPickerDialog(
                    payload = PendingSharePayload(
                        text = "Holiday snaps",
                        mediaFilePath = tempPng.absolutePath,
                        mimeType = "image/png",
                        mediaItems = listOf(
                            SharedMediaItem(tempPng.absolutePath, "image/png"),
                            SharedMediaItem(tempPng.absolutePath, "image/png"),
                            SharedMediaItem(tempPng.absolutePath, "image/png"),
                        ),
                    ),
                    telegramTargets = listOf(
                        ShareTarget.Telegram(chatId = 701L, title = "Alice TG"),
                    ),
                    smsTargets = listOf(
                        ShareTarget.Sms(threadId = 55L, address = "+15550100", title = "Alex Neighbor"),
                    ),
                    onSelectTelegram = {},
                    onSelectSms = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("share_preview_multi_count").assertIsDisplayed()
        composeRule.onNodeWithText("3 photos").assertIsDisplayed()
        composeRule.onNodeWithText("Holiday snaps").assertIsDisplayed()
        composeRule.onNodeWithTag("share_target_tg_701").assertIsDisplayed()
        composeRule.onNodeWithTag("share_target_sms_55").assertIsDisplayed()
    }

    @Test
    fun shareTargetPickerDisplaysMultiFileCountAndFiltersSmsWhenNonImagesPresent() {
        composeRule.setContent {
            TgSpamShieldTheme {
                ShareTargetPickerDialog(
                    payload = PendingSharePayload(
                        mediaFilePath = "/tmp/doc1.pdf",
                        mimeType = "application/pdf",
                        mediaItems = listOf(
                            SharedMediaItem("/tmp/img1.jpg", "image/jpeg"),
                            SharedMediaItem("/tmp/doc1.pdf", "application/pdf"),
                        ),
                    ),
                    telegramTargets = listOf(
                        ShareTarget.Telegram(chatId = 701L, title = "Alice TG"),
                    ),
                    smsTargets = listOf(
                        ShareTarget.Sms(threadId = 55L, address = "+15550100", title = "Alex Neighbor"),
                    ),
                    onSelectTelegram = {},
                    onSelectSms = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("share_preview_multi_count").assertIsDisplayed()
        composeRule.onNodeWithText("2 files").assertIsDisplayed()
        composeRule.onNodeWithText("Files & APKs can be shared to Telegram chats").assertIsDisplayed()
        composeRule.onNodeWithTag("share_target_tg_701").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("share_target_sms_55").fetchSemanticsNodes().size)
    }
}
