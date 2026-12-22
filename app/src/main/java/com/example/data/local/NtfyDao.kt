package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NtfyDao {
    @Query("SELECT * FROM ntfy_channels ORDER BY enabled DESC, lastMessageTime DESC, createdAt DESC")
    fun observeChannels(): Flow<List<NtfyChannelEntity>>

    @Query("SELECT * FROM ntfy_channels WHERE enabled = 1 ORDER BY lastMessageTime DESC, createdAt DESC")
    fun observeEnabledChannels(): Flow<List<NtfyChannelEntity>>

    @Query("SELECT * FROM ntfy_channels WHERE enabled = 1 ORDER BY lastMessageTime DESC, createdAt DESC")
    suspend fun getEnabledChannels(): List<NtfyChannelEntity>

    @Query("SELECT * FROM ntfy_channels WHERE id = :id LIMIT 1")
    suspend fun getChannelById(id: Long): NtfyChannelEntity?

    @Query("SELECT * FROM ntfy_channels WHERE topic = :topic LIMIT 1")
    suspend fun getChannelByTopic(topic: String): NtfyChannelEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertChannel(channel: NtfyChannelEntity): Long

    @Query("UPDATE ntfy_channels SET enabled = :enabled WHERE id = :id")
    suspend fun setChannelEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE ntfy_channels SET displayName = :displayName WHERE id = :id")
    suspend fun updateChannelDisplayName(id: Long, displayName: String)

    @Query("UPDATE ntfy_channels SET displayName = :displayName, colorIndex = :colorIndex WHERE id = :id")
    suspend fun updateChannelSettings(id: Long, displayName: String, colorIndex: Int)

    @Query("DELETE FROM ntfy_channels WHERE id = :id")
    suspend fun deleteChannelById(id: Long)

    @Query("UPDATE ntfy_channels SET unreadCount = 0 WHERE topic = :topic")
    suspend fun markChannelRead(topic: String)

    @Query(
        """
        UPDATE ntfy_channels
        SET lastMessageText = :preview,
            lastMessageTime = CASE WHEN :timestamp > lastMessageTime THEN :timestamp ELSE lastMessageTime END,
            unreadCount = unreadCount + :unreadDelta
        WHERE topic = :topic
        """
    )
    suspend fun updateChannelLastMessage(
        topic: String,
        preview: String,
        timestamp: Long,
        unreadDelta: Int
    )

    @Query("SELECT * FROM ntfy_messages WHERE topic = :topic ORDER BY timestamp DESC")
    fun observeMessagesForTopic(topic: String): Flow<List<NtfyMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessageIgnore(message: NtfyMessageEntity): Long

    @Query("DELETE FROM ntfy_messages WHERE topic = :topic")
    suspend fun deleteMessagesForTopic(topic: String)

    @Query("SELECT MAX(timestamp) FROM ntfy_messages")
    suspend fun getLatestTimestamp(): Long?
}
