package com.tgspamshield.domain.filter

import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FilterContext(
    val settings: ShieldSettings,
    val currentUserId: Long,
    private val userLookup: suspend (Long) -> UserProfile? = { null },
    private val localAllowlistLookup: suspend (Long) -> Boolean = { false },
    private val priorOutgoingLookup: suspend (Long) -> Boolean = { false },
    private val mutualGroupsCountLookup: suspend (Long) -> Int = { 0 },
) {
    private val userMutex = Mutex()
    private val userCache = mutableMapOf<Long, UserProfile?>()

    private val allowlistMutex = Mutex()
    private val allowlistCache = mutableMapOf<Long, Boolean>()

    private val priorOutgoingMutex = Mutex()
    private val priorOutgoingCache = mutableMapOf<Long, Boolean>()

    private val mutualGroupsMutex = Mutex()
    private val mutualGroupsCache = mutableMapOf<Long, Int>()

    suspend fun senderProfile(userId: Long): UserProfile? = userMutex.withLock {
        if (userCache.containsKey(userId)) {
            return@withLock userCache[userId]
        }
        val profile = userLookup(userId)
        userCache[userId] = profile
        profile
    }

    suspend fun isLocallyAllowed(userId: Long): Boolean = allowlistMutex.withLock {
        if (allowlistCache.containsKey(userId)) {
            return@withLock allowlistCache.getValue(userId)
        }
        val allowed = localAllowlistLookup(userId)
        allowlistCache[userId] = allowed
        allowed
    }

    suspend fun hasPriorOutgoingMessage(
        chatId: Long,
        hasReadOutboxHistory: Boolean = false,
    ): Boolean {
        if (hasReadOutboxHistory) {
            return true
        }
        return priorOutgoingMutex.withLock {
            if (priorOutgoingCache.containsKey(chatId)) {
                return@withLock priorOutgoingCache.getValue(chatId)
            }
            val hasPrior = priorOutgoingLookup(chatId)
            priorOutgoingCache[chatId] = hasPrior
            hasPrior
        }
    }

    suspend fun mutualGroupsCount(userId: Long): Int = mutualGroupsMutex.withLock {
        if (mutualGroupsCache.containsKey(userId)) {
            return@withLock mutualGroupsCache.getValue(userId)
        }
        val count = mutualGroupsCountLookup(userId)
        mutualGroupsCache[userId] = count
        count
    }
}
