package com.tgspamshield.domain.processor

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ActionThrottlerTest {

    @Test
    fun runThrottledMutationDelaysByInjectedJitterInVirtualTime() = runTest {
        val jitters = ArrayDeque(listOf(1_250L, 2_750L))
        val throttler = ActionThrottler(
            nowEpochMs = { testScheduler.currentTime },
            jitterDelayMsProvider = { jitters.removeFirst() },
        )

        assertEquals(0L, currentTime)

        val firstResult = throttler.runThrottledMutation { "first" }
        assertEquals("first", firstResult)
        assertEquals(1_250L, currentTime)

        val secondResult = throttler.runThrottledMutation { "second" }
        assertEquals("second", secondResult)
        assertEquals(4_000L, currentTime)
    }

    @Test
    fun runThrottledMutationSerializesConcurrentMutations() = runTest {
        val throttler = ActionThrottler(
            nowEpochMs = { testScheduler.currentTime },
            jitterDelayMsProvider = { 1_500L },
        )

        var activeCount = 0
        var maxConcurrent = 0
        val completionTimes = mutableListOf<Long>()

        val jobs = (1..3).map { idx ->
            async {
                throttler.runThrottledMutation {
                    activeCount++
                    if (activeCount > maxConcurrent) {
                        maxConcurrent = activeCount
                    }
                    completionTimes.add(currentTime)
                    activeCount--
                    idx
                }
            }
        }

        val results = jobs.awaitAll()
        assertEquals(listOf(1, 2, 3), results)
        assertEquals(1, maxConcurrent)
        assertEquals(listOf(1_500L, 3_000L, 4_500L), completionTimes)
        assertEquals(4_500L, currentTime)
    }

    @Test
    fun burstDeduplicationBlocksWithin30sWindowAndAllowsAtOrAfter30s() = runTest {
        val throttler = ActionThrottler(
            dedupWindowMs = 30_000L,
            nowEpochMs = { testScheduler.currentTime },
            jitterDelayMsProvider = { 1_000L },
        )
        val dmKey = BurstKey.PrivateDm(senderUserId = 42L)
        val otherDmKey = BurstKey.PrivateDm(senderUserId = 43L)
        val groupKey = BurstKey.GroupAdd(chatId = 42L)

        // First acquire succeeds and marks InFlight; duplicate while InFlight is blocked
        assertTrue(throttler.tryAcquireBurst(dmKey))
        assertFalse(throttler.tryAcquireBurst(dmKey))
        assertTrue(throttler.tryAcquireBurst(otherDmKey))
        assertTrue(throttler.tryAcquireBurst(groupKey))

        // Commit at t = 0 -> expires at t = 30_000L
        throttler.commitBurst(dmKey)
        assertFalse(throttler.tryAcquireBurst(dmKey))

        // Just before 30_000ms boundary -> still blocked
        advanceTimeBy(29_999L)
        assertFalse(throttler.tryAcquireBurst(dmKey))

        // At exact 30_000ms boundary -> expired, allowed again
        advanceTimeBy(1L)
        assertEquals(30_000L, currentTime)
        assertTrue(throttler.tryAcquireBurst(dmKey))
    }

    @Test
    fun releaseBurstImmediatelyFreesInFlightAndCommittedKeysForRetry() = runTest {
        val throttler = ActionThrottler(
            dedupWindowMs = 30_000L,
            nowEpochMs = { testScheduler.currentTime },
        )
        val key = BurstKey.PrivateDm(senderUserId = 99L)

        // Release from InFlight
        assertTrue(throttler.tryAcquireBurst(key))
        assertFalse(throttler.tryAcquireBurst(key))
        throttler.releaseBurst(key)
        assertTrue(throttler.tryAcquireBurst(key))

        // Release from EnforcedUntil before window expires
        throttler.commitBurst(key)
        assertFalse(throttler.tryAcquireBurst(key))
        advanceTimeBy(5_000L)
        throttler.releaseBurst(key)
        assertTrue(throttler.tryAcquireBurst(key))
    }
}
