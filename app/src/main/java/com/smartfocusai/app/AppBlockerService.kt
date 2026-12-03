package com.smartfocusai.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

class AppBlockerService : AccessibilityService() {

    private var lastBlockedPackage: String? = null
    private var lastBlockedAtMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val packageName = event.packageName?.toString()?.trim().orEmpty()
        if (packageName.isEmpty()) return

        val prefs = getSharedPreferences(
            AccessibilityHelper.FOCUS_MODE_PREFS,
            Context.MODE_PRIVATE
        )

        val isSessionActive = prefs.getBoolean(
            AccessibilityHelper.KEY_SESSION_ACTIVE,
            false
        )
        val isPaused = prefs.getBoolean(
            AccessibilityHelper.KEY_SESSION_PAUSED,
            false
        )

        if (!isSessionActive || isPaused) {
            lastBlockedPackage = null
            return
        }

        val endMs = prefs.getLong(AccessibilityHelper.KEY_SESSION_END_MS, 0L)
        if (endMs <= System.currentTimeMillis()) {
            return
        }

        if (AccessibilityHelper.isPackageAllowedDuringFocus(this, packageName)) {
            return
        }

        val now = System.currentTimeMillis()
        if (lastBlockedPackage == packageName && (now - lastBlockedAtMs) < 1100L) {
            return
        }

        lastBlockedPackage = packageName
        lastBlockedAtMs = now

        val blockIntent = Intent(this, FocusBlockActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(FocusBlockActivity.EXTRA_BLOCKED_PACKAGE, packageName)
        }
        startActivity(blockIntent)
    }

    override fun onInterrupt() {
        lastBlockedPackage = null
    }
}
