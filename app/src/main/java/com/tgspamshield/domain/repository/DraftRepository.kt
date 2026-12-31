package com.tgspamshield.domain.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

interface DraftRepository {
    val drafts: StateFlow<Map<String, String>>
    suspend fun saveDraft(conversationKey: String, text: String)
    suspend fun clearDraft(conversationKey: String)

    companion object {
        fun telegramKey(chatId: Long): String = "tg_$chatId"
        fun smsKey(threadId: Long): String = "sms_$threadId"
    }
}

class InMemoryDraftRepository(
    initialDrafts: Map<String, String> = emptyMap(),
) : DraftRepository {
    private val stateFlow = MutableStateFlow(
        initialDrafts.filter { (key, value) -> key.isNotBlank() && value.isNotBlank() },
    )

    override val drafts: StateFlow<Map<String, String>> = stateFlow.asStateFlow()

    override suspend fun saveDraft(conversationKey: String, text: String) {
        val key = conversationKey.trim()
        if (key.isEmpty()) return
        if (text.isBlank()) {
            clearDraft(key)
            return
        }
        stateFlow.update { current ->
            if (current[key] == text) current else current + (key to text)
        }
    }

    override suspend fun clearDraft(conversationKey: String) {
        val key = conversationKey.trim()
        if (key.isEmpty()) return
        stateFlow.update { current ->
            if (key in current) current - key else current
        }
    }
}
