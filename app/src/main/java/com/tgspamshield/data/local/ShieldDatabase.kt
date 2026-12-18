package com.tgspamshield.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BlockedEventEntity::class,
        LocalAllowlistEntity::class,
        SmsFilterRuleEntity::class,
        SmsBlockedSenderEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class ShieldDatabase : RoomDatabase() {
    abstract fun blockedEventDao(): BlockedEventDao
    abstract fun localAllowlistDao(): LocalAllowlistDao
    abstract fun smsRuleDao(): SmsRuleDao

    companion object {
        const val DATABASE_NAME = "shield_database.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sms_filter_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `pattern` TEXT NOT NULL, `matchType` TEXT NOT NULL, `action` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sms_blocked_senders` (`normalizedAddress` TEXT PRIMARY KEY NOT NULL, `displayAddress` TEXT NOT NULL, `reason` TEXT NOT NULL, `blockedAtEpochMs` INTEGER NOT NULL)"
                )
            }
        }

        fun create(context: Context, dbName: String = DATABASE_NAME): ShieldDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                ShieldDatabase::class.java,
                dbName,
            ).addMigrations(MIGRATION_1_2).build()
        }

        fun createInMemory(context: Context): ShieldDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                ShieldDatabase::class.java,
            ).allowMainThreadQueries().build()
        }
    }
}
