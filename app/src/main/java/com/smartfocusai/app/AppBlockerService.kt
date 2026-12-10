package com.smartfocusai.app

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

/**
 * Lightweight, non-foreground service started while [MainActivity] is in the foreground whenever
 * Accessibility Shield is enabled. Because Android reliably dispatches [onTaskRemoved] to started
 * services when the user swipes the app card away from Recents, this immediately calls
 * [AppBlockerService.requestDisableSelf] to turn OFF Accessibility permission automatically.
 * (Display Over Other Apps permission is intentionally left unchanged.)
 */
class TaskRemovalWatcherService : Service() {

    companion object {
        fun ensureStarted(context: Context) {
            val appCtx = context.applicationContext
            if (!AccessibilityHelper.isEnabled(appCtx)) return
            runCatching {
                appCtx.startService(Intent(appCtx, TaskRemovalWatcherService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, TaskRemovalWatcherService::class.java)
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!AccessibilityHelper.isEnabled(applicationContext)) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // NEVER tear the shield down while a focus session is still running: swiping cards
        // (ours or another app's) from Recents must not silently kill an active timer/shield.
        if (FocusSessionStore.getSnapshot(applicationContext).isActive) {
            return
        }
        AppBlockerService.requestDisableSelf(applicationContext)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

/**
 * Privacy-preserving foreground-package Focus Shield AccessibilityService.
 * Strictly sets `canRetrieveWindowContent="false"` in XML — never reads text,
 * passwords, banking details, notifications, or screen hierarchy.
 */
class AppBlockerService : AccessibilityService() {

    companion object {
        private const val LIFECYCLE_PREFS = "smart_focus_a11y_lifecycle"
        private const val KEY_ARM_AUTO_DISABLE = "arm_auto_disable_on_task_remove"

        /**
         * Tracks whether Android actually has a live bound instance of AppBlockerService.
         * Detects OEM battery-killer "zombie" states where Settings.Secure still says enabled
         * even though Xiaomi/Realme/Vivo/Oppo killed the service process in the background.
         */
        @Volatile
        var isLiveConnected: Boolean = false
            private set

        @Volatile
        var lastEventRealtimeMs: Long = 0L
            private set

        @Volatile
        private var activeInstance: WeakReference<AppBlockerService>? = null

        @Volatile
        private var hasObservedAppTask: Boolean = false

        @Volatile
        private var lastForegroundRealtimeMs: Long = 0L

        /** Last window package observed by the accessibility service (read by the focus watchdog). */
        @Volatile
        var lastObservedWindowPackage: String = ""

        @Volatile
        private var serviceConnectedRealtimeMs: Long = 0L

        private fun setAutoDisableArmed(context: Context, armed: Boolean) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(LIFECYCLE_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_ARM_AUTO_DISABLE, armed)
                    .apply()
            }
        }

        private fun isAutoDisableArmed(context: Context): Boolean = runCatching {
            context.applicationContext
                .getSharedPreferences(LIFECYCLE_PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ARM_AUTO_DISABLE, false)
        }.getOrDefault(false)

        /**
         * Called from [MainActivity.onResume] so we arm the auto-disable-on-Recents-swipe watcher
         * whenever Accessibility Shield is active.
         */
        fun notifyMainActivityForeground(context: Context) {
            val appCtx = context.applicationContext
            hasObservedAppTask = true
            lastForegroundRealtimeMs = SystemClock.elapsedRealtime()
            if (AccessibilityHelper.isEnabled(appCtx)) {
                setAutoDisableArmed(appCtx, true)
                TaskRemovalWatcherService.ensureStarted(appCtx)
            } else {
                setAutoDisableArmed(appCtx, false)
                TaskRemovalWatcherService.stop(appCtx)
            }
        }

        /**
         * Turns OFF this AccessibilityService in Android Settings via the official API 24+
         * [AccessibilityService.disableSelf] call (Display Over Other Apps stays untouched).
         */
        fun requestDisableSelf(context: Context? = null): Boolean {
            val inst = activeInstance?.get()
            val ctx = context?.applicationContext ?: inst?.applicationContext
            hasObservedAppTask = false
            if (inst == null) {
                // Service is temporarily unbound: keep auto-disable armed only if Accessibility is
                // still enabled in Android Settings so onServiceConnected() calls disableSelf() on rebind.
                if (ctx != null) {
                    if (AccessibilityHelper.isEnabled(ctx)) {
                        setAutoDisableArmed(ctx, true)
                    } else {
                        setAutoDisableArmed(ctx, false)
                        TaskRemovalWatcherService.stop(ctx)
                    }
                }
                return false
            }
            val disabled = runCatching {
                isLiveConnected = false
                inst.lastBlockedPackage = null
                inst.disableSelf()
                true
            }.getOrDefault(false)
            if (ctx != null && disabled) {
                setAutoDisableArmed(ctx, false)
                TaskRemovalWatcherService.stop(ctx)
            }
            return disabled
        }

        internal fun hasNoAppTasksInRecents(context: Context): Boolean? = runCatching {
            val am = context.getSystemService(ACTIVITY_SERVICE) as? ActivityManager ?: return null
            am.appTasks.isEmpty()
        }.getOrNull()

        private val transientOverlayClassMarkers = listOf(
            "Toast\$TN",
            "PopupWindow\$PopupDecorView",
            "VolumeDialog",
            "MiuiVolume",
            "InputMethod",
            "Autofill",
            "FloatingToolbar",
            "Magnifier",
            "Screenshot",
            "EdgePanel",
            "SmartSidebar",
            "QuickBall",
            "NavigationBar",
            "StatusBar"
        )
    }

    private var lastBlockedPackage: String? = null
    private var lastBlockedRealtimeMs: Long = 0L
    private var lastTimerSnapRealtimeMs: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = WeakReference(this)
        isLiveConnected = true
        val nowRt = SystemClock.elapsedRealtime()
        lastEventRealtimeMs = nowRt
        serviceConnectedRealtimeMs = nowRt
        AccessibilityHelper.invalidateAllowlistCache()
        lastBlockedPackage = null
        lastBlockedRealtimeMs = 0L
        lastTimerSnapRealtimeMs = 0L

        if (MainActivity.isForeground) {
            hasObservedAppTask = true
            setAutoDisableArmed(this, true)
            TaskRemovalWatcherService.ensureStarted(this)
        } else if (isAutoDisableArmed(this) && !FocusSessionStore.isPermissionSetupInProgress()) {
            // If an OEM killed & rebound the process right after the user swiped the app from Recents,
            // confirm briefly that no app task remains in Recents and turn Accessibility OFF cleanly.
            // An ACTIVE focus session is exempt — the shield must survive Recents swipes.
            mainHandler.postDelayed({
                if (!MainActivity.isForeground &&
                    !FocusBlockActivity.isForeground &&
                    !FocusSessionStore.isPermissionSetupInProgress() &&
                    !FocusSessionStore.getSnapshot(this).isActive &&
                    isAutoDisableArmed(this) &&
                    hasNoAppTasksInRecents(this) == true
                ) {
                    requestDisableSelf(this)
                }
            }, 800L)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Recents swipe while a session is running must not disable the shield —
        // the focus session (timer + blocking) keeps protecting until it ends.
        if (FocusSessionStore.getSnapshot(this).isActive) return
        requestDisableSelf(this)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance?.get() === this) activeInstance = null
        mainHandler.removeCallbacksAndMessages(null)
        isLiveConnected = false
        lastBlockedPackage = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (activeInstance?.get() === this) activeInstance = null
        mainHandler.removeCallbacksAndMessages(null)
        isLiveConnected = false
        lastBlockedPackage = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // Never allow an OEM event quirk to crash and disconnect the AccessibilityService.
        runCatching { handleAccessibilityEvent(event) }
    }

    private fun handleAccessibilityEvent(event: AccessibilityEvent) {
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }

        val nowRt = SystemClock.elapsedRealtime()
        lastEventRealtimeMs = nowRt

        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) return

