package com.tgspamshield.ui.telegram

import com.tgspamshield.domain.messaging.TelegramCallbackAnswer
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.TelegramInlineButtonType
import com.tgspamshield.domain.messaging.TelegramInlineKeyboardButton
import com.tgspamshield.domain.messaging.TelegramReplyKeyboard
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
}
