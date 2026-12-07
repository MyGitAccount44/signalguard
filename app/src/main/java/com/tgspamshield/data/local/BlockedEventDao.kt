package com.tgspamshield.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.tgspamshield.domain.repository.BlockedEventRepository
import kotlinx.coroutines.flow.Flow

@Dao
interface BlockedEventDao {
    @Insert
    suspend fun insert(entity: BlockedEventEntity): Long

    @Query("SELECT * FROM blocked_events ORDER BY createdAtEpochMs DESC, id DESC")
    fun observeAll(): Flow<List<BlockedEventEntity>>

    @Query("SELECT * FROM blocked_events ORDER BY createdAtEpochMs DESC, id DESC")
    suspend fun getAll(): List<BlockedEventEntity>

    @Query("SELECT COUNT(*) FROM blocked_events WHERE createdAtEpochMs >= :sinceEpochMs")
    fun observeCountSince(sinceEpochMs: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM blocked_events")
    fun observeTotalCount(): Flow<Int>

    @Query("UPDATE blocked_events SET unblocked = 1 WHERE id = :eventId")
    suspend fun markUnblocked(eventId: Long)

    @Query("DELETE FROM blocked_events")
    suspend fun clearAll()

    @Query("DELETE FROM blocked_events WHERE createdAtEpochMs < :olderThanEpochMs")
    suspend fun deleteOlderThan(olderThanEpochMs: Long)

    @Query(
        "DELETE FROM blocked_events WHERE id NOT IN " +
            "(SELECT id FROM blocked_events ORDER BY createdAtEpochMs DESC, id DESC LIMIT :maxRows)"
    )
    suspend fun deleteBeyondMaxRows(maxRows: Int)

    @Transaction
    suspend fun prune(
        olderThanEpochMs: Long,
        maxRows: Int = BlockedEventRepository.MAX_LOG_ENTRIES,
    ) {
        deleteOlderThan(olderThanEpochMs)
        if (maxRows <= 0) {
            clearAll()
        } else {
            deleteBeyondMaxRows(maxRows)
        }
    }
}
