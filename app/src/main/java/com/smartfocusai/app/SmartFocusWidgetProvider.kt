package com.smartfocusai.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Lightweight Botanical Studio home-screen widget displaying today's focus time,
 * streak/blocked counts, live active status, and 1-tap Start Focus / Ask AI Tutor launchers.
 */
class SmartFocusWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            runCatching {
                appWidgetManager.updateAppWidget(id, buildRemoteViews(context))
            }
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appCtx) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, SmartFocusWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = buildRemoteViews(appCtx)
                for (id in ids) {
                    mgr.updateAppWidget(id, views)
                }
            }
        }

        private fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_smart_focus)
            val snapshot = FocusSessionStore.getSnapshot(context)
            val todayMins = snapshot.todayFocusSeconds / 60
            val streakDays = snapshot.currentStreakDays
            val blockedToday = snapshot.todayBlockedAttempts

            val badgeText = when {
                snapshot.isActive && !snapshot.isPaused -> "FOCUSING"
                snapshot.isActive && snapshot.isPaused -> "PAUSED"
                todayMins >= 60 -> "ON TRACK"
                else -> "READY"
            }
            val headline = if (snapshot.isActive) {
                val remMins = ((snapshot.remainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
                "${remMins}m left · ${formatCompactDuration(todayMins)} today"
            } else {
                "${formatCompactDuration(todayMins)} focused today"
            }
            val subline = buildString {
                append("$streakDays-day streak")
                if (blockedToday > 0) {
                    append(" · $blockedToday blocked")
                } else {
                    append(" · Distraction shield ready")
                }
            }

            views.setTextViewText(R.id.widget_status_badge, badgeText)
            views.setTextViewText(R.id.widget_focus_stat, headline)
            views.setTextViewText(R.id.widget_sub_stat, subline)
            views.setTextViewText(
                R.id.widget_btn_focus,
                if (snapshot.isActive) "Open Timer" else "Start Focus"
            )

            val focusIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("open_tab", "Focus")
            }
            val focusPi = PendingIntent.getActivity(
                context,
                4011,
                focusIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_focus, focusPi)
            views.setOnClickPendingIntent(R.id.widget_root, focusPi)

            val aiIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("open_tab", "AI Tutor")
            }
            val aiPi = PendingIntent.getActivity(
                context,
                4012,
                aiIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_ai, aiPi)

            return views
        }

        private fun formatCompactDuration(minutes: Int): String {
            val safe = minutes.coerceAtLeast(0)
            val h = safe / 60
            val m = safe % 60
            return when {
                h > 0 && m > 0 -> "${h}h ${m}m"
                h > 0 -> "${h}h"
                else -> "${m}m"
            }
        }
    }
}
