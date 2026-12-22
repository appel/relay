package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.NtfyRepository
import com.example.data.local.NtfyChannelEntity
import com.example.data.local.NtfyMessageEntity
import com.example.data.network.ConnectionTestResult
import com.example.data.settings.AppIconStyle
import com.example.data.settings.ServerAuthType
import com.example.data.settings.ServerSettings
import com.example.service.NtfyForegroundService
import com.example.service.StreamConnectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class ConnectionTestUiState {
    data object Idle : ConnectionTestUiState()
    data object Testing : ConnectionTestUiState()
    data class Success(val detail: String) : ConnectionTestUiState()
    data class AuthError(val detail: String) : ConnectionTestUiState()
    data class Failure(val detail: String) : ConnectionTestUiState()
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val repository: NtfyRepository
) : ViewModel() {

    val channels: StateFlow<List<NtfyChannelEntity>> = repository.observeChannels()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val settings: StateFlow<ServerSettings> = repository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ServerSettings()
        )

    val connectionState: StateFlow<StreamConnectionState> = NtfyForegroundService.connectionState

    private val _selectedTopic = MutableStateFlow<String?>(null)
    val selectedTopic: StateFlow<String?> = _selectedTopic.asStateFlow()

    val selectedMessages: StateFlow<List<NtfyMessageEntity>> = _selectedTopic
        .flatMapLatest { topic ->
            if (topic == null) flowOf(emptyList()) else repository.observeMessagesForTopic(topic)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _testStatus = MutableStateFlow<ConnectionTestUiState>(ConnectionTestUiState.Idle)
    val testStatus: StateFlow<ConnectionTestUiState> = _testStatus.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _isPolling = MutableStateFlow(false)
    val isPolling: StateFlow<Boolean> = _isPolling.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    fun openChannel(topic: String) {
        _selectedTopic.value = topic
        viewModelScope.launch {
            repository.markChannelRead(topic)
        }
    }

    fun closeChannel() {
        _selectedTopic.value = null
    }

    fun addChannel(
        topic: String,
        displayName: String,
        enabled: Boolean,
        colorIndex: Int? = null,
        onResult: (Result<NtfyChannelEntity>) -> Unit
    ) {
        viewModelScope.launch {
            val result = repository.addChannel(topic, displayName, enabled, colorIndex)
            result.onSuccess { created ->
                _snackbarEvents.tryEmit(
                    if (created.enabled) {
                        "Added ${created.displayName} to channels & Share Sheet"
                    } else {
                        "Added ${created.displayName} (disabled)"
                    }
                )
            }
            onResult(result)
        }
    }

    fun updateChannelSettings(channelId: Long, displayName: String, colorIndex: Int) {
        viewModelScope.launch {
            repository.updateChannelSettings(channelId, displayName, colorIndex)
            _snackbarEvents.tryEmit("Channel settings saved")
        }
    }

    fun toggleChannelEnabled(channel: NtfyChannelEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setChannelEnabled(channel.id, enabled)
            _snackbarEvents.tryEmit(
                if (enabled) {
                    "${channel.displayName} enabled as a Share Sheet target"
                } else {
                    "${channel.displayName} hidden from Share Sheet"
                }
            )
        }
    }

    fun deleteChannel(channel: NtfyChannelEntity) {
        viewModelScope.launch {
            if (_selectedTopic.value == channel.topic) {
                _selectedTopic.value = null
            }
            repository.deleteChannel(channel)
            _snackbarEvents.tryEmit("Removed ${channel.displayName}")
        }
    }

    fun clearMessages(topic: String) {
        viewModelScope.launch {
            repository.clearMessagesForTopic(topic)
            _snackbarEvents.tryEmit("Cleared messages for /$topic")
        }
    }

    fun sendText(topic: String, message: String, title: String? = null, onSent: () -> Unit = {}) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _isSending.value = true
            val result = repository.publishText(topic = topic, message = trimmed, title = title)
            _isSending.value = false
            result.onSuccess {
                onSent()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to send message")
            }
        }
    }

    fun sendFile(topic: String, uri: Uri) {
        viewModelScope.launch {
            _isSending.value = true
            val result = repository.publishFile(topic = topic, uri = uri)
            _isSending.value = false
            result.onSuccess {
                _snackbarEvents.tryEmit("File sent to /$topic")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to upload file")
            }
        }
    }

    fun pollNow() {
        if (_isPolling.value) return
        viewModelScope.launch {
            _isPolling.value = true
            val result = repository.pollMissedMessages(notifyUser = false)
            _isPolling.value = false
            result.onSuccess { count ->
                if (count > 0) {
                    _snackbarEvents.tryEmit("Synced $count new message${if (count == 1) "" else "s"}")
                } else {
                    _snackbarEvents.tryEmit("Up to date")
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Could not reach ntfy server")
            }
        }
    }

    fun syncChannelHistory(topic: String) {
        if (_isPolling.value) return
        viewModelScope.launch {
            _isPolling.value = true
            val result = repository.syncChannelHistory(topic)
            _isPolling.value = false
            result.onSuccess { count ->
                if (count > 0) {
                    _snackbarEvents.tryEmit("Synced $count cached message${if (count == 1) "" else "s"}")
                } else {
                    _snackbarEvents.tryEmit("All cached messages up to date")
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Could not reach ntfy server")
            }
        }
    }

    fun saveServerConfig(
        baseUrl: String,
        authType: ServerAuthType,
        accessToken: String,
        username: String,
        password: String
    ) {
        viewModelScope.launch {
            repository.saveServerConfig(baseUrl, authType, accessToken, username, password)
            _snackbarEvents.tryEmit("Server settings saved")
        }
    }

    fun testConnection(
        baseUrl: String,
        authType: ServerAuthType,
        accessToken: String,
        username: String,
        password: String
    ) {
        viewModelScope.launch {
            _testStatus.value = ConnectionTestUiState.Testing
            val candidate = ServerSettings(
                baseUrl = baseUrl,
                authType = authType,
                accessToken = accessToken,
                username = username,
                password = password
            )
            when (val res = repository.testConnection(candidate)) {
                is ConnectionTestResult.Success -> {
                    _testStatus.value = ConnectionTestUiState.Success(res.detail)
                }
                is ConnectionTestResult.AuthError -> {
                    _testStatus.value = ConnectionTestUiState.AuthError(res.detail)
                }
                is ConnectionTestResult.Failure -> {
                    _testStatus.value = ConnectionTestUiState.Failure(res.detail)
                }
            }
        }
    }

    fun clearTestStatus() {
        _testStatus.value = ConnectionTestUiState.Idle
    }

    fun setBackgroundDeliveryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setBackgroundDeliveryEnabled(enabled)
        }
    }

    fun setConfirmBeforeDirectShare(enabled: Boolean) {
        viewModelScope.launch {
            repository.setConfirmBeforeDirectShare(enabled)
        }
    }

    fun setShowPriorityInShareSheet(enabled: Boolean) {
        viewModelScope.launch {
            repository.setShowPriorityInShareSheet(enabled)
        }
    }

    fun setAppIconStyle(style: AppIconStyle) {
        viewModelScope.launch {
            repository.setAppIconStyle(style)
            _snackbarEvents.tryEmit("App icon updated")
        }
    }

    fun refreshShortcuts() {
        viewModelScope.launch {
            repository.syncShareShortcuts()
            _snackbarEvents.tryEmit("Android Share Sheet targets updated")
        }
    }

    class Factory(private val repository: NtfyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }
}
