package com.smartfocusai.app

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale

/**
 * Fires individual daily notifications for Routine tasks that have per-task reminders enabled,
 * with a direct 1-tap "Open Routine / Start Focus" action and automatic next-day rescheduling.
 */
class RoutineTaskAlarmReceiver : BroadcastReceiver() {

    companion object {
        const val CHANNEL_ID = "routine_task_reminders_channel"
        const val EXTRA_TASK_ID = "routine_task_id"
        const val EXTRA_TASK_TITLE = "routine_task_title"
        const val EXTRA_TASK_SECTION = "routine_task_section"
        const val EXTRA_TASK_TIME = "routine_task_time"
        const val EXTRA_TASK_MINUTES = "routine_task_minutes"
        private const val REQUEST_CODE_BASE = 71_000
        private const val REQUEST_CODE_SLOTS = 200_000
        private const val REQUEST_CODE_STRIDE = 4

        /** Base alarm request code for [taskId]. Reserves 4 disjoint IDs per slot (+0 alarm, +1 open, +2 startFocus, +3 notif). */
        internal fun requestCodeForTask(taskId: String): Int =
            REQUEST_CODE_BASE + ((taskId.hashCode() and 0x7FFF_FFFF) % REQUEST_CODE_SLOTS) * REQUEST_CODE_STRIDE

        internal fun contentRequestCodeForTask(taskId: String): Int = requestCodeForTask(taskId) + 1
        internal fun startFocusRequestCodeForTask(taskId: String): Int = requestCodeForTask(taskId) + 2
        /**
         * Full 32-bit hash instead of the shared alarm slot: notification IDs only need to be
         * distinct, and the widened space makes accidental overwrite between two tasks
         * astronomically unlikely (the old mod-200_000 scheme collided far more often).
         */
        internal fun notificationIdForTask(taskId: String): Int = taskId.hashCode()

        /** Parses common 12h ("06:30 AM", "7:00 PM") or 24h ("14:15") time strings into (hour24, minute). */
        internal fun parseTaskStartTime(raw: String): Pair<Int, Int>? {
            val startPart = raw
                .split(Regex("""\s*[-–—]\s*|\s+to\s+""", RegexOption.IGNORE_CASE), limit = 2)
                .firstOrNull()
                .orEmpty()
                .trim()
                .uppercase(Locale.US)
            if (startPart.isEmpty()) return null
            val m12 = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(AM|PM)$""").find(startPart)
            if (m12 != null) {
                val hRaw = m12.groupValues[1].toIntOrNull() ?: return null
                val min = (m12.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59)
                val amPm = m12.groupValues[3]
                if (hRaw !in 1..12) return null
                val h24 = when {
                    amPm == "AM" && hRaw == 12 -> 0
                    amPm == "PM" && hRaw == 12 -> 12
                    amPm == "PM" -> hRaw + 12
                    else -> hRaw
                }
                return h24 to min
            }
            val m24 = Regex("""^(\d{1,2}):(\d{2})$""").find(startPart)
            if (m24 != null) {
                val h = m24.groupValues[1].toIntOrNull() ?: return null
                val min = m24.groupValues[2].toIntOrNull() ?: return null
                if (h in 0..23 && min in 0..59) return h to min
            }
            return null
        }

        fun scheduleTaskReminder(context: Context, task: RoutineTask): Boolean {
            if (!task.reminderEnabled) {
                cancelTaskReminder(context, task.id)
                return false
            }
            if (task.dateKey.isNotBlank()) {
                // One-shot dated reminder: never ring before or after its day.
                val target = runCatching { LocalDate.parse(task.dateKey) }.getOrNull()
                if (target == null || target.isBefore(LocalDate.now())) {
                    cancelTaskReminder(context, task.id)
                    return false
                }
            }
            val parsed = parseTaskStartTime(task.timeLabel) ?: return false
            val (hour24, minute) = parsed
            return scheduleAtTime(
                context = context,
                taskId = task.id,
                title = task.title,
                section = task.section,
                timeLabel = task.timeLabel,
                durationMinutes = task.durationMinutes,
                hour24 = hour24,
                minute = minute,
                dateKey = task.dateKey
            )
        }

        @SuppressLint("MissingPermission")
        /**
         * Schedules the alarm.
         * - [dateKey] blank → daily: rings today at the time, or tomorrow if that moment already passed.
         * - [dateKey] set ("yyyy-MM-dd") → one-shot on exactly that date; returns false (no alarm)
         *   if that moment has already passed — dated reminders never roll over to the next day.
         */
        private fun scheduleAtTime(
            context: Context,
            taskId: String,
            title: String,
            section: String,
            timeLabel: String,
            durationMinutes: Int,
            hour24: Int,
            minute: Int,
            dateKey: String = ""
        ): Boolean {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
            val pi = buildPendingIntent(
                context = context,
                taskId = taskId,
                title = title,
                section = section,
                timeLabel = timeLabel,
                durationMinutes = durationMinutes
            )
            // Upgrade hygiene: drop any pre-data-URI alarm for this task so an app update
            // can't leave a duplicate that rings alongside the newly scheduled one.
            cancelAlarmVariant(context, taskId, withData = false)
            val cal = Calendar.getInstance()
            if (dateKey.isNotBlank()) {
                val parts = dateKey.split("-")
                val y = parts.getOrNull(0)?.toIntOrNull()
                val mo = parts.getOrNull(1)?.toIntOrNull()
                val d = parts.getOrNull(2)?.toIntOrNull()
                if (y == null || mo == null || d == null || mo !in 1..12 || d !in 1..31) return false
                cal.set(Calendar.YEAR, y)
                cal.set(Calendar.MONTH, mo - 1)
                cal.set(Calendar.DAY_OF_MONTH, d)
            }
            cal.set(Calendar.HOUR_OF_DAY, hour24.coerceIn(0, 23))
            cal.set(Calendar.MINUTE, minute.coerceIn(0, 59))
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis <= System.currentTimeMillis() + 5_000L) {
                if (dateKey.isNotBlank()) return false // dated time already passed — do not roll over
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            val trigger = cal.timeInMillis

            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            runCatching {
                if (canExact) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                }
            }.onFailure {
                runCatching { alarmManager.set(AlarmManager.RTC_WAKEUP, trigger, pi) }
            }
            return true
        }

        /** Intent identity for a task's alarm broadcast; [withData] selects the current
         *  data-URI scheme or the pre-upgrade no-data scheme. */
        private fun taskAlarmIntent(context: Context, taskId: String, withData: Boolean): Intent =
            Intent(context, RoutineTaskAlarmReceiver::class.java).apply {
                if (withData) data = Uri.parse("smartfocus://task/$taskId")
            }

        private fun cancelAlarmVariant(context: Context, taskId: String, withData: Boolean) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = PendingIntent.getBroadcast(
                context,
                requestCodeForTask(taskId),
                taskAlarmIntent(context, taskId, withData),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            runCatching { alarmManager.cancel(pi) }
            pi.cancel()
        }

        fun cancelTaskReminder(context: Context, taskId: String) {
            // Current data-URI identity, plus the pre-upgrade no-data identity so an app
            // update mid-schedule can never leave an uncancelable duplicate alarm behind.
            cancelAlarmVariant(context, taskId, withData = true)
            cancelAlarmVariant(context, taskId, withData = false)
        }

        fun syncAllTaskReminders(context: Context, tasks: List<RoutineTask>) {
            tasks.forEach { task ->
                if (task.reminderEnabled) {
                    scheduleTaskReminder(context, task)
                } else {
                    cancelTaskReminder(context, task.id)
                }
            }
        }

        private fun buildPendingIntent(
            context: Context,
            taskId: String,
            title: String,
            section: String,
            timeLabel: String,
            durationMinutes: Int
        ): PendingIntent {
            val intent = Intent(context, RoutineTaskAlarmReceiver::class.java).apply {
                // Data URI makes each task's PendingIntent unique even when two taskIds map
                // into the same request-code slot (extras are NOT part of PI identity).
                data = Uri.parse("smartfocus://task/$taskId")
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_TASK_TITLE, title)
                putExtra(EXTRA_TASK_SECTION, section)
                putExtra(EXTRA_TASK_TIME, timeLabel)
                putExtra(EXTRA_TASK_MINUTES, durationMinutes)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCodeForTask(taskId),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        /**
         * True only when the task still exists, its reminder toggle is enabled, and —
         * for dated one-shot tasks — today is actually the target day.
         */
        internal fun shouldDeliverTaskReminder(liveTask: RoutineTask?): Boolean {
            if (liveTask == null || !liveTask.reminderEnabled) return false
            if (liveTask.dateKey.isBlank()) return true
            return liveTask.dateKey == LocalDate.now().toString()
        }

        /** True on Android <12, or when exact alarm permission is allowed on Android 12+. */
        fun canScheduleExactAlarms(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
            return runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
        }

        /** Opens system Alarms & Reminders screen on Android 12+ so routine alarms fire right on time. */
        fun openExactAlarmSettings(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
            FocusSessionStore.markAllowedExternalLaunch(isPermissionSetup = true)
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.fromParts("package", context.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure {
                AccessibilityHelper.openAppInfoSettings(context)
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent?) {
        val taskId = intent?.getStringExtra(EXTRA_TASK_ID)?.takeIf { it.isNotBlank() } ?: return
        val title = intent.getStringExtra(EXTRA_TASK_TITLE).orEmpty().ifBlank { "Study Task" }
        val section = intent.getStringExtra(EXTRA_TASK_SECTION).orEmpty().ifBlank { "Routine" }
        val timeLabel = intent.getStringExtra(EXTRA_TASK_TIME).orEmpty()
        val duration = intent.getIntExtra(EXTRA_TASK_MINUTES, 25).coerceIn(5, 360)

        val savedTasks = loadSavedRoutineTasks(context)
        val liveTask = savedTasks.firstOrNull { it.id == taskId }
        if (!shouldDeliverTaskReminder(liveTask)) {
            cancelTaskReminder(context, taskId)
            return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Routine Task Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Scheduled reminders for individual daily study routine tasks"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)

        if (FocusTimerService.canPostNotifications(context)) {
            val notifId = notificationIdForTask(taskId)
            val openFocus = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                // Distinct data keeps the two action PendingIntents unique across taskIds
                // that share a request-code slot (extras alone don't distinguish PIs).
                data = Uri.parse("smartfocus://task/$taskId/start-focus")
                putExtra("open_tab", "Focus")
                putExtra("preset_duration", duration)
                putExtra("preset_label", title)
            }
            val startFocusPi = PendingIntent.getActivity(
                context,
                startFocusRequestCodeForTask(taskId),
                openFocus,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val openRoutine = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                data = Uri.parse("smartfocus://task/$taskId/open-routine")
                putExtra("open_tab", "Routine")
            }
            val contentPi = PendingIntent.getActivity(
                context,
                contentRequestCodeForTask(taskId),
                openRoutine,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val body = buildString {
                append(section)
                if (timeLabel.isNotBlank()) append(" · $timeLabel")
                append(" · ${duration}m focus block")
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_focus)
                .setColor(0xFF1B6B5C.toInt())
                .setContentTitle("Time for: $title")
                .setContentText(body)
                .setContentIntent(contentPi)
                .addAction(0, "Start ${duration}m Focus", startFocusPi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .build()

            manager.notify(notifId, notification)
        }

            // Re-schedule for tomorrow if still enabled — daily tasks only.
            // Dated tasks are one-shot: rescheduling them here would silently turn them
            // into an everyday alarm, so they are never rolled over.
            if (liveTask != null && liveTask.dateKey.isBlank()) {
                val effectiveTime = liveTask.timeLabel.ifBlank { timeLabel }
                val parsed = parseTaskStartTime(effectiveTime) ?: return
                scheduleAtTime(
                    context = context,
                    taskId = taskId,
                    title = liveTask.title,
                    section = liveTask.section,
                    timeLabel = effectiveTime,
                    durationMinutes = liveTask.durationMinutes,
                    hour24 = parsed.first,
                    minute = parsed.second
                )
            }
        }
}
