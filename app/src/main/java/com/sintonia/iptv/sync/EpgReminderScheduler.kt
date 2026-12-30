package com.sintonia.iptv.sync

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sintonia.iptv.MainActivity
import com.sintonia.iptv.R
import com.sintonia.iptv.SintoniaApp
import com.sintonia.iptv.data.local.EpgReminderDao
import com.sintonia.iptv.data.local.EpgReminderEntity
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class EpgReminderAlert(
    val reminderId: Long,
    val channelId: Long,
    val channelName: String,
    val programTitle: String,
    val startEpochMs: Long
)

/**
 * In-memory alert bus for displaying EPG reminders as an in-app floating banner
 * (essential on Fire TV / Android TV where system heads-up notifications are suppressed).
 */
@Singleton
class EpgReminderEventBus @Inject constructor() {
    private val _activeAlert = MutableStateFlow<EpgReminderAlert?>(null)
    val activeAlert: StateFlow<EpgReminderAlert?> = _activeAlert.asStateFlow()

    @Volatile
    var isAppInForeground: Boolean = false

    fun emit(alert: EpgReminderAlert) {
        _activeAlert.value = alert
    }

    fun dismiss(reminderId: Long? = null) {
        val current = _activeAlert.value ?: return
        if (reminderId == null || current.reminderId == reminderId) {
            _activeAlert.value = null
        }
    }
}

@Singleton
class EpgReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reminderDao: EpgReminderDao
) {
    fun observeUpcoming(providerId: Long, nowMs: Long = System.currentTimeMillis()): Flow<List<EpgReminderEntity>> =
        reminderDao.observeUpcoming(providerId, nowMs)

    suspend fun scheduleReminder(
        providerId: Long,
        channelId: Long,
        channelName: String,
        programTitle: String,
        startEpochMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Long? {
        val triggerAt = computeTriggerAt(startEpochMs, nowMs) ?: return null
        val entity = EpgReminderEntity(
            providerId = providerId,
            channelStreamId = channelId,
            channelName = channelName,
            programTitle = programTitle,
            startEpochMs = startEpochMs,
            triggerAtEpochMs = triggerAt
        )
        val reminderId = reminderDao.insert(entity)
        scheduleAlarm(entity.copy(id = reminderId))
        return reminderId
    }

    suspend fun toggleReminder(
        providerId: Long,
        channelId: Long,
        channelName: String,
        programTitle: String,
        startEpochMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val existing = reminderDao.find(providerId, channelId, startEpochMs)
        return if (existing != null && !existing.isTriggered) {
            cancelReminder(existing.id)
            false
        } else {
            scheduleReminder(providerId, channelId, channelName, programTitle, startEpochMs, nowMs) != null
        }
    }

    suspend fun getTriggered(reminderId: Long): EpgReminderEntity? = reminderDao.getTriggered(reminderId)

    suspend fun cancelReminder(reminderId: Long) {
        cancelAlarm(reminderId)
        reminderDao.deleteById(reminderId)
    }

    suspend fun cancelAllForProvider(providerId: Long) {
        reminderDao.getAllForProvider(providerId).forEach { cancelAlarm(it.id) }
        reminderDao.deleteForProvider(providerId)
    }

    suspend fun rescheduleAllPending(nowMs: Long = System.currentTimeMillis()) {
        reminderDao.prunePast(nowMs - PRUNE_RETENTION_MS)
        val pending = reminderDao.getPendingAfter(nowMs)
        for (reminder in pending) {
            if (reminder.triggerAtEpochMs > nowMs) {
                scheduleAlarm(reminder)
            }
        }
    }

    suspend fun getDuePendingReminders(nowMs: Long = System.currentTimeMillis()): List<EpgReminderEntity> =
        reminderDao.getPendingAfter(nowMs).filter { it.triggerAtEpochMs <= nowMs }

    suspend fun markTriggered(reminderId: Long): Boolean {
        if (reminderDao.markTriggered(reminderId) == 0) return false
        cancelAlarm(reminderId)
        return true
    }

    private fun scheduleAlarm(reminder: EpgReminderEntity) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = buildAlarmPendingIntent(
            reminderId = reminder.id,
            channelId = reminder.channelStreamId,
            channelName = reminder.channelName,
            programTitle = reminder.programTitle,
            startEpochMs = reminder.startEpochMs
        )
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAtEpochMs, pending)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAtEpochMs, pending)
            }
        } catch (_: SecurityException) {
            am.set(AlarmManager.RTC_WAKEUP, reminder.triggerAtEpochMs, pending)
        }
    }

    private fun cancelAlarm(reminderId: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, EpgReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            reminderRequestCode(reminderId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pending)
        pending.cancel()
    }

    private fun buildAlarmPendingIntent(
        reminderId: Long,
        channelId: Long,
        channelName: String,
        programTitle: String,
        startEpochMs: Long
    ): PendingIntent {
        val intent = Intent(context, EpgReminderReceiver::class.java).apply {
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_CHANNEL_ID, channelId)
            putExtra(EXTRA_CHANNEL_NAME, channelName)
            putExtra(EXTRA_PROGRAM_TITLE, programTitle)
            putExtra(EXTRA_START_EPOCH_MS, startEpochMs)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderRequestCode(reminderId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val LEAD_TIME_MS = 2 * 60 * 1000L
        private const val PRUNE_RETENTION_MS = 24 * 60 * 60 * 1000L
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_CHANNEL_ID = "extra_channel_id"
        const val EXTRA_CHANNEL_NAME = "extra_channel_name"
        const val EXTRA_PROGRAM_TITLE = "extra_program_title"
        const val EXTRA_START_EPOCH_MS = "extra_start_epoch_ms"

        fun computeTriggerAt(startEpochMs: Long, nowMs: Long = System.currentTimeMillis()): Long? {
            val triggerAt = startEpochMs - LEAD_TIME_MS
            return if (triggerAt > nowMs) triggerAt else null
        }

        fun reminderRequestCode(reminderId: Long): Int =
            (reminderId and 0x7FFF_FFFFL).toInt().coerceAtLeast(1)

        fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
            }
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }
}

