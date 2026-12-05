package com.smartfocusai.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

class AppBlockerService : AccessibilityService() {

    private var lastBlockedPackage: String? = null
    private var lastBlockedRealtimeMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityHelper.invalidateAllowlistCache()
        lastBlockedPackage = null
        lastBlockedRealtimeMs = 0L
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val packageName = event.packageName?.toString()?.trim().orEmpty()
        if (packageName.isEmpty()) return

        // Skip transient overlays such as toasts, tooltips, and input-method windows.
        val className = event.className?.toString().orEmpty()
        if (className.endsWith("Toast\$TN") ||
            className.contains("InputMethod", ignoreCase = true) ||
            className.endsWith("PopupWindow\$PopupDecorView")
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
        if (AccessibilityHelper.isPackageAllowedDuringFocus(this, packageName, blockMode)) {
            // Reset debounce when user leaves for Home or an allowed app so bouncing right
            // back to a blocked app triggers the shield immediately without a 1.4s loophole.
            if (packageName != this.packageName) {
                lastBlockedPackage = null
            }
            return
        }

        val nowRt = SystemClock.elapsedRealtime()
        if (lastBlockedPackage == packageName && (nowRt - lastBlockedRealtimeMs) < 1400L) {
            return
        }

        lastBlockedPackage = packageName
        lastBlockedRealtimeMs = nowRt

        val attemptCount = FocusSessionStore.recordBlockedAttempt(this, packageName)
        FocusTimerService.refreshNotificationIfRunning(this)

        val blockIntent = Intent(this, FocusBlockActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(FocusBlockActivity.EXTRA_BLOCKED_PACKAGE, packageName)
            putExtra(FocusBlockActivity.EXTRA_ATTEMPT_COUNT, attemptCount)
        }
        try {
            startActivity(blockIntent)
        } catch (_: Exception) {
        }
    }

    override fun onInterrupt() {
        lastBlockedPackage = null
    }
}
