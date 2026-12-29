package com.tgspamshield.ui.telegram

import com.tgspamshield.SharedMediaItem
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.aigif.AiGifCandidate
import com.tgspamshield.domain.aigif.AiGifGenerationState
import com.tgspamshield.domain.aigif.AiGifGenerator
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import com.tgspamshield.fakes.FakeTelegramClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
    fun aiGifPromptBypassesInlineBotQueryAndRegularGifBotStillWorks() = runTest {
        val fakeClient = FakeTelegramClient()
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(aiGifGeminiApiKey = "test-gemini-key"),
        )
        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 909L,
            title = "Eve",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 909L,
            settingsRepository = settingsRepo,
        )
        advanceUntilIdle()

        viewModel.onDraftChange("@aigif dancing robot")
        advanceUntilIdle()

        assertEquals(AiGifGenerationState.Ready("dancing robot"), viewModel.uiState.value.aiGifState)
        assertNull(viewModel.uiState.value.activeInlineBotUsername)
        assertTrue(fakeClient.inlineBotQueries.isEmpty())

        viewModel.onDraftChange("@gif cat")
        advanceUntilIdle()

        assertEquals(AiGifGenerationState.Idle, viewModel.uiState.value.aiGifState)
        assertEquals("gif", viewModel.uiState.value.activeInlineBotUsername)
        assertEquals(listOf(Triple(909L, "gif", "cat")), fakeClient.inlineBotQueries)
    }

    @Test
    fun aiGifGenerationHandlesMissingKeyProgressCancelAndSendingAnimation() = runTest {
        val fakeClient = FakeTelegramClient()
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                aiGifProvider = AiGifProvider.GEMINI_SPRITE,
                aiGifGeminiApiKey = "",
            ),
        )
        val gate = CompletableDeferred<Unit>()
        val generatedCandidates = listOf(
            AiGifCandidate("g1", "/tmp/g1.gif", "neon cat", AiGifProvider.GEMINI_SPRITE, 320, 320, 2048L),
            AiGifCandidate("g2", "/tmp/g2.gif", "neon cat", AiGifProvider.GEMINI_SPRITE, 320, 320, 2048L),
        )
        val fakeGenerator = object : AiGifGenerator {
            override suspend fun generate(
                prompt: String,
                provider: AiGifProvider,
                apiKey: String,
                count: Int,
                accountId: String,
                onProgress: (Int, Int) -> Unit,
            ): Result<List<AiGifCandidate>> {
                onProgress(1, count)
                gate.await()
                onProgress(count, count)
                return Result.success(generatedCandidates)
            }
        }

        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 910L,
            title = "Frank",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 910L,
            settingsRepository = settingsRepo,
            aiGifGenerator = fakeGenerator,
        )
        advanceUntilIdle()

        viewModel.onDraftChange("@aigif neon cat")
        viewModel.generateAiGifs()
        val missingError = viewModel.uiState.value.aiGifState
        assertTrue(missingError is AiGifGenerationState.Error)
        assertTrue((missingError as AiGifGenerationState.Error).missingApiKey)

        // Add key and start generation, then cancel
        settingsRepo.setAiGifGeminiApiKey("valid-key")
        viewModel.generateAiGifs()
        val generating = viewModel.uiState.value.aiGifState
        assertTrue(generating is AiGifGenerationState.Generating)
        assertEquals(1, (generating as AiGifGenerationState.Generating).completed)

        viewModel.cancelAiGifGeneration()
        assertEquals(AiGifGenerationState.Ready("neon cat"), viewModel.uiState.value.aiGifState)

        // Complete generation and select candidate
        val doneGate = CompletableDeferred<Unit>()
        val immediateGenerator = object : AiGifGenerator {
            override suspend fun generate(
                prompt: String,
                provider: AiGifProvider,
                apiKey: String,
                count: Int,
                accountId: String,
                onProgress: (Int, Int) -> Unit,
            ): Result<List<AiGifCandidate>> {
                doneGate.complete(Unit)
                return Result.success(generatedCandidates)
            }
        }
        val viewModel2 = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 910L,
            title = "Frank",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 910L,
            settingsRepository = settingsRepo,
            aiGifGenerator = immediateGenerator,
        )
        viewModel2.onDraftChange("@aigif neon cat")
        viewModel2.generateAiGifs()
        advanceUntilIdle()

        val resultsState = viewModel2.uiState.value.aiGifState
        assertTrue(resultsState is AiGifGenerationState.Results)
        assertEquals(2, (resultsState as AiGifGenerationState.Results).candidates.size)

        viewModel2.selectAiGifCandidate(generatedCandidates[1])
        advanceUntilIdle()

        assertEquals(
            listOf(
                FakeTelegramClient.SentAnimationRecord(
                    chatId = 910L,
                    filePath = "/tmp/g2.gif",
                    width = 320,
                    height = 320,
                    caption = "",
                    replyToMessageId = null,
                ),
            ),
            fakeClient.sentAnimations,
        )
        assertEquals("", viewModel2.uiState.value.draft)
        assertEquals(AiGifGenerationState.Idle, viewModel2.uiState.value.aiGifState)
        assertTrue(viewModel2.uiState.value.scrollToBottomNonce >= 1)
    }

    @Test
    fun aiGifAllowsBlankKeyForZeroKeyProviders() = runTest {
        val fakeClient = FakeTelegramClient()
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                aiGifProvider = AiGifProvider.POLLINATIONS_FREE,
                aiGifPollinationsApiKey = "",
            ),
        )
        val invokedProviders = mutableListOf<Pair<AiGifProvider, String>>()
        val fakeGenerator = object : AiGifGenerator {
            override suspend fun generate(
                prompt: String,
                provider: AiGifProvider,
                apiKey: String,
                count: Int,
                accountId: String,
                onProgress: (Int, Int) -> Unit,
            ): Result<List<AiGifCandidate>> {
                invokedProviders.add(provider to apiKey)
                return Result.success(
                    listOf(AiGifCandidate("p1", "/tmp/p1.gif", prompt, provider, 320, 320, 1024L)),
                )
            }
        }

        val viewModel = TelegramChatViewModel(
            telegramClient = fakeClient,
            chatId = 911L,
            title = "ZeroKey",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 911L,
            settingsRepository = settingsRepo,
            aiGifGenerator = fakeGenerator,
        )
        advanceUntilIdle()

        viewModel.onDraftChange("@aigif happy penguin")
        viewModel.generateAiGifs()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.aiGifState is AiGifGenerationState.Results)
        assertEquals(listOf(AiGifProvider.POLLINATIONS_FREE to ""), invokedProviders)

        settingsRepo.setAiGifProvider(AiGifProvider.AI_HORDE_FREE)
        viewModel.onDraftChange("@aigif space otter")
        viewModel.generateAiGifs()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.aiGifState is AiGifGenerationState.Results)
        assertEquals(
            listOf(
                AiGifProvider.POLLINATIONS_FREE to "",
                AiGifProvider.AI_HORDE_FREE to "",
            ),
            invokedProviders,
        )
    }
}
