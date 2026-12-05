package com.smartfocusai.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager

/**
 * Outcome of evaluating a foreground window during an active Focus session.
 */
internal enum class PackageLockAction {
    /** App is permitted (Smart Focus AI, Phone, SMS, Contacts, active IME, or an allowed Study Slot). */
    ALLOW,
    /** User attempted to leave to the Home screen or Recents overview — snap back to Focus Timer. */
    RETURN_TO_TIMER,
    /** Distracting / non-allowed app opened — count attempt and show lock shield. */
    BLOCK_WITH_SHIELD
}

data class EssentialQuickApp(
    val id: String,
    val label: String,
    val packageName: String?
)

/**
 * Pure, JVM-testable package allowlist & focus-lock decision engine.
 */
internal object PackageAllowlistPolicy {

    private val exactSystemPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.server.telecom",
        "com.samsung.android.permissioncontroller",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.android.providers.media.module",
        "com.google.android.providers.media.module"
    )

    private val essentialCommunicationAndImePrefixes = listOf(
        // Dialer, Phone, InCall, Emergency (AOSP, Google, Samsung, Xiaomi, OnePlus, Oppo/Realme, Vivo, Nothing, Moto)
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.incallui",
        "com.google.android.incallui",
        "com.android.phone",
        "com.android.emergency",
        "com.google.android.safetyhub",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.oneplus.dialer",
        "com.oplus.dialer",
        "com.coloros.dialer",
        "com.vivo.dialer",
        "com.miui.dialer",
        "com.asus.contacts",
        "com.truecaller",
        // SMS / Messaging
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.android.messaging",
        "com.samsung.android.messaging",
        "com.miui.mms",
        "com.oneplus.mms",
        "com.oplus.mms",
        "com.coloros.mms",
        "com.vivo.mms",
        "com.motorola.messaging",
        // Contacts
        "com.android.contacts",
        "com.google.android.contacts",
        "com.samsung.android.app.contacts",
        "com.miui.contacts",
        "com.oneplus.contacts",
        "com.oplus.contacts",
        "com.coloros.contacts",
        "com.vivo.contacts",
        "com.motorola.contacts",
        "com.sonyericsson.android.socialphonebook",
        // Common Keyboards / IMEs (fallback alongside dynamic InputMethodManager resolution)
        "com.google.android.inputmethod",
        "com.android.inputmethod",
        "com.samsung.android.honeyboard",
        "com.touchtype.swiftkey",
        "com.baidu.input",
        "com.sohu.inputmethod",
        "com.miui.inputmethod",
        "com.emoji.keyboard"
    )

    private val launcherPrefixes = listOf(
        "com.google.android.apps.nexuslauncher",
        "com.android.launcher",
        "com.sec.android.app.launcher",
        "com.sec.android.app.easylauncher",
        "com.miui.home",
        "com.mi.android.globallauncher",
        "com.poco.launcher",
        "com.oneplus.launcher",
        "com.oppo.launcher",
        "com.oplus.launcher",
        "com.realme.launcher",
        "com.bbk.launcher",
        "com.vivo.launcher",
        "com.vivo.upslide",
        "com.iqoo.launcher",
        "com.nothing.launcher",
        "com.motorola.launcher",
        "com.transsion.launcher",
        "com.transsion.hilauncher",
        "com.transsion.XOSLauncher",
        "com.transsion.itel.launcher",
        "com.huawei.android.launcher",
        "com.hihonor.android.launcher",
        "com.asus.launcher",
        "com.lenovo.launcher",
        "com.zui.launcher",
        "com.sonyericsson.home",
        "com.lge.launcher",
        "com.hmdglobal.launcher",
        "com.teslacoilsw.launcher",
        "ch.deletescape.lawnchair",
        "app.lawnchair",
        "com.microsoft.launcher",
        "bitpit.launcher"
    )

    fun isRecentsWindow(packageName: String, className: String): Boolean {
        if (className.isBlank()) return false
        val lower = className.lowercase()
        return lower.contains("recentsactivity") ||
            lower.contains("fallbackrecents") ||
            lower.contains("overviewactivity") ||
            lower.contains("recentsview") ||
            lower.contains("recentspanel") ||
            lower.contains("taskswitcher") ||
            lower.contains("appswitcher") ||
            (packageName == "com.android.systemui" && lower.contains("recents"))
    }

    fun evaluate(
        packageName: String,
        className: String = "",
        selfPackage: String,
        blockMode: FocusBlockMode,
        slotPackages: Set<String>,
        dynamicEssentialPackages: Set<String>,
        launcherPackages: Set<String> = emptySet()
    ): PackageLockAction {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return PackageLockAction.ALLOW
        if (pkg == selfPackage) return PackageLockAction.ALLOW

        // Catch Android Overview / Recents switcher immediately so user stays on timer
        if (isRecentsWindow(pkg, className)) {
            return PackageLockAction.RETURN_TO_TIMER
        }

        // Catch Home launcher presses immediately so timer screen never disappears
        if (pkg in launcherPackages || launcherPrefixes.any { pkg.startsWith(it) }) {
            return PackageLockAction.RETURN_TO_TIMER
        }

        // Always allow essential communication (Phone, SMS, Contacts, Emergency), IMEs & core SystemUI
        if (pkg in dynamicEssentialPackages) return PackageLockAction.ALLOW
        if (pkg in exactSystemPackages) return PackageLockAction.ALLOW
        if (essentialCommunicationAndImePrefixes.any { pkg.startsWith(it) }) {
            return PackageLockAction.ALLOW
        }

        return when (blockMode) {
            FocusBlockMode.ALLOWLIST_SLOTS -> {
                if (pkg in slotPackages) PackageLockAction.ALLOW else PackageLockAction.BLOCK_WITH_SHIELD
            }
            FocusBlockMode.DEEP_LOCK -> PackageLockAction.BLOCK_WITH_SHIELD
        }
    }

    fun isAllowed(
        packageName: String,
        selfPackage: String,
        blockMode: FocusBlockMode,
        slotPackages: Set<String>,
        dynamicEssentialPackages: Set<String>,
        launcherPackages: Set<String> = emptySet()
    ): Boolean = evaluate(
        packageName = packageName,
        selfPackage = selfPackage,
        blockMode = blockMode,
        slotPackages = slotPackages,
        dynamicEssentialPackages = dynamicEssentialPackages,
        launcherPackages = launcherPackages
    ) == PackageLockAction.ALLOW
}

