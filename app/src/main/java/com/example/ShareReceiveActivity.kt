package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutManagerCompat
import com.example.data.local.NtfyChannelEntity
import com.example.data.network.NtfyApiClient
import com.example.data.network.ResolvedFileMeta
import com.example.share.ShareShortcutManager
import com.example.ui.theme.NtfyRelayTheme
import kotlinx.coroutines.launch

data class IncomingSharePayload(
    val text: String = "",
    val subject: String = "",
    val uris: List<Uri> = emptyList(),
    val preselectedChannelId: Long? = null
)

class ShareReceiveActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = (application as NtfyApplication).repository
        val payload = parseShareIntent(intent)
        val fileMetas = payload.uris.map { uri -> repository.apiClient.resolveFileMeta(this, uri) }

        setContent {
            NtfyRelayTheme {
                ShareSheetContent(
                    payload = payload,
                    fileMetas = fileMetas,
                    onLoadInitial = {
                        val channels = repository.getEnabledChannels()
                        val settings = repository.getSettings()
                        Triple(
                            channels,
                            settings.confirmBeforeDirectShare,
                            settings.showPriorityInShareSheet
                        )
                    },
                    onSend = { channel, title, message, priority ->
                        if (payload.uris.isEmpty()) {
                            repository.publishText(
                                topic = channel.topic,
                                message = message.ifBlank { payload.text },
                                title = title.takeIf { it.isNotBlank() },
                                priority = priority
                            ).map { Unit }
                        } else {
                            var lastError: Throwable? = null
                            for ((idx, uri) in payload.uris.withIndex()) {
                                val caption = if (idx == 0) message.takeIf { it.isNotBlank() } else null
                                val res = repository.publishFile(
                                    topic = channel.topic,
                                    uri = uri,
                                    title = title.takeIf { it.isNotBlank() },
                                    caption = caption,
                                    priority = priority
                                )
                                if (res.isFailure) {
                                    lastError = res.exceptionOrNull()
                                    break
                                }
                            }
                            if (lastError != null) Result.failure(lastError) else Result.success(Unit)
                        }
                    },
                    onOpenApp = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                        )
                        finish()
                    },
                    onSuccess = { channelName ->
                        Toast.makeText(
                            this,
                            getString(R.string.detail_sent_toast, channelName),
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }

    private fun parseShareIntent(intent: Intent?): IncomingSharePayload {
        if (intent == null) return IncomingSharePayload()

        val shortcutId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID)
        } else {
            intent.getStringExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID)
        }
        val extraChannelId = intent.getLongExtra(ShareShortcutManager.EXTRA_CHANNEL_ID, -1L)
            .takeIf { it > 0L }
        val preselectedId = ShareShortcutManager.channelIdFromShortcutId(shortcutId) ?: extraChannelId

        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString().orEmpty()

        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val singleUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (singleUri != null) uris.add(singleUri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (list != null) uris.addAll(list)
            }
        }

        return IncomingSharePayload(
            text = text,
            subject = subject,
            uris = uris,
            preselectedChannelId = preselectedId
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShareSheetContent(
    payload: IncomingSharePayload,
    fileMetas: List<ResolvedFileMeta>,
    onLoadInitial: suspend () -> Triple<List<NtfyChannelEntity>, Boolean, Boolean>,
    onSend: suspend (NtfyChannelEntity, String, String, Int) -> Result<Unit>,
    onOpenApp: () -> Unit,
    onSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var channels by remember { mutableStateOf<List<NtfyChannelEntity>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var showPriorityOptions by remember { mutableStateOf(false) }
    var selectedChannel by remember { mutableStateOf<NtfyChannelEntity?>(null) }
    var titleText by remember { mutableStateOf(payload.subject) }
    var messageText by remember { mutableStateOf(payload.text) }
    var priority by remember { mutableIntStateOf(3) }
    var isSending by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val (enabledChannels, confirmBeforeDirectShare, showPriority) = onLoadInitial()
        channels = enabledChannels
        showPriorityOptions = showPriority
        val matched = payload.preselectedChannelId?.let { id ->
            enabledChannels.firstOrNull { it.id == id }
        }
        selectedChannel = matched ?: enabledChannels.singleOrNull()
        loaded = true

        // Instant send when user tapped a direct-share channel and opted out of confirmation sheet
        if (!confirmBeforeDirectShare && matched != null &&
            (payload.text.isNotBlank() || payload.uris.isNotEmpty())
        ) {
            isSending = true
            val result = onSend(matched, payload.subject, payload.text, 3)
            isSending = false
            result.onSuccess {
                onSuccess(matched.displayName)
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to send"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (!isSending) onDismiss() }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Drag handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                )

                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.share_sheet_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            selectedChannel?.let { ch ->
                                Text(
                                    text = "/${ch.topic}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        enabled = !isSending,
                        modifier = Modifier.testTag("share_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_cancel)
                        )
                    }
                }

                if (!loaded) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (channels.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.share_no_channels),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onOpenApp,
                                modifier = Modifier.testTag("share_open_app_button")
                            ) {
                                Text(stringResource(R.string.share_open_app))
                            }
                        }
                    }
                } else {
                    // Channel picker chips
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.share_choose_channel),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            channels.forEach { channel ->
                                val isSelected = selectedChannel?.id == channel.id
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedChannel = channel },
                                    label = {
                                        Text(
                                            text = channel.displayName,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.testTag("share_channel_chip_${channel.topic}")
                                )
                            }
                        }
                    }

                    // File attachment summary if sharing files
                    if (fileMetas.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AttachFile,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (fileMetas.size == 1) {
                                            fileMetas.first().displayName
                                        } else {
                                            "${fileMetas.size} files selected"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val totalBytes = fileMetas.mapNotNull { it.sizeBytes.takeIf { s -> s > 0 } }.sum()
                                    val subtitle = buildString {
                                        if (totalBytes > 0L) append(formatByteSize(totalBytes))
                                        if (fileMetas.size == 1) {
                                            if (isNotEmpty()) append(" • ")
                                            append(fileMetas.first().mimeType)
                                        }
                                    }
                                    if (subtitle.isNotEmpty()) {
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Link indicator if text contains URL
                    val detectedLink = remember(messageText) { NtfyApiClient.extractFirstUrl(messageText) }
                    AnimatedVisibility(visible = detectedLink != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Link detected — tapping notification opens URL",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text(stringResource(R.string.share_title_optional)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("share_title_input")
                    )

                    OutlinedTextField(
                        value = messageText,
                        onValueChange = { messageText = it },
                        label = {
                            Text(
                                if (fileMetas.isEmpty()) stringResource(R.string.share_message_label)
                                else "Caption (optional)"
                            )
                        },
                        minLines = if (fileMetas.isEmpty()) 2 else 1,
                        maxLines = 5,
                        shape = RoundedCornerShape(14.dp),
                        leadingIcon = if (fileMetas.isEmpty()) {
                            { Icon(Icons.Outlined.Description, contentDescription = null) }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("share_message_input")
                    )

                    // Optional priority selector (disabled by default in Settings)
                    if (showPriorityOptions) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(2 to "Low", 3 to "Normal", 4 to "High", 5 to "Urgent").forEach { (level, label) ->
                                FilterChip(
                                    selected = priority == level,
                                    onClick = { priority = level },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("share_priority_$level")
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = errorMessage != null) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Button(
                        onClick = {
                            val target = selectedChannel ?: return@Button
                            errorMessage = null
                            isSending = true
                            scope.launch {
                                val res = onSend(target, titleText, messageText, priority)
                                isSending = false
                                res.onSuccess {
                                    onSuccess(target.displayName)
                                }.onFailure { err ->
                                    errorMessage = err.localizedMessage ?: "Failed to publish"
                                }
                            }
                        },
                        enabled = !isSending && selectedChannel != null &&
                            (messageText.isNotBlank() || fileMetas.isNotEmpty()),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("share_send_button")
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(stringResource(R.string.share_sending))
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = selectedChannel?.let {
                                    "${stringResource(R.string.share_send_action)} to ${it.displayName}"
                                } ?: stringResource(R.string.share_send_action)
                            )
                        }
                    }
                }
            }
        }
    }
}

fun formatByteSize(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
