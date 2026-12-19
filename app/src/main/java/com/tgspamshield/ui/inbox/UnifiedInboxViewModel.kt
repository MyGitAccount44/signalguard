package com.tgspamshield.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.messaging.InboxSourceFilter
import com.tgspamshield.domain.messaging.TelegramChatSummary
import com.tgspamshield.domain.messaging.UnifiedConversation
import com.tgspamshield.domain.messaging.UnifiedInboxMerger
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.sms.SmsThreadSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UnifiedInboxUiState(
    val items: List<UnifiedConversation> = emptyList(),
    val selectedFilter: InboxSourceFilter = InboxSourceFilter.ALL,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

class UnifiedInboxViewModel(
    private val telegramClient: TelegramClient,
    private val smsStore: SmsStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UnifiedInboxUiState())
    val uiState: StateFlow<UnifiedInboxUiState> = _uiState.asStateFlow()

    private var cachedTelegramChats: List<TelegramChatSummary> = emptyList()
    private var cachedSmsThreads: List<SmsThreadSummary> = emptyList()
    private var refreshJob: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            telegramClient.chatUpdates.collect {
                refresh()
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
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
            }
            cachedSmsThreads = smsResult.getOrElse { emptyList() }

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
                    ),
                    isLoading = false,
                    errorMessage = errorMessage,
                )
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
                ),
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    companion object {
        fun factory(
            telegramClient: TelegramClient,
            smsStore: SmsStore,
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
                    ) as T
                }
            }
    }
}
