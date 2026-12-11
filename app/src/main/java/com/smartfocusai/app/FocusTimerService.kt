package com.smartfocusai.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class FocusTimerService : Service() {

    companion object {
        const val ACTION_START = "com.smartfocusai.app.TIMER_START"
        const val ACTION_ADD_TIME = "com.smartfocusai.app.TIMER_ADD"
        const val ACTION_EXIT = "com.smartfocusai.app.TIMER_EXIT"

        const val PREFS = "focus_timer_state"
        const val END_TIME = "timer_end_time"
        const val RUNNING = "timer_running"
        const val COMPLETED_SESSIONS = "completed_focus_sessions"
        const val SESSION_HISTORY = "focus_session_history"

        private const val KEY_SESSION_START = "current_session_start_ms"
        private const val KEY_PLANNED_SECONDS = "current_planned_seconds"
        private const val KEY_ADDED_SECONDS = "current_added_seconds"

        const val CHANNEL_ID = "focus_timer_channel"
        const val NOTIFICATION_ID = 501

        fun start(context: Context, seconds: Int) {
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

        fun addTime(context: Context, seconds: Int) {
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

        fun exitSession(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_EXIT
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        private fun recordSession(
            context: Context,
            status: String,
            minutes: Int
        ) {
            val prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE)
            val currentCount = prefs.getInt(COMPLETED_SESSIONS, 0)
            val safeMinutes = minutes.coerceAtLeast(1)

            val historyArray = try {
                JSONArray(prefs.getString(SESSION_HISTORY, "[]"))
            } catch (_: Exception) {
                JSONArray()
            }

            val entry = JSONObject().apply {
                put("status", status)
                put("minutes", safeMinutes)
                put("timestamp", System.currentTimeMillis())
            }
            historyArray.put(entry)

            prefs.edit()
                .putInt(COMPLETED_SESSIONS, currentCount + 1)
                .putString(SESSION_HISTORY, historyArray.toString())
                .putBoolean(RUNNING, false)
                .putLong(END_TIME, 0L)
                .remove(KEY_SESSION_START)
                .remove(KEY_PLANNED_SECONDS)
                .remove(KEY_ADDED_SECONDS)
                .apply()
        }

        fun formatSessionLogsForCopy(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE)
            val array = try {
                JSONArray(prefs.getString(SESSION_HISTORY, "[]"))
            } catch (_: Exception) {
                JSONArray()
            }

            if (array.length() == 0) {
                return "No focus sessions yet."
            }

            val lines = mutableListOf<String>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val mins = obj.optInt("minutes", 1)
                val rawStatus = obj.optString("status", "Completed")
                val displayStatus = if (rawStatus.equals("Exited", ignoreCase = true)) {
                    "Exited"
                } else {
                    "Completed"
                }
                lines.add("${i + 1}. $mins min - $displayStatus")
            }
            return lines.joinToString("\n")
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
                val plannedSec = prefs.getInt(KEY_PLANNED_SECONDS, 60)
                val addedSec = prefs.getInt(KEY_ADDED_SECONDS, 0)
                val totalMinutes = ((plannedSec + addedSec) / 60).coerceAtLeast(1)

                recordSession(
                    context = this@FocusTimerService,
                    status = "Completed",
                    minutes = totalMinutes
                )

                // Bug fix: mark the focus-mode session state as completed so
                // today's focus stats and the completion banner actually work.
                AccessibilityHelper.completeFocusSessionState(
                    context = this@FocusTimerService,
                    completedMinutes = totalMinutes
                )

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
                val now = System.currentTimeMillis()

                prefs.edit()
                    .putLong(END_TIME, now + seconds * 1000L)
                    .putBoolean(RUNNING, true)
                    .putLong(KEY_SESSION_START, now)
                    .putInt(KEY_PLANNED_SECONDS, seconds)
                    .putInt(KEY_ADDED_SECONDS, 0)
                    .apply()
            }

            ACTION_ADD_TIME -> {
                if (prefs.getBoolean(RUNNING, false)) {
                    val extra = intent.getIntExtra("seconds", 600)
                    val oldEnd = prefs.getLong(END_TIME, 0L)
                    val oldAdded = prefs.getInt(KEY_ADDED_SECONDS, 0)

                    prefs.edit()
                        .putLong(
                            END_TIME,
                            maxOf(oldEnd, System.currentTimeMillis()) +
                                extra * 1000L
                        )
                        .putInt(KEY_ADDED_SECONDS, oldAdded + extra)
                        .apply()
                } else {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }

            ACTION_EXIT -> {
                handler.removeCallbacks(timerRunnable)
                // Bug fix: only record a session if one was actually running.
                // Pause reuses exitSession(), so skip recording when paused.
                val modePrefs = getSharedPreferences(
                    AccessibilityHelper.FOCUS_MODE_PREFS,
                    MODE_PRIVATE
                )
                val isPausedSession = modePrefs.getBoolean(
                    AccessibilityHelper.KEY_SESSION_PAUSED,
                    false
                )
                if (isPausedSession) {
                    prefs.edit()
                        .putBoolean(RUNNING, false)
                        .putLong(END_TIME, 0L)
                        .remove(KEY_SESSION_START)
                        .remove(KEY_PLANNED_SECONDS)
                        .remove(KEY_ADDED_SECONDS)
                        .apply()

                    val manager = getSystemService(NOTIFICATION_SERVICE)
                        as NotificationManager
                    manager.cancel(NOTIFICATION_ID)

                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                val startMs = prefs.getLong(KEY_SESSION_START, 0L)
                val elapsedSeconds = if (startMs > 0L) {
                    ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
                } else {
                    0L
                }
                val elapsedMinutes = (elapsedSeconds / 60L).toInt().coerceAtLeast(1)

                recordSession(
                    context = this,
                    status = "Exited",
                    minutes = elapsedMinutes
                )

                val manager = getSystemService(NOTIFICATION_SERVICE)
                    as NotificationManager
                manager.cancel(NOTIFICATION_ID)

                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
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
