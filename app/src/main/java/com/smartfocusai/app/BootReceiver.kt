package com.smartfocusai.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Re-arms the daily focus reminder after a device reboot or an app update.
 *
 * AlarmManager alarms are cleared on reboot (and on force-stop), so without
 * this receiver the "Daily Reminder Schedule" would silently stop working the
 * next time the phone restarts.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val prefs = context.getSharedPreferences(
            FocusSchedulePrefs.PREFS,
            Context.MODE_PRIVATE
        )

        if (!prefs.getBoolean(FocusSchedulePrefs.ENABLED, false)) {
            return
        }

        scheduleDailyNotification(
            context.applicationContext,
            prefs.getInt(FocusSchedulePrefs.HOUR, 8),
            prefs.getInt(FocusSchedulePrefs.MINUTE, 0)
        )
    }
}
