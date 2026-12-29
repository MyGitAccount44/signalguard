package com.tgspamshield.ui.sms

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.SharedMediaItem
import com.tgspamshield.domain.aigif.AiGifCandidate
import com.tgspamshield.domain.aigif.AiGifGenerationState
import com.tgspamshield.domain.aigif.AiGifGenerator
import com.tgspamshield.domain.aigif.AiGifPromptParser
import com.tgspamshield.domain.aigif.AiGifProvider
import com.tgspamshield.domain.aigif.DEFAULT_AI_GIF_COUNT
import com.tgspamshield.domain.aigif.clampAiGifCount
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.IncomingSmsNotifier
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

data class SmsThreadUiState(
    val threadId: Long = 0L,
    val address: String = "",
    val displayName: String? = null,
    val messages: List<SmsMessageRecord> = emptyList(),
    val draft: String = "",
    val stagedMediaPath: String? = null,
    val stagedMediaMimeType: String? = null,
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    val errorMessage: String? = null,
    val defaultReactionEmoji: String = "❤️",
    val selectedMessageIds: Set<Long> = emptySet(),
    val actionMenuMessage: SmsMessageRecord? = null,
    val showForwardDialogForText: String? = null,
    val scrollToBottomNonce: Int = 0,
    val aiGifState: AiGifGenerationState = AiGifGenerationState.Idle,
    val aiGifProvider: AiGifProvider = AiGifProvider.CLOUDFLARE_FLUX,
    val aiGifCount: Int = DEFAULT_AI_GIF_COUNT,
)

