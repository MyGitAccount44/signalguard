package com.tgspamshield.ui.inbox

import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeSmsStore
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
class UnifiedInboxViewModelTest {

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
    fun rapidChatUpdatesBurstsDoNotCancelInFlightGetChatsAndCoalesceIntoAtMostOneFollowUp() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 701L,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9001L,
                    lastMessageText = "Initial message",
                    lastMessageEpochMs = 1_735_000_200_000L,
                ),
            )
            getChatsGate = gate
        }
        val fakeSmsStore = FakeSmsStore()

        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
        )
        runCurrent()

        // Burst of chatUpdates + explicit refresh while initial getChats(50) is still in-flight
        repeat(6) { idx ->
            fakeClient.chatUpdatesFlow.tryEmit(100L + idx)
        }
        viewModel.refresh()
        advanceTimeBy(400L)
        runCurrent()

        // Initial call is still awaiting gate (not cancelled/restarted)
        assertEquals(0, fakeClient.callRecords.count { it.method == "getChats" })

        // Release gate; clear gate so coalesced follow-up can complete cleanly
        fakeClient.getChatsGate = null
        gate.complete(Unit)
        runCurrent()

        // Initial load completed and populated items immediately without cancellation
        assertEquals(1, fakeClient.callRecords.count { it.method == "getChats" })
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.items.any { it.key == "tg:701" })

        // Advance past 350ms coalesce window -> at most 1 follow-up getChats(50) runs
        advanceUntilIdle()
        assertEquals(2, fakeClient.callRecords.count { it.method == "getChats" })
    }

    @Test
    fun smsThreadsRenderImmediatelyWhileTelegramGetChatsIsStillSuspended() = runTest(testDispatcher) {
        val tgGate = CompletableDeferred<Unit>()
        val fakeClient = FakeTelegramClient().apply {
            chats.add(
                TelegramChatSummary(
                    chatId = 701L,
                    title = "Alice TG",
                    kind = TelegramChatKind.PRIVATE,
                    peerUserId = 9001L,
                    lastMessageText = "Slow TG",
                    lastMessageEpochMs = 1_735_000_200_000L,
                ),
            )
            getChatsGate = tgGate
        }
        val fakeSmsStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 55L,
                    address = "+15550100",
                    displayName = "Alex Neighbor",
                    snippet = "Fast SMS",
                    dateEpochMs = 1_735_000_100_000L,
                    unreadCount = 1,
                ),
            ),
        )

        val viewModel = UnifiedInboxViewModel(
            telegramClient = fakeClient,
            smsStore = fakeSmsStore,
        )
        runCurrent()

        // SMS loaded immediately without waiting for suspended Telegram getChats(50)
        assertFalse(tgGate.isCompleted)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf("sms:55"), viewModel.uiState.value.items.map { it.key })
        assertEquals(MessageSource.SMS, viewModel.uiState.value.items.single().source)

        // Calling refresh() while Telegram is still in-flight does not trigger full-screen spinner
        viewModel.refresh()
        runCurrent()
        assertFalse(viewModel.uiState.value.isLoading)

        // Once Telegram finishes, both sources merge smoothly
        fakeClient.getChatsGate = null
        tgGate.complete(Unit)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf("tg:701", "sms:55"), viewModel.uiState.value.items.map { it.key })
    }
}
