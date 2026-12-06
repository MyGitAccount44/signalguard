package com.tgspamshield.domain.processor

import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface BurstKey {
    data class PrivateDm(val senderUserId: Long) : BurstKey
    data class GroupAdd(val chatId: Long) : BurstKey
}

class ActionThrottler(
    private val dedupWindowMs: Long = DEFAULT_DEDUP_WINDOW_MS,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val jitterDelayMsProvider: () -> Long = { Random.nextLong(MIN_JITTER_MS, MAX_JITTER_MS + 1) },
) {
    private sealed interface BurstState {
        data object InFlight : BurstState
        data class EnforcedUntil(val expiresAtEpochMs: Long) : BurstState
    }

    private val burstMutex = Mutex()
    private val burstStates = mutableMapOf<BurstKey, BurstState>()
    private val mutationMutex = Mutex()

    suspend fun tryAcquireBurst(key: BurstKey): Boolean {
        return burstMutex.withLock {
            val now = nowEpochMs()
            burstStates.entries.removeAll { (_, state) ->
                state is BurstState.EnforcedUntil && now >= state.expiresAtEpochMs
            }
            if (burstStates.containsKey(key)) {
                false
            } else {
                burstStates[key] = BurstState.InFlight
                true
            }
        }
    }

    suspend fun commitBurst(key: BurstKey) {
        burstMutex.withLock {
            burstStates[key] = BurstState.EnforcedUntil(
                expiresAtEpochMs = nowEpochMs() + dedupWindowMs.coerceAtLeast(0L),
            )
        }
    }

    suspend fun releaseBurst(key: BurstKey) {
        burstMutex.withLock {
            burstStates.remove(key)
        }
    }

    suspend fun <T> runThrottledMutation(block: suspend () -> T): T {
        return mutationMutex.withLock {
            delay(jitterDelayMsProvider().coerceAtLeast(0L))
            block()
        }
    }

    companion object {
        const val DEFAULT_DEDUP_WINDOW_MS = 30_000L
        const val MIN_JITTER_MS = 1_000L
        const val MAX_JITTER_MS = 3_000L
    }
}
