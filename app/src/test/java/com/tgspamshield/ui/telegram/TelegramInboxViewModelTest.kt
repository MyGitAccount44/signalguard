package com.tgspamshield.ui.telegram

import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.fakes.FakeTelegramClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TelegramInboxViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun rapidChatUpdatesBurstsDoNotStarveOrCancelInFlightGetChats() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 101L,
                    title = "Alice DM",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 5001L,
                    lastMessageText = "Hello",
                    lastMessageEpochMs = 1_735_000_400_000L,
                ),
            )
            getChatsGate = gate
        }

        val viewModel = TelegramInboxViewModel(telegramClient = fakeClient)
        runCurrent()

        assertTrue(viewModel.uiState.value.isLoading)

        // Rapid burst of chatUpdates + explicit refresh while initial getChats(50) is suspended
        repeat(8) { idx ->
            fakeClient.chatUpdatesFlow.tryEmit(200L + idx)
        }
        viewModel.refresh()
        advanceTimeBy(400L)
        runCurrent()

        assertEquals(0, fakeClient.callRecords.count { it.method == "getChats" })

        // Complete initial getChats(50)
        fakeClient.getChatsGate = null
        gate.complete(Unit)
        runCurrent()

        // Initial load was NOT cancelled; chats appear immediately
        assertEquals(1, fakeClient.callRecords.count { it.method == "getChats" })
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf(101L), viewModel.uiState.value.chats.map { it.chatId })

        // Advance past 350ms coalesce delay -> at most 1 follow-up refresh
        advanceUntilIdle()
        assertEquals(2, fakeClient.callRecords.count { it.method == "getChats" })
    }

    @Test
    fun refreshWhileCachedChatsPresentNeverShowsSpinner() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val cached = TelegramChatSummary(
            chatId = 101L,
            title = "Cached Alice",
            kind = TelegramChatKind.PRIVATE,
            peerUserId = 5001L,
            lastMessageText = "Cached",
            lastMessageEpochMs = 1_735_000_400_000L,
        )
        val fakeClient = FakeTelegramClient().apply {
            chats.add(cached)
            cachedChatsFlow.value = listOf(cached)
            getChatsGate = gate
        }

        val viewModel = TelegramInboxViewModel(telegramClient = fakeClient)
        runCurrent()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf(101L), viewModel.uiState.value.chats.map { it.chatId })

        fakeClient.getChatsGate = null
        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(1, fakeClient.callRecords.count { it.method == "getChats" })
    }
}
