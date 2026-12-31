package com.tgspamshield.ui.telegram

import com.tgspamshield.SharedMediaItem
import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatActionType
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramPinnedMessage
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
import com.tgspamshield.domain.messaging.TelegramScheduledMessage
import com.tgspamshield.domain.messaging.TelegramStickerFormat
import com.tgspamshield.domain.messaging.TelegramStickerItem
import com.tgspamshield.domain.messaging.TelegramStickerPackSummary
import com.tgspamshield.domain.messaging.TelegramUserPresence
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.domain.repository.InMemoryDraftRepository
import com.tgspamshield.fakes.FakeTelegramClient
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TelegramChatViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun inlineCallbackButtonTracksLoadingShowsToastAlertUrlAndErrors() = runTest {
        val fakeClient = FakeTelegramClient()
        val gate = CompletableDeferred<Unit>()
        fakeClient.callbackQueryGate = gate
        fakeClient.callbackQueryAnswer = TelegramCallbackAnswer(
            text = "Saved!",
            showAlert = false,
            url = "https://example.com/done",
        )

        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 900L,
            title = "ShopBot",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 900L,
        )

        val effects = mutableListOf<TelegramChatEffect>()
        val collectJob = backgroundScope.launch(testDispatcher) {
            viewModel.effects.toList(effects)
        }

        val callbackBtn = TelegramInlineKeyboardButton(
            text = "Save",
            type = TelegramInlineButtonType.Callback("c2F2ZQ=="),
        )
        viewModel.onInlineButtonClick(messageId = 10L, rowIndex = 0, colIndex = 1, button = callbackBtn)
        assertEquals("10:0:1", viewModel.uiState.value.loadingInlineButtonKey)

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.loadingInlineButtonKey)
        assertEquals("Saved!", viewModel.uiState.value.statusMessage)
        assertNull(viewModel.uiState.value.callbackAlertText)
        assertEquals(listOf(TelegramChatEffect.OpenUrl("https://example.com/done")), effects)
        assertEquals(
            listOf(FakeTelegramClient.CallbackQueryRecord(900L, 10L, "c2F2ZQ==")),
            fakeClient.callbackQueries,
        )

        // Alert response
        fakeClient.callbackQueryGate = null
        fakeClient.callbackQueryAnswer = TelegramCallbackAnswer(
            text = "Are you sure?",
            showAlert = true,
            url = "",
        )
        viewModel.onInlineButtonClick(messageId = 10L, rowIndex = 1, colIndex = 0, button = callbackBtn)
        advanceUntilIdle()

        assertEquals("Are you sure?", viewModel.uiState.value.callbackAlertText)
        viewModel.dismissCallbackAlert()
        assertNull(viewModel.uiState.value.callbackAlertText)

        // Failure response
        fakeClient.failNextCallbackQuery = IllegalStateException("Callback timeout")
        viewModel.onInlineButtonClick(messageId = 10L, rowIndex = 0, colIndex = 0, button = callbackBtn)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.loadingInlineButtonKey)
        assertEquals("Callback timeout", viewModel.uiState.value.statusMessage)
        collectJob.cancel()
    }

    @Test
    fun inlineUrlWebAppCopyAndSwitchInlineButtonsTriggerExpectedEffects() = runTest {
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 901L,
            title = "UtilityBot",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 901L,
        )

        val effects = mutableListOf<TelegramChatEffect>()
        val collectJob = backgroundScope.launch(testDispatcher) {
            viewModel.effects.toList(effects)
        }

        viewModel.onInlineButtonClick(
            messageId = 1L,
            rowIndex = 0,
            colIndex = 0,
            button = TelegramInlineKeyboardButton("Open Link", TelegramInlineButtonType.Url("https://tg.dev")),
        )
        viewModel.onInlineButtonClick(
            messageId = 1L,
            rowIndex = 0,
            colIndex = 1,
            button = TelegramInlineKeyboardButton("Mini App", TelegramInlineButtonType.WebApp("https://app.tg.dev")),
        )
        viewModel.onInlineButtonClick(
            messageId = 1L,
            rowIndex = 1,
            colIndex = 0,
            button = TelegramInlineKeyboardButton("Copy Code", TelegramInlineButtonType.CopyText("CODE-42")),
        )
        viewModel.onInlineButtonClick(
            messageId = 1L,
            rowIndex = 1,
            colIndex = 1,
            button = TelegramInlineKeyboardButton(
                "Search",
                TelegramInlineButtonType.SwitchInline("cats ", inCurrentChat = true),
            ),
        )
        advanceUntilIdle()

        assertEquals(
            listOf(
                TelegramChatEffect.OpenUrl("https://tg.dev"),
                TelegramChatEffect.OpenUrl("https://app.tg.dev"),
                TelegramChatEffect.CopyToClipboard("CODE-42"),
            ),
            effects,
        )
        assertEquals("Copied to clipboard", viewModel.uiState.value.statusMessage)
        assertEquals("cats ", viewModel.uiState.value.draft)
        collectJob.cancel()
    }

    @Test
    fun replyKeyboardDerivationToggleOneTimeAndRemovalLifecycle() = runTest {
        val keyboard1 = TelegramReplyKeyboard(
            rows = listOf(listOf("Yes", "No")),
            isOneTime = true,
            placeholder = "Pick one",
        )
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[902L] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = 902L,
                    senderName = "Bot",
                    senderUserId = 902L,
                    text = "Confirm?",
                    timestampEpochMs = 1_700_000_100_000L,
                    isOutgoing = false,
                    replyKeyboard = keyboard1,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 902L,
            title = "PollBot",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 902L,
        )
        advanceUntilIdle()

        assertEquals(keyboard1, viewModel.uiState.value.activeReplyKeyboard)
        assertTrue(viewModel.uiState.value.isReplyKeyboardVisible)

        viewModel.toggleReplyKeyboard()
        assertFalse(viewModel.uiState.value.isReplyKeyboardVisible)
        viewModel.toggleReplyKeyboard()
        assertTrue(viewModel.uiState.value.isReplyKeyboardVisible)

        // Clicking one-time reply button sends message and hides keyboard (and keeps hidden after refresh)
        viewModel.onReplyKeyboardButtonClick("Yes")
        advanceUntilIdle()
        assertEquals(listOf(902L to "Yes"), fakeClient.sentMessages)
        assertFalse(viewModel.uiState.value.isReplyKeyboardVisible)

        // Incoming message with removesReplyKeyboard clears activeReplyKeyboard
        fakeClient.messagesByChat[902L]!!.add(
            TelegramChatMessage(
                id = 3L,
                chatId = 902L,
                senderName = "Bot",
                senderUserId = 902L,
                text = "Done!",
                timestampEpochMs = 1_700_000_200_000L,
                isOutgoing = false,
                removesReplyKeyboard = true,
            ),
        )
        fakeClient.chatUpdatesFlow.tryEmit(902L)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.activeReplyKeyboard)
        assertFalse(viewModel.uiState.value.isReplyKeyboardVisible)
    }

    @Test
    fun botChatSummarySetsBotSubtitleAndSuppressesOnlineIndicator() = runTest {
        val fakeClient = FakeTelegramClient().apply {
            onlineUserIdsFlow.value = setOf(903L)
            chats.add(
                TelegramChatSummary(
                    chatId = 903L,
                    title = "WeatherBot",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 903L,
                    isOnline = false,
                    isBot = true,
                ),
            )
            users[903L] = UserProfile(
                id = 903L,
                firstName = "WeatherBot",
                type = UserType.BOT,
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 903L,
            title = "WeatherBot",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 903L,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isBot)
        assertEquals("bot", viewModel.uiState.value.chatSubtitle)
        assertFalse(viewModel.uiState.value.isPeerOnline)
    }

    @Test
    fun sendPhotoMessagesSendsAlbumClearsComposerAndReplyAndRefreshesChat() = runTest {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[905L] = mutableListOf(
                TelegramChatMessage(
                    id = 10L,
                    chatId = 905L,
                    senderName = "Alice",
                    senderUserId = 905L,
                    text = "Send pics",
                    timestampEpochMs = 1_700_000_000_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 905L,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 905L,
        )
        advanceUntilIdle()

        val replyTarget = viewModel.uiState.value.messages.single()
        viewModel.startReply(replyTarget)
        viewModel.onDraftChange("  Weekend photos  ")

        viewModel.sendPhotoMessages(listOf("/tmp/p1.jpg", "/tmp/p2.jpg", "/tmp/p3.jpg"))
        advanceUntilIdle()

        assertEquals(
            listOf(
                FakeTelegramClient.SentPhotoAlbumRecord(
                    chatId = 905L,
                    filePaths = listOf("/tmp/p1.jpg", "/tmp/p2.jpg", "/tmp/p3.jpg"),
                    caption = "Weekend photos",
                    replyToMessageId = 10L,
                ),
            ),
            fakeClient.sentPhotoAlbums,
        )
        assertTrue(fakeClient.sentPhotos.isEmpty())
        assertEquals("", viewModel.uiState.value.draft)
        assertNull(viewModel.uiState.value.replyingTo)
        assertNull(viewModel.uiState.value.pendingPhotoPath)
        assertFalse(viewModel.uiState.value.isSending)
        assertNull(viewModel.uiState.value.errorMessage)
        assertEquals(1, viewModel.uiState.value.scrollToBottomNonce)
        assertEquals(4, viewModel.uiState.value.messages.size)
    }

    @Test
    fun sendPhotoMessagesSingleDelegatesToSendPhotoMessageAndEmptyIsNoOp() = runTest {
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 906L,
            title = "Bob",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 906L,
        )
        advanceUntilIdle()

        viewModel.sendPhotoMessages(emptyList())
        advanceUntilIdle()
        assertTrue(fakeClient.sentPhotos.isEmpty())
        assertTrue(fakeClient.sentPhotoAlbums.isEmpty())
        assertEquals(0, viewModel.uiState.value.scrollToBottomNonce)

        viewModel.onDraftChange("Single shot")
        viewModel.sendPhotoMessages(listOf("/tmp/solo.jpg"))
        advanceUntilIdle()

        assertEquals(
            listOf(
                FakeTelegramClient.SentPhotoRecord(
                    chatId = 906L,
                    localFilePath = "/tmp/solo.jpg",
                    caption = "Single shot",
                    replyToMessageId = null,
                ),
            ),
            fakeClient.sentPhotos,
        )
        assertTrue(fakeClient.sentPhotoAlbums.isEmpty())
        assertEquals("", viewModel.uiState.value.draft)
        assertEquals(1, viewModel.uiState.value.scrollToBottomNonce)
    }

    @Test
    fun sendPhotoMessagesPreservesDraftAndReportsErrorOnAlbumFailure() = runTest {
        val fakeClient = FakeTelegramClient().apply {
            failNextSendPhotoAlbum = IllegalStateException("Upload failed")
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 907L,
            title = "Carol",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 907L,
        )
        advanceUntilIdle()

        viewModel.onDraftChange("Keep this caption")
        viewModel.sendPhotoMessages(listOf("/tmp/1.jpg", "/tmp/2.jpg"))
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSending)
        assertEquals("Keep this caption", viewModel.uiState.value.draft)
        assertEquals("Upload failed", viewModel.uiState.value.errorMessage)
        assertEquals(0, viewModel.uiState.value.scrollToBottomNonce)
    }

    @Test
    fun applySharedMultipleMediaDispatchesImagesAsAlbumAndNonImagesAsDocuments() = runTest {
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 908L,
            title = "Dave",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 908L,
        )
        advanceUntilIdle()

        viewModel.applySharedMultipleMedia(
            items = listOf(
                SharedMediaItem(filePath = "/tmp/img1.jpg", mimeType = "image/jpeg"),
                SharedMediaItem(filePath = "/tmp/img2.png", mimeType = "image/png"),
                SharedMediaItem(filePath = "/tmp/notes.pdf", mimeType = "application/pdf"),
            ),
            caption = "Mixed batch",
            shareNonce = 5L,
        )
        advanceUntilIdle()

        assertEquals(
            listOf(
                FakeTelegramClient.SentPhotoAlbumRecord(
                    chatId = 908L,
                    filePaths = listOf("/tmp/img1.jpg", "/tmp/img2.png"),
                    caption = "Mixed batch",
                    replyToMessageId = null,
                ),
            ),
            fakeClient.sentPhotoAlbums,
        )
        assertEquals(
            listOf(
                FakeTelegramClient.SentDocumentRecord(
                    chatId = 908L,
                    filePath = "/tmp/notes.pdf",
                    caption = "",
                    replyToMessageId = 0L,
                ),
            ),
            fakeClient.sentDocuments,
        )

        // Idempotent on same shareNonce
        viewModel.applySharedMultipleMedia(
            items = listOf(
                SharedMediaItem(filePath = "/tmp/img3.jpg", mimeType = "image/jpeg"),
                SharedMediaItem(filePath = "/tmp/img4.jpg", mimeType = "image/jpeg"),
            ),
            caption = "Duplicate",
            shareNonce = 5L,
        )
        advanceUntilIdle()
        assertEquals(1, fakeClient.sentPhotoAlbums.size)
    }

    @Test
    fun loadStickerPacksAndLoadStickerSetHydrateStickersAndGuardRedundantReloads() = runTest {
        val recentItem = TelegramStickerItem(
            stickerFileId = 7001,
            thumbnailFileId = 7002,
            localPath = null,
            thumbnailLocalPath = null,
            emoji = "😎",
            setId = 10L,
        )
        val pack1Sticker = TelegramStickerItem(
            stickerFileId = 7101,
            thumbnailFileId = 7102,
            localPath = null,
            thumbnailLocalPath = null,
            emoji = "🐸",
            setId = 10L,
        )
        val pack4Sticker = TelegramStickerItem(
            stickerFileId = 7401,
            thumbnailFileId = 7402,
            localPath = null,
            thumbnailLocalPath = null,
            emoji = "🔥",
            setId = 40L,
        )
        val fakeClient = FakeTelegramClient().apply {
            recentStickers.add(recentItem)
            installedStickerPacks.addAll(
                listOf(
                    TelegramStickerPackSummary(10L, "pepefrog", "pepefrog", 8010, null, 7102, null),
                    TelegramStickerPackSummary(20L, "cats", "cats", 8020, null, null, null),
                    TelegramStickerPackSummary(30L, "dogs", "dogs", 8030, null, null, null),
                    TelegramStickerPackSummary(40L, "fire", "fire", 8040, null, null, null),
                ),
            )
            stickerSetsById[10L] = installedStickerPacks[0].copy(stickers = listOf(pack1Sticker))
            stickerSetsById[20L] = installedStickerPacks[1]
            stickerSetsById[30L] = installedStickerPacks[2]
            stickerSetsById[40L] = installedStickerPacks[3].copy(stickers = listOf(pack4Sticker))
            downloadableFiles[7002] = "/cache/recent_7002.webp"
            downloadableFiles[7102] = "/cache/pack1_7102.webp"
            downloadableFiles[7402] = "/cache/pack4_7402.webp"
        }

        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 909L,
            title = "Eve",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 909L,
        )
        advanceUntilIdle()

        viewModel.loadStickerPacks()
        advanceUntilIdle()

        assertEquals(1, fakeClient.getRecentStickersCalls)
        assertEquals(1, fakeClient.getInstalledStickerSetsCalls)
        assertEquals(1, viewModel.uiState.value.recentStickers.size)
        assertEquals(4, viewModel.uiState.value.installedStickerPacks.size)
        // First 3 packs are preloaded immediately
        assertEquals(listOf(10L, 20L, 30L), fakeClient.getStickerSetCalls)
        assertEquals("/cache/recent_7002.webp", viewModel.uiState.value.downloadedPaths[7002])
        assertEquals("/cache/pack1_7102.webp", viewModel.uiState.value.downloadedPaths[7102])

        // Second call is guarded while already loaded
        viewModel.loadStickerPacks()
        advanceUntilIdle()
        assertEquals(1, fakeClient.getRecentStickersCalls)

        // Switching to pack 4 lazy-loads it and downloads its thumbnails
        viewModel.loadStickerSet(40L)
        advanceUntilIdle()
        assertEquals(listOf(10L, 20L, 30L, 40L), fakeClient.getStickerSetCalls)
        assertEquals(listOf(pack4Sticker.copy(thumbnailLocalPath = "/cache/pack4_7402.webp")), viewModel.uiState.value.loadedStickerSets[40L])

        // Already loaded pack is not fetched again
        viewModel.loadStickerSet(40L)
        advanceUntilIdle()
        assertEquals(4, fakeClient.getStickerSetCalls.size)
    }

    @Test
    fun sendStickerDispatchesToClientClearsReplyAndScrollsToBottom() = runTest {
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[910L] = mutableListOf(
                TelegramChatMessage(
                    id = 55L,
                    chatId = 910L,
                    senderName = "Frank",
                    senderUserId = 910L,
                    text = "Send me a sticker!",
                    timestampEpochMs = 1_700_000_000_000L,
                    isOutgoing = false,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 910L,
            title = "Frank",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 910L,
        )
        advanceUntilIdle()

        viewModel.startReply(viewModel.uiState.value.messages.single())
        assertEquals(55L, viewModel.uiState.value.replyingTo?.id)

        val sticker = TelegramStickerItem(
            stickerFileId = 9901,
            thumbnailFileId = 9900,
            localPath = null,
            thumbnailLocalPath = null,
            emoji = "🎉",
            width = 512,
            height = 512,
            format = TelegramStickerFormat.WEBP,
            setId = 12L,
        )
        viewModel.sendSticker(sticker)
        advanceUntilIdle()

        assertEquals(
            listOf(
                FakeTelegramClient.SentStickerRecord(
                    chatId = 910L,
                    stickerFileId = 9901,
                    width = 512,
                    height = 512,
                    emoji = "🎉",
                    replyToMessageId = 55L,
                ),
            ),
            fakeClient.sentStickers,
        )
        assertNull(viewModel.uiState.value.replyingTo)
        assertFalse(viewModel.uiState.value.isSending)
        assertEquals(1, viewModel.uiState.value.scrollToBottomNonce)
    }

    @Test
    fun draftRestoredOnInitSavedDebouncedAndClearedOnSend() = runTest {
        val chatId = 500L
        val draftKey = DraftRepository.telegramKey(chatId)
        val draftRepo = InMemoryDraftRepository(
            initialDrafts = mapOf(draftKey to "Restored TG draft"),
        )
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 500L,
            draftRepository = draftRepo,
        )
        advanceUntilIdle()

        assertEquals("Restored TG draft", viewModel.uiState.value.draft)

        viewModel.onDraftTextChanged("Updated unsent message")
        advanceTimeBy(150L)
        assertEquals("Restored TG draft", draftRepo.drafts.value[draftKey])

        advanceTimeBy(200L)
        assertEquals("Updated unsent message", draftRepo.drafts.value[draftKey])

        viewModel.sendMessage()
        advanceUntilIdle()

        assertEquals("", viewModel.uiState.value.draft)
        assertNull(draftRepo.drafts.value[draftKey])
    }

    @Test
    fun editModeDoesNotOverwriteUnsentDraftAndCancelRestoresIt() = runTest {
        val chatId = 501L
        val draftKey = DraftRepository.telegramKey(chatId)
        val draftRepo = InMemoryDraftRepository(
            initialDrafts = mapOf(draftKey to "Keep unsent draft"),
        )
        val existingMsg = TelegramChatMessage(
            id = 77L,
            chatId = chatId,
            senderName = "Me",
            text = "Original sent text",
            timestampEpochMs = 1_735_000_000_000L,
            isOutgoing = true,
            canBeEdited = true,
        )
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(existingMsg)
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Bob",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 501L,
            draftRepository = draftRepo,
        )
        advanceUntilIdle()

        assertEquals("Keep unsent draft", viewModel.uiState.value.draft)

        viewModel.startEdit(existingMsg)
        assertEquals("Original sent text", viewModel.uiState.value.draft)

        viewModel.onDraftChange("Edited sent text")
        advanceTimeBy(500L)
        assertEquals("Keep unsent draft", draftRepo.drafts.value[draftKey])

        viewModel.cancelEdit()
        assertEquals("Keep unsent draft", viewModel.uiState.value.draft)
        assertNull(viewModel.uiState.value.editingMessage)
    }

    @Test
    fun inChatSearchNavigationAndWrapAround() = runTest {
        val chatId = 610L
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(
                TelegramChatMessage(
                    id = 1L,
                    chatId = chatId,
                    senderName = "Alice",
                    text = "First alpha note",
                    timestampEpochMs = 1_735_000_001_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 2L,
                    chatId = chatId,
                    senderName = "Me",
                    text = "Unrelated",
                    timestampEpochMs = 1_735_000_002_000L,
                    isOutgoing = true,
                ),
                TelegramChatMessage(
                    id = 3L,
                    chatId = chatId,
                    senderName = "Alice",
                    text = "Second ALPHA note",
                    timestampEpochMs = 1_735_000_003_000L,
                    isOutgoing = false,
                ),
                TelegramChatMessage(
                    id = 4L,
                    chatId = chatId,
                    senderName = "Me",
                    text = "Third alpha note",
                    timestampEpochMs = 1_735_000_004_000L,
                    isOutgoing = true,
                ),
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 610L,
        )
        advanceUntilIdle()

        viewModel.openSearch()
        assertTrue(viewModel.uiState.value.isSearchOpen)

        viewModel.onSearchQueryChange("alpha")
        assertEquals(listOf(4L, 3L, 1L), viewModel.uiState.value.searchMatchIds)
        assertEquals(0, viewModel.uiState.value.activeSearchMatchIndex)

        viewModel.nextSearchMatch()
        assertEquals(1, viewModel.uiState.value.activeSearchMatchIndex)

        viewModel.nextSearchMatch()
        assertEquals(2, viewModel.uiState.value.activeSearchMatchIndex)

        // Wrap around forward: 2 -> 0
        viewModel.nextSearchMatch()
        assertEquals(0, viewModel.uiState.value.activeSearchMatchIndex)

        // Wrap around backward: 0 -> 2
        viewModel.prevSearchMatch()
        assertEquals(2, viewModel.uiState.value.activeSearchMatchIndex)

        viewModel.closeSearch()
        assertFalse(viewModel.uiState.value.isSearchOpen)
        assertEquals("", viewModel.uiState.value.searchQuery)
        assertEquals(emptyList<Long>(), viewModel.uiState.value.searchMatchIds)
        assertEquals(-1, viewModel.uiState.value.activeSearchMatchIndex)
    }

    @Test
    fun pinAndUnpinMessageUpdatesPinnedBannerState() = runTest {
        val chatId = 611L
        val msg1 = TelegramChatMessage(
            id = 10L,
            chatId = chatId,
            senderName = "Alice",
            text = "Important agenda",
            timestampEpochMs = 1_735_000_001_000L,
            isOutgoing = false,
        )
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(msg1)
            pinnedMessageByChat[chatId] = TelegramPinnedMessage(
                messageId = 10L,
                senderName = "Alice",
                snippet = "Important agenda",
            )
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 611L,
        )
        advanceUntilIdle()

        assertEquals(
            TelegramPinnedMessage(10L, "Alice", "Important agenda"),
            viewModel.uiState.value.pinnedMessage,
        )

        viewModel.unpinMessage(10L)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.pinnedMessage)
        assertEquals(listOf(chatId to 10L), fakeClient.unpinChatMessageCalls)

        viewModel.pinMessage(10L)
        advanceUntilIdle()
        assertEquals(10L, viewModel.uiState.value.pinnedMessage?.messageId)
        assertEquals(listOf(Triple(chatId, 10L, false)), fakeClient.pinChatMessageCalls)
    }

    @Test
    fun sendScheduledMessageClearsDraftAndReplyAndSetsStatus() = runTest {
        val chatId = 612L
        val draftKey = DraftRepository.telegramKey(chatId)
        val draftRepo = InMemoryDraftRepository(
            initialDrafts = mapOf(draftKey to "Initial draft"),
        )
        val replyTarget = TelegramChatMessage(
            id = 5L,
            chatId = chatId,
            senderName = "Alice",
            text = "Ping me later",
            timestampEpochMs = 1_735_000_001_000L,
            isOutgoing = false,
        )
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(replyTarget)
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 612L,
            draftRepository = draftRepo,
        )
        advanceUntilIdle()

        viewModel.startReply(replyTarget)
        viewModel.onDraftChange("Reminder for tomorrow")
        advanceTimeBy(400L)
        viewModel.sendScheduledMessage(sendDateEpochSec = 1_800_000_000)
        advanceUntilIdle()

        assertEquals("", viewModel.uiState.value.draft)
        assertNull(viewModel.uiState.value.replyingTo)
        assertNull(draftRepo.drafts.value[draftKey])
        assertTrue(viewModel.uiState.value.statusMessage?.startsWith("Message scheduled for ") == true)
        assertEquals(
            listOf(
                FakeTelegramClient.ScheduledTextMessageRecord(
                    chatId = chatId,
                    text = "Reminder for tomorrow",
                    sendDateEpochSec = 1_800_000_000,
                    replyToMessageId = 5L,
                ),
            ),
            fakeClient.scheduledTextMessages,
        )
    }

    @Test
    fun sendVoiceNoteSendsMessageClearsReplyRefreshesAndTriggersScroll() = runTest {
        val chatId = 613L
        val replyTarget = TelegramChatMessage(
            id = 9L,
            chatId = chatId,
            senderName = "Alice",
            text = "Send me a voice note",
            timestampEpochMs = 1_735_000_001_000L,
            isOutgoing = false,
        )
        val fakeClient = FakeTelegramClient().apply {
            messagesByChat[chatId] = mutableListOf(replyTarget)
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 613L,
        )
        advanceUntilIdle()

        val initialScrollNonce = viewModel.uiState.value.scrollToBottomNonce
        viewModel.startReply(replyTarget)
        assertEquals(replyTarget, viewModel.uiState.value.replyingTo)

        val waveform = byteArrayOf(0x10, 0x20, 0x30)
        viewModel.sendVoiceNote(
            filePath = "/cache/voice/test.ogg",
            durationSec = 6,
            waveform = waveform,
        )
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.replyingTo)
        assertFalse(viewModel.uiState.value.isSending)
        assertNull(viewModel.uiState.value.errorMessage)
        assertEquals(initialScrollNonce + 1, viewModel.uiState.value.scrollToBottomNonce)
        assertEquals(
            listOf(
                FakeTelegramClient.SentVoiceNoteRecord(
                    chatId = chatId,
                    filePath = "/cache/voice/test.ogg",
                    durationSec = 6,
                    waveform = waveform,
                    replyToMessageId = 9L,
                ),
            ),
            fakeClient.sentVoiceNotes,
        )
        assertEquals(2, viewModel.uiState.value.messages.size)
        assertEquals(6, viewModel.uiState.value.messages.last().media?.durationSec)

        fakeClient.failNextSendVoiceNote = IllegalStateException("Upload failed")
        viewModel.sendVoiceNote(
            filePath = "/cache/voice/fail.ogg",
            durationSec = 3,
        )
        advanceUntilIdle()
        assertEquals("Upload failed", viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSending)
    }

    @Test
    fun scheduledMessagesRefreshOnSendCancelAndSendNow() = runTest {
        val chatId = 614L
        val existingScheduled = TelegramScheduledMessage(
            messageId = 50L,
            text = "Morning standup",
            sendDateEpochSec = 1_800_000_100,
        )
        val fakeClient = FakeTelegramClient().apply {
            scheduledMessagesByChat[chatId] = mutableListOf(existingScheduled)
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 614L,
        )
        advanceUntilIdle()

        assertEquals(listOf(existingScheduled), viewModel.uiState.value.scheduledMessages)

        // Scheduling a new message immediately refreshes scheduledMessages
        viewModel.onDraftChange("Afternoon sync")
        viewModel.sendScheduledMessage(sendDateEpochSec = 1_800_003_600)
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.scheduledMessages.size)
        val secondScheduled = viewModel.uiState.value.scheduledMessages.last()
        assertEquals("Afternoon sync", secondScheduled.text)

        // Cancel first scheduled message
        viewModel.cancelScheduledMessage(50L)
        advanceUntilIdle()
        assertEquals(listOf(chatId to 50L), fakeClient.cancelledScheduledMessages)
        assertEquals(1, viewModel.uiState.value.scheduledMessages.size)
        assertEquals("Afternoon sync", viewModel.uiState.value.scheduledMessages.single().text)

        // Send remaining scheduled message now -> clears scheduled list & refreshes chat messages
        viewModel.sendScheduledMessageNow(secondScheduled.messageId)
        advanceUntilIdle()
        assertEquals(listOf(chatId to secondScheduled.messageId), fakeClient.sentScheduledMessagesNow)
        assertTrue(viewModel.uiState.value.scheduledMessages.isEmpty())
        assertTrue(viewModel.uiState.value.messages.any { it.text == "Afternoon sync" })
    }

    @Test
    fun toggleMuteCallsSetChatMutedUpdatesIsMutedAndStatusMessage() = runTest {
        val chatId = 715L
        val fakeClient = FakeTelegramClient().apply {
            chats += TelegramChatSummary(
                chatId = chatId,
                title = "Bob",
                kind = TelegramChatKind.PRIVATE,
                peerUserId = 715L,
                isMuted = false,
            )
            cachedChatsFlow.value = chats.toList()
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Bob",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 715L,
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isMuted)

        viewModel.toggleMute()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isMuted)
        assertEquals("Notifications muted", viewModel.uiState.value.statusMessage)
        assertEquals(listOf(chatId to true), fakeClient.chatMutedCalls)

        viewModel.toggleMute()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isMuted)
        assertEquals("Notifications unmuted", viewModel.uiState.value.statusMessage)
        assertEquals(listOf(chatId to true, chatId to false), fakeClient.chatMutedCalls)
    }

    @Test
    fun headerSubtitlePrioritizesTypingActionOverPresenceBotAndMemberCount() = runTest {
        val nowMs = 1_713_000_000_000L
        val nowSec = nowMs / 1000L
        val chatId = 801L
        val peerUserId = 801L
        val fakeClient = FakeTelegramClient().apply {
            setUserPresence(peerUserId, TelegramUserPresence.Offline((nowSec - 300L).toInt()))
        }
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Remy",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = peerUserId,
            nowEpochMs = { nowMs },
            zoneId = ZoneOffset.UTC,
        )
        advanceUntilIdle()

        // Offline DM peer -> last seen 5m ago
        assertEquals("last seen 5m ago", viewModel.uiState.value.chatSubtitle)
        assertFalse(viewModel.uiState.value.isPeerOnline)

        // Peer comes online -> Online
        fakeClient.setUserPresence(peerUserId, TelegramUserPresence.Online)
        advanceUntilIdle()
        assertEquals("Online", viewModel.uiState.value.chatSubtitle)
        assertTrue(viewModel.uiState.value.isPeerOnline)

        // Typing action overrides Online
        fakeClient.setActiveChatAction(
            chatId = chatId,
            senderUserId = peerUserId,
            senderName = "Remy",
            action = TelegramChatActionType.TYPING,
        )
        advanceUntilIdle()
        assertEquals("typing…", viewModel.uiState.value.chatSubtitle)

        // Clearing action restores Online
        fakeClient.clearActiveChatAction(chatId)
        advanceUntilIdle()
        assertEquals("Online", viewModel.uiState.value.chatSubtitle)

        // Bot chat shows "bot" when idle, and "typing…" when bot is typing
        val botChatId = 802L
        fakeClient.users[botChatId] = UserProfile(
            id = botChatId,
            firstName = "HelperBot",
            type = UserType.BOT,
        )
        val botViewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = botChatId,
            title = "HelperBot",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = botChatId,
            nowEpochMs = { nowMs },
            zoneId = ZoneOffset.UTC,
        )
        advanceUntilIdle()
        assertEquals("bot", botViewModel.uiState.value.chatSubtitle)

        botViewModel.let {
            fakeClient.setActiveChatAction(botChatId, botChatId, "HelperBot", TelegramChatActionType.TYPING)
            advanceUntilIdle()
            assertEquals("typing…", it.uiState.value.chatSubtitle)
            fakeClient.clearActiveChatAction(botChatId)
            advanceUntilIdle()
            assertEquals("bot", it.uiState.value.chatSubtitle)
        }

        // Group chat shows sender name in typing action, then reverts to member count
        val groupChatId = -100803L
        fakeClient.chats += TelegramChatSummary(
            chatId = groupChatId,
            title = "Devs",
            kind = TelegramChatKind.BASIC_GROUP,
            memberCount = 4,
        )
        val groupViewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = groupChatId,
            title = "Devs",
            kind = TelegramChatKind.BASIC_GROUP,
            peerUserId = null,
            nowEpochMs = { nowMs },
            zoneId = ZoneOffset.UTC,
        )
        advanceUntilIdle()
        assertEquals("4 members", groupViewModel.uiState.value.chatSubtitle)
        fakeClient.setActiveChatAction(groupChatId, 10L, "Remy", TelegramChatActionType.RECORDING_VOICE)
        advanceUntilIdle()
        assertEquals("Remy is recording voice…", groupViewModel.uiState.value.chatSubtitle)
        fakeClient.clearActiveChatAction(groupChatId)
        advanceUntilIdle()
        assertEquals("4 members", groupViewModel.uiState.value.chatSubtitle)
    }

    @Test
    fun onDraftTextChangedThrottlesSendTypingActionEveryFourSeconds() = runTest {
        var currentMs = 10_000L
        val chatId = 810L
        val fakeClient = FakeTelegramClient()
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = chatId,
            title = "Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = chatId,
            nowEpochMs = { currentMs },
        )
        advanceUntilIdle()

        // Blank text does not send typing
        viewModel.onDraftTextChanged("   ")
        advanceUntilIdle()
        assertTrue(fakeClient.sentTypingActions.isEmpty())

        // First non-blank keystroke sends typing
        viewModel.onDraftTextChanged("H")
        advanceUntilIdle()
        assertEquals(listOf(chatId), fakeClient.sentTypingActions)

        // Rapid keystrokes within 4s are throttled
        currentMs += 2_000L
        viewModel.onDraftTextChanged("He")
        viewModel.onDraftTextChanged("Hel")
        advanceUntilIdle()
        assertEquals(listOf(chatId), fakeClient.sentTypingActions)

        // After >= 4s, next non-blank keystroke sends typing again
        currentMs += 2_000L
        viewModel.onDraftTextChanged("Hello")
        advanceUntilIdle()
        assertEquals(listOf(chatId, chatId), fakeClient.sentTypingActions)
    }
}

