package com.tgspamshield.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalAllowlistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocalAllowlistEntity)

    @Query("DELETE FROM local_allowlist WHERE userId = :userId")
    suspend fun deleteByUserId(userId: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM local_allowlist WHERE userId = :userId)")
    suspend fun exists(userId: Long): Boolean

    @Query("SELECT * FROM local_allowlist ORDER BY addedAtEpochMs DESC, userId DESC")
    fun observeAll(): Flow<List<LocalAllowlistEntity>>
}
