package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.example.NtfyApplication
import com.example.R
import com.example.data.NtfyRepository
import com.example.data.settings.ServerSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import java.io.IOException

sealed class StreamConnectionState {
    data object Idle : StreamConnectionState()
    data object Connecting : StreamConnectionState()
    data class Connected(val channelCount: Int, val serverUrl: String) : StreamConnectionState()
    data class Reconnecting(val reason: String) : StreamConnectionState()
}

private data class StreamConfig(
    val settings: ServerSettings,
    val topics: List<String>
)

class NtfyForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: NtfyRepository
    private var streamJob: Job? = null
    @Volatile
    private var activeCall: Call? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        repository = (application as NtfyApplication).repository
        NotificationHelper.ensureChannels(this)
        startInForeground(getString(R.string.service_status_connecting))
        registerNetworkCallback()
        observeConfiguration()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        unregisterNetworkCallback()
        activeCall?.cancel()
        streamJob?.cancel()
        serviceScope.cancel()
        _connectionState.value = StreamConnectionState.Idle
        super.onDestroy()
    }

    private fun startInForeground(statusText: String) {
        val notification = NotificationHelper.buildServiceNotification(this, statusText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NotificationHelper.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
            )
        } else {
            startForeground(NotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun updateServiceNotification(statusText: String) {
        val manager = getSystemService(android.app.NotificationManager::class.java) ?: return
        manager.notify(
            NotificationHelper.FOREGROUND_NOTIFICATION_ID,
            NotificationHelper.buildServiceNotification(this, statusText)
        )
    }

    private fun observeConfiguration() {
        serviceScope.launch {
            combine(
                repository.settingsFlow,
                repository.observeEnabledChannels()
            ) { settings, enabledChannels ->
                StreamConfig(
                    settings = settings.copy(lastPollTimestamp = 0L),
                    topics = enabledChannels.map { it.topic }.sorted()
                )
            }
                .distinctUntilChanged()
                .collect { config ->
                    restartStream(config)
                }
        }
    }

    private fun restartStream(config: StreamConfig) {
        activeCall?.cancel()
        streamJob?.cancel()

        if (!config.settings.backgroundDeliveryEnabled) {
            _connectionState.value = StreamConnectionState.Idle
            stopSelf()
            return
        }

        if (config.topics.isEmpty()) {
            _connectionState.value = StreamConnectionState.Idle
            updateServiceNotification(getString(R.string.service_status_idle))
            stopSelf()
            return
        }

        streamJob = serviceScope.launch {
            var backoffMs = 2_000L
            while (isActive) {
                val latestSettings = repository.getSettings()
                val since = latestSettings.lastPollTimestamp.takeIf { it > 0L }
                    ?: ((System.currentTimeMillis() / 1000L) - 3600L)

                _connectionState.value = StreamConnectionState.Connecting
                updateServiceNotification(getString(R.string.service_status_connecting))

                val call = repository.apiClient.buildStreamCall(
                    settings = latestSettings,
                    topics = config.topics,
                    sinceTimestamp = since
                )
                if (call == null) {
                    _connectionState.value = StreamConnectionState.Reconnecting("Invalid server URL")
                    delay(15_000L)
                    continue
                }

                activeCall = call
                try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("HTTP ${response.code}")
                        }
                        val source = response.body?.source() ?: throw IOException("Empty stream body")
                        backoffMs = 2_000L
                        while (isActive && !source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            val event = repository.apiClient.parseEvent(line) ?: continue
                            when (event.event) {
                                "open" -> {
                                    val count = config.topics.size
                                    _connectionState.value = StreamConnectionState.Connected(
                                        channelCount = count,
                                        serverUrl = latestSettings.normalizedBaseUrl()
                                    )
                                    val text = if (count == 1) {
                                        getString(R.string.service_status_connected_single)
                                    } else {
                                        getString(R.string.service_status_connected, count)
                                    }
                                    updateServiceNotification(text)
                                }
                                "keepalive" -> {
                                    // Connection is alive
                                }
                                "message" -> {
                                    repository.ingestIncomingEvent(event, notifyUser = true)
                                }
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val reason = e.localizedMessage?.take(60) ?: "Connection interrupted"
                    _connectionState.value = StreamConnectionState.Reconnecting(reason)
                    updateServiceNotification(getString(R.string.service_status_reconnecting))
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(60_000L)
                } finally {
                    if (activeCall === call) {
                        activeCall = null
                    }
                }
            }
        }
    }

    private fun registerNetworkCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // Force immediate reconnect if we were waiting in backoff or on a dead socket
                if (_connectionState.value is StreamConnectionState.Reconnecting) {
                    serviceScope.launch {
                        val settings = repository.getSettings()
                        val topics = repository.getEnabledChannels().map { it.topic }.sorted()
                        if (settings.backgroundDeliveryEnabled && topics.isNotEmpty()) {
                            restartStream(StreamConfig(settings.copy(lastPollTimestamp = 0L), topics))
                        }
                    }
                }
            }
        }
        networkCallback = callback
        runCatching { cm.registerNetworkCallback(request, callback) }
    }

    private fun unregisterNetworkCallback() {
        val cm = connectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        connectivityManager = null
    }

    companion object {
        const val ACTION_START = "com.example.action.START_NTFY_SERVICE"
        const val ACTION_STOP = "com.example.action.STOP_NTFY_SERVICE"

        private val _connectionState = MutableStateFlow<StreamConnectionState>(StreamConnectionState.Idle)
        val connectionState: StateFlow<StreamConnectionState> = _connectionState.asStateFlow()
    }
}
