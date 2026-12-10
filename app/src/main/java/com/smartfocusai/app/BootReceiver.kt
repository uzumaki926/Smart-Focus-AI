package com.smartfocusai.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restores enabled daily focus reminders after device reboot, app update, or the device clock/
 * timezone changing, and completes any focus session whose wall-clock deadline elapsed while
 * powered off.
 *
 * All exact alarms (daily reminder, per-task routine reminders, session completion) are scheduled
 * against wall-clock time. A manual clock edit or a timezone change (e.g. travel) leaves any
 * already-scheduled alarm firing at the wrong local time until something recomputes it - which
 * previously only happened on BOOT_COMPLETED/MY_PACKAGE_REPLACED. ACTION_TIME_CHANGED and
 * ACTION_TIMEZONE_CHANGED are both on Android's manifest-broadcast-exception allowlist, so a
 * normal manifest-declared receiver still works for them on Android 8+.
 *
 * Intentionally does NOT start a foreground service from BOOT_COMPLETED to comply with
 * Android 14–15 background FGS start restrictions.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) {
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
