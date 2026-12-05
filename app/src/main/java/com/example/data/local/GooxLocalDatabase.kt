package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [QueuedTelemetryEntity::class, QueuedAuditEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class GooxLocalDatabase : RoomDatabase() {
    abstract fun queueDao(): QueueDao

    companion object {
        private const val DATABASE_NAME = "goox_encrypted_queue.db"

        fun create(context: Context): GooxLocalDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                GooxLocalDatabase::class.java,
                DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