@AndroidEntryPoint
class EpgReminderReceiver : BroadcastReceiver() {

    @Inject
    lateinit var reminderDao: EpgReminderDao

    @Inject
    lateinit var eventBus: EpgReminderEventBus

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EpgReminderScheduler.EXTRA_REMINDER_ID, -1L)
        val channelId = intent.getLongExtra(EpgReminderScheduler.EXTRA_CHANNEL_ID, -1L)
        val channelName = intent.getStringExtra(EpgReminderScheduler.EXTRA_CHANNEL_NAME).orEmpty()
        val programTitle = intent.getStringExtra(EpgReminderScheduler.EXTRA_PROGRAM_TITLE).orEmpty()
        val startEpochMs = intent.getLongExtra(EpgReminderScheduler.EXTRA_START_EPOCH_MS, 0L)
        if (channelId <= 0L || programTitle.isBlank()) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Keep it pending for the in-app ticker when notifications are disabled.
                if (!eventBus.isAppInForeground && !EpgReminderScheduler.canPostNotifications(context)) return@launch
                // The foreground ticker may already have claimed it, or it may have been deleted.
                if (reminderId <= 0L || reminderDao.markTriggered(reminderId) == 0) return@launch

                val alert = EpgReminderAlert(
                    reminderId = reminderId,
                    channelId = channelId,
                    channelName = channelName,
                    programTitle = programTitle,
                    startEpochMs = startEpochMs
                )

                if (eventBus.isAppInForeground) {
                    eventBus.emit(alert)
                } else {
                    postSystemNotification(context, alert)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postSystemNotification(context: Context, alert: EpgReminderAlert) {
        if (!EpgReminderScheduler.canPostNotifications(context)) return

        val notificationId = EpgReminderScheduler.reminderRequestCode(
            if (alert.reminderId > 0L) alert.reminderId else alert.channelId
        )
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_REMINDER_ID, alert.reminderId)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, SintoniaApp.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle(context.getString(R.string.notif_reminder_title, alert.programTitle))
            .setContentText(alert.channelName)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .addAction(0, "Assistir agora", contentPending)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // The permission can change between checking it and posting.
            if (eventBus.isAppInForeground) eventBus.emit(alert)
        }
    }
}

@AndroidEntryPoint
class EpgReminderBootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var scheduler: EpgReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                scheduler.rescheduleAllPending()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
