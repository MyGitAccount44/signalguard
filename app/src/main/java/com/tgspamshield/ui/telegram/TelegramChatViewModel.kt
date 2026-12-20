package com.tgspamshield.ui.telegram

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TelegramChatUiState(
    val chatId: Long,
    val title: String,
    val kind: TelegramChatKind,
    val peerUserId: Long? = null,
    val messages: List<TelegramChatMessage> = emptyList(),
    val draft: String = "",
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    val errorMessage: String? = null,
    val downloadedPaths: Map<Int, String> = emptyMap(),
    val downloadingFileIds: Set<Int> = emptySet(),
    val replyingTo: TelegramChatMessage? = null,
    val pendingPhotoPath: String? = null,
    val lightboxPhotoPath: String? = null,
    val actionMenuMessage: TelegramChatMessage? = null,
)

class TelegramChatViewModel(
    private val telegramClient: TelegramClient,
    private val chatId: Long,
    title: String,
    kind: TelegramChatKind,
    peerUserId: Long?,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        TelegramChatUiState(
            chatId = chatId,
            title = title,
            kind = kind,
            peerUserId = peerUserId,
        ),
    )
    val uiState: StateFlow<TelegramChatUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null
    private val markedReadMessageIds = mutableSetOf<Long>()
    private val failedDownloadFileIds = mutableSetOf<Int>()

    init {
        refresh()
        viewModelScope.launch {
            telegramClient.chatUpdates
                .filter { updatedChatId -> updatedChatId == chatId }
                .conflate()
                .collect {
                    refresh()
                }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        refreshJob = viewModelScope.launch {
            try {
                val loaded = telegramClient.getChatMessages(chatId, 50)
                    .sortedWith(compareBy<TelegramChatMessage> { it.timestampEpochMs }.thenBy { it.id })
                _uiState.update {
                    it.copy(
                        messages = loaded,
                        isLoading = false,
                        errorMessage = null,
                    )
                }
                loaded.forEach { message ->
                    val avatarFileId = message.senderAvatarFileId
                    if (message.senderAvatarLocalPath.isNullOrBlank() && avatarFileId != null && avatarFileId > 0) {
                        requestMediaDownload(avatarFileId)
                    }
                }
                val unreadIncomingIds = loaded
                    .filter { !it.isOutgoing && it.id !in markedReadMessageIds }
                    .map { it.id }
                if (unreadIncomingIds.isNotEmpty()) {
                    try {
                        markedReadMessageIds.addAll(unreadIncomingIds)
                        telegramClient.markChatRead(chatId, unreadIncomingIds)
                    } catch (e: CancellationException) {
                        markedReadMessageIds.removeAll(unreadIncomingIds.toSet())
                        throw e
                    } catch (_: Exception) {
                        // Read receipt failure is non-fatal.
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Failed to load Telegram messages.",
                    )
                }
            }
        }
    }

    fun onDraftChange(value: String) {
        _uiState.update { it.copy(draft = value) }
    }

    fun requestMediaDownload(fileId: Int) {
        val current = _uiState.value
        if (fileId <= 0 ||
            fileId in current.downloadedPaths ||
            fileId in current.downloadingFileIds ||
            fileId in failedDownloadFileIds
        ) {
            return
        }
        _uiState.update { it.copy(downloadingFileIds = it.downloadingFileIds + fileId) }
        viewModelScope.launch {
            try {
                val path = telegramClient.downloadFile(fileId)
                if (!path.isNullOrBlank()) {
                    _uiState.update { state ->
                        state.copy(
                            downloadedPaths = state.downloadedPaths + (fileId to path),
                            downloadingFileIds = state.downloadingFileIds - fileId,
                        )
                    }
                } else {
                    failedDownloadFileIds.add(fileId)
                    _uiState.update { state ->
                        state.copy(downloadingFileIds = state.downloadingFileIds - fileId)
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update { state ->
                    state.copy(downloadingFileIds = state.downloadingFileIds - fileId)
                }
                throw e
            } catch (_: Exception) {
                failedDownloadFileIds.add(fileId)
                _uiState.update { state ->
                    state.copy(downloadingFileIds = state.downloadingFileIds - fileId)
                }
            }
        }
    }

    fun startReply(message: TelegramChatMessage) {
        _uiState.update { it.copy(replyingTo = message, actionMenuMessage = null) }
    }

    fun cancelReply() {
        _uiState.update { it.copy(replyingTo = null) }
    }

    fun attachPhoto(localPath: String) {
        if (localPath.isNotBlank()) {
            _uiState.update { it.copy(pendingPhotoPath = localPath) }
        }
    }

    fun clearPendingPhoto() {
        _uiState.update { it.copy(pendingPhotoPath = null) }
    }

    fun openLightbox(localPath: String) {
        if (localPath.isNotBlank()) {
            _uiState.update { it.copy(lightboxPhotoPath = localPath) }
        }
    }

    fun closeLightbox() {
        _uiState.update { it.copy(lightboxPhotoPath = null) }
    }

    fun openMessageActions(message: TelegramChatMessage) {
        _uiState.update { it.copy(actionMenuMessage = message) }
    }

    fun closeMessageActions() {
        _uiState.update { it.copy(actionMenuMessage = null) }
    }

    fun toggleReaction(message: TelegramChatMessage, emoji: String) {
        _uiState.update { it.copy(actionMenuMessage = null) }
        val currentlyChosen = message.reactions.any { it.emoji == emoji && it.isChosen }
        viewModelScope.launch {
            try {
                telegramClient.toggleReaction(chatId, message.id, emoji, currentlyChosen)
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = e.message ?: "Failed to update reaction.")
                }
            }
        }
    }

    fun sendMessage() {
        val current = _uiState.value
        if (current.kind == TelegramChatKind.CHANNEL || current.isSending) {
            return
        }
        val photoPath = current.pendingPhotoPath?.takeIf { it.isNotBlank() }
        val text = current.draft.trim()
        if (photoPath == null && text.isEmpty()) return
        val replyToId = current.replyingTo?.id

        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val sentMessage = if (photoPath != null) {
                    telegramClient.sendPhotoMessage(
                        chatId = chatId,
                        localFilePath = photoPath,
                        caption = text,
                        replyToMessageId = replyToId,
                    )
                } else {
                    telegramClient.sendTextMessage(
                        chatId = chatId,
                        text = text,
                        replyToMessageId = replyToId,
                    )
                }
                _uiState.update { state ->
                    val updatedMessages = (state.messages.filterNot { it.id == sentMessage.id } + sentMessage)
                        .sortedWith(compareBy<TelegramChatMessage> { it.timestampEpochMs }.thenBy { it.id })
                    state.copy(
                        messages = updatedMessages,
                        draft = "",
                        pendingPhotoPath = null,
                        replyingTo = null,
                        isSending = false,
                        errorMessage = null,
                    )
                }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = e.message ?: "Failed to send message.",
                    )
                }
            }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    companion object {
        fun factory(
            telegramClient: TelegramClient,
            chatId: Long,
            title: String,
            kind: TelegramChatKind,
            peerUserId: Long?,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(TelegramChatViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return TelegramChatViewModel(
                    telegramClient = telegramClient,
                    chatId = chatId,
                    title = title,
                    kind = kind,
                    peerUserId = peerUserId,
                ) as T
            }
        }
    }
}
