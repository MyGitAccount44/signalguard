package com.tgspamshield.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [BlockedEventEntity::class, LocalAllowlistEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class ShieldDatabase : RoomDatabase() {
    abstract fun blockedEventDao(): BlockedEventDao
    abstract fun localAllowlistDao(): LocalAllowlistDao

    companion object {
        const val DATABASE_NAME = "shield_database.db"

        fun create(context: Context, dbName: String = DATABASE_NAME): ShieldDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                ShieldDatabase::class.java,
                dbName,
            ).build()
        }

        fun createInMemory(context: Context): ShieldDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                ShieldDatabase::class.java,
            ).allowMainThreadQueries().build()
        }
    }
}
