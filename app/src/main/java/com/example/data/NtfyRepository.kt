package com.example.data

import android.content.Context
import android.net.Uri
import com.example.data.local.NtfyChannelEntity
import com.example.data.local.NtfyDao
import com.example.data.local.NtfyMessageEntity
import com.example.data.network.ConnectionTestResult
import com.example.data.network.NtfyApiClient
import com.example.data.network.NtfyWireEvent
import com.example.data.settings.AppIconStyle
import com.example.data.settings.ServerAuthType
import com.example.data.settings.ServerSettings
import com.example.data.settings.SettingsStore
import com.example.service.NotificationHelper
import com.example.service.NtfyServiceController
import com.example.share.AppIconManager
import com.example.share.ShareShortcutManager
import kotlinx.coroutines.flow.Flow

class NtfyRepository(
    private val context: Context,
    private val dao: NtfyDao,
    private val settingsStore: SettingsStore,
    val apiClient: NtfyApiClient,
    private val shortcutManager: ShareShortcutManager
) {
    val settingsFlow: Flow<ServerSettings> = settingsStore.settingsFlow

    fun observeChannels(): Flow<List<NtfyChannelEntity>> = dao.observeChannels()

    fun observeEnabledChannels(): Flow<List<NtfyChannelEntity>> = dao.observeEnabledChannels()

    fun observeMessagesForTopic(topic: String): Flow<List<NtfyMessageEntity>> =
        dao.observeMessagesForTopic(topic)

    suspend fun getSettings(): ServerSettings = settingsStore.getSettings()

    suspend fun getEnabledChannels(): List<NtfyChannelEntity> = dao.getEnabledChannels()

    suspend fun getChannelById(id: Long): NtfyChannelEntity? = dao.getChannelById(id)

    suspend fun getChannelByTopic(topic: String): NtfyChannelEntity? = dao.getChannelByTopic(topic)

    suspend fun addChannel(
        rawTopic: String,
        rawDisplayName: String,
        enabled: Boolean = true,
        colorIndex: Int? = null
    ): Result<NtfyChannelEntity> {
        val topic = rawTopic.trim().trim('/')
        if (topic.isEmpty() || !TOPIC_REGEX.matches(topic)) {
            return Result.failure(
                IllegalArgumentException("Use letters, numbers, dashes, or underscores for the topic.")
            )
        }
        val existing = dao.getChannelByTopic(topic)
        if (existing != null) {
            return Result.failure(IllegalArgumentException("Channel \"$topic\" already exists."))
        }
        val displayName = rawDisplayName.trim().ifEmpty { topic }
        val resolvedColorIndex = (colorIndex ?: (topic.hashCode() and 0x7FFFFFFF))
            .mod(ShareShortcutManager.CHANNEL_PALETTE.size)
        val entity = NtfyChannelEntity(
            topic = topic,
            displayName = displayName,
            enabled = enabled,
            colorIndex = resolvedColorIndex
        )
        val insertedId = dao.insertChannel(entity)
        val created = entity.copy(id = insertedId)
        syncShareShortcuts()
        NtfyServiceController.syncBackgroundDelivery(context, this)
        // Best-effort backfill of any cached messages already on the ntfy server
        runCatching { syncChannelHistory(created.topic) }
        return Result.success(created)
    }

    suspend fun setChannelEnabled(channelId: Long, enabled: Boolean) {
        dao.setChannelEnabled(channelId, enabled)
        syncShareShortcuts()
        NtfyServiceController.syncBackgroundDelivery(context, this)
    }

    suspend fun renameChannel(channelId: Long, displayName: String) {
        val cleaned = displayName.trim()
        if (cleaned.isEmpty()) return
        dao.updateChannelDisplayName(channelId, cleaned)
        syncShareShortcuts()
    }

    suspend fun updateChannelSettings(channelId: Long, displayName: String, colorIndex: Int) {
        val existing = dao.getChannelById(channelId) ?: return
        val cleanedName = displayName.trim().ifEmpty { existing.topic }
        val safeColor = colorIndex.mod(ShareShortcutManager.CHANNEL_PALETTE.size)
        dao.updateChannelSettings(channelId, cleanedName, safeColor)
        syncShareShortcuts()
    }

    suspend fun deleteChannel(channel: NtfyChannelEntity) {
        dao.deleteMessagesForTopic(channel.topic)
        dao.deleteChannelById(channel.id)
        syncShareShortcuts()
        NtfyServiceController.syncBackgroundDelivery(context, this)
    }

    suspend fun markChannelRead(topic: String) {
        dao.markChannelRead(topic)
    }

    suspend fun clearMessagesForTopic(topic: String) {
        dao.deleteMessagesForTopic(topic)
        dao.markChannelRead(topic)
    }

    suspend fun syncShareShortcuts() {
        val enabled = dao.getEnabledChannels()
        shortcutManager.syncShortcuts(enabled)
    }

    suspend fun saveServerConfig(
        baseUrl: String,
        authType: ServerAuthType,
        accessToken: String,
        username: String,
        password: String
    ) {
        settingsStore.saveServerConfig(baseUrl, authType, accessToken, username, password)
        NtfyServiceController.syncBackgroundDelivery(context, this)
    }

    suspend fun setBackgroundDeliveryEnabled(enabled: Boolean) {
        settingsStore.setBackgroundDeliveryEnabled(enabled)
        NtfyServiceController.syncBackgroundDelivery(context, this)
    }

    suspend fun setConfirmBeforeDirectShare(enabled: Boolean) {
        settingsStore.setConfirmBeforeDirectShare(enabled)
    }

    suspend fun setShowPriorityInShareSheet(enabled: Boolean) {
        settingsStore.setShowPriorityInShareSheet(enabled)
    }

    suspend fun setAppIconStyle(style: AppIconStyle) {
        settingsStore.setAppIconStyle(style)
        AppIconManager.applyIconStyle(context, style)
    }

    suspend fun testConnection(settings: ServerSettings): ConnectionTestResult {
        return apiClient.testConnection(settings)
    }

    suspend fun publishText(
        topic: String,
        message: String,
        title: String? = null,
        priority: Int = 3,
        clickUrl: String? = null
    ): Result<NtfyMessageEntity> {
        val settings = settingsStore.getSettings()
        val detectedUrl = clickUrl ?: NtfyApiClient.extractFirstUrl(message)
        return apiClient.publishText(
            settings = settings,
            topic = topic,
            message = message,
            title = title,
            priority = priority,
            clickUrl = detectedUrl
        ).map { wire ->
            val entity = wire.toEntity(fallbackTopic = topic, isOutgoing = true)
            dao.insertMessageIgnore(entity)
            dao.updateChannelLastMessage(
                topic = topic,
                preview = entity.previewText(),
                timestamp = entity.timestamp,
                unreadDelta = 0
            )
            settingsStore.updateLastPollTimestamp(entity.timestamp)
            entity
        }
    }

    suspend fun publishFile(
        topic: String,
        uri: Uri,
        title: String? = null,
        caption: String? = null,
        priority: Int = 3
    ): Result<NtfyMessageEntity> {
        val settings = settingsStore.getSettings()
        return apiClient.publishFile(
            context = context,
            settings = settings,
            topic = topic,
            uri = uri,
            title = title,
            caption = caption,
            priority = priority
        ).map { wire ->
            val entity = wire.toEntity(fallbackTopic = topic, isOutgoing = true)
            dao.insertMessageIgnore(entity)
            dao.updateChannelLastMessage(
                topic = topic,
                preview = entity.previewText(),
                timestamp = entity.timestamp,
                unreadDelta = 0
            )
            settingsStore.updateLastPollTimestamp(entity.timestamp)
            entity
        }
    }

    suspend fun syncChannelHistory(topic: String): Result<Int> {
        val settings = settingsStore.getSettings()
        return apiClient.pollMessages(
            settings = settings,
            topics = listOf(topic),
            sinceOverride = "all"
        ).map { events ->
            var newCount = 0
            for (event in events) {
                if (ingestIncomingEvent(event, notifyUser = false, incrementUnread = false)) {
                    newCount++
                }
            }
            newCount
        }
    }

    suspend fun ingestIncomingEvent(
        event: NtfyWireEvent,
        notifyUser: Boolean,
        incrementUnread: Boolean = true
    ): Boolean {
        val topic = event.topic?.takeIf { it.isNotBlank() } ?: return false
        val entity = event.toEntity(fallbackTopic = topic, isOutgoing = false)
        val insertedRow = dao.insertMessageIgnore(entity)
        if (entity.timestamp > 0L) {
            settingsStore.updateLastPollTimestamp(entity.timestamp)
        }
        if (insertedRow == -1L) {
            // Already stored (deduplicated)
            return false
        }

        val channel = dao.getChannelByTopic(topic)
        dao.updateChannelLastMessage(
            topic = topic,
            preview = entity.previewText(),
            timestamp = entity.timestamp,
            unreadDelta = if (incrementUnread) 1 else 0
        )

        if (notifyUser) {
            val label = channel?.displayName?.ifBlank { topic } ?: topic
            NotificationHelper.showMessageNotification(
                context = context,
                channelDisplayName = label,
                message = entity
            )
        }
        return true
    }

    suspend fun pollMissedMessages(notifyUser: Boolean): Result<Int> {
        val settings = settingsStore.getSettings()
        val enabledTopics = dao.getEnabledChannels().map { it.topic }
        if (enabledTopics.isEmpty()) return Result.success(0)

        val since = settings.lastPollTimestamp.takeIf { it > 0L }
            ?: (dao.getLatestTimestamp() ?: ((System.currentTimeMillis() / 1000L) - 3600L))

        return apiClient.pollMessages(settings, enabledTopics, since).map { events ->
            var newCount = 0
            for (event in events) {
                if (ingestIncomingEvent(event, notifyUser = notifyUser)) {
                    newCount++
                }
            }
            newCount
        }
    }

    private fun NtfyWireEvent.toEntity(fallbackTopic: String, isOutgoing: Boolean): NtfyMessageEntity {
        val safeTimestamp = time ?: (System.currentTimeMillis() / 1000L)
        val safeId = id?.takeIf { it.isNotBlank() } ?: "${fallbackTopic}_${safeTimestamp}_${message.hashCode()}"
        return NtfyMessageEntity(
            id = safeId,
            topic = topic?.takeIf { it.isNotBlank() } ?: fallbackTopic,
            title = title?.takeIf { it.isNotBlank() },
            message = message.orEmpty(),
            timestamp = safeTimestamp,
            priority = (priority ?: 3).coerceIn(1, 5),
            tags = tags?.joinToString(",") ?: "",
            clickUrl = click?.takeIf { it.isNotBlank() },
            attachmentName = attachment?.name,
            attachmentUrl = attachment?.url,
            attachmentType = attachment?.type,
            attachmentSize = attachment?.size,
            isOutgoing = isOutgoing
        )
    }

    private fun NtfyMessageEntity.previewText(): String {
        return when {
            message.isNotBlank() -> message.lines().first().take(120)
            !title.isNullOrBlank() -> title.take(120)
            !attachmentName.isNullOrBlank() -> "File: $attachmentName"
            else -> "Notification"
        }
    }

    companion object {
        private val TOPIC_REGEX = Regex("""^[A-Za-z0-9_\-]{1,64}$""")
    }
}
