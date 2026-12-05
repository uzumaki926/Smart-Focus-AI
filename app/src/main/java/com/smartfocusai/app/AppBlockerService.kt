package com.smartfocusai.app

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class AppBlockerService : AccessibilityService() {

    private var lastBlockedPackage: String? = null
    private var lastBlockedRealtimeMs: Long = 0L
    private var lastTimerSnapRealtimeMs: Long = 0L
    private var lastDelegationScanRt: Long = 0L
    private var lastLimitRotationRt: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityHelper.invalidateAllowlistCache()
        lastBlockedPackage = null
        lastBlockedRealtimeMs = 0L
        lastTimerSnapRealtimeMs = 0L
        lastDelegationScanRt = 0L
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType

        // Handle TYPE_WINDOW_CONTENT_CHANGED *strictly* during an active, user-initiated AI image
        // handoff targeting the chosen installed AI app — immediate zero-cost exit otherwise.
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val evtPkg = event.packageName?.toString()?.trim().orEmpty()
            if (evtPkg.isNotEmpty() && InstalledAiAppBridge.isDelegationLiveFor(evtPkg)) {
                assistActiveAiDelegation(evtPkg)
            }
            return
        }

        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }

        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) return

        val rawPkg = event.packageName?.toString()?.trim().orEmpty()
        val packageName = rawPkg.ifEmpty {
            if (InstalledAiAppBridge.getActiveSession() != null) {
                runCatching { rootInActiveWindow?.packageName?.toString()?.trim().orEmpty() }.getOrDefault("")
            } else {
                ""
            }
        }
        if (packageName.isEmpty()) return

        // If user is currently inside an installed AI app for an AI Tutor image request, run scoped helper.
        if (InstalledAiAppBridge.isDelegationLiveFor(packageName)) {
            assistActiveAiDelegation(packageName)
        }

        // Skip transient overlays such as toasts, tooltips, volume HUD, and input-method windows.
        val className = event.className?.toString().orEmpty()
        if (className.endsWith("Toast\$TN") ||
            className.contains("InputMethod", ignoreCase = true) ||
            className.endsWith("PopupWindow\$PopupDecorView") ||
            className.contains("VolumeDialog", ignoreCase = true)
        ) {
            return
        }

        // Auto-complete cleanly if the session expired before the service timer ticked.
        val expiredSummary = FocusSessionStore.reconcileIfExpired(this)
        if (expiredSummary != null) {
            FocusOverlayLockManager.hideAll(this)
            FocusTimerService.showCompletionNotification(this, expiredSummary)
            lastBlockedPackage = null
            return
        }

        if (!FocusSessionStore.isFocusScreenLocked(this)) {
            lastBlockedPackage = null
            return
        }

        // Allow Android Settings temporarily ONLY while user explicitly tapped our setup button
        // to grant a missing lock permission (Overlay / Usage Access).
        if (FocusSessionStore.isPermissionSetupInProgress() &&
            (packageName == "com.android.settings" || packageName.contains("settings", ignoreCase = true))
        ) {
            return
        }

        val snapshot = FocusSessionStore.getSnapshot(this)
        val action = AccessibilityHelper.evaluatePackageDuringFocus(
            context = this,
            packageName = packageName,
            className = className,
            blockMode = snapshot.blockMode
        )

        val nowRt = SystemClock.elapsedRealtime()
        when (action) {
            PackageLockAction.ALLOW -> {
                if (packageName == this.packageName) {
                    lastBlockedPackage = null
                    // Keep overlay visible only if MainActivity/FocusBlockActivity are NOT actually showing
                    if (MainActivity.isForeground || FocusBlockActivity.isForeground) {
                        FocusOverlayLockManager.hideAfterActivityDrawn(this, delayMs = 90L)
                    }
                } else if (!AccessibilityHelper.isSystemChromeOrIme(this, packageName)) {
                    // User entered an allowed external app (Phone, SMS, Contacts, Study Slot, or Delegated AI App)
                    lastBlockedPackage = null
                    FocusOverlayLockManager.showAllowedAppReturnPill(this, snapshot)
                }
            }

            PackageLockAction.RETURN_TO_TIMER -> {
                // User pressed Home or opened Recents/Overview — lock immediately with ZERO flashing!
                lastBlockedPackage = null
                FocusSessionStore.clearAllowedExternalSession()
                if (AccessibilityHelper.hasOverlayPermission(this)) {
                    // Single persistent overlay — do NOT hammer startActivity() which collides & flashes!
                    FocusOverlayLockManager.showFullScreenLock(this, snapshot)
                    return
                }
                if ((nowRt - lastTimerSnapRealtimeMs) < 1_400L) return
                lastTimerSnapRealtimeMs = nowRt
                if (PackageAllowlistPolicy.isRecentsWindow(packageName, className)) {
                    runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
                }
                FocusTimerService.bringFocusTimerToFront(this, "Focus")
            }

            PackageLockAction.BLOCK_WITH_SHIELD -> {
                FocusSessionStore.clearAllowedExternalSession()
                val hasOverlay = AccessibilityHelper.hasOverlayPermission(this)
                if (lastBlockedPackage == packageName && (nowRt - lastBlockedRealtimeMs) < 1_800L) {
                    if (hasOverlay && !FocusOverlayLockManager.isFullScreenShowing) {
                        FocusOverlayLockManager.showFullScreenLock(this, snapshot, blockedPackage = packageName)
                    }
                    return
                }
                lastBlockedPackage = packageName
                lastBlockedRealtimeMs = nowRt

                val attemptCount = FocusSessionStore.recordBlockedAttempt(this, packageName)
                FocusTimerService.refreshNotificationIfRunning(this)
                if (hasOverlay) {
                    // Single smooth opaque overlay — no competing FocusBlockActivity flash loop!
                    FocusOverlayLockManager.showFullScreenLock(
                        this,
                        FocusSessionStore.getSnapshot(this),
                        blockedPackage = packageName
                    )
                } else {
                    FocusTimerService.launchBlockShield(this, packageName, attemptCount)
                }
            }
        }
    }

    /**
     * Scoped, throttled helper invoked ONLY when the user actively delegated an image-generation
     * request to `targetPackage`.
     * 1. Detects quota / rate-limit banners and automatically rotates to the next installed AI app
     *    (or returns to Smart Focus AI to fall back to the built-in generator if all apps are limited).
     * 2. Once per handoff, populates the AI app's non-password prompt input and clicks Send/Generate.
     */
    private fun assistActiveAiDelegation(targetPackage: String) {
        val nowRt = SystemClock.elapsedRealtime()
        if ((nowRt - lastDelegationScanRt) < 900L) return
        lastDelegationScanRt = nowRt

        val session = InstalledAiAppBridge.getActiveSession() ?: return
        if (session.targetPackage != targetPackage) return

        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        if (root.packageName?.toString() != targetPackage) return

        val nodes = collectBoundedNodes(root, maxNodes = 160, maxDepth = 14)

        // 1. Check visible non-password text for daily/image rate-limit banners
        if ((nowRt - lastLimitRotationRt) > 4_000L) {
            val hitLimit = nodes.any { node ->
                if (node.isPassword || !node.isVisibleToUser) return@any false
                val t = node.text?.toString().orEmpty()
                val cd = node.contentDescription?.toString().orEmpty()
                (t.length in 8..320 && InstalledAiAppBridge.isRateLimitScreenText(t)) ||
                    (cd.length in 8..320 && InstalledAiAppBridge.isRateLimitScreenText(cd))
            }
            if (hitLimit) {
                lastLimitRotationRt = nowRt
                val nextApp = InstalledAiAppBridge.rotateAfterLimit(
                    context = this,
                    limitedPackage = session.targetPackage,
                    alreadyTried = session.triedPackages.toSet()
                )
                if (nextApp != null) {
                    InstalledAiAppBridge.startSession(
                        chatId = session.chatId,
                        displayPrompt = session.displayPrompt,
                        fullImagePrompt = session.fullImagePrompt,
                        targetApp = nextApp,
                        attemptNumber = session.attemptNumber,
                        triedPackages = session.triedPackages,
                        rotatedFromAppName = session.targetAppName
                    )
                    mainHandler.post {
                        Toast.makeText(
                            applicationContext,
                            "${session.targetAppName} limit reached — switching to ${nextApp.displayName}...",
                            Toast.LENGTH_LONG
                        ).show()
                        InstalledAiAppBridge.launchInstalledAiApp(
                            applicationContext,
                            nextApp,
                            session.fullImagePrompt
                        )
                    }
                } else {
                    InstalledAiAppBridge.markAllAppsLimitedFallback(session.targetAppName)
                    mainHandler.post {
                        Toast.makeText(
                            applicationContext,
                            "All installed AI apps hit limit — returning to built-in AI...",
                            Toast.LENGTH_LONG
                        ).show()
                        FocusTimerService.bringFocusTimerToFront(applicationContext, "AI Tutor")
                    }
                }
                return
            }
        }

        // 2. Once per handoff, fill the prompt text box (if empty) and tap Send/Generate
        val nowWall = System.currentTimeMillis()
        if (!session.autoSubmitted && (nowWall - session.lastAutoSubmitAttemptMs) > 2_500L) {
            val editable = nodes.firstOrNull { node ->
                node.isEditable && node.isEnabled && node.isVisibleToUser && !node.isPassword
            } ?: return

            val currentText = editable.text?.toString().orEmpty().trim()
            val hintText = editable.hintText?.toString().orEmpty().trim()
            val outbound = InstalledAiAppBridge.formatPromptForExternalAiApp(session.fullImagePrompt)
            val isEffectivelyEmpty = currentText.isEmpty() || currentText == hintText

            session.lastAutoSubmitAttemptMs = nowWall
            if (isEffectivelyEmpty) {
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, outbound)
                }
                editable.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val setOk = editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                if (setOk) {
                    session.autoSubmitted = true
                    session.lastStatusNote = "Prompt inserted in ${session.targetAppName} — generating..."
                    // Give the app a moment to enable its Send button before clicking it.
                    mainHandler.postDelayed({ clickSendButtonIfPresent(targetPackage) }, 650L)
                }
            } else if (currentText.contains(session.displayPrompt.take(18), ignoreCase = true) ||
                currentText.contains(outbound.take(24), ignoreCase = true)
            ) {
                // App already received the prompt via ACTION_SEND — just click Send once.
                session.autoSubmitted = true
                session.lastStatusNote = "Submitting prompt in ${session.targetAppName}..."
                mainHandler.postDelayed({ clickSendButtonIfPresent(targetPackage) }, 450L)
            }
        }
    }

    private fun clickSendButtonIfPresent(targetPackage: String) {
        if (!InstalledAiAppBridge.isDelegationLiveFor(targetPackage)) return
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        if (root.packageName?.toString() != targetPackage) return
        val nodes = collectBoundedNodes(root, maxNodes = 160, maxDepth = 14)
        val sendKeywords = listOf("send", "submit", "generate", "create image", "ask", "भेजें")
        val sendNode = nodes.firstOrNull { node ->
            if (!node.isClickable || !node.isEnabled || !node.isVisibleToUser || node.isEditable) return@firstOrNull false
            val desc = node.contentDescription?.toString().orEmpty().trim().lowercase()
            val txt = node.text?.toString().orEmpty().trim().lowercase()
            val viewId = node.viewIdResourceName?.lowercase().orEmpty()
            sendKeywords.any { kw -> desc == kw || desc.startsWith("$kw ") || txt == kw } ||
                viewId.endsWith("send_button") || viewId.endsWith("btn_send") || viewId.endsWith("submit_button")
        }
        sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun collectBoundedNodes(
        root: AccessibilityNodeInfo,
        maxNodes: Int,
        maxDepth: Int
    ): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(64)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        while (queue.isNotEmpty() && result.size < maxNodes) {
            val (node, depth) = queue.removeFirst()
            result.add(node)
            if (depth >= maxDepth) continue
            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                queue.add(child to (depth + 1))
            }
        }
        return result
    }

    override fun onInterrupt() {
        lastBlockedPackage = null
    }
}