        val packageName = event.packageName?.toString()?.trim().orEmpty()
        if (packageName.isEmpty()) return
        lastObservedWindowPackage = packageName

        // Delayed-swipe safety net: even if Android stopped our non-foreground TaskRemovalWatcherService
        // while the app sat idle in the background, disable Accessibility the moment the user switches
        // windows after clearing Smart Focus AI from Recents.
        if (packageName != this.packageName &&
            !MainActivity.isForeground &&
            !FocusBlockActivity.isForeground &&
            !FocusSessionStore.isPermissionSetupInProgress() &&
            (nowRt - lastForegroundRealtimeMs) > 1_200L &&
            (nowRt - serviceConnectedRealtimeMs) > 2_500L
        ) {
            val noTasks = hasNoAppTasksInRecents(this)
            if (noTasks == false) {
                hasObservedAppTask = true
            } else if (noTasks == true &&
                (hasObservedAppTask || isAutoDisableArmed(this)) &&
                !FocusSessionStore.getSnapshot(this).isActive
            ) {
                // Only auto-disable OUTSIDE an active session. During a session the shield
                // must stay up no matter which cards the user clears from Recents.
                requestDisableSelf(this)
                return
            }
        }

        // Skip transient system overlays (toasts, tooltips, volume HUD, IME, edge panels, screenshots)
        val className = event.className?.toString().orEmpty()
        if (className.isNotEmpty() &&
            transientOverlayClassMarkers.any { marker -> className.contains(marker, ignoreCase = true) }
        ) {
            return
        }

