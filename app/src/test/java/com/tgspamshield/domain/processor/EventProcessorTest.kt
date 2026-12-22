package com.tgspamshield.domain.processor

import com.tgspamshield.data.repository.InMemoryAllowlistRepository
import com.tgspamshield.data.repository.InMemoryBlockedEventRepository
import com.tgspamshield.data.repository.InMemorySettingsRepository
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.AllowedUser
import com.tgspamshield.domain.model.BlockedEvent
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.GroupAddEvent
import com.tgspamshield.domain.model.GroupMessageEvent
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.domain.model.UserType
import com.tgspamshield.domain.notifier.AllowedMessageNotification
import com.tgspamshield.domain.notifier.AllowedMessageNotifier
import com.tgspamshield.domain.notifier.NoOpAllowedMessageNotifier
import com.tgspamshield.fakes.FakeTelegramClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class EventProcessorTest {

    private val currentUserId = 1001L
    private val activatedAt = 1_700_000_000L

    private class TestHarness(
        testScope: TestScope,
        initialSettings: ShieldSettings = ShieldSettings(
            protectionEnabled = true,
            enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
            allowMutualGroupMembers = false,
            autoLeaveStrangerGroups = true,
            blockStrangerGroupInviter = false,
            activatedAtEpochSec = 1_700_000_000L,
        ),
        initialAllowlist: List<AllowedUser> = emptyList(),
        allowedMessageNotifier: AllowedMessageNotifier = NoOpAllowedMessageNotifier,
    ) {
        val client = FakeTelegramClient(
            currentUser = UserProfile(id = 1001L, firstName = "Self", username = "self_user"),
        )
        val settingsRepo = InMemorySettingsRepository(initialSettings)
        val allowlistRepo = InMemoryAllowlistRepository(initialAllowlist)
        val blockedEventRepo = InMemoryBlockedEventRepository()
        val throttler = ActionThrottler(
            dedupWindowMs = 30_000L,
            nowEpochMs = { testScope.testScheduler.currentTime },
            jitterDelayMsProvider = { 1_000L },
        )
        val processor = EventProcessor(
            telegramClient = client,
            settingsRepository = settingsRepo,
            allowlistRepository = allowlistRepo,
            blockedEventRepository = blockedEventRepo,
            filterPipeline = FilterPipeline(),
            actionThrottler = throttler,
            allowedMessageNotifier = allowedMessageNotifier,
            nowEpochMs = { 1_700_000_500_000L + testScope.testScheduler.currentTime },
        )
    }

    private fun dm(
        senderId: Long = 5000L,
        chatId: Long = senderId,
        messageId: Long = 1L,
        epochSec: Long = activatedAt + 10L,
        isOutgoing: Boolean = false,
        text: String = "Buy cheap crypto!",
        hasReadOutboxHistory: Boolean = false,
    ) = PrivateMessageEvent(
        chatId = chatId,
        messageId = messageId,
        senderUserId = senderId,
        messageEpochSec = epochSec,
        isOutgoing = isOutgoing,
        messageText = text,
        hasReadOutboxHistory = hasReadOutboxHistory,
    )

    private fun groupAdd(
        chatId: Long = -100999L,
        messageId: Long = 55L,
        inviterUserId: Long = 6000L,
        addedUserIds: List<Long> = listOf(currentUserId),
        chatTitle: String = "Crypto Pump VIP",
        epochSec: Long = activatedAt + 20L,
    ) = GroupAddEvent(
        chatId = chatId,
        messageId = messageId,
        inviterUserId = inviterUserId,
        addedUserIds = addedUserIds,
        chatTitle = chatTitle,
        messageEpochSec = epochSec,
    )

    private fun groupMsg(
        chatId: Long = -100888L,
        messageId: Long = 77L,
        senderUserId: Long = 5002L,
        chatTitle: String = "Team Chat",
        epochSec: Long = activatedAt + 30L,
        isOutgoing: Boolean = false,
        text: String = "Hello team!",
        isMuted: Boolean = false,
        isSupergroup: Boolean = false,
        senderName: String? = null,
    ) = GroupMessageEvent(
        chatId = chatId,
        messageId = messageId,
        senderUserId = senderUserId,
        chatTitle = chatTitle,
        messageEpochSec = epochSec,
        isOutgoing = isOutgoing,
        messageText = text,
        isMuted = isMuted,
        isSupergroup = isSupergroup,
        senderName = senderName,
    )

    private class RecordingAllowedMessageNotifier(
        private val onNotify: ((AllowedMessageNotification) -> Unit)? = null,
    ) : AllowedMessageNotifier {
        override var activeChatId: Long? = null
        val notifications = mutableListOf<AllowedMessageNotification>()
        val cancelledChatIds = mutableListOf<Long>()

        override fun notifyAllowedMessage(notification: AllowedMessageNotification) {
            onNotify?.invoke(notification)
            notifications.add(notification)
        }

        override fun cancelChatNotification(chatId: Long) {
            cancelledChatIds.add(chatId)
        }
    }

    @Test
    fun protectedAndAllowedDirectMessagesAreNeverBlockedOrLogged() = runTest {
        val h = TestHarness(
            testScope = this,
            initialAllowlist = listOf(
                AllowedUser(userId = 5004L, displayName = "Allowlisted", addedAtEpochMs = 1L),
            ),
        )
        h.client.users[5001L] = UserProfile(id = 5001L, firstName = "Support", isSupport = true)
        h.client.users[5002L] = UserProfile(id = 5002L, firstName = "Contact", isContact = true)
        h.client.users[5003L] = UserProfile(id = 5003L, firstName = "PriorUser")
        h.client.priorOutgoingChatIds.add(5003L)
        h.client.users[5005L] = UserProfile(id = 5005L, firstName = "StartedBot", type = UserType.BOT)
        h.client.priorOutgoingChatIds.add(5005L)
        h.client.users[5006L] = UserProfile(id = 5006L, firstName = "OldStranger")

        val allowedCases = listOf(
            dm(senderId = 777000L, messageId = 1L) to "telegram_official",
            dm(senderId = 42777L, messageId = 2L) to "telegram_official",
            dm(senderId = 5001L, messageId = 3L) to "telegram_official",
            dm(senderId = currentUserId, messageId = 4L) to "saved_messages",
            dm(senderId = 5006L, messageId = 5L, isOutgoing = true) to "outgoing",
            dm(senderId = 5002L, messageId = 6L) to "telegram_contact",
            dm(senderId = 5003L, messageId = 7L) to "prior_history",
            dm(senderId = 5005L, messageId = 8L) to "started_bot",
            dm(senderId = 5004L, messageId = 9L) to "local_allowlist",
            dm(senderId = 5006L, messageId = 10L, epochSec = activatedAt - 1L) to "pre_activation_message",
        )

        for ((event, expectedReason) in allowedCases) {
            val result = h.processor.process(event)
            assertEquals(ProcessResult.Allowed(expectedReason), result)
        }

        assertTrue(h.client.mutationOperations().isEmpty())
        assertTrue(h.blockedEventRepo.getAll().isEmpty())
    }

    @Test
    fun dmEnforcementBlockAndDeleteCallsBlockAndDeleteAndLogsEvent() = runTest {
        val h = TestHarness(this)
        h.client.users[5100L] = UserProfile(
            id = 5100L,
            firstName = "Spam",
            lastName = "Sender",
            username = "spammer",
        )

        val result = h.processor.process(dm(senderId = 5100L, chatId = 5100L, text = "Hello"))

        assertTrue(result is ProcessResult.Enforced)
        val blocked = (result as ProcessResult.Enforced).blockedEvent
        assertEquals(EventType.STRANGER_DM, blocked.eventType)
        assertEquals(ActionTaken.BLOCKED_AND_DELETED, blocked.actionTaken)
        assertEquals("stranger_dm", blocked.reason)
        assertEquals("Spam Sender", blocked.senderDisplayName)
        assertEquals("spammer", blocked.senderUsername)
        assertEquals(listOf("blockSender(5100)", "deleteChatLocal(5100)"), h.client.mutationOperations())
        assertEquals(listOf(blocked), h.blockedEventRepo.getAll())
    }

    @Test
    fun dmEnforcementArchiveAndMuteCallsMuteAndArchiveAndLogsEvent() = runTest {
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.ARCHIVE_AND_MUTE,
                activatedAtEpochSec = activatedAt,
            ),
        )
        h.client.users[5200L] = UserProfile(id = 5200L, firstName = "Unknown")

        val result = h.processor.process(dm(senderId = 5200L, chatId = 5200L))

        assertTrue(result is ProcessResult.Enforced)
        val blocked = (result as ProcessResult.Enforced).blockedEvent
        assertEquals(ActionTaken.ARCHIVED_AND_MUTED, blocked.actionTaken)
        assertEquals(listOf("muteAndArchiveChat(5200)"), h.client.mutationOperations())
        assertEquals(1, h.blockedEventRepo.getAll().size)
    }

    @Test
    fun dmEnforcementShadowMakesZeroMutationsAndLogsShadowEvent() = runTest {
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.SHADOW,
                activatedAtEpochSec = activatedAt,
            ),
        )
        h.client.users[5300L] = UserProfile(id = 5300L, firstName = "ShadowTarget")

        val result = h.processor.process(dm(senderId = 5300L, chatId = 5300L))

        assertTrue(result is ProcessResult.Enforced)
        val blocked = (result as ProcessResult.Enforced).blockedEvent
        assertEquals(ActionTaken.SHADOW_WOULD_BLOCK, blocked.actionTaken)
        assertTrue(h.client.mutationOperations().isEmpty())
        assertEquals(1, h.blockedEventRepo.getAll().size)
    }

    @Test
    fun dmSnippetTruncatesAt200CharsAndMapsBlankToMedia() = runTest {
        val h = TestHarness(this)

        val longText = "x".repeat(250)
        val longResult = h.processor.process(dm(senderId = 5401L, text = longText)) as ProcessResult.Enforced
        assertEquals(200, longResult.blockedEvent.messageSnippet.length)
        assertEquals("x".repeat(200), longResult.blockedEvent.messageSnippet)

        val blankResult = h.processor.process(dm(senderId = 5402L, text = "   ")) as ProcessResult.Enforced
        assertEquals("[Media]", blankResult.blockedEvent.messageSnippet)

        val emptyResult = h.processor.process(dm(senderId = 5403L, text = "")) as ProcessResult.Enforced
        assertEquals("[Media]", emptyResult.blockedEvent.messageSnippet)
    }

    @Test
    fun strangerGroupLeavesChatAndDeletesLocalWithoutBlockingInviterByDefault() = runTest {
        val h = TestHarness(this)
        h.client.users[6000L] = UserProfile(id = 6000L, firstName = "Stranger", lastName = "Inviter")

        val result = h.processor.process(groupAdd(chatId = -100777L, inviterUserId = 6000L, chatTitle = "Spam Group"))

        assertTrue(result is ProcessResult.Enforced)
        val blocked = (result as ProcessResult.Enforced).blockedEvent
        assertEquals(EventType.STRANGER_GROUP, blocked.eventType)
        assertEquals(ActionTaken.LEFT_GROUP, blocked.actionTaken)
        assertEquals("Spam Group", blocked.chatTitle)
        assertEquals("", blocked.messageSnippet)
        assertEquals("stranger_group_invite", blocked.reason)
        assertEquals(
            listOf("leaveChat(-100777)", "deleteChatLocal(-100777)"),
            h.client.mutationOperations(),
        )
        assertTrue(h.client.blockedUserIds.isEmpty())
    }

    @Test
    fun strangerGroupAlsoBlocksInviterWhenConfigured() = runTest {
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = true,
                activatedAtEpochSec = activatedAt,
            ),
        )

        val result = h.processor.process(groupAdd(chatId = -100888L, inviterUserId = 6001L))

        assertTrue(result is ProcessResult.Enforced)
        assertEquals(
            listOf("leaveChat(-100888)", "deleteChatLocal(-100888)", "blockSender(6001)"),
            h.client.mutationOperations(),
        )
        assertEquals(listOf(6001L), h.client.blockedUserIds)
    }

    @Test
    fun strangerGroupInShadowModeMakesZeroMutationsAndLogsShadowLeave() = runTest {
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.SHADOW,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = true,
                activatedAtEpochSec = activatedAt,
            ),
        )

        val result = h.processor.process(groupAdd(chatId = -100999L, inviterUserId = 6002L))

        assertTrue(result is ProcessResult.Enforced)
        val blocked = (result as ProcessResult.Enforced).blockedEvent
        assertEquals(ActionTaken.SHADOW_WOULD_LEAVE_GROUP, blocked.actionTaken)
        assertEquals(EventType.STRANGER_GROUP, blocked.eventType)
        assertEquals("", blocked.messageSnippet)
        assertTrue(h.client.mutationOperations().isEmpty())
    }

    @Test
    fun groupAddAllowedCasesPerformZeroMutationsAndZeroLogs() = runTest {
        val h = TestHarness(
            testScope = this,
            initialAllowlist = listOf(
                AllowedUser(userId = 6012L, displayName = "AllowlistedInviter", addedAtEpochMs = 1L),
            ),
        )
        h.client.users[6010L] = UserProfile(id = 6010L, firstName = "Contact", isContact = true)
        h.client.users[6011L] = UserProfile(id = 6011L, firstName = "Support", isSupport = true)

        assertEquals(
            ProcessResult.Allowed("self_joined"),
            h.processor.process(groupAdd(inviterUserId = currentUserId)),
        )
        assertEquals(
            ProcessResult.Allowed("telegram_contact"),
            h.processor.process(groupAdd(inviterUserId = 6010L)),
        )
        assertEquals(
            ProcessResult.Allowed("local_allowlist"),
            h.processor.process(groupAdd(inviterUserId = 6012L)),
        )
        assertEquals(
            ProcessResult.Allowed("telegram_official"),
            h.processor.process(groupAdd(inviterUserId = 777000L)),
        )
        assertEquals(
            ProcessResult.Allowed("telegram_official"),
            h.processor.process(groupAdd(inviterUserId = 42777L)),
        )
        assertEquals(
            ProcessResult.Allowed("telegram_official"),
            h.processor.process(groupAdd(inviterUserId = 6011L)),
        )
        assertEquals(
            ProcessResult.Allowed("current_user_not_added"),
            h.processor.process(groupAdd(inviterUserId = 6099L, addedUserIds = listOf(8888L))),
        )
        assertEquals(
            ProcessResult.Allowed("pre_activation_message"),
            h.processor.process(groupAdd(inviterUserId = 6099L, epochSec = activatedAt - 5L)),
        )

        h.settingsRepo.setAutoLeaveStrangerGroups(false)
        assertEquals(
            ProcessResult.Allowed("auto_leave_disabled"),
            h.processor.process(groupAdd(inviterUserId = 6099L)),
        )

        h.settingsRepo.setAutoLeaveStrangerGroups(true)
        h.settingsRepo.setProtectionEnabled(false)
        assertEquals(
            ProcessResult.Allowed("protection_disabled"),
            h.processor.process(groupAdd(inviterUserId = 6099L)),
        )

        assertTrue(h.client.mutationOperations().isEmpty())
        assertTrue(h.blockedEventRepo.getAll().isEmpty())
    }

    @Test
    fun burstDeduplicationSequentialRapidMessagesEnforcesOnlyOnce() = runTest {
        val h = TestHarness(this)

        val r1 = h.processor.process(dm(senderId = 7001L, messageId = 1L))
        val r2 = h.processor.process(dm(senderId = 7001L, messageId = 2L))
        val r3 = h.processor.process(dm(senderId = 7001L, messageId = 3L))

        assertTrue(r1 is ProcessResult.Enforced)
        assertEquals(ProcessResult.Deduplicated, r2)
        assertEquals(ProcessResult.Deduplicated, r3)
        assertEquals(listOf(7001L), h.client.blockedUserIds)
        assertEquals(listOf(7001L), h.client.deletedChatIds)
        assertEquals(1, h.blockedEventRepo.getAll().size)
    }

    @Test
    fun burstDeduplicationConcurrentLaunchesEnforcesOnlyOnce() = runTest {
        val h = TestHarness(this)

        val results = (1..3).map { msgId ->
            async {
                h.processor.process(dm(senderId = 7002L, messageId = msgId.toLong()))
            }
        }.awaitAll()

        assertEquals(1, results.count { it is ProcessResult.Enforced })
        assertEquals(2, results.count { it == ProcessResult.Deduplicated })
        assertEquals(listOf(7002L), h.client.blockedUserIds)
        assertEquals(listOf(7002L), h.client.deletedChatIds)
        assertEquals(1, h.blockedEventRepo.getAll().size)
    }

    @Test
    fun transientNetworkErrorReturnsFailedWithoutLoggingAndReleasesBurstLockForRetry() = runTest {
        val h = TestHarness(this)
        h.client.failNextBlockSender = IOException("network lost")

        val failed = h.processor.process(dm(senderId = 7500L, messageId = 1L))
        assertTrue(failed is ProcessResult.Failed)
        assertTrue((failed as ProcessResult.Failed).error is IOException)
        assertTrue(h.blockedEventRepo.getAll().isEmpty())
        assertTrue(h.client.blockedUserIds.isEmpty())
        assertTrue(h.client.deletedChatIds.isEmpty())

        // Retry with next message from same sender should succeed because burst lock was released
        val retried = h.processor.process(dm(senderId = 7500L, messageId = 2L))
        assertTrue(retried is ProcessResult.Enforced)
        assertEquals(listOf(7500L), h.client.blockedUserIds)
        assertEquals(listOf(7500L), h.client.deletedChatIds)
        assertEquals(1, h.blockedEventRepo.getAll().size)
    }

    @Test
    fun unblockAndAllowAddsToAllowlistBeforeTelegramUnblockAndMarksUnblocked() = runTest {
        val h = TestHarness(this)
        val enforced = h.processor.process(dm(senderId = 8001L, chatId = 8001L)) as ProcessResult.Enforced
        val savedEvent = enforced.blockedEvent
        assertFalse(h.allowlistRepo.isAllowed(8001L))
        assertFalse(savedEvent.unblocked)

        var allowlistedAtMomentOfUnblock = false
        h.client.onMutation = { op ->
            if (op == "unblockSender(8001)") {
                allowlistedAtMomentOfUnblock = h.allowlistRepo.isAllowed(8001L)
            }
        }

        h.processor.unblockAndAllow(savedEvent)

        assertTrue(allowlistedAtMomentOfUnblock)
        assertTrue(h.allowlistRepo.isAllowed(8001L))
        assertEquals(listOf(8001L), h.client.unblockedUserIds)
        val updated = h.blockedEventRepo.getAll().single { it.id == savedEvent.id }
        assertTrue(updated.unblocked)
    }

    @Test
    fun unblockAndAllowForArchivedAndMutedAddsToAllowlistBeforeUnmuteAndUnarchive() = runTest {
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.ARCHIVE_AND_MUTE,
                activatedAtEpochSec = activatedAt,
            ),
        )
        val enforced = h.processor.process(dm(senderId = 8002L, chatId = 8002L)) as ProcessResult.Enforced
        val savedEvent = enforced.blockedEvent
        assertEquals(ActionTaken.ARCHIVED_AND_MUTED, savedEvent.actionTaken)

        var allowlistedAtMomentOfUnmute = false
        h.client.onMutation = { op ->
            if (op == "unmuteAndUnarchiveChat(8002)") {
                allowlistedAtMomentOfUnmute = h.allowlistRepo.isAllowed(8002L)
            }
        }

        h.processor.unblockAndAllow(savedEvent)

        assertTrue(allowlistedAtMomentOfUnmute)
        assertTrue(h.allowlistRepo.isAllowed(8002L))
        assertEquals(listOf(8002L), h.client.unmutedAndUnarchivedChatIds)
        assertTrue(h.blockedEventRepo.getAll().single { it.id == savedEvent.id }.unblocked)
    }

    @Test
    fun unblockAndAllowForShadowEventAllowlistsAndMarksUnblockedWithoutTelegramMutations() = runTest {
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.SHADOW,
                activatedAtEpochSec = activatedAt,
            ),
        )
        val enforced = h.processor.process(dm(senderId = 8003L, chatId = 8003L)) as ProcessResult.Enforced
        val savedEvent: BlockedEvent = enforced.blockedEvent
        assertEquals(ActionTaken.SHADOW_WOULD_BLOCK, savedEvent.actionTaken)

        h.processor.unblockAndAllow(savedEvent)

        assertTrue(h.allowlistRepo.isAllowed(8003L))
        assertTrue(h.client.mutationOperations().isEmpty())
        assertTrue(h.blockedEventRepo.getAll().single { it.id == savedEvent.id }.unblocked)
    }

    @Test
    fun startCollectsLiveIncomingEventsFromTelegramClient() = runTest {
        val h = TestHarness(this)
        h.client.users[9001L] = UserProfile(id = 9001L, firstName = "Live", lastName = "Spammer")

        val job = h.processor.start(this)
        advanceUntilIdle()

        h.client.incomingEventsFlow.emit(dm(senderId = 9001L, chatId = 9001L, text = "Live spam"))
        advanceUntilIdle()

        assertEquals(listOf(9001L), h.client.blockedUserIds)
        assertEquals(listOf(9001L), h.client.deletedChatIds)
        val logged = h.blockedEventRepo.getAll()
        assertEquals(1, logged.size)
        assertEquals(9001L, logged.first().senderUserId)
        assertEquals(currentTime, 1_000L)

        job.cancel()
    }

    @Test
    fun rapidInvitesToDistinctSpamGroupsLeaveBothWhileDeduplicatingSameGroupChatId() = runTest {
        val h = TestHarness(this)

        val g1First = h.processor.process(groupAdd(chatId = -100111L, messageId = 1L, inviterUserId = 6501L, chatTitle = "Spam Group 1"))
        val g1Dup = h.processor.process(groupAdd(chatId = -100111L, messageId = 2L, inviterUserId = 6502L, chatTitle = "Spam Group 1"))
        val g2First = h.processor.process(groupAdd(chatId = -100222L, messageId = 3L, inviterUserId = 6501L, chatTitle = "Spam Group 2"))

        assertTrue(g1First is ProcessResult.Enforced)
        assertEquals(ProcessResult.Deduplicated, g1Dup)
        assertTrue(g2First is ProcessResult.Enforced)
        assertEquals(listOf(-100111L, -100222L), h.client.leftChatIds)
        assertEquals(listOf(-100111L, -100222L), h.client.deletedChatIds)
        assertEquals(2, h.blockedEventRepo.getAll().size)
    }

    @Test
    fun transientGroupLeaveErrorReleasesBurstLockForRetryWithoutLogging() = runTest {
        val h = TestHarness(this)
        h.client.failNextLeaveChat = IOException("group leave failed")

        val failed = h.processor.process(groupAdd(chatId = -100333L, messageId = 1L, inviterUserId = 6600L))
        assertTrue(failed is ProcessResult.Failed)
        assertTrue(h.blockedEventRepo.getAll().isEmpty())
        assertTrue(h.client.leftChatIds.isEmpty())

        val retried = h.processor.process(groupAdd(chatId = -100333L, messageId = 2L, inviterUserId = 6600L))
        assertTrue(retried is ProcessResult.Enforced)
        assertEquals(listOf(-100333L), h.client.leftChatIds)
        assertEquals(listOf(-100333L), h.client.deletedChatIds)
        assertEquals(1, h.blockedEventRepo.getAll().size)
    }

    @Test
    fun unblockAndAllowForGroupEventAllowlistsInviterBeforeUnblockAndMarksUnblocked() = runTest {
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = true,
                activatedAtEpochSec = activatedAt,
            ),
        )
        val enforced = h.processor.process(groupAdd(chatId = -100444L, inviterUserId = 6700L)) as ProcessResult.Enforced
        val saved = enforced.blockedEvent
        assertEquals(ActionTaken.LEFT_GROUP, saved.actionTaken)

        var allowlistedAtUnblock = false
        h.client.onMutation = { op ->
            if (op == "unblockSender(6700)") {
                allowlistedAtUnblock = h.allowlistRepo.isAllowed(6700L)
            }
        }

        h.processor.unblockAndAllow(saved)

        assertTrue(allowlistedAtUnblock)
        assertTrue(h.allowlistRepo.isAllowed(6700L))
        assertEquals(listOf(6700L), h.client.unblockedUserIds)
        assertTrue(h.blockedEventRepo.getAll().single { it.id == saved.id }.unblocked)
    }

    @Test
    fun unverifiedCurrentUserIdZeroFailsOpenWithZeroMutationsAndZeroLoggedEvents() = runTest {
        val h = TestHarness(this)
        h.client.currentUser = UserProfile(id = 0L, firstName = "Unknown")

        val result = h.processor.process(dm(senderId = 5500L, chatId = 5500L, text = "Hello"))

        assertEquals(ProcessResult.Allowed("unverified_self_guard"), result)
        assertTrue(h.client.mutationOperations().isEmpty())
        assertTrue(h.blockedEventRepo.getAll().isEmpty())
    }

    @Test
    fun concurrentBurstFromOfficialTelegramAccountsBypassesDeduplication() = runTest {
        val h = TestHarness(this)

        for (officialId in listOf(777000L, 42777L)) {
            val results = (1..3).map { msgId ->
                async {
                    h.processor.process(
                        dm(
                            senderId = officialId,
                            chatId = officialId,
                            messageId = msgId.toLong(),
                            text = "Login code $msgId",
                        ),
                    )
                }
            }.awaitAll()

            assertEquals(
                listOf(
                    ProcessResult.Allowed("telegram_official"),
                    ProcessResult.Allowed("telegram_official"),
                    ProcessResult.Allowed("telegram_official"),
                ),
                results,
            )
        }

        assertTrue(h.client.mutationOperations().isEmpty())
        assertTrue(h.blockedEventRepo.getAll().isEmpty())
    }

    @Test
    fun notifyAllowedDmsFalseNeverNotifiesAndPreservesLazySenderLookup() = runTest {
        val notifier = RecordingAllowedMessageNotifier()
        val notifications = notifier.notifications
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                activatedAtEpochSec = activatedAt,
                notifyAllowedDms = false,
            ),
            initialAllowlist = listOf(
                AllowedUser(userId = 5004L, displayName = "Allowlisted", addedAtEpochMs = 1L),
            ),
            allowedMessageNotifier = notifier,
        )

        assertEquals(
            ProcessResult.Allowed("telegram_official"),
            h.processor.process(dm(senderId = 777000L, messageId = 1L, text = "Code 12345")),
        )
        assertEquals(
            ProcessResult.Allowed("saved_messages"),
            h.processor.process(dm(senderId = currentUserId, messageId = 2L, text = "Note")),
        )
        assertEquals(
            ProcessResult.Allowed("outgoing"),
            h.processor.process(dm(senderId = 5099L, messageId = 3L, isOutgoing = true, text = "Sent")),
        )
        assertEquals(
            ProcessResult.Allowed("pre_activation_message"),
            h.processor.process(dm(senderId = 5099L, messageId = 4L, epochSec = activatedAt - 1L, text = "Old")),
        )

        assertTrue(notifications.isEmpty())
        assertTrue(h.client.getUserCalls.isEmpty())

        assertEquals(
            ProcessResult.Allowed("local_allowlist"),
            h.processor.process(dm(senderId = 5004L, messageId = 5L, text = "Hi there")),
        )
        assertTrue(notifications.isEmpty())
    }

    @Test
    fun notifyAllowedDmsTrueNotifiesForAllowedSendersWithFormattingAndFallback() = runTest {
        val notifier = RecordingAllowedMessageNotifier()
        val notifications = notifier.notifications
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                allowMutualGroupMembers = true,
                activatedAtEpochSec = activatedAt,
                notifyAllowedDms = true,
            ),
            initialAllowlist = listOf(
                AllowedUser(userId = 5004L, displayName = "Allowlisted", addedAtEpochMs = 1L),
            ),
            allowedMessageNotifier = notifier,
        )
        h.client.users[5002L] = UserProfile(
            id = 5002L,
            firstName = "Alice",
            lastName = "Smith",
            username = "alice_s",
            isContact = true,
        )
        h.client.users[5003L] = UserProfile(id = 5003L, firstName = "Prior", lastName = "User")
        h.client.priorOutgoingChatIds.add(5003L)
        h.client.users[5004L] = UserProfile(id = 5004L, firstName = "Allow", lastName = "Friend", username = "allow_u")
        h.client.users[5005L] = UserProfile(id = 5005L, firstName = "Helper", type = UserType.BOT)
        h.client.priorOutgoingChatIds.add(5005L)
        h.client.users[5006L] = UserProfile(id = 5006L, firstName = "Group", lastName = "Mate")
        h.client.mutualGroupsByUser[5006L] = 2

        assertEquals(
            ProcessResult.Allowed("telegram_contact"),
            h.processor.process(dm(senderId = 5002L, chatId = 5002L, messageId = 1L, text = "Hey Alice!")),
        )
        assertEquals(
            ProcessResult.Allowed("telegram_official"),
            h.processor.process(dm(senderId = 777000L, chatId = 777000L, messageId = 2L, text = "Login code: 99887")),
        )
        assertEquals(
            ProcessResult.Allowed("local_allowlist"),
            h.processor.process(dm(senderId = 5004L, chatId = 5004L, messageId = 3L, text = "   ")),
        )
        assertEquals(
            ProcessResult.Allowed("prior_history"),
            h.processor.process(dm(senderId = 5003L, chatId = 5003L, messageId = 4L, text = "a".repeat(250))),
        )
        assertEquals(
            ProcessResult.Allowed("started_bot"),
            h.processor.process(dm(senderId = 5005L, chatId = 5005L, messageId = 5L, text = "Bot update")),
        )
        assertEquals(
            ProcessResult.Allowed("mutual_group"),
            h.processor.process(dm(senderId = 5006L, chatId = 5006L, messageId = 6L, text = "From group")),
        )

        assertEquals(6, notifications.size)
        assertEquals(
            AllowedMessageNotification(
                chatId = 5002L,
                senderUserId = 5002L,
                senderDisplayName = "Alice Smith",
                senderUsername = "alice_s",
                messageSnippet = "Hey Alice!",
                allowReason = "telegram_contact",
                timestampEpochSec = activatedAt + 10L,
            ),
            notifications[0],
        )
        assertEquals(
            AllowedMessageNotification(
                chatId = 777000L,
                senderUserId = 777000L,
                senderDisplayName = "Telegram",
                senderUsername = null,
                messageSnippet = "Login code: 99887",
                allowReason = "telegram_official",
                timestampEpochSec = activatedAt + 10L,
            ),
            notifications[1],
        )
        assertEquals("[Media]", notifications[2].messageSnippet)
        assertEquals("local_allowlist", notifications[2].allowReason)
        assertEquals("Allow Friend", notifications[2].senderDisplayName)
        assertEquals("allow_u", notifications[2].senderUsername)

        assertEquals(EventProcessor.MAX_SNIPPET_CHARS, notifications[3].messageSnippet.length)
        assertEquals("a".repeat(EventProcessor.MAX_SNIPPET_CHARS), notifications[3].messageSnippet)
        assertEquals("prior_history", notifications[3].allowReason)

        assertEquals("started_bot", notifications[4].allowReason)
        assertEquals("Helper", notifications[4].senderDisplayName)

        assertEquals("mutual_group", notifications[5].allowReason)
        assertEquals("Group Mate", notifications[5].senderDisplayName)
    }

    @Test
    fun notifyAllowedDmsTrueSwallowsNotifierExceptionWithoutFailingProcessResult() = runTest {
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                activatedAtEpochSec = activatedAt,
                notifyAllowedDms = true,
            ),
            allowedMessageNotifier = RecordingAllowedMessageNotifier {
                throw IllegalStateException("NotificationManager failure")
            },
        )
        h.client.users[5010L] = UserProfile(id = 5010L, firstName = "Contact", isContact = true)

        val result = h.processor.process(dm(senderId = 5010L, chatId = 5010L, text = "Hello"))
        assertEquals(ProcessResult.Allowed("telegram_contact"), result)
    }

    @Test
    fun notifyAllowedDmsTrueSkipsNonNotifiableReasonsAndEnforcedStrangers() = runTest {
        val notifier = RecordingAllowedMessageNotifier()
        val notifications = notifier.notifications
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                activatedAtEpochSec = activatedAt,
                notifyAllowedDms = true,
            ),
            allowedMessageNotifier = notifier,
        )

        // Non-notifiable allow reasons while protectionEnabled = true
        assertEquals(
            ProcessResult.Allowed("outgoing"),
            h.processor.process(dm(senderId = 5600L, messageId = 1L, isOutgoing = true)),
        )
        assertEquals(
            ProcessResult.Allowed("saved_messages"),
            h.processor.process(dm(senderId = currentUserId, messageId = 2L)),
        )
        assertEquals(
            ProcessResult.Allowed("pre_activation_message"),
            h.processor.process(dm(senderId = 5600L, messageId = 3L, epochSec = activatedAt - 1L)),
        )

        // Enforced strangers across all three enforcement modes
        assertTrue(h.processor.process(dm(senderId = 5601L, chatId = 5601L, messageId = 4L)) is ProcessResult.Enforced)

        h.settingsRepo.setEnforcementMode(EnforcementMode.ARCHIVE_AND_MUTE)
        assertTrue(h.processor.process(dm(senderId = 5602L, chatId = 5602L, messageId = 5L)) is ProcessResult.Enforced)

        h.settingsRepo.setEnforcementMode(EnforcementMode.SHADOW)
        assertTrue(h.processor.process(dm(senderId = 5603L, chatId = 5603L, messageId = 6L)) is ProcessResult.Enforced)

        // protection_disabled allow reason
        h.settingsRepo.setProtectionEnabled(false)
        assertEquals(
            ProcessResult.Allowed("protection_disabled"),
            h.processor.process(dm(senderId = 5604L, chatId = 5604L, messageId = 7L)),
        )

        assertTrue(notifications.isEmpty())
    }

    @Test
    fun unblockAndAllowForSmsSpamMarksUnblockedWithoutTelegramOrAllowlistMutations() = runTest {
        val h = TestHarness(this)
        val smsEvent = BlockedEvent(
            eventType = EventType.SMS_SPAM,
            chatId = 0L,
            senderUserId = 0L,
            senderDisplayName = "+15550100",
            messageSnippet = "Cash offer for 123 Oak St",
            actionTaken = ActionTaken.SMS_DELETED_AND_MUTED,
            reason = "Rule: cash offer",
            unblocked = false,
            createdAtEpochMs = 1_700_000_000_000L,
        )
        val insertedId = h.blockedEventRepo.insert(smsEvent)
        val saved = smsEvent.copy(id = insertedId)

        h.processor.unblockAndAllow(saved)

        assertTrue(h.client.mutationOperations().isEmpty())
        assertFalse(h.allowlistRepo.isAllowed(0L))
        assertTrue(h.allowlistRepo.observeAll().first().isEmpty())
        assertTrue(h.blockedEventRepo.getAll().single { it.id == insertedId }.unblocked)

        // Unpersisted SMS event (id == 0L) is also handled safely as a no-op
        h.processor.unblockAndAllow(smsEvent)
        assertTrue(h.client.mutationOperations().isEmpty())
    }

    @Test
    fun groupMessageNotificationsNotifyForUnmutedBasicAndSupergroupsAndHandleBlankSender() = runTest {
        val notifier = RecordingAllowedMessageNotifier()
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                activatedAtEpochSec = activatedAt,
                notifyAllowedDms = true,
            ),
            allowedMessageNotifier = notifier,
        )
        h.client.users[5002L] = UserProfile(
            id = 5002L,
            firstName = "Alice",
            lastName = "Smith",
            username = "alice_s",
        )

        val r1 = h.processor.process(
            groupMsg(
                chatId = -100111L,
                senderUserId = 5002L,
                chatTitle = "  Engineering  ",
                text = "PR merged!",
                isSupergroup = true,
            ),
        )
        val r2 = h.processor.process(
            groupMsg(
                chatId = -100222L,
                senderUserId = 0L,
                chatTitle = " ",
                text = "   ",
                isSupergroup = false,
                senderName = null,
            ),
        )

        assertEquals(ProcessResult.Allowed("group_message"), r1)
        assertEquals(ProcessResult.Allowed("group_message"), r2)
        assertEquals(2, notifier.notifications.size)

        assertEquals(
            AllowedMessageNotification(
                chatId = -100111L,
                senderUserId = 5002L,
                senderDisplayName = "Alice Smith",
                senderUsername = "alice_s",
                messageSnippet = "PR merged!",
                allowReason = "group_message",
                timestampEpochSec = activatedAt + 30L,
                chatTitle = "Engineering",
                isGroup = true,
                isSupergroup = true,
            ),
            notifier.notifications[0],
        )
        assertEquals(
            AllowedMessageNotification(
                chatId = -100222L,
                senderUserId = 0L,
                senderDisplayName = "",
                senderUsername = null,
                messageSnippet = "[Media]",
                allowReason = "group_message",
                timestampEpochSec = activatedAt + 30L,
                chatTitle = "Group Chat",
                isGroup = true,
                isSupergroup = false,
            ),
            notifier.notifications[1],
        )
    }

    @Test
    fun groupAndDmNotificationsSkipMutedSelfOutgoingDisabledAndActiveChat() = runTest {
        val notifier = RecordingAllowedMessageNotifier()
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                activatedAtEpochSec = activatedAt,
                notifyAllowedDms = true,
            ),
            allowedMessageNotifier = notifier,
        )
        h.client.users[5002L] = UserProfile(id = 5002L, firstName = "Alice", isContact = true)

        // Muted group & muted DM
        h.processor.process(groupMsg(chatId = -100301L, senderUserId = 5002L, isMuted = true))
        h.processor.process(dm(senderId = 5002L, chatId = 5002L, messageId = 1L).copy(isMuted = true))

        // Outgoing & self in group
        h.processor.process(groupMsg(chatId = -100302L, senderUserId = 5002L, isOutgoing = true))
        h.processor.process(groupMsg(chatId = -100303L, senderUserId = currentUserId))

        // Active chat open for DM and Group
        notifier.activeChatId = 5002L
        h.processor.process(dm(senderId = 5002L, chatId = 5002L, messageId = 2L))
        notifier.activeChatId = -100304L
        h.processor.process(groupMsg(chatId = -100304L, senderUserId = 5002L))

        // Pre-activation group message
        notifier.activeChatId = null
        h.processor.process(groupMsg(chatId = -100305L, senderUserId = 5002L, epochSec = activatedAt - 5L))

        // Notifications disabled
        h.settingsRepo.setNotifyAllowedDms(false)
        h.processor.process(groupMsg(chatId = -100306L, senderUserId = 5002L))

        assertTrue(notifier.notifications.isEmpty())

        // Re-enable notifications with different activeChatId -> notifies!
        h.settingsRepo.setNotifyAllowedDms(true)
        notifier.activeChatId = 9999L
        h.processor.process(groupMsg(chatId = -100306L, senderUserId = 5002L, text = "Now active"))
        assertEquals(1, notifier.notifications.size)
        assertEquals(-100306L, notifier.notifications.single().chatId)
    }

    @Test
    fun forwardsMediaThumbnailPathToAllowedMessageNotifierForDmAndGroupMessages() = runTest {
        val notifier = RecordingAllowedMessageNotifier()
        val h = TestHarness(
            testScope = this,
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                activatedAtEpochSec = activatedAt,
                notifyAllowedDms = true,
            ),
            allowedMessageNotifier = notifier,
        )
        h.client.users[5002L] = UserProfile(id = 5002L, firstName = "Alice", isContact = true)

        h.processor.process(
            dm(senderId = 5002L, chatId = 5002L, messageId = 10L, text = "📷 Photo · Lunch")
                .copy(mediaThumbnailPath = "/cache/dm_thumb.jpg"),
        )
        h.processor.process(
            groupMsg(chatId = -100500L, senderUserId = 5002L, text = "🎬 GIF")
                .copy(mediaThumbnailPath = "/cache/group_thumb.jpg"),
        )

        assertEquals(2, notifier.notifications.size)
        assertEquals("📷 Photo · Lunch", notifier.notifications[0].messageSnippet)
        assertEquals("/cache/dm_thumb.jpg", notifier.notifications[0].mediaThumbnailPath)
        assertEquals("🎬 GIF", notifier.notifications[1].messageSnippet)
        assertEquals("/cache/group_thumb.jpg", notifier.notifications[1].mediaThumbnailPath)
    }
}
