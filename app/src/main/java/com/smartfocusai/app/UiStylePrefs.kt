package com.smartfocusai.app

import android.content.Context
import android.content.SharedPreferences

/**
 * Persisted New <-> Classic UI style toggle.
 *
 * The redesigned ("Neo") UI is the default; the classic UI stays one tap away at all times
 * so a redesign can never lock anyone into a broken screen. Reads are defensive: any prefs
 * failure falls back to the new UI rather than crashing the app at startup.
 */
object UiStylePrefs {
    const val PREFS_NAME = "smart_focus_ui_style"
    const val KEY_USE_NEW_UI = "use_new_ui"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun useNewUi(context: Context): Boolean = try {
        prefs(context).getBoolean(KEY_USE_NEW_UI, true)
    } catch (_: Exception) {
        true
    }

    fun setUseNewUi(context: Context, value: Boolean) {
        try {
            prefs(context).edit().putBoolean(KEY_USE_NEW_UI, value).apply()
        } catch (_: Exception) {
            // Preference persistence is best-effort; the in-memory toggle still flips.
        }
    }
}
