package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [NtfyChannelEntity::class, NtfyMessageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class NtfyDatabase : RoomDatabase() {
    abstract fun ntfyDao(): NtfyDao

    companion object {
        @Volatile
        private var instance: NtfyDatabase? = null

        fun getInstance(context: Context): NtfyDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NtfyDatabase::class.java,
                    "ntfy_relay.db"
                ).build().also { instance = it }
            }
        }
    }
}
