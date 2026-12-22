package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.NotificationHelper
import com.example.ui.MainViewModel
import com.example.ui.screens.ChannelDetailScreen
import com.example.ui.screens.ChannelsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.NtfyRelayTheme

private enum class MainTab {
    CHANNELS,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as NtfyApplication).repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntentTopic(intent)

        setContent {
            NtfyRelayTheme {
                NtfyRelayApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentTopic(intent)
    }

    private fun handleIntentTopic(intent: Intent?) {
        val topic = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_TOPIC)
        if (!topic.isNullOrBlank()) {
            viewModel.openChannel(topic)
        }
    }
}

@Composable
private fun NtfyRelayApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val selectedTopic by viewModel.selectedTopic.collectAsStateWithLifecycle()
    val selectedMessages by viewModel.selectedMessages.collectAsStateWithLifecycle()
    val testStatus by viewModel.testStatus.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()
    val isPolling by viewModel.isPolling.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.CHANNELS) }
    val snackbarHostState = remember { SnackbarHostState() }

    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val activeChannel = remember(channels, selectedTopic) {
        selectedTopic?.let { topic -> channels.firstOrNull { it.topic == topic } }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp
        val showChrome = activeChannel == null

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail && showChrome) {
                NavigationRail {
                    NavigationRailItem(
                        selected = currentTab == MainTab.CHANNELS,
                        onClick = { currentTab = MainTab.CHANNELS },
                        icon = {
                            Icon(
                                imageVector = if (currentTab == MainTab.CHANNELS) {
                                    Icons.Filled.Notifications
                                } else {
                                    Icons.Outlined.Notifications
                                },
                                contentDescription = stringResource(R.string.nav_channels)
                            )
                        },
                        label = { Text(stringResource(R.string.nav_channels)) },
                        modifier = Modifier.testTag("nav_channels_item")
                    )
                    NavigationRailItem(
                        selected = currentTab == MainTab.SETTINGS,
                        onClick = { currentTab = MainTab.SETTINGS },
                        icon = {
                            Icon(
                                imageVector = if (currentTab == MainTab.SETTINGS) {
                                    Icons.Filled.Settings
                                } else {
                                    Icons.Outlined.Settings
                                },
                                contentDescription = stringResource(R.string.nav_settings)
                            )
                        },
                        label = { Text(stringResource(R.string.nav_settings)) },
                        modifier = Modifier.testTag("nav_settings_item")
                    )
                }
            }

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavigationRail && showChrome) {
                        NavigationBar {
                            NavigationBarItem(
                                selected = currentTab == MainTab.CHANNELS,
                                onClick = { currentTab = MainTab.CHANNELS },
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == MainTab.CHANNELS) {
                                            Icons.Filled.Notifications
                                        } else {
                                            Icons.Outlined.Notifications
                                        },
                                        contentDescription = stringResource(R.string.nav_channels)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_channels)) },
                                modifier = Modifier.testTag("nav_channels_item")
                            )
                            NavigationBarItem(
                                selected = currentTab == MainTab.SETTINGS,
                                onClick = { currentTab = MainTab.SETTINGS },
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == MainTab.SETTINGS) {
                                            Icons.Filled.Settings
                                        } else {
                                            Icons.Outlined.Settings
                                        },
                                        contentDescription = stringResource(R.string.nav_settings)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_settings)) },
                                modifier = Modifier.testTag("nav_settings_item")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (activeChannel != null) {
                        ChannelDetailScreen(
                            channel = activeChannel,
                            messages = selectedMessages,
                            isSending = isSending,
                            isPolling = isPolling,
                            onBack = { viewModel.closeChannel() },
                            onSendText = { text -> viewModel.sendText(activeChannel.topic, text) },
                            onSendFile = { uri -> viewModel.sendFile(activeChannel.topic, uri) },
                            onUpdateChannelSettings = { id, name, color ->
                                viewModel.updateChannelSettings(id, name, color)
                            },
                            onClearMessages = { viewModel.clearMessages(activeChannel.topic) },
                            onPollNow = { viewModel.syncChannelHistory(activeChannel.topic) }
                        )
                    } else {
                        Crossfade(targetState = currentTab, label = "tab_crossfade") { tab ->
                            when (tab) {
                                MainTab.CHANNELS -> {
                                    ChannelsScreen(
                                        channels = channels,
                                        serverUrl = settings.normalizedBaseUrl(),
                                        connectionState = connectionState,
                                        isPolling = isPolling,
                                        needsNotificationPermission = !hasNotificationPermission,
                                        onRequestNotificationPermission = requestNotificationPermission,
                                        onOpenChannel = { topic -> viewModel.openChannel(topic) },
                                        onToggleChannel = { channel, enabled ->
                                            viewModel.toggleChannelEnabled(channel, enabled)
                                        },
                                        onAddChannel = { topic, name, enabled, colorIndex, onResult ->
                                            viewModel.addChannel(topic, name, enabled, colorIndex, onResult)
                                        },
                                        onUpdateChannelSettings = { id, name, color ->
                                            viewModel.updateChannelSettings(id, name, color)
                                        },
                                        onDeleteChannel = { channel -> viewModel.deleteChannel(channel) },
                                        onPollNow = { viewModel.pollNow() },
                                        onOpenSettings = { currentTab = MainTab.SETTINGS }
                                    )
                                }
                                MainTab.SETTINGS -> {
                                    SettingsScreen(
                                        settings = settings,
                                        connectionState = connectionState,
                                        testStatus = testStatus,
                                        enabledChannelCount = channels.count { it.enabled },
                                        totalChannelCount = channels.size,
                                        needsNotificationPermission = !hasNotificationPermission,
                                        onRequestNotificationPermission = requestNotificationPermission,
                                        onSaveServer = { url, auth, token, user, pass ->
                                            viewModel.saveServerConfig(url, auth, token, user, pass)
                                        },
                                        onTestConnection = { url, auth, token, user, pass ->
                                            viewModel.testConnection(url, auth, token, user, pass)
                                        },
                                        onClearTestStatus = { viewModel.clearTestStatus() },
                                        onSetBackgroundDelivery = { enabled ->
                                            viewModel.setBackgroundDeliveryEnabled(enabled)
                                        },
                                        onSetConfirmBeforeDirectShare = { enabled ->
                                            viewModel.setConfirmBeforeDirectShare(enabled)
                                        },
                                        onSetShowPriorityInShareSheet = { enabled ->
                                            viewModel.setShowPriorityInShareSheet(enabled)
                                        },
                                        onSetAppIconStyle = { style ->
                                            viewModel.setAppIconStyle(style)
                                        },
                                        onRefreshShortcuts = { viewModel.refreshShortcuts() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
