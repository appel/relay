package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.example.R
import com.example.data.settings.AppIconStyle
import com.example.data.settings.ServerAuthType
import com.example.data.settings.ServerSettings
import com.example.service.StreamConnectionState
import com.example.ui.ConnectionTestUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: ServerSettings,
    connectionState: StreamConnectionState,
    testStatus: ConnectionTestUiState,
    enabledChannelCount: Int,
    totalChannelCount: Int,
    needsNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onSaveServer: (String, ServerAuthType, String, String, String) -> Unit,
    onTestConnection: (String, ServerAuthType, String, String, String) -> Unit,
    onClearTestStatus: () -> Unit,
    onSetBackgroundDelivery: (Boolean) -> Unit,
    onSetConfirmBeforeDirectShare: (Boolean) -> Unit,
    onSetShowPriorityInShareSheet: (Boolean) -> Unit,
    onSetAppIconStyle: (AppIconStyle) -> Unit,
    onRefreshShortcuts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var baseUrl by remember { mutableStateOf(settings.baseUrl) }
    var authType by remember { mutableStateOf(settings.authType) }
    var accessToken by remember { mutableStateOf(settings.accessToken) }
    var username by remember { mutableStateOf(settings.username) }
    var password by remember { mutableStateOf(settings.password) }
    var showSecret by remember { mutableStateOf(false) }

    // Hydrate fields when DataStore loads persisted values
    LaunchedEffect(
        settings.baseUrl,
        settings.authType,
        settings.accessToken,
        settings.username,
        settings.password
    ) {
        baseUrl = settings.baseUrl
        authType = settings.authType
        accessToken = settings.accessToken
        username = settings.username
        password = settings.password
    }

    val hasUnsavedChanges = baseUrl.trim().trimEnd('/') != settings.baseUrl ||
        authType != settings.authType ||
        accessToken.trim() != settings.accessToken ||
        username.trim() != settings.username ||
        password != settings.password

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                scrollBehavior = scrollBehavior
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Section 1: ntfy Instance & Connection Testing
                item(key = "server_section") {
                    SettingsSectionCard(
                        title = stringResource(R.string.settings_server_section),
                        icon = Icons.Filled.Dns
                    ) {
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = {
                                baseUrl = it
                                onClearTestStatus()
                            },
                            label = { Text(stringResource(R.string.settings_server_url_label)) },
                            placeholder = { Text(stringResource(R.string.settings_server_url_placeholder)) },
                            supportingText = { Text(stringResource(R.string.settings_server_url_helper)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_server_url_input")
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = stringResource(R.string.settings_auth_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val authOptions = listOf(
                            ServerAuthType.NONE to stringResource(R.string.settings_auth_none),
                            ServerAuthType.TOKEN to stringResource(R.string.settings_auth_token),
                            ServerAuthType.BASIC to stringResource(R.string.settings_auth_basic)
                        )

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            authOptions.forEachIndexed { index, (type, label) ->
                                SegmentedButton(
                                    selected = authType == type,
                                    onClick = {
                                        authType = type
                                        onClearTestStatus()
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = authOptions.size
                                    ),
                                    modifier = Modifier.testTag("settings_auth_${type.name.lowercase()}")
                                ) {
                                    Text(label)
                                }
                            }
                        }

                        AnimatedVisibility(visible = authType == ServerAuthType.TOKEN) {
                            OutlinedTextField(
                                value = accessToken,
                                onValueChange = {
                                    accessToken = it
                                    onClearTestStatus()
                                },
                                label = { Text(stringResource(R.string.settings_token_label)) },
                                placeholder = { Text(stringResource(R.string.settings_token_placeholder)) },
                                singleLine = true,
                                visualTransformation = if (showSecret) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { showSecret = !showSecret }) {
                                        Icon(
                                            imageVector = if (showSecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = if (showSecret) "Hide token" else "Show token"
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_token_input")
                            )
                        }

                        AnimatedVisibility(visible = authType == ServerAuthType.BASIC) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = username,
                                    onValueChange = {
                                        username = it
                                        onClearTestStatus()
                                    },
                                    label = { Text(stringResource(R.string.settings_username_label)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_username_input")
                                )
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = {
                                        password = it
                                        onClearTestStatus()
                                    },
                                    label = { Text(stringResource(R.string.settings_password_label)) },
                                    singleLine = true,
                                    visualTransformation = if (showSecret) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    trailingIcon = {
                                        IconButton(onClick = { showSecret = !showSecret }) {
                                            Icon(
                                                imageVector = if (showSecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = if (showSecret) "Hide password" else "Show password"
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_password_input")
                                )
                            }
                        }

                        // Connection test feedback banner
                        AnimatedVisibility(visible = testStatus !is ConnectionTestUiState.Idle) {
                            ConnectionTestBanner(status = testStatus)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    onTestConnection(baseUrl, authType, accessToken, username, password)
                                },
                                enabled = testStatus !is ConnectionTestUiState.Testing && baseUrl.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_test_connection_button")
                            ) {
                                if (testStatus is ConnectionTestUiState.Testing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_testing))
                                } else {
                                    Text(stringResource(R.string.settings_test_button))
                                }
                            }

                            Button(
                                onClick = {
                                    onSaveServer(baseUrl, authType, accessToken, username, password)
                                },
                                enabled = baseUrl.isNotBlank() && hasUnsavedChanges,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("settings_save_server_button")
                            ) {
                                Text(stringResource(R.string.settings_save_button))
                            }
                        }
                    }
                }

                // Section 2: Reliable Background Delivery
                item(key = "background_section") {
                    SettingsSectionCard(
                        title = stringResource(R.string.settings_background_section),
                        icon = Icons.Filled.CloudDone
                    ) {
                        val liveStatusText = when (connectionState) {
                            is StreamConnectionState.Connected ->
                                "Connected • Listening to ${connectionState.channelCount} channel${if (connectionState.channelCount == 1) "" else "s"}"
                            is StreamConnectionState.Connecting -> "Connecting to server…"
                            is StreamConnectionState.Reconnecting -> "Reconnecting (${connectionState.reason})"
                            is StreamConnectionState.Idle ->
                                if (enabledChannelCount == 0) "Idle • Enable a channel to start listening"
                                else "Background listener paused"
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            val dotColor = when (connectionState) {
                                is StreamConnectionState.Connected -> MaterialTheme.colorScheme.primary
                                is StreamConnectionState.Reconnecting -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = liveStatusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_background_toggle_title),
                            subtitle = stringResource(R.string.settings_background_toggle_subtitle),
                            checked = settings.backgroundDeliveryEnabled,
                            onCheckedChange = onSetBackgroundDelivery,
                            switchTag = "settings_background_delivery_switch"
                        )

                        if (needsNotificationPermission) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.settings_notifications_permission_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_notifications_permission_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onRequestNotificationPermission,
                                    modifier = Modifier.testTag("settings_grant_notifications_button")
                                ) {
                                    Text(stringResource(R.string.settings_grant_permission))
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BatteryChargingFull,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_battery_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.settings_battery_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("settings_battery_button")
                            ) {
                                Text(stringResource(R.string.settings_open_battery_settings))
                            }
                        }
                    }
                }

                // Section 3: Android Share Sheet
                item(key = "share_section") {
                    SettingsSectionCard(
                        title = stringResource(R.string.settings_share_section),
                        icon = Icons.Filled.Share
                    ) {
                        Text(
                            text = stringResource(
                                R.string.settings_share_summary,
                                enabledChannelCount,
                                totalChannelCount
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_instant_share_title),
                            subtitle = stringResource(R.string.settings_instant_share_subtitle),
                            checked = settings.confirmBeforeDirectShare,
                            onCheckedChange = onSetConfirmBeforeDirectShare,
                            switchTag = "settings_confirm_direct_share_switch"
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_share_priority_title),
                            subtitle = stringResource(R.string.settings_share_priority_subtitle),
                            checked = settings.showPriorityInShareSheet,
                            onCheckedChange = onSetShowPriorityInShareSheet,
                            switchTag = "settings_share_priority_switch"
                        )

                        FilledTonalButton(
                            onClick = onRefreshShortcuts,
                            modifier = Modifier.testTag("settings_refresh_shortcuts_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_refresh_shortcuts))
                        }
                    }
                }

                // Section 4: App Icon appearance
                item(key = "app_icon_section") {
                    SettingsSectionCard(
                        title = stringResource(R.string.settings_appearance_section),
                        icon = Icons.Filled.Palette
                    ) {
                        Text(
                            text = stringResource(R.string.settings_icon_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFFF2F4F7)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_notification),
                                    contentDescription = "Dark icon preview on light background",
                                    tint = Color(0xFF222222),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF1A1C1E)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_notification),
                                    contentDescription = "White icon preview on dark background",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(
                                text = when (settings.appIconStyle) {
                                    AppIconStyle.AUTO -> "Follows system light/dark theme"
                                    AppIconStyle.DARK_FILL -> "Transparent with #222 fill"
                                    AppIconStyle.WHITE_FILL -> "Transparent with white fill"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val iconOptions = listOf(
                            AppIconStyle.AUTO to stringResource(R.string.settings_icon_auto),
                            AppIconStyle.DARK_FILL to stringResource(R.string.settings_icon_dark_fill),
                            AppIconStyle.WHITE_FILL to stringResource(R.string.settings_icon_white_fill)
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            iconOptions.forEachIndexed { index, (style, label) ->
                                SegmentedButton(
                                    selected = settings.appIconStyle == style,
                                    onClick = { onSetAppIconStyle(style) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = iconOptions.size
                                    ),
                                    modifier = Modifier.testTag("settings_icon_${style.name.lowercase()}")
                                ) {
                                    Text(label)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(switchTag)
        )
    }
}

@Composable
private fun ConnectionTestBanner(status: ConnectionTestUiState) {
    val (bg, fg, icon, title, detail) = when (status) {
        is ConnectionTestUiState.Testing -> Quintuple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Filled.Refresh,
            "Testing connection…",
            "Checking server health and credentials"
        )
        is ConnectionTestUiState.Success -> Quintuple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Filled.CheckCircle,
            "Connected to ntfy instance",
            status.detail
        )
        is ConnectionTestUiState.AuthError -> Quintuple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Filled.WarningAmber,
            "Authentication failed",
            status.detail
        )
        is ConnectionTestUiState.Failure -> Quintuple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Icons.Filled.ErrorOutline,
            "Connection failed",
            status.detail
        )
        is ConnectionTestUiState.Idle -> return
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("connection_test_result_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = fg
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = fg.copy(alpha = 0.88f)
                )
            }
        }
    }
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)
