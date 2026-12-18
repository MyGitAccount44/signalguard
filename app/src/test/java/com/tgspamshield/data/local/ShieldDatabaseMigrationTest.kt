package com.tgspamshield.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.tgspamshield.data.repository.InMemorySmsRuleRepository
import com.tgspamshield.data.repository.RoomSmsRuleRepository
import com.tgspamshield.domain.sms.SmsAction
import com.tgspamshield.domain.sms.SmsBlockedSender
import com.tgspamshield.domain.sms.SmsFilterRule
import com.tgspamshield.domain.sms.SmsMatchType
import com.tgspamshield.domain.sms.SmsRuleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShieldDatabaseMigrationTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private var openDb: ShieldDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "shield_migration_test_${System.nanoTime()}.db"
    }

    @After
    fun tearDown() {
        openDb?.close()
        openDb = null
        deleteDatabaseFiles(dbName)
    }

    private fun deleteDatabaseFiles(name: String) {
        val dbFile = context.getDatabasePath(name)
        dbFile.delete()
        java.io.File("${dbFile.path}-wal").delete()
        java.io.File("${dbFile.path}-shm").delete()
        java.io.File("${dbFile.path}-journal").delete()
    }

    @Test
    fun migrateV1ToV2PreservesExistingDataValidatesSchemaAndSupportsSmsTables() = runTest {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `blocked_events` (" +
                                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                                "`eventType` TEXT NOT NULL, " +
                                "`chatId` INTEGER NOT NULL, " +
                                "`senderUserId` INTEGER NOT NULL, " +
                                "`senderDisplayName` TEXT NOT NULL, " +
                                "`senderUsername` TEXT, " +
                                "`chatTitle` TEXT, " +
                                "`messageSnippet` TEXT NOT NULL, " +
                                "`actionTaken` TEXT NOT NULL, " +
                                "`reason` TEXT NOT NULL, " +
                                "`unblocked` INTEGER NOT NULL, " +
                                "`createdAtEpochMs` INTEGER NOT NULL)"
                        )
                        db.execSQL(
                            "CREATE INDEX IF NOT EXISTS `index_blocked_events_createdAtEpochMs` " +
                                "ON `blocked_events` (`createdAtEpochMs`)"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `local_allowlist` (" +
                                "`userId` INTEGER NOT NULL, " +
                                "`displayName` TEXT NOT NULL, " +
                                "`username` TEXT, " +
                                "`addedAtEpochMs` INTEGER NOT NULL, " +
                                "PRIMARY KEY(`userId`))"
                        )
                        db.execSQL(
                            "INSERT INTO `blocked_events` (`id`, `eventType`, `chatId`, `senderUserId`, " +
                                "`senderDisplayName`, `senderUsername`, `chatTitle`, `messageSnippet`, " +
                                "`actionTaken`, `reason`, `unblocked`, `createdAtEpochMs`) " +
                                "VALUES (1, 'STRANGER_DM', 9001, 9001, 'Spam User', 'spam_u', NULL, " +
                                "'Cash offer today!', 'BLOCKED_AND_DELETED', 'stranger_dm', 0, 1700000000000)"
                        )
                        db.execSQL(
                            "INSERT INTO `local_allowlist` (`userId`, `displayName`, `username`, `addedAtEpochMs`) " +
                                "VALUES (4242, 'Trusted Friend', 'trusted_friend', 1700000000123)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()

        val v1Helper = FrameworkSQLiteOpenHelperFactory().create(config)
        v1Helper.writableDatabase.use { v1SqlDb ->
            assertEquals(1, v1SqlDb.version)
        }
        v1Helper.close()

        val migratedDb = Room.databaseBuilder(context, ShieldDatabase::class.java, dbName)
            .addMigrations(ShieldDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        openDb = migratedDb

        // Opening writableDatabase triggers RoomOpenHelper.onUpgrade + onValidateSchema across all 4 entities.
        assertEquals(2, migratedDb.openHelper.writableDatabase.version)

        val survivedEvents = migratedDb.blockedEventDao().getAll()
        assertEquals(1, survivedEvents.size)
        val event = survivedEvents.single()
        assertEquals(1L, event.id)
        assertEquals("STRANGER_DM", event.eventType)
        assertEquals(9001L, event.chatId)
        assertEquals(9001L, event.senderUserId)
        assertEquals("Spam User", event.senderDisplayName)
        assertEquals("spam_u", event.senderUsername)
        assertNull(event.chatTitle)
        assertEquals("Cash offer today!", event.messageSnippet)
        assertEquals("BLOCKED_AND_DELETED", event.actionTaken)
        assertEquals("stranger_dm", event.reason)
        assertFalse(event.unblocked)
        assertEquals(1_700_000_000_000L, event.createdAtEpochMs)

        assertTrue(migratedDb.localAllowlistDao().exists(4242L))
        val survivedAllowlist = migratedDb.localAllowlistDao().observeAll().first()
        assertEquals(1, survivedAllowlist.size)
        assertEquals(
            LocalAllowlistEntity(
                userId = 4242L,
                displayName = "Trusted Friend",
                username = "trusted_friend",
                addedAtEpochMs = 1_700_000_000_123L,
            ),
            survivedAllowlist.single(),
        )

        // Verify DAO CRUD on newly migrated sms_filter_rules and sms_blocked_senders tables.
        val smsDao = migratedDb.smsRuleDao()
        val insertedId = smsDao.upsertRule(
            SmsFilterRuleEntity(
                pattern = "cash offer",
                matchType = SmsMatchType.CONTAINS.name,
                action = SmsAction.DELETE.name,
                enabled = true,
                createdAtEpochMs = 1_700_000_100_000L,
            ),
        )
        assertTrue(insertedId > 0L)
        assertEquals(1, smsDao.getRules().size)
        assertEquals("cash offer", smsDao.observeRules().first().single().pattern)

        smsDao.setRuleEnabled(insertedId, false)
        assertFalse(smsDao.getRules().single().enabled)

        smsDao.upsertRule(
            SmsFilterRuleEntity(
                id = insertedId,
                pattern = "123 oak st",
                matchType = SmsMatchType.REGEX.name,
                action = SmsAction.MUTE.name,
                enabled = true,
                createdAtEpochMs = 1_700_000_200_000L,
            ),
        )
        val updatedRule = smsDao.getRules().single()
        assertEquals("123 oak st", updatedRule.pattern)
        assertEquals(SmsMatchType.REGEX.name, updatedRule.matchType)
        assertEquals(SmsAction.MUTE.name, updatedRule.action)

        smsDao.deleteRule(insertedId)
        assertTrue(smsDao.getRules().isEmpty())

        assertFalse(smsDao.isSenderBlocked("5550100"))
        smsDao.blockSender(
            SmsBlockedSenderEntity(
                normalizedAddress = "5550100",
                displayAddress = "+15550100",
                reason = "Rule: cash offer",
                blockedAtEpochMs = 1_700_000_300_000L,
            ),
        )
        assertTrue(smsDao.isSenderBlocked("5550100"))
        assertEquals(1, smsDao.observeBlockedSenders().first().size)

        smsDao.unblockSender("5550100")
        assertFalse(smsDao.isSenderBlocked("5550100"))
        assertTrue(smsDao.observeBlockedSenders().first().isEmpty())
    }

    @Test
    fun roomSmsRuleRepositoryRoundTrip() = runTest {
        val db = ShieldDatabase.createInMemory(context)
        openDb = db
        verifyRepositoryContract(RoomSmsRuleRepository(db.smsRuleDao()))
    }

    @Test
    fun inMemorySmsRuleRepositoryRoundTripAndInitialNormalization() = runTest {
        val repo = InMemorySmsRuleRepository(
            initialRules = listOf(
                SmsFilterRule(
                    id = 0L,
                    pattern = "initial rule",
                    matchType = SmsMatchType.CONTAINS,
                    action = SmsAction.MUTE,
                    enabled = true,
                    createdAtEpochMs = 1_700_000_000_000L,
                ),
            ),
            initialBlocked = listOf(
                SmsBlockedSender(
                    normalizedAddress = "5550199",
                    displayAddress = "+15550199",
                    reason = "Seeded",
                    blockedAtEpochMs = 1_700_000_000_500L,
                ),
            ),
        )
        val initialRules = repo.getRules()
        assertEquals(1, initialRules.size)
        val initialId = initialRules.single().id
        assertTrue(initialId > 0L)
        assertTrue(repo.isSenderBlocked("5550199"))

        repo.delete(initialId)
        repo.unblockSender("5550199")

        verifyRepositoryContract(repo)

        // Upserting an explicit high ID advances the ID generator so subsequent id=0L inserts don't collide.
        val explicitId = repo.upsert(
            SmsFilterRule(
                id = 50L,
                pattern = "123 oak st",
                matchType = SmsMatchType.CONTAINS,
                action = SmsAction.DELETE,
                createdAtEpochMs = 1_700_000_010_000L,
            ),
        )
        assertEquals(50L, explicitId)
        val autoAfterExplicit = repo.upsert(
            SmsFilterRule(
                id = 0L,
                pattern = "cash offer",
                matchType = SmsMatchType.CONTAINS,
                action = SmsAction.DELETE_AND_MUTE,
                createdAtEpochMs = 1_700_000_020_000L,
            ),
        )
        assertTrue(autoAfterExplicit > 50L)
    }

    private suspend fun verifyRepositoryContract(repo: SmsRuleRepository) {
        assertTrue(repo.getRules().isEmpty())
        assertTrue(repo.observeRules().first().isEmpty())

        val rule1Id = repo.upsert(
            SmsFilterRule(
                id = 0L,
                pattern = "cash offer",
                matchType = SmsMatchType.CONTAINS,
                action = SmsAction.DELETE,
                enabled = true,
                createdAtEpochMs = 1_700_000_100_000L,
            ),
        )
        val rule2Id = repo.upsert(
            SmsFilterRule(
                id = -5L,
                pattern = ".*123 oak st.*",
                matchType = SmsMatchType.REGEX,
                action = SmsAction.DELETE_AND_MUTE,
                enabled = true,
                createdAtEpochMs = 1_700_000_200_000L,
            ),
        )
        assertTrue(rule1Id > 0L)
        assertTrue(rule2Id > rule1Id)

        val rules = repo.getRules()
        assertEquals(listOf(rule1Id, rule2Id), rules.map { it.id })
        assertEquals(rules, repo.observeRules().first())

        repo.setEnabled(rule1Id, false)
        assertFalse(repo.getRules().first { it.id == rule1Id }.enabled)
        assertTrue(repo.observeRules().first().first { it.id == rule1Id }.enabled.not())

        repo.upsert(
            SmsFilterRule(
                id = rule1Id,
                pattern = "quick cash offer",
                matchType = SmsMatchType.CONTAINS,
                action = SmsAction.MUTE,
                enabled = true,
                createdAtEpochMs = 1_700_000_150_000L,
            ),
        )
        val updated = repo.getRules().first { it.id == rule1Id }
        assertEquals("quick cash offer", updated.pattern)
        assertEquals(SmsAction.MUTE, updated.action)
        assertTrue(updated.enabled)

        repo.delete(rule1Id)
        assertEquals(listOf(rule2Id), repo.getRules().map { it.id })
        repo.delete(rule2Id)
        assertTrue(repo.getRules().isEmpty())

        assertFalse(repo.isSenderBlocked("5550100"))
        val sender1 = SmsBlockedSender(
            normalizedAddress = "5550100",
            displayAddress = "+15550100",
            reason = "Rule: cash offer",
            blockedAtEpochMs = 1_700_000_300_000L,
        )
        val sender2 = SmsBlockedSender(
            normalizedAddress = "5550101",
            displayAddress = "+15550101",
            reason = "Rule: 123 oak st",
            blockedAtEpochMs = 1_700_000_400_000L,
        )
        repo.blockSender(sender1)
        repo.blockSender(sender2)

        assertTrue(repo.isSenderBlocked("5550100"))
        assertTrue(repo.isSenderBlocked("5550101"))
        val blockedList = repo.observeBlockedSenders().first()
        assertEquals(listOf(sender2, sender1), blockedList)

        repo.unblockSender("5550100")
        assertFalse(repo.isSenderBlocked("5550100"))
        assertTrue(repo.isSenderBlocked("5550101"))
        assertEquals(listOf(sender2), repo.observeBlockedSenders().first())

        repo.unblockSender("5550101")
        assertTrue(repo.observeBlockedSenders().first().isEmpty())
    }
}