object AccessibilityHelper {

    private const val CACHE_TTL_MS = 15_000L

    @Volatile
    private var cachedDynamicEssentials: Set<String> = emptySet()

    @Volatile
    private var cachedLaunchers: Set<String> = emptySet()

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
     * Optional "Display over other apps" permission improves instant pull-back to the Focus Timer
     * on aggressive OEM ROMs (Xiaomi MIUI/HyperOS, Realme, Oppo, Vivo, Samsung).
     */
    fun hasOverlayPermission(context: Context): Boolean = try {
        Settings.canDrawOverlays(context)
    } catch (_: Exception) {
        false
    }

    /** True when at least one hard screen-lock mechanism (Overlay or Accessibility) is granted. */
    fun hasAnyHardLockPermission(context: Context): Boolean =
        hasOverlayPermission(context) || isEnabled(context)

    /** True when a transient system/IME package should NOT hide or show the return pill by itself. */
    fun isSystemChromeOrIme(context: Context, packageName: String): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty() || pkg == "android" || pkg == "com.android.systemui") return true
        if (pkg.contains("permissioncontroller")) return true
        if (pkg.contains("inputmethod") || pkg.contains("honeyboard") || pkg.contains("swiftkey") || pkg.contains("keyboard")) {
            return true
        }
        return false
    }

    private fun markPermissionSetupIfIncomplete(context: Context) {
        val allGranted = hasOverlayPermission(context) &&
            isEnabled(context) &&
            DigitalWellbeingUsage.hasUsageAccess(context)
        if (!allGranted) {
            FocusSessionStore.markAllowedExternalLaunch(
                packageName = "com.android.settings",
                isPermissionSetup = true
            )
            FocusOverlayLockManager.hideAll(context)
        }
    }

    fun openOverlaySettings(context: Context) {
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        markPermissionSetupIfIncomplete(context)
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            openAppInfoSettings(context)
        }
    }

    fun openUsageAccessSettingsSafe(context: Context) {
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        markPermissionSetupIfIncomplete(context)
        DigitalWellbeingUsage.openUsageAccessSettings(context)
    }

    /**
     * Opens Android Accessibility Settings, highlighting Smart Focus AI directly on OEMs
     * that support fragment args, with graceful fallback to the root Accessibility screen.
     */
    fun openSettings(context: Context) {
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        markPermissionSetupIfIncomplete(context)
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
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        markPermissionSetupIfIncomplete(context)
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

    internal fun evaluatePackageDuringFocus(
        context: Context,
        packageName: String,
        className: String = "",
        blockMode: FocusBlockMode = FocusSessionStore.getCurrentBlockMode(context)
    ): PackageLockAction {
        // Temporarily allow the active delegated AI app ONLY while launched from AI Tutor for image handoff
        val delegatedPkg = InstalledAiAppBridge.getActiveAllowedPackage()
        if (!delegatedPkg.isNullOrBlank() &&
            packageName == delegatedPkg &&
            FocusSessionStore.hasActiveAllowedExternalSession()
        ) {
            return PackageLockAction.ALLOW
        }
        refreshDynamicCacheIfNeeded(context)
        val slots = if (blockMode == FocusBlockMode.ALLOWLIST_SLOTS) {
            getSlotPackages(context).toSet()
        } else {
            emptySet()
        }
        return PackageAllowlistPolicy.evaluate(
            packageName = packageName,
            className = className,
            selfPackage = context.packageName,
            blockMode = blockMode,
            slotPackages = slots,
            dynamicEssentialPackages = cachedDynamicEssentials,
            launcherPackages = cachedLaunchers
        )
    }

    fun isPackageAllowedDuringFocus(
        context: Context,
        packageName: String,
        blockMode: FocusBlockMode = FocusSessionStore.getCurrentBlockMode(context)
    ): Boolean = evaluatePackageDuringFocus(context, packageName, "", blockMode) == PackageLockAction.ALLOW

    /**
     * Resolves Phone (Dialer), Messages (SMS), and Contacts packages so the Focus Timer slots area
     * and shield screen can always provide direct 1-tap access to essential communication apps.
     */
    fun resolveEssentialQuickApps(context: Context): List<EssentialQuickApp> {
        val pm = context.packageManager

        val dialerPkg = try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage?.takeIf { it.isNotBlank() && it != "android" }
                ?: Intent(Intent.ACTION_DIAL).resolveActivity(pm)?.packageName?.takeIf { it != "android" }
                ?: Intent(Intent.ACTION_DIAL, Uri.parse("tel:")).resolveActivity(pm)?.packageName?.takeIf { it != "android" }
        } catch (_: Exception) {
            null
        }

        val smsPkg = try {
            Telephony.Sms.getDefaultSmsPackage(context)?.takeIf { it.isNotBlank() && it != "android" }
                ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
                    .resolveActivity(pm)?.packageName?.takeIf { it != "android" }
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("sms:"))
                    .resolveActivity(pm)?.packageName?.takeIf { it != "android" }
        } catch (_: Exception) {
            null
        }

        val contactsPkg = try {
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS)
                .resolveActivity(pm)?.packageName?.takeIf { it != "android" }
                ?: Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
                    .resolveActivity(pm)?.packageName?.takeIf { it != "android" }
                ?: pm.queryIntentActivities(
                    Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI),
                    0
                ).firstOrNull()?.activityInfo?.packageName?.takeIf { it != "android" }
        } catch (_: Exception) {
            null
        }

        return listOf(
            EssentialQuickApp(id = "dialer", label = "Phone", packageName = dialerPkg),
            EssentialQuickApp(id = "sms", label = "SMS", packageName = smsPkg),
            EssentialQuickApp(id = "contacts", label = "Contacts", packageName = contactsPkg)
        )
    }

    fun launchEssentialApp(context: Context, appId: String, resolvedPackage: String? = null): Boolean {
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        FocusSessionStore.markAllowedExternalLaunch(packageName = resolvedPackage)
        val snap = FocusSessionStore.getSnapshot(context)
        if (snap.isActive && snap.remainingMs > 0L) {
            FocusOverlayLockManager.showAllowedAppReturnPill(context, snap)
        }
        val pm = context.packageManager
        val candidates = mutableListOf<Intent>()

        if (!resolvedPackage.isNullOrBlank()) {
            pm.getLaunchIntentForPackage(resolvedPackage)?.let { candidates.add(it) }
        }

        when (appId) {
            "dialer" -> {
                candidates.add(Intent(Intent.ACTION_DIAL))
                candidates.add(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")))
            }
            "sms" -> {
                candidates.add(
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
                )
                candidates.add(Intent(Intent.ACTION_VIEW, Uri.parse("sms:")))
            }
            "contacts" -> {
                candidates.add(
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS)
                )
                candidates.add(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
            }
        }

        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    fun launchAllowedPackage(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return try {
            MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
            FocusSessionStore.markAllowedExternalLaunch(packageName = packageName)
            val snap = FocusSessionStore.getSnapshot(context)
            if (snap.isActive && snap.remainingMs > 0L) {
                FocusOverlayLockManager.showAllowedAppReturnPill(context, snap)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun refreshDynamicCacheIfNeeded(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (cachedDynamicAtRealtimeMs > 0L && (now - cachedDynamicAtRealtimeMs) < CACHE_TTL_MS) {
            return
        }

        val essentials = HashSet<String>()
        val launchers = HashSet<String>()
        val pm = context.packageManager

        // Resolve Home launchers so pressing Home snaps the user back to the Focus Timer
        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let { launchers.add(it) }
            pm.queryIntentActivities(homeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { launchers.add(it) }
        } catch (_: Exception) {
        }
        launchers.remove(context.packageName)
        launchers.remove("android")

        // Enabled & default Soft Keyboards / IMEs
        try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList
                ?.mapNotNull { it.packageName }
                ?.forEach { essentials.add(it) }

            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            if (!defaultIme.isNullOrBlank()) {
                ComponentName.unflattenFromString(defaultIme)?.packageName?.let { essentials.add(it) }
            }
        } catch (_: Exception) {
        }

        // Default & installed Dialer, Emergency, SMS, and Contacts apps
        try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let { essentials.add(it) }
        } catch (_: Exception) {
        }
        try {
            Telephony.Sms.getDefaultSmsPackage(context)?.takeIf { it.isNotBlank() }?.let { essentials.add(it) }
        } catch (_: Exception) {
        }
        try {
            val dialIntent = Intent(Intent.ACTION_DIAL)
            dialIntent.resolveActivity(pm)?.packageName?.let { essentials.add(it) }
            pm.queryIntentActivities(dialIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { essentials.add(it) }

            Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).resolveActivity(pm)?.packageName
                ?.let { essentials.add(it) }

            val smsIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
            smsIntent.resolveActivity(pm)?.packageName?.let { essentials.add(it) }
            pm.queryIntentActivities(smsIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { essentials.add(it) }

            val smsViewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("sms:"))
            smsViewIntent.resolveActivity(pm)?.packageName?.let { essentials.add(it) }

            val contactsCat = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CONTACTS)
            contactsCat.resolveActivity(pm)?.packageName?.let { essentials.add(it) }
            pm.queryIntentActivities(contactsCat, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { essentials.add(it) }

            val contactsView = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
            contactsView.resolveActivity(pm)?.packageName?.let { essentials.add(it) }
            pm.queryIntentActivities(contactsView, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { essentials.add(it) }
        } catch (_: Exception) {
        }

        essentials.remove("android")
        // Never accidentally allow a launcher via an unrelated intent resolution
        essentials.removeAll(launchers)

        cachedDynamicEssentials = essentials
        cachedLaunchers = launchers
        cachedDynamicAtRealtimeMs = now
    }
}
