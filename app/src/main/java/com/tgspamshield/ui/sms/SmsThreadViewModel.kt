package com.tgspamshield.ui.sms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.domain.sms.SmsMessageRecord
import com.tgspamshield.domain.sms.SmsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SmsThreadUiState(
    val threadId: Long = 0L,
    val address: String = "",
    val displayName: String? = null,
    val messages: List<SmsMessageRecord> = emptyList(),
    val draft: String = "",
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    val errorMessage: String? = null,
)

class SmsThreadViewModel(
    private val smsStore: SmsStore,
    initialThreadId: Long,
    initialAddress: String,
    initialDraft: String = "",
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SmsThreadUiState(
            threadId = initialThreadId,
            address = initialAddress,
            draft = initialDraft,
        ),
    )
    val uiState: StateFlow<SmsThreadUiState> = _uiState.asStateFlow()

    init {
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
        _uiState.update { it.copy(draft = value) }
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
        if (address.isBlank() || body.isBlank()) return

        if (!hasSendPermission) {
            _uiState.update {
                it.copy(errorMessage = "Grant SEND_SMS permission to send messages.")
            }
            return
        }

        _uiState.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            try {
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

                _uiState.update {
                    it.copy(
                        threadId = updatedThreadId,
                        draft = "",
                        isSending = false,
                        errorMessage = saveWarning,
                    )
                }

                if (updatedThreadId > 0L) {
                    val refreshed = smsStore.getMessagesForThread(updatedThreadId)
                        .sortedWith(compareBy<SmsMessageRecord> { it.dateEpochMs }.thenBy { it.id })
                    _uiState.update { it.copy(messages = refreshed) }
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

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    companion object {
        fun factory(
            smsStore: SmsStore,
            initialThreadId: Long,
            initialAddress: String,
            initialDraft: String = "",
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
                ) as T
            }
        }
    }
}
