package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class DigitalWellbeingUsageTest {

    @Test
    fun formatsDurationsAndSubOnePercentSharesAccurately() {
        assertEquals("0m", DigitalWellbeingUsage.formatDurationShort(0L))
        assertEquals("<1m", DigitalWellbeingUsage.formatDurationShort(15_000L))
        assertEquals("45m", DigitalWellbeingUsage.formatDurationShort(45 * 60_000L))
        assertEquals("2h", DigitalWellbeingUsage.formatDurationShort(120 * 60_000L))
        assertEquals("1h 25m", DigitalWellbeingUsage.formatDurationShort(85 * 60_000L))

        assertEquals("0%", DigitalWellbeingUsage.formatSharePercent(0L, 1000L))
        assertEquals("<1%", DigitalWellbeingUsage.formatSharePercent(1_000L, 500_000L))
        assertEquals("50%", DigitalWellbeingUsage.formatSharePercent(500_000L, 1_000_000L))
    }

    @Test
    fun deduplicatesSameDayPeriodSnapshotsAndPrunesOver90Days() {
        val prefs = InMemorySharedPreferences()
        val today = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 5, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val ancient = today - 95L * 24L * 60L * 60L * 1000L

        // Save an old snapshot (>90d ago)
        DigitalWellbeingUsage.autoSaveAndPruneReport(
            prefs,
            UsageReportSnapshot(UsagePeriod.DAILY, ancient, 60_000L, null, emptyList(), emptyList())
        )
        // Save DAILY twice on the same day -> must deduplicate to 1
        DigitalWellbeingUsage.autoSaveAndPruneReport(
            prefs,
            UsageReportSnapshot(UsagePeriod.DAILY, today, 120_000L, null, emptyList(), emptyList())
        )
        DigitalWellbeingUsage.autoSaveAndPruneReport(
            prefs,
            UsageReportSnapshot(UsagePeriod.DAILY, today + 300_000L, 240_000L, null, emptyList(), emptyList())
        )
        // Save WEEKLY on the same day -> kept separately (total = 2)
        DigitalWellbeingUsage.autoSaveAndPruneReport(
            prefs,
            UsageReportSnapshot(UsagePeriod.WEEKLY, today + 600_000L, 900_000L, null, emptyList(), emptyList())
        )

        assertEquals(2, DigitalWellbeingUsage.getSavedHistoryCount90Days(prefs, today + 600_000L))
    }

    @Test
    fun eventReplayClampsMidnightHandlesMultiActivityAndClosesOnScreenOffOrSwitch() {
        val m = 60_000L
        val midnight = 1_700_000_000_000L
        val now = midnight + 120 * m // 02:00 AM
        val tracked = setOf("com.youtube", "com.instagram", "com.smartfocusai.app")
        val ime = setOf("com.google.android.inputmethod.latin")

        val events = listOf(
            // Midnight-crossing YouTube session: started 15m BEFORE midnight, ended 20m AFTER midnight -> counts 20m today!
            RawUsageEvent("com.youtube", "Main", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight - 15 * m),
            RawUsageEvent("com.youtube", "Main", DigitalWellbeingUsage.EVT_ACTIVITY_PAUSED, midnight + 20 * m),

            // Instagram opens Activity1 at +30m, Activity2 at +35m, Activity1 pauses at +36m (overlap!), Activity2 pauses at +50m
            // MUST count exactly 20m (not 5m, not 26m double-count!)
            RawUsageEvent("com.instagram", "Act1", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 30 * m),
            // Keyboard pops up inside Instagram -> must NOT cut off Instagram session
            RawUsageEvent("com.google.android.inputmethod.latin", "IME", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 32 * m),
            RawUsageEvent("com.instagram", "Act2", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 35 * m),
            RawUsageEvent("com.instagram", "Act1", DigitalWellbeingUsage.EVT_ACTIVITY_PAUSED, midnight + 36 * m),
            RawUsageEvent("com.instagram", "Act2", DigitalWellbeingUsage.EVT_ACTIVITY_PAUSED, midnight + 50 * m),

            // YouTube resumes at +60m, user locks phone at +70m WITHOUT ACTIVITY_PAUSED (common OEM behavior)
            // Must close at +70m (+10m) and NOT count while screen is off!
            RawUsageEvent("com.youtube", "Main", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 60 * m),
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_SCREEN_NON_INTERACTIVE, midnight + 70 * m),
            // Spurious wake resume while screen off -> MUST be ignored
            RawUsageEvent("com.instagram", "BgAct", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 80 * m),
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_SCREEN_INTERACTIVE, midnight + 90 * m),

            // Instagram resumes at +90m, user presses Home launcher at +100m WITHOUT Instagram PAUSED -> must close at +100m (+10m)
            RawUsageEvent("com.instagram", "Act1", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 90 * m),
            RawUsageEvent("com.google.android.apps.nexuslauncher", "Launcher", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 100 * m),

            // Smart Focus AI itself is currently open from +110m to now (+120m) -> MUST be included (+10m)!
            RawUsageEvent("com.smartfocusai.app", "MainActivity", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 110 * m)
        )

        val result = DigitalWellbeingUsage.computeAccurateUsageFromEvents(
            events = events,
            trackedPackages = tracked,
            rangeStart = midnight,
            rangeEnd = now,
            imePackages = ime,
            carryOpenAtRangeEnd = true,
            streamEndMs = now,
            selfPackage = "com.smartfocusai.app"
        )

        // YouTube: 20m (midnight-cross) + 10m = 30m
        assertEquals(30 * m, result.perAppMs["com.youtube"])
        // Instagram: 20m (multi-activity) + 10m (closed by Home) = 30m
        assertEquals(30 * m, result.perAppMs["com.instagram"])
        // Smart Focus AI (self): 10m live session
        assertEquals(10 * m, result.perAppMs["com.smartfocusai.app"])
        // Home launcher excluded, total screen time = 30 + 30 + 10 = 70m (no double-count, no phantom carry)
        assertEquals(70 * m, result.totalScreenTimeMs)
    }

    @Test
    fun mergeIntervalsDeduplicatesOverlappingWallClockTime() {
        val merged = DigitalWellbeingUsage.mergeIntervals(
            listOf(100L to 500L, 300L to 700L, 900L to 1200L, 1200L to 1500L)
        )
        assertEquals(listOf(100L to 700L, 900L to 1500L), merged)
    }

    @Test
    fun sameClassActivityRecreateDoesNotDropFortyMinuteSession() {
        val m = 60_000L
        val midnight = 1_700_100_000_000L
        val now = midnight + 60 * m
        val tracked = setOf("com.youtube")

        // Simulates screen rotation / fullscreen recreation where instance 102 resumes
        // BEFORE old instance 101 emits delayed PAUSED/STOPPED/DESTROYED.
        val events = listOf(
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 5 * m, instanceId = 101),
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 10 * m, instanceId = 102),
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_PAUSED, midnight + 10 * m + 200L, instanceId = 101),
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_STOPPED, midnight + 10 * m + 400L, instanceId = 101),
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_DESTROYED, midnight + 10 * m + 600L, instanceId = 101),
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_PAUSED, midnight + 45 * m, instanceId = 102)
        )

        val result = DigitalWellbeingUsage.computeAccurateUsageFromEvents(
            events = events,
            trackedPackages = tracked,
            rangeStart = midnight,
            rangeEnd = now
        )
        assertEquals(40 * m, result.perAppMs["com.youtube"])
        assertEquals(40 * m, result.totalScreenTimeMs)
    }

    @Test
    fun fingerprintFastUnlockRaceBeforeScreenInteractiveIsPreserved() {
        val m = 60_000L
        val midnight = 1_700_200_000_000L
        val now = midnight + 60 * m
        val tracked = setOf("com.android.chrome")

        // Chrome RESUMED arrives 150ms before SCREEN_INTERACTIVE during fingerprint unlock.
        val events = listOf(
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_SCREEN_NON_INTERACTIVE, midnight + 5 * m),
            RawUsageEvent("com.android.chrome", "ChromeTabbedActivity", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 10 * m - 150L),
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_SCREEN_INTERACTIVE, midnight + 10 * m),
            RawUsageEvent("com.android.chrome", "ChromeTabbedActivity", DigitalWellbeingUsage.EVT_ACTIVITY_PAUSED, midnight + 45 * m)
        )

        val result = DigitalWellbeingUsage.computeAccurateUsageFromEvents(
            events = events,
            trackedPackages = tracked,
            rangeStart = midnight,
            rangeEnd = now
        )
        // Session starts cleanly at SCREEN_INTERACTIVE (+10m) and runs to +45m = 35m (NOT 0m!)
        assertEquals(35 * m, result.perAppMs["com.android.chrome"])
        assertEquals(35 * m, result.totalScreenTimeMs)
    }

    @Test
    fun deadBatteryRebootAndShutdownDiscardUnclosedPhantomHours() {
        val m = 60_000L
        val midnight = 1_700_300_000_000L
        val now = midnight + 12 * 60 * m
        val tracked = setOf("com.whatsapp")

        // Phone died with WhatsApp unclosed at +10m, rebooted at +420m (7h later) without PAUSED.
        val events = listOf(
            RawUsageEvent("com.whatsapp", "HomeActivity", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 10 * m),
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_DEVICE_STARTUP, midnight + 420 * m),
            RawUsageEvent("com.whatsapp", "HomeActivity", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 430 * m),
            RawUsageEvent("com.whatsapp", "HomeActivity", DigitalWellbeingUsage.EVT_ACTIVITY_PAUSED, midnight + 445 * m)
        )

        val result = DigitalWellbeingUsage.computeAccurateUsageFromEvents(
            events = events,
            trackedPackages = tracked,
            rangeStart = midnight,
            rangeEnd = now
        )
        assertEquals(15 * m, result.perAppMs["com.whatsapp"])
        assertEquals(15 * m, result.totalScreenTimeMs)
    }

    @Test
    fun lockscreenNotificationWakeAndTransientOverlayHandledAccurately() {
        val m = 60_000L
        val midnight = 1_700_400_000_000L
        val now = midnight + 90 * m
        val tracked = setOf("com.youtube")

        val events = listOf(
            // Screen locked; notification wakes display on lockscreen without KEYGUARD_HIDDEN -> 0m counted
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_KEYGUARD_SHOWN, midnight + 10 * m),
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_SCREEN_INTERACTIVE, midnight + 12 * m),
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 12 * m + 100L),
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_SCREEN_NON_INTERACTIVE, midnight + 25 * m),
            // Real unlock at +30m, pull down SystemUI shade at +45m -> YouTube session stays intact to +60m (30m)
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_SCREEN_INTERACTIVE, midnight + 30 * m),
            RawUsageEvent("", "", DigitalWellbeingUsage.EVT_KEYGUARD_HIDDEN, midnight + 30 * m),
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 30 * m),
            RawUsageEvent("com.android.systemui", "ShadeOverlay", DigitalWellbeingUsage.EVT_ACTIVITY_RESUMED, midnight + 45 * m),
            RawUsageEvent("com.youtube", "WatchActivity", DigitalWellbeingUsage.EVT_ACTIVITY_PAUSED, midnight + 60 * m)
        )

        val result = DigitalWellbeingUsage.computeAccurateUsageFromEvents(
            events = events,
            trackedPackages = tracked,
            rangeStart = midnight,
            rangeEnd = now
        )
        assertEquals(30 * m, result.perAppMs["com.youtube"])
        assertEquals(30 * m, result.totalScreenTimeMs)
    }
}
