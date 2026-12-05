package com.smartfocusai.app

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class FocusTimerService : Service() {

    companion object {
        const val ACTION_START = "com.smartfocusai.app.TIMER_START"
        const val ACTION_PAUSE = "com.smartfocusai.app.TIMER_PAUSE"
        const val ACTION_RESUME = "com.smartfocusai.app.TIMER_RESUME"
        const val ACTION_ADD_TIME = "com.smartfocusai.app.TIMER_ADD"
        const val ACTION_EXIT = "com.smartfocusai.app.TIMER_EXIT"
        const val ACTION_REFRESH = "com.smartfocusai.app.TIMER_REFRESH"

        private const val EXTRA_STARTED_AS_FGS = "extra_started_as_fgs"
        private const val EXTRA_SECONDS = "seconds"

        const val ONGOING_CHANNEL_ID = "focus_timer_ongoing_channel"
        const val COMPLETE_CHANNEL_ID = "focus_timer_complete_channel"

        const val NOTIFICATION_ID = 501
        const val COMPLETE_NOTIFICATION_ID = 503
        private const val COMPLETE_ALARM_REQ_CODE = 504

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        fun start(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, FocusTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STARTED_AS_FGS, true)
            }
            ContextCompat.startForegroundService(appCtx, intent)
        }

        fun resume(context: Context) {
            val appCtx = context.applicationContext
            val remSec = FocusSessionStore.resumeSession(appCtx)
            if (remSec <= 0) return
            val intent = Intent(appCtx, FocusTimerService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_STARTED_AS_FGS, true)
            }
            ContextCompat.startForegroundService(appCtx, intent)
        }

        fun pause(context: Context) {
            val appCtx = context.applicationContext
            if (!FocusSessionStore.pauseSession(appCtx)) return
            cancelCompletionAlarm(appCtx)
            if (isServiceRunning) {
                try {
                    appCtx.startService(
                        Intent(appCtx, FocusTimerService::class.java).apply {
                            action = ACTION_PAUSE
                        }
                    )
                } catch (_: Exception) {
                    appCtx.stopService(Intent(appCtx, FocusTimerService::class.java))
                    clearOngoingNotification(appCtx)
                }
            } else {
                clearOngoingNotification(appCtx)
            }
        }

        fun addTime(context: Context, seconds: Int) {
            val appCtx = context.applicationContext
            if (!FocusSessionStore.addExtraSeconds(appCtx, seconds)) return
            val snapshot = FocusSessionStore.getSnapshot(appCtx)
            if (snapshot.isActive && !snapshot.isPaused) {
                scheduleCompletionAlarm(appCtx, snapshot.remainingMs)
                if (isServiceRunning) {
                    try {
                        appCtx.startService(
                            Intent(appCtx, FocusTimerService::class.java).apply {
                                action = ACTION_REFRESH
                            }
                        )
                    } catch (_: Exception) {
                    }
                }
            }
        }

        /**
         * Safely stops the session and tears down the foreground service without ever
         * invoking startForegroundService() for an exit action.
         */
        fun exitSession(context: Context): Int {
            val appCtx = context.applicationContext
            val creditedMinutes = FocusSessionStore.cancelSession(appCtx)
            cancelCompletionAlarm(appCtx)
            clearOngoingNotification(appCtx)
            appCtx.stopService(Intent(appCtx, FocusTimerService::class.java))
            return creditedMinutes
        }

        fun refreshNotificationIfRunning(context: Context) {
            if (!isServiceRunning) return
            val appCtx = context.applicationContext
            try {
                appCtx.startService(
                    Intent(appCtx, FocusTimerService::class.java).apply {
                        action = ACTION_REFRESH
                    }
                )
            } catch (_: Exception) {
            }
        }

        fun ensureChannels(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val ongoingChannel = NotificationChannel(
                ONGOING_CHANNEL_ID,
                context.getString(R.string.channel_timer_ongoing_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_timer_ongoing_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            manager.createNotificationChannel(ongoingChannel)

            val completeChannel = NotificationChannel(
                COMPLETE_CHANNEL_ID,
                context.getString(R.string.channel_timer_complete_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_timer_complete_desc)
                enableVibration(true)
            }
            manager.createNotificationChannel(completeChannel)
        }

        fun canPostNotifications(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun showCompletionNotification(context: Context, summary: FocusCompletionSummary) {
            val appCtx = context.applicationContext
            ensureChannels(appCtx)
            clearOngoingNotification(appCtx)
            if (!canPostNotifications(appCtx)) return

            val openIntent = Intent(appCtx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("open_tab", "Focus")
            }
            val openPi = PendingIntent.getActivity(
                appCtx,
                COMPLETE_NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val details = buildString {
                append("${summary.minutes} min ${summary.label}")
                if (summary.blockedAttempts > 0) {
                    val word = if (summary.blockedAttempts == 1) "distraction" else "distractions"
                    append(" · ${summary.blockedAttempts} $word shielded")
                }
                if (summary.currentStreakDays > 1) {
                    append(" · ${summary.currentStreakDays}-day streak")
                }
            }

            val notification = NotificationCompat.Builder(appCtx, COMPLETE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_focus)
                .setColor(0xFF10B981.toInt())
                .setContentTitle("Focus session complete!")
                .setContentText(details)
                .setContentIntent(openPi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build()

            val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(COMPLETE_NOTIFICATION_ID, notification)
        }

        private fun clearOngoingNotification(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(NOTIFICATION_ID)
        }

        fun scheduleCompletionAlarm(context: Context, delayMs: Long) {
            try {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val pi = buildCompletionAlarmPendingIntent(context)
                val triggerAtRealtime = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(1000L)
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtRealtime,
                    pi
                )
            } catch (_: Exception) {
            }
        }

        fun cancelCompletionAlarm(context: Context) {
            try {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                alarmManager.cancel(buildCompletionAlarmPendingIntent(context))
            } catch (_: Exception) {
            }
        }

        private fun buildCompletionAlarmPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context.applicationContext, FocusTimerCompleteReceiver::class.java)
            return PendingIntent.getBroadcast(
                context.applicationContext,
                COMPLETE_ALARM_REQ_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /**
         * Snaps the Focus Timer screen (MainActivity) back to the foreground when the user tries
         * to leave to Home or Recents during an active locked Focus session.
         */
        fun bringFocusTimerToFront(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
                putExtra("open_tab", "Focus")
            }
            try {
                appCtx.startActivity(intent)
            } catch (_: Exception) {
                try {
                    PendingIntent.getActivity(
                        appCtx,
                        9101,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    ).send()
                } catch (_: Exception) {
                }
            }
        }

        /**
         * Displays the FocusBlockActivity lock shield immediately over a non-allowed app.
         */
        fun launchBlockShield(context: Context, packageName: String, attemptCount: Int) {
            val appCtx = context.applicationContext
            val blockIntent = Intent(appCtx, FocusBlockActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
                putExtra(FocusBlockActivity.EXTRA_BLOCKED_PACKAGE, packageName)
                putExtra(FocusBlockActivity.EXTRA_ATTEMPT_COUNT, attemptCount)
            }
            try {
                appCtx.startActivity(blockIntent)
            } catch (_: Exception) {
                bringFocusTimerToFront(appCtx)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var inForeground = false
    private var lastWatchdogPkg: String? = null
    private var lastWatchdogActionRt: Long = 0L

    private fun enforceForegroundWatchdog(snapshot: FocusSessionSnapshot) {
        if (!snapshot.blockingEnabled) return
        if (!DigitalWellbeingUsage.hasUsagePermission(this)) return
        try {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - 2_500L, now) ?: return
            val resumedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            val event = UsageEvents.Event()
            var latestPkg: String? = null
            var latestCls = ""
            var latestTs = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == resumedType && event.timeStamp >= latestTs) {
                    latestTs = event.timeStamp
                    latestPkg = event.packageName
                    latestCls = event.className.orEmpty()
                }
            }
            val pkg = latestPkg?.trim().orEmpty()
            if (pkg.isEmpty()) return
            val action = AccessibilityHelper.evaluatePackageDuringFocus(
                context = this,
                packageName = pkg,
                className = latestCls,
                blockMode = snapshot.blockMode
            )
            val nowRt = SystemClock.elapsedRealtime()
            when (action) {
                PackageLockAction.ALLOW -> {
                    lastWatchdogPkg = null
                }
                PackageLockAction.RETURN_TO_TIMER -> {
                    if (nowRt - lastWatchdogActionRt >= 900L) {
                        lastWatchdogActionRt = nowRt
                        lastWatchdogPkg = pkg
                        bringFocusTimerToFront(this)
                    }
                }
                PackageLockAction.BLOCK_WITH_SHIELD -> {
                    if (lastWatchdogPkg != pkg || (nowRt - lastWatchdogActionRt) >= 1_800L) {
                        lastWatchdogActionRt = nowRt
                        lastWatchdogPkg = pkg
                        launchBlockShield(this, pkg, snapshot.sessionBlockedAttempts.coerceAtLeast(1))
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            val snapshot = FocusSessionStore.getSnapshot(this@FocusTimerService)

            if (!snapshot.isActive || snapshot.isPaused) {
                stopForegroundAndSelf()
                return
            }

            if (snapshot.remainingMs <= 0L) {
                cancelCompletionAlarm(this@FocusTimerService)
                val summary = FocusSessionStore.completeSession(this@FocusTimerService)
                if (summary != null) {
                    showCompletionNotification(this@FocusTimerService, summary)
                }
                stopForegroundAndSelf()
                return
            }

            enforceForegroundWatchdog(snapshot)

            if (canPostNotifications(this@FocusTimerService)) {
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, buildOngoingNotification(snapshot))
            }

            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val startedAsFgs = intent?.getBooleanExtra(EXTRA_STARTED_AS_FGS, false) == true

        // Guarantee Android's foreground-service contract is never violated on any branch.
        if (startedAsFgs && !inForeground) {
            val initialSnapshot = FocusSessionStore.getSnapshot(this)
            enterForeground(buildOngoingNotification(initialSnapshot))
        }

        when (intent?.action) {
            ACTION_START, ACTION_RESUME -> {
                val snapshot = FocusSessionStore.getSnapshot(this)
                if (!snapshot.isActive || snapshot.isPaused || snapshot.remainingMs <= 0L) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                enterForeground(buildOngoingNotification(snapshot))
                scheduleCompletionAlarm(this, snapshot.remainingMs)
                handler.removeCallbacks(timerRunnable)
                handler.postDelayed(timerRunnable, 1000L)
            }

            ACTION_PAUSE -> {
                FocusSessionStore.pauseSession(this)
                cancelCompletionAlarm(this)
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            ACTION_ADD_TIME -> {
                val extraSec = intent.getIntExtra(EXTRA_SECONDS, 300).coerceAtLeast(60)
                if (FocusSessionStore.addExtraSeconds(this, extraSec)) {
                    val snapshot = FocusSessionStore.getSnapshot(this)
                    if (snapshot.isActive && !snapshot.isPaused) {
                        scheduleCompletionAlarm(this, snapshot.remainingMs)
                        if (canPostNotifications(this)) {
                            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            manager.notify(NOTIFICATION_ID, buildOngoingNotification(snapshot))
                        }
                    }
                } else {
                    stopForegroundAndSelf()
                }
            }

            ACTION_REFRESH -> {
                val snapshot = FocusSessionStore.getSnapshot(this)
                if (!snapshot.isActive || snapshot.isPaused) {
                    stopForegroundAndSelf()
                } else if (canPostNotifications(this)) {
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.notify(NOTIFICATION_ID, buildOngoingNotification(snapshot))
                }
            }

            ACTION_EXIT -> {
                val current = FocusSessionStore.getSnapshot(this)
                // Prevent bypassing Strict Mode from the notification shade
                if (current.isActive && current.strictMode) {
                    return START_NOT_STICKY
                }
                FocusSessionStore.cancelSession(this)
                cancelCompletionAlarm(this)
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            else -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
        }

        return START_NOT_STICKY
    }

    private fun enterForeground(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        inForeground = true
    }

    private fun stopForegroundAndSelf() {
        handler.removeCallbacks(timerRunnable)
        if (inForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        clearOngoingNotification(this)
        stopSelf()
    }

    private fun buildOngoingNotification(snapshot: FocusSessionSnapshot): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("open_tab", "Focus")
        }
        val openPi = PendingIntent.getActivity(
            this,
            502,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val formatted = formatCountdownClock(snapshot.remainingSeconds)
        val shieldStatus = when {
            !snapshot.blockingEnabled -> "Timer only"
            snapshot.sessionBlockedAttempts > 0 -> "${snapshot.sessionBlockedAttempts} blocked"
            snapshot.blockMode == FocusBlockMode.DEEP_LOCK -> "Deep Lock active"
            else -> "App Shield active"
        }

        val title = "${snapshot.label} · $formatted"
        val elapsed = (snapshot.plannedSeconds - snapshot.remainingSeconds)
            .coerceIn(0, snapshot.plannedSeconds.coerceAtLeast(1))

        val builder = NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setColor(0xFF38BDF8.toInt())
            .setContentTitle(title)
            .setContentText("$shieldStatus · Ends at ${formatEndClockTime(snapshot.remainingSeconds)}")
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setProgress(snapshot.plannedSeconds.coerceAtLeast(1), elapsed, false)

        if (snapshot.isActive && !snapshot.isPaused) {
            if (!snapshot.strictMode) {
                val pausePi = PendingIntent.getService(
                    this,
                    510,
                    Intent(this, FocusTimerService::class.java).apply { action = ACTION_PAUSE },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "Pause", pausePi)
            }

            val add5Pi = PendingIntent.getService(
                this,
                511,
                Intent(this, FocusTimerService::class.java).apply {
                    action = ACTION_ADD_TIME
                    putExtra(EXTRA_SECONDS, 300)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "+5 min", add5Pi)

            if (!snapshot.strictMode) {
                val exitPi = PendingIntent.getService(
                    this,
                    512,
                    Intent(this, FocusTimerService::class.java).apply { action = ACTION_EXIT },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "End", exitPi)
            }
        }

        return builder.build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timerRunnable)
        isServiceRunning = false
        inForeground = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
