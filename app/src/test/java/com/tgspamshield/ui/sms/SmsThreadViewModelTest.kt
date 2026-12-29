package com.tgspamshield.ui.sms

import com.tgspamshield.SharedMediaItem
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.aigif.AiGifCandidate
import com.tgspamshield.domain.aigif.AiGifGenerationState
import com.tgspamshield.domain.aigif.AiGifGenerator
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.sms.MmsSendResult
import com.tgspamshield.domain.sms.SmsThreadSummary
import com.tgspamshield.fakes.FakeSmsStore
import kotlinx.coroutines.CompletableDeferred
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

    @Test
    fun aiGifDetectionMissingKeyCancelGenerationAndMmsSendFlow() = runTest {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 88L,
                    address = "+15550500",
                    displayName = "Dan",
                    snippet = "Hey",
                    dateEpochMs = 1_735_000_000_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                aiGifProvider = AiGifProvider.FAL_VIDEO,
                aiGifFalApiKey = "",
            ),
        )
        val gate = CompletableDeferred<Unit>()
        val candidates = listOf(
            AiGifCandidate("s1", "/tmp/sms1.gif", "happy dog", AiGifProvider.FAL_VIDEO, 320, 240, 4096L),
            AiGifCandidate("s2", "/tmp/sms2.gif", "happy dog", AiGifProvider.FAL_VIDEO, 320, 240, 4096L),
        )
        val generator = object : AiGifGenerator {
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
                return Result.success(candidates)
            }
        }

        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 88L,
            initialAddress = "+15550500",
            settingsRepository = settingsRepo,
            aiGifGenerator = generator,
        )
        advanceUntilIdle()

        viewModel.onDraftChange("@aigif happy dog")
        assertEquals(AiGifGenerationState.Ready("happy dog"), viewModel.uiState.value.aiGifState)

        viewModel.generateAiGifs()
        val missingError = viewModel.uiState.value.aiGifState
        assertTrue(missingError is AiGifGenerationState.Error)
        assertTrue((missingError as AiGifGenerationState.Error).missingApiKey)

        settingsRepo.setAiGifFalApiKey("fal-secret-key")
        viewModel.generateAiGifs()
        assertTrue(viewModel.uiState.value.aiGifState is AiGifGenerationState.Generating)

        viewModel.cancelAiGifGeneration()
        assertEquals(AiGifGenerationState.Ready("happy dog"), viewModel.uiState.value.aiGifState)

        gate.complete(Unit)
        viewModel.generateAiGifs()
        advanceUntilIdle()

        val results = viewModel.uiState.value.aiGifState
        assertTrue(results is AiGifGenerationState.Results)
        assertEquals(2, (results as AiGifGenerationState.Results).candidates.size)

        viewModel.selectAiGifCandidate(candidates[0])
        advanceUntilIdle()

        assertEquals(
            listOf(FakeSmsStore.SentMmsRecord("+15550500", "/tmp/sms1.gif", "image/gif", "")),
            fakeStore.sentMms,
        )
        assertEquals("", viewModel.uiState.value.draft)
        assertEquals(AiGifGenerationState.Idle, viewModel.uiState.value.aiGifState)
        assertEquals(1, viewModel.uiState.value.scrollToBottomNonce)
    }

    @Test
    fun aiGifAllowsBlankKeyForZeroKeyProviders() = runTest {
        val fakeStore = FakeSmsStore(
            initialThreads = listOf(
                SmsThreadSummary(
                    threadId = 89L,
                    address = "+15550599",
                    displayName = "ZeroKey",
                    snippet = "Hi",
                    dateEpochMs = 1_735_000_000_000L,
                    unreadCount = 0,
                ),
            ),
        )
        val settingsRepo = InMemorySettingsRepository(
            ShieldSettings(
                aiGifProvider = AiGifProvider.POLLINATIONS_FREE,
                aiGifPollinationsApiKey = "",
            ),
        )
        val invokedProviders = mutableListOf<Pair<AiGifProvider, String>>()
        val generator = object : AiGifGenerator {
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
                    listOf(AiGifCandidate("s1", "/tmp/s1.gif", prompt, provider, 320, 320, 1024L)),
                )
            }
        }

        val viewModel = SmsThreadViewModel(
            smsStore = fakeStore,
            initialThreadId = 89L,
            initialAddress = "+15550599",
            settingsRepository = settingsRepo,
            aiGifGenerator = generator,
        )
        advanceUntilIdle()

        viewModel.onDraftChange("@aigif happy penguin")
        viewModel.generateAiGifs()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.aiGifState is AiGifGenerationState.Results)
        assertEquals(listOf(AiGifProvider.POLLINATIONS_FREE to ""), invokedProviders)

        settingsRepo.setAiGifProvider(AiGifProvider.AI_HORDE_FREE)
        viewModel.onDraftChange("@aigif pixel cat")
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
