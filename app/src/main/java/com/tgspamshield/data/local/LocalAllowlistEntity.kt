package com.tgspamshield.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.tgspamshield.domain.model.AllowedUser

@Entity(tableName = "local_allowlist")
data class LocalAllowlistEntity(
    @PrimaryKey
    val userId: Long,
    val displayName: String,
    val username: String? = null,
    val addedAtEpochMs: Long,
)

fun AllowedUser.toEntity(): LocalAllowlistEntity = LocalAllowlistEntity(
    userId = userId,
    displayName = displayName,
    username = username,
    addedAtEpochMs = addedAtEpochMs,
)

fun LocalAllowlistEntity.toDomain(): AllowedUser = AllowedUser(
    userId = userId,
    displayName = displayName,
    username = username,
    addedAtEpochMs = addedAtEpochMs,
)
