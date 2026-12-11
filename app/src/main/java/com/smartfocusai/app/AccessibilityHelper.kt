package com.smartfocusai.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class FocusSessionRecord(
    val minutes: Int,
    val status: String,
    val timestamp: Long,
    val blockedAppsCount: Int
)

object AccessibilityHelper {

    const val FOCUS_MODE_PREFS = "smart_focus_mode_state"
    const val KEY_SESSION_ACTIVE = "focus_session_active"
    const val KEY_SESSION_PAUSED = "focus_session_paused"
    const val KEY_SELECTED_DURATION_MIN = "focus_selected_duration_min"
    const val KEY_SESSION_END_MS = "focus_session_end_ms"
    const val KEY_PAUSED_REMAINING_SEC = "focus_paused_remaining_sec"
    const val KEY_COMPLETED_BANNER_PENDING = "focus_completed_banner_pending"
    const val KEY_COMPLETED_LAST_MINUTES = "focus_completed_last_minutes"
    const val KEY_COMPLETED_LAST_BLOCKED_COUNT = "focus_completed_last_blocked_count"
    const val KEY_TODAY_FOCUS_SECONDS = "today_focus_seconds"
    const val KEY_TODAY_FOCUS_DAY_KEY = "today_focus_day_key"
    const val KEY_TODAY_COMPLETED_SESSIONS = "today_completed_sessions"
    const val KEY_LOCAL_SESSION_LOGS = "local_focus_session_logs"

    fun isEnabled(context: Context): Boolean {
        val expectedService = ComponentName(
            context,
            AppBlockerService::class.java
        )

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)

