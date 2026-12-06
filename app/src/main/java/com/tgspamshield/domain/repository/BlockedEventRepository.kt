package com.tgspamshield.domain.repository

import com.tgspamshield.domain.model.BlockedEvent
import kotlinx.coroutines.flow.Flow

interface BlockedEventRepository {
    fun observeAll(): Flow<List<BlockedEvent>>
    suspend fun getAll(): List<BlockedEvent>
    suspend fun insert(event: BlockedEvent): Long
    suspend fun markUnblocked(eventId: Long)
    suspend fun clearAll()
    suspend fun prune(olderThanEpochMs: Long, maxRows: Int = 500)
}
