package com.smartfocusai.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils

object AccessibilityHelper {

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

        return splitter.any {
            ComponentName.unflattenFromString(it) == expectedService
        }
    }

    fun openSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_ACCESSIBILITY_SETTINGS
        )

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
