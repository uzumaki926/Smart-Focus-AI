package com.smartfocusai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityAllowlistTest {

    private val selfPkg = "com.smartfocusai.app"
    private val slots = setOf("com.notion.id", "com.anki.droid")
    private val dynamicEssentials = setOf(
        "com.custom.oem.launcher",
        "com.custom.keyboard.ime",
        "com.custom.oem.dialer"
    )

    @Test
    fun alwaysAllowsSelfSystemLaunchersKeyboardsAndDialers() {
        val safePackages = listOf(
            selfPkg,
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.permissioncontroller",
            "com.google.android.apps.nexuslauncher",
            "com.sec.android.app.launcher",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.samsung.android.dialer",
            "com.android.emergency",
            "com.custom.oem.launcher",
            "com.custom.keyboard.ime",
            "com.custom.oem.dialer"
        )

        safePackages.forEach { pkg ->
            assertTrue(
                "Expected $pkg to be allowed in ALLOWLIST_SLOTS",
                PackageAllowlistPolicy.isAllowed(pkg, selfPkg, FocusBlockMode.ALLOWLIST_SLOTS, slots, dynamicEssentials)
            )
            assertTrue(
                "Expected $pkg to be allowed in DEEP_LOCK",
                PackageAllowlistPolicy.isAllowed(pkg, selfPkg, FocusBlockMode.DEEP_LOCK, slots, dynamicEssentials)
            )
        }
    }

    @Test
    fun slotAppsAllowedOnlyInAllowlistModeNotDeepLock() {
        assertTrue(
            PackageAllowlistPolicy.isAllowed("com.notion.id", selfPkg, FocusBlockMode.ALLOWLIST_SLOTS, slots, dynamicEssentials)
        )
        assertFalse(
            PackageAllowlistPolicy.isAllowed("com.notion.id", selfPkg, FocusBlockMode.DEEP_LOCK, slots, dynamicEssentials)
        )
    }

    @Test
    fun blocksUnselectedDistractingAppsInBothModes() {
        val blocked = listOf(
            "com.instagram.android",
            "com.google.android.youtube",
            "com.facebook.katana",
            "com.reddit.frontpage"
        )
        blocked.forEach { pkg ->
            assertFalse(
                PackageAllowlistPolicy.isAllowed(pkg, selfPkg, FocusBlockMode.ALLOWLIST_SLOTS, slots, dynamicEssentials)
            )
            assertFalse(
                PackageAllowlistPolicy.isAllowed(pkg, selfPkg, FocusBlockMode.DEEP_LOCK, slots, dynamicEssentials)
            )
        }
    }
}
