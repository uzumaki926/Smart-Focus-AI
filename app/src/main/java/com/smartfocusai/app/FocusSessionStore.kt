package com.smartfocusai.app

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

enum class FocusBlockMode(val title: String, val subtitle: String) {
    ALLOWLIST_SLOTS("Study Slots", "Only your 6 allowed apps + AI Tutor"),
    DEEP_LOCK("Deep Lock", "Blocks all non-essential apps, including slots");

    companion object {
        fun fromStored(value: String?): FocusBlockMode =
            entries.firstOrNull { it.name == value } ?: ALLOWLIST_SLOTS
    }
}

data class FocusSessionRecord(
    val minutes: Int,
    val status: String,
    val timestamp: Long,
    val blockedAppsCount: Int,
    val blockedAttempts: Int = 0,
    val label: String = "Deep Study",
    val strictMode: Boolean = false,
    // The originally selected/planned duration, distinct from `minutes` (the actual credited
    // duration) when a session ends early. Defaults to `minutes` for callers/old stored JSON
    // that predate this field, meaning they render as planned == actual (a safe assumption for
    // every "Completed" record, which is the only status that existed before cancelSession() had
    // a reachable UI entry point).
    val plannedMinutes: Int = minutes
)

data class FocusCompletionSummary(
    val minutes: Int,
    val label: String,
    val blockedAppsCount: Int,
    val blockedAttempts: Int,
    val strictMode: Boolean,
    val todayFocusSeconds: Int,
    val todayCompletedSessions: Int,
    val currentStreakDays: Int
)

data class FocusSessionSnapshot(
    val isActive: Boolean,
    val isPaused: Boolean,
    val plannedSeconds: Int,
    val remainingSeconds: Int,
    val remainingMs: Long,
    val addedSeconds: Int,
    val selectedDurationMinutes: Int,
    val label: String,
    val blockMode: FocusBlockMode,
    val strictMode: Boolean,
    val blockingEnabled: Boolean,
    val blockedAppsCount: Int,
    val sessionBlockedAttempts: Int,
    val todayFocusSeconds: Int,
    val todayCompletedSessions: Int,
    val todayBlockedAttempts: Int,
    val totalCompletedSessions: Int,
    val totalBlockedAttempts: Int,
    val currentStreakDays: Int,
    val bestStreakDays: Int,
    val dailyGoalMinutes: Int,
    val completedBannerPending: Boolean,
    val lastCompletion: FocusCompletionSummary?
)

/**
 * Single source of truth for all Focus Timer state, statistics, streaks, and session logs.
 *
 * Uses monotonic elapsedRealtime alongside wall-clock end time so advancing the device
 * clock mid-session cannot bypass the focus timer or app blocker, while still reconciling
 * cleanly across device reboots.
 */
object FocusSessionStore {

    const val PREFS_NAME = "smart_focus_mode_state"
    private const val LEGACY_TIMER_PREFS = "focus_timer_state"
    private const val KEY_LEGACY_MIGRATED = "legacy_v1_timer_migrated"

    const val KEY_SESSION_ACTIVE = "focus_session_active"
    const val KEY_SESSION_PAUSED = "focus_session_paused"
    const val KEY_SELECTED_DURATION_MIN = "focus_selected_duration_min"
    const val KEY_PLANNED_SECONDS = "focus_planned_seconds"
    const val KEY_ADDED_SECONDS = "focus_added_seconds"
    const val KEY_ACCUMULATED_FOCUSED_SEC = "focus_accumulated_focused_sec"
    const val KEY_SEGMENT_START_REALTIME_MS = "focus_segment_start_realtime_ms"
    const val KEY_END_REALTIME_MS = "focus_session_end_realtime_ms"
    const val KEY_SESSION_END_MS = "focus_session_end_ms"
    const val KEY_PAUSED_REMAINING_SEC = "focus_paused_remaining_sec"

    const val KEY_SESSION_LABEL = "focus_session_label"
    const val KEY_BLOCK_MODE = "focus_block_mode"
    const val KEY_STRICT_MODE = "focus_strict_mode"
    const val KEY_BLOCKING_ENABLED = "focus_blocking_enabled"
    const val KEY_SCREEN_LOCK_ENABLED = "focus_screen_lock_enabled"
    const val KEY_SESSION_BLOCKED_APPS_COUNT = "focus_completed_last_blocked_count"
    const val KEY_SESSION_BLOCKED_ATTEMPTS = "focus_session_blocked_attempts"
    const val KEY_LAST_BLOCKED_PACKAGE = "focus_last_blocked_package"

    const val KEY_COMPLETED_BANNER_PENDING = "focus_completed_banner_pending"
    const val KEY_COMPLETED_LAST_MINUTES = "focus_completed_last_minutes"
    const val KEY_COMPLETED_LAST_LABEL = "focus_completed_last_label"
    const val KEY_COMPLETED_LAST_ATTEMPTS = "focus_completed_last_attempts"
    const val KEY_COMPLETED_LAST_STRICT = "focus_completed_last_strict"

    const val KEY_TODAY_FOCUS_DAY_KEY = "today_focus_day_key"
    const val KEY_TODAY_FOCUS_SECONDS = "today_focus_seconds"
    const val KEY_TODAY_COMPLETED_SESSIONS = "today_completed_sessions"
    const val KEY_TODAY_BLOCKED_ATTEMPTS = "today_blocked_attempts"

    const val KEY_TOTAL_COMPLETED_SESSIONS = "total_completed_sessions"
    const val KEY_TOTAL_BLOCKED_ATTEMPTS = "total_blocked_attempts"
    const val KEY_CURRENT_STREAK_DAYS = "current_streak_days"
    const val KEY_BEST_STREAK_DAYS = "best_streak_days"
    const val KEY_LAST_COMPLETED_DAY_KEY = "last_completed_day_key"
    const val KEY_DAILY_GOAL_MINUTES = "daily_goal_minutes"

