package com.tgspamshield.ui.telegram

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TelegramChatFilter(val label: String) {
    ALL("All"),
    DMS("DMs"),
    GROUPS("Groups"),
    CHANNELS("Channels"),
}

data class TelegramInboxUiState(
    val chats: List<TelegramChatSummary> = emptyList(),
    val filteredChats: List<TelegramChatSummary> = emptyList(),
    val selectedFilter: TelegramChatFilter = TelegramChatFilter.ALL,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val downloadedAvatarPaths: Map<Int, String> = emptyMap(),
    val downloadedThumbnailPaths: Map<Int, String> = emptyMap(),
    val selectedChatIds: Set<Long> = emptySet(),
    val onlineUserIds: Set<Long> = emptySet(),
)

class TelegramInboxViewModel(
    private val telegramClient: TelegramClient,
) : ViewModel() {

    private val _uiState = MutableStateFlow(createInitialUiState())
    val uiState: StateFlow<TelegramInboxUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null
    private var pendingRefresh: Boolean = false
    private val downloadingAvatarFileIds = mutableSetOf<Int>()
    private val failedAvatarFileIds = mutableSetOf<Int>()
    private val downloadingThumbnailFileIds = mutableSetOf<Int>()
    private val failedThumbnailFileIds = mutableSetOf<Int>()

    init {
        requestMissingAvatars(_uiState.value.chats)
        requestMissingThumbnails(_uiState.value.chats)
        refresh()
        viewModelScope.launch {
            @OptIn(FlowPreview::class)
            telegramClient.chatUpdates
                .debounce(CHAT_UPDATES_DEBOUNCE_MS)
                .collect {
                    refresh()
                }
        }
        viewModelScope.launch {
            telegramClient.onlineUserIds.collect { onlineIds ->
                _uiState.update { state ->
                    val updatedChats = state.chats.map { chat ->
                        if (chat.kind == TelegramChatKind.PRIVATE && chat.peerUserId != null) {
                            val online = !chat.isBot && chat.peerUserId in onlineIds
                            if (chat.isOnline != online) chat.copy(isOnline = online) else chat
                        } else {
                            chat
                        }
                    }
                    state.copy(
                        chats = updatedChats,
                        filteredChats = applyFilter(updatedChats, state.selectedFilter),
                        onlineUserIds = onlineIds,
                    )
                }
            }
        }
    }

    private fun createInitialUiState(): TelegramInboxUiState {
        val onlineIds = telegramClient.onlineUserIds.value
        val cached = telegramClient.cachedChats.value
            .filterNot { it.isArchived }
            .map { chat ->
                if (chat.kind == TelegramChatKind.PRIVATE && chat.peerUserId != null) {
                    chat.copy(isOnline = !chat.isBot && (chat.isOnline || chat.peerUserId in onlineIds))
                } else {
                    chat
                }
            }
        return TelegramInboxUiState(
            chats = cached,
            filteredChats = applyFilter(cached, TelegramChatFilter.ALL),
            onlineUserIds = onlineIds,
        )
    }

    fun refresh() {
        if (refreshJob?.isActive == true) {
            pendingRefresh = true
            return
        }
        val hasCachedChats = _uiState.value.chats.isNotEmpty()
        _uiState.update {
            it.copy(
                isLoading = !hasCachedChats,
                errorMessage = null,
            )
        }
        refreshJob = viewModelScope.launch {
            do {
                pendingRefresh = false
                try {
                    val chats = telegramClient.getChats(50).filterNot { it.isArchived }
                    val visibleIds = chats.mapTo(mutableSetOf()) { it.chatId }
                    _uiState.update { state ->
                        state.copy(
                            chats = chats,
                            filteredChats = applyFilter(chats, state.selectedFilter),
                            isLoading = false,
                            errorMessage = null,
                            selectedChatIds = state.selectedChatIds.intersect(visibleIds),
                        )
                    }
                    requestMissingAvatars(chats)
                    requestMissingThumbnails(chats)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = e.message ?: "Failed to load Telegram chats.",
                        )
                    }
                }
                if (pendingRefresh) {
                    delay(REFRESH_COALESCE_DELAY_MS)
                }
            } while (pendingRefresh)
        }
    }

    fun selectFilter(filter: TelegramChatFilter) {
        _uiState.update { state ->
            state.copy(
                selectedFilter = filter,
                filteredChats = applyFilter(state.chats, filter),
            )
        }
    }

    fun toggleChatSelection(chatId: Long) {
        _uiState.update { state ->
            val updated = if (chatId in state.selectedChatIds) {
                state.selectedChatIds - chatId
            } else {
                state.selectedChatIds + chatId
            }
            state.copy(selectedChatIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedChatIds = emptySet()) }
    }

    fun toggleMuteSelected() {
        val state = _uiState.value
        val selectedIds = state.selectedChatIds.toList()
        if (selectedIds.isEmpty()) return
        val selectedChats = state.chats.filter { it.chatId in selectedIds }
        val allMuted = selectedChats.isNotEmpty() && selectedChats.all { it.isMuted }
        viewModelScope.launch {
            try {
                selectedIds.forEach { chatId ->
                    telegramClient.setChatMuted(chatId, !allMuted)
                }
                clearSelection()
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = e.message ?: "Failed to update mute status.")
                }
            }
        }
    }

    fun archiveSelected() {
        val selectedIds = _uiState.value.selectedChatIds.toList()
        if (selectedIds.isEmpty()) return
        viewModelScope.launch {
            try {
                selectedIds.forEach { chatId ->
                    telegramClient.setChatArchived(chatId, true)
                }
                clearSelection()
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = e.message ?: "Failed to archive chats.")
                }
            }
        }
    }

    fun deleteSelected() {
        val selectedIds = _uiState.value.selectedChatIds.toList()
        if (selectedIds.isEmpty()) return
        viewModelScope.launch {
            try {
                selectedIds.forEach { chatId ->
                    telegramClient.deleteChatLocal(chatId)
                }
                clearSelection()
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = e.message ?: "Failed to delete chats.")
                }
            }
        }
    }

    suspend fun loadContacts(): List<UserProfile> = telegramClient.getContacts()

    suspend fun createPrivateChat(userId: Long): TelegramChatSummary =
        telegramClient.createPrivateChat(userId)

    suspend fun createBasicGroupChat(userIds: List<Long>, title: String): TelegramChatSummary =
        telegramClient.createBasicGroupChat(userIds, title)

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun requestMissingAvatars(chats: List<TelegramChatSummary>) {
        chats.forEach { chat ->
            val fileId = chat.avatarFileId ?: return@forEach
            if (!chat.avatarLocalPath.isNullOrBlank() ||
                fileId <= 0 ||
                fileId in _uiState.value.downloadedAvatarPaths ||
                fileId in downloadingAvatarFileIds ||
                fileId in failedAvatarFileIds
            ) {
                return@forEach
            }
            downloadingAvatarFileIds.add(fileId)
            viewModelScope.launch {
                try {
                    val path = telegramClient.downloadFile(fileId)
                    if (!path.isNullOrBlank()) {
                        _uiState.update { state ->
                            state.copy(
                                downloadedAvatarPaths = state.downloadedAvatarPaths + (fileId to path),
                            )
                        }
                    } else {
                        failedAvatarFileIds.add(fileId)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failedAvatarFileIds.add(fileId)
                } finally {
                    downloadingAvatarFileIds.remove(fileId)
                }
            }
        }
    }

    private fun requestMissingThumbnails(chats: List<TelegramChatSummary>) {
        chats.forEach { chat ->
            val fileId = chat.lastMessageThumbnailFileId ?: return@forEach
            if (!chat.lastMessageThumbnailPath.isNullOrBlank() ||
                fileId <= 0 ||
                fileId in _uiState.value.downloadedThumbnailPaths ||
                fileId in downloadingThumbnailFileIds ||
                fileId in failedThumbnailFileIds
            ) {
                return@forEach
            }
            downloadingThumbnailFileIds.add(fileId)
            viewModelScope.launch {
                try {
                    val path = telegramClient.downloadFile(fileId)
                    if (!path.isNullOrBlank()) {
                        _uiState.update { state ->
                            state.copy(
                                downloadedThumbnailPaths = state.downloadedThumbnailPaths + (fileId to path),
                            )
                        }
                    } else {
                        failedThumbnailFileIds.add(fileId)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failedThumbnailFileIds.add(fileId)
                } finally {
                    downloadingThumbnailFileIds.remove(fileId)
                }
            }
        }
    }

    private fun applyFilter(
        chats: List<TelegramChatSummary>,
        filter: TelegramChatFilter,
    ): List<TelegramChatSummary> {
        val visible = chats.filterNot { it.isArchived }
        return when (filter) {
            TelegramChatFilter.ALL -> visible
            TelegramChatFilter.DMS -> visible.filter { it.kind == TelegramChatKind.PRIVATE }
            TelegramChatFilter.GROUPS -> visible.filter {
                it.kind == TelegramChatKind.BASIC_GROUP || it.kind == TelegramChatKind.SUPERGROUP
            }
            TelegramChatFilter.CHANNELS -> visible.filter { it.kind == TelegramChatKind.CHANNEL }
        }
    }

    companion object {
        private const val REFRESH_COALESCE_DELAY_MS = 350L
        private const val CHAT_UPDATES_DEBOUNCE_MS = 350L

        fun factory(telegramClient: TelegramClient): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(TelegramInboxViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return TelegramInboxViewModel(telegramClient = telegramClient) as T
                }
            }
    }
}
