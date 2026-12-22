package com.example

import android.app.Application
import com.example.data.NtfyRepository
import com.example.data.local.NtfyDatabase
import com.example.data.network.NtfyApiClient
import com.example.data.settings.SettingsStore
import com.example.service.NotificationHelper
import com.example.service.NtfyServiceController
import com.example.share.ShareShortcutManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NtfyApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var repository: NtfyRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val database = NtfyDatabase.getInstance(this)
        val settingsStore = SettingsStore(this)
        val apiClient = NtfyApiClient()
        val shortcutManager = ShareShortcutManager(this)

        repository = NtfyRepository(
            context = applicationContext,
            dao = database.ntfyDao(),
            settingsStore = settingsStore,
            apiClient = apiClient,
            shortcutManager = shortcutManager
        )

        NotificationHelper.ensureChannels(this)

        appScope.launch {
            repository.syncShareShortcuts()
            NtfyServiceController.syncBackgroundDelivery(applicationContext, repository)
        }
    }
}
