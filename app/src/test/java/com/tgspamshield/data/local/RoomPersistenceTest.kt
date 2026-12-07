package com.tgspamshield.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.data.repository.RoomAllowlistRepository
import com.tgspamshield.data.repository.RoomBlockedEventRepository
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EventType
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RoomPersistenceTest {

    private lateinit var db: ShieldDatabase
    private lateinit var blockedEventRepo: RoomBlockedEventRepository
    private lateinit var allowlistRepo: RoomAllowlistRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = ShieldDatabase.createInMemory(context)
        blockedEventRepo = RoomBlockedEventRepository(db.blockedEventDao())
        allowlistRepo = RoomAllowlistRepository(db.localAllowlistDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleBlockedEvent(
        id: Long = 0L,
        eventType: EventType = EventType.STRANGER_DM,
        chatId: Long = 5000L,
        senderUserId: Long = 5000L,
        senderDisplayName: String = "User $senderUserId",
        senderUsername: String? = "user_$senderUserId",
        chatTitle: String? = null,
        messageSnippet: String = "Buy cheap crypto!",
        actionTaken: ActionTaken = ActionTaken.BLOCKED_AND_DELETED,
        reason: String = "stranger_dm",
        unblocked: Boolean = false,
        createdAtEpochMs: Long = 1_700_000_000_000L,
    ) = BlockedEvent(
        id = id,
        eventType = eventType,
        chatId = chatId,
        senderUserId = senderUserId,
        senderDisplayName = senderDisplayName,
        senderUsername = senderUsername,
        chatTitle = chatTitle,
        messageSnippet = messageSnippet,
        actionTaken = actionTaken,
        reason = reason,
        unblocked = unblocked,
        createdAtEpochMs = createdAtEpochMs,
    )

    @Test
    fun blockedEventRoundTripAndDescendingOrderWithIdTieBreaker() = runTest {
        val dmEvent = sampleBlockedEvent(
            eventType = EventType.STRANGER_DM,
            chatId = 5001L,
            senderUserId = 5001L,
            senderDisplayName = "Spam Bot",
            senderUsername = "spambot",
            chatTitle = null,
            messageSnippet = "Claim your prize",
            actionTaken = ActionTaken.BLOCKED_AND_DELETED,
            reason = "stranger_dm",
            createdAtEpochMs = 1_000L,
        )
        val groupEvent = sampleBlockedEvent(
            eventType = EventType.STRANGER_GROUP,
            chatId = -100123L,
            senderUserId = 6001L,
            senderDisplayName = "Group Inviter",
            senderUsername = null,
            chatTitle = "Crypto VIP",
            messageSnippet = "",
            actionTaken = ActionTaken.LEFT_GROUP,
            reason = "stranger_group_invite",
            createdAtEpochMs = 2_000L,
        )
        val tieBreakerEvent = sampleBlockedEvent(
            eventType = EventType.STRANGER_DM,
            chatId = 5002L,
            senderUserId = 5002L,
            senderDisplayName = "Tie Breaker",
            senderUsername = null,
            chatTitle = null,
            messageSnippet = "Hello",
            actionTaken = ActionTaken.ARCHIVED_AND_MUTED,
            reason = "stranger_dm",
            createdAtEpochMs = 2_000L,
        )

        val id1 = blockedEventRepo.insert(dmEvent)
        val id2 = blockedEventRepo.insert(groupEvent)
        val id3 = blockedEventRepo.insert(tieBreakerEvent)

        val fromGetAll = blockedEventRepo.getAll()
        val fromObserveAll = blockedEventRepo.observeAll().first()

        assertEquals(listOf(id3, id2, id1), fromGetAll.map { it.id })
        assertEquals(fromGetAll, fromObserveAll)

        assertEquals(tieBreakerEvent.copy(id = id3), fromGetAll[0])
        assertEquals(groupEvent.copy(id = id2), fromGetAll[1])
        assertEquals(dmEvent.copy(id = id1), fromGetAll[2])
    }

    @Test
    fun blockedEventLegacyShadowLoggedAndUnknownEnumsFallbackSafely() = runTest {
        val dao = db.blockedEventDao()

        val legacyDmId = dao.insert(
            BlockedEventEntity(
                eventType = "STRANGER_DM",
                chatId = 7001L,
                senderUserId = 7001L,
                senderDisplayName = "Legacy DM",
                messageSnippet = "hi",
                actionTaken = "SHADOW_LOGGED",
                reason = "stranger_dm",
                createdAtEpochMs = 3_000L,
            ),
        )
        val legacyGroupId = dao.insert(
            BlockedEventEntity(
                eventType = "STRANGER_GROUP",
                chatId = -1007002L,
                senderUserId = 7002L,
                senderDisplayName = "Legacy Group",
                chatTitle = "Legacy Spam Group",
                messageSnippet = "",
                actionTaken = "SHADOW_LOGGED",
                reason = "stranger_group_invite",
                createdAtEpochMs = 2_000L,
            ),
        )
        val unknownId = dao.insert(
            BlockedEventEntity(
                eventType = "UNKNOWN_EVENT",
                chatId = 7003L,
                senderUserId = 7003L,
                senderDisplayName = "Unknown Enum",
                messageSnippet = "?",
                actionTaken = "UNKNOWN_ACTION",
                reason = "unknown",
                createdAtEpochMs = 1_000L,
            ),
        )

        val all = blockedEventRepo.getAll().associateBy { it.id }

        assertEquals(EventType.STRANGER_DM, all.getValue(legacyDmId).eventType)
        assertEquals(ActionTaken.SHADOW_WOULD_BLOCK, all.getValue(legacyDmId).actionTaken)

        assertEquals(EventType.STRANGER_GROUP, all.getValue(legacyGroupId).eventType)
        assertEquals(ActionTaken.SHADOW_WOULD_LEAVE_GROUP, all.getValue(legacyGroupId).actionTaken)

        assertEquals(EventType.STRANGER_DM, all.getValue(unknownId).eventType)
        assertEquals(ActionTaken.SHADOW_WOULD_BLOCK, all.getValue(unknownId).actionTaken)
    }

    @Test
    fun markUnblockedUpdatesOnlyTargetRowAndClearAllEmptiesTable() = runTest {
        val id1 = blockedEventRepo.insert(sampleBlockedEvent(senderUserId = 101L, createdAtEpochMs = 100L))
        val id2 = blockedEventRepo.insert(sampleBlockedEvent(senderUserId = 102L, createdAtEpochMs = 200L))

        blockedEventRepo.markUnblocked(id1)

        val afterUnblock = blockedEventRepo.observeAll().first().associateBy { it.id }
        assertTrue(afterUnblock.getValue(id1).unblocked)
        assertFalse(afterUnblock.getValue(id2).unblocked)

        blockedEventRepo.clearAll()

        assertTrue(blockedEventRepo.getAll().isEmpty())
        assertTrue(blockedEventRepo.observeAll().first().isEmpty())
    }

    @Test
    fun observeCountSinceAndObserveTotalCountEmitAccurateCounts() = runTest {
        assertEquals(0, blockedEventRepo.observeTotalCount().first())
        assertEquals(0, blockedEventRepo.observeCountSince(0L).first())

        val totalEmissions = Channel<Int>(Channel.UNLIMITED)
        val collectorJob = launch {
            blockedEventRepo.observeTotalCount().collect { totalEmissions.send(it) }
        }
        assertEquals(0, totalEmissions.receive())

        blockedEventRepo.insert(sampleBlockedEvent(senderUserId = 1L, createdAtEpochMs = 1_000L))
        assertEquals(1, totalEmissions.receive())

        blockedEventRepo.insert(sampleBlockedEvent(senderUserId = 2L, createdAtEpochMs = 2_000L))
        assertEquals(2, totalEmissions.receive())

        blockedEventRepo.insert(sampleBlockedEvent(senderUserId = 3L, createdAtEpochMs = 3_000L))
        assertEquals(3, totalEmissions.receive())

        assertEquals(3, blockedEventRepo.observeTotalCount().first())
        assertEquals(3, blockedEventRepo.observeCountSince(1_000L).first())
        assertEquals(2, blockedEventRepo.observeCountSince(2_000L).first())
        assertEquals(1, blockedEventRepo.observeCountSince(2_001L).first())
        assertEquals(0, blockedEventRepo.observeCountSince(3_001L).first())

        blockedEventRepo.clearAll()
        assertEquals(0, totalEmissions.receive())
        assertEquals(0, blockedEventRepo.observeCountSince(0L).first())

        collectorJob.cancel()
    }

    @Test
    fun pruneExpiredDeletesRowsOlderThan30DaysAndPreservesCutoff() = runTest {
        val nowMs = 1_700_000_000_000L
        val thirtyDaysMs = 30L * 86_400_000L
        val cutoffMs = nowMs - thirtyDaysMs

        val expiredId = blockedEventRepo.insert(
            sampleBlockedEvent(senderUserId = 1L, createdAtEpochMs = cutoffMs - 1L),
        )
        val exactCutoffId = blockedEventRepo.insert(
            sampleBlockedEvent(senderUserId = 2L, createdAtEpochMs = cutoffMs),
        )
        val recentId = blockedEventRepo.insert(
            sampleBlockedEvent(senderUserId = 3L, createdAtEpochMs = nowMs),
        )

        blockedEventRepo.pruneExpired(nowEpochMs = nowMs)

        val remaining = blockedEventRepo.getAll()
        assertEquals(listOf(recentId, exactCutoffId), remaining.map { it.id })
        assertFalse(remaining.any { it.id == expiredId })
    }

    @Test
    fun pruneBeyond500RowsKeeps500NewestAndDeletes20Oldest() = runTest {
        val baseMs = 1_700_000_000_000L

        for (i in 1..520) {
            blockedEventRepo.insert(
                sampleBlockedEvent(
                    senderUserId = 10_000L + i,
                    createdAtEpochMs = baseMs + i,
                ),
            )
        }

        assertEquals(520, blockedEventRepo.getAll().size)

        blockedEventRepo.prune(olderThanEpochMs = baseMs, maxRows = 500)

        val remaining = blockedEventRepo.getAll()
        assertEquals(500, remaining.size)
        assertEquals((520 downTo 21).map { 10_000L + it }, remaining.map { it.senderUserId })
        assertEquals(baseMs + 520L, remaining.first().createdAtEpochMs)
        assertEquals(baseMs + 21L, remaining.last().createdAtEpochMs)
    }

    @Test
    fun pruneExpiredEnforcesBoth30DayAgeAnd500RowCapSimultaneouslyAndHandlesZeroCap() = runTest {
        val nowMs = 1_700_000_000_000L
        val thirtyDaysMs = 30L * 86_400_000L
        val cutoffMs = nowMs - thirtyDaysMs

        for (i in 1..5) {
            blockedEventRepo.insert(
                sampleBlockedEvent(
                    senderUserId = 1_000L + i,
                    createdAtEpochMs = cutoffMs - i,
                ),
            )
        }
        for (i in 1..505) {
            blockedEventRepo.insert(
                sampleBlockedEvent(
                    senderUserId = 20_000L + i,
                    createdAtEpochMs = nowMs - 1_000L + i,
                ),
            )
        }

        blockedEventRepo.pruneExpired(nowEpochMs = nowMs)

        val remaining = blockedEventRepo.getAll()
        assertEquals(500, remaining.size)
        assertEquals((505 downTo 6).map { 20_000L + it }, remaining.map { it.senderUserId })

        blockedEventRepo.prune(olderThanEpochMs = 0L, maxRows = 0)
        assertTrue(blockedEventRepo.getAll().isEmpty())
    }

    @Test
    fun blockedEventsTableHasIndexOnCreatedAtEpochMs() {
        val indexedColumns = mutableListOf<String>()
        db.openHelper.readableDatabase.query("PRAGMA index_list('blocked_events')").use { indexCursor ->
            val nameIdx = indexCursor.getColumnIndexOrThrow("name")
            while (indexCursor.moveToNext()) {
                val indexName = indexCursor.getString(nameIdx)
                db.openHelper.readableDatabase.query("PRAGMA index_info('$indexName')").use { infoCursor ->
                    val colIdx = infoCursor.getColumnIndexOrThrow("name")
                    while (infoCursor.moveToNext()) {
                        indexedColumns.add(infoCursor.getString(colIdx))
                    }
                }
            }
        }
        assertTrue(indexedColumns.contains("createdAtEpochMs"))
    }

    @Test
    fun allowlistSupportsCheckUpsertWithoutDuplicatesDescendingSortAndRemove() = runTest {
        assertFalse(allowlistRepo.isAllowed(10L))

        allowlistRepo.add(
            AllowedUser(
                userId = 10L,
                displayName = "Alice",
                username = "alice",
                addedAtEpochMs = 100L,
            ),
        )
        assertTrue(allowlistRepo.isAllowed(10L))

        allowlistRepo.add(
            AllowedUser(
                userId = 20L,
                displayName = "Bob",
                username = null,
                addedAtEpochMs = 200L,
            ),
        )
        allowlistRepo.add(
            AllowedUser(
                userId = 30L,
                displayName = "Charlie",
                username = "charlie",
                addedAtEpochMs = 200L,
            ),
        )

        val initialObserved = allowlistRepo.observeAll().first()
        assertEquals(listOf(30L, 20L, 10L), initialObserved.map { it.userId })

        // Upsert (REPLACE) userId = 10L with newer timestamp and updated metadata
        allowlistRepo.add(
            AllowedUser(
                userId = 10L,
                displayName = "Alice Updated",
                username = "alice_new",
                addedAtEpochMs = 300L,
            ),
        )

        val afterUpsert = allowlistRepo.observeAll().first()
        assertEquals(3, afterUpsert.size)
        assertEquals(listOf(10L, 30L, 20L), afterUpsert.map { it.userId })
        assertEquals(
            AllowedUser(
                userId = 10L,
                displayName = "Alice Updated",
                username = "alice_new",
                addedAtEpochMs = 300L,
            ),
            afterUpsert.first(),
        )

        allowlistRepo.remove(10L)
        assertFalse(allowlistRepo.isAllowed(10L))
        assertTrue(allowlistRepo.isAllowed(20L))
        assertEquals(listOf(30L, 20L), allowlistRepo.observeAll().first().map { it.userId })
    }
}
