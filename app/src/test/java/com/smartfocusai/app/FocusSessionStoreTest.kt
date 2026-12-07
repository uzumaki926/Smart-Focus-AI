package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class FocusSessionStoreTest {

    private fun wallTime(year: Int, month1Based: Int, day: Int, hour: Int = 10, min: Int = 0): Long {
        return Calendar.getInstance().apply {
            set(year, month1Based - 1, day, hour, min, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun startAndCompleteUpdatesStatsStreakBannerAndIsIdempotent() {
        val prefs = InMemorySharedPreferences()
        val t0 = wallTime(2026, 12, 5, 9, 0)
        val rt0 = 100_000L

        FocusSessionStore.startSession(
            prefs = prefs,
            durationMinutes = 25,
            label = "Exam Prep",
            blockMode = FocusBlockMode.ALLOWLIST_SLOTS,
            strictMode = false,
            blockingEnabled = true,
            blockedAppsCount = 12,
            nowWallMs = t0,
            nowRealtimeMs = rt0
        )

        FocusSessionStore.recordBlockedAttempt(prefs, "com.instagram.android", t0 + 30_000L)
        FocusSessionStore.recordBlockedAttempt(prefs, "com.google.android.youtube", t0 + 60_000L)

        val summary = FocusSessionStore.completeSession(prefs, nowWallMs = t0 + 25 * 60_000L)
        assertNotNull(summary)
        assertEquals(25, summary!!.minutes)
        assertEquals("Exam Prep", summary.label)
        assertEquals(2, summary.blockedAttempts)
        assertEquals(1, summary.todayCompletedSessions)
        assertEquals(1, summary.currentStreakDays)

        // Second call must be a no-op (prevents double counting when alarm + handler race)
        assertNull(FocusSessionStore.completeSession(prefs, nowWallMs = t0 + 25 * 60_000L))

        val snap = FocusSessionStore.getSnapshot(prefs, nowWallMs = t0 + 25 * 60_000L, nowRealtimeMs = rt0 + 25 * 60_000L)
        assertFalse(snap.isActive)
        assertTrue(snap.completedBannerPending)
        assertEquals(25 * 60, snap.todayFocusSeconds)
        assertEquals(1, snap.todayCompletedSessions)
        assertEquals(1, snap.totalCompletedSessions)
        assertEquals(2, snap.todayBlockedAttempts)
        assertEquals(2, snap.totalBlockedAttempts)
    }

    @Test
    fun pauseAndResumeDoNotInflateCompletedSessionsOrOverwritePlannedDuration() {
        val prefs = InMemorySharedPreferences()
        val t0 = wallTime(2026, 12, 5, 10, 0)
        val rt0 = 50_000L

        FocusSessionStore.startSession(
            prefs = prefs,
            durationMinutes = 30,
            nowWallMs = t0,
            nowRealtimeMs = rt0
        )

        // Focus for 10 minutes, then pause
        assertTrue(FocusSessionStore.pauseSession(prefs, t0 + 600_000L, rt0 + 600_000L))
        val pausedSnap = FocusSessionStore.getSnapshot(prefs, nowWallMs = t0 + 600_000L, nowRealtimeMs = rt0 + 600_000L)
        assertTrue(pausedSnap.isActive)
        assertTrue(pausedSnap.isPaused)
        assertEquals(0, pausedSnap.totalCompletedSessions)
        assertEquals(0, pausedSnap.todayCompletedSessions)
        assertEquals(20 * 60, pausedSnap.remainingSeconds)
        assertEquals(30 * 60, pausedSnap.plannedSeconds)
        assertFalse(FocusSessionStore.shouldBlockAppsNow(prefs, t0 + 600_000L, rt0 + 600_000L))

        // Resume 5 minutes later
        val resumedSec = FocusSessionStore.resumeSession(prefs, t0 + 900_000L, rt0 + 900_000L)
        assertEquals(20 * 60, resumedSec)
        assertTrue(FocusSessionStore.shouldBlockAppsNow(prefs, t0 + 901_000L, rt0 + 901_000L))

        // Complete the session -> full 30 minutes should be recorded, not just 20!
        val summary = FocusSessionStore.completeSession(prefs, nowWallMs = t0 + 2_100_000L)
        assertEquals(30, summary!!.minutes)
        assertEquals(1, FocusSessionStore.getSnapshot(prefs, nowWallMs = t0 + 2_100_000L, nowRealtimeMs = rt0 + 2_100_000L).totalCompletedSessions)
    }

    @Test
    fun cancelWhilePausedIsIdempotentAndDoesNotCreditSubMinuteSessions() {
        val prefs = InMemorySharedPreferences()
        val t0 = wallTime(2026, 12, 5, 11, 0)
        val rt0 = 10_000L

        // Cancel after 20 seconds -> 0 minutes credited, 0 logs
        FocusSessionStore.startSession(prefs = prefs, durationMinutes = 25, nowWallMs = t0, nowRealtimeMs = rt0)
        val creditedShort = FocusSessionStore.cancelSession(prefs, t0 + 20_000L, rt0 + 20_000L)
        assertEquals(0, creditedShort)
        assertEquals(0, FocusSessionStore.parseSessionLogs(prefs.getString(FocusSessionStore.KEY_LOCAL_SESSION_LOGS, "[]")).size)

        // Start, focus 6 min, pause, then cancel TWICE -> credits 6m once, 0 completed sessions
        FocusSessionStore.startSession(prefs = prefs, durationMinutes = 25, nowWallMs = t0 + 30_000L, nowRealtimeMs = rt0 + 30_000L)
        FocusSessionStore.pauseSession(prefs, t0 + 390_000L, rt0 + 390_000L)
        val firstCancel = FocusSessionStore.cancelSession(prefs, t0 + 400_000L, rt0 + 400_000L)
        val secondCancel = FocusSessionStore.cancelSession(prefs, t0 + 401_000L, rt0 + 401_000L)

        assertEquals(6, firstCancel)
        assertEquals(0, secondCancel)

        val snap = FocusSessionStore.getSnapshot(prefs, nowWallMs = t0 + 402_000L, nowRealtimeMs = rt0 + 402_000L)
        assertEquals(360, snap.todayFocusSeconds)
        assertEquals(0, snap.todayCompletedSessions)
        assertEquals(0, snap.totalCompletedSessions)
        assertEquals(1, FocusSessionStore.parseSessionLogs(prefs.getString(FocusSessionStore.KEY_LOCAL_SESSION_LOGS, "[]")).size)
    }

    @Test
    fun dailyRolloverResetsTodayCountersAcrossMidnightAndYearBoundary() {
        val prefs = InMemorySharedPreferences()
        val dec31 = wallTime(2026, 12, 31, 22, 0)
        val jan1 = wallTime(2027, 1, 1, 8, 0)
        val jan3 = wallTime(2027, 1, 3, 8, 0)

        FocusSessionStore.startSession(prefs = prefs, durationMinutes = 20, nowWallMs = dec31, nowRealtimeMs = 1_000L)
        FocusSessionStore.recordBlockedAttempt(prefs, "com.instagram.android", dec31 + 10_000L)
        FocusSessionStore.completeSession(prefs, nowWallMs = dec31 + 20 * 60_000L)

        // Verify day key WAS persisted on very first day (regression test for null default bug)
        assertEquals("2026-12-31", prefs.getString(FocusSessionStore.KEY_TODAY_FOCUS_DAY_KEY, null))

        // Next day (consecutive across year rollover): today counters reset, streak stays alive at 1
        val jan1Snap = FocusSessionStore.getSnapshot(prefs, nowWallMs = jan1, nowRealtimeMs = 2_000_000L)
        assertEquals(0, jan1Snap.todayFocusSeconds)
        assertEquals(0, jan1Snap.todayCompletedSessions)
        assertEquals(0, jan1Snap.todayBlockedAttempts)
        assertEquals(1, jan1Snap.totalCompletedSessions)
        assertEquals(1, jan1Snap.currentStreakDays)

        // Complete another session on Jan 1 -> streak increments to 2
        FocusSessionStore.startSession(prefs = prefs, durationMinutes = 15, nowWallMs = jan1, nowRealtimeMs = 2_000_000L)
        val jan1Summary = FocusSessionStore.completeSession(prefs, nowWallMs = jan1 + 15 * 60_000L)
        assertEquals(2, jan1Summary!!.currentStreakDays)

        // Skip Jan 2 -> on Jan 3 effective streak drops to 0 while bestStreak remains 2
        val jan3Snap = FocusSessionStore.getSnapshot(prefs, nowWallMs = jan3, nowRealtimeMs = 5_000_000L)
        assertEquals(0, jan3Snap.currentStreakDays)
        assertEquals(2, jan3Snap.bestStreakDays)
    }

    @Test
    fun monotonicClockPreventsWallClockJumpBypass() {
        val prefs = InMemorySharedPreferences()
        val t0 = wallTime(2026, 12, 5, 14, 0)
        val rt0 = 500_000L

        FocusSessionStore.startSession(prefs = prefs, durationMinutes = 30, nowWallMs = t0, nowRealtimeMs = rt0)

        // User sets system wall clock forward by 2 hours, while monotonic realtime only moved 10 seconds
        val tamperedWall = t0 + 2 * 60 * 60_000L
        val realRt = rt0 + 10_000L

        assertTrue(FocusSessionStore.shouldBlockAppsNow(prefs, tamperedWall, realRt))
        assertNull(FocusSessionStore.reconcileIfExpired(prefs, nowWallMs = tamperedWall, nowRealtimeMs = realRt))
        val remSec = FocusSessionStore.msToRemainingSeconds(
            FocusSessionStore.computeRemainingMs(prefs, tamperedWall, realRt)
        )
        assertEquals(30 * 60 - 10, remSec)
    }

    @Test
    fun strictModeDisallowsPauseAndAddExtraSecondsExtendsPlannedTotal() {
        val prefs = InMemorySharedPreferences()
        val t0 = wallTime(2026, 12, 5, 16, 0)
        val rt0 = 1_000L

        FocusSessionStore.startSession(
            prefs = prefs,
            durationMinutes = 25,
            strictMode = true,
            nowWallMs = t0,
            nowRealtimeMs = rt0
        )

        assertFalse(FocusSessionStore.pauseSession(prefs, t0 + 60_000L, rt0 + 60_000L))
        assertTrue(FocusSessionStore.addExtraSeconds(prefs, 300, t0 + 60_000L, rt0 + 60_000L))

        val snap = FocusSessionStore.getSnapshot(prefs, nowWallMs = t0 + 60_000L, nowRealtimeMs = rt0 + 60_000L)
        assertEquals(30 * 60, snap.plannedSeconds)
        assertEquals(29 * 60, snap.remainingSeconds)
    }

    @Test
    fun legacyMigrationCountsOnlyCompletedSessions() {
        val prefs = InMemorySharedPreferences()
        val legacy = InMemorySharedPreferences()
        legacy.edit()
            .putInt("completed_focus_sessions", 5) // inflated in v1.1 by Exited entries
            .putString(
                "focus_session_history",
                """[
                    {"status":"Completed","minutes":25,"timestamp":1},
                    {"status":"Exited","minutes":1,"timestamp":2},
                    {"status":"Completed","minutes":30,"timestamp":3},
                    {"status":"Exited","minutes":5,"timestamp":4}
                ]"""
            )
            .apply()

        val snap = FocusSessionStore.getSnapshot(
            prefs = prefs,
            legacyPrefs = legacy,
            nowWallMs = wallTime(2026, 12, 5, 12, 0),
            nowRealtimeMs = 1_000L
        )
        assertEquals(2, snap.totalCompletedSessions)
    }

    @Test
    fun reanchorAfterRebootHandlesRemainingAndExpiredEvenWhenNewRealtimeExceedsOldStart() {
        val prefs = InMemorySharedPreferences()
        val t0 = wallTime(2026, 12, 5, 10, 0)
        // Session started 10s after boot #1 for 30 minutes
        FocusSessionStore.startSession(prefs = prefs, durationMinutes = 30, nowWallMs = t0, nowRealtimeMs = 10_000L)

        // Device reboots 12 minutes later; BOOT_COMPLETED fires 15s into boot #2 (> 10s!)
        val bootWall = t0 + 12 * 60_000L
        val bootRt = 15_000L
        assertNull(FocusSessionStore.reanchorAfterReboot(prefs, nowWallMs = bootWall, nowRealtimeMs = bootRt))

        val snap = FocusSessionStore.getSnapshot(prefs, nowWallMs = bootWall, nowRealtimeMs = bootRt)
        assertTrue(snap.isActive)
        assertEquals(18 * 60, snap.remainingSeconds)

        // Advancing wall clock after reboot still cannot bypass the re-anchored monotonic deadline
        assertTrue(
            FocusSessionStore.shouldBlockAppsNow(
                prefs,
                nowWallMs = bootWall + 60 * 60_000L,
                nowRealtimeMs = bootRt + 5_000L
            )
        )

        // Reboot AFTER the session deadline completes the session automatically
        val expiredWall = t0 + 45 * 60_000L
        val summary = FocusSessionStore.reanchorAfterReboot(prefs, nowWallMs = expiredWall, nowRealtimeMs = 20_000L)
        assertNotNull(summary)
        assertEquals(30, summary!!.minutes)
    }

    @Test
    fun capsLocalSessionLogsAt200Entries() {
        val prefs = InMemorySharedPreferences()
        var wall = wallTime(2026, 12, 5, 1, 0)
        var rt = 1_000L
        repeat(205) {
            FocusSessionStore.startSession(prefs = prefs, durationMinutes = 5, nowWallMs = wall, nowRealtimeMs = rt)
            FocusSessionStore.completeSession(prefs = prefs, nowWallMs = wall + 5 * 60_000L)
            wall += 6 * 60_000L
            rt += 6 * 60_000L
        }
        val logs = FocusSessionStore.parseSessionLogs(prefs.getString(FocusSessionStore.KEY_LOCAL_SESSION_LOGS, "[]"))
        assertEquals(200, logs.size)
        val snap = FocusSessionStore.getSnapshot(prefs, nowWallMs = wall, nowRealtimeMs = rt)
        assertEquals(205, snap.totalCompletedSessions)
    }

    @Test
    fun consumesAllowedExternalLaunchOnlyOnceWithinWindow() {
        FocusSessionStore.markAllowedExternalLaunch(nowRealtimeMs = 10_000L)
        assertTrue(FocusSessionStore.consumeAllowedExternalLaunch(windowMs = 3_500L, nowRealtimeMs = 11_000L))
        // Second consume returns false (single-use)
        assertFalse(FocusSessionStore.consumeAllowedExternalLaunch(windowMs = 3_500L, nowRealtimeMs = 11_200L))
        // Expired launch returns false
        FocusSessionStore.markAllowedExternalLaunch(nowRealtimeMs = 20_000L)
        assertFalse(FocusSessionStore.consumeAllowedExternalLaunch(windowMs = 3_500L, nowRealtimeMs = 25_000L))
        FocusSessionStore.clearAllowedExternalSession()
    }

    @Test
    fun focusScreenUnlocksForTimerOnlyAndPausedAndLocksWhenRunningWithBlocking() {
        val prefs = InMemorySharedPreferences()
        val wall = 1_700_000_000_000L
        val rt = 50_000L

        assertFalse(FocusSessionStore.isFocusScreenLocked(prefs, nowWallMs = wall, nowRealtimeMs = rt))

        // Timer-Only (blockingEnabled = false) must NOT lock the screen
        FocusSessionStore.startSession(
            prefs = prefs,
            durationMinutes = 10,
            label = "Study",
            blockMode = FocusBlockMode.ALLOWLIST_SLOTS,
            strictMode = false,
            blockingEnabled = false,
            blockedAppsCount = 0,
            nowWallMs = wall,
            nowRealtimeMs = rt
        )
        assertFalse(FocusSessionStore.isFocusScreenLocked(prefs, nowWallMs = wall + 1_000L, nowRealtimeMs = rt + 1_000L))
        FocusSessionStore.cancelSession(prefs, nowWallMs = wall + 2_000L, nowRealtimeMs = rt + 2_000L)

        // Active session WITH blockingEnabled = true MUST lock while running
        FocusSessionStore.startSession(
            prefs = prefs,
            durationMinutes = 10,
            label = "Deep Focus",
            blockMode = FocusBlockMode.ALLOWLIST_SLOTS,
            strictMode = false,
            blockingEnabled = true,
            blockedAppsCount = 3,
            nowWallMs = wall + 3_000L,
            nowRealtimeMs = rt + 3_000L
        )
        assertTrue(FocusSessionStore.isFocusScreenLocked(prefs, nowWallMs = wall + 4_000L, nowRealtimeMs = rt + 4_000L))

        // Pausing unlocks screen lock (matches shouldBlockAppsNow & privacy docs)
        FocusSessionStore.pauseSession(prefs, nowWallMs = wall + 5_000L, nowRealtimeMs = rt + 5_000L)
        assertFalse(FocusSessionStore.isFocusScreenLocked(prefs, nowWallMs = wall + 6_000L, nowRealtimeMs = rt + 6_000L))

        // Resuming re-engages screen lock immediately
        FocusSessionStore.resumeSession(prefs, nowWallMs = wall + 7_000L, nowRealtimeMs = rt + 7_000L)
        assertTrue(FocusSessionStore.isFocusScreenLocked(prefs, nowWallMs = wall + 8_000L, nowRealtimeMs = rt + 8_000L))

        // Cancelling explicitly unlocks immediately
        FocusSessionStore.cancelSession(prefs, nowWallMs = wall + 9_000L, nowRealtimeMs = rt + 9_000L)
        assertFalse(FocusSessionStore.isFocusScreenLocked(prefs, nowWallMs = wall + 10_000L, nowRealtimeMs = rt + 10_000L))
    }

    @Test
    fun tracksAllowedExternalSessionAndPermissionSetupGraceCleanly() {
        FocusSessionStore.clearAllowedExternalSession()
        assertFalse(FocusSessionStore.hasActiveAllowedExternalSession())
        assertFalse(FocusSessionStore.isPermissionSetupInProgress(nowRealtimeMs = 1_000L))

        FocusSessionStore.markAllowedExternalLaunch(
            nowRealtimeMs = 10_000L,
            packageName = "com.android.settings",
            isPermissionSetup = true
        )
        assertTrue(FocusSessionStore.hasActiveAllowedExternalSession())
        assertTrue(FocusSessionStore.isPermissionSetupInProgress(windowMs = 60_000L, nowRealtimeMs = 20_000L))
        assertFalse(FocusSessionStore.isPermissionSetupInProgress(windowMs = 60_000L, nowRealtimeMs = 90_000L))

        FocusSessionStore.clearAllowedExternalSession()
        assertFalse(FocusSessionStore.hasActiveAllowedExternalSession())
        assertEquals(null, FocusSessionStore.getAllowedExternalPackageName())
    }

    @Test
    fun allowedLaunchGraceWindowSurvivesSingleUseConsumeAndClearsOnArrival() {
        FocusSessionStore.clearAllowedExternalSession()
        FocusSessionStore.markAllowedExternalLaunch(
            nowRealtimeMs = 100_000L,
            packageName = "com.google.android.dialer",
            nowWallMs = 1_750_000_000_000L
        )
        assertEquals("com.google.android.dialer", FocusSessionStore.getAllowedExternalPackageName())
        assertEquals(1_750_000_000_000L, FocusSessionStore.getAllowedLaunchWallMs())
        assertTrue(FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 4_000L, nowRealtimeMs = 100_500L))

        // onUserLeaveHint consuming the single-use flag must NOT collapse the watchdog grace window
        assertTrue(FocusSessionStore.consumeAllowedExternalLaunch(windowMs = 3_500L, nowRealtimeMs = 100_600L))
        assertTrue(FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 4_000L, nowRealtimeMs = 102_500L))

        // Expires automatically if the target app fails to appear
        assertFalse(FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 4_000L, nowRealtimeMs = 104_500L))

        // Arrival of the target app clears grace immediately so a subsequent Home press locks at 0ms
        FocusSessionStore.markAllowedExternalAppArrived()
        assertFalse(FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 4_000L, nowRealtimeMs = 101_000L))
        // Still keeps active external session package until user leaves to Home/blocked app
        assertTrue(FocusSessionStore.hasActiveAllowedExternalSession())
        assertEquals("com.google.android.dialer", FocusSessionStore.getAllowedExternalPackageName())

        FocusSessionStore.clearAllowedExternalSession()
        assertFalse(FocusSessionStore.hasActiveAllowedExternalSession())
        assertEquals(null, FocusSessionStore.getAllowedExternalPackageName())
    }

    @Test
    fun parsesRoutineTimelineTimeSortKeysChronologically() {
        val sorted = listOf("9:30 PM", "", "6:00 AM", "12:30 PM", "12:00 AM", "7:15 AM")
            .sortedBy { parseRoutineTimeSortKey(it) }
        assertEquals(
            listOf("12:00 AM", "6:00 AM", "7:15 AM", "12:30 PM", "9:30 PM", ""),
            sorted
        )
    }
}
