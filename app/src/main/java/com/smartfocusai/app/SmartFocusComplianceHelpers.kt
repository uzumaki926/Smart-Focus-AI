package com.smartfocusai.app

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only record for Google Play's AI-Generated Content in-app Report / Flag workflow.
 * Stores strictly redacted metadata (reason, optional user note, content kind, timestamp) —
 * NEVER uploads automatically to any central server and NEVER stores API keys or tokens.
 */
internal object AiContentFlagLog {
    internal const val PREFS_NAME = "smart_focus_ai_flags"
    private const val KEY_FLAGS_JSON = "flagged_ai_reports_v1"
    private const val MAX_STORED_FLAGS = 100

    val reportReasons: List<String> = listOf(
        "Inaccurate / wrong formula or answer",
        "Inappropriate diagram or image",
        "Offensive, unsafe, or harmful content",
        "Privacy / unexpected sensitive text",
        "Other quality or safety issue"
    )

    data class FlagRecord(
        val timestampMs: Long,
        val reason: String,
        val note: String,
        val contentType: String,
        val engineLabel: String,
        val excerptHash: String
    )

    fun saveFlag(
        context: Context,
        reason: String,
        note: String,
        isGeneratedDiagram: Boolean,
        engineLabel: String,
        messageText: String
    ): FlagRecord {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return saveFlagToPrefs(
            prefs = prefs,
            reason = reason,
            note = note,
            isGeneratedDiagram = isGeneratedDiagram,
            engineLabel = engineLabel,
            messageText = messageText
        )
    }

    internal fun saveFlagToPrefs(
        prefs: SharedPreferences,
        reason: String,
        note: String,
        isGeneratedDiagram: Boolean,
        engineLabel: String,
        messageText: String,
        nowMs: Long = System.currentTimeMillis()
    ): FlagRecord {
        val cleanReason = reason.trim().ifEmpty { reportReasons.last() }.take(120)
        val cleanNote = note.trim().take(300)
        val contentType = if (isGeneratedDiagram) "diagram" else "text"
        val cleanEngine = engineLabel.trim().take(80)
        // Store only a short non-reversible digest of the content so private chat text is not duplicated.
        val hashHex = Integer.toHexString(messageText.trim().hashCode()).padStart(8, '0')

        val record = FlagRecord(
            timestampMs = nowMs,
            reason = cleanReason,
            note = cleanNote,
            contentType = contentType,
            engineLabel = cleanEngine,
            excerptHash = hashHex
        )

        val arr = runCatching {
            JSONArray(prefs.getString(KEY_FLAGS_JSON, "[]") ?: "[]")
        }.getOrDefault(JSONArray())

        val obj = JSONObject().apply {
            put("timestampMs", record.timestampMs)
            put("reason", record.reason)
            put("note", record.note)
            put("contentType", record.contentType)
            put("engineLabel", record.engineLabel)
            put("excerptHash", record.excerptHash)
        }
        arr.put(obj)

        val trimmed = JSONArray()
        val startIdx = (arr.length() - MAX_STORED_FLAGS).coerceAtLeast(0)
        for (i in startIdx until arr.length()) {
            trimmed.put(arr.get(i))
        }
        prefs.edit().putString(KEY_FLAGS_JSON, trimmed.toString()).apply()
        return record
    }

    fun getFlagCount(context: Context): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getFlagCountFromPrefs(prefs)
    }

    internal fun getFlagCountFromPrefs(prefs: SharedPreferences): Int {
        val raw = prefs.getString(KEY_FLAGS_JSON, null) ?: return 0
        return runCatching { JSONArray(raw).length() }.getOrDefault(0)
    }

    fun clearAll(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    /** Formats a redacted, API-key-free summary the user can optionally copy for manual feedback. */
    fun formatRedactedSummary(record: FlagRecord): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(record.timestampMs))
        return buildString {
            appendLine("Smart Focus AI — Flagged AI Content Report (Redacted)")
            appendLine("Date: $dateStr")
            appendLine("Content type: ${record.contentType}")
            if (record.engineLabel.isNotBlank()) {
                appendLine("Model / Engine: ${record.engineLabel}")
            }
            appendLine("Reason: ${record.reason}")
            if (record.note.isNotBlank()) {
                appendLine("Note: ${record.note}")
            }
            appendLine("Ref hash: #${record.excerptHash}")
            append("(No personal prompt, photo, or API key included.)")
        }
    }
}

