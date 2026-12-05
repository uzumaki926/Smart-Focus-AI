package com.smartfocusai.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager

/**
 * Pure, JVM-testable package allowlist decision engine.
 */
internal object PackageAllowlistPolicy {

    private val exactSystemPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.server.telecom",
        "com.samsung.android.permissioncontroller"
    )

    private val essentialPrefixes = listOf(
        // Dialer, Phone, InCall, Emergency (AOSP, Google, Samsung, Xiaomi, OnePlus, Oppo/Realme, Vivo)
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.incallui",
        "com.google.android.incallui",
        "com.android.phone",
        "com.android.emergency",
        "com.google.android.safetyhub",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.samsung.android.messaging",
        "com.miui.securitycenter",
        "com.android.contacts",
        "com.oneplus.dialer",
        "com.oplus.dialer",
        // Messaging
        "com.google.android.apps.messaging",
        "com.android.mms",
        // Common Launchers (fallback alongside dynamic CATEGORY_HOME resolution)
        "com.google.android.apps.nexuslauncher",
        "com.android.launcher",
        "com.sec.android.app.launcher",
        "com.miui.home",
        "com.mi.android.globallauncher",
        "com.oneplus.launcher",
        "com.oppo.launcher",
        "com.realme.launcher",
        "com.bbk.launcher",
        "com.nothing.launcher",
        "com.motorola.launcher",
        // Common Keyboards / IMEs (fallback alongside dynamic InputMethodManager resolution)
        "com.google.android.inputmethod",
        "com.android.inputmethod",
        "com.samsung.android.honeyboard",
        "com.touchtype.swiftkey"
    )

    fun isAllowed(
        packageName: String,
        selfPackage: String,
        blockMode: FocusBlockMode,
        slotPackages: Set<String>,
        dynamicEssentialPackages: Set<String>
    ): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return true
        if (pkg == selfPackage) return true
        if (pkg in dynamicEssentialPackages) return true
        if (pkg in exactSystemPackages) return true
        if (essentialPrefixes.any { pkg.startsWith(it) }) return true

        return when (blockMode) {
            FocusBlockMode.ALLOWLIST_SLOTS -> pkg in slotPackages
            FocusBlockMode.DEEP_LOCK -> false
        }
    }
}

object AccessibilityHelper {

    private const val CACHE_TTL_MS = 15_000L

    @Volatile
    private var cachedDynamicEssentials: Set<String> = emptySet()

    @Volatile
    private var cachedDynamicAtRealtimeMs: Long = 0L

    /**
     * Multi-OEM check verifying our AccessibilityService is both enabled and active.
     */
    fun isEnabled(context: Context): Boolean {
        val expected = ComponentName(context, AppBlockerService::class.java)

        // Primary check: live AccessibilityManager service list
        try {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            if (am != null && am.isEnabled) {
                val running = am.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK
                )
                if (running.any { info ->
                        val si = info.resolveInfo?.serviceInfo
                        si != null && si.packageName == expected.packageName && si.name == expected.className
                    }
                ) {
                    return true
                }
            }
        } catch (_: Exception) {
        }

        // Secondary fallback: Settings.Secure master toggle + enabled services string
        val masterEnabled = try {
            Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                0
            ) == 1
        } catch (_: Exception) {
            false
        }
        if (!masterEnabled) return false

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)

        return splitter.any { raw ->
            ComponentName.unflattenFromString(raw.trim()) == expected
        }
    }

    /**
     * Opens Android Accessibility Settings, highlighting Smart Focus AI directly on OEMs
     * that support fragment args, with graceful fallback to the root Accessibility screen.
     */
    fun openSettings(context: Context) {
        val componentKey = ComponentName(context, AppBlockerService::class.java).flattenToString()
        val targetedIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(":settings:fragment_args_key", componentKey)
            putExtra(
                ":settings:show_fragment_args",
                Bundle().apply { putString(":settings:fragment_args_key", componentKey) }
            )
        }
        try {
            context.startActivity(targetedIntent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Opens Smart Focus AI's App Info screen so users on Android 13–15 who sideloaded the APK
     * can tap ⋮ -> "Allow restricted settings" if Accessibility is grayed out.
     */
    fun openAppInfoSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun invalidateAllowlistCache() {
        cachedDynamicAtRealtimeMs = 0L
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

    fun isPackageAllowedDuringFocus(
        context: Context,
        packageName: String,
        blockMode: FocusBlockMode = FocusSessionStore.getCurrentBlockMode(context)
    ): Boolean {
        val dynamicEssentials = getCachedDynamicEssentials(context)
        val slots = if (blockMode == FocusBlockMode.ALLOWLIST_SLOTS) {
            getSlotPackages(context).toSet()
        } else {
            emptySet()
        }
        return PackageAllowlistPolicy.isAllowed(
            packageName = packageName,
            selfPackage = context.packageName,
            blockMode = blockMode,
            slotPackages = slots,
            dynamicEssentialPackages = dynamicEssentials
        )
    }

    private fun getCachedDynamicEssentials(context: Context): Set<String> {
        val now = SystemClock.elapsedRealtime()
        if (cachedDynamicAtRealtimeMs > 0L && (now - cachedDynamicAtRealtimeMs) < CACHE_TTL_MS) {
            return cachedDynamicEssentials
        }

        val resolved = HashSet<String>()
        val pm = context.packageManager

        // Default & installed Home launchers (prevents trapping user on Home button!)
        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let { resolved.add(it) }
            pm.queryIntentActivities(homeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { resolved.add(it) }
        } catch (_: Exception) {
        }

        // Enabled & default Soft Keyboards / IMEs (prevents blocking typing in allowed apps!)
        try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList
                ?.mapNotNull { it.packageName }
                ?.forEach { resolved.add(it) }

            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            if (!defaultIme.isNullOrBlank()) {
                ComponentName.unflattenFromString(defaultIme)?.packageName?.let { resolved.add(it) }
            }
        } catch (_: Exception) {
        }

        // Default Dialer, Emergency, and SMS handler
        try {
            Intent(Intent.ACTION_DIAL).resolveActivity(pm)?.packageName?.let { resolved.add(it) }
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).resolveActivity(pm)?.packageName
                ?.let { resolved.add(it) }
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
                .resolveActivity(pm)?.packageName?.let { resolved.add(it) }
        } catch (_: Exception) {
        }

        // Never accidentally treat the Android intent resolver as a blocked app
        resolved.remove("android")
        cachedDynamicEssentials = resolved
        cachedDynamicAtRealtimeMs = now
        return resolved
    }
}
