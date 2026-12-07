package com.smartfocusai.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restores enabled daily focus reminders after device reboot or app update,
 * and completes any focus session whose wall-clock deadline elapsed while powered off.
 *
 * Intentionally does NOT start a foreground service from BOOT_COMPLETED to comply with
 * Android 14–15 background FGS start restrictions.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val prefs = context.getSharedPreferences(FocusSchedulePrefs.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(FocusSchedulePrefs.ENABLED, false)) {
            val hour = prefs.getInt(FocusSchedulePrefs.HOUR, 8).coerceIn(0, 23)
            val minute = prefs.getInt(FocusSchedulePrefs.MINUTE, 0).coerceIn(0, 59)
            scheduleDailyNotification(context, hour, minute)
        }

        // Restore individual per-task Routine reminders after reboot/update
        runCatching {
            val tasks = loadSavedRoutineTasks(context)
            RoutineTaskAlarmReceiver.syncAllTaskReminders(context, tasks)
        }
        SmartFocusWidgetProvider.refreshAll(context)

        val expiredSummary = if (action == Intent.ACTION_BOOT_COMPLETED) {
            FocusSessionStore.reanchorAfterReboot(context)
        } else {
            FocusSessionStore.reconcileIfExpired(context)
        }
        if (expiredSummary != null) {
            FocusTimerService.showCompletionNotification(context, expiredSummary)
        } else {
            val snapshot = FocusSessionStore.getSnapshot(context)
            if (snapshot.isActive && !snapshot.isPaused && snapshot.remainingMs > 0L) {
                FocusTimerService.scheduleCompletionAlarm(context, snapshot.remainingMs)
            }
        }
    }
}
