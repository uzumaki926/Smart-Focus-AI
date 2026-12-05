package com.smartfocusai.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import java.lang.ref.WeakReference
import java.util.Locale

class AppBlockerService : AccessibilityService() {

    private var lastBlockedPackage: String? = null
    private var lastBlockedRealtimeMs: Long = 0L
    private var lastTimerSnapRealtimeMs: Long = 0L
    private var lastDelegationScanRt: Long = 0L
    private var lastLimitRotationRt: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pollRunnable: Runnable? = null

    companion object {
        @Volatile
        private var instanceRef: WeakReference<AppBlockerService>? = null

        private const val POLL_INTERVAL_MS = 450L
        private const val SUBMIT_TIMEOUT_MS = 8_000L
        private const val CHAT_REPLY_TIMEOUT_MS = 22_000L
        private const val IMAGE_TIMEOUT_MS = 45_000L

        fun requestDelegationPoll() {
            val svc = instanceRef?.get() ?: return
            svc.mainHandler.post { svc.ensureDelegationPollerRunning() }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        AccessibilityHelper.invalidateAllowlistCache()
        lastBlockedPackage = null
        lastBlockedRealtimeMs = 0L
        lastTimerSnapRealtimeMs = 0L
        lastDelegationScanRt = 0L
        if (InstalledAiAppBridge.getActiveSession() != null) {
            ensureDelegationPollerRunning()
        }
    }

    override fun onDestroy() {
        stopDelegationPoller()
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType

        // Handle TYPE_WINDOW_CONTENT_CHANGED *strictly* during an active, user-initiated AI Tutor
        // Phone AI request targeting the chosen installed AI app — immediate zero-cost exit otherwise.
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val evtPkg = event.packageName?.toString()?.trim().orEmpty()
            if (evtPkg.isNotEmpty() && InstalledAiAppBridge.isDelegationLiveFor(evtPkg)) {
                assistActiveAiDelegation(evtPkg)
                ensureDelegationPollerRunning()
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

        // If user is currently running a Phone AI request in an installed AI app, run scoped helper.
        if (InstalledAiAppBridge.isDelegationLiveFor(packageName)) {
            assistActiveAiDelegation(packageName)
            ensureDelegationPollerRunning()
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
                    FocusSessionStore.markAllowedExternalAppArrived()
                    if (!AiDelegationOverlayManager.isShowing) {
                        FocusOverlayLockManager.showAllowedAppReturnPill(this, snapshot)
                    }
                }
            }

            PackageLockAction.RETURN_TO_TIMER -> {
                // While an intentionally tapped Phone / SMS / Contacts / Study Slot app is cold-starting,
                // hiding the full-screen overlay briefly exposes the Home launcher underneath — do NOT
                // immediately slam the lock back shut during that transition window!
                if (FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 3_200L) &&
                    !PackageAllowlistPolicy.isRecentsWindow(packageName, className)
                ) {
                    return
                }
                // User pressed Home or opened Recents/Overview — lock immediately with ZERO flashing!
                lastBlockedPackage = null
                FocusSessionStore.clearAllowedExternalSession()
                AiDelegationOverlayManager.hide(this)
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
                if (FocusSessionStore.isAllowedLaunchInGraceWindow(windowMs = 3_200L)) {
                    return
                }
                FocusSessionStore.clearAllowedExternalSession()
                AiDelegationOverlayManager.hide(this)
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

    private fun ensureDelegationPollerRunning() {
        if (pollRunnable != null) return
        val r = object : Runnable {
            override fun run() {
                val session = InstalledAiAppBridge.getActiveSession()
                if (session == null || session.allAppsLimitedFallback) {
                    stopDelegationPoller()
                    return
                }
                if (MainActivity.isForeground && !AiDelegationOverlayManager.isShowing) {
                    // User returned to Smart Focus AI manually — stop background polling until re-opened.
                    stopDelegationPoller()
                    return
                }
                assistActiveAiDelegation(session.targetPackage, fromPoller = true)
                if (InstalledAiAppBridge.getActiveSession() != null) {
                    mainHandler.postDelayed(this, POLL_INTERVAL_MS)
                } else {
                    stopDelegationPoller()
                }
            }
        }
        pollRunnable = r
        mainHandler.postDelayed(r, POLL_INTERVAL_MS)
    }

    private fun stopDelegationPoller() {
        pollRunnable?.let { mainHandler.removeCallbacks(it) }
        pollRunnable = null
    }

    /**
     * Locates `targetPackage`'s application root node even when our non-focusable
     * [AiDelegationOverlayManager] window is rendered on top (checks both `rootInActiveWindow`
     * and interactive `windows`).
     */
    private fun findTargetWindowRoot(targetPackage: String): AccessibilityNodeInfo? {
        val active = runCatching { rootInActiveWindow }.getOrNull()
        if (active != null && active.packageName?.toString() == targetPackage) {
            return active
        }
        val winList = runCatching { windows }.getOrNull().orEmpty()
        for (win in winList) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { win.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == targetPackage) {
                return root
            }
        }
        return null
    }

    /**
     * Scoped, throttled helper invoked ONLY when the user actively delegated a Chat, PDF, or
     * Image request to `targetPackage`:
     * 1. Detects quota / rate-limit banners and auto-rotates to the next installed AI app
     *    (or returns to Smart Focus AI to fall back cleanly if all apps are limited).
     * 2. Detects login / CAPTCHA gates and reveals the app cleanly instead of hanging.
     * 3. Once per handoff, captures a baseline text snapshot, inserts the prompt (`ACTION_SET_TEXT`
     *    with `ACTION_PASTE` fallback), and clicks Send.
     * 4. For CHAT / PDF: waits until streaming stops & reply text stabilizes, captures the reply,
     *    delivers it straight into AI Tutor, and brings Smart Focus AI back to the front.
     * 5. For IMAGE: watches MediaStore for a newly downloaded image (and taps a fresh Download/Save
     *    button once if exposed), delivers the image URI, and returns straight to AI Tutor.
     */
    private fun assistActiveAiDelegation(targetPackage: String, fromPoller: Boolean = false) {
        val nowRt = SystemClock.elapsedRealtime()
        val throttleMs = if (fromPoller) 550L else 600L
        if ((nowRt - lastDelegationScanRt) < throttleMs) return
        lastDelegationScanRt = nowRt

        val session = InstalledAiAppBridge.getActiveSession() ?: return
        if (session.targetPackage != targetPackage || session.allAppsLimitedFallback || session.silentFallbackToInApp) return

        val nowWall = System.currentTimeMillis()

        // Fast-path for IMAGE: if user (or auto-download) saved a new image, import & return immediately!
        if (session.taskType == DelegationTaskType.IMAGE && session.autoSubmitted) {
            val freshImg = InstalledAiAppBridge.findNewestExternalImageSince(applicationContext, session.startedAtMs)
            if (freshImg != null) {
                session.lastStatusNote = "Image ready in AI Tutor!"
                AiDelegationOverlayManager.updateStatus("✓ Image ready! Adding to AI Tutor chat…")
                InstalledAiAppBridge.deliverResult(
                    DeliveredDelegationResult(
                        sessionId = session.id,
                        chatId = session.chatId,
                        taskType = DelegationTaskType.IMAGE,
                        appName = session.targetAppName,
                        targetPackage = session.targetPackage,
                        displayPrompt = session.displayPrompt,
                        imageUri = freshImg,
                        rotatedFromAppName = session.rotatedFromAppName
                    )
                )
                stopDelegationPoller()
                mainHandler.post {
                    FocusTimerService.bringFocusTimerToFront(applicationContext, "AI Tutor")
                    AiDelegationOverlayManager.hideAfterDelay(applicationContext, delayMs = 260L)
                }
                return
            }
        }

        val root = findTargetWindowRoot(targetPackage)
        if (root == null) {
            if (AiDelegationOverlayManager.isShowing && (nowWall - session.startedAtMs) > SUBMIT_TIMEOUT_MS) {
                val lockedSinglePkg = InstalledAiAppBridge.getPreferredChatAiApp(applicationContext)
                val nextApp = if (lockedSinglePkg.isBlank() &&
                    InstalledAiAppBridge.isMultiAiRaceEnabled(applicationContext) &&
                    session.triedPackages.size < 3 &&
                    !session.autoSubmitted
                ) {
                    InstalledAiAppBridge.selectNextAvailableApp(
                        installedApps = InstalledAiAppBridge.discoverInstalledAiApps(applicationContext, taskType = session.taskType),
                        excludePackages = session.triedPackages.toSet(),
                        taskType = session.taskType
                    )
                } else null

                if (nextApp != null) {
                    val rotated = InstalledAiAppBridge.startSession(
                        chatId = session.chatId,
                        displayPrompt = session.displayPrompt,
                        fullImagePrompt = session.fullImagePrompt,
                        targetApp = nextApp,
                        attemptNumber = session.attemptNumber,
                        triedPackages = session.triedPackages,
                        rotatedFromAppName = session.targetAppName,
                        taskType = session.taskType,
                        pdfTitleHint = session.pdfTitleHint,
                        useSeamlessCover = true
                    )
                    mainHandler.post {
                        AiDelegationOverlayManager.updateStatus(
                            "Fast Race · switching to ${rotated.targetAppName}…",
                            appName = rotated.targetAppName
                        )
                        InstalledAiAppBridge.launchInstalledAiApp(
                            context = applicationContext,
                            targetApp = nextApp,
                            visualPrompt = session.fullImagePrompt,
                            taskType = session.taskType,
                            pdfTitleHint = session.pdfTitleHint,
                            showSeamlessCover = true
                        )
                    }
                    return
                }

                // Never dump user into an external app on timeout — smoothly complete inside AI Tutor!
                returnToAiTutorWithInAppFallback(
                    session,
                    "${session.targetAppName} slow — delivering instant in-chat answer."
                )
            }
            return
        }

        val nodes = collectBoundedNodes(root, maxNodes = 260, maxDepth = 18)

        // 1. Check visible non-password text for daily/quota rate-limit banners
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
                rotateOnLimit(session)
                return
            }
        }

