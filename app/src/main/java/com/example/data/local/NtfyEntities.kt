package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ntfy_channels",
    indices = [Index(value = ["topic"], unique = true)]
)
data class NtfyChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val topic: String,
    val displayName: String,
    val enabled: Boolean = true,
    val colorIndex: Int = 0,
    val lastMessageText: String? = null,
    val lastMessageTime: Long = 0L,
    val unreadCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ntfy_messages",
    indices = [Index(value = ["topic"]), Index(value = ["timestamp"])]
)
data class NtfyMessageEntity(
    @PrimaryKey val id: String,
    val topic: String,
    val title: String? = null,
    val message: String,
    val timestamp: Long,
    val priority: Int = 3,
    val tags: String = "",
    val clickUrl: String? = null,
    val attachmentName: String? = null,
    val attachmentUrl: String? = null,
    val attachmentType: String? = null,
    val attachmentSize: Long? = null,
    val isOutgoing: Boolean = false
)
