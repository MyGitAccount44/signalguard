package com.tgspamshield.e2e

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.ShieldApplication
import com.tgspamshield.data.local.SettingsStore
import com.tgspamshield.data.local.ShieldDatabase
import com.tgspamshield.data.telegram.AuthState
import com.tgspamshield.data.telegram.ConnectionState
import com.tgspamshield.data.telegram.TdLibClientImpl
import com.tgspamshield.di.AppContainer
import com.tgspamshield.di.DefaultAppContainer
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.processor.ActionThrottler
import com.tgspamshield.fakes.FakeTdRawClient
import com.tgspamshield.service.ShieldForegroundService
import com.tgspamshield.service.ShieldServiceController
import com.tgspamshield.ui.navigation.MainTab
import com.tgspamshield.ui.navigation.ShieldApp
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.android.controller.ServiceController

@RunWith(RobolectricTestRunner::class)
class EndToEndScenarioTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: ShieldApplication
    private lateinit var originalContainer: AppContainer
    private val harnesses = mutableListOf<E2EHarness>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        originalContainer = app.container
        ShieldForegroundService.dispatcherOverride = null
        ShieldForegroundService.pruneIntervalMsOverride = null
        ShieldForegroundService.nowEpochMsProvider = System::currentTimeMillis
    }

    @After
    fun tearDown() {
        harnesses.asReversed().forEach { harness ->
            runCatching { harness.close() }
        }
        harnesses.clear()
        app.container = originalContainer
        ShieldForegroundService.dispatcherOverride = null
        ShieldForegroundService.pruneIntervalMsOverride = null
        ShieldForegroundService.nowEpochMsProvider = System::currentTimeMillis
    }

    // -------------------------------------------------------------------------
    // Scenario 1: 48-hour Shadow Mode Simulation
    // -------------------------------------------------------------------------

    @Test
    fun shadowMode48HourSimulationHasZeroFalsePositivesAndZeroMutations() = runBlocking {
        val t0 = 1_700_000_000L
        val harness = createHarness(
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.SHADOW,
                allowMutualGroupMembers = true,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = false,
                activatedAtEpochSec = t0,
                onboardingCompleted = true,
            ),
            initialClockEpochSec = t0,
        )

        val selfUser = tdUser(id = 1001L, firstName = "Self", lastName = "Owner")
        val officialLogin = tdUser(id = 777000L, firstName = "Telegram")
        val officialSupport = tdUser(id = 42777L, firstName = "Telegram Support", isSupport = true)
        val supportFlagUser = tdUser(id = 42999L, firstName = "Volunteer Support", isSupport = true)
        val contactUser = tdUser(id = 2001L, firstName = "Alice", isContact = true, isMutualContact = false)
        val mutualContactUser = tdUser(id = 2002L, firstName = "Bob", isContact = true, isMutualContact = true)
        val startedBotUser = tdUser(id = 3001L, firstName = "StartedBot", type = TdApi.UserTypeBot())
        val priorHistoryStranger = tdUser(id = 2003L, firstName = "Conferencemate", isContact = false)
        val mutualGroupStranger = tdUser(id = 2004L, firstName = "GroupPeer", isContact = false)
        val backlogStranger = tdUser(id = 2005L, firstName = "OldUnread", isContact = false)
        val outgoingTarget = tdUser(id = 2006L, firstName = "OutgoingRecipient", isContact = false)

        val unsolicitedStranger = tdUser(id = 8001L, firstName = "CryptoSpammer", editableUsername = "crypto_spam")
        val unsolicitedBot = tdUser(id = 8002L, firstName = "AirdropBot", editableUsername = "airdrop_bot", type = TdApi.UserTypeBot())
        val strangerInviter = tdUser(id = 8003L, firstName = "GroupSpammer", editableUsername = "group_spam")

        harness.registerUsers(
            selfUser,
            officialLogin,
            officialSupport,
            supportFlagUser,
            contactUser,
            mutualContactUser,
            startedBotUser,
            priorHistoryStranger,
            mutualGroupStranger,
            backlogStranger,
            outgoingTarget,
            unsolicitedStranger,
            unsolicitedBot,
            strangerInviter,
        )
        harness.contacts = listOf(contactUser, mutualContactUser)

        // Private chats
        listOf(
            777000L, 42777L, 42999L, 1001L, 2001L, 2002L, 2003L, 2004L, 2005L, 2006L, 3001L, 8001L, 8002L,
        ).forEach { uid ->
            harness.registerChat(tdChat(id = uid, type = TdApi.ChatTypePrivate(uid)))
        }
        // Group chats
        harness.registerChat(
            tdChat(id = -100776L, type = TdApi.ChatTypeBasicGroup(776L), title = "Self Joined Group"),
        )
        harness.registerChat(
            tdChat(id = -100777L, type = TdApi.ChatTypeSupergroup(777L, false), title = "Contact Group"),
        )
        harness.registerChat(
            tdChat(id = -1008003L, type = TdApi.ChatTypeSupergroup(8003L, false), title = "Pump & Dump VIP"),
        )

        // Started bot: prior outgoing "/start" in GetChatHistory
        harness.registerChatHistory(
            chatId = 3001L,
            messages = arrayOf(
                tdMessage(
                    id = 300101L,
                    chatId = 3001L,
                    senderUserId = 1001L,
                    date = (t0 - 10_000L).toInt(),
                    isOutgoing = true,
                    text = "/start",
                ),
            ),
        )
        // Non-contact human with prior outgoing history in GetChatHistory
        harness.registerChatHistory(
            chatId = 2003L,
            messages = arrayOf(
                tdMessage(
                    id = 200301L,
                    chatId = 2003L,
                    senderUserId = 1001L,
                    date = (t0 - 5_000L).toInt(),
                    isOutgoing = true,
                    text = "Hey, nice meeting you!",
                ),
            ),
        )
        // Mutual group member: 1 group in common
        harness.registerGroupsInCommon(userId = 2004L, chatIds = longArrayOf(-100999L))

        harness.bringToReady(currentUser = selfUser)
        harness.startService()

        // Simulate 48 hours of traffic across all 13 legitimate cases + 3 unsolicited spam events
        // 1. Official 777000
        harness.pushPrivateMessage(id = 1L, chatId = 777000L, senderUserId = 777000L, dateSec = t0 + 60L, text = "Login code: 55112")
        // 2. Official 42777
        harness.pushPrivateMessage(id = 2L, chatId = 42777L, senderUserId = 42777L, dateSec = t0 + 120L, text = "Support update")
        // 3. isSupport == true
        harness.pushPrivateMessage(id = 3L, chatId = 42999L, senderUserId = 42999L, dateSec = t0 + 180L, text = "Volunteer reply")
        // 4. Saved Messages (self)
        harness.pushPrivateMessage(id = 4L, chatId = 1001L, senderUserId = 1001L, dateSec = t0 + 240L, text = "Note to self")
        // 5. Outgoing message
        harness.pushPrivateMessage(id = 5L, chatId = 2006L, senderUserId = 1001L, dateSec = t0 + 300L, isOutgoing = true, text = "Hi there")
        // 6. Pre-activation unread backlog (date < T0)
        harness.pushPrivateMessage(id = 6L, chatId = 2005L, senderUserId = 2005L, dateSec = t0 - 600L, text = "Old unread message")
        // 7. Contact
        harness.pushPrivateMessage(id = 7L, chatId = 2001L, senderUserId = 2001L, dateSec = t0 + 1_800L, text = "Lunch today?")
        // 8. Mutual contact
        harness.pushPrivateMessage(id = 8L, chatId = 2002L, senderUserId = 2002L, dateSec = t0 + 3_600L, text = "See you at 5")
        // 9. Started bot
        harness.pushPrivateMessage(id = 9L, chatId = 3001L, senderUserId = 3001L, dateSec = t0 + 7_200L, text = "Your weather forecast")
        // 10. Non-contact with prior outgoing history
        harness.pushPrivateMessage(id = 10L, chatId = 2003L, senderUserId = 2003L, dateSec = t0 + 21_600L, text = "Here are the slides")
        // 11. Mutual group member (allowMutualGroupMembers = true)
        harness.pushPrivateMessage(id = 11L, chatId = 2004L, senderUserId = 2004L, dateSec = t0 + 43_200L, text = "Saw your question in the group")
        // 12. Self-joined group
        harness.pushGroupAdd(id = 12L, chatId = -100776L, inviterUserId = 1001L, memberUserIds = longArrayOf(1001L), dateSec = t0 + 60_000L)
        // 13. Contact-invited group
        harness.pushGroupAdd(id = 13L, chatId = -100777L, inviterUserId = 2001L, memberUserIds = longArrayOf(1001L), dateSec = t0 + 70_000L)

        // Spam Event A: Unsolicited Stranger DM (hour 24)
        harness.pushPrivateMessage(id = 14L, chatId = 8001L, senderUserId = 8001L, dateSec = t0 + 86_400L, text = "Free crypto airdrop claim now")
        // Spam Event B: Unsolicited Bot DM without prior history (hour 36)
        harness.pushPrivateMessage(id = 15L, chatId = 8002L, senderUserId = 8002L, dateSec = t0 + 129_600L, text = "Tap to win 10 ETH")
        // Spam Event C: Stranger Group add (hour 47.5)
        harness.pushGroupAdd(id = 16L, chatId = -1008003L, inviterUserId = 8003L, memberUserIds = longArrayOf(1001L), dateSec = t0 + 171_000L)

        // Wait until all events through hour 47.5 have been processed and logged
        awaitCondition(message = "Timed out waiting for 48h shadow simulation events") {
            val events = harness.blockedEvents()
            val settings = harness.settingsRepository.getSettings()
            events.size == 3 && settings.lastProcessedMessageEpochSec >= t0 + 171_000L
        }

        val logged = harness.blockedEvents()
        assertEquals(3, logged.size)
        assertEquals(setOf(8001L, 8002L, 8003L), logged.map { it.senderUserId }.toSet())

        val bySender = logged.associateBy { it.senderUserId }
        assertEquals(ActionTaken.SHADOW_WOULD_BLOCK, bySender[8001L]?.actionTaken)
        assertEquals(EventType.STRANGER_DM, bySender[8001L]?.eventType)

        assertEquals(ActionTaken.SHADOW_WOULD_BLOCK, bySender[8002L]?.actionTaken)
        assertEquals(EventType.STRANGER_DM, bySender[8002L]?.eventType)

        assertEquals(ActionTaken.SHADOW_WOULD_LEAVE_GROUP, bySender[8003L]?.actionTaken)
        assertEquals(EventType.STRANGER_GROUP, bySender[8003L]?.eventType)

        // Zero outbound TDLib mutation calls and zero report calls
        val queries = harness.fakeRaw.sentQueries
        assertTrue(queries.filterIsInstance<TdApi.SetMessageSenderBlockList>().isEmpty())
        assertTrue(queries.filterIsInstance<TdApi.DeleteChatHistory>().isEmpty())
        assertTrue(queries.filterIsInstance<TdApi.DeleteChat>().isEmpty())
        assertTrue(queries.filterIsInstance<TdApi.SetChatNotificationSettings>().isEmpty())
        assertTrue(queries.filterIsInstance<TdApi.AddChatToList>().isEmpty())
        assertTrue(queries.filterIsInstance<TdApi.LeaveChat>().isEmpty())
        assertTrue(queries.filterIsInstance<TdApi.ReportChat>().isEmpty())
        assertTrue(queries.none { it::class.java.simpleName.contains("Report", ignoreCase = true) })
    }

    // -------------------------------------------------------------------------
    // Scenario 2: Block & Delete Burst Deduplication + Unblock & Allow Ordering
    // -------------------------------------------------------------------------

    @Test
    fun blockAndDeleteBurstDeduplicationAndUnblockAndAllowOrderingE2E() {
        val t0 = 1_700_000_000L
        val harness = createHarness(
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                activatedAtEpochSec = t0,
                onboardingCompleted = true,
            ),
            initialClockEpochSec = t0,
        )

        val selfUser = tdUser(id = 1001L, firstName = "Self")
        val stranger = tdUser(id = 9001L, firstName = "Burst Spammer", editableUsername = "burst_spam")
        harness.registerUsers(selfUser, stranger)
        harness.registerChat(tdChat(id = 9001L, type = TdApi.ChatTypePrivate(9001L)))

        var allowlistExistedBeforeUnblockCall: Boolean? = null
        harness.fakeRaw.registerHandler<TdApi.SetMessageSenderBlockList> { query ->
            val senderId = (query.senderId as? TdApi.MessageSenderUser)?.userId
            if (senderId == 9001L && query.blockList == null) {
                allowlistExistedBeforeUnblockCall = runBlocking {
                    harness.database.localAllowlistDao().exists(9001L)
                }
            }
            TdApi.Ok()
        }

        harness.bringToReady(currentUser = selfUser)
        harness.startService()

        composeRule.setContent {
            TgSpamShieldTheme {
                ShieldApp(container = harness.container)
            }
        }
        composeRule.waitForIdle()

        // Push rapid 3-message burst from 9001L
        harness.pushPrivateMessage(id = 101L, chatId = 9001L, senderUserId = 9001L, dateSec = t0 + 10L, text = "Burst msg 1")
        harness.pushPrivateMessage(id = 102L, chatId = 9001L, senderUserId = 9001L, dateSec = t0 + 11L, text = "Burst msg 2")
        harness.pushPrivateMessage(id = 103L, chatId = 9001L, senderUserId = 9001L, dateSec = t0 + 12L, text = "Burst msg 3")

        awaitCondition(message = "Timed out waiting for burst block & delete") {
            harness.blockedEvents().size == 1 &&
                harness.fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().size == 1
        }

        val blockCalls = harness.fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>()
        assertEquals(1, blockCalls.size)
        assertEquals(9001L, (blockCalls.single().senderId as TdApi.MessageSenderUser).userId)
        assertTrue(blockCalls.single().blockList is TdApi.BlockListMain)

        val deleteCalls = harness.fakeRaw.queriesOfType<TdApi.DeleteChatHistory>()
        assertEquals(1, deleteCalls.size)
        assertEquals(9001L, deleteCalls.single().chatId)
        assertFalse(deleteCalls.single().revoke)
        assertTrue(deleteCalls.single().removeFromChatList)

        val initialEvent = harness.blockedEvents().single()
        assertEquals(9001L, initialEvent.senderUserId)
        assertEquals(ActionTaken.BLOCKED_AND_DELETED, initialEvent.actionTaken)
        assertFalse(initialEvent.unblocked)

        // Navigate to Blocked Log tab and click Unblock & Allow
        composeRule.onNodeWithTag(MainTab.BLOCKED_LOG.testTag).performClick()
        composeRule.onNodeWithTag(MainTab.BLOCKED_LOG.testTag).assertIsSelected()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("unblock_button_${initialEvent.id}")
            .assertIsDisplayed()
            .assertTextEquals("Unblock & Allow")
            .performClick()

        awaitCondition(message = "Timed out waiting for Unblock & Allow to complete") {
            harness.blockedEvents().singleOrNull()?.unblocked == true &&
                harness.fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().count { it.blockList == null } == 1
        }
        composeRule.waitForIdle()

        assertEquals(true, allowlistExistedBeforeUnblockCall)
        assertTrue(runBlocking { harness.database.localAllowlistDao().exists(9001L) })
        composeRule.onNodeWithTag("unblock_button_${initialEvent.id}")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertTextEquals("Allowed")

        // Follow-up message from 9001L must be allowed via local_allowlist
        harness.pushPrivateMessage(id = 104L, chatId = 9001L, senderUserId = 9001L, dateSec = t0 + 100L, text = "Thanks for unblocking!")
        awaitCondition(message = "Timed out waiting for follow-up message from allowlisted user") {
            runBlocking { harness.settingsRepository.getSettings().lastProcessedMessageEpochSec >= t0 + 100L }
        }

        // No new block calls, still only 1 blocked_events row
        assertEquals(1, harness.fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().count { it.blockList is TdApi.BlockListMain })
        assertEquals(1, harness.blockedEvents().size)
    }

    // -------------------------------------------------------------------------
    // Scenario 3: Archive & Mute + Unblock & Allow Restores Main Chat List
    // -------------------------------------------------------------------------

    @Test
    fun archiveAndMuteAndUnblockAndAllowRestoresMainChatListE2E() {
        val t0 = 1_700_000_000L
        val harness = createHarness(
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.ARCHIVE_AND_MUTE,
                activatedAtEpochSec = t0,
                onboardingCompleted = true,
            ),
            initialClockEpochSec = t0,
        )

        val selfUser = tdUser(id = 1001L, firstName = "Self")
        val stranger = tdUser(id = 9002L, firstName = "Archive Stranger", editableUsername = "archive_stranger")
        harness.registerUsers(selfUser, stranger)
        harness.registerChat(tdChat(id = 9002L, type = TdApi.ChatTypePrivate(9002L)))

        harness.bringToReady(currentUser = selfUser)
        harness.startService()

        composeRule.setContent {
            TgSpamShieldTheme {
                ShieldApp(container = harness.container)
            }
        }
        composeRule.waitForIdle()

        harness.pushPrivateMessage(id = 201L, chatId = 9002L, senderUserId = 9002L, dateSec = t0 + 15L, text = "Check out this deal")

        awaitCondition(message = "Timed out waiting for Archive & Mute enforcement") {
            harness.blockedEvents().size == 1 &&
                harness.fakeRaw.queriesOfType<TdApi.AddChatToList>().size == 1
        }

        val muteCalls = harness.fakeRaw.queriesOfType<TdApi.SetChatNotificationSettings>()
        assertEquals(1, muteCalls.size)
        assertEquals(9002L, muteCalls.single().chatId)
        assertFalse(muteCalls.single().notificationSettings.useDefaultMuteFor)
        assertTrue(muteCalls.single().notificationSettings.muteFor > 0)

        val archiveCalls = harness.fakeRaw.queriesOfType<TdApi.AddChatToList>()
        assertEquals(1, archiveCalls.size)
        assertEquals(9002L, archiveCalls.single().chatId)
        assertTrue(archiveCalls.single().chatList is TdApi.ChatListArchive)

        assertTrue(harness.fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().isEmpty())
        assertTrue(harness.fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().isEmpty())

        val logged = harness.blockedEvents().single()
        assertEquals(9002L, logged.senderUserId)
        assertEquals(ActionTaken.ARCHIVED_AND_MUTED, logged.actionTaken)
        assertFalse(logged.unblocked)

        // Trigger Unblock & Allow via Blocked Log UI
        composeRule.onNodeWithTag(MainTab.BLOCKED_LOG.testTag).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unblock_button_${logged.id}").performClick()

        awaitCondition(message = "Timed out waiting for Archive & Mute Unblock & Allow") {
            harness.blockedEvents().singleOrNull()?.unblocked == true &&
                harness.fakeRaw.queriesOfType<TdApi.AddChatToList>().any { it.chatList is TdApi.ChatListMain }
        }
        composeRule.waitForIdle()

        assertTrue(runBlocking { harness.database.localAllowlistDao().exists(9002L) })

        val allNotifySettings = harness.fakeRaw.queriesOfType<TdApi.SetChatNotificationSettings>()
        assertEquals(2, allNotifySettings.size)
        assertEquals(9002L, allNotifySettings[1].chatId)
        assertFalse(allNotifySettings[1].notificationSettings.useDefaultMuteFor)
        assertEquals(0, allNotifySettings[1].notificationSettings.muteFor)

        val allListCalls = harness.fakeRaw.queriesOfType<TdApi.AddChatToList>()
        assertEquals(2, allListCalls.size)
        assertEquals(9002L, allListCalls[1].chatId)
        assertTrue(allListCalls[1].chatList is TdApi.ChatListMain)

        // Follow-up DM from 9002L must be allowed without re-archiving or re-muting
        harness.pushPrivateMessage(id = 202L, chatId = 9002L, senderUserId = 9002L, dateSec = t0 + 200L, text = "Follow up after allow")
        awaitCondition(message = "Timed out waiting for follow-up message from allowlisted 9002L") {
            runBlocking { harness.settingsRepository.getSettings().lastProcessedMessageEpochSec >= t0 + 200L }
        }

        assertEquals(2, harness.fakeRaw.queriesOfType<TdApi.SetChatNotificationSettings>().size)
        assertEquals(2, harness.fakeRaw.queriesOfType<TdApi.AddChatToList>().size)
        assertEquals(1, harness.blockedEvents().size)
    }

    // -------------------------------------------------------------------------
    // Scenario 4: Stranger Group Auto-Leave with Inviter Block Toggle Off & On
    // -------------------------------------------------------------------------

    @Test
    fun strangerGroupAutoLeaveWithOptionalInviterBlockToggleOffAndOnE2E() {
        val t0 = 1_700_000_000L
        val harness = createHarness(
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = false,
                activatedAtEpochSec = t0,
                onboardingCompleted = true,
            ),
            initialClockEpochSec = t0,
        )

        val selfUser = tdUser(id = 1001L, firstName = "Self")
        val inviterA = tdUser(id = 9101L, firstName = "Group Inviter A")
        val inviterB = tdUser(id = 9102L, firstName = "Group Inviter B")
        harness.registerUsers(selfUser, inviterA, inviterB)

        harness.registerChat(
            tdChat(id = -100501L, type = TdApi.ChatTypeSupergroup(501L, false), title = "Spam Group A"),
        )
        harness.registerChat(
            tdChat(id = -100502L, type = TdApi.ChatTypeBasicGroup(502L), title = "Spam Group B"),
        )

        harness.bringToReady(currentUser = selfUser)
        harness.startService()

        // Case A: blockStrangerGroupInviter = false (default OFF)
        harness.pushGroupAdd(
            id = 301L,
            chatId = -100501L,
            inviterUserId = 9101L,
            memberUserIds = longArrayOf(1001L),
            dateSec = t0 + 10L,
        )

        awaitCondition(message = "Timed out waiting for Case A stranger group leave") {
            harness.blockedEvents().size == 1 &&
                harness.fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().size +
                harness.fakeRaw.queriesOfType<TdApi.DeleteChat>().size >= 1 &&
                harness.settingsRepository.getSettings().lastProcessedMessageEpochSec >= t0 + 10L
        }

        val leaveCallsA = harness.fakeRaw.queriesOfType<TdApi.LeaveChat>()
        assertEquals(listOf(-100501L), leaveCallsA.map { it.chatId })
        assertTrue(
            harness.fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().any { it.chatId == -100501L && it.removeFromChatList && !it.revoke } ||
                harness.fakeRaw.queriesOfType<TdApi.DeleteChat>().any { it.chatId == -100501L },
        )
        assertTrue(harness.fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().isEmpty())

        val eventA = harness.blockedEvents().single()
        assertEquals(EventType.STRANGER_GROUP, eventA.eventType)
        assertEquals(-100501L, eventA.chatId)
        assertEquals(9101L, eventA.senderUserId)
        assertEquals(ActionTaken.LEFT_GROUP, eventA.actionTaken)

        // Case B: blockStrangerGroupInviter = true (toggle ON)
        runBlocking {
            harness.settingsRepository.setBlockStrangerGroupInviter(true)
            assertTrue(harness.settingsRepository.getSettings().blockStrangerGroupInviter)
        }

        harness.pushGroupAdd(
            id = 302L,
            chatId = -100502L,
            inviterUserId = 9102L,
            memberUserIds = longArrayOf(1001L),
            dateSec = t0 + 20L,
        )

        awaitCondition(message = "Timed out waiting for Case B stranger group leave + inviter block") {
            harness.blockedEvents().size == 2 &&
                harness.fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>().size == 1 &&
                harness.settingsRepository.getSettings().lastProcessedMessageEpochSec >= t0 + 20L
        }

        val leaveCallsB = harness.fakeRaw.queriesOfType<TdApi.LeaveChat>()
        assertEquals(listOf(-100501L, -100502L), leaveCallsB.map { it.chatId })
        assertTrue(
            harness.fakeRaw.queriesOfType<TdApi.DeleteChatHistory>().any { it.chatId == -100502L && it.removeFromChatList && !it.revoke } ||
                harness.fakeRaw.queriesOfType<TdApi.DeleteChat>().any { it.chatId == -100502L },
        )

        val blockCallsB = harness.fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>()
        assertEquals(1, blockCallsB.size)
        assertEquals(9102L, (blockCallsB.single().senderId as TdApi.MessageSenderUser).userId)
        assertTrue(blockCallsB.single().blockList is TdApi.BlockListMain)

        val eventB = harness.blockedEvents().first { it.chatId == -100502L }
        assertEquals(EventType.STRANGER_GROUP, eventB.eventType)
        assertEquals(9102L, eventB.senderUserId)
        assertEquals(ActionTaken.LEFT_GROUP, eventB.actionTaken)
    }

    // -------------------------------------------------------------------------
    // Scenario 5: Log Out -> Offline Gap -> Re-Login Ignores Gap Messages (BUG-601)
    // -------------------------------------------------------------------------

    @Test
    fun logOutOfflineGapAndReLoginIgnoresMessagesReceivedWhileLoggedOutBug601E2E() {
        val t1 = 1_700_000_000L
        val t2 = 1_700_050_000L
        val t3 = 1_700_100_000L

        val harness = createHarness(
            initialSettings = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                activatedAtEpochSec = t1,
                lastProcessedMessageEpochSec = t1 + 50L,
                onboardingCompleted = true,
            ),
            initialClockEpochSec = t1,
        )

        val selfUser = tdUser(id = 1001L, firstName = "Self", lastName = "User", editableUsername = "self_user")
        val gapStranger = tdUser(id = 9201L, firstName = "Gap Stranger")
        val postLoginStranger = tdUser(id = 9202L, firstName = "Post Login Spammer")
        harness.registerUsers(selfUser, gapStranger, postLoginStranger)
        harness.registerChat(tdChat(id = 9201L, type = TdApi.ChatTypePrivate(9201L)))
        harness.registerChat(tdChat(id = 9202L, type = TdApi.ChatTypePrivate(9202L)))

        harness.bringToReady(currentUser = selfUser)
        val initialServiceController = harness.startService()

        composeRule.setContent {
            TgSpamShieldTheme {
                ShieldApp(container = harness.container)
            }
        }
        composeRule.waitForIdle()

        // Navigate to Settings -> Log Out -> Confirm Log Out
        composeRule.onNodeWithTag(MainTab.SETTINGS.testTag).performClick()
        composeRule.onNodeWithTag("settings_logout_button")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("confirm_logout_button").performClick()

        awaitCondition(message = "Timed out waiting for LogOut query and SettingsStore reset") {
            harness.fakeRaw.queriesOfType<TdApi.LogOut>().size == 1 &&
                runBlocking { !harness.settingsRepository.getSettings().onboardingCompleted }
        }

        // Simulate TDLib transitioning LoggingOut -> WaitPhoneNumber
        harness.fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateLoggingOut()))
        awaitCondition(message = "Timed out waiting for ShieldForegroundService to stop on LoggingOut") {
            Shadows.shadowOf(initialServiceController.get()).isStoppedBySelf
        }
        harness.fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitPhoneNumber()))
        composeRule.waitForIdle()

        val afterLogout = runBlocking { harness.settingsRepository.getSettings() }
        assertFalse(afterLogout.onboardingCompleted)
        assertEquals(0L, afterLogout.activatedAtEpochSec)
        assertEquals(0L, afterLogout.lastProcessedMessageEpochSec)
        assertEquals(1, harness.fakeRaw.queriesOfType<TdApi.LogOut>().size)
        assertTrue(harness.serviceStopCalls >= 1)

        // Advance simulated clock across offline gap to T3
        harness.clockEpochSec = t3

        // Complete re-login through ShieldApp UI
        composeRule.onNodeWithTag("welcome_get_started_button")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("phone_country_code_input").performTextReplacement("1")
        composeRule.onNodeWithTag("phone_number_input").performTextInput("5550102030")
        composeRule.onNodeWithTag("phone_submit_button")
            .performScrollTo()
            .performClick()

        awaitCondition(message = "Timed out waiting for SetAuthenticationPhoneNumber") {
            harness.fakeRaw.queriesOfType<TdApi.SetAuthenticationPhoneNumber>().size == 1
        }
        assertEquals(
            "+15550102030",
            harness.fakeRaw.queriesOfType<TdApi.SetAuthenticationPhoneNumber>().single().phoneNumber,
        )

        val codeInfo = TdApi.AuthenticationCodeInfo().apply { phoneNumber = "+15550102030" }
        harness.fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitCode(codeInfo)))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("otp_code_input").performTextInput("12345")
        composeRule.onNodeWithTag("otp_submit_button")
            .performScrollTo()
            .performClick()

        awaitCondition(message = "Timed out waiting for CheckAuthenticationCode") {
            harness.fakeRaw.queriesOfType<TdApi.CheckAuthenticationCode>().size == 1
        }
        assertEquals("12345", harness.fakeRaw.queriesOfType<TdApi.CheckAuthenticationCode>().single().code)

        // TDLib becomes Ready at T3
        harness.fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
        harness.fakeRaw.pushUpdate(TdApi.UpdateConnectionState(TdApi.ConnectionStateReady()))

        awaitCondition(message = "Timed out waiting for AuthState.Ready after re-login") {
            harness.container.telegramClient.authState.value is AuthState.Ready
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("checklist_finish_button")
            .performScrollTo()
            .performClick()

        awaitCondition(message = "Timed out waiting for Main Shell after Finish Setup") {
            runBlocking { harness.settingsRepository.getSettings().onboardingCompleted }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(MainTab.TELEGRAM.testTag).assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag(MainTab.DASHBOARD.testTag).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("welcome_get_started_button").fetchSemanticsNodes().size)

        val reloggedSettings = runBlocking { harness.settingsRepository.getSettings() }
        assertTrue(reloggedSettings.activatedAtEpochSec >= t3)

        // Start ShieldForegroundService again for the new session
        harness.startService(startId = 2)

        // Deliver 1) unread stranger DM from offline gap (T1 < T2 < T3) -> MUST be ignored
        //         2) new stranger DM after re-login (T3 + 30) -> MUST be blocked & logged
        harness.pushPrivateMessage(id = 501L, chatId = 9201L, senderUserId = 9201L, dateSec = t2, text = "Sent while logged out")
        harness.pushPrivateMessage(id = 502L, chatId = 9202L, senderUserId = 9202L, dateSec = t3 + 30L, text = "Sent after re-login")

        awaitCondition(message = "Timed out waiting for post-login spam message to be enforced") {
            harness.blockedEvents().size == 1 &&
                runBlocking { harness.settingsRepository.getSettings().lastProcessedMessageEpochSec >= t3 + 30L }
        }

        val blockCalls = harness.fakeRaw.queriesOfType<TdApi.SetMessageSenderBlockList>()
        assertEquals(1, blockCalls.size)
        assertEquals(9202L, (blockCalls.single().senderId as TdApi.MessageSenderUser).userId)
        assertTrue(blockCalls.single().blockList is TdApi.BlockListMain)

        val events = harness.blockedEvents()
        assertEquals(1, events.size)
        assertEquals(9202L, events.single().senderUserId)
        assertEquals(ActionTaken.BLOCKED_AND_DELETED, events.single().actionTaken)
        assertTrue(events.none { it.senderUserId == 9201L })
    }

    // -------------------------------------------------------------------------
    // Full-Stack E2E Harness & Helpers
    // -------------------------------------------------------------------------

    private fun createHarness(
        initialSettings: ShieldSettings = ShieldSettings(),
        initialClockEpochSec: Long = 1_700_000_000L,
    ): E2EHarness {
        return E2EHarness(
            app = app,
            initialSettings = initialSettings,
            clockEpochSec = initialClockEpochSec,
        ).also {
            harnesses.add(it)
            app.container = it.container
        }
    }

    private fun awaitCondition(
        timeoutMs: Long = 10_000L,
        message: String = "Timed out waiting for condition",
        predicate: suspend () -> Boolean,
    ) {
        val deadlineNs = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadlineNs) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (runBlocking { predicate() }) {
                return
            }
            Thread.sleep(15)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(message, runBlocking { predicate() })
    }

    private class E2EHarness(
        private val app: ShieldApplication,
        initialSettings: ShieldSettings,
        @Volatile var clockEpochSec: Long,
    ) {
        val prefsFileName = "e2e_${UUID.randomUUID()}.preferences_pb"
        private val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val tdScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val database: ShieldDatabase = ShieldDatabase.createInMemory(app)
        val settingsRepository: SettingsStore = SettingsStore.create(
            context = app,
            scope = dataStoreScope,
            fileName = prefsFileName,
        )
        val fakeRaw = FakeTdRawClient()

        private val usersById = ConcurrentHashMap<Long, TdApi.User>()
        private val chatsById = ConcurrentHashMap<Long, TdApi.Chat>()
        private val historiesByChatId = ConcurrentHashMap<Long, Array<TdApi.Message>>()
        private val groupsInCommonByUserId = ConcurrentHashMap<Long, LongArray>()
        private val serviceControllers = mutableListOf<ServiceController<ShieldForegroundService>>()

        @Volatile
        var contacts: List<TdApi.User> = emptyList()

        @Volatile
        var serviceStartCalls: Int = 0
            private set

        @Volatile
        var serviceStopCalls: Int = 0
            private set

        val telegramClient = TdLibClientImpl(
            appContext = app,
            settingsRepository = settingsRepository,
            externalScope = tdScope,
            rawClientFactory = fakeRaw,
            apiId = 123456,
            apiHash = "e2e_test_api_hash",
            applicationVersion = "0.1.0-e2e",
            nowEpochSec = { clockEpochSec },
        )

        val container: DefaultAppContainer

        init {
            runBlocking {
                settingsRepository.updateSettings { initialSettings }
            }

            fakeRaw.registerHandler<TdApi.GetUser> { query ->
                usersById[query.userId] ?: TdApi.Error(404, "User ${query.userId} not found")
            }
            fakeRaw.registerHandler<TdApi.GetChat> { query ->
                chatsById[query.chatId] ?: TdApi.Error(404, "Chat ${query.chatId} not found")
            }
            fakeRaw.registerHandler<TdApi.GetChatHistory> { query ->
                val messages = historiesByChatId[query.chatId] ?: emptyArray()
                TdApi.Messages(messages.size, messages)
            }
            fakeRaw.registerHandler<TdApi.GetGroupsInCommon> { query ->
                val chatIds = groupsInCommonByUserId[query.userId] ?: LongArray(0)
                TdApi.Chats(chatIds.size, chatIds)
            }
            fakeRaw.registerHandler<TdApi.GetUserPrivacySettingRules> {
                TdApi.UserPrivacySettingRules(arrayOf(TdApi.UserPrivacySettingRuleAllowAll()))
            }

            container = DefaultAppContainer(
                context = app,
                mainDispatcher = Dispatchers.Default,
                database = database,
                settingsRepository = settingsRepository,
                telegramClient = telegramClient,
                filterPipeline = FilterPipeline(),
                actionThrottler = ActionThrottler(jitterDelayMsProvider = { 0L }),
                serviceControllerOverride = object : ShieldServiceController {
                    override fun startProtectionService(): Boolean {
                        serviceStartCalls++
                        return true
                    }

                    override fun stopProtectionService() {
                        serviceStopCalls++
                    }
                },
            )
        }

        fun registerUsers(vararg users: TdApi.User) {
            users.forEach { usersById[it.id] = it }
        }

        fun registerChat(chat: TdApi.Chat) {
            chatsById[chat.id] = chat
        }

        fun registerChatHistory(chatId: Long, messages: Array<TdApi.Message>) {
            historiesByChatId[chatId] = messages
        }

        fun registerGroupsInCommon(userId: Long, chatIds: LongArray) {
            groupsInCommonByUserId[userId] = chatIds
        }

        fun bringToReady(currentUser: TdApi.User) {
            registerUsers(currentUser)
            fakeRaw.registerHandler<TdApi.GetMe> { currentUser }
            fakeRaw.registerHandler<TdApi.GetContacts> {
                TdApi.Users(contacts.size, contacts.map { it.id }.toLongArray())
            }

            runBlocking {
                telegramClient.initialize()
            }
            fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateWaitTdlibParameters()))
            fakeRaw.pushUpdate(TdApi.UpdateAuthorizationState(TdApi.AuthorizationStateReady()))
            fakeRaw.pushUpdate(TdApi.UpdateConnectionState(TdApi.ConnectionStateReady()))

            val deadlineNs = System.nanoTime() + 10_000_000_000L
            while (System.nanoTime() < deadlineNs) {
                if (telegramClient.authState.value is AuthState.Ready &&
                    telegramClient.connectionState.value == ConnectionState.CONNECTED
                ) {
                    return
                }
                Thread.sleep(10)
            }
            assertTrue("Timed out waiting for TdLibClientImpl Ready state", telegramClient.authState.value is AuthState.Ready)
        }

        fun startService(startId: Int = 1): ServiceController<ShieldForegroundService> {
            val controller = Robolectric.buildService(
                ShieldForegroundService::class.java,
                ShieldForegroundService.createStartIntent(app),
            ).also { serviceControllers.add(it) }
            controller.create().startCommand(0, startId)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            return controller
        }

        fun pushPrivateMessage(
            id: Long,
            chatId: Long,
            senderUserId: Long,
            dateSec: Long,
            isOutgoing: Boolean = false,
            text: String = "Message $id",
        ) {
            fakeRaw.pushUpdate(
                TdApi.UpdateNewMessage(
                    tdMessage(
                        id = id,
                        chatId = chatId,
                        senderUserId = senderUserId,
                        date = dateSec.toInt(),
                        isOutgoing = isOutgoing,
                        text = text,
                    ),
                ),
            )
        }

        fun pushGroupAdd(
            id: Long,
            chatId: Long,
            inviterUserId: Long,
            memberUserIds: LongArray,
            dateSec: Long,
        ) {
            fakeRaw.pushUpdate(
                TdApi.UpdateNewMessage(
                    TdApi.Message().apply {
                        this.id = id
                        this.chatId = chatId
                        this.senderId = TdApi.MessageSenderUser(inviterUserId)
                        this.date = dateSec.toInt()
                        this.isOutgoing = false
                        this.content = TdApi.MessageChatAddMembers(memberUserIds)
                    },
                ),
            )
        }

        fun blockedEvents() = runBlocking { container.blockedEventRepository.getAll() }

        fun close() {
            serviceControllers.asReversed().forEach { controller ->
                runCatching { controller.destroy() }
            }
            serviceControllers.clear()
            runCatching { container.close() }
            runCatching { runBlocking { telegramClient.close() } }
            tdScope.cancel()
            dataStoreScope.cancel()
            database.close()
            File(app.filesDir, "datastore/$prefsFileName").delete()
        }
    }

    companion object {
        private fun tdUser(
            id: Long,
            firstName: String = "User$id",
            lastName: String = "",
            editableUsername: String? = null,
            type: TdApi.UserType = TdApi.UserTypeRegular(),
            isContact: Boolean = false,
            isMutualContact: Boolean = false,
            isSupport: Boolean = false,
        ): TdApi.User = TdApi.User().apply {
            this.id = id
            this.firstName = firstName
            this.lastName = lastName
            if (editableUsername != null) {
                this.usernames = TdApi.Usernames().apply {
                    this.activeUsernames = arrayOf(editableUsername)
                    this.editableUsername = editableUsername
                }
            }
            this.type = type
            this.isContact = isContact
            this.isMutualContact = isMutualContact
            this.isSupport = isSupport
        }

        private fun tdChat(
            id: Long,
            type: TdApi.ChatType,
            title: String = "Chat $id",
            lastReadOutboxMessageId: Long = 0L,
        ): TdApi.Chat = TdApi.Chat().apply {
            this.id = id
            this.type = type
            this.title = title
            this.lastReadOutboxMessageId = lastReadOutboxMessageId
        }

        private fun tdMessage(
            id: Long,
            chatId: Long,
            senderUserId: Long,
            date: Int,
            isOutgoing: Boolean = false,
            text: String = "Hello",
        ): TdApi.Message = TdApi.Message().apply {
            this.id = id
            this.chatId = chatId
            this.senderId = TdApi.MessageSenderUser(senderUserId)
            this.date = date
            this.isOutgoing = isOutgoing
            this.content = TdApi.MessageText(TdApi.FormattedText(text, emptyArray()), null, null)
        }
    }
}
