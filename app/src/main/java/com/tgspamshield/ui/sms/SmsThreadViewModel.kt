package com.tgspamshield.ui.sms

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.SharedMediaItem
import com.tgspamshield.domain.messaging.ChatSearchMatcher
import com.tgspamshield.domain.repository.DraftRepository
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.IncomingSmsNotifier
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.sms.isSmsSenderInList
import com.tgspamshield.domain.sms.normalizeSmsSenderKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
    val replyingToMessage: SmsMessageRecord? = null,
    val showForwardDialogForText: String? = null,
    val scrollToBottomNonce: Int = 0,
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchMatchIds: List<Long> = emptyList(),
    val activeSearchMatchIndex: Int = -1,
    val searchJumpNonce: Int = 0,
    val isMuted: Boolean = false,
    val isSenderBlocked: Boolean = false,
    val isSenderAllowed: Boolean = false,
    val statusMessage: String? = null,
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
    private val draftRepository: DraftRepository? = null,
) : ViewModel() {

    private val cleanInitialMediaPath = initialMediaPath?.trim()?.takeIf { it.isNotEmpty() }
    private val cleanInitialMediaMime = if (cleanInitialMediaPath != null) {
        initialMediaMimeType?.trim()?.takeIf { it.isNotEmpty() } ?: "image/jpeg"
    } else {
        null
    }
    private var appliedShareNonce: Long = initialShareNonce
    private var draftSaveJob: Job? = null

    private val resolvedInitialDraft: String = initialDraft.ifEmpty {
        if (initialThreadId > 0L) {
            draftRepository?.drafts?.value?.get(DraftRepository.smsKey(initialThreadId)).orEmpty()
        } else {
            ""
        }
    }

    private val initialSettingsSnapshot = settingsRepository?.settings?.value

    private val _uiState = MutableStateFlow(
        SmsThreadUiState(
            threadId = initialThreadId,
            address = initialAddress,
            draft = resolvedInitialDraft,
            stagedMediaPath = cleanInitialMediaPath,
            stagedMediaMimeType = cleanInitialMediaMime,
            defaultReactionEmoji = initialSettingsSnapshot?.defaultReactionEmoji
                ?.ifBlank { "❤️" } ?: "❤️",
            isMuted = initialThreadId > 0L &&
                initialSettingsSnapshot?.mutedSmsThreadIds?.contains(initialThreadId) == true,
            isSenderBlocked = initialSettingsSnapshot != null &&
                isSmsSenderInList(initialAddress, initialSettingsSnapshot.smsBlockedSenders),
            isSenderAllowed = initialSettingsSnapshot != null &&
                isSmsSenderInList(initialAddress, initialSettingsSnapshot.smsAllowedSenders),
        ),
    )
    val uiState: StateFlow<SmsThreadUiState> = _uiState.asStateFlow()

    init {
        if (initialThreadId > 0L) {
            incomingSmsNotifier?.activeThreadId = initialThreadId
            incomingSmsNotifier?.cancelThreadNotification(initialThreadId)
        }
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    val emoji = settings.defaultReactionEmoji.ifBlank { "❤️" }
                    _uiState.update { state ->
                        state.copy(
                            defaultReactionEmoji = emoji,
                            isMuted = state.threadId > 0L && state.threadId in settings.mutedSmsThreadIds,
                            isSenderBlocked = isSmsSenderInList(state.address, settings.smsBlockedSenders),
                            isSenderAllowed = isSmsSenderInList(state.address, settings.smsAllowedSenders),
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

    fun onDraftTextChanged(value: String) {
        onDraftChange(value)
    }

    fun onDraftChange(value: String) {
        _uiState.update { it.copy(draft = value) }
        scheduleDraftSave(value)
    }

    fun startReply(message: SmsMessageRecord) {
        _uiState.update {
            it.copy(
                replyingToMessage = message,
                actionMenuMessage = null,
            )
        }
    }

    fun cancelReply() {
        _uiState.update { it.copy(replyingToMessage = null) }
    }

    private fun scheduleDraftSave(value: String) {
        val repo = draftRepository ?: return
        val threadId = _uiState.value.threadId
        if (threadId <= 0L) return
        val key = DraftRepository.smsKey(threadId)
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            delay(300L)
            repo.saveDraft(key, value)
        }
    }

    private fun clearSavedDraft(threadId: Long = _uiState.value.threadId) {
        draftSaveJob?.cancel()
        draftSaveJob = null
        val repo = draftRepository ?: return
        if (threadId <= 0L) return
        val key = DraftRepository.smsKey(threadId)
        viewModelScope.launch {
            repo.clearDraft(key)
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
                _uiState.update { state ->
                    val (matches, index) = recomputeSmsSearchMatches(
                        messages = messages,
                        isSearchOpen = state.isSearchOpen,
                        query = state.searchQuery,
                        previousMatchId = state.searchMatchIds.getOrNull(state.activeSearchMatchIndex),
                    )
                    state.copy(
                        messages = messages,
                        searchMatchIds = matches,
                        activeSearchMatchIndex = index,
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
        val rawBody = current.draft.trim()
        val replyTarget = current.replyingToMessage
        val stagedPath = current.stagedMediaPath
        val stagedMime = current.stagedMediaMimeType
        if (address.isBlank() || (rawBody.isBlank() && stagedPath.isNullOrBlank())) return

        if (!hasSendPermission) {
            _uiState.update {
                it.copy(errorMessage = "Grant SEND_SMS permission to send messages.")
            }
            return
        }

        val body = if (rawBody.isNotBlank()) {
            formatSmsReplyBody(replyTarget, rawBody)
        } else {
            ""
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

                    clearSavedDraft(resolvedThreadId)
                    if (currentThreadId > 0L && currentThreadId != resolvedThreadId) {
                        clearSavedDraft(currentThreadId)
                    }
                    _uiState.update {
                        it.copy(
                            threadId = resolvedThreadId,
                            draft = "",
                            replyingToMessage = null,
                            stagedMediaPath = null,
                            stagedMediaMimeType = null,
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
                        _uiState.update { state ->
                            val (matches, index) = recomputeSmsSearchMatches(
                                messages = refreshed,
                                isSearchOpen = state.isSearchOpen,
                                query = state.searchQuery,
                                previousMatchId = state.searchMatchIds.getOrNull(state.activeSearchMatchIndex),
                            )
                            state.copy(
                                messages = refreshed,
                                searchMatchIds = matches,
                                activeSearchMatchIndex = index,
                                scrollToBottomNonce = state.scrollToBottomNonce + 1,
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

                clearSavedDraft(updatedThreadId)
                if (currentThreadId > 0L && currentThreadId != updatedThreadId) {
                    clearSavedDraft(currentThreadId)
                }
                _uiState.update {
                    it.copy(
                        threadId = updatedThreadId,
                        draft = "",
                        replyingToMessage = null,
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
                    _uiState.update { state ->
                        val (matches, index) = recomputeSmsSearchMatches(
                            messages = refreshed,
                            isSearchOpen = state.isSearchOpen,
                            query = state.searchQuery,
                            previousMatchId = state.searchMatchIds.getOrNull(state.activeSearchMatchIndex),
                        )
                        state.copy(
                            messages = refreshed,
                            searchMatchIds = matches,
                            activeSearchMatchIndex = index,
                            scrollToBottomNonce = state.scrollToBottomNonce + 1,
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

                if (successCount > 0) {
                    clearSavedDraft(resolvedThreadId)
                    if (currentThreadId > 0L && currentThreadId != resolvedThreadId) {
                        clearSavedDraft(currentThreadId)
                    }
                }
                _uiState.update {
                    it.copy(
                        threadId = resolvedThreadId,
                        draft = if (successCount > 0) "" else it.draft,
                        replyingToMessage = if (successCount > 0) null else it.replyingToMessage,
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

    fun openSearch() {
        _uiState.update { state ->
            val (matches, index) = recomputeSmsSearchMatches(
                messages = state.messages,
                isSearchOpen = true,
                query = state.searchQuery,
                previousMatchId = null,
            )
            state.copy(
                isSearchOpen = true,
                searchMatchIds = matches,
                activeSearchMatchIndex = index,
                searchJumpNonce = if (matches.isNotEmpty()) state.searchJumpNonce + 1 else state.searchJumpNonce,
            )
        }
    }

    fun closeSearch() {
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                searchQuery = "",
                searchMatchIds = emptyList(),
                activeSearchMatchIndex = -1,
            )
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { state ->
            val (matches, index) = recomputeSmsSearchMatches(
                messages = state.messages,
                isSearchOpen = true,
                query = query,
                previousMatchId = null,
            )
            state.copy(
                isSearchOpen = true,
                searchQuery = query,
                searchMatchIds = matches,
                activeSearchMatchIndex = index,
                searchJumpNonce = if (matches.isNotEmpty()) state.searchJumpNonce + 1 else state.searchJumpNonce,
            )
        }
    }

    fun nextSearchMatch() {
        _uiState.update { state ->
            val count = state.searchMatchIds.size
            if (count == 0) return@update state
            val nextIndex = if (state.activeSearchMatchIndex < 0) 0 else (state.activeSearchMatchIndex + 1) % count
            state.copy(
                activeSearchMatchIndex = nextIndex,
                searchJumpNonce = state.searchJumpNonce + 1,
            )
        }
    }

    fun prevSearchMatch() {
        _uiState.update { state ->
            val count = state.searchMatchIds.size
            if (count == 0) return@update state
            val prevIndex = if (state.activeSearchMatchIndex <= 0) {
                count - 1
            } else {
                (state.activeSearchMatchIndex - 1 + count) % count
            }
            state.copy(
                activeSearchMatchIndex = prevIndex,
                searchJumpNonce = state.searchJumpNonce + 1,
            )
        }
    }

    fun toggleMute() {
        val repo = settingsRepository ?: return
        val threadId = _uiState.value.threadId
        if (threadId <= 0L) return
        val targetMuted = !_uiState.value.isMuted
        viewModelScope.launch {
            try {
                repo.setSmsThreadMuted(threadId, targetMuted)
                _uiState.update {
                    it.copy(
                        isMuted = targetMuted,
                        statusMessage = if (targetMuted) {
                            "Notifications muted"
                        } else {
                            "Notifications unmuted"
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to update notification mute setting.")
                }
            }
        }
    }

    fun toggleBlockSender() {
        val repo = settingsRepository ?: return
        val address = _uiState.value.address.trim()
        val key = normalizeSmsSenderKey(address)
        if (key.isEmpty()) return
        val currentlyBlocked = _uiState.value.isSenderBlocked
        viewModelScope.launch {
            try {
                if (currentlyBlocked) {
                    repo.removeSmsBlockedSender(key)
                    _uiState.update {
                        it.copy(
                            isSenderBlocked = false,
                            statusMessage = "Sender removed from blocklist",
                        )
                    }
                } else {
                    repo.removeSmsAllowedSender(key)
                    repo.addSmsBlockedSender(key)
                    _uiState.update {
                        it.copy(
                            isSenderBlocked = true,
                            isSenderAllowed = false,
                            statusMessage = "Sender blocked",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to update blocked sender.")
                }
            }
        }
    }

    fun toggleAllowSender() {
        val repo = settingsRepository ?: return
        val address = _uiState.value.address.trim()
        val key = normalizeSmsSenderKey(address)
        if (key.isEmpty()) return
        val currentlyAllowed = _uiState.value.isSenderAllowed
        viewModelScope.launch {
            try {
                if (currentlyAllowed) {
                    repo.removeSmsAllowedSender(key)
                    _uiState.update {
                        it.copy(
                            isSenderAllowed = false,
                            statusMessage = "Sender removed from Always Allow",
                        )
                    }
                } else {
                    repo.removeSmsBlockedSender(key)
                    repo.addSmsAllowedSender(key)
                    _uiState.update {
                        it.copy(
                            isSenderAllowed = true,
                            isSenderBlocked = false,
                            statusMessage = "Sender added to Always Allow",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to update allowed sender.")
                }
            }
        }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        val currentThreadId = _uiState.value.threadId
        if (draftRepository != null && currentThreadId > 0L && draftSaveJob?.isActive == true) {
            val textToFlush = _uiState.value.draft
            val key = DraftRepository.smsKey(currentThreadId)
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                draftRepository.saveDraft(key, textToFlush)
            }
        }
        draftSaveJob?.cancel()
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
            draftRepository: DraftRepository? = null,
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
                    draftRepository = draftRepository,
                ) as T
            }
        }
    }
}

internal fun formatSmsReplyBody(replyTarget: SmsMessageRecord?, rawBody: String): String {
    val trimmedBody = rawBody.trim()
    if (replyTarget == null) return trimmedBody
    val snippet = replyTarget.body
        .replace(Regex("\\s+"), " ")
        .trim()
        .let { clean ->
            when {
                clean.isNotEmpty() -> clean.take(80)
                !replyTarget.mediaUri.isNullOrBlank() -> "[Media]"
                else -> ""
            }
        }
    if (snippet.isEmpty()) return trimmedBody
    return if (trimmedBody.isEmpty()) {
        "> $snippet"
    } else {
        "> $snippet\n$trimmedBody"
    }
}

private fun recomputeSmsSearchMatches(
    messages: List<SmsMessageRecord>,
    isSearchOpen: Boolean,
    query: String,
    previousMatchId: Long?,
): Pair<List<Long>, Int> {
    if (!isSearchOpen || query.isBlank()) {
        return emptyList<Long>() to -1
    }
    val matches = ChatSearchMatcher.findMatchingMessageIds(
        messages = messages.map { it.id to it.body },
        query = query,
    )
    if (matches.isEmpty()) return emptyList<Long>() to -1
    val preservedIdx = previousMatchId?.let { matches.indexOf(it) }?.takeIf { it >= 0 } ?: 0
    return matches to preservedIdx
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
