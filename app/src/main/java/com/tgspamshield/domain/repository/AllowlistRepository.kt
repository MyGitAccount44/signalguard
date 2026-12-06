package com.tgspamshield.domain.repository

import com.tgspamshield.domain.model.AllowedUser
import kotlinx.coroutines.flow.Flow

interface AllowlistRepository {
    fun observeAll(): Flow<List<AllowedUser>>
    suspend fun isAllowed(userId: Long): Boolean
    suspend fun add(user: AllowedUser)
    suspend fun remove(userId: Long)
}