/**
 * 1-tap complete local data deletion ("Delete All Local Data / Reset App") complying with
 * Google Play User Data deletion requirements and India DPDP Act 2023 erasure principles.
 */
internal object SmartFocusDataReset {

    internal val ALL_PREFS_NAMES: List<String> = listOf(
        "smart_focus_ai_tutor_secure",
        "smart_focus_ai_tutor",
        "smart_focus_ai_prefs",
        "smart_focus_mode_state",
        "focus_timer_state",
        "smart_focus_usage_reports",
        "smart_focus_preferences",
        "smart_focus_theme_prefs",
        "smart_focus_a11y_lifecycle",
        GuruMistakeNotebook.PREFS_NAME,
        AiContentFlagLog.PREFS_NAME
    )

    internal val ALL_PRIVATE_SUBDIRS: List<String> = listOf(
        "guru_chats",
        "guru_images",
        "guru_ai_images",
        "camera_captures",
        "guru_exports",
        "guru_documents"
    )

    /**
     * Permanently stops active focus enforcement, cancels all scheduled alarms/notifications,
     * removes encrypted API keys & Google OAuth tokens (including the Keystore AES key),
     * clears every SharedPreferences file, and deletes all app-private media/chat/export folders.
     *
     * Note: Files already exported by the user to public `Downloads/` or uploaded to Google Drive
     * must be managed directly in Android Files or Google Drive.
     */
    @android.annotation.SuppressLint("ApplySharedPref")
    fun wipeAllLocalData(context: Context) {
        val appCtx = context.applicationContext

        // 1. Release overlays, screen-pinning, foreground timer service, and notifications.
        runCatching { MainActivity.releaseScreenPinIfActive(forAllowedLaunch = false) }
        runCatching { FocusOverlayLockManager.hideAll(appCtx) }
        runCatching { appCtx.stopService(Intent(appCtx, FocusTimerService::class.java)) }
        runCatching { FocusSessionStore.clearAllowedExternalSession() }
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancelAll()
        }

        // 2. Cancel all scheduled per-task routine alarms and the daily reminder alarm.
        runCatching {
            val savedTasks = loadSavedRoutineTasks(appCtx)
            savedTasks.forEach { task ->
                RoutineTaskAlarmReceiver.cancelTaskReminder(appCtx, task.id)
            }
        }
        runCatching { cancelDailyNotification(appCtx) }

        // 3. Wipe encrypted keystore alias + secure preferences.
        runCatching { SecurePrefs.clearAll(appCtx) }

        // 4. Synchronously clear every SharedPreferences store used by Smart Focus AI.
        for (prefName in ALL_PREFS_NAMES) {
            runCatching {
                appCtx.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .commit()
            }
        }

        // 5. Delete all app-private chat, photo, OCR, diagram, document, export, and cache files.
        for (dirName in ALL_PRIVATE_SUBDIRS) {
            runCatching { File(appCtx.filesDir, dirName).deleteRecursively() }
        }
        runCatching {
            appCtx.cacheDir.listFiles()?.forEach { child ->
                runCatching { child.deleteRecursively() }
            }
        }

        // 6. Reset in-memory caches & home-screen widget.
        runCatching { GuruImageOcr.clearCache() }
        runCatching { AiTutorStorage.clearUploadCache() }
        runCatching { AccessibilityHelper.invalidateAllowlistCache() }
        runCatching { SmartFocusWidgetProvider.refreshAll(appCtx) }
    }

    /** Restarts MainActivity cleanly on an empty back-stack after [wipeAllLocalData]. */
    fun restartAppFresh(context: Context) {
        val restartIntent = Intent(context.applicationContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        context.applicationContext.startActivity(restartIntent)
        (context as? Activity)?.finish()
    }
}
