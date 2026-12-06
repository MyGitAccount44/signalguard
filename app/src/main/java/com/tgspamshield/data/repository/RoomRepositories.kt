package com.tgspamshield.data.repository

import com.tgspamshield.data.local.BlockedEventDao
import com.tgspamshield.data.local.LocalAllowlistDao
import com.tgspamshield.data.local.toDomain
import com.tgspamshield.data.local.toEntity
import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.repository.AllowlistRepository
import com.tgspamshield.domain.repository.BlockedEventRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomBlockedEventRepository(
    private val dao: BlockedEventDao,
) : BlockedEventRepository {

    override fun observeAll(): Flow<List<BlockedEvent>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getAll(): List<BlockedEvent> =
        dao.getAll().map { it.toDomain() }

    override fun observeCountSince(sinceEpochMs: Long): Flow<Int> =
        dao.observeCountSince(sinceEpochMs)

    override fun observeTotalCount(): Flow<Int> =
        dao.observeTotalCount()

    override suspend fun insert(event: BlockedEvent): Long {
        val entity = if (event.id <= 0L) event.copy(id = 0L).toEntity() else event.toEntity()
        return dao.insert(entity)
    }

    override suspend fun markUnblocked(eventId: Long) {
        dao.markUnblocked(eventId)
    }

    override suspend fun clearAll() {
        dao.clearAll()
    }

    override suspend fun prune(olderThanEpochMs: Long, maxRows: Int) {
        dao.prune(olderThanEpochMs = olderThanEpochMs, maxRows = maxRows)
    }
}

class RoomAllowlistRepository(
    private val dao: LocalAllowlistDao,
) : AllowlistRepository {

    override fun observeAll(): Flow<List<AllowedUser>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun isAllowed(userId: Long): Boolean =
        dao.exists(userId)

    override suspend fun add(user: AllowedUser) {
        dao.upsert(user.toEntity())
    }

    override suspend fun remove(userId: Long) {
        dao.deleteByUserId(userId)
    }
}
