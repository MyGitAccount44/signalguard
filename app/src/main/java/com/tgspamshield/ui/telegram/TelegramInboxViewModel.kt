package com.tgspamshield.ui.telegram

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.data.telegram.TelegramClient
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.domain.messaging.TelegramChatSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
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
)

class TelegramInboxViewModel(
    private val telegramClient: TelegramClient,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TelegramInboxUiState())
    val uiState: StateFlow<TelegramInboxUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null

    init {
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
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        refreshJob = viewModelScope.launch {
            try {
                val chats = telegramClient.getChats(50)
                _uiState.update { state ->
                    state.copy(
                        chats = chats,
                        filteredChats = applyFilter(chats, state.selectedFilter),
                        isLoading = false,
                        errorMessage = null,
                    )
                }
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

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun applyFilter(
        chats: List<TelegramChatSummary>,
        filter: TelegramChatFilter,
    ): List<TelegramChatSummary> = when (filter) {
        TelegramChatFilter.ALL -> chats
        TelegramChatFilter.DMS -> chats.filter { it.kind == TelegramChatKind.PRIVATE }
        TelegramChatFilter.GROUPS -> chats.filter {
            it.kind == TelegramChatKind.BASIC_GROUP || it.kind == TelegramChatKind.SUPERGROUP
        }
        TelegramChatFilter.CHANNELS -> chats.filter { it.kind == TelegramChatKind.CHANNEL }
    }

    companion object {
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
