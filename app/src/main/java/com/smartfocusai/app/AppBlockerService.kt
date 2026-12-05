package com.smartfocusai.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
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

        val packageName = event.packageName?.toString()?.trim().orEmpty()
        if (packageName.isEmpty()) return

        // Skip transient overlays such as toasts, tooltips, and input-method windows.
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
            FocusTimerService.showCompletionNotification(this, expiredSummary)
            lastBlockedPackage = null
            return
        }

        if (!FocusSessionStore.shouldBlockAppsNow(this)) {
            lastBlockedPackage = null
            return
        }

        val blockMode = FocusSessionStore.getCurrentBlockMode(this)
        val action = AccessibilityHelper.evaluatePackageDuringFocus(
            context = this,
            packageName = packageName,
            className = className,
            blockMode = blockMode
        )

        val nowRt = SystemClock.elapsedRealtime()
        when (action) {
            PackageLockAction.ALLOW -> {
                // Reset debounce when user enters our app or an allowed app (Phone/SMS/Contacts/Slot)
                // so bouncing right back to a blocked app triggers immediately without a loophole.
                if (packageName != "com.android.systemui" && packageName != "android") {
                    lastBlockedPackage = null
                }
            }

            PackageLockAction.RETURN_TO_TIMER -> {
                // User pressed Home or opened Recents/Overview — snap directly back to Focus Timer!
                lastBlockedPackage = null
                if ((nowRt - lastTimerSnapRealtimeMs) < 350L) return
                lastTimerSnapRealtimeMs = nowRt
                FocusTimerService.bringFocusTimerToFront(this)
            }

            PackageLockAction.BLOCK_WITH_SHIELD -> {
                if (lastBlockedPackage == packageName && (nowRt - lastBlockedRealtimeMs) < 900L) {
                    return
                }
                lastBlockedPackage = packageName
                lastBlockedRealtimeMs = nowRt

                val attemptCount = FocusSessionStore.recordBlockedAttempt(this, packageName)
                FocusTimerService.refreshNotificationIfRunning(this)
                FocusTimerService.launchBlockShield(this, packageName, attemptCount)
            }
        }
    }

    override fun onInterrupt() {
        lastBlockedPackage = null
    }
}
