package com.smartfocusai.app

import android.Manifest
import android.app.ActivityManager
import android.app.ActivityOptions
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
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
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

        @Volatile
        private var watchdogResetNonce: Long = 0L

        /**
         * Wipes stale cached foreground-package state (e.g. Home launcher or a previously blocked
         * app) right when the user intentionally taps Phone, SMS, Contacts, a Study Slot app, or
         * an allowed Study Slot app so the 220ms watchdog does not slam the lock back shut while
         * the target app is cold-starting.
         */
        fun notifyAllowedAppLaunching(packageName: String? = null) {
            watchdogResetNonce = System.nanoTime()
            if (!packageName.isNullOrBlank()) {
                AccessibilityHelper.invalidateAllowlistCache()
            }
        }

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
            FocusSessionStore.clearAllowedExternalSession()
            FocusOverlayLockManager.hideAll(appCtx)
            MainActivity.releaseScreenPinIfActive(forAllowedLaunch = false)
            cancelCompletionAlarm(appCtx)
            clearOngoingNotification(appCtx)
            SmartFocusWidgetProvider.refreshAll(appCtx)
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
            SmartFocusWidgetProvider.refreshAll(appCtx)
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

        @android.annotation.SuppressLint("MissingPermission")
        fun scheduleCompletionAlarm(context: Context, delayMs: Long) {
            try {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val pi = buildCompletionAlarmPendingIntent(context)
                val triggerAtRealtime = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(1000L)
                if (RoutineTaskAlarmReceiver.canScheduleExactAlarms(context)) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAtRealtime,
                        pi
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAtRealtime,
                        pi
                    )
                }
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

        private fun buildBalAllowedOptionsBundle(): Bundle? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
            return try {
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                    .toBundle()
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Snaps the Focus Timer screen (MainActivity) back to the foreground when the user tries
         * to leave to Home or Recents during an active locked Focus session.
         * Uses moveTaskToFront (REORDER_TASKS) + Android 14/15 BAL-allowed ActivityOptions +
         * PendingIntent fallback for maximum OEM reliability.
         */
        fun bringFocusTimerToFront(context: Context, openTab: String = "Focus") {
            val appCtx = context.applicationContext
            val taskId = MainActivity.lastKnownTaskId
            if (openTab == "Focus" && taskId > 0) {
                try {
                    val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                    am?.moveTaskToFront(taskId, ActivityManager.MOVE_TASK_WITH_HOME)
                } catch (_: Exception) {
                }
            }
            val intent = Intent(appCtx, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                putExtra("open_tab", openTab)
            }
            val balOptions = buildBalAllowedOptionsBundle()
            try {
                if (context !== appCtx && balOptions != null) {
                    context.startActivity(intent, balOptions)
                } else if (balOptions != null) {
                    appCtx.startActivity(intent, balOptions)
                } else {
                    context.startActivity(intent)
                }
            } catch (_: Exception) {
                try {
                    val pi = PendingIntent.getActivity(
                        appCtx,
                        if (openTab == "AI Tutor") 9102 else 9101,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && balOptions != null) {
                        pi.send(appCtx, 0, null, null, null, null, balOptions)
                    } else {
                        pi.send()
                    }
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
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                putExtra(FocusBlockActivity.EXTRA_BLOCKED_PACKAGE, packageName)
                putExtra(FocusBlockActivity.EXTRA_ATTEMPT_COUNT, attemptCount)
            }
            val balOptions = buildBalAllowedOptionsBundle()
            try {
                if (balOptions != null) {
                    context.startActivity(blockIntent, balOptions)
                } else {
                    context.startActivity(blockIntent)
                }
            } catch (_: Exception) {
                bringFocusTimerToFront(appCtx, "Focus")
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var watchdogThread: HandlerThread? = null
    private var watchdogHandler: Handler? = null
    @Volatile
    private var isDestroyed = false
    private var inForeground = false
    private var lastWatchdogPkg: String? = null
    private var lastWatchdogActionRt: Long = 0L
    private var lastKnownForegroundPkg: String = ""
    private var lastKnownForegroundCls: String = ""
    private var lastUsageScanWallMs: Long = 0L
    private var lastWidgetMinuteBucket: Int = -1
    private var lastHandledWatchdogResetNonce: Long = 0L

    private fun runOnMain(action: () -> Unit) {
        if (isDestroyed) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            handler.post {
                if (!isDestroyed) action()
            }
        }
    }

    private fun isDeviceScreenOn(): Boolean = try {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isInteractive != false
    } catch (_: Exception) {
        true
    }

    /** Runs on [watchdogThread] so [UsageStatsManager.queryEvents] binder IPC never stalls the main thread. */
    private fun enforceForegroundWatchdog(snapshot: FocusSessionSnapshot) {
        if (!snapshot.isActive || snapshot.isPaused || !snapshot.blockingEnabled || snapshot.remainingMs <= 0L) {
            runOnMain { FocusOverlayLockManager.hideAll(this) }
            return
        }
        if (!isDeviceScreenOn()) return

        // While MainActivity or FocusBlockActivity is genuinely in front, never cover it.
        if (MainActivity.isForeground || FocusBlockActivity.isForeground) {
            lastWatchdogPkg = null
            lastKnownForegroundPkg = packageName
            lastKnownForegroundCls = ""
            if (FocusOverlayLockManager.isFullScreenShowing || FocusOverlayLockManager.isReturnPillShowing) {
                runOnMain { FocusOverlayLockManager.hideAfterActivityDrawn(this, delayMs = 90L) }
            }
            return
        }

        val hasOverlay = AccessibilityHelper.hasOverlayPermission(this)
        val hasUsage = DigitalWellbeingUsage.hasUsageAccess(this)
        val inLaunchGrace = FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 4_000L)
        val resetNonce = watchdogResetNonce
        if (resetNonce != lastHandledWatchdogResetNonce) {
            lastHandledWatchdogResetNonce = resetNonce
            lastKnownForegroundPkg = ""
            lastKnownForegroundCls = ""
            lastWatchdogPkg = null
            lastUsageScanWallMs = FocusSessionStore.getAllowedLaunchWallMs()
        }

        // Case 1: Usage Access is granted — incrementally track exact foreground package forever.
        if (hasUsage) {
            try {
                val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                if (usm != null) {
                    val now = System.currentTimeMillis()
                    val launchFloorMs = if (inLaunchGrace) {
                        (FocusSessionStore.getAllowedLaunchWallMs() - 150L).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val startMs = if (inLaunchGrace && launchFloorMs > 0L) {
                        launchFloorMs
                    } else if (lastUsageScanWallMs > 0L) {
                        (lastUsageScanWallMs - 1_500L).coerceAtLeast(now - 120_000L)
                    } else {
                        now - 30_000L
                    }
                    val events = usm.queryEvents(startMs, now)
                    val resumedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        UsageEvents.Event.ACTIVITY_RESUMED
                    } else {
                        @Suppress("DEPRECATION")
                        UsageEvents.Event.MOVE_TO_FOREGROUND
                    }
                    val event = UsageEvents.Event()
                    var latestTs = launchFloorMs
                    var foundPkg: String? = null
                    var foundCls = ""
                    while (events != null && events.hasNextEvent()) {
                        events.getNextEvent(event)
                        if (event.eventType == resumedType && event.timeStamp >= latestTs) {
                            latestTs = event.timeStamp
                            foundPkg = event.packageName
                            foundCls = event.className.orEmpty()
                        }
                    }
                    lastUsageScanWallMs = now
                    if (!foundPkg.isNullOrBlank()) {
                        lastKnownForegroundPkg = foundPkg.trim()
                        lastKnownForegroundCls = foundCls
                    }
                }
            } catch (_: Exception) {
            }

            val pkg = lastKnownForegroundPkg
            if (pkg.isNotEmpty()) {
                if (FocusSessionStore.isPermissionSetupInProgress() &&
                    PackageAllowlistPolicy.isOfficialSettingsPackage(pkg)
                ) {
                    return
                }
                val action = AccessibilityHelper.evaluatePackageDuringFocus(
                    context = this,
                    packageName = pkg,
                    className = lastKnownForegroundCls,
                    blockMode = snapshot.blockMode
                )
                val nowRt = SystemClock.elapsedRealtime()
                when (action) {
                    PackageLockAction.ALLOW -> {
                        lastWatchdogPkg = null
                        if (pkg != packageName && !AccessibilityHelper.isSystemChromeOrIme(this, pkg)) {
                            FocusSessionStore.markAllowedExternalAppArrived()
                            if (hasOverlay) {
                                runOnMain { FocusOverlayLockManager.showAllowedAppReturnPill(this, snapshot) }
                            }
                        }
                    }
                    PackageLockAction.RETURN_TO_TIMER -> {
                        // Ignore transient underneath-launcher frames while the tapped Phone/SMS/Contacts/Slot app opens
                        if (inLaunchGrace) {
                            if (hasOverlay) {
                                runOnMain { FocusOverlayLockManager.showAllowedAppReturnPill(this, snapshot) }
                            }
                            return
                        }
                        FocusSessionStore.clearAllowedExternalSession()
                        if (hasOverlay) {
                            // Overlay covers Home/Recents instantaneously with zero activity flicker
                            runOnMain {
                                if (!FocusOverlayLockManager.isFullScreenShowing) {
                                    FocusOverlayLockManager.showFullScreenLock(this, snapshot)
                                }
                            }
                        } else if (nowRt - lastWatchdogActionRt >= 1_800L) {
                            lastWatchdogActionRt = nowRt
                            lastWatchdogPkg = pkg
                            runOnMain { bringFocusTimerToFront(this, "Focus") }
                        }
                    }
                    PackageLockAction.BLOCK_WITH_SHIELD -> {
                        // Do not re-lock over a previously-blocked app still closing while allowed app opens
                        if (inLaunchGrace) {
                            if (hasOverlay) {
                                runOnMain { FocusOverlayLockManager.showAllowedAppReturnPill(this, snapshot) }
                            }
                            return
                        }
                        FocusSessionStore.clearAllowedExternalSession()
                        if (lastWatchdogPkg != pkg || (nowRt - lastWatchdogActionRt) >= 1_800L) {
                            val isNewAttempt = lastWatchdogPkg != pkg
                            lastWatchdogActionRt = nowRt
                            lastWatchdogPkg = pkg
                            val attempts = if (isNewAttempt) {
                                FocusSessionStore.recordBlockedAttempt(this, pkg)
                            } else {
                                snapshot.sessionBlockedAttempts.coerceAtLeast(1)
                            }
                            val fresh = FocusSessionStore.getSnapshot(this)
                            if (hasOverlay) {
                                runOnMain {
                                    FocusOverlayLockManager.showFullScreenLock(this, fresh, blockedPackage = pkg)
                                }
                            } else {
                                runOnMain { launchBlockShield(this, pkg, attempts) }
                            }
                        } else if (hasOverlay && !FocusOverlayLockManager.isFullScreenShowing) {
                            runOnMain {
                                FocusOverlayLockManager.showFullScreenLock(this, snapshot, blockedPackage = pkg)
                            }
                        }
                    }
                }
                return
            }
        }

        // Case 2: Overlay granted even WITHOUT Usage Access or Accessibility — keep full-screen lock up
        // whenever user is outside Smart Focus AI and did NOT intentionally launch an allowed app.
        if (hasOverlay) {
            if (FocusSessionStore.isPermissionSetupInProgress()) return
            if (FocusSessionStore.hasActiveAllowedExternalSession()) {
                runOnMain { FocusOverlayLockManager.showAllowedAppReturnPill(this, snapshot) }
            } else if (!FocusOverlayLockManager.isFullScreenShowing) {
                runOnMain { FocusOverlayLockManager.showFullScreenLock(this, snapshot) }
            }
        }
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (isDestroyed) return
            val snapshot = FocusSessionStore.getSnapshot(this@FocusTimerService)
            if (!snapshot.isActive || snapshot.isPaused || !snapshot.blockingEnabled || snapshot.remainingMs <= 0L) {
                runOnMain { FocusOverlayLockManager.hideAll(this@FocusTimerService) }
                return
            }
            enforceForegroundWatchdog(snapshot)
            // Poll lightly when AccessibilityService is live-connected (instant push events);
            // switch to 350ms fallback automatically if Accessibility is disconnected.
            val intervalMs = if (AppBlockerService.isLiveConnected) 1_200L else 350L
            if (!isDestroyed) {
                watchdogHandler?.postDelayed(this, intervalMs)
            }
        }
    }

    private fun scheduleWatchdog(delayMs: Long = 350L) {
        val wh = watchdogHandler ?: return
        wh.removeCallbacks(watchdogRunnable)
        wh.postDelayed(watchdogRunnable, delayMs)
    }

    private fun cancelWatchdog() {
        watchdogHandler?.removeCallbacks(watchdogRunnable)
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            val snapshot = FocusSessionStore.getSnapshot(this@FocusTimerService)

            if (!snapshot.isActive) {
                FocusOverlayLockManager.hideAll(this@FocusTimerService)
                stopForegroundAndSelf()
                return
            }

            if (snapshot.isPaused) {
                FocusOverlayLockManager.hideAll(this@FocusTimerService)
                stopForegroundAndSelf(keepOverlayIfLocked = false)
                return
            }

            if (snapshot.remainingMs <= 0L) {
                cancelCompletionAlarm(this@FocusTimerService)
                FocusSessionStore.clearAllowedExternalSession()
                FocusOverlayLockManager.hideAll(this@FocusTimerService)
                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = false)
                val summary = FocusSessionStore.completeSession(this@FocusTimerService)
                if (summary != null) {
                    showCompletionNotification(this@FocusTimerService, summary)
                }
                stopForegroundAndSelf()
                return
            }

            FocusOverlayLockManager.updateIfVisible(this@FocusTimerService, snapshot)

            val remMin = ((snapshot.remainingMs + 59_999L) / 60_000L).toInt()
            if (remMin != lastWidgetMinuteBucket) {
                lastWidgetMinuteBucket = remMin
                SmartFocusWidgetProvider.refreshAll(this@FocusTimerService)
            }

            if (canPostNotifications(this@FocusTimerService)) {
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, buildOngoingNotification(snapshot))
            }

            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isDestroyed = false
        isServiceRunning = true
        ensureChannels(this)
        val thread = HandlerThread("SmartFocusWatchdog", Process.THREAD_PRIORITY_BACKGROUND).apply {
            start()
        }
        watchdogThread = thread
        watchdogHandler = Handler(thread.looper)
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
                lastWidgetMinuteBucket = ((snapshot.remainingMs + 59_999L) / 60_000L).toInt()
                SmartFocusWidgetProvider.refreshAll(this)
                lastUsageScanWallMs = 0L
                lastWatchdogPkg = null
                handler.removeCallbacks(timerRunnable)
                cancelWatchdog()
                handler.postDelayed(timerRunnable, 1000L)
                if (snapshot.blockingEnabled) {
                    scheduleWatchdog(350L)
                } else {
                    FocusOverlayLockManager.hideAll(this)
                }
            }

            ACTION_PAUSE -> {
                FocusSessionStore.pauseSession(this)
                cancelCompletionAlarm(this)
                lastWidgetMinuteBucket = -1
                SmartFocusWidgetProvider.refreshAll(this)
                stopForegroundAndSelf(keepOverlayIfLocked = false)
                return START_NOT_STICKY
            }

            ACTION_ADD_TIME -> {
                val extraSec = intent.getIntExtra(EXTRA_SECONDS, 300).coerceAtLeast(60)
                if (FocusSessionStore.addExtraSeconds(this, extraSec)) {
                    val snapshot = FocusSessionStore.getSnapshot(this)
                    lastWidgetMinuteBucket = ((snapshot.remainingMs + 59_999L) / 60_000L).toInt()
                    SmartFocusWidgetProvider.refreshAll(this)
                    if (snapshot.isActive && !snapshot.isPaused) {
                        scheduleCompletionAlarm(this, snapshot.remainingMs)
                        if (canPostNotifications(this)) {
                            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                            manager.notify(NOTIFICATION_ID, buildOngoingNotification(snapshot))
                        }
                    }
                } else {
                    SmartFocusWidgetProvider.refreshAll(this)
                    stopForegroundAndSelf()
                }
            }

            ACTION_REFRESH -> {
                val snapshot = FocusSessionStore.getSnapshot(this)
                if (!snapshot.isActive || snapshot.isPaused) {
                    stopForegroundAndSelf(keepOverlayIfLocked = false)
                } else {
                    if (snapshot.blockingEnabled) {
                        scheduleWatchdog(350L)
                    } else {
                        cancelWatchdog()
                        FocusOverlayLockManager.hideAll(this)
                    }
                    if (canPostNotifications(this)) {
                        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        manager.notify(NOTIFICATION_ID, buildOngoingNotification(snapshot))
                    }
                }
            }

            ACTION_EXIT -> {
                val current = FocusSessionStore.getSnapshot(this)
                // Prevent bypassing Strict Mode from the notification shade
                if (current.isActive && current.strictMode) {
                    return START_NOT_STICKY
                }
                FocusSessionStore.cancelSession(this)
                FocusSessionStore.clearAllowedExternalSession()
                FocusOverlayLockManager.hideAll(this)
                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = false)
                cancelCompletionAlarm(this)
                lastWidgetMinuteBucket = -1
                SmartFocusWidgetProvider.refreshAll(this)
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

    private fun stopForegroundAndSelf(keepOverlayIfLocked: Boolean = false) {
        handler.removeCallbacks(timerRunnable)
        cancelWatchdog()
        if (!keepOverlayIfLocked) {
            FocusOverlayLockManager.hideAll(this)
        }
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
        }

        return builder.build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Automatically disable Accessibility Shield when the user swipes the app away from Recents
        // (privacy contract). Display Over Other Apps stays untouched; if a blocking session is still
        // running, the background Usage watchdog automatically falls back to 350ms polling.
        AppBlockerService.requestDisableSelf(applicationContext)
    }

    override fun onDestroy() {
        isDestroyed = true
        handler.removeCallbacksAndMessages(null)
        cancelWatchdog()
        watchdogHandler?.removeCallbacksAndMessages(null)
        watchdogThread?.quitSafely()
        watchdogHandler = null
        watchdogThread = null
        isServiceRunning = false
        inForeground = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
