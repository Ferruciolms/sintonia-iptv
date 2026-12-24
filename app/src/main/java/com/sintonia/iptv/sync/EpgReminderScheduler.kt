package com.sintonia.iptv.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sintonia.iptv.MainActivity
import com.sintonia.iptv.R
import com.sintonia.iptv.SintoniaApp
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EpgReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun scheduleReminder(
        channelId: Long,
        channelName: String,
        programTitle: String,
        startEpochMs: Long
    ): Boolean {
        val triggerAt = startEpochMs - LEAD_TIME_MS
        if (triggerAt <= System.currentTimeMillis()) return false

        val intent = Intent(context, EpgReminderReceiver::class.java).apply {
            putExtra(EXTRA_CHANNEL_ID, channelId)
            putExtra(EXTRA_CHANNEL_NAME, channelName)
            putExtra(EXTRA_PROGRAM_TITLE, programTitle)
        }
        val requestCode = ((channelId * 31) + (startEpochMs / 60_000L)).toInt()
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
            true
        } catch (_: SecurityException) {
            am.set(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            true
        }
    }

    companion object {
        private const val LEAD_TIME_MS = 2 * 60 * 1000L
        const val EXTRA_CHANNEL_ID = "extra_channel_id"
        const val EXTRA_CHANNEL_NAME = "extra_channel_name"
        const val EXTRA_PROGRAM_TITLE = "extra_program_title"
    }
}

class EpgReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val channelId = intent.getLongExtra(EpgReminderScheduler.EXTRA_CHANNEL_ID, -1L)
        val channelName = intent.getStringExtra(EpgReminderScheduler.EXTRA_CHANNEL_NAME).orEmpty()
        val programTitle = intent.getStringExtra(EpgReminderScheduler.EXTRA_PROGRAM_TITLE).orEmpty()
        if (channelId <= 0L || programTitle.isBlank()) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_LIVE_CHANNEL_ID, channelId)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            channelId.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, SintoniaApp.CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle(context.getString(R.string.notif_reminder_title, programTitle))
            .setContentText(channelName)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(channelId.toInt(), notification)
        }
    }
}
