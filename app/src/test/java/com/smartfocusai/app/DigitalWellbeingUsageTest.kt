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
}
