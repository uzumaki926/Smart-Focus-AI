package com.smartfocusai.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class TimerNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {

        val prefs = context.getSharedPreferences(
            FocusSchedulePrefs.PREFS,
            Context.MODE_PRIVATE
        )

        if (!prefs.getBoolean(FocusSchedulePrefs.ENABLED, false)) {
            return
        }

        val hour = prefs.getInt(FocusSchedulePrefs.HOUR, 8)
        val minute = prefs.getInt(FocusSchedulePrefs.MINUTE, 0)
        val duration = prefs.getInt(FocusSchedulePrefs.DURATION, 25)

        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        // Dedicated reminder channel: sharing "focus_timer_channel" with the
        // timer service (which creates it as IMPORTANCE_LOW) made the reminder
        // priority depend on which code ran first on the device.
        val channelId = "focus_reminder_channel"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Focus Reminder",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }

        val openApp = Intent(context, MainActivity::class.java)

        val pendingIntent = PendingIntent.getActivity(
            context,
            1001,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val notification = android.app.Notification.Builder(
            context,
            channelId
        )
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Smart Focus AI")
            .setContentText(
                "Tumhara $duration minute ka focus time aa gaya hai. App kholo aur Start dabao."
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(1001, notification)

        // Schedule the next day's notification.
        scheduleDailyNotification(context, hour, minute)
    }
}
