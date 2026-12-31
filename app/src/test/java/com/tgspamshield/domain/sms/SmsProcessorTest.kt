package com.tgspamshield.domain.sms

import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.ShieldSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsProcessorTest {

    private class FakeSmsRuleRepository(
        initialRules: List<SmsFilterRule> = emptyList(),
        initialBlocked: List<SmsBlockedSender> = emptyList(),
    ) : SmsRuleRepository {
        private val rulesFlow = MutableStateFlow(initialRules)
        private val blockedFlow = MutableStateFlow(initialBlocked)

        override fun observeRules(): Flow<List<SmsFilterRule>> = rulesFlow.asStateFlow()

        override suspend fun getRules(): List<SmsFilterRule> = rulesFlow.value

        override suspend fun upsert(rule: SmsFilterRule): Long {
            val id = if (rule.id > 0L) rule.id else (rulesFlow.value.maxOfOrNull { it.id } ?: 0L) + 1L
            val saved = rule.copy(id = id)
            rulesFlow.update { current ->
                current.filterNot { it.id == id } + saved
            }
            return id
        }

        override suspend fun delete(ruleId: Long) {
            rulesFlow.update { current -> current.filterNot { it.id == ruleId } }
        }

        override suspend fun setEnabled(ruleId: Long, enabled: Boolean) {
            rulesFlow.update { current ->
                current.map { if (it.id == ruleId) it.copy(enabled = enabled) else it }
            }
        }

        override fun observeBlockedSenders(): Flow<List<SmsBlockedSender>> = blockedFlow.asStateFlow()

        override suspend fun isSenderBlocked(normalizedAddress: String): Boolean {
            return blockedFlow.value.any { it.normalizedAddress == normalizedAddress }
        }

        override suspend fun blockSender(sender: SmsBlockedSender) {
            blockedFlow.update { current ->
                current.filterNot { it.normalizedAddress == sender.normalizedAddress } + sender
            }
        }

        override suspend fun unblockSender(normalizedAddress: String) {
            blockedFlow.update { current ->
                current.filterNot { it.normalizedAddress == normalizedAddress }
            }
        }

        fun blockedSenders(): List<SmsBlockedSender> = blockedFlow.value
    }

    private class FakeSmsStore(
        private val savedContacts: Set<String> = emptySet(),
        private val displayNames: Map<String, String> = emptyMap(),
        private val nextThreadId: Long = 42L,
        private val threads: List<SmsThreadSummary> = emptyList(),
        cachedThreadsInitial: List<SmsThreadSummary> = emptyList(),
    ) : SmsStore {
        data class InsertedCall(val sms: IncomingSms, val markSeen: Boolean)

        override val cachedThreads: StateFlow<List<SmsThreadSummary>> = MutableStateFlow(cachedThreadsInitial)
        val insertedIncoming = mutableListOf<InsertedCall>()
        val systemBlockedAdded = mutableListOf<String>()
        val systemBlockedRemoved = mutableListOf<String>()
        var getThreadsCalls: Int = 0

        override suspend fun insertIncoming(sms: IncomingSms, markSeen: Boolean): Long {
            insertedIncoming += InsertedCall(sms, markSeen)
            return nextThreadId
        }

        override suspend fun insertOutgoing(address: String, body: String, timestampEpochMs: Long): Long? = null
        override suspend fun getThreads(): List<SmsThreadSummary> {
            getThreadsCalls++
            return threads
        }
        override suspend fun getMessagesForThread(threadId: Long): List<SmsMessageRecord> = emptyList()
        override suspend fun markThreadRead(threadId: Long) {}
        override suspend fun deleteThread(threadId: Long) {}
        override suspend fun deleteMessage(messageId: Long): Boolean = false
        override suspend fun isSavedContact(address: String): Boolean = address in savedContacts
        override suspend fun resolveDisplayName(address: String): String? = displayNames[address]

        override suspend fun addSystemBlockedNumber(address: String): Boolean {
            systemBlockedAdded += address
            return true
        }

        override suspend fun removeSystemBlockedNumber(address: String): Boolean {
            systemBlockedRemoved += address
            return true
        }

        override suspend fun sendSms(address: String, body: String): Boolean = true
    }

    private class FakeIncomingSmsNotifier : IncomingSmsNotifier {
        override var activeThreadId: Long? = null

        data class NotificationCall(
            val threadId: Long,
            val address: String,
            val displayName: String?,
            val body: String,
            val timestampEpochMs: Long,
        )

        val notifications = mutableListOf<NotificationCall>()

        override fun notifyIncomingSms(
            threadId: Long,
            address: String,
            displayName: String?,
            body: String,
            timestampEpochMs: Long,
        ) {
            notifications += NotificationCall(threadId, address, displayName, body, timestampEpochMs)
        }
    }

    private class TestHarness(
        rules: List<SmsFilterRule> = emptyList(),
        blockedSenders: List<SmsBlockedSender> = emptyList(),
        savedContacts: Set<String> = emptySet(),
        displayNames: Map<String, String> = emptyMap(),
        settings: ShieldSettings = ShieldSettings(smsProtectionEnabled = true, smsSkipSavedContacts = true),
        nextThreadId: Long = 42L,
        threads: List<SmsThreadSummary> = emptyList(),
        cachedThreadsInitial: List<SmsThreadSummary> = emptyList(),
        val fixedNowMs: Long = 1_700_000_500_000L,
    ) {
        val ruleRepo = FakeSmsRuleRepository(rules, blockedSenders)
        val smsStore = FakeSmsStore(
            savedContacts = savedContacts,
            displayNames = displayNames,
            nextThreadId = nextThreadId,
            threads = threads,
            cachedThreadsInitial = cachedThreadsInitial,
        )
        val blockedEventRepo = InMemoryBlockedEventRepository()
        val settingsRepo = InMemorySettingsRepository(settings)
        val notifier = FakeIncomingSmsNotifier()
        val processor = SmsProcessor(
            smsRuleRepository = ruleRepo,
            smsStore = smsStore,
            blockedEventRepository = blockedEventRepo,
            settingsRepository = settingsRepo,
            incomingSmsNotifier = notifier,
            nowEpochMs = { fixedNowMs },
        )
    }

    @Test
    fun deleteActionSkipsInboxAndNotifierLogsTruncatedEvent() = runTest {
        val h = TestHarness(
            rules = listOf(
                SmsFilterRule(id = 1L, pattern = "cash offer", matchType = SmsMatchType.CONTAINS, action = SmsAction.DELETE),
            ),
        )
        val longBody = "Cash offer for 123 Oak St! " + "x".repeat(250)
        val incoming = IncomingSms(address = "+15550100", body = longBody, timestampEpochMs = 1_700_000_100_000L)

        val decision = h.processor.process(incoming)

        assertTrue(decision is SmsFilterDecision.Match)
        assertEquals(SmsAction.DELETE, (decision as SmsFilterDecision.Match).action)
        assertTrue(h.smsStore.insertedIncoming.isEmpty())
        assertTrue(h.notifier.notifications.isEmpty())
        assertTrue(h.ruleRepo.blockedSenders().isEmpty())
        assertTrue(h.smsStore.systemBlockedAdded.isEmpty())

        val events = h.blockedEventRepo.getAll()
        assertEquals(1, events.size)
        val logged = events.single()
        assertEquals(EventType.SMS_SPAM, logged.eventType)
        assertEquals(ActionTaken.SMS_DELETED, logged.actionTaken)
        assertEquals("+15550100", logged.senderDisplayName)
        assertEquals("Rule: cash offer", logged.reason)
        assertEquals(200, logged.messageSnippet.length)
        assertEquals(longBody.take(200), logged.messageSnippet)
        assertEquals(h.fixedNowMs, logged.createdAtEpochMs)
    }

    @Test
    fun muteActionInsertsAsSeenSkipsNotifierAndLogsEvent() = runTest {
        val h = TestHarness(
            rules = listOf(
                SmsFilterRule(id = 2L, pattern = "123 oak st", matchType = SmsMatchType.CONTAINS, action = SmsAction.MUTE),
            ),
        )
        val incoming = IncomingSms(address = "+15550101", body = "Selling 123 Oak St?", timestampEpochMs = 1_700_000_200_000L)

        val decision = h.processor.process(incoming)

        assertTrue(decision is SmsFilterDecision.Match)
        assertEquals(SmsAction.MUTE, (decision as SmsFilterDecision.Match).action)
        assertEquals(listOf(FakeSmsStore.InsertedCall(incoming, markSeen = true)), h.smsStore.insertedIncoming)
        assertTrue(h.notifier.notifications.isEmpty())
        assertTrue(h.ruleRepo.blockedSenders().isEmpty())

        val logged = h.blockedEventRepo.getAll().single()
        assertEquals(EventType.SMS_SPAM, logged.eventType)
        assertEquals(ActionTaken.SMS_MUTED, logged.actionTaken)
        assertEquals("Rule: 123 oak st", logged.reason)
    }

    @Test
    fun deleteAndMuteBlocksNormalizedSenderAddsSystemBlockSkipsInboxAndLogsEvent() = runTest {
        val h = TestHarness(
            rules = listOf(
                SmsFilterRule(
                    id = 3L,
                    pattern = "cash offer",
                    matchType = SmsMatchType.CONTAINS,
                    action = SmsAction.DELETE_AND_MUTE,
                ),
            ),
        )
        val incoming = IncomingSms(
            address = "+1 (555) 010-0123",
            body = "Instant cash offer today",
            timestampEpochMs = 1_700_000_300_000L,
        )

        val decision = h.processor.process(incoming)

        assertTrue(decision is SmsFilterDecision.Match)
        assertEquals(SmsAction.DELETE_AND_MUTE, (decision as SmsFilterDecision.Match).action)
        assertTrue(h.smsStore.insertedIncoming.isEmpty())
        assertTrue(h.notifier.notifications.isEmpty())

        val expectedNormalized = "5550100123"
        assertTrue(h.ruleRepo.isSenderBlocked(expectedNormalized))
        val blockedSender = h.ruleRepo.blockedSenders().single()
        assertEquals(expectedNormalized, blockedSender.normalizedAddress)
        assertEquals("+1 (555) 010-0123", blockedSender.displayAddress)
        assertEquals("Rule: cash offer", blockedSender.reason)
        assertEquals(h.fixedNowMs, blockedSender.blockedAtEpochMs)

        assertEquals(listOf("+1 (555) 010-0123"), h.smsStore.systemBlockedAdded)

        val logged = h.blockedEventRepo.getAll().single()
        assertEquals(EventType.SMS_SPAM, logged.eventType)
        assertEquals(ActionTaken.SMS_DELETED_AND_MUTED, logged.actionTaken)
        assertEquals("Rule: cash offer", logged.reason)
    }

    @Test
    fun allowDecisionInsertsUnseenResolvesDisplayNameNotifiesAndLogsNothing() = runTest {
        val h = TestHarness(
            rules = listOf(
                SmsFilterRule(id = 1L, pattern = "cash offer", matchType = SmsMatchType.CONTAINS, action = SmsAction.DELETE),
            ),
            savedContacts = setOf("+15550102"),
            displayNames = mapOf("+15550102" to "Alex Neighbor"),
        )
        val incoming = IncomingSms(
            address = "+15550102",
            body = "Hey, see you at 5pm",
            timestampEpochMs = 1_700_000_400_000L,
        )

        val decision = h.processor.process(incoming)

        assertEquals(SmsFilterDecision.Allow("saved_contact"), decision)
        assertEquals(listOf(FakeSmsStore.InsertedCall(incoming, markSeen = false)), h.smsStore.insertedIncoming)
        assertEquals(
            listOf(
                FakeIncomingSmsNotifier.NotificationCall(
                    threadId = 42L,
                    address = "+15550102",
                    displayName = "Alex Neighbor",
                    body = "Hey, see you at 5pm",
                    timestampEpochMs = 1_700_000_400_000L,
                ),
            ),
            h.notifier.notifications,
        )
        assertTrue(h.blockedEventRepo.getAll().isEmpty())
    }

    @Test
    fun unblockSmsSenderRemovesFromRuleRepositoryAndSystemBlockedNumbers() = runTest {
        val h = TestHarness(
            blockedSenders = listOf(
                SmsBlockedSender(
                    normalizedAddress = "5550100123",
                    displayAddress = "+15550100123",
                    reason = "Rule: cash offer",
                    blockedAtEpochMs = 1_700_000_000_000L,
                ),
            ),
        )
        assertTrue(h.ruleRepo.isSenderBlocked("5550100123"))

        h.processor.unblockSmsSender("(555) 010-0123")

        assertFalse(h.ruleRepo.isSenderBlocked("5550100123"))
        assertEquals(listOf("(555) 010-0123"), h.smsStore.systemBlockedRemoved)
    }

    @Test
    fun allowDecisionOnMutedThreadFromCachedThreadsMarksSeenAndSkipsNotifier() = runTest {
        val thread = SmsThreadSummary(
            threadId = 99L,
            address = "(555) 010-9999",
            displayName = "Muted Contact",
            snippet = "Earlier",
            dateEpochMs = 1_700_000_000_000L,
            unreadCount = 0,
        )
        val h = TestHarness(
            settings = ShieldSettings(
                smsProtectionEnabled = true,
                smsSkipSavedContacts = true,
                mutedSmsThreadIds = setOf(99L),
            ),
            nextThreadId = 99L,
            cachedThreadsInitial = listOf(thread),
        )
        val incoming = IncomingSms(
            address = "+15550109999",
            body = "Ping",
            timestampEpochMs = 1_700_000_450_000L,
        )

        val decision = h.processor.process(incoming)

        assertTrue(decision is SmsFilterDecision.Allow)
        assertEquals(0, h.smsStore.getThreadsCalls)
        assertEquals(listOf(FakeSmsStore.InsertedCall(incoming, markSeen = true)), h.smsStore.insertedIncoming)
        assertTrue(h.notifier.notifications.isEmpty())
    }

    @Test
    fun allowDecisionOnMutedThreadFallsBackToGetThreadsAndPostInsertThreadId() = runTest {
        val thread = SmsThreadSummary(
            threadId = 77L,
            address = "+15550107777",
            displayName = "Muted Thread",
            snippet = "Prev",
            dateEpochMs = 1_700_000_000_000L,
            unreadCount = 0,
        )
        val h = TestHarness(
            settings = ShieldSettings(
                smsProtectionEnabled = true,
                smsSkipSavedContacts = true,
                mutedSmsThreadIds = setOf(77L, 88L),
            ),
            nextThreadId = 88L,
            threads = listOf(thread),
            cachedThreadsInitial = emptyList(),
        )
        val incoming = IncomingSms(
            address = "+15550108888",
            body = "Hello",
            timestampEpochMs = 1_700_000_460_000L,
        )

        val decision = h.processor.process(incoming)

        assertTrue(decision is SmsFilterDecision.Allow)
        assertEquals(1, h.smsStore.getThreadsCalls)
        // Not preMuted because address wasn't in threads, so markSeen = false, but threadId 88L is muted so notifier skipped
        assertEquals(listOf(FakeSmsStore.InsertedCall(incoming, markSeen = false)), h.smsStore.insertedIncoming)
        assertTrue(h.notifier.notifications.isEmpty())
    }

    @Test
    fun allowDecisionOnUnmutedThreadWhenOtherThreadsMutedMarksUnseenAndNotifies() = runTest {
        val mutedThread = SmsThreadSummary(
            threadId = 99L,
            address = "+15550109999",
            displayName = "Muted Contact",
            snippet = "Earlier",
            dateEpochMs = 1_700_000_000_000L,
            unreadCount = 0,
        )
        val unmutedThread = SmsThreadSummary(
            threadId = 42L,
            address = "+15550104242",
            displayName = "Active Friend",
            snippet = "Hi",
            dateEpochMs = 1_700_000_100_000L,
            unreadCount = 0,
        )
        val h = TestHarness(
            settings = ShieldSettings(
                smsProtectionEnabled = true,
                smsSkipSavedContacts = true,
                mutedSmsThreadIds = setOf(99L),
            ),
            displayNames = mapOf("+15550104242" to "Active Friend"),
            nextThreadId = 42L,
            cachedThreadsInitial = listOf(mutedThread, unmutedThread),
        )
        val incoming = IncomingSms(
            address = "+15550104242",
            body = "Are we still on?",
            timestampEpochMs = 1_700_000_470_000L,
        )

        val decision = h.processor.process(incoming)

        assertTrue(decision is SmsFilterDecision.Allow)
        assertEquals(listOf(FakeSmsStore.InsertedCall(incoming, markSeen = false)), h.smsStore.insertedIncoming)
        assertEquals(
            listOf(
                FakeIncomingSmsNotifier.NotificationCall(
                    threadId = 42L,
                    address = "+15550104242",
                    displayName = "Active Friend",
                    body = "Are we still on?",
                    timestampEpochMs = 1_700_000_470_000L,
                ),
            ),
            h.notifier.notifications,
        )
    }

    @Test
    fun activeThreadIdSuppressesIncomingSmsNotification() = runTest {
        val h = TestHarness(
            displayNames = mapOf("+15550104242" to "Active Friend"),
            nextThreadId = 42L,
        )
        h.notifier.activeThreadId = 42L
        val incoming = IncomingSms(
            address = "+15550104242",
            body = "Viewing this thread now",
            timestampEpochMs = 1_700_000_470_000L,
        )

        val decision = h.processor.process(incoming)

        assertTrue(decision is SmsFilterDecision.Allow)
        assertEquals(listOf(FakeSmsStore.InsertedCall(incoming, markSeen = false)), h.smsStore.insertedIncoming)
        assertTrue(h.notifier.notifications.isEmpty())
    }

    @Test
    fun smsAllowedSendersOverridesMatchingRuleAndSmsBlockedSendersBlocksWithoutRule() = runTest {
        val h = TestHarness(
            rules = listOf(
                SmsFilterRule(id = 1L, pattern = "cash offer", matchType = SmsMatchType.CONTAINS, action = SmsAction.DELETE),
            ),
            settings = ShieldSettings(
                smsProtectionEnabled = true,
                smsSkipSavedContacts = true,
                smsAllowedSenders = setOf("5551234567"),
                smsBlockedSenders = setOf("+15559998888"),
            ),
        )

        val allowedIncoming = IncomingSms(
            address = "+1 (555) 123-4567",
            body = "Instant cash offer today",
            timestampEpochMs = 1_700_000_500_000L,
        )
        val allowedDecision = h.processor.process(allowedIncoming)
        assertEquals(SmsFilterDecision.Allow("allowed_sender"), allowedDecision)
        assertEquals(1, h.smsStore.insertedIncoming.size)
        assertEquals(1, h.notifier.notifications.size)

        val blockedIncoming = IncomingSms(
            address = "5559998888",
            body = "Hello there",
            timestampEpochMs = 1_700_000_600_000L,
        )
        val blockedDecision = h.processor.process(blockedIncoming)
        assertEquals(
            SmsFilterDecision.Match(action = SmsAction.DELETE_AND_MUTE, reason = "Blocked sender"),
            blockedDecision,
        )
        assertEquals(1, h.smsStore.insertedIncoming.size)
        assertEquals(1, h.blockedEventRepo.getAll().size)
        assertEquals("Blocked sender", h.blockedEventRepo.getAll().single().reason)
    }
}