class SmsThreadViewModel(
    private val smsStore: SmsStore,
    initialThreadId: Long,
    initialAddress: String,
    initialDraft: String = "",
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
    private val settingsRepository: SettingsRepository? = null,
    private val incomingSmsNotifier: IncomingSmsNotifier? = null,
    initialMediaPath: String? = null,
    initialMediaMimeType: String? = null,
    initialShareNonce: Long = 0L,
    private val aiGifGenerator: AiGifGenerator? = null,
) : ViewModel() {

    private val cleanInitialMediaPath = initialMediaPath?.trim()?.takeIf { it.isNotEmpty() }
    private val cleanInitialMediaMime = if (cleanInitialMediaPath != null) {
        initialMediaMimeType?.trim()?.takeIf { it.isNotEmpty() } ?: "image/jpeg"
    } else {
        null
    }
    private var appliedShareNonce: Long = initialShareNonce

    private val _uiState = MutableStateFlow(
        SmsThreadUiState(
            threadId = initialThreadId,
            address = initialAddress,
            draft = initialDraft,
            stagedMediaPath = cleanInitialMediaPath,
            stagedMediaMimeType = cleanInitialMediaMime,
            defaultReactionEmoji = settingsRepository?.settings?.value?.defaultReactionEmoji
                ?.ifBlank { "❤️" } ?: "❤️",
            aiGifState = AiGifPromptParser.parsePrompt(initialDraft)?.let {
                AiGifGenerationState.Ready(it)
            } ?: AiGifGenerationState.Idle,
            aiGifProvider = settingsRepository?.settings?.value?.aiGifProvider
                ?: AiGifProvider.CLOUDFLARE_FLUX,
            aiGifCount = clampAiGifCount(
                settingsRepository?.settings?.value?.aiGifCount ?: DEFAULT_AI_GIF_COUNT,
            ),
        ),
    )
    val uiState: StateFlow<SmsThreadUiState> = _uiState.asStateFlow()

    private var aiGifJob: Job? = null

    init {
        if (initialThreadId > 0L) {
            incomingSmsNotifier?.activeThreadId = initialThreadId
            incomingSmsNotifier?.cancelThreadNotification(initialThreadId)
        }
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    val emoji = settings.defaultReactionEmoji.ifBlank { "❤️" }
                    _uiState.update {
                        it.copy(
                            defaultReactionEmoji = emoji,
                            aiGifProvider = settings.aiGifProvider,
                            aiGifCount = clampAiGifCount(settings.aiGifCount),
                        )
                    }
                }
            }
        }
        if (initialAddress.isNotBlank()) {
            viewModelScope.launch {
                try {
                    val resolvedName = smsStore.resolveDisplayName(initialAddress)
                    if (!resolvedName.isNullOrBlank()) {
                        _uiState.update { it.copy(displayName = resolvedName) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Display name resolution is best-effort; fallback to address.
                }
            }
        }
        loadMessages(markRead = true)
    }

    fun onDraftChange(value: String) {
        val aiGifPrompt = AiGifPromptParser.parsePrompt(value)
        if (aiGifPrompt != null) {
            val currentState = _uiState.value.aiGifState
            val nextAiState = when {
                currentState is AiGifGenerationState.Results && currentState.prompt == aiGifPrompt -> {
                    currentState
                }
                currentState is AiGifGenerationState.Generating && currentState.prompt == aiGifPrompt -> {
                    currentState
                }
                else -> {
                    aiGifJob?.cancel()
                    AiGifGenerationState.Ready(aiGifPrompt)
                }
            }
            _uiState.update {
                it.copy(
                    draft = value,
                    aiGifState = nextAiState,
                )
            }
        } else {
            aiGifJob?.cancel()
            aiGifJob = null
            _uiState.update {
                it.copy(
                    draft = value,
                    aiGifState = AiGifGenerationState.Idle,
                )
            }
        }
    }

    fun generateAiGifs() {
        val current = _uiState.value
        val prompt = AiGifPromptParser.parsePrompt(current.draft)
            ?.takeIf { it.isNotBlank() }
            ?: return
        val generator = aiGifGenerator ?: run {
            _uiState.update {
                it.copy(
                    aiGifState = AiGifGenerationState.Error(
                        prompt = prompt,
                        message = "AI GIF generator is unavailable.",
                    ),
                )
            }
            return
        }
        val settings = settingsRepository?.settings?.value ?: ShieldSettings()
        val provider = settings.aiGifProvider
        val count = clampAiGifCount(settings.aiGifCount)
        val apiKey = when (provider) {
            AiGifProvider.HUGGINGFACE_FLUX -> settings.aiGifHuggingFaceApiKey
            AiGifProvider.CLOUDFLARE_FLUX -> settings.aiGifCloudflareApiKey
            AiGifProvider.GEMINI_SPRITE -> settings.aiGifGeminiApiKey
            AiGifProvider.FAL_VIDEO -> settings.aiGifFalApiKey
        }.trim()
        val accountId = if (provider.requiresAccountId) {
            settings.aiGifCloudflareAccountId.trim()
        } else {
            ""
        }

        if (apiKey.isBlank() || (provider.requiresAccountId && accountId.isBlank())) {
            val missingMessage = when {
                provider.requiresAccountId && accountId.isBlank() && apiKey.isBlank() ->
                    "Add your ${provider.displayName} Account ID and API token in Settings → AI GIF Generator"
                provider.requiresAccountId && accountId.isBlank() ->
                    "Add your ${provider.displayName} Account ID in Settings → AI GIF Generator"
                else ->
                    "Add your API key in Settings → AI GIF Generator"
            }
            _uiState.update {
                it.copy(
                    aiGifState = AiGifGenerationState.Error(
                        prompt = prompt,
                        message = missingMessage,
                        missingApiKey = true,
                    ),
                )
            }
            return
        }

        aiGifJob?.cancel()
        _uiState.update {
            it.copy(
                aiGifProvider = provider,
                aiGifCount = count,
                aiGifState = AiGifGenerationState.Generating(
                    prompt = prompt,
                    completed = 0,
                    total = count,
                ),
            )
        }

        aiGifJob = viewModelScope.launch {
            val result = generator.generate(
                prompt = prompt,
                provider = provider,
                apiKey = apiKey,
                count = count,
                accountId = accountId,
                onProgress = { completed, total ->
                    _uiState.update { state ->
                        val gen = state.aiGifState
                        if (gen is AiGifGenerationState.Generating && gen.prompt == prompt) {
                            state.copy(
                                aiGifState = AiGifGenerationState.Generating(
                                    prompt = prompt,
                                    completed = completed,
                                    total = total,
                                ),
                            )
                        } else {
                            state
                        }
                    }
                },
            )
            result.fold(
                onSuccess = { candidates ->
                    _uiState.update { state ->
                        if (AiGifPromptParser.parsePrompt(state.draft) == prompt) {
                            state.copy(
                                aiGifState = if (candidates.isEmpty()) {
                                    AiGifGenerationState.Error(
                                        prompt = prompt,
                                        message = "No GIFs were generated. Please try again.",
                                    )
                                } else {
                                    AiGifGenerationState.Results(prompt = prompt, candidates = candidates)
                                },
                            )
                        } else {
                            state
                        }
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _uiState.update { state ->
                        if (AiGifPromptParser.parsePrompt(state.draft) == prompt) {
                            state.copy(
                                aiGifState = AiGifGenerationState.Error(
                                    prompt = prompt,
                                    message = error.message?.takeIf { it.isNotBlank() }
                                        ?: "Failed to generate AI GIFs.",
                                ),
                            )
                        } else {
                            state
                        }
                    }
                },
            )
        }
    }

    fun cancelAiGifGeneration() {
        aiGifJob?.cancel()
        aiGifJob = null
        _uiState.update { state ->
            val prompt = AiGifPromptParser.parsePrompt(state.draft)
            state.copy(
                aiGifState = if (prompt != null) {
                    AiGifGenerationState.Ready(prompt)
                } else {
                    AiGifGenerationState.Idle
                },
            )
        }
    }

    fun selectAiGifCandidate(
        candidate: AiGifCandidate,
        hasSendPermission: Boolean = true,
    ) {
        sendMediaMessage(
            filePath = candidate.localGifPath,
            mimeType = "image/gif",
            hasSendPermission = hasSendPermission,
        )
    }

    fun sendMediaMessage(
        filePath: String,
        mimeType: String,
        hasSendPermission: Boolean = true,
    ) {
        val cleanPath = filePath.trim()
        if (cleanPath.isEmpty()) return
        val current = _uiState.value
        if (current.isSending) return
        val address = current.address.trim()
        if (address.isBlank()) return

        if (!hasSendPermission) {
            _uiState.update {
                it.copy(errorMessage = "Grant SEND_SMS permission to send messages.")
            }
            return
        }

        aiGifJob?.cancel()
        aiGifJob = null
        val cleanMime = mimeType.trim().ifEmpty { "image/jpeg" }
        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val result = smsStore.sendMmsWithResult(
                    address = address,
                    mediaPath = cleanPath,
                    mimeType = cleanMime,
                    caption = "",
                )
                if (!result.success) {
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            errorMessage = result.errorMessage ?: "Failed to send MMS.",
                        )
                    }
                    return@launch
                }

                val currentThreadId = _uiState.value.threadId
                val resolvedThreadId = if (currentThreadId > 0L) {
                    currentThreadId
                } else {
                    smsStore.getThreads()
                        .firstOrNull { it.address == address }
                        ?.threadId
                        ?: currentThreadId
                }

                _uiState.update {
                    it.copy(
                        threadId = resolvedThreadId,
                        draft = "",
                        stagedMediaPath = null,
                        stagedMediaMimeType = null,
                        aiGifState = AiGifGenerationState.Idle,
                        isSending = false,
                        errorMessage = null,
                        scrollToBottomNonce = if (resolvedThreadId <= 0L) {
                            it.scrollToBottomNonce + 1
                        } else {
                            it.scrollToBottomNonce
                        },
                    )
                }

                if (resolvedThreadId > 0L) {
                    incomingSmsNotifier?.activeThreadId = resolvedThreadId
                    incomingSmsNotifier?.cancelThreadNotification(resolvedThreadId)
                    val refreshed = smsStore.getMessagesForThread(resolvedThreadId)
                        .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
                    _uiState.update {
                        it.copy(
                            messages = refreshed,
                            scrollToBottomNonce = it.scrollToBottomNonce + 1,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = t.message ?: "Failed to send MMS.",
                    )
                }
            }
        }
    }

    fun stageMediaFromUri(
        context: Context,
        uri: Uri,
        fallbackMimeType: String? = null,
    ) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val staged = stageUriToMmsCacheFile(
                context = appContext,
                uri = uri,
                fallbackMimeType = fallbackMimeType,
            )
            if (staged != null) {
                stageMedia(path = staged.first, mimeType = staged.second)
            } else {
                _uiState.update {
                    it.copy(errorMessage = "Unable to attach selected media.")
                }
            }
        }
    }

    fun stageMedia(path: String, mimeType: String) {
        val cleanPath = path.trim()
        if (cleanPath.isEmpty()) return
        val cleanMime = mimeType.trim().ifEmpty { "image/jpeg" }
        _uiState.update {
            it.copy(
                stagedMediaPath = cleanPath,
                stagedMediaMimeType = cleanMime,
                errorMessage = null,
            )
        }
    }

    fun stageSharedContent(
        text: String? = null,
        mediaFilePath: String? = null,
        mimeType: String? = null,
        shareNonce: Long = 0L,
    ) {
        if (shareNonce > 0L && shareNonce == appliedShareNonce) return
        if (shareNonce > 0L) {
            appliedShareNonce = shareNonce
        }
        val cleanText = text?.takeIf { it.isNotBlank() }
        val cleanMediaPath = mediaFilePath?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanText == null && cleanMediaPath == null) return
        val cleanMime = if (cleanMediaPath != null) {
            mimeType?.trim()?.takeIf { it.isNotEmpty() } ?: "image/jpeg"
        } else {
            null
        }
        _uiState.update { state ->
            state.copy(
                draft = cleanText ?: state.draft,
                stagedMediaPath = cleanMediaPath ?: state.stagedMediaPath,
                stagedMediaMimeType = cleanMime ?: state.stagedMediaMimeType,
                errorMessage = null,
            )
        }
    }

    fun applySharedMultipleMedia(
        items: List<SharedMediaItem>,
        caption: String? = null,
        shareNonce: Long = 0L,
    ) {
        if (shareNonce > 0L && shareNonce == appliedShareNonce) return
        val mediaPairs = items
            .filter { it.filePath.isNotBlank() }
            .map { item ->
                item.filePath to (item.mimeType?.trim()?.takeIf { it.isNotEmpty() } ?: "image/jpeg")
            }
        if (mediaPairs.isEmpty()) return
        if (shareNonce > 0L) {
            appliedShareNonce = shareNonce
        }
        sendMultipleMediaMessages(
            mediaItems = mediaPairs,
            caption = caption?.trim().orEmpty(),
        )
    }

    fun clearStagedMedia() {
        _uiState.update {
            it.copy(
                stagedMediaPath = null,
                stagedMediaMimeType = null,
            )
        }
    }

    fun refresh(markRead: Boolean = false) {
        loadMessages(markRead = markRead)
    }

    private fun loadMessages(markRead: Boolean) {
        val threadId = _uiState.value.threadId
        if (threadId <= 0L) return

        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                if (markRead) {
                    smsStore.markThreadRead(threadId)
                    incomingSmsNotifier?.cancelThreadNotification(threadId)
                }
                val messages = smsStore.getMessagesForThread(threadId)
                    .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
                _uiState.update {
                    it.copy(
                        messages = messages,
                        isLoading = false,
                        errorMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = t.message ?: "Failed to load messages.",
                    )
                }
            }
        }
    }

    fun sendMessage(
        isDefaultSmsApp: Boolean = true,
        hasSendPermission: Boolean = true,
    ) {
        val current = _uiState.value
        if (current.isSending) return

        val address = current.address.trim()
        val body = current.draft.trim()
        val stagedPath = current.stagedMediaPath
        val stagedMime = current.stagedMediaMimeType
        if (address.isBlank() || (body.isBlank() && stagedPath.isNullOrBlank())) return

        if (!hasSendPermission) {
            _uiState.update {
                it.copy(errorMessage = "Grant SEND_SMS permission to send messages.")
            }
            return
        }

        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                if (!stagedPath.isNullOrBlank()) {
                    val result = smsStore.sendMmsWithResult(
                        address = address,
                        mediaPath = stagedPath,
                        mimeType = stagedMime ?: "image/jpeg",
                        caption = body,
                    )
                    if (!result.success) {
                        _uiState.update {
                            it.copy(
                                isSending = false,
                                errorMessage = result.errorMessage ?: "Failed to send MMS.",
                            )
                        }
                        return@launch
                    }

                    val currentThreadId = _uiState.value.threadId
                    val resolvedThreadId = if (currentThreadId > 0L) {
                        currentThreadId
                    } else {
                        smsStore.getThreads()
                            .firstOrNull { it.address == address }
                            ?.threadId
                            ?: currentThreadId
                    }

                    aiGifJob?.cancel()
                    aiGifJob = null
                    _uiState.update {
                        it.copy(
                            threadId = resolvedThreadId,
                            draft = "",
                            stagedMediaPath = null,
                            stagedMediaMimeType = null,
                            aiGifState = AiGifGenerationState.Idle,
                            isSending = false,
                            errorMessage = null,
                            scrollToBottomNonce = if (resolvedThreadId <= 0L) {
                                it.scrollToBottomNonce + 1
                            } else {
                                it.scrollToBottomNonce
                            },
                        )
                    }

                    if (resolvedThreadId > 0L) {
                        incomingSmsNotifier?.activeThreadId = resolvedThreadId
                        incomingSmsNotifier?.cancelThreadNotification(resolvedThreadId)
                        val refreshed = smsStore.getMessagesForThread(resolvedThreadId)
                            .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
                        _uiState.update {
                            it.copy(
                                messages = refreshed,
                                scrollToBottomNonce = it.scrollToBottomNonce + 1,
                            )
                        }
                    }
                    return@launch
                }

                val sent = smsStore.sendSms(address, body)
                if (!sent) {
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            errorMessage = "Failed to send SMS. Check signal and SMS permissions.",
                        )
                    }
                    return@launch
                }

                val insertedThreadId = smsStore.insertOutgoing(address, body, nowEpochMs())
                val currentThreadId = _uiState.value.threadId
                val updatedThreadId = if (
                    insertedThreadId != null &&
                    insertedThreadId > 0L &&
                    currentThreadId <= 0L
                ) {
                    insertedThreadId
                } else {
                    currentThreadId
                }

                val saveWarning = if (!isDefaultSmsApp && insertedThreadId == null) {
                    "Message sent, but set as Default SMS App to save sent messages."
                } else {
                    null
                }

                aiGifJob?.cancel()
                aiGifJob = null
                _uiState.update {
                    it.copy(
                        threadId = updatedThreadId,
                        draft = "",
                        aiGifState = AiGifGenerationState.Idle,
                        isSending = false,
                        errorMessage = saveWarning,
                        scrollToBottomNonce = if (updatedThreadId <= 0L) {
                            it.scrollToBottomNonce + 1
                        } else {
                            it.scrollToBottomNonce
                        },
                    )
                }

                if (updatedThreadId > 0L) {
                    incomingSmsNotifier?.activeThreadId = updatedThreadId
                    incomingSmsNotifier?.cancelThreadNotification(updatedThreadId)
                    val refreshed = smsStore.getMessagesForThread(updatedThreadId)
                        .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
                    _uiState.update {
                        it.copy(
                            messages = refreshed,
                            scrollToBottomNonce = it.scrollToBottomNonce + 1,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = t.message ?: "Failed to send SMS.",
                    )
                }
            }
        }
    }

    fun sendMultipleMediaMessages(
        mediaItems: List<Pair<String, String>>,
        caption: String = "",
        hasSendPermission: Boolean = true,
    ) {
        val cleanItems = mediaItems.mapNotNull { (path, mime) ->
            val cleanPath = path.trim()
            if (cleanPath.isEmpty()) {
                null
            } else {
                cleanPath to mime.trim().ifEmpty { "image/jpeg" }
            }
        }
        if (cleanItems.isEmpty()) return

        val current = _uiState.value
        if (current.isSending) return
        val address = current.address.trim()
        if (address.isBlank()) return

        if (!hasSendPermission) {
            _uiState.update {
                it.copy(errorMessage = "Grant SEND_SMS permission to send messages.")
            }
            return
        }

        val effectiveCaption = caption.ifBlank { current.draft }.trim()
        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                var successCount = 0
                var failureCount = 0
                var lastError: String? = null
                cleanItems.forEachIndexed { index, (path, mime) ->
                    val itemCaption = if (index == 0) effectiveCaption else ""
                    val result = smsStore.sendMmsWithResult(
                        address = address,
                        mediaPath = path,
                        mimeType = mime,
                        caption = itemCaption,
                    )
                    if (result.success) {
                        successCount++
                    } else {
                        failureCount++
                        if (!result.errorMessage.isNullOrBlank()) {
                            lastError = result.errorMessage
                        }
                    }
                }

                val currentThreadId = _uiState.value.threadId
                val resolvedThreadId = if (currentThreadId > 0L) {
                    currentThreadId
                } else if (successCount > 0) {
                    smsStore.getThreads()
                        .firstOrNull { it.address == address }
                        ?.threadId
                        ?: currentThreadId
                } else {
                    currentThreadId
                }

                val errorText = when {
                    failureCount == 0 -> null
                    successCount == 0 -> lastError ?: "Failed to send MMS."
                    else -> "$failureCount of ${cleanItems.size} photos failed to send." +
                        (lastError?.let { " ($it)" } ?: "")
                }

                _uiState.update {
                    it.copy(
                        threadId = resolvedThreadId,
                        draft = if (successCount > 0) "" else it.draft,
                        stagedMediaPath = if (successCount > 0) null else it.stagedMediaPath,
                        stagedMediaMimeType = if (successCount > 0) null else it.stagedMediaMimeType,
                        isSending = false,
                        errorMessage = errorText,
                        scrollToBottomNonce = if (successCount > 0 && resolvedThreadId <= 0L) {
                            it.scrollToBottomNonce + 1
                        } else {
                            it.scrollToBottomNonce
                        },
                    )
                }

                if (resolvedThreadId > 0L) {
                    incomingSmsNotifier?.activeThreadId = resolvedThreadId
                    incomingSmsNotifier?.cancelThreadNotification(resolvedThreadId)
                    val refreshed = smsStore.getMessagesForThread(resolvedThreadId)
                        .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
                    _uiState.update {
                        it.copy(
                            messages = refreshed,
                            scrollToBottomNonce = if (successCount > 0) {
                                it.scrollToBottomNonce + 1
                            } else {
                                it.scrollToBottomNonce
                            },
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = t.message ?: "Failed to send MMS.",
                    )
                }
            }
        }
    }

    fun deleteThread(onDeleted: () -> Unit) {
        val threadId = _uiState.value.threadId
        if (threadId <= 0L) {
            onDeleted()
            return
        }
        viewModelScope.launch {
            try {
                smsStore.deleteThread(threadId)
                onDeleted()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to delete thread.")
                }
            }
        }
    }

    fun enterSelectionMode(messageId: Long) {
        _uiState.update {
            it.copy(
                selectedMessageIds = setOf(messageId),
                actionMenuMessage = null,
            )
        }
    }

    fun toggleMessageSelection(messageId: Long) {
        _uiState.update { current ->
            val updated = if (messageId in current.selectedMessageIds) {
                current.selectedMessageIds - messageId
            } else {
                current.selectedMessageIds + messageId
            }
            current.copy(selectedMessageIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedMessageIds = emptySet()) }
    }

    fun openMessageActions(message: SmsMessageRecord) {
        _uiState.update { it.copy(actionMenuMessage = message) }
    }

    fun closeMessageActions() {
        _uiState.update { it.copy(actionMenuMessage = null) }
    }

    fun requestForward(texts: List<String>) {
        val joined = texts.filter { it.isNotBlank() }.joinToString("\n")
        _uiState.update {
            it.copy(
                actionMenuMessage = null,
                showForwardDialogForText = joined.ifBlank { null },
            )
        }
    }

    fun dismissForwardDialog() {
        _uiState.update { it.copy(showForwardDialogForText = null) }
    }

    fun confirmForward(recipientAddress: String) {
        val target = recipientAddress.trim()
        val body = _uiState.value.showForwardDialogForText?.trim().orEmpty()
        if (target.isBlank() || body.isBlank()) return

        _uiState.update {
            it.copy(
                showForwardDialogForText = null,
                selectedMessageIds = emptySet(),
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            try {
                val sent = smsStore.sendSms(target, body)
                if (!sent) {
                    _uiState.update {
                        it.copy(errorMessage = "Failed to forward SMS. Check signal and SMS permissions.")
                    }
                    return@launch
                }
                val insertedThreadId = smsStore.insertOutgoing(target, body, nowEpochMs())
                val currentThreadId = _uiState.value.threadId
                if (currentThreadId > 0L && insertedThreadId == currentThreadId) {
                    loadMessages(markRead = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to forward SMS.")
                }
            }
        }
    }

    fun deleteMessage(messageId: Long) {
        _uiState.update { it.copy(actionMenuMessage = null, errorMessage = null) }
        viewModelScope.launch {
            try {
                val deleted = smsStore.deleteMessage(messageId)
                if (deleted) {
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.filterNot { it.id == messageId },
                            selectedMessageIds = state.selectedMessageIds - messageId,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(errorMessage = "Unable to delete message.")
                    }
                }
                val threadId = _uiState.value.threadId
                if (threadId > 0L) {
                    val refreshed = smsStore.getMessagesForThread(threadId)
                        .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
                    _uiState.update { it.copy(messages = refreshed) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to delete message.")
                }
            }
        }
    }

    fun deleteSelectedMessages() {
        val idsToDelete = _uiState.value.selectedMessageIds.toList()
        if (idsToDelete.isEmpty()) return
        _uiState.update { it.copy(selectedMessageIds = emptySet(), errorMessage = null) }
        viewModelScope.launch {
            try {
                val deletedIds = mutableSetOf<Long>()
                idsToDelete.forEach { id ->
                    if (smsStore.deleteMessage(id)) {
                        deletedIds += id
                    }
                }
                if (deletedIds.isNotEmpty()) {
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.filterNot { it.id in deletedIds },
                        )
                    }
                }
                val threadId = _uiState.value.threadId
                if (threadId > 0L) {
                    val refreshed = smsStore.getMessagesForThread(threadId)
                        .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
                    _uiState.update { it.copy(messages = refreshed) }
                }
                if (deletedIds.size < idsToDelete.size) {
                    _uiState.update {
                        it.copy(errorMessage = "Some selected messages could not be deleted.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to delete selected messages.")
                }
            }
        }
    }

    fun sendReaction(
        message: SmsMessageRecord,
        emoji: String = _uiState.value.defaultReactionEmoji.ifBlank { "❤️" },
    ) {
        val effectiveEmoji = emoji.ifBlank { "❤️" }
        val address = _uiState.value.address.trim().ifBlank { message.address.trim() }
        _uiState.update { it.copy(actionMenuMessage = null, errorMessage = null) }
        if (address.isBlank()) return

        val reactionText = "$effectiveEmoji \"${message.body.take(40)}\""
        viewModelScope.launch {
            try {
                val sent = smsStore.sendSms(address, reactionText)
                if (!sent) {
                    _uiState.update {
                        it.copy(errorMessage = "Failed to send reaction SMS. Check signal and SMS permissions.")
                    }
                    return@launch
                }
                val insertedThreadId = smsStore.insertOutgoing(address, reactionText, nowEpochMs())
                val currentThreadId = _uiState.value.threadId
                if (currentThreadId <= 0L && insertedThreadId != null && insertedThreadId > 0L) {
                    _uiState.update { it.copy(threadId = insertedThreadId) }
                    incomingSmsNotifier?.activeThreadId = insertedThreadId
                    incomingSmsNotifier?.cancelThreadNotification(insertedThreadId)
                }
                loadMessages(markRead = false)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to send reaction.")
                }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        val currentThreadId = _uiState.value.threadId
        if (currentThreadId > 0L && incomingSmsNotifier?.activeThreadId == currentThreadId) {
            incomingSmsNotifier.activeThreadId = null
        }
        super.onCleared()
    }

    companion object {
        fun factory(
            smsStore: SmsStore,
            initialThreadId: Long,
            initialAddress: String,
            initialDraft: String = "",
            settingsRepository: SettingsRepository? = null,
            incomingSmsNotifier: IncomingSmsNotifier? = null,
            initialMediaPath: String? = null,
            initialMediaMimeType: String? = null,
            initialShareNonce: Long = 0L,
            aiGifGenerator: AiGifGenerator? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(SmsThreadViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return SmsThreadViewModel(
                    smsStore = smsStore,
                    initialThreadId = initialThreadId,
                    initialAddress = initialAddress,
                    initialDraft = initialDraft,
                    settingsRepository = settingsRepository,
                    incomingSmsNotifier = incomingSmsNotifier,
                    initialMediaPath = initialMediaPath,
                    initialMediaMimeType = initialMediaMimeType,
                    initialShareNonce = initialShareNonce,
                    aiGifGenerator = aiGifGenerator,
                ) as T
            }
        }
    }
}

private val mmsStagedSeq = AtomicInteger(0)

internal suspend fun stageUriToMmsCacheFile(
    context: Context,
    uri: Uri,
    fallbackMimeType: String? = null,
): Pair<String, String>? = withContext(Dispatchers.IO) {
    val appContext = context.applicationContext
    var targetFile: File? = null
    try {
        val resolvedMime = appContext.contentResolver.getType(uri)
            ?.takeIf { it.isNotBlank() && it != "image/*" }
            ?: fallbackMimeType?.takeIf { it.isNotBlank() && it != "image/*" }
            ?: "image/jpeg"
        val ext = when {
            resolvedMime.contains("gif", ignoreCase = true) -> "gif"
            resolvedMime.contains("png", ignoreCase = true) -> "png"
            resolvedMime.contains("webp", ignoreCase = true) -> "webp"
            else -> "jpg"
        }
        val target = File(
            appContext.cacheDir,
            "mms_staged_${System.currentTimeMillis()}_${mmsStagedSeq.incrementAndGet()}.$ext",
        )
        targetFile = target
        val inputStream = appContext.contentResolver.openInputStream(uri) ?: return@withContext null
        inputStream.use { input ->
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        if (target.exists() && target.length() > 0L) {
            target.absolutePath to resolvedMime
        } else {
            target.delete()
            null
        }
    } catch (ce: CancellationException) {
        targetFile?.delete()
        throw ce
    } catch (_: Throwable) {
        targetFile?.delete()
        null
    }
}
