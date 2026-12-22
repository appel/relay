package com.example.ui.screens

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.NtfyChannelEntity
import com.example.service.StreamConnectionState
import com.example.share.ShareShortcutManager
import com.example.ui.components.ChannelColorPicker
import com.example.ui.components.ChannelSettingsDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelsScreen(
    channels: List<NtfyChannelEntity>,
    serverUrl: String,
    connectionState: StreamConnectionState,
    isPolling: Boolean,
    needsNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onOpenChannel: (String) -> Unit,
    onToggleChannel: (NtfyChannelEntity, Boolean) -> Unit,
    onAddChannel: (String, String, Boolean, Int, (Result<NtfyChannelEntity>) -> Unit) -> Unit,
    onUpdateChannelSettings: (Long, String, Int) -> Unit,
    onDeleteChannel: (NtfyChannelEntity) -> Unit,
    onPollNow: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var showAddDialog by remember { mutableStateOf(false) }
    var channelToEdit by remember { mutableStateOf<NtfyChannelEntity?>(null) }
    var channelToDelete by remember { mutableStateOf<NtfyChannelEntity?>(null) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.top_bar_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("top_bar_app_title")
                    )
                },
                actions = {
                    ConnectionStatusPill(
                        connectionState = connectionState,
                        onClick = onOpenSettings
                    )
                    IconButton(
                        onClick = onPollNow,
                        enabled = !isPolling,
                        modifier = Modifier.testTag("channels_sync_button")
                    ) {
                        if (isPolling) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Sync messages"
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.channels_add_action)) },
                modifier = Modifier.testTag("add_channel_fab")
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (needsNotificationPermission) {
                    item(key = "notif_permission_banner") {
                        NotificationPermissionBanner(
                            onGrantClick = onRequestNotificationPermission
                        )
                    }
                }

                // Subtle instance bar
                item(key = "server_summary_pill") {
                    ServerSummaryRow(
                        serverUrl = serverUrl,
                        enabledCount = channels.count { it.enabled },
                        onClick = onOpenSettings
                    )
                }

                if (channels.isEmpty()) {
                    item(key = "empty_channels") {
                        EmptyChannelsState(
                            onAddClick = { showAddDialog = true }
                        )
                    }
                } else {
                    items(
                        items = channels,
                        key = { it.id }
                    ) { channel ->
                        ChannelCard(
                            channel = channel,
                            onClick = { onOpenChannel(channel.topic) },
                            onToggleEnabled = { enabled -> onToggleChannel(channel, enabled) },
                            onSettingsClick = { channelToEdit = channel },
                            onDeleteClick = { channelToDelete = channel }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddChannelDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { topic, displayName, enabled, colorIndex, onError ->
                onAddChannel(topic, displayName, enabled, colorIndex) { result ->
                    result.onSuccess {
                        showAddDialog = false
                    }.onFailure { err ->
                        onError(err.localizedMessage ?: "Invalid topic")
                    }
                }
            }
        )
    }

    channelToEdit?.let { target ->
        ChannelSettingsDialog(
            channel = target,
            onDismiss = { channelToEdit = null },
            onSave = { displayName, colorIndex ->
                onUpdateChannelSettings(target.id, displayName, colorIndex)
                channelToEdit = null
            }
        )
    }

    channelToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { channelToDelete = null },
            title = { Text(stringResource(R.string.channels_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.channels_delete_confirm_body, target.displayName))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteChannel(target)
                        channelToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_channel_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { channelToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ConnectionStatusPill(
    connectionState: StreamConnectionState,
    onClick: () -> Unit
) {
    val (label, containerColor, dotColor) = when (connectionState) {
        is StreamConnectionState.Connected -> Triple(
            "Live",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary
        )
        is StreamConnectionState.Connecting -> Triple(
            "Connecting",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.secondary
        )
        is StreamConnectionState.Reconnecting -> Triple(
            "Retrying",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.error
        )
        is StreamConnectionState.Idle -> Triple(
            "Paused",
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.testTag("connection_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ServerSummaryRow(
    serverUrl: String,
    enabledCount: Int,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("server_summary_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = serverUrl.ifBlank { "No server configured" },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (enabledCount == 1) {
                        "1 channel active in Share Sheet"
                    } else {
                        "$enabledCount channels active in Share Sheet"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "Configure",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun NotificationPermissionBanner(
    onGrantClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_notifications_permission_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = stringResource(R.string.settings_notifications_permission_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                )
            }
            FilledTonalButton(
                onClick = onGrantClick,
                modifier = Modifier.testTag("banner_grant_notification_button")
            ) {
                Text(stringResource(R.string.settings_grant_permission))
            }
        }
    }
}

@Composable
private fun ChannelCard(
    channel: NtfyChannelEntity,
    onClick: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSettingsClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val containerColor = if (channel.enabled) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val contentAlpha = if (channel.enabled) 1f else 0.62f

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        tonalElevation = if (channel.enabled) 1.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("channel_card_${channel.topic}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChannelAvatar(
                    label = channel.displayName,
                    colorIndex = channel.colorIndex,
                    enabled = channel.enabled
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = channel.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (channel.unreadCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = channel.unreadCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = "/${channel.topic}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    val preview = channel.lastMessageText?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.channels_no_messages)
                    val timeLabel = if (channel.lastMessageTime > 0L) {
                        DateUtils.getRelativeTimeSpanString(
                            channel.lastMessageTime * 1000L,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS,
                            DateUtils.FORMAT_ABBREV_RELATIVE
                        ).toString()
                    } else {
                        null
                    }
                    Text(
                        text = if (timeLabel != null) "$preview • $timeLabel" else preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Switch(
                    checked = channel.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .semantics {
                            contentDescription = if (channel.enabled) {
                                "Disable ${channel.displayName} share target"
                            } else {
                                "Enable ${channel.displayName} share target"
                            }
                        }
                        .testTag("channel_switch_${channel.topic}")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (channel.enabled) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = if (channel.enabled) Icons.Filled.Share else Icons.Filled.NotificationsOff,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = if (channel.enabled) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = if (channel.enabled) {
                            stringResource(R.string.channels_share_enabled)
                        } else {
                            stringResource(R.string.channels_share_disabled)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (channel.enabled) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onSettingsClick,
                        modifier = Modifier.testTag("settings_channel_${channel.topic}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "${stringResource(R.string.channel_settings_action)} for ${channel.displayName}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.testTag("delete_channel_${channel.topic}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Remove ${channel.displayName}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChannelAvatar(
    label: String,
    colorIndex: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = ShareShortcutManager.CHANNEL_PALETTE
    val baseColor = Color(palette[colorIndex.mod(palette.size)])
    val bgColor = if (enabled) baseColor else MaterialTheme.colorScheme.surfaceVariant
    val fgColor = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant

    val initials = remember(label) {
        label.trim()
            .split(Regex("""[\s_\-]+"""))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifEmpty { "N" }
    }

    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = fgColor
        )
    }
}

@Composable
private fun EmptyChannelsState(
    onAddClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsNone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = stringResource(R.string.channels_empty_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.channels_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onAddClick,
                modifier = Modifier.testTag("empty_add_channel_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.channels_add_action))
            }
        }
    }
}

@Composable
private fun AddChannelDialog(
    onDismiss: () -> Unit,
    onConfirm: (topic: String, displayName: String, enabled: Boolean, colorIndex: Int, onError: (String) -> Unit) -> Unit
) {
    var topic by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(true) }
    var colorIndex by remember { mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.channels_add_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = topic,
                    onValueChange = {
                        topic = it.replace(" ", "")
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.channels_topic_label)) },
                    placeholder = { Text(stringResource(R.string.channels_topic_placeholder)) },
                    supportingText = {
                        Text(errorText ?: stringResource(R.string.channels_topic_helper))
                    },
                    isError = errorText != null,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_topic_input")
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(stringResource(R.string.channels_display_name_label)) },
                    placeholder = { Text(stringResource(R.string.channels_display_name_placeholder)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_display_name_input")
                )

                ChannelColorPicker(
                    selectedColorIndex = colorIndex,
                    onSelectColor = { colorIndex = it }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { enabled = !enabled }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        modifier = Modifier.testTag("dialog_share_enable_checkbox")
                    )
                    Text(
                        text = stringResource(R.string.channels_enable_share_label),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(topic, displayName, enabled, colorIndex) { msg -> errorText = msg }
                },
                enabled = topic.isNotBlank(),
                modifier = Modifier.testTag("dialog_add_channel_confirm")
            ) {
                Text(stringResource(R.string.action_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
