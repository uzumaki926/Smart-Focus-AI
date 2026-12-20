package com.smartfocusai.app

import android.util.Log

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

/** Live health status of Smart Focus AI's Accessibility shield (detects OEM background kills). */
enum class AccessibilityHealth {
    ACTIVE,
    KILLED_BY_SYSTEM,
    DISABLED
}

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
        "com.android.photopicker",
        "com.google.android.photopicker",
        "com.android.providers.media.module",
        "com.google.android.providers.media.module",
        "com.android.intentresolver",
        "com.google.android.intentresolver",
        "com.google.android.tts",
        "com.google.android.as",
        "com.samsung.android.biometrics.app.setting",
        "com.huawei.android.internal.app"
    )

    /** Strict OEM Settings & permission-manager packages allowed ONLY during explicit permission setup. */
    private val officialOemSettingsPackages = setOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.miui.securitycenter",
        "com.miui.permcenter",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.oppo.safe",
        "com.iqoo.secure",
        "com.vivo.permissionmanager",
        "com.huawei.systemmanager",
        "com.hihonor.systemmanager",
        "com.asus.mobilemanager",
        "com.transsion.phonemaster",
        "com.oneplus.security"
    )

    fun isOfficialSettingsPackage(packageName: String): Boolean =
        packageName.trim() in officialOemSettingsPackages

    /** Matches exact package or true dot-separated subpackage (prevents sibling spoofing). */
    private fun matchesPackagePrefix(pkg: String, prefix: String): Boolean =
        pkg == prefix || pkg.startsWith("$prefix.")

    private val essentialCommunicationAndImePrefixes = listOf(
        // Dialer, Phone, InCall, Emergency (AOSP, Google, Samsung, Xiaomi, OnePlus, Oppo/Realme, Vivo, Nothing, Moto, Huawei/Honor, Transsion/Infinix/Tecno)
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.incallui",
        "com.google.android.incallui",
        "com.android.phone",
        "com.android.emergency",
        "com.google.android.safetyhub",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.samsung.android.app.telephonyui",
        "com.oneplus.dialer",
        "com.oplus.dialer",
        "com.coloros.dialer",
        "com.vivo.dialer",
        "com.miui.dialer",
        "com.nothing.dialer",
        "com.transsion.dialer",
        "com.sh.smart.caller",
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
        "com.huawei.mms",
        "com.hihonor.mms",
        "com.transsion.mms",
        // Contacts
        "com.android.contacts",
        "com.google.android.contacts",
        "com.samsung.android.app.contacts",
        "com.miui.contacts",
        "com.oneplus.contacts",
        "com.oplus.contacts",
        "com.coloros.contacts",
        "com.realme.contacts",
        "com.vivo.contacts",
        "com.motorola.contacts",
        "com.huawei.contacts",
        "com.hihonor.contacts",
        "com.transsion.contacts",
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
        "com.miui.newhome",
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
        if (essentialCommunicationAndImePrefixes.any { matchesPackagePrefix(pkg, it) }) {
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

    private const val TAG = "AccessibilityHelper"

    private const val CACHE_TTL_MS = 15_000L

    @Volatile
    private var cachedDynamicEssentials: Set<String> = emptySet()

    @Volatile
    private var cachedDynamicImes: Set<String> = emptySet()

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
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
        }

        // Secondary fallback: Settings.Secure master toggle + enabled services string
        val masterEnabled = try {
            Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                0
            ) == 1
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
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
    } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
        false
    }

    /** True when at least one hard screen-lock mechanism (Overlay or Accessibility) is granted. */
    fun hasAnyHardLockPermission(context: Context): Boolean =
        hasOverlayPermission(context) || isEnabled(context)

    /** Returns whether the Accessibility shield is actively connected, killed by OEM battery manager, or disabled. */
    fun getServiceHealth(context: Context): AccessibilityHealth {
        if (!isEnabled(context)) return AccessibilityHealth.DISABLED
        if (AppBlockerService.isLiveConnected) return AccessibilityHealth.ACTIVE
        // Verify AccessibilityManager also lists a live running binding
        val amRunning = try {
            val expected = ComponentName(context, AppBlockerService::class.java)
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            am != null && am.isEnabled && am.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK
            ).any { info ->
                val si = info.resolveInfo?.serviceInfo
                si != null && si.packageName == expected.packageName && si.name == expected.className
            }
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
            false
        }
        return if (amRunning && AppBlockerService.isLiveConnected) {
            AccessibilityHealth.ACTIVE
        } else {
            AccessibilityHealth.KILLED_BY_SYSTEM
        }
    }

    /** True when Android will NOT put Smart Focus AI to sleep or kill its Accessibility service. */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean = try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
        false
    }

    /** Opens standard Battery Optimization list (no Play-Store-restricted permission required). */
    fun openBatteryOptimizationSettings(context: Context) {
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        markPermissionSetupIfIncomplete(context)
        val candidates = listOf(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
            }
        }
        Toast.makeText(context, "Open Settings → Apps → Smart Focus AI → Battery → Unrestricted", Toast.LENGTH_LONG).show()
    }

    /** Attempts to open OEM Auto-Start / Background Launch screen (Xiaomi, Realme, Oppo, Vivo, OnePlus, Samsung). */
    fun openOemAutoStartSettings(context: Context): Boolean {
        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        markPermissionSetupIfIncomplete(context)
        val oemIntents = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
            ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity")
        )
        val pm = context.packageManager
        for (cn in oemIntents) {
            val intent = Intent().setComponent(cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolves = runCatching { pm.resolveActivity(intent, 0) != null }.getOrDefault(false)
            if (resolves) {
                if (runCatching { context.startActivity(intent) }.isSuccess) return true
            }
        }
        openAppInfoSettings(context)
        return false
    }

    /** Returns concise manufacturer-specific tip to stop OEMs from killing Accessibility/Timer. */
    fun getOemManufacturerTip(): String {
        val brand = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        return when {
            brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") ->
                "Xiaomi / MIUI / HyperOS: Set Battery Saver → No restrictions, enable Autostart, and lock Smart Focus AI in Recents."
            brand.contains("realme") || brand.contains("oppo") || brand.contains("oneplus") ->
                "Realme / Oppo / OnePlus: Open App Info → Battery → Allow background activity & Allow auto-launch."
            brand.contains("vivo") || brand.contains("iqoo") ->
                "Vivo / iQOO: Enable Autostart & High background power consumption so App Shield never pauses."
            brand.contains("samsung") ->
                "Samsung OneUI: Open App Info → Battery → Unrestricted (remove from Sleeping / Deep sleeping apps)."
            brand.contains("huawei") || brand.contains("honor") ->
                "Huawei / Honor: App launch → Manage manually → enable Auto-launch & Run in background."
            brand.contains("infinix") || brand.contains("tecno") || brand.contains("itel") ->
                "Infinix / Tecno: Allow Auto-start in Phone Master and set Battery to Unrestricted."
            else ->
                "Set Battery usage to Unrestricted in App Info so Android never pauses your Focus Shield."
        }
    }

    /** True when a transient system/IME/picker package should NOT show the external "Return to Timer" pill. */
    fun isSystemChromeOrIme(context: Context, packageName: String): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty() || pkg == "android" || pkg == "com.android.systemui") return true
        if (pkg in cachedDynamicImes) return true
        if (pkg.contains("permissioncontroller") ||
            pkg.contains("documentsui") ||
            pkg.contains("photopicker") ||
            pkg.contains("providers.media.module") ||
            pkg.contains("intentresolver") ||
            pkg == "com.google.android.tts" ||
            pkg == "com.google.android.as"
        ) {
            return true
        }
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
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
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
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
            try {
                val fallback = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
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
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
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
        refreshDynamicCacheIfNeeded(context)

        // Allow an intentionally launched external app (Phone, SMS, Contacts, Study Slot, or
        // allowed study slot app) for as long as the user stayed inside that launch without going Home.
        val intentionalPkg = FocusSessionStore.getAllowedExternalPackageName()
        if (!intentionalPkg.isNullOrBlank() &&
            packageName == intentionalPkg &&
            packageName !in cachedLaunchers &&
            !PackageAllowlistPolicy.isRecentsWindow(packageName, className)
        ) {
            return PackageLockAction.ALLOW
        }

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
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
            null
        }

        val smsPkg = try {
            Telephony.Sms.getDefaultSmsPackage(context)?.takeIf { it.isNotBlank() && it != "android" }
                ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
                    .resolveActivity(pm)?.packageName?.takeIf { it != "android" }
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("sms:"))
                    .resolveActivity(pm)?.packageName?.takeIf { it != "android" }
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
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
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
            null
        }

        return listOf(
            EssentialQuickApp(id = "dialer", label = "Phone", packageName = dialerPkg),
            EssentialQuickApp(id = "sms", label = "SMS", packageName = smsPkg),
            EssentialQuickApp(id = "contacts", label = "Contacts", packageName = contactsPkg)
        )
    }

    private fun findFirstLaunchablePackage(pm: PackageManager, candidates: List<String>): String? {
        for (pkg in candidates) {
            if (runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null) {
                return pkg
            }
        }
        return null
    }

    private fun buildBalAllowedOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        return try {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
                .toBundle()
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
            null
        }
    }

    /**
     * Launches an external allowed app reliably across Android 8–15, whether triggered from the
     * foreground Compose Activity OR from the full-screen `TYPE_APPLICATION_OVERLAY` lock window
     * (where Android 14/15 BAL silently drops plain `appCtx.startActivity` without opt-in).
     */
    internal fun startExternalActivityReliably(
        context: Context,
        intent: Intent,
        waitAfterPinRelease: Boolean = false
    ): Boolean {
        val appCtx = context.applicationContext
        val fgAct = (context as? Activity)?.takeIf { !it.isFinishing && !it.isDestroyed }
            ?: MainActivity.getForegroundActivity()

        val prepared = Intent(intent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launchBlock = {
            var launched = false
            if (fgAct != null) {
                try {
                    fgAct.startActivity(prepared)
                    launched = true
                } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
                }
            }
            if (!launched) {
                val balOpts = buildBalAllowedOptions()
                // PendingIntent.send with MODE_BACKGROUND_ACTIVITY_START_ALLOWED passes Android 14/15 BAL
                // checks when launched from a SYSTEM_ALERT_WINDOW overlay while MainActivity is paused.
                try {
                    val reqCode = ((SystemClock.elapsedRealtime() and 0xFFFFL).toInt()) + 2100
                    val pi = PendingIntent.getActivity(
                        appCtx,
                        reqCode,
                        prepared,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    if (balOpts != null) {
                        pi.send(appCtx, 0, null, null, null, null, balOpts)
                    } else {
                        pi.send()
                    }
                    launched = true
                } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
                }
            }
            if (!launched) {
                try {
                    val balOpts = buildBalAllowedOptions()
                    if (balOpts != null) {
                        appCtx.startActivity(prepared, balOpts)
                    } else {
                        appCtx.startActivity(prepared)
                    }
                    launched = true
                } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
                }
            }
            launched
        }

        return if (waitAfterPinRelease) {
            // Give Android LockTask ~180ms to finish exiting Screen Pinning before starting external app
            Handler(Looper.getMainLooper()).postDelayed({ launchBlock() }, 180L)
            true
        } else {
            launchBlock()
        }
    }

    private fun resolveExplicitLaunchIntent(pm: PackageManager, packageName: String): Intent? {
        runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull()?.let { return it }
        return try {
            val query = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(packageName)
            val ri = pm.queryIntentActivities(query, 0).firstOrNull() ?: return null
            val actInfo = ri.activityInfo ?: return null
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName(actInfo.packageName, actInfo.name))
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
            null
        }
    }

    fun launchEssentialApp(context: Context, appId: String, resolvedPackage: String? = null): Boolean {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        val candidates = mutableListOf<Pair<Intent, String?>>()

        if (!resolvedPackage.isNullOrBlank()) {
            resolveExplicitLaunchIntent(pm, resolvedPackage)?.let { candidates.add(it to resolvedPackage) }
        }

        val fallbackPkgs = when (appId) {
            "dialer" -> listOf(
                "com.google.android.dialer",
                "com.samsung.android.dialer",
                "com.android.dialer",
                "com.oneplus.dialer",
                "com.oplus.dialer",
                "com.coloros.dialer",
                "com.miui.dialer",
                "com.android.contacts",
                "com.sh.smart.caller"
            )
            "sms" -> listOf(
                "com.google.android.apps.messaging",
                "com.samsung.android.messaging",
                "com.android.mms",
                "com.miui.mms",
                "com.oneplus.mms",
                "com.oplus.mms",
                "com.coloros.mms",
                "com.android.messaging"
            )
            else -> listOf(
                "com.google.android.contacts",
                "com.samsung.android.app.contacts",
                "com.android.contacts",
                "com.miui.contacts",
                "com.oneplus.contacts",
                "com.oplus.contacts",
                "com.coloros.contacts",
                "com.vivo.contacts"
            )
        }

        when (appId) {
            "dialer" -> {
                candidates.add(Intent(Intent.ACTION_DIAL) to resolvedPackage)
                candidates.add(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")) to resolvedPackage)
            }
            "sms" -> {
                candidates.add(
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING) to resolvedPackage
                )
                candidates.add(Intent(Intent.ACTION_VIEW, Uri.parse("sms:")) to resolvedPackage)
            }
            "contacts" -> {
                candidates.add(
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS) to resolvedPackage
                )
                candidates.add(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI) to resolvedPackage)
                candidates.add(Intent(Intent.ACTION_VIEW, Uri.parse("content://contacts/people/")) to resolvedPackage)
            }
        }

        val fallbackPkg = findFirstLaunchablePackage(pm, fallbackPkgs)
        if (!fallbackPkg.isNullOrBlank() && fallbackPkg != resolvedPackage) {
            resolveExplicitLaunchIntent(pm, fallbackPkg)?.let { candidates.add(it to fallbackPkg) }
        }

        // Verify candidate actually resolves before dropping the lock overlay
        val picked = candidates.firstOrNull { (intent, _) ->
            intent.component != null || runCatching { intent.resolveActivity(pm) }.getOrNull() != null
        } ?: candidates.firstOrNull() ?: return false

        val (targetIntent, pkgHint) = picked
        val targetPkg = pkgHint
            ?: targetIntent.component?.packageName
            ?: targetIntent.`package`
            ?: runCatching { targetIntent.resolveActivity(pm)?.packageName }
                .getOrNull()
                ?.takeIf { it != "android" }

        val wasPinned = MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        val launchedFromOverlay = !MainActivity.isForeground && FocusOverlayLockManager.isFullScreenShowing
        FocusSessionStore.markAllowedExternalLaunch(packageName = targetPkg)
        FocusTimerService.notifyAllowedAppLaunching(targetPkg)

        val snap = FocusSessionStore.getSnapshot(appCtx)
        var launched = false
        for ((intent, _) in listOf(picked) + candidates.filter { it !== picked }) {
            if (startExternalActivityReliably(context, intent, waitAfterPinRelease = wasPinned)) {
                launched = true
                break
            }
        }

        if (launched) {
            if (snap.isActive && snap.remainingMs > 0L) {
                if (launchedFromOverlay) {
                    // Keep the focused TYPE_APPLICATION_OVERLAY window alive ~90ms so Android 10–15
                    // & OEM ROMs (MIUI/HyperOS/ColorOS/OneUI) grant BAL_ALLOW_SAW_PERMISSION cleanly,
                    // then swap directly to the floating return capsule without flashing Home.
                    Handler(Looper.getMainLooper()).postDelayed({
                        val latest = FocusSessionStore.getSnapshot(appCtx)
                        if (latest.isActive && latest.remainingMs > 0L && FocusSessionStore.hasActiveAllowedExternalSession()) {
                            FocusOverlayLockManager.showAllowedAppReturnPill(appCtx, latest)
                        }
                    }, 90L)
                } else {
                    FocusOverlayLockManager.showAllowedAppReturnPill(appCtx, snap)
                }
            }
            return true
        }

        // All attempts failed — restore lock state cleanly
        FocusSessionStore.clearAllowedExternalSession()
        if (snap.isActive && snap.remainingMs > 0L && !MainActivity.isForeground) {
            FocusOverlayLockManager.showFullScreenLock(appCtx, snap)
        }
        return false
    }

    fun launchAllowedPackage(context: Context, packageName: String): Boolean {
        val appCtx = context.applicationContext
        val intent = resolveExplicitLaunchIntent(appCtx.packageManager, packageName) ?: return false
        val wasPinned = MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
        val launchedFromOverlay = !MainActivity.isForeground && FocusOverlayLockManager.isFullScreenShowing
        FocusSessionStore.markAllowedExternalLaunch(packageName = packageName)
        FocusTimerService.notifyAllowedAppLaunching(packageName)

        val snap = FocusSessionStore.getSnapshot(appCtx)
        val ok = startExternalActivityReliably(context, intent, waitAfterPinRelease = wasPinned)
        if (ok) {
            if (snap.isActive && snap.remainingMs > 0L) {
                if (launchedFromOverlay) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        val latest = FocusSessionStore.getSnapshot(appCtx)
                        if (latest.isActive && latest.remainingMs > 0L && FocusSessionStore.hasActiveAllowedExternalSession()) {
                            FocusOverlayLockManager.showAllowedAppReturnPill(appCtx, latest)
                        }
                    }, 90L)
                } else {
                    FocusOverlayLockManager.showAllowedAppReturnPill(appCtx, snap)
                }
            }
        } else {
            FocusSessionStore.clearAllowedExternalSession()
            if (snap.isActive && snap.remainingMs > 0L && !MainActivity.isForeground) {
                FocusOverlayLockManager.showFullScreenLock(appCtx, snap)
            }
        }
        return ok
    }

    private fun refreshDynamicCacheIfNeeded(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (cachedDynamicAtRealtimeMs > 0L && (now - cachedDynamicAtRealtimeMs) < CACHE_TTL_MS) {
            return
        }

        val essentials = HashSet<String>()
        val imes = HashSet<String>()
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
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
        }
        launchers.remove(context.packageName)
        launchers.remove("android")

        // Enabled & default Soft Keyboards / IMEs
        try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList
                ?.mapNotNull { it.packageName }
                ?.forEach {
                    essentials.add(it)
                    imes.add(it)
                }

            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            if (!defaultIme.isNullOrBlank()) {
                ComponentName.unflattenFromString(defaultIme)?.packageName?.let {
                    essentials.add(it)
                    imes.add(it)
                }
            }
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
        }

        // Default & installed Dialer, Emergency, SMS, and Contacts apps
        try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let { essentials.add(it) }
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
        }
        try {
            Telephony.Sms.getDefaultSmsPackage(context)?.takeIf { it.isNotBlank() }?.let { essentials.add(it) }
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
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
        } catch (e: Exception) { Log.w(TAG, "swallowed exception", e);
        }

        essentials.remove("android")
        // Never accidentally allow a launcher via an unrelated intent resolution
        essentials.removeAll(launchers)

        cachedDynamicEssentials = essentials
        cachedDynamicImes = imes
        cachedLaunchers = launchers
        cachedDynamicAtRealtimeMs = now
    }
}
