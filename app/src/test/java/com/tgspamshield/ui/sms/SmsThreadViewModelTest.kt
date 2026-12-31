package com.tgspamshield.ui.sms

import com.tgspamshield.SharedMediaItem
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.domain.repository.InMemoryDraftRepository
import com.tgspamshield.domain.sms.MmsSendResult
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeSmsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    @Test
    fun draftRestoredOnInitSavedDebouncedAndClearedOnSend() = runTest {
        val threadId = 42L
        val draftKey = DraftRepository.smsKey(threadId)
        val draftRepo = InMemoryDraftRepository(
            initialDrafts = mapOf(draftKey to "Restored SMS draft"),
        )
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = threadId,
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
            initialThreadId = threadId,
            initialAddress = "+15550100",
            draftRepository = draftRepo,
        )
        advanceUntilIdle()

        assertEquals("Restored SMS draft", viewModel.uiState.value.draft)

        viewModel.onDraftTextChanged("Updated SMS draft")
        advanceTimeBy(150L)
        assertEquals("Restored SMS draft", draftRepo.drafts.value[draftKey])

        advanceTimeBy(200L)
        assertEquals("Updated SMS draft", draftRepo.drafts.value[draftKey])

        viewModel.sendMessage()
        advanceUntilIdle()

        assertEquals("", viewModel.uiState.value.draft)
        assertNull(draftRepo.drafts.value[draftKey])
        assertEquals(listOf("+15550100" to "Updated SMS draft"), fakeStore.sentMessages)
    }

    @Test
    fun replyStatePrependsQuotedSnippetOnSendAndClearsOnSendOrCancel() = runTest {
        val incoming = SmsMessageRecord(
            id = 10L,
            threadId = 42L,
            address = "+15550100",
            body = "Are we still on for 5pm?",
            dateEpochMs = 1_735_000_000_000L,
            isIncoming = true,
            isRead = true,
        )
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 42L,
                    address = "+15550100",
                    displayName = "Alex",
                    snippet = incoming.body,
                    dateEpochMs = incoming.dateEpochMs,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(42L to listOf(incoming)),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 42L,
            initialAddress = "+15550100",
        )
        advanceUntilIdle()

        viewModel.startReply(incoming)
        assertEquals(incoming, viewModel.uiState.value.replyingToMessage)

        viewModel.cancelReply()
        assertNull(viewModel.uiState.value.replyingToMessage)

        viewModel.startReply(incoming)
        viewModel.onDraftChange("Yes, see you then!")
        viewModel.sendMessage()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.replyingToMessage)
        assertEquals("", viewModel.uiState.value.draft)
        assertEquals(
            listOf("+15550100" to "> Are we still on for 5pm?\nYes, see you then!"),
            fakeStore.sentMessages,
        )
    }

    @Test
    fun inChatSearchNavigationAndWrapAround() = runTest {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 88L,
                    address = "+15550999",
                    displayName = "Dan",
                    snippet = "Latest",
                    dateEpochMs = 1_735_000_004_000L,
                    unreadCount = 0,
                ),
            ),
            initialMessages = mapOf(
                88L to listOf(
                    SmsMessageRecord(1L, 88L, "+15550999", "Invoice #1", 1_735_000_001_000L, isIncoming = true, isRead = true),
                    SmsMessageRecord(2L, 88L, "+15550999", "Random chat", 1_735_000_002_000L, isIncoming = false, isRead = true),
                    SmsMessageRecord(3L, 88L, "+15550999", "Updated INVOICE #2", 1_735_000_003_000L, isIncoming = true, isRead = true),
                    SmsMessageRecord(4L, 88L, "+15550999", "Final invoice #3", 1_735_000_004_000L, isIncoming = false, isRead = true),
                ),
            ),
        )
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 88L,
            initialAddress = "+15550999",
        )
        advanceUntilIdle()

        viewModel.openSearch()
        assertTrue(viewModel.uiState.value.isSearchOpen)

        viewModel.onSearchQueryChange("invoice")
        assertEquals(listOf(4L, 3L, 1L), viewModel.uiState.value.searchMatchIds)
        assertEquals(0, viewModel.uiState.value.activeSearchMatchIndex)

        viewModel.nextSearchMatch()
        assertEquals(1, viewModel.uiState.value.activeSearchMatchIndex)

        viewModel.nextSearchMatch()
        assertEquals(2, viewModel.uiState.value.activeSearchMatchIndex)

        viewModel.nextSearchMatch()
        assertEquals(0, viewModel.uiState.value.activeSearchMatchIndex)

        viewModel.prevSearchMatch()
        assertEquals(2, viewModel.uiState.value.activeSearchMatchIndex)

        viewModel.closeSearch()
        assertFalse(viewModel.uiState.value.isSearchOpen)
        assertEquals("", viewModel.uiState.value.searchQuery)
        assertEquals(emptyList<Long>(), viewModel.uiState.value.searchMatchIds)
        assertEquals(-1, viewModel.uiState.value.activeSearchMatchIndex)
    }

    @Test
    fun toggleMuteAndBlockAllowSenderUpdateSettingsRepository() = runTest {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 95L,
                    address = "+1 (555) 123-4567",
                    displayName = "Alex",
                    snippet = "Hi",
                    dateEpochMs = 1_735_000_000_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val settingsRepository = InMemorySettingsRepository(ShieldSettings())
        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 95L,
            initialAddress = "+1 (555) 123-4567",
            settingsRepository = settingsRepository,
        )
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isMuted)
        assertFalse(viewModel.uiState.value.isSenderBlocked)
        assertFalse(viewModel.uiState.value.isSenderAllowed)

        // Mute / Unmute
        viewModel.toggleMute()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isMuted)
        assertTrue(95L in settingsRepository.settings.value.mutedSmsThreadIds)
        assertEquals("Notifications muted", viewModel.uiState.value.statusMessage)

        viewModel.toggleMute()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isMuted)
        assertFalse(95L in settingsRepository.settings.value.mutedSmsThreadIds)
        assertEquals("Notifications unmuted", viewModel.uiState.value.statusMessage)

        // Block Sender -> updates smsBlockedSenders
        viewModel.toggleBlockSender()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSenderBlocked)
        assertFalse(viewModel.uiState.value.isSenderAllowed)
        assertEquals(setOf("+15551234567"), settingsRepository.settings.value.smsBlockedSenders)
        assertEquals("Sender blocked", viewModel.uiState.value.statusMessage)

        // Always Allow Sender -> removes from blocked and adds to allowed
        viewModel.toggleAllowSender()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSenderAllowed)
        assertFalse(viewModel.uiState.value.isSenderBlocked)
        assertEquals(setOf("+15551234567"), settingsRepository.settings.value.smsAllowedSenders)
        assertTrue(settingsRepository.settings.value.smsBlockedSenders.isEmpty())
        assertEquals("Sender added to Always Allow", viewModel.uiState.value.statusMessage)

        // Toggle Always Allow off
        viewModel.toggleAllowSender()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isSenderAllowed)
        assertTrue(settingsRepository.settings.value.smsAllowedSenders.isEmpty())
    }
}
