package com.sintonia.iptv.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.sintonia.iptv.data.prefs.AppPreferences
import com.sintonia.iptv.data.repository.UserStateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class ActiveSyncStatus(
    val isRunning: Boolean = false,
    val stage: String = "",
    val percent: Int = 0
)

@Singleton
class SyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: AppPreferences,
    private val userStateRepository: UserStateRepository
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    fun observeGlobalSyncStatus(): Flow<ActiveSyncStatus> =
        combine(
            workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_MANUAL_SYNC),
            workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_PERIODIC_SYNC)
        ) { manualInfos, periodicInfos ->
            resolveActiveSyncStatus(manualInfos, periodicInfos)
        }.distinctUntilChanged()

    fun observeManualSyncStatus(): Flow<ActiveSyncStatus> = observeGlobalSyncStatus()

    fun schedulePeriodic(intervalHours: Int, wifiOnly: Boolean) {
        if (intervalHours <= 0) {
            workManager.cancelUniqueWork(UNIQUE_PERIODIC_SYNC)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<SyncWorker>(
            intervalHours.toLong(), TimeUnit.HOURS,
            30, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .setInputData(workDataOf(SyncWorker.KEY_USER_INITIATED to false))
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_SYNC,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun enqueueImmediateSync(providerId: Long = -1L, userInitiated: Boolean = true) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .setInputData(
                workDataOf(
                    SyncWorker.KEY_PROVIDER_ID to providerId,
                    SyncWorker.KEY_USER_INITIATED to userInitiated
                )
            )
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_MANUAL_SYNC,
            if (userInitiated) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    suspend fun syncOnLaunchIfStale(providerId: Long) {
        val settings = preferences.settings.first()
        if (settings.syncIntervalHours <= 0) return
        val state = userStateRepository.getSyncState(providerId)
        val intervalMs = settings.syncIntervalHours * 3_600_000L
        val lastSync = state?.lastCatalogSyncMs ?: 0L
        if (lastSync == 0L || System.currentTimeMillis() - lastSync >= intervalMs) {
            enqueueImmediateSync(providerId = providerId, userInitiated = false)
        }
    }

    companion object {
        private const val UNIQUE_PERIODIC_SYNC = "sintonia_periodic_sync"
        private const val UNIQUE_MANUAL_SYNC = "sintonia_manual_sync"
    }
}

internal fun resolveActiveSyncStatus(
    manualInfos: List<WorkInfo>,
    periodicInfos: List<WorkInfo>
): ActiveSyncStatus {
    // Only report actively RUNNING workers as syncing.
    // PeriodicWorkRequests remain in ENQUEUED indefinitely between scheduled intervals,
    // and OneTimeWorkRequests can sit in ENQUEUED while offline or during retry backoff.
    val active = manualInfos.firstOrNull { it.state == WorkInfo.State.RUNNING }
        ?: periodicInfos.firstOrNull { it.state == WorkInfo.State.RUNNING }
    return if (active != null) {
        ActiveSyncStatus(
            isRunning = true,
            stage = active.progress.getString(SyncWorker.KEY_STAGE).orEmpty().ifBlank { "Atualizando catálogo…" },
            percent = active.progress.getInt(SyncWorker.KEY_PERCENT, 0)
        )
    } else {
        ActiveSyncStatus(isRunning = false)
    }
}