    const val KEY_LOCAL_SESSION_LOGS = "local_focus_session_logs"

    /**
     * Incremented whenever the log list is cleared. Dashboard charts cache getSessionLogs()
     * behind remember() keys that clearSessionLogs() alone would never invalidate (streak and
     * all-time totals intentionally survive a clear), so composables use this revision too.
     */
    const val KEY_LOCAL_SESSION_LOGS_REV = "local_focus_session_logs_rev"

    private const val MAX_SESSION_LOGS = 200
    const val DEFAULT_LABEL = "Deep Study"
    const val DEFAULT_DURATION_MIN = 25
    const val DEFAULT_DAILY_GOAL_MIN = 60

    val presetLabels = listOf(
        "Deep Study",
        "Exam Prep",
        "Coding",
        "Reading",
        "Writing",
        "Revision"
    )

    val dailyGoalOptions = listOf(30, 60, 90, 120, 180)

    private val lock = Any()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun legacyPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(LEGACY_TIMER_PREFS, Context.MODE_PRIVATE)

    fun dayKey(wallMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = wallMs }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    internal fun previousDayKey(wallMs: Long): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = wallMs
            add(Calendar.DAY_OF_YEAR, -1)
        }
        return dayKey(cal.timeInMillis)
    }

    internal fun migrateLegacyIfNeeded(
        prefs: SharedPreferences,
        legacyPrefs: SharedPreferences?
    ) {
        if (legacyPrefs == null || prefs.getBoolean(KEY_LEGACY_MIGRATED, false)) return
        val legacyHistoryRaw = legacyPrefs.getString("focus_session_history", "[]")
        val legacyCompleted = try {
            val arr = JSONArray(legacyHistoryRaw ?: "[]")
            var count = 0
            for (i in 0 until arr.length()) {
                val status = arr.optJSONObject(i)?.optString("status", "") ?: ""
                if (status.equals("Completed", ignoreCase = true)) count++
            }
            count
        } catch (_: Exception) {
            0
        }
        val existingTotal = prefs.getInt(KEY_TOTAL_COMPLETED_SESSIONS, 0)
        prefs.edit()
            .putInt(KEY_TOTAL_COMPLETED_SESSIONS, maxOf(existingTotal, legacyCompleted))
            .putBoolean(KEY_LEGACY_MIGRATED, true)
            .apply()
    }

    internal fun refreshDailyRollover(
        prefs: SharedPreferences,
        nowWallMs: Long
    ) {
        val currentKey = dayKey(nowWallMs)
        // Default MUST be null so the very first day is actually persisted!
        val savedKey = prefs.getString(KEY_TODAY_FOCUS_DAY_KEY, null)
        if (savedKey != currentKey) {
            val editor = prefs.edit().putString(KEY_TODAY_FOCUS_DAY_KEY, currentKey)
            if (savedKey != null) {
                editor
                    .putInt(KEY_TODAY_FOCUS_SECONDS, 0)
                    .putInt(KEY_TODAY_COMPLETED_SESSIONS, 0)
                    .putInt(KEY_TODAY_BLOCKED_ATTEMPTS, 0)
            }
            editor.apply()
        }
    }

    internal fun computeRemainingMs(
        prefs: SharedPreferences,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): Long {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return 0L
        if (prefs.getBoolean(KEY_SESSION_PAUSED, false)) {
            return prefs.getInt(KEY_PAUSED_REMAINING_SEC, 0).coerceAtLeast(0) * 1000L
        }
        val startRt = prefs.getLong(KEY_SEGMENT_START_REALTIME_MS, 0L)
        val endRt = prefs.getLong(KEY_END_REALTIME_MS, 0L)
        if (startRt > 0L && endRt > 0L && nowRealtimeMs >= startRt) {
            return (endRt - nowRealtimeMs).coerceAtLeast(0L)
        }
        // Fallback after reboot (elapsedRealtime restarted from 0) or legacy prefs
        val endWall = prefs.getLong(KEY_SESSION_END_MS, 0L)
        return (endWall - nowWallMs).coerceAtLeast(0L)
    }

    internal fun msToRemainingSeconds(remMs: Long): Int {
        if (remMs <= 0L) return 0
        return ((remMs + 999L) / 1000L).toInt().coerceAtLeast(1)
    }

    fun startSession(
        context: Context,
        durationMinutes: Int,
        label: String = DEFAULT_LABEL,
        blockMode: FocusBlockMode = FocusBlockMode.ALLOWLIST_SLOTS,
        strictMode: Boolean = false,
        blockingEnabled: Boolean = true,
        blockedAppsCount: Int = 0,
        screenLockEnabled: Boolean = blockingEnabled
    ): FocusSessionSnapshot = startSession(
        prefs = prefs(context),
        legacyPrefs = legacyPrefs(context),
        durationMinutes = durationMinutes,
        label = label,
        blockMode = blockMode,
        strictMode = strictMode,
        blockingEnabled = blockingEnabled,
        blockedAppsCount = blockedAppsCount,
        screenLockEnabled = screenLockEnabled,
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun startSession(
        prefs: SharedPreferences,
        legacyPrefs: SharedPreferences? = null,
        durationMinutes: Int,
        label: String = DEFAULT_LABEL,
        blockMode: FocusBlockMode = FocusBlockMode.ALLOWLIST_SLOTS,
        strictMode: Boolean = false,
        blockingEnabled: Boolean = true,
        blockedAppsCount: Int = 0,
        screenLockEnabled: Boolean = blockingEnabled,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): FocusSessionSnapshot = synchronized(lock) {
        migrateLegacyIfNeeded(prefs, legacyPrefs)
        refreshDailyRollover(prefs, nowWallMs)

        val safeMin = durationMinutes.coerceIn(1, 360)
        val safeSeconds = safeMin * 60
        val cleanLabel = label.trim().ifBlank { DEFAULT_LABEL }.take(32)

        prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, true)
            .putBoolean(KEY_SESSION_PAUSED, false)
            .putInt(KEY_SELECTED_DURATION_MIN, safeMin)
            .putInt(KEY_PLANNED_SECONDS, safeSeconds)
            .putInt(KEY_ADDED_SECONDS, 0)
            .putInt(KEY_ACCUMULATED_FOCUSED_SEC, 0)
            .putLong(KEY_SEGMENT_START_REALTIME_MS, nowRealtimeMs)
            .putLong(KEY_END_REALTIME_MS, nowRealtimeMs + safeSeconds * 1000L)
            .putLong(KEY_SESSION_END_MS, nowWallMs + safeSeconds * 1000L)
            .putInt(KEY_PAUSED_REMAINING_SEC, safeSeconds)
            .putString(KEY_SESSION_LABEL, cleanLabel)
            .putString(KEY_BLOCK_MODE, blockMode.name)
            .putBoolean(KEY_STRICT_MODE, strictMode)
            .putBoolean(KEY_BLOCKING_ENABLED, blockingEnabled)
            .putBoolean(KEY_SCREEN_LOCK_ENABLED, screenLockEnabled)
            .putInt(KEY_SESSION_BLOCKED_APPS_COUNT, blockedAppsCount.coerceAtLeast(0))
            .putInt(KEY_SESSION_BLOCKED_ATTEMPTS, 0)
            .putBoolean(KEY_COMPLETED_BANNER_PENDING, false)
            .apply()

        readSnapshotLocked(prefs, nowWallMs, nowRealtimeMs)
    }

    fun pauseSession(context: Context): Boolean = pauseSession(
        prefs = prefs(context),
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun pauseSession(
        prefs: SharedPreferences,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): Boolean = synchronized(lock) {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return false
        if (prefs.getBoolean(KEY_SESSION_PAUSED, false)) return false
        if (prefs.getBoolean(KEY_STRICT_MODE, false)) return false

        val remMs = computeRemainingMs(prefs, nowWallMs, nowRealtimeMs)
        if (remMs <= 0L) {
            completeSessionLocked(prefs, nowWallMs)
            return false
        }

        val startRt = prefs.getLong(KEY_SEGMENT_START_REALTIME_MS, 0L)
        val segElapsed = if (startRt > 0L && nowRealtimeMs >= startRt) {
            ((nowRealtimeMs - startRt) / 1000L).toInt().coerceAtLeast(0)
        } else {
            0
        }
        val prevAcc = prefs.getInt(KEY_ACCUMULATED_FOCUSED_SEC, 0).coerceAtLeast(0)
        val remSec = msToRemainingSeconds(remMs)

        prefs.edit()
            .putBoolean(KEY_SESSION_PAUSED, true)
            .putInt(KEY_PAUSED_REMAINING_SEC, remSec)
            .putInt(KEY_ACCUMULATED_FOCUSED_SEC, prevAcc + segElapsed)
            .putLong(KEY_SEGMENT_START_REALTIME_MS, 0L)
            .putLong(KEY_END_REALTIME_MS, 0L)
            .putLong(KEY_SESSION_END_MS, 0L)
            .apply()
        true
    }

    fun resumeSession(context: Context): Int = resumeSession(
        prefs = prefs(context),
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun resumeSession(
        prefs: SharedPreferences,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): Int = synchronized(lock) {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return 0
        if (!prefs.getBoolean(KEY_SESSION_PAUSED, false)) {
            return msToRemainingSeconds(computeRemainingMs(prefs, nowWallMs, nowRealtimeMs))
        }
        val remSec = prefs.getInt(KEY_PAUSED_REMAINING_SEC, 60).coerceAtLeast(1)
        prefs.edit()
            .putBoolean(KEY_SESSION_PAUSED, false)
            .putLong(KEY_SEGMENT_START_REALTIME_MS, nowRealtimeMs)
            .putLong(KEY_END_REALTIME_MS, nowRealtimeMs + remSec * 1000L)
            .putLong(KEY_SESSION_END_MS, nowWallMs + remSec * 1000L)
            .apply()
        remSec
    }

    fun addExtraSeconds(context: Context, extraSeconds: Int): Boolean = addExtraSeconds(
        prefs = prefs(context),
        extraSeconds = extraSeconds,
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun addExtraSeconds(
        prefs: SharedPreferences,
        extraSeconds: Int,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): Boolean = synchronized(lock) {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return false
        if (extraSeconds <= 0) return false

        val oldPlanned = prefs.getInt(KEY_PLANNED_SECONDS, DEFAULT_DURATION_MIN * 60)
        val oldAdded = prefs.getInt(KEY_ADDED_SECONDS, 0)
        val newPlanned = oldPlanned + extraSeconds
        val newAdded = oldAdded + extraSeconds
        val isPaused = prefs.getBoolean(KEY_SESSION_PAUSED, false)

        val editor = prefs.edit()
            .putInt(KEY_PLANNED_SECONDS, newPlanned)
            .putInt(KEY_ADDED_SECONDS, newAdded)

        if (isPaused) {
            val rem = prefs.getInt(KEY_PAUSED_REMAINING_SEC, 0).coerceAtLeast(0) + extraSeconds
            editor.putInt(KEY_PAUSED_REMAINING_SEC, rem)
        } else {
            val currentEndRt = prefs.getLong(KEY_END_REALTIME_MS, nowRealtimeMs)
            val currentEndWall = prefs.getLong(KEY_SESSION_END_MS, nowWallMs)
            editor
                .putLong(KEY_END_REALTIME_MS, maxOf(currentEndRt, nowRealtimeMs) + extraSeconds * 1000L)
                .putLong(KEY_SESSION_END_MS, maxOf(currentEndWall, nowWallMs) + extraSeconds * 1000L)
        }
        editor.apply()
        true
    }

    fun completeSession(context: Context): FocusCompletionSummary? = completeSession(
        prefs = prefs(context),
        legacyPrefs = legacyPrefs(context),
        nowWallMs = System.currentTimeMillis()
    )

    internal fun completeSession(
        prefs: SharedPreferences,
        legacyPrefs: SharedPreferences? = null,
        nowWallMs: Long
    ): FocusCompletionSummary? = synchronized(lock) {
        migrateLegacyIfNeeded(prefs, legacyPrefs)
        completeSessionLocked(prefs, nowWallMs)
    }

    private fun completeSessionLocked(
        prefs: SharedPreferences,
        nowWallMs: Long
    ): FocusCompletionSummary? {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return null

        refreshDailyRollover(prefs, nowWallMs)

        val plannedSec = prefs.getInt(KEY_PLANNED_SECONDS, 60).coerceAtLeast(60)
        val totalMinutes = (plannedSec / 60).coerceAtLeast(1)
        val blockedCount = prefs.getInt(KEY_SESSION_BLOCKED_APPS_COUNT, 0).coerceAtLeast(0)
        val blockedAttempts = prefs.getInt(KEY_SESSION_BLOCKED_ATTEMPTS, 0).coerceAtLeast(0)
        val label = prefs.getString(KEY_SESSION_LABEL, DEFAULT_LABEL).orEmpty().ifBlank { DEFAULT_LABEL }
        val strict = prefs.getBoolean(KEY_STRICT_MODE, false)

        val newTodaySec = prefs.getInt(KEY_TODAY_FOCUS_SECONDS, 0).coerceAtLeast(0) + plannedSec
        val newTodaySessions = prefs.getInt(KEY_TODAY_COMPLETED_SESSIONS, 0).coerceAtLeast(0) + 1
        val newTotalSessions = prefs.getInt(KEY_TOTAL_COMPLETED_SESSIONS, 0).coerceAtLeast(0) + 1

        val todayKey = dayKey(nowWallMs)
        val yesterdayKey = previousDayKey(nowWallMs)
        val lastDayKey = prefs.getString(KEY_LAST_COMPLETED_DAY_KEY, null)
        val prevStreak = prefs.getInt(KEY_CURRENT_STREAK_DAYS, 0).coerceAtLeast(0)
        val newStreak = when (lastDayKey) {
            todayKey -> prevStreak.coerceAtLeast(1)
            yesterdayKey -> prevStreak + 1
            else -> 1
        }
        val newBestStreak = maxOf(prefs.getInt(KEY_BEST_STREAK_DAYS, 0), newStreak)

        val updatedLogsJson = buildAppendedLogsJson(
            existingJson = prefs.getString(KEY_LOCAL_SESSION_LOGS, "[]"),
            record = FocusSessionRecord(
                minutes = totalMinutes,
                status = "Completed",
                timestamp = nowWallMs,
                blockedAppsCount = blockedCount,
                blockedAttempts = blockedAttempts,
                label = label,
                strictMode = strict
            )
        )

        prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, false)
            .putBoolean(KEY_SESSION_PAUSED, false)
            .putLong(KEY_SEGMENT_START_REALTIME_MS, 0L)
            .putLong(KEY_END_REALTIME_MS, 0L)
            .putLong(KEY_SESSION_END_MS, 0L)
            .putInt(KEY_PAUSED_REMAINING_SEC, 0)
            .putInt(KEY_ACCUMULATED_FOCUSED_SEC, 0)
            .putInt(KEY_TODAY_FOCUS_SECONDS, newTodaySec)
            .putInt(KEY_TODAY_COMPLETED_SESSIONS, newTodaySessions)
            .putInt(KEY_TOTAL_COMPLETED_SESSIONS, newTotalSessions)
            .putInt(KEY_CURRENT_STREAK_DAYS, newStreak)
            .putInt(KEY_BEST_STREAK_DAYS, newBestStreak)
            .putString(KEY_LAST_COMPLETED_DAY_KEY, todayKey)
            .putBoolean(KEY_COMPLETED_BANNER_PENDING, true)
            .putInt(KEY_COMPLETED_LAST_MINUTES, totalMinutes)
            .putString(KEY_COMPLETED_LAST_LABEL, label)
            .putInt(KEY_COMPLETED_LAST_ATTEMPTS, blockedAttempts)
            .putBoolean(KEY_COMPLETED_LAST_STRICT, strict)
            .putString(KEY_LOCAL_SESSION_LOGS, updatedLogsJson)
            .apply()

        return FocusCompletionSummary(
            minutes = totalMinutes,
            label = label,
            blockedAppsCount = blockedCount,
            blockedAttempts = blockedAttempts,
            strictMode = strict,
            todayFocusSeconds = newTodaySec,
            todayCompletedSessions = newTodaySessions,
            currentStreakDays = newStreak
        )
    }

    fun cancelSession(context: Context): Int = cancelSession(
        prefs = prefs(context),
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    /**
     * Cancels the active or paused session idempotently.
     * Returns credited full minutes (0 if stopped under 60s).
     */
    internal fun cancelSession(
        prefs: SharedPreferences,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): Int = synchronized(lock) {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return 0

        refreshDailyRollover(prefs, nowWallMs)

        val plannedSec = prefs.getInt(KEY_PLANNED_SECONDS, 60).coerceAtLeast(1)
        val isPaused = prefs.getBoolean(KEY_SESSION_PAUSED, false)
        val accSec = prefs.getInt(KEY_ACCUMULATED_FOCUSED_SEC, 0).coerceAtLeast(0)
        val startRt = prefs.getLong(KEY_SEGMENT_START_REALTIME_MS, 0L)
        val liveSegSec = if (!isPaused && startRt > 0L && nowRealtimeMs >= startRt) {
            ((nowRealtimeMs - startRt) / 1000L).toInt().coerceAtLeast(0)
        } else if (!isPaused) {
            val remSec = msToRemainingSeconds(computeRemainingMs(prefs, nowWallMs, nowRealtimeMs))
            (plannedSec - accSec - remSec).coerceAtLeast(0)
        } else {
            0
        }

        val focusedSeconds = (accSec + liveSegSec).coerceIn(0, plannedSec)
        val creditedMinutes = focusedSeconds / 60

        val editor = prefs.edit()
            .putBoolean(KEY_SESSION_ACTIVE, false)
            .putBoolean(KEY_SESSION_PAUSED, false)
            .putLong(KEY_SEGMENT_START_REALTIME_MS, 0L)
            .putLong(KEY_END_REALTIME_MS, 0L)
            .putLong(KEY_SESSION_END_MS, 0L)
            .putInt(KEY_PAUSED_REMAINING_SEC, 0)
            .putInt(KEY_ACCUMULATED_FOCUSED_SEC, 0)
            .putBoolean(KEY_COMPLETED_BANNER_PENDING, false)

        if (creditedMinutes >= 1) {
            val prevTodaySec = prefs.getInt(KEY_TODAY_FOCUS_SECONDS, 0).coerceAtLeast(0)
            val blockedCount = prefs.getInt(KEY_SESSION_BLOCKED_APPS_COUNT, 0).coerceAtLeast(0)
            val blockedAttempts = prefs.getInt(KEY_SESSION_BLOCKED_ATTEMPTS, 0).coerceAtLeast(0)
            val label = prefs.getString(KEY_SESSION_LABEL, DEFAULT_LABEL).orEmpty().ifBlank { DEFAULT_LABEL }
            val strict = prefs.getBoolean(KEY_STRICT_MODE, false)

            val updatedLogsJson = buildAppendedLogsJson(
                existingJson = prefs.getString(KEY_LOCAL_SESSION_LOGS, "[]"),
                record = FocusSessionRecord(
                    minutes = creditedMinutes,
                    status = "Ended Early",
                    timestamp = nowWallMs,
                    blockedAppsCount = blockedCount,
                    blockedAttempts = blockedAttempts,
                    label = label,
                    strictMode = strict,
                    plannedMinutes = (plannedSec / 60).coerceAtLeast(creditedMinutes)
                )
            )
            editor
                .putInt(KEY_TODAY_FOCUS_SECONDS, prevTodaySec + creditedMinutes * 60)
                .putString(KEY_LOCAL_SESSION_LOGS, updatedLogsJson)
        }

        editor.apply()
        creditedMinutes
    }

    fun recordBlockedAttempt(context: Context, packageName: String): Int =
        recordBlockedAttempt(
            prefs = prefs(context),
            packageName = packageName,
            nowWallMs = System.currentTimeMillis()
        )

    internal fun recordBlockedAttempt(
        prefs: SharedPreferences,
        packageName: String,
        nowWallMs: Long
    ): Int = synchronized(lock) {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return 0
        if (prefs.getBoolean(KEY_SESSION_PAUSED, false)) return 0

        refreshDailyRollover(prefs, nowWallMs)

        val sessionCount = prefs.getInt(KEY_SESSION_BLOCKED_ATTEMPTS, 0).coerceAtLeast(0) + 1
        val todayCount = prefs.getInt(KEY_TODAY_BLOCKED_ATTEMPTS, 0).coerceAtLeast(0) + 1
        val totalCount = prefs.getInt(KEY_TOTAL_BLOCKED_ATTEMPTS, 0).coerceAtLeast(0) + 1

        prefs.edit()
            .putInt(KEY_SESSION_BLOCKED_ATTEMPTS, sessionCount)
            .putInt(KEY_TODAY_BLOCKED_ATTEMPTS, todayCount)
            .putInt(KEY_TOTAL_BLOCKED_ATTEMPTS, totalCount)
            .putString(KEY_LAST_BLOCKED_PACKAGE, packageName)
            .apply()

        sessionCount
    }

    fun reconcileIfExpired(context: Context): FocusCompletionSummary? = reconcileIfExpired(
        prefs = prefs(context),
        legacyPrefs = legacyPrefs(context),
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun reconcileIfExpired(
        prefs: SharedPreferences,
        legacyPrefs: SharedPreferences? = null,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): FocusCompletionSummary? = synchronized(lock) {
        migrateLegacyIfNeeded(prefs, legacyPrefs)
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return null
        if (prefs.getBoolean(KEY_SESSION_PAUSED, false)) return null
        val remMs = computeRemainingMs(prefs, nowWallMs, nowRealtimeMs)
        if (remMs <= 0L) {
            return completeSessionLocked(prefs, nowWallMs)
        }
        null
    }

    /**
     * Re-anchors monotonic elapsedRealtime deadlines from the persisted wall-clock end time
     * immediately after ACTION_BOOT_COMPLETED, since elapsedRealtime resets to 0 on reboot
     * (and could otherwise happen to exceed a small pre-reboot startRt).
     */
    fun reanchorAfterReboot(context: Context): FocusCompletionSummary? = reanchorAfterReboot(
        prefs = prefs(context),
        legacyPrefs = legacyPrefs(context),
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun reanchorAfterReboot(
        prefs: SharedPreferences,
        legacyPrefs: SharedPreferences? = null,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): FocusCompletionSummary? = synchronized(lock) {
        migrateLegacyIfNeeded(prefs, legacyPrefs)
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return null
        if (prefs.getBoolean(KEY_SESSION_PAUSED, false)) return null

        val plannedSec = prefs.getInt(KEY_PLANNED_SECONDS, 60).coerceAtLeast(1)
        val endWall = prefs.getLong(KEY_SESSION_END_MS, 0L)
        val remMs = (endWall - nowWallMs).coerceIn(0L, plannedSec * 1000L)
        if (remMs <= 0L) {
            return completeSessionLocked(prefs, nowWallMs)
        }
        val remSec = msToRemainingSeconds(remMs)
        val elapsedSec = (plannedSec - remSec).coerceIn(0, plannedSec)
        prefs.edit()
            .putInt(KEY_ACCUMULATED_FOCUSED_SEC, elapsedSec)
            .putLong(KEY_SEGMENT_START_REALTIME_MS, nowRealtimeMs)
            .putLong(KEY_END_REALTIME_MS, nowRealtimeMs + remMs)
            .apply()
        null
    }

    fun setDailyGoalMinutes(context: Context, minutes: Int) {
        prefs(context).edit()
            .putInt(KEY_DAILY_GOAL_MINUTES, minutes.coerceIn(10, 600))
            .apply()
    }

    fun savePreferencesSelection(
        context: Context,
        durationMinutes: Int,
        label: String,
        blockMode: FocusBlockMode,
        strictMode: Boolean
    ) {
        prefs(context).edit()
            .putInt(KEY_SELECTED_DURATION_MIN, durationMinutes.coerceIn(1, 360))
            .putString(KEY_SESSION_LABEL, label.trim().ifBlank { DEFAULT_LABEL }.take(32))
            .putString(KEY_BLOCK_MODE, blockMode.name)
            .putBoolean(KEY_STRICT_MODE, strictMode)
            .apply()
    }

    @Volatile
    private var lastAllowedLaunchRealtimeMs: Long = 0L

    @Volatile
    private var allowedLaunchGraceStartRealtimeMs: Long = 0L

    @Volatile
    private var allowedLaunchWallMs: Long = 0L

    @Volatile
    private var allowedExternalArrived: Boolean = false

    @Volatile
    private var allowedExternalSessionActive: Boolean = false

    @Volatile
    private var allowedExternalPackageName: String? = null

    @Volatile
    private var permissionSetupStartedRealtimeMs: Long = 0L

    /**
     * Marks an intentional launch of an allowed external app (Dialer, SMS, Contacts, Study Slot,
     * Camera/Document picker, or missing-permission setup) so MainActivity, AppBlockerService, and
     * FocusTimerService's watchdog do not immediately re-lock over the app while it is opening.
     */
    fun markAllowedExternalLaunch(
        nowRealtimeMs: Long = SystemClock.elapsedRealtime(),
        packageName: String? = null,
        isPermissionSetup: Boolean = false,
        nowWallMs: Long = System.currentTimeMillis()
    ) {
        lastAllowedLaunchRealtimeMs = nowRealtimeMs
        allowedLaunchGraceStartRealtimeMs = nowRealtimeMs
        allowedLaunchWallMs = nowWallMs
        allowedExternalArrived = false
        allowedExternalSessionActive = true
        allowedExternalPackageName = packageName?.takeIf { it.isNotBlank() }
        if (isPermissionSetup) {
            permissionSetupStartedRealtimeMs = nowRealtimeMs
        }
    }

    fun consumeAllowedExternalLaunch(
        windowMs: Long = 3_500L,
        nowRealtimeMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        val ts = lastAllowedLaunchRealtimeMs
        if (ts <= 0L) return false
        val valid = (nowRealtimeMs - ts) in 0L..windowMs
        lastAllowedLaunchRealtimeMs = 0L
        return valid
    }

    /**
     * Non-destructive transition grace window while an intentionally launched allowed app
     * (Phone, SMS, Contacts, or Study Slot app) is cold-starting. Cleared the
     * instant the target app arrives via [markAllowedExternalAppArrived] so pressing Home
     * afterwards still re-locks immediately with zero delay.
     */
    fun isAllowedLaunchInGraceWindow(
        windowMs: Long = 3_800L,
        nowRealtimeMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        if (!allowedExternalSessionActive || allowedExternalArrived) return false
        val ts = allowedLaunchGraceStartRealtimeMs
        if (ts <= 0L) return false
        return (nowRealtimeMs - ts) in 0L..windowMs
    }

    fun markAllowedExternalAppArrived() {
        allowedExternalArrived = true
        allowedLaunchGraceStartRealtimeMs = 0L
    }

    fun getAllowedLaunchWallMs(): Long = allowedLaunchWallMs

    fun getAllowedExternalPackageName(): String? =
        if (allowedExternalSessionActive) allowedExternalPackageName else null

    fun hasActiveAllowedExternalSession(): Boolean = allowedExternalSessionActive

    fun isPermissionSetupInProgress(
        windowMs: Long = 90_000L,
        nowRealtimeMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        val ts = permissionSetupStartedRealtimeMs
        if (ts <= 0L) return false
        val valid = (nowRealtimeMs - ts) in 0L..windowMs
        if (!valid) permissionSetupStartedRealtimeMs = 0L
        return valid
    }

    fun clearAllowedExternalSession() {
        lastAllowedLaunchRealtimeMs = 0L
        allowedLaunchGraceStartRealtimeMs = 0L
        allowedLaunchWallMs = 0L
        allowedExternalArrived = false
        allowedExternalSessionActive = false
        allowedExternalPackageName = null
        permissionSetupStartedRealtimeMs = 0L
    }

    fun registerListener(
        context: Context,
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(
        context: Context,
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }

    /** Screen lock is independent of the retired per-app blocking feature. */
    fun isFocusScreenLocked(context: Context): Boolean = isFocusScreenLocked(
        prefs = prefs(context),
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun isFocusScreenLocked(
        prefs: SharedPreferences,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): Boolean {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false) || prefs.getBoolean(KEY_SESSION_PAUSED, false)) return false
        // Older installations have no separate screen-lock key; preserve their prior behavior.
        val enabled = prefs.getBoolean(KEY_SCREEN_LOCK_ENABLED, prefs.getBoolean(KEY_BLOCKING_ENABLED, true))
        return enabled && computeRemainingMs(prefs, nowWallMs, nowRealtimeMs) > 0L
    }

    fun clearCompletedBanner(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_COMPLETED_BANNER_PENDING, false)
            .apply()
    }

    fun shouldBlockAppsNow(context: Context): Boolean = shouldBlockAppsNow(
        prefs = prefs(context),
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun shouldBlockAppsNow(
        prefs: SharedPreferences,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): Boolean {
        if (!prefs.getBoolean(KEY_SESSION_ACTIVE, false)) return false
        if (prefs.getBoolean(KEY_SESSION_PAUSED, false)) return false
        if (!prefs.getBoolean(KEY_BLOCKING_ENABLED, true)) return false
        return computeRemainingMs(prefs, nowWallMs, nowRealtimeMs) > 0L
    }

    fun getCurrentBlockMode(context: Context): FocusBlockMode =
        FocusBlockMode.fromStored(prefs(context).getString(KEY_BLOCK_MODE, null))

    fun getSnapshot(context: Context): FocusSessionSnapshot = getSnapshot(
        prefs = prefs(context),
        legacyPrefs = legacyPrefs(context),
        nowWallMs = System.currentTimeMillis(),
        nowRealtimeMs = SystemClock.elapsedRealtime()
    )

    internal fun getSnapshot(
        prefs: SharedPreferences,
        legacyPrefs: SharedPreferences? = null,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): FocusSessionSnapshot = synchronized(lock) {
        migrateLegacyIfNeeded(prefs, legacyPrefs)
        refreshDailyRollover(prefs, nowWallMs)
        readSnapshotLocked(prefs, nowWallMs, nowRealtimeMs)
    }

    private fun readSnapshotLocked(
        prefs: SharedPreferences,
        nowWallMs: Long,
        nowRealtimeMs: Long
    ): FocusSessionSnapshot {
        val isActive = prefs.getBoolean(KEY_SESSION_ACTIVE, false)
        val isPaused = isActive && prefs.getBoolean(KEY_SESSION_PAUSED, false)
        val selectedMin = prefs.getInt(KEY_SELECTED_DURATION_MIN, DEFAULT_DURATION_MIN).coerceIn(1, 360)
        val plannedSec = if (isActive) {
            prefs.getInt(KEY_PLANNED_SECONDS, selectedMin * 60).coerceAtLeast(60)
        } else {
            selectedMin * 60
        }
        val remMs = if (isActive) computeRemainingMs(prefs, nowWallMs, nowRealtimeMs) else plannedSec * 1000L
        val remSec = if (isActive) msToRemainingSeconds(remMs) else plannedSec

        val todayKey = dayKey(nowWallMs)
        val yesterdayKey = previousDayKey(nowWallMs)
        val lastCompletedDay = prefs.getString(KEY_LAST_COMPLETED_DAY_KEY, null)
        val storedStreak = prefs.getInt(KEY_CURRENT_STREAK_DAYS, 0).coerceAtLeast(0)
        val effectiveStreak = if (lastCompletedDay == todayKey || lastCompletedDay == yesterdayKey) {
            storedStreak
        } else {
            0
        }

        val todayFocusSec = prefs.getInt(KEY_TODAY_FOCUS_SECONDS, 0).coerceAtLeast(0)
        val todaySessions = prefs.getInt(KEY_TODAY_COMPLETED_SESSIONS, 0).coerceAtLeast(0)
        val pendingBanner = prefs.getBoolean(KEY_COMPLETED_BANNER_PENDING, false)

        val lastCompletion = if (pendingBanner) {
            FocusCompletionSummary(
                minutes = prefs.getInt(KEY_COMPLETED_LAST_MINUTES, selectedMin).coerceAtLeast(1),
                label = prefs.getString(KEY_COMPLETED_LAST_LABEL, DEFAULT_LABEL).orEmpty()
                    .ifBlank { DEFAULT_LABEL },
                blockedAppsCount = prefs.getInt(KEY_SESSION_BLOCKED_APPS_COUNT, 0).coerceAtLeast(0),
                blockedAttempts = prefs.getInt(KEY_COMPLETED_LAST_ATTEMPTS, 0).coerceAtLeast(0),
                strictMode = prefs.getBoolean(KEY_COMPLETED_LAST_STRICT, false),
                todayFocusSeconds = todayFocusSec,
                todayCompletedSessions = todaySessions,
                currentStreakDays = effectiveStreak
            )
        } else {
            null
        }

        return FocusSessionSnapshot(
            isActive = isActive,
            isPaused = isPaused,
            plannedSeconds = plannedSec,
            remainingSeconds = remSec,
            remainingMs = remMs,
            addedSeconds = prefs.getInt(KEY_ADDED_SECONDS, 0).coerceAtLeast(0),
            selectedDurationMinutes = selectedMin,
            label = prefs.getString(KEY_SESSION_LABEL, DEFAULT_LABEL).orEmpty().ifBlank { DEFAULT_LABEL },
            blockMode = FocusBlockMode.fromStored(prefs.getString(KEY_BLOCK_MODE, null)),
            strictMode = prefs.getBoolean(KEY_STRICT_MODE, false),
            blockingEnabled = prefs.getBoolean(KEY_BLOCKING_ENABLED, true),
            blockedAppsCount = prefs.getInt(KEY_SESSION_BLOCKED_APPS_COUNT, 0).coerceAtLeast(0),
            sessionBlockedAttempts = prefs.getInt(KEY_SESSION_BLOCKED_ATTEMPTS, 0).coerceAtLeast(0),
            todayFocusSeconds = todayFocusSec,
            todayCompletedSessions = todaySessions,
            todayBlockedAttempts = prefs.getInt(KEY_TODAY_BLOCKED_ATTEMPTS, 0).coerceAtLeast(0),
            totalCompletedSessions = prefs.getInt(KEY_TOTAL_COMPLETED_SESSIONS, 0).coerceAtLeast(0),
            totalBlockedAttempts = prefs.getInt(KEY_TOTAL_BLOCKED_ATTEMPTS, 0).coerceAtLeast(0),
            currentStreakDays = effectiveStreak,
            bestStreakDays = prefs.getInt(KEY_BEST_STREAK_DAYS, 0).coerceAtLeast(effectiveStreak),
            dailyGoalMinutes = prefs.getInt(KEY_DAILY_GOAL_MINUTES, DEFAULT_DAILY_GOAL_MIN).coerceIn(10, 600),
            completedBannerPending = pendingBanner,
            lastCompletion = lastCompletion
        )
    }

    fun getSessionLogs(context: Context): List<FocusSessionRecord> =
        parseSessionLogs(prefs(context).getString(KEY_LOCAL_SESSION_LOGS, "[]"))

    /** Monotonic log-list revision; bumps on clear. Safe to read as a remember() key. */
    fun localLogsRevision(context: Context): Int =
        prefs(context).getInt(KEY_LOCAL_SESSION_LOGS_REV, 0)

    fun clearSessionLogs(context: Context) {
        prefs(context).edit()
            .putString(KEY_LOCAL_SESSION_LOGS, "[]")
            .putInt(
                KEY_LOCAL_SESSION_LOGS_REV,
                prefs(context).getInt(KEY_LOCAL_SESSION_LOGS_REV, 0) + 1
            )
            .apply()
    }

    fun formatSessionLogsForCopy(context: Context): String {
        val logs = getSessionLogs(context)
        if (logs.isEmpty()) return "No focus sessions recorded yet."
        return logs.mapIndexed { idx, rec ->
            val shield = if (rec.blockedAttempts > 0) " · ${rec.blockedAttempts} blocked" else ""
            val strictTag = if (rec.strictMode) " [Strict]" else ""
            "${idx + 1}. ${rec.label} — ${rec.minutes} min (${rec.status}$strictTag)$shield"
        }.joinToString("\n")
    }

    internal fun buildAppendedLogsJson(
        existingJson: String?,
        record: FocusSessionRecord
    ): String {
        // If the stored history is unreadable, keep the raw payload instead of rewriting the
        // whole log with only the new record — one corrupt history must never be destroyed by
        // the next append (the new record is skipped only in this rare corrupt case; all other
        // session stats are still credited by the caller as before).
        if (!existingJson.isNullOrBlank()) {
            val rootParseOk = runCatching { JSONArray(existingJson) }.isSuccess
            if (!rootParseOk) return existingJson
        }
        val existing = parseSessionLogs(existingJson)
        val combined = (listOf(record) + existing).take(MAX_SESSION_LOGS)
        val arr = JSONArray()
        combined.forEach { item ->
            arr.put(
                JSONObject()
                    .put("minutes", item.minutes)
                    .put("status", item.status)
                    .put("timestamp", item.timestamp)
                    .put("blockedAppsCount", item.blockedAppsCount)
                    .put("blockedAttempts", item.blockedAttempts)
                    .put("label", item.label)
                    .put("strictMode", item.strictMode)
                    .put("plannedMinutes", item.plannedMinutes)
            )
        }
        return arr.toString()
    }

    internal fun parseSessionLogs(json: String?): List<FocusSessionRecord> {
        val result = mutableListOf<FocusSessionRecord>()
        try {
            val arr = JSONArray(json ?: "[]")
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val parsedMinutes = obj.optInt("minutes", 1).coerceAtLeast(1)
                result.add(
                    FocusSessionRecord(
                        minutes = parsedMinutes,
                        status = obj.optString("status", "Completed"),
                        timestamp = obj.optLong("timestamp", 0L),
                        blockedAppsCount = obj.optInt("blockedAppsCount", 0).coerceAtLeast(0),
                        blockedAttempts = obj.optInt("blockedAttempts", 0).coerceAtLeast(0),
                        label = obj.optString("label", DEFAULT_LABEL).ifBlank { DEFAULT_LABEL },
                        strictMode = obj.optBoolean("strictMode", false),
                        // Older stored records predate this field; default to `minutes` so they
                        // render as planned == actual rather than a misleading "0/X min".
                        plannedMinutes = obj.optInt("plannedMinutes", parsedMinutes).coerceAtLeast(parsedMinutes)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return result.sortedByDescending { it.timestamp }
    }
}