        // 2. Once per handoff, fill the prompt text box and tap Send
        if (!session.autoSubmitted) {
            val editable = nodes.firstOrNull { node ->
                node.isEditable && node.isEnabled && node.isVisibleToUser && !node.isPassword
            }

            if (editable == null) {
                // Check if app is stuck on a sign-in / CAPTCHA gate
                val needsSignIn = nodes.any { node ->
                    if (node.isPassword || !node.isVisibleToUser) return@any false
                    val t = node.text?.toString().orEmpty()
                    t.length in 6..180 && InstalledAiAppBridge.isLoginOrCaptchaScreenText(t)
                }
                if (needsSignIn && AiDelegationOverlayManager.isShowing) {
                    // Sign-in required in background app -> rotate or complete in-app without dumping user out!
                    returnToAiTutorWithInAppFallback(
                        session,
                        "${session.targetAppName} needs sign-in — answering directly inside AI Tutor."
                    )
                } else if (AiDelegationOverlayManager.isShowing && (nowWall - session.startedAtMs) > SUBMIT_TIMEOUT_MS) {
                    returnToAiTutorWithInAppFallback(
                        session,
                        "${session.targetAppName} didn't respond in time — finishing inside AI Tutor."
                    )
                }
                return
            }

            if ((nowWall - session.lastAutoSubmitAttemptMs) < 2_200L) return
            session.lastAutoSubmitAttemptMs = nowWall

            val currentText = editable.text?.toString().orEmpty().trim()
            val hintText = editable.hintText?.toString().orEmpty().trim()
            val outbound = session.outboundPromptSent.ifBlank {
                InstalledAiAppBridge.formatPromptForTask(
                    session.fullImagePrompt,
                    session.taskType,
                    session.pdfTitleHint
                )
            }
            session.outboundPromptSent = outbound

            // Snapshot visible non-password text BEFORE sending so old chat history is never returned
            session.baselineTextSnapshot = collectVisibleTexts(nodes, excludeEditable = true).toHashSet()

            val isEffectivelyEmpty = currentText.isEmpty() || currentText == hintText
            if (isEffectivelyEmpty) {
                AiDelegationOverlayManager.updateStatus("2/4 · Sending prompt to ${session.targetAppName}…")
                editable.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, outbound)
                }
                var filled = editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                if (!filled) {
                    // Fallback: prompt is already in clipboard from launchInstalledAiApp
                    filled = editable.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                }
                if (filled) {
                    session.autoSubmitted = true
                    session.autoSubmittedAtMs = nowWall
                    session.lastStatusNote = "3/4 · Waiting for ${session.targetAppName}…"
                    AiDelegationOverlayManager.updateStatus(session.lastStatusNote)
                    mainHandler.postDelayed({ clickSendButtonIfPresent(targetPackage, session.taskType) }, 600L)
                    mainHandler.postDelayed({ verifySubmittedAndRetrySend(targetPackage, session) }, 1_800L)
                }
            } else if (currentText.contains(session.displayPrompt.take(18), ignoreCase = true) ||
                currentText.contains(outbound.take(24), ignoreCase = true)
            ) {
                // App already received the prompt via ACTION_SEND — just tap Send once.
                session.autoSubmitted = true
                session.autoSubmittedAtMs = nowWall
                session.lastStatusNote = "3/4 · Submitting prompt in ${session.targetAppName}…"
                AiDelegationOverlayManager.updateStatus(session.lastStatusNote)
                mainHandler.postDelayed({ clickSendButtonIfPresent(targetPackage, session.taskType) }, 450L)
            }
            return
        }

        // 3. Post-submit capture phase
        val elapsedSinceSubmit = (nowWall - session.autoSubmittedAtMs).coerceAtLeast(0L)
        val allSignals = collectVisibleSignals(nodes)
        val stillGenerating = InstalledAiAppBridge.isStillGeneratingSignal(allSignals)

        when (session.taskType) {
            DelegationTaskType.CHAT, DelegationTaskType.PDF -> {
                if (elapsedSinceSubmit < 2_200L) return

                val visibleTexts = collectVisibleTexts(nodes, excludeEditable = true)
                val candidate = InstalledAiAppBridge.extractAssistantReplyFromNodes(
                    visibleTexts = visibleTexts,
                    baselineTexts = session.baselineTextSnapshot,
                    sentPrompt = session.outboundPromptSent,
                    displayPrompt = session.displayPrompt,
                    targetAppName = session.targetAppName
                )

                val hasFreshCopyAction = nodes.any { node ->
                    if (!node.isClickable || !node.isVisibleToUser || node.isPassword) return@any false
                    val desc = node.contentDescription?.toString().orEmpty().trim().lowercase(Locale.ROOT)
                    desc == "copy" || desc == "copy response" || desc == "copy message" || desc == "copy text"
                }

                if (candidate.length >= 6) {
                    if (stillGenerating) {
                        session.lastCandidateReply = candidate
                        session.candidateStableTicks = 0
                        val msg = if (session.taskType == DelegationTaskType.PDF) {
                            "3/4 · Writing PDF notes (${candidate.length} chars)…"
                        } else {
                            "3/4 · Receiving reply (${candidate.length} chars)…"
                        }
                        session.lastStatusNote = msg
                        AiDelegationOverlayManager.updateStatus(msg)
                    } else if (candidate == session.lastCandidateReply) {
                        session.candidateStableTicks++
                    } else {
                        session.lastCandidateReply = candidate
                        session.candidateStableTicks = 1
                        AiDelegationOverlayManager.updateStatus("3/4 · Finalizing response…")
                    }

                    val neededTicks = if (hasFreshCopyAction && candidate.length >= 16) 2 else 3
                    if (!stillGenerating && session.candidateStableTicks >= neededTicks) {
                        val readyLabel = if (session.taskType == DelegationTaskType.PDF) {
                            "4/4 · Building A4 PDF in AI Tutor…"
                        } else {
                            "4/4 · Got reply! Returning to AI Tutor…"
                        }
                        session.lastStatusNote = readyLabel
                        AiDelegationOverlayManager.updateStatus(readyLabel)
                        InstalledAiAppBridge.deliverResult(
                            DeliveredDelegationResult(
                                sessionId = session.id,
                                chatId = session.chatId,
                                taskType = session.taskType,
                                appName = session.targetAppName,
                                targetPackage = session.targetPackage,
                                displayPrompt = session.displayPrompt,
                                pdfTitleHint = session.pdfTitleHint,
                                replyText = candidate,
                                rotatedFromAppName = session.rotatedFromAppName
                            )
                        )
                        stopDelegationPoller()
                        mainHandler.post {
                            FocusTimerService.bringFocusTimerToFront(applicationContext, "AI Tutor")
                            AiDelegationOverlayManager.hideAfterDelay(applicationContext, delayMs = 260L)
                        }
                        return
                    }
                } else if (stillGenerating) {
                    AiDelegationOverlayManager.updateStatus("3/4 · ${session.targetAppName} is thinking…")
                }

                // Timeout safety: never trap the user behind the cover forever!
                if (elapsedSinceSubmit > CHAT_REPLY_TIMEOUT_MS) {
                    val bestSoFar = session.lastCandidateReply.trim()
                    if (bestSoFar.length >= 24) {
                        InstalledAiAppBridge.deliverResult(
                            DeliveredDelegationResult(
                                sessionId = session.id,
                                chatId = session.chatId,
                                taskType = session.taskType,
                                appName = session.targetAppName,
                                targetPackage = session.targetPackage,
                                displayPrompt = session.displayPrompt,
                                pdfTitleHint = session.pdfTitleHint,
                                replyText = bestSoFar,
                                rotatedFromAppName = session.rotatedFromAppName
                            )
                        )
                        stopDelegationPoller()
                        mainHandler.post {
                            FocusTimerService.bringFocusTimerToFront(applicationContext, "AI Tutor")
                            AiDelegationOverlayManager.hideAfterDelay(applicationContext, delayMs = 260L)
                        }
                    } else if (AiDelegationOverlayManager.isShowing) {
                        returnToAiTutorWithInAppFallback(
                            session,
                            "${session.targetAppName} timed out — answering directly inside AI Tutor."
                        )
                    }
                }
            }

            DelegationTaskType.IMAGE -> {
                if (stillGenerating) {
                    AiDelegationOverlayManager.updateStatus("3/4 · Creating your image in background…")
                    return
                }
                val hasMediaPerm = InstalledAiAppBridge.hasMediaImagesPermission(applicationContext)
                // Step A: Once generation finishes (after >= 9s), tap inline Download / Save icon if exposed
                if (!session.downloadClicked && elapsedSinceSubmit >= 9_000L && hasMediaPerm) {
                    val dlBtn = findImageDownloadButton(nodes)
                    if (dlBtn != null) {
                        session.downloadClicked = true
                        AiDelegationOverlayManager.updateStatus("4/4 · Delivering image straight to AI Tutor chat…")
                        dlBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        return
                    }
                    // Step B: Gemini & ChatGPT often keep Download inside the fullscreen image preview —
                    // click the newly generated large image thumbnail ONCE, then tap Download 1.2s later!
                    if (!session.imagePreviewClicked && elapsedSinceSubmit >= 14_000L) {
                        val previewNode = findGeneratedImagePreviewNode(nodes)
                        if (previewNode != null) {
                            session.imagePreviewClicked = true
                            AiDelegationOverlayManager.updateStatus("4/4 · Preparing image for AI Tutor chat…")
                            previewNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            mainHandler.postDelayed({
                                val freshRoot = findTargetWindowRoot(targetPackage) ?: return@postDelayed
                                val freshNodes = collectBoundedNodes(freshRoot, maxNodes = 180, maxDepth = 15)
                                val viewerDl = findImageDownloadButton(freshNodes)
                                if (viewerDl != null && !session.downloadClicked) {
                                    session.downloadClicked = true
                                    viewerDl.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                }
                            }, 1_200L)
                            return
                        }
                    }
                }

                // Never dump user into Gemini/ChatGPT visually — return straight to AI Tutor & render in-app!
                val fallbackThreshold = if (hasMediaPerm) IMAGE_TIMEOUT_MS else 22_000L
                if (elapsedSinceSubmit > fallbackThreshold && AiDelegationOverlayManager.isShowing) {
                    returnToAiTutorWithInAppFallback(
                        session,
                        "Generating directly inside AI Tutor chat…"
                    )
                }
            }
        }
    }

    private fun rotateOnLimit(session: ActiveAiDelegationSession) {
        val nextApp = InstalledAiAppBridge.rotateAfterLimit(
            context = this,
            limitedPackage = session.targetPackage,
            alreadyTried = session.triedPackages.toSet(),
            taskType = session.taskType
        )
        if (nextApp != null) {
            val keepCover = AiDelegationOverlayManager.isShowing ||
                (session.useSeamlessCover && !session.coverRevealedByUser)
            InstalledAiAppBridge.startSession(
                chatId = session.chatId,
                displayPrompt = session.displayPrompt,
                fullImagePrompt = session.fullImagePrompt,
                targetApp = nextApp,
                attemptNumber = session.attemptNumber,
                triedPackages = session.triedPackages,
                rotatedFromAppName = session.targetAppName,
                taskType = session.taskType,
                pdfTitleHint = session.pdfTitleHint,
                useSeamlessCover = keepCover
            )
            mainHandler.post {
                if (keepCover) {
                    AiDelegationOverlayManager.updateStatus(
                        "${session.targetAppName} limit reached — switching to ${nextApp.displayName}…",
                        appName = nextApp.displayName
                    )
                } else {
                    Toast.makeText(
                        applicationContext,
                        "${session.targetAppName} limit reached — switching to ${nextApp.displayName}...",
                        Toast.LENGTH_LONG
                    ).show()
                }
                InstalledAiAppBridge.launchInstalledAiApp(
                    context = applicationContext,
                    targetApp = nextApp,
                    visualPrompt = session.fullImagePrompt,
                    taskType = session.taskType,
                    pdfTitleHint = session.pdfTitleHint,
                    showSeamlessCover = keepCover
                )
            }
        } else {
            InstalledAiAppBridge.markAllAppsLimitedFallback(session.targetAppName)
            stopDelegationPoller()
            mainHandler.post {
                AiDelegationOverlayManager.hide(applicationContext)
                Toast.makeText(
                    applicationContext,
                    "All installed AI apps hit limit — returning to Smart Focus AI...",
                    Toast.LENGTH_LONG
                ).show()
                FocusTimerService.bringFocusTimerToFront(applicationContext, "AI Tutor")
            }
        }
    }

    private fun returnToAiTutorWithInAppFallback(session: ActiveAiDelegationSession, reason: String) {
        if (session.silentFallbackToInApp) return
        InstalledAiAppBridge.markSilentFallbackToInApp(reason)
        stopDelegationPoller()
        mainHandler.post {
            FocusTimerService.bringFocusTimerToFront(applicationContext, "AI Tutor")
            AiDelegationOverlayManager.hideAfterDelay(applicationContext, delayMs = 260L)
        }
    }

    private fun verifySubmittedAndRetrySend(targetPackage: String, session: ActiveAiDelegationSession) {
        if (!InstalledAiAppBridge.isDelegationLiveFor(targetPackage)) return
        val root = findTargetWindowRoot(targetPackage) ?: return
        val nodes = collectBoundedNodes(root, maxNodes = 160, maxDepth = 14)
        val editable = nodes.firstOrNull { it.isEditable && it.isEnabled && it.isVisibleToUser && !it.isPassword }
        val remaining = editable?.text?.toString().orEmpty().trim()
        val hint = editable?.hintText?.toString().orEmpty().trim()
        if (remaining.isNotEmpty() && remaining != hint &&
            (remaining.contains(session.displayPrompt.take(14), ignoreCase = true) ||
                remaining.contains(session.outboundPromptSent.take(20), ignoreCase = true))
        ) {
            // Text is still sitting in the composer box — click Send once more!
            clickSendButtonIfPresent(targetPackage, session.taskType)
        }
    }

    private fun clickSendButtonIfPresent(targetPackage: String, taskType: DelegationTaskType) {
        if (!InstalledAiAppBridge.isDelegationLiveFor(targetPackage)) return
        val root = findTargetWindowRoot(targetPackage) ?: return
        val nodes = collectBoundedNodes(root, maxNodes = 200, maxDepth = 16)
        val sendKeywords = if (taskType == DelegationTaskType.IMAGE) {
            listOf("send", "submit", "generate", "create image", "ask", "भेजें")
        } else {
            listOf("send", "submit", "ask", "भेजें")
        }
        val rejectKeywords = listOf(
            "voice", "mic", "microphone", "audio", "dictate", "record", "attach",
            "stop", "camera", "upload", "cancel", "headphone", "live", "call"
        )
        val sendNode = nodes.firstOrNull { node ->
            if (!node.isClickable || !node.isEnabled || !node.isVisibleToUser || node.isEditable) {
                return@firstOrNull false
            }
            val desc = node.contentDescription?.toString().orEmpty().trim().lowercase(Locale.ROOT)
            val txt = node.text?.toString().orEmpty().trim().lowercase(Locale.ROOT)
            val viewId = node.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            val combined = "$desc $txt"
            if (rejectKeywords.any { bad -> combined.contains(bad) }) return@firstOrNull false
            sendKeywords.any { kw ->
                desc == kw || desc.startsWith("$kw ") || desc.endsWith(" $kw") || txt == kw
            } || viewId.endsWith("send_button") || viewId.endsWith("btn_send") ||
                viewId.endsWith("submit_button") || viewId.endsWith("composer_send")
        }
        sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun findImageDownloadButton(nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        return nodes.firstOrNull { node ->
            if (!node.isClickable || !node.isEnabled || !node.isVisibleToUser || node.isEditable || node.isPassword) {
                return@firstOrNull false
            }
            val desc = node.contentDescription?.toString().orEmpty().trim().lowercase(Locale.ROOT)
            val txt = node.text?.toString().orEmpty().trim().lowercase(Locale.ROOT)
            desc == "download" || desc.contains("download image") || desc.contains("save image") ||
                desc.contains("download full") || desc.contains("download generated") ||
                desc == "save to device" || desc == "save photo" || desc == "save" ||
                txt == "download" || txt == "save image" || txt == "save"
        }
    }

    /**
     * Locates a large newly rendered generated-image thumbnail inside Gemini / ChatGPT / Copilot so
     * we can open its fullscreen viewer behind our dark cover and click the Download icon once.
     */
    private fun findGeneratedImagePreviewNode(nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        val rect = Rect()
        // Iterate reversed so we pick the LATEST message near the bottom of the chat
        for (i in nodes.lastIndex downTo 0) {
            val node = nodes[i]
            if (!node.isClickable || !node.isEnabled || !node.isVisibleToUser || node.isEditable || node.isPassword) {
                continue
            }
            val desc = node.contentDescription?.toString().orEmpty().trim().lowercase(Locale.ROOT)
            val cls = node.className?.toString().orEmpty().lowercase(Locale.ROOT)
            val explicitMatch = desc.contains("generated image") ||
                desc.contains("image created") ||
                desc.contains("ai generated") ||
                desc.contains("view image") ||
                desc.contains("open image")
            if (explicitMatch) return node

            if (cls.contains("image")) {
                node.getBoundsInScreen(rect)
                val w = rect.width()
                val h = rect.height()
                if (w >= 320 && h >= 220 && !desc.contains("avatar") && !desc.contains("profile") && !desc.contains("logo")) {
                    return node
                }
            }
        }
        return null
    }

    private fun collectVisibleTexts(
        nodes: List<AccessibilityNodeInfo>,
        excludeEditable: Boolean
    ): List<String> {
        val out = ArrayList<String>(48)
        for (node in nodes) {
            if (node.isPassword || !node.isVisibleToUser) continue
            if (excludeEditable && node.isEditable) continue
            val t = node.text?.toString()?.trim().orEmpty()
            if (t.isNotEmpty()) {
                out.add(t)
            }
        }
        return out
    }

    private fun collectVisibleSignals(nodes: List<AccessibilityNodeInfo>): List<String> {
        val out = ArrayList<String>(64)
        for (node in nodes) {
            if (node.isPassword || !node.isVisibleToUser) continue
            val t = node.text?.toString()?.trim().orEmpty()
            if (t.isNotEmpty() && t.length <= 64) out.add(t)
            val cd = node.contentDescription?.toString()?.trim().orEmpty()
            if (cd.isNotEmpty() && cd.length <= 64) out.add(cd)
        }
        return out
    }

    private fun collectBoundedNodes(
        root: AccessibilityNodeInfo,
        maxNodes: Int,
        maxDepth: Int
    ): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(96)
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
        stopDelegationPoller()
    }
}
