package com.smartfocusai.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Backup Doze-resilient alarm receiver ensuring a running focus session completes and alerts
 * the user on time even if Handler.postDelayed() was deferred while the device slept.
 */
class FocusTimerCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val summary = FocusSessionStore.reconcileIfExpired(context)
        if (summary != null) {
            FocusSessionStore.clearAllowedExternalSession()
            FocusOverlayLockManager.hideAll(context)
            MainActivity.releaseScreenPinIfActive(forAllowedLaunch = false)
            FocusTimerService.showCompletionNotification(context, summary)
            context.applicationContext.stopService(
                Intent(context.applicationContext, FocusTimerService::class.java)
            )
            return
        }
        // If alarm delivered early, re-arm it so completion is never silently missed.
        val snap = FocusSessionStore.getSnapshot(context)
        if (snap.isActive && !snap.isPaused && snap.remainingMs > 0L) {
            FocusTimerService.scheduleCompletionAlarm(context, snap.remainingMs)
        }
    }
}
