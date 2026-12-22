package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.NtfyApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class NtfyWatchdogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NtfyApplication ?: return Result.success()
        val repository = app.repository
        val settings = repository.getSettings()
        if (!settings.backgroundDeliveryEnabled) {
            return Result.success()
        }
        val enabledChannels = repository.getEnabledChannels()
        if (enabledChannels.isEmpty()) {
            return Result.success()
        }

        // Poll missed messages as a safety net (deduplicated by ntfy message ID)
        repository.pollMissedMessages(notifyUser = true)

        // Ensure foreground listener service is alive if possible
        if (NtfyForegroundService.connectionState.value is StreamConnectionState.Idle) {
            NtfyServiceController.tryStartForegroundService(applicationContext)
        }
        return Result.success()
    }
}

object NtfyServiceController {

    private const val WATCHDOG_WORK_NAME = "ntfy_background_watchdog"

    suspend fun syncBackgroundDelivery(context: Context, repository: com.example.data.NtfyRepository) {
        val settings = repository.getSettings()
        val enabledChannels = repository.getEnabledChannels()
        val workManager = WorkManager.getInstance(context)

        if (settings.backgroundDeliveryEnabled && enabledChannels.isNotEmpty()) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val workRequest = PeriodicWorkRequestBuilder<NtfyWatchdogWorker>(
                15,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WATCHDOG_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                workRequest
            )
            tryStartForegroundService(context)
        } else {
            workManager.cancelUniqueWork(WATCHDOG_WORK_NAME)
            stopForegroundService(context)
        }
    }

    fun tryStartForegroundService(context: Context) {
        val intent = Intent(context, NtfyForegroundService::class.java).apply {
            action = NtfyForegroundService.ACTION_START
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }

    fun stopForegroundService(context: Context) {
        val intent = Intent(context, NtfyForegroundService::class.java).apply {
            action = NtfyForegroundService.ACTION_STOP
        }
        runCatching {
            context.stopService(intent)
        }
    }
}

class NtfyBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val app = context.applicationContext as? NtfyApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.repository.syncShareShortcuts()
                NtfyServiceController.syncBackgroundDelivery(context.applicationContext, app.repository)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
