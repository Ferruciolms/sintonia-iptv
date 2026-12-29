package com.sintonia.iptv.sync

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sintonia.iptv.R
import com.sintonia.iptv.SintoniaApp
import com.sintonia.iptv.data.repository.ProviderRepository
import com.sintonia.iptv.data.repository.SyncRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val providerRepository: ProviderRepository,
    private val syncRepository: SyncRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val targetProviderId = inputData.getLong(KEY_PROVIDER_ID, -1L)
        val userInitiated = inputData.getBoolean(KEY_USER_INITIATED, false)

        if (userInitiated) {
            runCatching { setForeground(createForegroundInfo("Iniciando sincronização…", 5)) }
        }

        val providers = if (targetProviderId > 0L) {
            listOfNotNull(providerRepository.getProvider(targetProviderId))
        } else {
            val active = providerRepository.getActiveProvider()
            if (active != null) listOf(active) else providerRepository.getAllProviders()
        }

        if (providers.isEmpty()) return Result.success()

        var anyFailure = false
        for (provider in providers) {
            val res = syncRepository.syncProvider(provider.id, includeEpg = true) { progress ->
                setProgress(
                    workDataOf(
                        KEY_STAGE to progress.stage,
                        KEY_PERCENT to progress.percent
                    )
                )
                if (userInitiated) {
                    runCatching { setForeground(createForegroundInfo(progress.stage, progress.percent)) }
                }
            }
            if (res.isFailure) {
                anyFailure = true
            }
        }

        return when {
            !anyFailure -> Result.success()
            runAttemptCount < 3 -> Result.retry()
            else -> Result.failure()
        }
    }

    private fun createForegroundInfo(stage: String, percent: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, SintoniaApp.CHANNEL_SYNC)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle(applicationContext.getString(R.string.notif_sync_title))
            .setContentText(stage)
            .setProgress(100, percent.coerceIn(0, 100), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_PROVIDER_ID = "provider_id"
        const val KEY_USER_INITIATED = "user_initiated"
        const val KEY_STAGE = "stage"
        const val KEY_PERCENT = "percent"
        private const val NOTIFICATION_ID = 4102
    }
}
