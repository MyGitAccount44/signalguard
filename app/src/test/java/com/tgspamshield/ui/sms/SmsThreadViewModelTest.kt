package com.tgspamshield.ui.sms

import com.tgspamshield.SharedMediaItem
import com.tgspamshield.domain.sms.MmsSendResult
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeSmsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class SmsThreadViewModelTest {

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
    fun sendMultipleMediaMessagesSendsSequentiallyWithCaptionOnFirstOnlyAndRefreshesThread() = runTest {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex",
                    snippet = "Hi",
                    dateEpochMs = 1_735_000_000_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )
        advanceUntilIdle()

        viewModel.onDraftChange("Batch caption")
        viewModel.sendMultipleMediaMessages(
            mediaItems = listOf(
                "/tmp/a.jpg" to "image/jpeg",
                "/tmp/b.png" to "image/png",
                "/tmp/c.gif" to "image/gif",
            ),
            caption = "Batch caption",
        )
        advanceUntilIdle()

        assertEquals(
            listOf(
                FakeSmsStore.SentMmsRecord("+15550100", "/tmp/a.jpg", "image/jpeg", "Batch caption"),
                FakeSmsStore.SentMmsRecord("+15550100", "/tmp/b.png", "image/png", ""),
                FakeSmsStore.SentMmsRecord("+15550100", "/tmp/c.gif", "image/gif", ""),
            ),
            fakeStore.sentMms,
        )
        assertEquals("", viewModel.uiState.value.draft)
        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isSending)
        assertEquals(1, viewModel.uiState.value.scrollToBottomNonce)
        assertEquals(3, viewModel.uiState.value.messages.size)
    }

    @Test
    fun sendMultipleMediaMessagesHandlesPartialFailureAndClearsDraftWhenAnySucceeds() = runTest {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 55L,
                    address = "+15550200",
                    displayName = "Bob",
                    snippet = "Hey",
                    dateEpochMs = 1_735_000_000_000L,
                    unreadCount = 0,
                ),
            ),
        ).apply {
            mmsSendResultsQueue.addAll(
                listOf(
                    MmsSendResult(true),
                    MmsSendResult(false, "Carrier timeout"),
                    MmsSendResult(true),
                ),
            )
        }
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 55L,
            initialAddress = "+15550200",
        )
        advanceUntilIdle()

        viewModel.onDraftChange("First photo caption")
        viewModel.sendMultipleMediaMessages(
            mediaItems = listOf(
                "/tmp/1.jpg" to "image/jpeg",
                "/tmp/2.jpg" to "image/jpeg",
                "/tmp/3.jpg" to "image/jpeg",
            ),
            caption = "First photo caption",
        )
        advanceUntilIdle()

        assertEquals(3, fakeStore.sentMms.size)
        assertEquals("", viewModel.uiState.value.draft)
        assertFalse(viewModel.uiState.value.isSending)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("1 of 3 photos failed") == true)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("Carrier timeout") == true)
        assertEquals(2, viewModel.uiState.value.messages.size)
        assertEquals(1, viewModel.uiState.value.scrollToBottomNonce)
    }

    @Test
    fun sendMultipleMediaMessagesPreservesDraftWhenAllFailOrPermissionMissing() = runTest {
        val fakeStore = FakeSmsStore().apply {
            sendMmsResult = false
        }
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 0L,
            initialAddress = "+15550300",
        )
        advanceUntilIdle()

        viewModel.onDraftChange("Keep draft")
        viewModel.sendMultipleMediaMessages(
            mediaItems = listOf("/tmp/1.jpg" to "image/jpeg", "/tmp/2.jpg" to "image/jpeg"),
            caption = "Keep draft",
            hasSendPermission = false,
        )
        assertEquals("Grant SEND_SMS permission to send messages.", viewModel.uiState.value.errorMessage)
        assertTrue(fakeStore.sentMms.isEmpty())

        viewModel.sendMultipleMediaMessages(
            mediaItems = listOf("/tmp/1.jpg" to "image/jpeg", "/tmp/2.jpg" to "image/jpeg"),
            caption = "Keep draft",
            hasSendPermission = true,
        )
        advanceUntilIdle()

        assertEquals(2, fakeStore.sentMms.size)
        assertEquals("Keep draft", viewModel.uiState.value.draft)
        assertEquals("Failed to send MMS.", viewModel.uiState.value.errorMessage)
        assertEquals(0, viewModel.uiState.value.scrollToBottomNonce)
    }

    @Test
    fun applySharedMultipleMediaSendsAllItemsSequentiallyAndIsIdempotentPerNonce() = runTest {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 77L,
                    address = "+15550400",
                    displayName = "Carol",
                    snippet = "Yo",
                    dateEpochMs = 1_735_000_000_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 77L,
            initialAddress = "+15550400",
        )
        advanceUntilIdle()

        val shared = listOf(
            SharedMediaItem(filePath = "/tmp/s1.jpg", mimeType = "image/jpeg"),
            SharedMediaItem(filePath = "/tmp/s2.png", mimeType = "image/png"),
        )
        viewModel.applySharedMultipleMedia(items = shared, caption = "Shared album", shareNonce = 99L)
        advanceUntilIdle()

        assertEquals(
            listOf(
                FakeSmsStore.SentMmsRecord("+15550400", "/tmp/s1.jpg", "image/jpeg", "Shared album"),
                FakeSmsStore.SentMmsRecord("+15550400", "/tmp/s2.png", "image/png", ""),
            ),
            fakeStore.sentMms,
        )

        // Duplicate shareNonce does not re-send
        viewModel.applySharedMultipleMedia(items = shared, caption = "Shared album", shareNonce = 99L)
        advanceUntilIdle()
        assertEquals(2, fakeStore.sentMms.size)
    }
}
