package com.tgspamshield.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.messaging.InboxSourceFilter
import com.tgspamshield.domain.messaging.MessageSource
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.UnifiedConversation
import com.tgspamshield.domain.messaging.UnifiedInboxMerger
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.sms.SmsThreadSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UnifiedInboxUiState(
    val items: List<UnifiedConversation> = emptyList(),
    val selectedFilter: InboxSourceFilter = InboxSourceFilter.ALL,
    val selectedKeys: Set<String> = emptySet(),
    val downloadedAvatarPaths: Map<Int, String> = emptyMap(),
    val downloadedThumbnailPaths: Map<Int, String> = emptyMap(),
    val onlineUserIds: Set<Long> = emptySet(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

class UnifiedInboxViewModel(
    private val telegramClient: TelegramClient,
    private val smsStore: SmsStore,
    private val settingsRepository: SettingsRepository? = null,
) : ViewModel() {

    private var cachedTelegramChats: List<TelegramChatSummary> = telegramClient.cachedChats.value
    private var cachedSmsThreads: List<SmsThreadSummary> = smsStore.cachedThreads.value
    private var currentMutedSmsThreadIds: Set<Long> =
        settingsRepository?.settings?.value?.mutedSmsThreadIds.orEmpty()
    private var currentOnlineUserIds: Set<Long> = telegramClient.onlineUserIds.value

    private val _uiState = MutableStateFlow(
        UnifiedInboxUiState(
            items = UnifiedInboxMerger.merge(
                telegramChats = cachedTelegramChats,
                smsThreads = cachedSmsThreads,
                filter = InboxSourceFilter.ALL,
                mutedSmsThreadIds = currentMutedSmsThreadIds,
                onlineUserIds = currentOnlineUserIds,
            ),
            onlineUserIds = currentOnlineUserIds,
        ),
    )
    val uiState: StateFlow<UnifiedInboxUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null
    private val inFlightAvatarFileIds = mutableSetOf<Int>()
    private val failedAvatarFileIds = mutableSetOf<Int>()
    private val inFlightThumbnailFileIds = mutableSetOf<Int>()
    private val failedThumbnailFileIds = mutableSetOf<Int>()

    init {
        enqueueMissingAvatarDownloads(cachedTelegramChats)
        enqueueMissingThumbnailDownloads(cachedTelegramChats)
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    if (currentMutedSmsThreadIds != settings.mutedSmsThreadIds) {
                        currentMutedSmsThreadIds = settings.mutedSmsThreadIds
                        _uiState.update { current ->
                            current.copy(
                                items = UnifiedInboxMerger.merge(
                                    telegramChats = cachedTelegramChats,
                                    smsThreads = cachedSmsThreads,
                                    filter = current.selectedFilter,
                                    mutedSmsThreadIds = currentMutedSmsThreadIds,
                                    onlineUserIds = currentOnlineUserIds,
                                ),
                            )
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            telegramClient.onlineUserIds.collect { onlineIds ->
                if (currentOnlineUserIds != onlineIds) {
                    currentOnlineUserIds = onlineIds
                    cachedTelegramChats = cachedTelegramChats.map { chat ->
                        if (chat.kind == TelegramChatKind.PRIVATE && chat.peerUserId != null) {
                            val online = chat.peerUserId in onlineIds
                            if (chat.isOnline != online) chat.copy(isOnline = online) else chat
                        } else {
                            chat
                        }
                    }
                    _uiState.update { current ->
                        current.copy(
                            onlineUserIds = onlineIds,
                            items = UnifiedInboxMerger.merge(
                                telegramChats = cachedTelegramChats,
                                smsThreads = cachedSmsThreads,
                                filter = current.selectedFilter,
                                mutedSmsThreadIds = currentMutedSmsThreadIds,
                                onlineUserIds = onlineIds,
                            ),
                        )
                    }
                }
            }
        }
        refresh()
        viewModelScope.launch {
            telegramClient.chatUpdates
                .conflate()
                .collect {
                    refresh()
                }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        _uiState.update { it.copy(isLoading = it.items.isEmpty(), errorMessage = null) }
        refreshJob = viewModelScope.launch {
            val (telegramResult, smsResult) = coroutineScope {
                val telegramDeferred = async {
                    try {
                        Result.success(telegramClient.getChats(50))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                }
                val smsDeferred = async {
                    try {
                        Result.success(smsStore.getThreads())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                }
                telegramDeferred.await() to smsDeferred.await()
            }

            if (telegramResult.isSuccess) {
                cachedTelegramChats = telegramResult.getOrThrow()
                enqueueMissingAvatarDownloads(cachedTelegramChats)
                enqueueMissingThumbnailDownloads(cachedTelegramChats)
            }
            if (smsResult.isSuccess) {
                cachedSmsThreads = smsResult.getOrThrow()
            }

            val telegramError = telegramResult.exceptionOrNull()
            val smsError = smsResult.exceptionOrNull()
            val bothFailed = telegramError != null && smsError != null

            _uiState.update { current ->
                val filter = current.selectedFilter
                val filterIncludesTelegram =
                    filter == InboxSourceFilter.ALL || filter == InboxSourceFilter.TELEGRAM
                val errorMessage = when {
                    bothFailed ->
                        telegramError?.message ?: smsError?.message ?: "Failed to load messages."
                    telegramError != null && filterIncludesTelegram ->
                        telegramError.message ?: "Failed to load Telegram chats."
                    else -> null
                }
                current.copy(
                    items = UnifiedInboxMerger.merge(
                        telegramChats = cachedTelegramChats,
                        smsThreads = cachedSmsThreads,
                        filter = filter,
                        mutedSmsThreadIds = currentMutedSmsThreadIds,
                        onlineUserIds = currentOnlineUserIds,
                    ),
                    isLoading = false,
                    errorMessage = errorMessage,
                )
            }
        }
    }

    private fun enqueueMissingAvatarDownloads(chats: List<TelegramChatSummary>) {
        val existingPaths = _uiState.value.downloadedAvatarPaths
        for (chat in chats) {
            val fileId = chat.avatarFileId ?: continue
            if (fileId <= 0 ||
                !chat.avatarLocalPath.isNullOrBlank() ||
                fileId in existingPaths ||
                fileId in inFlightAvatarFileIds ||
                fileId in failedAvatarFileIds
            ) {
                continue
            }
            inFlightAvatarFileIds.add(fileId)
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
                } catch (_: Throwable) {
                    failedAvatarFileIds.add(fileId)
                } finally {
                    inFlightAvatarFileIds.remove(fileId)
                }
            }
        }
    }

    private fun enqueueMissingThumbnailDownloads(chats: List<TelegramChatSummary>) {
        val existingPaths = _uiState.value.downloadedThumbnailPaths
        for (chat in chats) {
            val fileId = chat.lastMessageThumbnailFileId ?: continue
            if (fileId <= 0 ||
                !chat.lastMessageThumbnailPath.isNullOrBlank() ||
                fileId in existingPaths ||
                fileId in inFlightThumbnailFileIds ||
                fileId in failedThumbnailFileIds
            ) {
                continue
            }
            inFlightThumbnailFileIds.add(fileId)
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
                } catch (_: Throwable) {
                    failedThumbnailFileIds.add(fileId)
                } finally {
                    inFlightThumbnailFileIds.remove(fileId)
                }
            }
        }
    }

    fun selectFilter(filter: InboxSourceFilter) {
        _uiState.update { current ->
            current.copy(
                selectedFilter = filter,
                items = UnifiedInboxMerger.merge(
                    telegramChats = cachedTelegramChats,
                    smsThreads = cachedSmsThreads,
                    filter = filter,
                    mutedSmsThreadIds = currentMutedSmsThreadIds,
                    onlineUserIds = currentOnlineUserIds,
                ),
            )
        }
    }

    fun toggleSelection(key: String) {
        _uiState.update { current ->
            val updated = if (key in current.selectedKeys) {
                current.selectedKeys - key
            } else {
                current.selectedKeys + key
            }
            current.copy(selectedKeys = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedKeys = emptySet()) }
    }

    fun toggleMuteSelected() {
        val current = _uiState.value
        val selectedItems = current.items.filter { it.key in current.selectedKeys }
        if (selectedItems.isEmpty()) return
        val allMuted = selectedItems.all { it.isMuted }
        viewModelScope.launch {
            try {
                for (item in selectedItems) {
                    when (item.source) {
                        MessageSource.TELEGRAM -> telegramClient.setChatMuted(item.id, !allMuted)
                        MessageSource.SMS -> settingsRepository?.setSmsThreadMuted(item.id, !allMuted)
                    }
                }
                _uiState.update { it.copy(selectedKeys = emptySet()) }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to update mute state.")
                }
            }
        }
    }

    fun archiveSelectedTelegram() {
        val current = _uiState.value
        val selectedTelegram = current.items.filter {
            it.key in current.selectedKeys && it.source == MessageSource.TELEGRAM
        }
        if (selectedTelegram.isEmpty()) return
        viewModelScope.launch {
            try {
                for (item in selectedTelegram) {
                    telegramClient.setChatArchived(item.id, true)
                }
                _uiState.update { it.copy(selectedKeys = emptySet()) }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to archive selected chats.")
                }
            }
        }
    }

    fun deleteSelected() {
        val current = _uiState.value
        val selectedItems = current.items.filter { it.key in current.selectedKeys }
        if (selectedItems.isEmpty()) return
        viewModelScope.launch {
            try {
                for (item in selectedItems) {
                    when (item.source) {
                        MessageSource.TELEGRAM -> telegramClient.deleteChatLocal(item.id)
                        MessageSource.SMS -> smsStore.deleteThread(item.id)
                    }
                }
                _uiState.update { it.copy(selectedKeys = emptySet()) }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to delete selected conversations.")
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

    companion object {
        fun factory(
            telegramClient: TelegramClient,
            smsStore: SmsStore,
            settingsRepository: SettingsRepository? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(UnifiedInboxViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return UnifiedInboxViewModel(
                        telegramClient = telegramClient,
                        smsStore = smsStore,
                        settingsRepository = settingsRepository,
                    ) as T
                }
            }
    }
}