        return splitter.any { raw ->
            ComponentName.unflattenFromString(raw.trim()) == expectedService
        }
    }

    fun openSettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun todayDayKey(nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val year = cal.get(Calendar.YEAR)
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        return "$year-$dayOfYear"
    }

    private fun refreshDailyRollover(context: Context) {
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        val currentKey = todayDayKey()
        val savedKey = prefs.getString(KEY_TODAY_FOCUS_DAY_KEY, currentKey)
        if (savedKey != currentKey) {
            prefs.edit()
                .putString(KEY_TODAY_FOCUS_DAY_KEY, currentKey)
                .putInt(KEY_TODAY_FOCUS_SECONDS, 0)
                .putInt(KEY_TODAY_COMPLETED_SESSIONS, 0)
                .apply()
        }
    }

    fun getTodayFocusSeconds(context: Context): Int {
        refreshDailyRollover(context)
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_TODAY_FOCUS_SECONDS, 0).coerceAtLeast(0)
    }

    fun getTodayCompletedSessions(context: Context): Int {
        refreshDailyRollover(context)
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_TODAY_COMPLETED_SESSIONS, 0).coerceAtLeast(0)
    }

    fun getSlotPackages(context: Context): List<String> {
        val prefs = context.getSharedPreferences(
            FocusSchedulePrefs.PREFS,
            Context.MODE_PRIVATE
        )
        return (0 until 6).mapNotNull { index ->
            prefs.getStringSet("slot_$index", emptySet())
                ?.sorted()
                ?.firstOrNull()
                ?.takeIf { it.isNotBlank() }
        }.distinct()
    }

    fun isPackageAllowedDuringFocus(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return true
        if (packageName == context.packageName) return true
        if (packageName in getSlotPackages(context)) return true
        if (isSystemOrEssentialPackage(context, packageName)) return true
        return false
    }

    fun isSystemOrEssentialPackage(context: Context, packageName: String): Boolean {
        if (packageName == context.packageName) return true
        if (packageName == "com.android.settings") return true
        if (packageName == "com.google.android.permissioncontroller") return true
        if (packageName == "com.android.permissioncontroller") return true
        if (packageName == "com.android.systemui") return true

        val essentialPrefixes = listOf(
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.incallui",
            "com.google.android.incallui",
            "com.android.phone",
            "com.android.emergency",
            "com.google.android.apps.messaging",
            "com.android.mms"
        )
        if (essentialPrefixes.any { packageName.startsWith(it) }) {
            return true
        }

        val pm = context.packageManager
        val dialerIntent = Intent(Intent.ACTION_DIAL)
        val defaultDialer = dialerIntent.resolveActivity(pm)?.packageName
        if (defaultDialer == packageName) return true

        val emergencyIntent = Intent(Intent.ACTION_DIAL).apply {
            data = android.net.Uri.parse("tel:112")
        }
        val emergencyHandler = emergencyIntent.resolveActivity(pm)?.packageName
        if (emergencyHandler == packageName) return true

        // Bug fix: allow the default launcher (home screen) so users are not
        // trapped by the block screen when pressing Home during a session.
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val launcherHandler = homeIntent.resolveActivity(pm)?.packageName
        if (launcherHandler != null && launcherHandler == packageName) return true

        return false
    }

    fun startFocusSessionState(
        context: Context,
        durationMinutes: Int,
        remainingSeconds: Int,
        blockedAppsCount: Int
    ) {
        refreshDailyRollover(context)
        val now = System.currentTimeMillis()
        val safeRem = remainingSeconds.coerceAtLeast(1)
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, true)
            .putBoolean(KEY_SESSION_PAUSED, false)
            .putInt(KEY_SELECTED_DURATION_MIN, durationMinutes.coerceAtLeast(1))
            .putLong(KEY_SESSION_END_MS, now + safeRem * 1000L)
            .putInt(KEY_PAUSED_REMAINING_SEC, safeRem)
            .putBoolean(KEY_COMPLETED_BANNER_PENDING, false)
            .putInt(KEY_COMPLETED_LAST_BLOCKED_COUNT, blockedAppsCount.coerceAtLeast(0))
            .apply()
    }

    fun pauseFocusSessionState(context: Context) {
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return
        if (prefs.getBoolean(KEY_SESSION_PAUSED, false)) return

        val endMs = prefs.getLong(KEY_SESSION_END_MS, 0L)
        val remSec = ((endMs - System.currentTimeMillis()) / 1000L)
            .toInt()
            .coerceAtLeast(1)

        prefs.edit()
            .putBoolean(KEY_SESSION_PAUSED, true)
            .putInt(KEY_PAUSED_REMAINING_SEC, remSec)
            .putLong(KEY_SESSION_END_MS, 0L)
            .apply()
    }

    fun resumeFocusSessionState(context: Context): Int {
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        val remSec = prefs.getInt(KEY_PAUSED_REMAINING_SEC, 60).coerceAtLeast(1)
        val now = System.currentTimeMillis()
        prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, true)
            .putBoolean(KEY_SESSION_PAUSED, false)
            .putLong(KEY_SESSION_END_MS, now + remSec * 1000L)
            .apply()
        return remSec
    }

    fun addFocusSecondsToActiveSession(context: Context, extraSeconds: Int) {
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return
        val extraMin = (extraSeconds / 60).coerceAtLeast(1)
        val currentPlannedMin = prefs.getInt(KEY_SELECTED_DURATION_MIN, 1)
        val isPaused = prefs.getBoolean(KEY_SESSION_PAUSED, false)

        if (isPaused) {
            val rem = prefs.getInt(KEY_PAUSED_REMAINING_SEC, 0) + extraSeconds
            prefs.edit()
                .putInt(KEY_PAUSED_REMAINING_SEC, rem)
                .putInt(KEY_SELECTED_DURATION_MIN, currentPlannedMin + extraMin)
                .apply()
        } else {
            val currentEnd = prefs.getLong(KEY_SESSION_END_MS, System.currentTimeMillis())
            val newEnd = maxOf(currentEnd, System.currentTimeMillis()) + extraSeconds * 1000L
            prefs.edit()
                .putLong(KEY_SESSION_END_MS, newEnd)
                .putInt(KEY_SELECTED_DURATION_MIN, currentPlannedMin + extraMin)
                .apply()
        }
    }

    fun getRemainingFocusSeconds(context: Context): Int {
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return 0
        if (prefs.getBoolean(KEY_SESSION_PAUSED, false)) {
            return prefs.getInt(KEY_PAUSED_REMAINING_SEC, 0).coerceAtLeast(0)
        }
        val endMs = prefs.getLong(KEY_SESSION_END_MS, 0L)
        return ((endMs - System.currentTimeMillis()) / 1000L)
            .toInt()
            .coerceAtLeast(0)
    }

    fun completeFocusSessionState(context: Context, completedMinutes: Int) {
        refreshDailyRollover(context)
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        val safeMin = completedMinutes.coerceAtLeast(1)
        val blockedCount = prefs.getInt(KEY_COMPLETED_LAST_BLOCKED_COUNT, 0)

        val prevTodaySec = prefs.getInt(KEY_TODAY_FOCUS_SECONDS, 0)
        val prevTodaySessions = prefs.getInt(KEY_TODAY_COMPLETED_SESSIONS, 0)

        appendLocalSessionRecord(
            context = context,
            record = FocusSessionRecord(
                minutes = safeMin,
                status = "Completed",
                timestamp = System.currentTimeMillis(),
                blockedAppsCount = blockedCount
            )
        )

        prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, false)
            .putBoolean(KEY_SESSION_PAUSED, false)
            .putLong(KEY_SESSION_END_MS, 0L)
            .putInt(KEY_PAUSED_REMAINING_SEC, 0)
            .putInt(KEY_TODAY_FOCUS_SECONDS, prevTodaySec + safeMin * 60)
            .putInt(KEY_TODAY_COMPLETED_SESSIONS, prevTodaySessions + 1)
            .putBoolean(KEY_COMPLETED_BANNER_PENDING, true)
            .putInt(KEY_COMPLETED_LAST_MINUTES, safeMin)
            .apply()
    }

    fun cancelFocusSessionState(context: Context, elapsedMinutes: Int) {
        refreshDailyRollover(context)
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        val safeMin = elapsedMinutes.coerceAtLeast(0)
        val blockedCount = prefs.getInt(KEY_COMPLETED_LAST_BLOCKED_COUNT, 0)
        val prevTodaySec = prefs.getInt(KEY_TODAY_FOCUS_SECONDS, 0)

        if (safeMin > 0) {
            appendLocalSessionRecord(
                context = context,
                record = FocusSessionRecord(
                    minutes = safeMin,
                    status = "Ended Early",
                    timestamp = System.currentTimeMillis(),
                    blockedAppsCount = blockedCount
                )
            )
        }

        prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, false)
            .putBoolean(KEY_SESSION_PAUSED, false)
            .putLong(KEY_SESSION_END_MS, 0L)
            .putInt(KEY_PAUSED_REMAINING_SEC, 0)
            .putInt(KEY_TODAY_FOCUS_SECONDS, prevTodaySec + safeMin * 60)
            .putBoolean(KEY_COMPLETED_BANNER_PENDING, false)
            .apply()
    }

    fun clearCompletedBanner(context: Context) {
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_COMPLETED_BANNER_PENDING, false).apply()
    }

    private fun appendLocalSessionRecord(context: Context, record: FocusSessionRecord) {
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString(KEY_LOCAL_SESSION_LOGS, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        val obj = JSONObject().apply {
            put("minutes", record.minutes)
            put("status", record.status)
            put("timestamp", record.timestamp)
            put("blockedAppsCount", record.blockedAppsCount)
        }
        arr.put(obj)
        prefs.edit().putString(KEY_LOCAL_SESSION_LOGS, arr.toString()).apply()
    }

    fun getLocalSessionLogs(context: Context): List<FocusSessionRecord> {
        val prefs = context.getSharedPreferences(FOCUS_MODE_PREFS, Context.MODE_PRIVATE)
        val list = mutableListOf<FocusSessionRecord>()
        try {
            val arr = JSONArray(prefs.getString(KEY_LOCAL_SESSION_LOGS, "[]"))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    FocusSessionRecord(
                        minutes = obj.optInt("minutes", 1).coerceAtLeast(1),
                        status = obj.optString("status", "Completed"),
                        timestamp = obj.optLong("timestamp", 0L),
                        blockedAppsCount = obj.optInt("blockedAppsCount", 0)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }
}
