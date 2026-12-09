package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityAllowlistTest {

    private val selfPkg = "com.smartfocusai.app"
    private val slots = setOf("com.notion.id", "com.anki.droid")
    private val dynamicEssentials = setOf(
        "com.custom.keyboard.ime",
        "com.custom.oem.dialer",
        "com.custom.oem.sms",
        "com.custom.oem.contacts"
    )
    private val dynamicLaunchers = setOf(
        "com.custom.oem.launcher"
    )

    @Test
    fun alwaysAllowsSelfDialerSmsContactsEmergencyKeyboardsAndPickers() {
        val safePackages = listOf(
            selfPkg,
            "com.android.systemui",
            "com.google.android.permissioncontroller",
            "com.google.android.documentsui",
            "com.google.android.providers.media.module",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.samsung.android.dialer",
            "com.google.android.dialer",
            "com.android.incallui",
            "com.android.emergency",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.miui.mms",
            "com.google.android.contacts",
            "com.samsung.android.app.contacts",
            "com.miui.contacts",
            "com.android.contacts",
            "com.custom.keyboard.ime",
            "com.custom.oem.dialer",
            "com.custom.oem.sms",
            "com.custom.oem.contacts"
        )

        safePackages.forEach { pkg ->
            assertEquals(
                "Expected $pkg to be ALLOW in ALLOWLIST_SLOTS",
                PackageLockAction.ALLOW,
                PackageAllowlistPolicy.evaluate(
                    packageName = pkg,
                    selfPackage = selfPkg,
                    blockMode = FocusBlockMode.ALLOWLIST_SLOTS,
                    slotPackages = slots,
                    dynamicEssentialPackages = dynamicEssentials,
                    launcherPackages = dynamicLaunchers
                )
            )
            assertEquals(
                "Expected $pkg to be ALLOW in DEEP_LOCK",
                PackageLockAction.ALLOW,
                PackageAllowlistPolicy.evaluate(
                    packageName = pkg,
                    selfPackage = selfPkg,
                    blockMode = FocusBlockMode.DEEP_LOCK,
                    slotPackages = slots,
                    dynamicEssentialPackages = dynamicEssentials,
                    launcherPackages = dynamicLaunchers
                )
            )
        }
    }

    @Test
    fun snapsHomeLaunchersAndRecentsBackToFocusTimer() {
        val launchers = listOf(
            "com.google.android.apps.nexuslauncher",
            "com.sec.android.app.launcher",
            "com.miui.home",
            "com.realme.launcher",
            "com.bbk.launcher2",
            "com.vivo.launcher",
            "com.vivo.upslide",
            "com.iqoo.launcher",
            "com.transsion.hilauncher",
            "com.custom.oem.launcher"
        )
        launchers.forEach { pkg ->
            assertEquals(
                "Expected launcher $pkg to RETURN_TO_TIMER",
                PackageLockAction.RETURN_TO_TIMER,
                PackageAllowlistPolicy.evaluate(
                    packageName = pkg,
                    selfPackage = selfPkg,
                    blockMode = FocusBlockMode.ALLOWLIST_SLOTS,
                    slotPackages = slots,
                    dynamicEssentialPackages = dynamicEssentials,
                    launcherPackages = dynamicLaunchers
                )
            )
        }

        // SystemUI Recents / Overview window must also snap back to timer
        assertEquals(
            PackageLockAction.RETURN_TO_TIMER,
            PackageAllowlistPolicy.evaluate(
                packageName = "com.android.systemui",
                className = "com.android.systemui.recents.RecentsActivity",
                selfPackage = selfPkg,
                blockMode = FocusBlockMode.ALLOWLIST_SLOTS,
                slotPackages = slots,
                dynamicEssentialPackages = dynamicEssentials,
                launcherPackages = dynamicLaunchers
            )
        )
    }

    @Test
    fun slotAppsAllowedOnlyInAllowlistModeNotDeepLock() {
        assertTrue(
            PackageAllowlistPolicy.isAllowed(
                "com.notion.id", selfPkg, FocusBlockMode.ALLOWLIST_SLOTS, slots, dynamicEssentials, dynamicLaunchers
            )
        )
        assertFalse(
            PackageAllowlistPolicy.isAllowed(
                "com.notion.id", selfPkg, FocusBlockMode.DEEP_LOCK, slots, dynamicEssentials, dynamicLaunchers
            )
        )
    }

    @Test
    fun blocksDistractingAppsAndSettingsInBothModes() {
        val blocked = listOf(
            "com.instagram.android",
            "com.google.android.youtube",
            "com.facebook.katana",
            "com.reddit.frontpage",
            "com.android.settings"
        )
        blocked.forEach { pkg ->
            assertEquals(
                PackageLockAction.BLOCK_WITH_SHIELD,
                PackageAllowlistPolicy.evaluate(
                    packageName = pkg,
                    selfPackage = selfPkg,
                    blockMode = FocusBlockMode.ALLOWLIST_SLOTS,
                    slotPackages = slots,
                    dynamicEssentialPackages = dynamicEssentials,
                    launcherPackages = dynamicLaunchers
                )
            )
            assertEquals(
                PackageLockAction.BLOCK_WITH_SHIELD,
                PackageAllowlistPolicy.evaluate(
                    packageName = pkg,
                    selfPackage = selfPkg,
                    blockMode = FocusBlockMode.DEEP_LOCK,
                    slotPackages = slots,
                    dynamicEssentialPackages = dynamicEssentials,
                    launcherPackages = dynamicLaunchers
                )
            )
        }
    }

    @Test
    fun allowsAndroidIntentResolversAndExtendedOemCommunicationPackages() {
        val allowed = listOf(
            "com.android.intentresolver",
            "com.google.android.intentresolver",
            "com.samsung.android.app.telephonyui",
            "com.nothing.dialer",
            "com.transsion.dialer",
            "com.sh.smart.caller",
            "com.realme.contacts",
            "com.huawei.contacts",
            "com.hihonor.contacts",
            "com.hihonor.mms",
            "com.transsion.mms"
        )
        allowed.forEach { pkg ->
            assertEquals(
                "Expected $pkg to be ALLOW during active focus",
                PackageLockAction.ALLOW,
                PackageAllowlistPolicy.evaluate(
                    packageName = pkg,
                    selfPackage = selfPkg,
                    blockMode = FocusBlockMode.DEEP_LOCK,
                    slotPackages = emptySet(),
                    dynamicEssentialPackages = emptySet(),
                    launcherPackages = dynamicLaunchers
                )
            )
        }
    }

    @Test
    fun strictOfficialSettingsAllowlistRejectsSpoofedPackages() {
        org.junit.Assert.assertTrue(PackageAllowlistPolicy.isOfficialSettingsPackage("com.android.settings"))
        org.junit.Assert.assertTrue(PackageAllowlistPolicy.isOfficialSettingsPackage("com.samsung.android.settings"))
        org.junit.Assert.assertTrue(PackageAllowlistPolicy.isOfficialSettingsPackage("com.miui.securitycenter"))
        org.junit.Assert.assertTrue(PackageAllowlistPolicy.isOfficialSettingsPackage("com.coloros.safecenter"))
        org.junit.Assert.assertFalse(PackageAllowlistPolicy.isOfficialSettingsPackage("com.fake.settings.game"))
        org.junit.Assert.assertFalse(PackageAllowlistPolicy.isOfficialSettingsPackage("com.instagram.settings"))
        org.junit.Assert.assertFalse(PackageAllowlistPolicy.isOfficialSettingsPackage("com.mysettingsapp.browser"))
    }

    @Test
    fun androidPhotoPickerTtsAllowedAndSiblingPrefixSpoofingBlocked() {
        listOf(
            "com.android.photopicker",
            "com.google.android.photopicker",
            "com.google.android.tts"
        ).forEach { pkg ->
            assertEquals(
                PackageLockAction.ALLOW,
                PackageAllowlistPolicy.evaluate(
                    packageName = pkg,
                    selfPackage = selfPkg,
                    blockMode = FocusBlockMode.DEEP_LOCK,
                    slotPackages = emptySet(),
                    dynamicEssentialPackages = emptySet(),
                    launcherPackages = dynamicLaunchers
                )
            )
        }

        // Sibling package without dot boundary must be blocked!
        listOf(
            "com.android.dialerfake",
            "com.google.android.dialerclone",
            "com.google.android.inputmethodgame"
        ).forEach { spoof ->
            assertEquals(
                PackageLockAction.BLOCK_WITH_SHIELD,
                PackageAllowlistPolicy.evaluate(
                    packageName = spoof,
                    selfPackage = selfPkg,
                    blockMode = FocusBlockMode.DEEP_LOCK,
                    slotPackages = emptySet(),
                    dynamicEssentialPackages = emptySet(),
                    launcherPackages = dynamicLaunchers
                )
            )
        }
    }
}