        // Auto-complete cleanly if the session expired before the service timer ticked.
        val expiredSummary = FocusSessionStore.reconcileIfExpired(this)
        if (expiredSummary != null) {
            FocusOverlayLockManager.hideAll(this)
            FocusTimerService.showCompletionNotification(this, expiredSummary)
            SmartFocusWidgetProvider.refreshAll(this)
            lastBlockedPackage = null
            return
        }

        if (!FocusSessionStore.isFocusScreenLocked(this)) {
            lastBlockedPackage = null
            return
        }

        // Strict OEM Settings allowlist ONLY while user tapped our explicit permission setup flow
        // (closes loose `contains("settings")` third-party package bypass).
        if (FocusSessionStore.isPermissionSetupInProgress() &&
            PackageAllowlistPolicy.isOfficialSettingsPackage(packageName)
        ) {
            return
        }

        val snapshot = FocusSessionStore.getSnapshot(this)
        val action = AccessibilityHelper.evaluatePackageDuringFocus(
            context = this,
            packageName = packageName,
            className = className,
            blockMode = snapshot.blockMode
        )

        when (action) {
            PackageLockAction.ALLOW -> {
                if (packageName == this.packageName) {
                    lastBlockedPackage = null
                    if (MainActivity.isForeground || FocusBlockActivity.isForeground) {
                        FocusOverlayLockManager.hideAfterActivityDrawn(this, delayMs = 90L)
                    }
                } else if (!AccessibilityHelper.isSystemChromeOrIme(this, packageName)) {
                    // User entered an intentionally allowed external app (Phone, SMS, Contacts,
                    // Study Slot, or a study video/citation link launched from AI Tutor).
                    lastBlockedPackage = null
                    if (!FocusSessionStore.hasActiveAllowedExternalSession()) {
                        // Self-heal: the allowed-session flag was cleared while this app was still
                        // cold-starting (stale rescue) — re-establish it so the watchdog keeps the
                        // return pill instead of slamming the lock over the app the user opened.
                        FocusSessionStore.markAllowedExternalLaunch(packageName = packageName)
                    }
                    FocusSessionStore.markAllowedExternalAppArrived()
                    FocusOverlayLockManager.showAllowedAppReturnPill(this, snapshot)
                }
            }

            PackageLockAction.RETURN_TO_TIMER -> {
                if (FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 3_200L) &&
                    !PackageAllowlistPolicy.isRecentsWindow(packageName, className)
                ) {
                    return
                }
                lastBlockedPackage = null
                FocusSessionStore.clearAllowedExternalSession()
                if (AccessibilityHelper.hasOverlayPermission(this)) {
                    FocusOverlayLockManager.showFullScreenLock(this, snapshot)
                    return
                }
                if ((nowRt - lastTimerSnapRealtimeMs) < 1_200L) return
                lastTimerSnapRealtimeMs = nowRt
                if (PackageAllowlistPolicy.isRecentsWindow(packageName, className)) {
                    runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
                }
                FocusTimerService.bringFocusTimerToFront(this, "Focus")
            }

            PackageLockAction.BLOCK_WITH_SHIELD -> {
                if (FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 3_200L)) {
                    return
                }
                FocusSessionStore.clearAllowedExternalSession()
                val hasOverlay = AccessibilityHelper.hasOverlayPermission(this)
                if (lastBlockedPackage == packageName && (nowRt - lastBlockedRealtimeMs) < 1_600L) {
                    if (hasOverlay && !FocusOverlayLockManager.isFullScreenShowing) {
                        FocusOverlayLockManager.showFullScreenLock(this, snapshot, blockedPackage = packageName)
                    }
                    return
                }
                lastBlockedPackage = packageName
                lastBlockedRealtimeMs = nowRt

                val attemptCount = FocusSessionStore.recordBlockedAttempt(this, packageName)
                FocusTimerService.refreshNotificationIfRunning(this)
                SmartFocusWidgetProvider.refreshAll(this)
                if (hasOverlay) {
                    FocusOverlayLockManager.showFullScreenLock(
                        this,
                        FocusSessionStore.getSnapshot(this),
                        blockedPackage = packageName
                    )
                } else {
                    FocusTimerService.launchBlockShield(this, packageName, attemptCount)
                }
            }
        }
    }

    override fun onInterrupt() {
        lastBlockedPackage = null
    }
}
