package com.smartfocusai.app

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/**
 * Android UsageStatsManager से ऐप्स का foreground usage पढ़ता है।
 */
internal object DigitalWellbeingUsage {

    private fun hasUsageAccess(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(
                Context.APP_OPS_SERVICE
            ) as AppOpsManager

            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            ) == AppOpsManager.MODE_ALLOWED

        } catch (_: Exception) {
            false
        }
    }

    fun getTotalForegroundTime(
        context: Context,
        rangeStart: Long,
        rangeEnd: Long
    ): Long {
        if (!hasUsageAccess(context)) return 0L

        val now = System.currentTimeMillis()
        val end = minOf(rangeEnd, now)

        if (end <= rangeStart) return 0L

        val manager = context.getSystemService(
            Context.USAGE_STATS_SERVICE
        ) as? UsageStatsManager ?: return 0L

        return try {
            val stats = manager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                rangeStart,
                end + 1L
            )

            stats
                .asSequence()
                .filter { it.packageName != context.packageName }
                .sumOf { it.totalTimeInForeground.coerceAtLeast(0L) }
                .coerceAtLeast(0L)

        } catch (_: Exception) {
            0L
        }
    }
}
