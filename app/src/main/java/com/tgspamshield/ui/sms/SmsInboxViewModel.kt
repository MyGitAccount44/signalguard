package com.tgspamshield.ui.sms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tgspamshield.domain.repository.SettingsRepository
import com.tgspamshield.domain.sms.SmsStore
import com.tgspamshield.domain.sms.SmsThreadSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SmsInboxUiState(
    val threads: List<SmsThreadSummary> = emptyList(),
    val selectedThreadIds: Set<Long> = emptySet(),
    val mutedThreadIds: Set<Long> = emptySet(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

class SmsInboxViewModel(
    private val smsStore: SmsStore,
    private val settingsRepository: SettingsRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SmsInboxUiState(
            threads = smsStore.cachedThreads.value,
            mutedThreadIds = settingsRepository?.settings?.value?.mutedSmsThreadIds.orEmpty(),
        ),
    )
    val uiState: StateFlow<SmsInboxUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null

    init {
        if (settingsRepository != null) {
            viewModelScope.launch {
                settingsRepository.settings.collect { settings ->
                    _uiState.update { it.copy(mutedThreadIds = settings.mutedSmsThreadIds) }
                }
            }
        }
        refresh()
    }

    fun refresh() {
        refreshJob?.cancel()
        _uiState.update { it.copy(isLoading = it.threads.isEmpty(), errorMessage = null) }
        refreshJob = viewModelScope.launch {
            try {
                val threads = smsStore.getThreads()
                _uiState.update {
                    it.copy(
                        threads = threads,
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
                        errorMessage = t.message ?: "Failed to load SMS threads.",
                    )
                }
            }
        }
    }

    fun toggleThreadSelection(threadId: Long) {
        _uiState.update { current ->
            val updated = if (threadId in current.selectedThreadIds) {
                current.selectedThreadIds - threadId
            } else {
                current.selectedThreadIds + threadId
            }
            current.copy(selectedThreadIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedThreadIds = emptySet()) }
    }

    fun toggleMuteSelected() {
        val current = _uiState.value
        val selectedIds = current.selectedThreadIds
        if (selectedIds.isEmpty()) return
        val repo = settingsRepository ?: return
        val allMuted = selectedIds.all { it in current.mutedThreadIds }
        viewModelScope.launch {
            try {
                for (threadId in selectedIds) {
                    repo.setSmsThreadMuted(threadId, !allMuted)
                }
                _uiState.update { it.copy(selectedThreadIds = emptySet()) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to update mute state.")
                }
            }
        }
    }

    fun deleteSelected() {
        val selectedIds = _uiState.value.selectedThreadIds
        if (selectedIds.isEmpty()) return
        viewModelScope.launch {
            try {
                for (threadId in selectedIds) {
                    smsStore.deleteThread(threadId)
                }
                _uiState.update { it.copy(selectedThreadIds = emptySet()) }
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

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    companion object {
        fun factory(
            smsStore: SmsStore,
            settingsRepository: SettingsRepository? = null,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(SmsInboxViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return SmsInboxViewModel(
                        smsStore = smsStore,
                        settingsRepository = settingsRepository,
                    ) as T
                }
            }
    }
}
