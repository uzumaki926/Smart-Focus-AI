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
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.net.Uri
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


        /**
         * Wipes stale cached foreground-package state (e.g. Home launcher or a previously blocked
         * app) right when the user intentionally taps Phone, SMS, Contacts, a Study Slot app, or
         * an allowed Study Slot app so the 220ms watchdog does not slam the lock back shut while
         * the target app is cold-starting.
         */
        fun notifyAllowedAppLaunching(packageName: String? = null) {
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

        /**
         * Adds extra seconds to the running session.
         * Returns true only when the time was actually credited — false when the session
         * already ended, so callers can avoid a misleading "Added" toast.
         */
        fun addTime(context: Context, seconds: Int): Boolean {
            val appCtx = context.applicationContext
            if (!FocusSessionStore.addExtraSeconds(appCtx, seconds)) return false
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
            return true
        }

        /**
         * Ends the active or paused session with partial credit (logged as "Ended Early").
         * Lifts the screen-lock overlay immediately, drops the ongoing notification, cancels the
         * completion alarm, and asks a live service to tear itself down.
         * Returns credited full minutes (0 when there was no session to end).
         */
        fun endSession(context: Context): Int {
            val appCtx = context.applicationContext
            val credited = FocusSessionStore.cancelSession(appCtx)
            cancelCompletionAlarm(appCtx)
            clearOngoingNotification(appCtx)
            FocusOverlayLockManager.hideAll(appCtx)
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
            SmartFocusWidgetProvider.refreshAll(appCtx)
            return credited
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

            // Completion must actually alert: default notification sound + an explicit vibration
            // pattern (a bare enableVibration(true) with no sound stays silent on many devices).
            val completeChannel = NotificationChannel(
                COMPLETE_CHANNEL_ID,
                context.getString(R.string.channel_timer_complete_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_timer_complete_desc)
                setSound(
                    // Same URI as RingtoneManager.getDefaultUri(TYPE_NOTIFICATION) — inlined
                    // here because the CI toolchain failed to resolve that framework class.
                    Uri.parse("content://settings/system/notification_sound"),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                enableVibration(true)
                setVibrationPattern(longArrayOf(0, 400, 200, 400))
            }
            // Notification channels keep their FIRST-created settings forever — drop the old
            // sound-less channel once so already-installed devices get the alert too.
            val existingComplete = manager.getNotificationChannel(COMPLETE_CHANNEL_ID)
            if (existingComplete != null && existingComplete.sound == null) {
                manager.deleteNotificationChannel(COMPLETE_CHANNEL_ID)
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
                if (summary.currentStreakDays > 1) {
                    append(" · ${summary.currentStreakDays}-day streak")
                }
                append(" · Turn off Accessibility when done")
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
    private var watchdogQueued = false
    private var lastShieldRelaunchRt = 0L
    @Volatile
    private var isDestroyed = false
    private var inForeground = false
    private var lastWidgetMinuteBucket: Int = -1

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

    /** Runs the optional screen-lock overlay guard on the watchdog thread. */
    private fun enforceForegroundWatchdog(snapshot: FocusSessionSnapshot) {
        if (!snapshot.isActive || snapshot.isPaused || snapshot.remainingMs <= 0L ||
            !FocusSessionStore.isFocusScreenLocked(this)) {
            runOnMain { FocusOverlayLockManager.hideAll(this) }
            return
        }
        if (!isDeviceScreenOn()) return

        // While MainActivity or FocusBlockActivity is genuinely in front, never cover it.
        if (MainActivity.isForeground || FocusBlockActivity.isForeground) {
            if (FocusOverlayLockManager.isFullScreenShowing || FocusOverlayLockManager.isReturnPillShowing) {
                runOnMain { FocusOverlayLockManager.hideAfterActivityDrawn(this, delayMs = 90L) }
            }
            return
        }

        // Accessibility Service & Usage Access app blocking are removed: Screen Pinning (button lock)
        // plus optional Display Over Other Apps lock overlay keep the user focused cleanly.
        val hasOverlay = AccessibilityHelper.hasOverlayPermission(this)
        if (FocusSessionStore.isPermissionSetupInProgress()) return
        if (FocusSessionStore.hasActiveAllowedExternalSession()) {
            // Rescue: the allowed app was killed from Recents (or never arrived), leaving the
            // window on Home/Recents while the allowed-session flag is still up. Without this
            // the return pill shows forever and the timer/lock screen never comes back.
            val allowedPkg = FocusSessionStore.getAllowedExternalPackageName()
            val fg = AppBlockerService.lastObservedWindowPackage
            val leftAllowedApp = allowedPkg != null &&
                fg.isNotEmpty() && fg != allowedPkg &&
                !FocusSessionStore.isAllowedLaunchInGraceWindow() &&
                // Only a fresh accessibility observation can prove the user actually left the
                // allowed app — a stale window package (missed event) must not slam the lock
                // back over the slot/essential app they are still using.
                (SystemClock.elapsedRealtime() - AppBlockerService.lastEventRealtimeMs) < 4_000L &&
                AccessibilityHelper.evaluatePackageDuringFocus(
                    context = this,
                    packageName = fg,
                    className = "",
                    blockMode = snapshot.blockMode
                ) == PackageLockAction.RETURN_TO_TIMER
            if (leftAllowedApp) {
                FocusSessionStore.clearAllowedExternalSession()
                if (hasOverlay) {
                    runOnMain { FocusOverlayLockManager.showFullScreenLock(this, snapshot) }
                } else {
                    runOnMain { bringFocusTimerToFront(this, "Focus") }
                }
            } else if (hasOverlay) {
                runOnMain { FocusOverlayLockManager.showAllowedAppReturnPill(this, snapshot) }
            }
        } else if (hasOverlay && !FocusOverlayLockManager.isFullScreenReallyShowing) {
            runOnMain { FocusOverlayLockManager.showFullScreenLock(this, snapshot) }
        } else if (!hasOverlay) {
            // No-overlay fallback: when the block screen died with the Recents task (or its
            // accessibility event fired before the swipe), re-launch the shield for the blocked
            // app the user is actually inside. Fresh observations only — launcher/allowed apps
            // evaluate to ALLOW and are skipped — with a debounce so it can't relaunch-hammer.
            val fgPkg = AppBlockerService.lastObservedWindowPackage
            val freshMs = SystemClock.elapsedRealtime() - AppBlockerService.lastEventRealtimeMs
            if (fgPkg.isNotEmpty() &&
                fgPkg != this.packageName &&
                freshMs in 0L..4_000L &&
                AccessibilityHelper.evaluatePackageDuringFocus(
                    context = this,
                    packageName = fgPkg,
                    className = "",
                    blockMode = snapshot.blockMode
                ) != PackageLockAction.ALLOW
            ) {
                val nowRt = SystemClock.elapsedRealtime()
                if (nowRt - lastShieldRelaunchRt >= 1_500L) {
                    lastShieldRelaunchRt = nowRt
                    runOnMain {
                        FocusTimerService.launchBlockShield(
                            this@FocusTimerService,
                            fgPkg,
                            snapshot.sessionBlockedAttempts
                        )
                    }
                }
            }
        }
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            watchdogQueued = false
            if (isDestroyed) return
            try {
                val snapshot = FocusSessionStore.getSnapshot(this@FocusTimerService)
                if (!snapshot.isActive || snapshot.isPaused || snapshot.remainingMs <= 0L) {
                    runOnMain { FocusOverlayLockManager.hideAll(this@FocusTimerService) }
                    return
                }
                enforceForegroundWatchdog(snapshot)
                val intervalMs = if (AccessibilityHelper.hasOverlayPermission(this@FocusTimerService)) 550L else 2_000L
                if (!isDestroyed) {
                    watchdogHandler?.postDelayed(this, intervalMs)
                }
            } catch (_: Exception) {
                // A watchdog tick must never kill the process — retry on the next tick instead,
                // so lock enforcement keeps running even if one check fails unexpectedly.
                if (!isDestroyed) {
                    watchdogHandler?.postDelayed(this, 2_000L)
                }
            }
        }
    }

    private fun scheduleWatchdog(delayMs: Long = 350L) {
        val wh = watchdogHandler ?: return
        wh.removeCallbacks(watchdogRunnable)
        watchdogQueued = true
        wh.postDelayed(watchdogRunnable, delayMs)
    }

    private fun cancelWatchdog() {
        watchdogHandler?.removeCallbacks(watchdogRunnable)
        watchdogQueued = false
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            try {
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

                // Self-heal: guarantee the lock watchdog stays armed even if the session
                // started through a path that skipped scheduling (e.g. overlay permission
                // granted mid-session) — the lock screen must come back after a Recents swipe.
                if (!watchdogQueued && AccessibilityHelper.hasOverlayPermission(this@FocusTimerService)) {
                    scheduleWatchdog(150L)
                }

                handler.postDelayed(this, 1000L)
            } catch (_: Exception) {
                // A single timer tick must never crash the app (notification/overlay/
                // session-store hiccup) — keep the timer ticking on the next second.
                handler.postDelayed(this, 1000L)
            }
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
                handler.removeCallbacks(timerRunnable)
                cancelWatchdog()
                handler.postDelayed(timerRunnable, 1000L)
                if (AccessibilityHelper.hasOverlayPermission(this)) {
                    scheduleWatchdog(450L)
                } else {
                    FocusOverlayLockManager.hideAll(this)
                }
            }

            ACTION_PAUSE -> {
                // Pause = pause, not exit: the foreground service stays alive and its ongoing
                // notification keeps showing (now frozen + action-button-free), it never calls
                // stopForeground()/stopSelf() here. Only the ticking runnable/watchdog/overlay stop.
                FocusSessionStore.pauseSession(this)
                cancelCompletionAlarm(this)
                handler.removeCallbacks(timerRunnable)
                cancelWatchdog()
                FocusOverlayLockManager.hideAll(this)
                lastWidgetMinuteBucket = -1
                SmartFocusWidgetProvider.refreshAll(this)
                if (canPostNotifications(this)) {
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.notify(NOTIFICATION_ID, buildOngoingNotification(FocusSessionStore.getSnapshot(this)))
                }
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
                    if (AccessibilityHelper.hasOverlayPermission(this)) {
                        scheduleWatchdog(450L)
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
            AccessibilityHelper.hasOverlayPermission(this) -> "Focus overlay available"
            snapshot.strictMode -> "Strict Focus active"
            else -> "Focus Timer active"
        }

        val title = "${snapshot.label} · $formatted"
        val elapsed = (snapshot.plannedSeconds - snapshot.remainingSeconds)
            .coerceIn(0, snapshot.plannedSeconds.coerceAtLeast(1))
        val contentText = if (snapshot.isPaused) {
            "Paused · open the app to resume"
        } else {
            "$shieldStatus · Ends at ${formatEndClockTime(snapshot.remainingSeconds)}"
        }

        val builder = NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setColor(0xFF38BDF8.toInt())
            .setContentTitle(title)
            .setContentText(contentText)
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
        // Accessibility Service has been removed; nothing extra to disable here.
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
