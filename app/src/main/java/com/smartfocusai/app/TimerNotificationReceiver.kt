package com.smartfocusai.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

class TimerNotificationReceiver : BroadcastReceiver() {

    companion object {
        const val REMINDER_CHANNEL_ID = "focus_reminder_channel"
        const val REMINDER_NOTIFICATION_ID = 1001
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = context.getSharedPreferences(
            FocusSchedulePrefs.PREFS,
            Context.MODE_PRIVATE
        )

        if (!prefs.getBoolean(FocusSchedulePrefs.ENABLED, false)) {
            return
        }

        val hour = prefs.getInt(FocusSchedulePrefs.HOUR, 8).coerceIn(0, 23)
        val minute = prefs.getInt(FocusSchedulePrefs.MINUTE, 0).coerceIn(0, 59)
        val duration = prefs.getInt(FocusSchedulePrefs.DURATION, 25).coerceIn(1, 360)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val channel = NotificationChannel(
            REMINDER_CHANNEL_ID,
            context.getString(R.string.channel_reminder_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_reminder_desc)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)

        if (FocusTimerService.canPostNotifications(context)) {
            val openApp = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra("open_tab", "Focus")
                putExtra("preset_duration", duration)
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                REMINDER_NOTIFICATION_ID,
                openApp,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_focus)
                .setColor(0xFF38BDF8.toInt())
                .setContentTitle(context.getString(R.string.reminder_notification_title))
                .setContentText(context.getString(R.string.reminder_notification_body, duration))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .build()

            manager.notify(REMINDER_NOTIFICATION_ID, notification)
        }

        // Schedule tomorrow's daily reminder.
        scheduleDailyNotification(context, hour, minute)
    }
}
