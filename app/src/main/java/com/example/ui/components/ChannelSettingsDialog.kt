package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.NtfyChannelEntity
import com.example.share.ShareShortcutManager
import com.example.ui.screens.ChannelAvatar

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChannelColorPicker(
    selectedColorIndex: Int,
    onSelectColor: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = ShareShortcutManager.CHANNEL_PALETTE
    val normalizedSelected = selectedColorIndex.mod(palette.size)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.channel_icon_color_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            palette.forEachIndexed { index, colorInt ->
                val isSelected = index == normalizedSelected
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(colorInt))
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 2.5.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .semantics {
                            selected = isSelected
                            contentDescription = "Channel color ${index + 1}"
                        }
                        .clickable(role = Role.RadioButton) { onSelectColor(index) }
                        .testTag("channel_color_swatch_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChannelSettingsDialog(
    channel: NtfyChannelEntity,
    onDismiss: () -> Unit,
    onSave: (displayName: String, colorIndex: Int) -> Unit
) {
    var displayName by remember(channel.id) { mutableStateOf(channel.displayName) }
    var colorIndex by remember(channel.id) { mutableIntStateOf(channel.colorIndex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.channel_settings_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ChannelAvatar(
                        label = displayName.ifBlank { channel.topic },
                        colorIndex = colorIndex,
                        enabled = true,
                        modifier = Modifier.size(52.dp)
                    )
                    Column {
                        Text(
                            text = displayName.ifBlank { channel.topic },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "/${channel.topic}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text(stringResource(R.string.channels_display_name_label)) },
                    placeholder = { Text(channel.topic) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("channel_settings_name_input")
                )

                ChannelColorPicker(
                    selectedColorIndex = colorIndex,
                    onSelectColor = { colorIndex = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(displayName.trim().ifEmpty { channel.topic }, colorIndex)
                },
                modifier = Modifier.testTag("channel_settings_save_button")
            ) {
                Text(stringResource(R.string.settings_save_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
