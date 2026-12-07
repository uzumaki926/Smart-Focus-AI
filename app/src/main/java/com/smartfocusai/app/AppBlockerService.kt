package com.smartfocusai.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * Privacy-preserving foreground-package Focus Shield AccessibilityService.
 * Strictly sets `canRetrieveWindowContent="false"` in XML — never reads text,
 * passwords, banking details, notifications, or screen hierarchy.
 */
class AppBlockerService : AccessibilityService() {

    companion object {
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

    override fun onServiceConnected() {
        super.onServiceConnected()
        isLiveConnected = true
        lastEventRealtimeMs = SystemClock.elapsedRealtime()
        AccessibilityHelper.invalidateAllowlistCache()
        lastBlockedPackage = null
        lastBlockedRealtimeMs = 0L
        lastTimerSnapRealtimeMs = 0L
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isLiveConnected = false
        lastBlockedPackage = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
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
