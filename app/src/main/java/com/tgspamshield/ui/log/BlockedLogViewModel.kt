package com.tgspamshield.ui.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.processor.EventProcessor
import com.tgspamshield.domain.repository.BlockedEventRepository
import com.tgspamshield.domain.sms.SmsProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BlockedLogUiState(
    val events: List<BlockedEvent> = emptyList(),
    val unblockingEventIds: Set<Long> = emptySet(),
    val showClearConfirmDialog: Boolean = false,
    val errorMessage: String? = null,
)

class BlockedLogViewModel(
    private val blockedEventRepository: BlockedEventRepository,
    private val eventProcessor: EventProcessor,
    private val smsProcessor: SmsProcessor? = null,
) : ViewModel() {

    private val _unblockingEventIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _showClearConfirmDialog = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<BlockedLogUiState> = combine(
        blockedEventRepository.observeAll(),
        _unblockingEventIds,
        _showClearConfirmDialog,
        _errorMessage,
    ) { events, unblockingEventIds, showClearConfirmDialog, errorMessage ->
        BlockedLogUiState(
            events = events,
            unblockingEventIds = unblockingEventIds,
            showClearConfirmDialog = showClearConfirmDialog,
            errorMessage = errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BlockedLogUiState(),
    )

    fun requestClearLog() {
        _showClearConfirmDialog.value = true
    }

    fun dismissClearLogDialog() {
        _showClearConfirmDialog.value = false
    }

    fun confirmClearLog() {
        _showClearConfirmDialog.value = false
        viewModelScope.launch {
            try {
                blockedEventRepository.clearAll()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message ?: "Failed to clear blocked log."
            }
        }
    }

    fun unblockAndAllow(event: BlockedEvent) {
        if (event.unblocked || event.id in _unblockingEventIds.value) return

        _unblockingEventIds.update { it + event.id }
        viewModelScope.launch {
            try {
                if (event.eventType == EventType.SMS_SPAM) {
                    val processor = smsProcessor
                        ?: throw IllegalStateException("SMS unblock is unavailable.")
                    processor.unblockSmsSender(event.senderDisplayName)
                    blockedEventRepository.markUnblocked(event.id)
                } else {
                    eventProcessor.unblockAndAllow(event)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _errorMessage.value = t.message ?: "Failed to unblock user."
            } finally {
                _unblockingEventIds.update { it - event.id }
            }
        }
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    companion object {
        fun factory(
            blockedEventRepository: BlockedEventRepository,
            eventProcessor: EventProcessor,
            smsProcessor: SmsProcessor? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(BlockedLogViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return BlockedLogViewModel(
                    blockedEventRepository = blockedEventRepository,
                    eventProcessor = eventProcessor,
                    smsProcessor = smsProcessor,
                ) as T
            }
        }
    }
}
