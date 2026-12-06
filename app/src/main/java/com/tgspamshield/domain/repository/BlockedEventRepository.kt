package com.tgspamshield.domain.repository

import com.tgspamshield.domain.model.BlockedEvent
import kotlinx.coroutines.flow.Flow

interface BlockedEventRepository {
    fun observeAll(): Flow<List<BlockedEvent>>
    suspend fun getAll(): List<BlockedEvent>
    fun observeCountSince(sinceEpochMs: Long): Flow<Int>
    fun observeTotalCount(): Flow<Int>
    suspend fun insert(event: BlockedEvent): Long
    suspend fun markUnblocked(eventId: Long)
    suspend fun clearAll()
    suspend fun prune(olderThanEpochMs: Long, maxRows: Int = MAX_LOG_ENTRIES)

    suspend fun pruneExpired(
        nowEpochMs: Long = System.currentTimeMillis(),
        retentionDays: Int = DEFAULT_RETENTION_DAYS,
        maxEntries: Int = MAX_LOG_ENTRIES,
    ) {
        prune(
            olderThanEpochMs = nowEpochMs - retentionDays.toLong() * MILLIS_PER_DAY,
            maxRows = maxEntries,
        )
    }

    companion object {
        const val DEFAULT_RETENTION_DAYS = 30
        const val MAX_LOG_ENTRIES = 500
        const val MILLIS_PER_DAY = 86_400_000L
    }
}
