package com.smartfocusai.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.Locale

class FocusTimerService : Service() {

    companion object {
        const val ACTION_START = "com.smartfocusai.app.TIMER_START"
        const val ACTION_ADD_TIME = "com.smartfocusai.app.TIMER_ADD"
        const val PREFS = "focus_timer_state"
        const val END_TIME = "timer_end_time"
        const val RUNNING = "timer_running"
        const val CHANNEL_ID = "focus_timer_channel"
        const val NOTIFICATION_ID = 501

        fun start(context: android.content.Context, seconds: Int) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_START
                putExtra("seconds", seconds)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun addTime(context: android.content.Context, seconds: Int) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_ADD_TIME
                putExtra("seconds", seconds)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    private val timerRunnable = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val endTime = prefs.getLong(END_TIME, 0L)
            val remaining = ((endTime - System.currentTimeMillis()) / 1000L)
                .coerceAtLeast(0L)

            if (remaining <= 0L) {
                prefs.edit()
                    .putBoolean(RUNNING, false)
                    .putLong(END_TIME, 0L)
                    .apply()

                val manager = getSystemService(NOTIFICATION_SERVICE)
                    as NotificationManager

                manager.notify(
                    NOTIFICATION_ID,
                    buildNotification("Focus session complete!", false)
                )

                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
                return
            }

            val minutes = remaining / 60
            val seconds = remaining % 60
            val time = String.format(
                Locale.getDefault(),
                "%02d:%02d",
                minutes,
                seconds
            )

            val manager = getSystemService(NOTIFICATION_SERVICE)
                as NotificationManager

            manager.notify(
                NOTIFICATION_ID,
                buildNotification("Time remaining: $time", true)
            )

            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        when (intent?.action) {
            ACTION_START -> {
                val seconds = intent.getIntExtra("seconds", 60)
                    .coerceAtLeast(1)

                prefs.edit()
                    .putLong(
                        END_TIME,
                        System.currentTimeMillis() + seconds * 1000L
                    )
                    .putBoolean(RUNNING, true)
                    .apply()
            }

            ACTION_ADD_TIME -> {
                if (prefs.getBoolean(RUNNING, false)) {
                    val extra = intent.getIntExtra("seconds", 600)
                    val oldEnd = prefs.getLong(END_TIME, 0L)

                    prefs.edit()
                        .putLong(
                            END_TIME,
                            maxOf(oldEnd, System.currentTimeMillis()) +
                                extra * 1000L
                        )
                        .apply()
                } else {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        startForeground(
            NOTIFICATION_ID,
            buildNotification("Focus timer is running", true)
        )

        handler.removeCallbacks(timerRunnable)
        handler.post(timerRunnable)

        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Focus Timer",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows your active focus timer"
                setShowBadge(false)
            }

            val manager = getSystemService(NOTIFICATION_SERVICE)
                as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        message: String,
        ongoing: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java)

        val pendingIntent = PendingIntent.getActivity(
            this,
            502,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("SMART FOCUS AI")
                .setContentText(message)
                .setContentIntent(pendingIntent)
                .setOngoing(ongoing)
                .setOnlyAlertOnce(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("SMART FOCUS AI")
                .setContentText(message)
                .setContentIntent(pendingIntent)
                .setOngoing(ongoing)
                .build()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(timerRunnable)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
