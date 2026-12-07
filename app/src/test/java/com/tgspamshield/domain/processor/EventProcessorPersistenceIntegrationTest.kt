package com.tgspamshield.domain.processor

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.data.local.SettingsStore
import com.tgspamshield.data.local.ShieldDatabase
import com.tgspamshield.data.local.toDomain
import com.tgspamshield.data.repository.RoomAllowlistRepository
import com.tgspamshield.data.repository.RoomBlockedEventRepository
import com.tgspamshield.domain.filter.FilterPipeline
import com.tgspamshield.domain.model.ActionTaken
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.domain.model.EventType
import com.tgspamshield.domain.model.GroupAddEvent
import com.tgspamshield.domain.model.PrivateMessageEvent
import com.tgspamshield.domain.model.ShieldSettings
import com.tgspamshield.domain.model.UserProfile
import com.tgspamshield.fakes.FakeTelegramClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EventProcessorPersistenceIntegrationTest {

    private val currentUserId = 1001L
    private val activatedAt = 1_700_000_000L

    private lateinit var db: ShieldDatabase
    private val createdPrefsFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = ShieldDatabase.createInMemory(context)
    }

    @After
    fun tearDown() {
        db.close()
        createdPrefsFiles.forEach { file ->
            file.delete()
            File("${file.absolutePath}.tmp").delete()
        }
        createdPrefsFiles.clear()
    }

    private fun newTempPrefsFile(): File {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(context.cacheDir, "datastore-integration-tests").apply { mkdirs() }
        return File(dir, "settings_${UUID.randomUUID()}.preferences_pb").canonicalFile.also {
            createdFilesAdd(it)
        }
    }

    private fun createdFilesAdd(file: File) {
        createdPrefsFiles.add(file)
    }

    private inner class IntegrationHarness(
        testScope: TestScope,
        val settingsStore: SettingsStore,
    ) {
        val client = FakeTelegramClient(
            currentUser = UserProfile(id = currentUserId, firstName = "Self", username = "self_user"),
        )
        val allowlistRepo = RoomAllowlistRepository(db.localAllowlistDao())
        val blockedEventRepo = RoomBlockedEventRepository(db.blockedEventDao())
        val throttler = ActionThrottler(
            dedupWindowMs = 30_000L,
            nowEpochMs = { testScope.testScheduler.currentTime },
            jitterDelayMsProvider = { 0L },
        )
        val processor = EventProcessor(
            telegramClient = client,
            settingsRepository = settingsStore,
            allowlistRepository = allowlistRepo,
            blockedEventRepository = blockedEventRepo,
            filterPipeline = FilterPipeline(),
            actionThrottler = throttler,
            nowEpochMs = { 1_700_000_500_000L + testScope.testScheduler.currentTime },
        )
    }

    private suspend fun createSettingsStore(
        testScope: TestScope,
        initial: ShieldSettings = ShieldSettings(
            protectionEnabled = true,
            enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
            allowMutualGroupMembers = false,
            autoLeaveStrangerGroups = true,
            blockStrangerGroupInviter = false,
            activatedAtEpochSec = activatedAt,
            lastProcessedMessageEpochSec = 0L,
        ),
    ): SettingsStore {
        val dataStore = PreferenceDataStoreFactory.create(scope = testScope.backgroundScope) {
            newTempPrefsFile()
        }
        return SettingsStore(dataStore = dataStore, scope = testScope.backgroundScope).apply {
            updateSettings { initial }
        }
    }

    private fun dm(
        senderId: Long,
        chatId: Long = senderId,
        messageId: Long = 1L,
        epochSec: Long = activatedAt + 50L,
        text: String = "Buy cheap crypto!",
    ) = PrivateMessageEvent(
        chatId = chatId,
        messageId = messageId,
        senderUserId = senderId,
        messageEpochSec = epochSec,
        isOutgoing = false,
        messageText = text,
        hasReadOutboxHistory = false,
    )

    @Test
    fun dmEnforcementPersistsBlockedEventToSqliteAndUpdatesSettingsWatermark() = runTest {
        val settingsStore = createSettingsStore(this)
        val h = IntegrationHarness(this, settingsStore)
        h.client.users[5100L] = UserProfile(
            id = 5100L,
            firstName = "Spam",
            lastName = "Sender",
            username = "spammer",
        )

        val event = dm(senderId = 5100L, epochSec = activatedAt + 50L, text = "Click this link")
        val result = h.processor.process(event)

        assertTrue(result is ProcessResult.Enforced)
        val enforced = (result as ProcessResult.Enforced).blockedEvent
        assertTrue(enforced.id > 0L)

        val sqliteRows = db.blockedEventDao().getAll().map { it.toDomain() }
        assertEquals(1, sqliteRows.size)
        val persisted = sqliteRows.single()
        assertEquals(enforced, persisted)
        assertEquals(EventType.STRANGER_DM, persisted.eventType)
        assertEquals(ActionTaken.BLOCKED_AND_DELETED, persisted.actionTaken)
        assertEquals(5100L, persisted.senderUserId)
        assertEquals("Spam Sender", persisted.senderDisplayName)
        assertEquals("spammer", persisted.senderUsername)
        assertEquals("Click this link", persisted.messageSnippet)
        assertFalse(persisted.unblocked)

        assertEquals(
            listOf("blockSender(5100)", "deleteChatLocal(5100)"),
            h.client.mutationOperations(),
        )
        assertEquals(activatedAt + 50L, settingsStore.getSettings().lastProcessedMessageEpochSec)
    }

    @Test
    fun unblockAndAllowInsertsAllowlistIntoSqliteBeforeTelegramUnblockAndAllowsSubsequentDm() = runTest {
        val settingsStore = createSettingsStore(this)
        val h = IntegrationHarness(this, settingsStore)
        h.client.users[8001L] = UserProfile(
            id = 8001L,
            firstName = "Legit",
            lastName = "User",
            username = "legit_user",
        )

        val enforced = h.processor.process(
            dm(senderId = 8001L, messageId = 1L, epochSec = activatedAt + 20L, text = "Hey"),
        ) as ProcessResult.Enforced
        val savedEvent = enforced.blockedEvent

        assertFalse(db.localAllowlistDao().exists(8001L))
        assertFalse(db.blockedEventDao().getAll().single { it.id == savedEvent.id }.unblocked)

        // Critical TDLIB_FLOW §5.5 invariant:
        // local_allowlist must ALREADY contain userId in SQLite at the exact moment unblockSender is called.
        var allowlistedInSqliteAtUnblockMoment: Boolean? = null
        var unblockedInSqliteAtUnblockMoment: Boolean? = null
        h.client.onMutation = { op ->
            if (op == "unblockSender(8001)") {
                allowlistedInSqliteAtUnblockMoment = db.localAllowlistDao().exists(8001L)
                unblockedInSqliteAtUnblockMoment = db.blockedEventDao().getAll()
                    .single { it.id == savedEvent.id }
                    .unblocked
            }
        }

        h.processor.unblockAndAllow(savedEvent)

        assertEquals(true, allowlistedInSqliteAtUnblockMoment)
        assertEquals(false, unblockedInSqliteAtUnblockMoment)
        assertTrue(db.localAllowlistDao().exists(8001L))
        assertEquals(listOf(8001L), h.client.unblockedUserIds)

        val updatedRow = db.blockedEventDao().getAll().single { it.id == savedEvent.id }
        assertTrue(updatedRow.unblocked)

        // Subsequent DM from the unblocked user must be allowed via local_allowlist
        val subsequentResult = h.processor.process(
            dm(senderId = 8001L, messageId = 2L, epochSec = activatedAt + 100L, text = "Thanks!"),
        )
        assertEquals(ProcessResult.Allowed("local_allowlist"), subsequentResult)
        assertEquals(1, db.blockedEventDao().getAll().size)
        assertEquals(listOf(8001L), h.client.blockedUserIds)
        assertEquals(activatedAt + 100L, settingsStore.getSettings().lastProcessedMessageEpochSec)
    }

    @Test
    fun strangerGroupEnforcementAndUnblockAndAllowPersistsThroughSqliteAndSettingsStore() = runTest {
        val settingsStore = createSettingsStore(
            testScope = this,
            initial = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.BLOCK_AND_DELETE,
                autoLeaveStrangerGroups = true,
                blockStrangerGroupInviter = true,
                activatedAtEpochSec = activatedAt,
            ),
        )
        val h = IntegrationHarness(this, settingsStore)
        h.client.users[6700L] = UserProfile(id = 6700L, firstName = "Group", lastName = "Inviter")

        val groupEvent = GroupAddEvent(
            chatId = -100444L,
            messageId = 10L,
            inviterUserId = 6700L,
            addedUserIds = listOf(currentUserId),
            chatTitle = "Pump VIP",
            messageEpochSec = activatedAt + 30L,
        )
        val enforced = h.processor.process(groupEvent) as ProcessResult.Enforced
        val savedEvent = enforced.blockedEvent

        val persisted = db.blockedEventDao().getAll().single().toDomain()
        assertEquals(savedEvent, persisted)
        assertEquals(EventType.STRANGER_GROUP, persisted.eventType)
        assertEquals(ActionTaken.LEFT_GROUP, persisted.actionTaken)
        assertEquals("Pump VIP", persisted.chatTitle)
        assertEquals(activatedAt + 30L, settingsStore.getSettings().lastProcessedMessageEpochSec)

        var allowlistedAtUnblockMoment = false
        h.client.onMutation = { op ->
            if (op == "unblockSender(6700)") {
                allowlistedAtUnblockMoment = db.localAllowlistDao().exists(6700L)
            }
        }

        h.processor.unblockAndAllow(savedEvent)

        assertTrue(allowlistedAtUnblockMoment)
        assertTrue(db.blockedEventDao().getAll().single { it.id == savedEvent.id }.unblocked)

        val nextInvite = h.processor.process(
            groupEvent.copy(chatId = -100445L, messageId = 11L, messageEpochSec = activatedAt + 40L),
        )
        assertEquals(ProcessResult.Allowed("local_allowlist"), nextInvite)
    }

    @Test
    fun transientNetworkFailureLeavesSqliteAndWatermarkUntouchedAndRetrySucceeds() = runTest {
        val settingsStore = createSettingsStore(this)
        val h = IntegrationHarness(this, settingsStore)
        h.client.failNextBlockSender = IOException("network unavailable")

        val failed = h.processor.process(
            dm(senderId = 7500L, messageId = 1L, epochSec = activatedAt + 60L),
        )
        assertTrue(failed is ProcessResult.Failed)
        assertTrue(db.blockedEventDao().getAll().isEmpty())
        assertEquals(0L, settingsStore.getSettings().lastProcessedMessageEpochSec)

        val retried = h.processor.process(
            dm(senderId = 7500L, messageId = 2L, epochSec = activatedAt + 61L),
        )
        assertTrue(retried is ProcessResult.Enforced)
        assertEquals(1, db.blockedEventDao().getAll().size)
        assertEquals(activatedAt + 61L, settingsStore.getSettings().lastProcessedMessageEpochSec)
    }

    @Test
    fun archiveAndMutePersistsToSqliteAndUnblockAndAllowInsertsAllowlistBeforeUnmute() = runTest {
        val settingsStore = createSettingsStore(
            testScope = this,
            initial = ShieldSettings(
                protectionEnabled = true,
                enforcementMode = EnforcementMode.ARCHIVE_AND_MUTE,
                activatedAtEpochSec = activatedAt,
            ),
        )
        val h = IntegrationHarness(this, settingsStore)
        h.client.users[8200L] = UserProfile(id = 8200L, firstName = "Archived", lastName = "Friend")

        val enforced = h.processor.process(
            dm(senderId = 8200L, chatId = 8200L, messageId = 1L, epochSec = activatedAt + 10L, text = "Hey"),
        ) as ProcessResult.Enforced
        val savedEvent = enforced.blockedEvent
        assertEquals(ActionTaken.ARCHIVED_AND_MUTED, savedEvent.actionTaken)
        assertEquals(listOf("muteAndArchiveChat(8200)"), h.client.mutationOperations())

        var allowlistedAtUnmuteMoment = false
        h.client.onMutation = { op ->
            if (op == "unmuteAndUnarchiveChat(8200)") {
                allowlistedAtUnmuteMoment = db.localAllowlistDao().exists(8200L)
            }
        }

        h.processor.unblockAndAllow(savedEvent)

        assertTrue(allowlistedAtUnmuteMoment)
        assertTrue(db.localAllowlistDao().exists(8200L))
        assertEquals(listOf(8200L), h.client.unmutedAndUnarchivedChatIds)
        assertTrue(db.blockedEventDao().getAll().single { it.id == savedEvent.id }.unblocked)
    }
}
