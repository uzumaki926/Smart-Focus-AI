package com.smartfocusai.app

import android.accessibilityservice.AccessibilityService
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

class AppBlockerService : AccessibilityService() {

    private var lastBlockedPackage: String? = null
    private var lastBlockedRealtimeMs: Long = 0L
    private var lastTimerSnapRealtimeMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityHelper.invalidateAllowlistCache()
        lastBlockedPackage = null
        lastBlockedRealtimeMs = 0L
        lastTimerSnapRealtimeMs = 0L
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }

        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) return

        val packageName = event.packageName?.toString()?.trim().orEmpty()
        if (packageName.isEmpty()) return

        // Skip transient overlays such as toasts, tooltips, volume HUD, and input-method windows.
        val className = event.className?.toString().orEmpty()
        if (className.endsWith("Toast\$TN") ||
            className.contains("InputMethod", ignoreCase = true) ||
            className.endsWith("PopupWindow\$PopupDecorView") ||
            className.contains("VolumeDialog", ignoreCase = true)
        ) {
            return
        }

        // Auto-complete cleanly if the session expired before the service timer ticked.
        val expiredSummary = FocusSessionStore.reconcileIfExpired(this)
        if (expiredSummary != null) {
            FocusOverlayLockManager.hideAll(this)
            FocusTimerService.showCompletionNotification(this, expiredSummary)
            lastBlockedPackage = null
            return
        }

        if (!FocusSessionStore.isFocusScreenLocked(this)) {
            lastBlockedPackage = null
            return
        }

        // Allow Android Settings temporarily ONLY while user explicitly tapped our setup button
        // to grant a missing lock permission (Overlay / Usage Access).
        if (FocusSessionStore.isPermissionSetupInProgress() &&
            (packageName == "com.android.settings" || packageName.contains("settings", ignoreCase = true))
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

        val nowRt = SystemClock.elapsedRealtime()
        when (action) {
            PackageLockAction.ALLOW -> {
                if (packageName == this.packageName) {
                    lastBlockedPackage = null
                    if (MainActivity.isForeground || FocusBlockActivity.isForeground) {
                        FocusOverlayLockManager.hideAfterActivityDrawn(this, delayMs = 90L)
                    }
                } else if (!AccessibilityHelper.isSystemChromeOrIme(this, packageName)) {
                    // User entered an allowed external app (Phone, SMS, Contacts, or Study Slot)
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
                if ((nowRt - lastTimerSnapRealtimeMs) < 1_400L) return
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
                if (lastBlockedPackage == packageName && (nowRt - lastBlockedRealtimeMs) < 1_800L) {
                    if (hasOverlay && !FocusOverlayLockManager.isFullScreenShowing) {
                        FocusOverlayLockManager.showFullScreenLock(this, snapshot, blockedPackage = packageName)
                    }
                    return
                }
                lastBlockedPackage = packageName
                lastBlockedRealtimeMs = nowRt

                val attemptCount = FocusSessionStore.recordBlockedAttempt(this, packageName)
                FocusTimerService.refreshNotificationIfRunning(this)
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
        // Nothing to release.
    }
}
