package com.smartfocusai.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * Transparent, user-controlled full-screen processing cover shown over an installed AI app
 * (ChatGPT, Gemini, Copilot, etc.) ONLY while Accessibility + Overlay permissions are enabled
 * and the user actively triggered a Phone AI Chat / PDF / Image request.
 *
 * Uses [WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE] so the underlying AI app retains active
 * window status for Accessibility auto-send & reply capture, giving the user a seamless
 * "never left Smart Focus AI" experience with live phone-RAM load warning and instant
 * Show App / Switch AI / Cancel controls.
 */
object AiDelegationOverlayManager {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var rootView: View? = null
    private var titleText: TextView? = null
    private var statusText: TextView? = null
    private var timerText: TextView? = null
    private var loadBadgeText: TextView? = null
    private var showAppBtn: Button? = null
    private var startedRt: Long = 0L
    private var tickRunnable: Runnable? = null
    private var pendingHideRunnable: Runnable? = null

    @Volatile
    var isShowing: Boolean = false
        private set

    fun show(
        context: Context,
        session: ActiveAiDelegationSession,
        loadInfo: DeviceLoadInfo
    ) {
        val appCtx = context.applicationContext
        if (!AccessibilityHelper.hasOverlayPermission(appCtx)) return

        runOnMain {
            cancelPendingHide()
            // Avoid overlapping with the small Focus return pill while seamless cover is visible.
            FocusOverlayLockManager.hideAll(appCtx)

            if (rootView != null && isShowing) {
                bindSession(session, loadInfo)
                return@runOnMain
            }

            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@runOnMain
            startedRt = SystemClock.elapsedRealtime()

            try {
                val loadColor = when (loadInfo.level) {
                    DeviceLoadLevel.HIGH -> Color.parseColor("#FB7185")
                    DeviceLoadLevel.MODERATE -> Color.parseColor("#FBBF24")
                    DeviceLoadLevel.LOW -> Color.parseColor("#34D399")
                }

                val container = LinearLayout(appCtx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setBackgroundColor(Color.parseColor("#070B14"))
                    setPadding(dp(appCtx, 24), dp(appCtx, 36), dp(appCtx, 24), dp(appCtx, 36))
                }

                val card = LinearLayout(appCtx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = roundedBg(
                        fillColor = Color.parseColor("#0F172A"),
                        strokeColor = Color.parseColor("#7C3AED"),
                        strokePx = dp(appCtx, 2),
                        radiusPx = dp(appCtx, 24).toFloat()
                    )
                    setPadding(dp(appCtx, 22), dp(appCtx, 24), dp(appCtx, 22), dp(appCtx, 22))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                // Live Phone RAM & Load Warning pill (always visible transparently)
                val badge = TextView(appCtx).apply {
                    setTextColor(loadColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    setTypeface(Typeface.DEFAULT_BOLD)
                    setPadding(dp(appCtx, 12), dp(appCtx, 5), dp(appCtx, 12), dp(appCtx, 5))
                    background = roundedBg(
                        fillColor = Color.argb(38, Color.red(loadColor), Color.green(loadColor), Color.blue(loadColor)),
                        strokeColor = loadColor,
                        strokePx = dp(appCtx, 1),
                        radiusPx = dp(appCtx, 99).toFloat()
                    )
                }
                loadBadgeText = badge
                card.addView(badge)

                // Spinner
                val spinner = ProgressBar(appCtx).apply {
                    isIndeterminate = true
                    indeterminateTintList = ColorStateList.valueOf(Color.parseColor("#A78BFA"))
                    layoutParams = LinearLayout.LayoutParams(dp(appCtx, 54), dp(appCtx, 54)).apply {
                        topMargin = dp(appCtx, 20)
                        bottomMargin = dp(appCtx, 14)
                    }
                }
                card.addView(spinner)

                // Headline
                val title = TextView(appCtx).apply {
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                    setTypeface(Typeface.DEFAULT_BOLD)
                    gravity = Gravity.CENTER
                }
                titleText = title
                card.addView(title)

                // Live stage status text
                val status = TextView(appCtx).apply {
                    setTextColor(Color.parseColor("#38BDF8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f)
                    setTypeface(Typeface.DEFAULT_BOLD)
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(appCtx, 10)
                    }
                }
                statusText = status
                card.addView(status)

                // Elapsed clock
                val timer = TextView(appCtx).apply {
                    setTextColor(Color.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.MONOSPACE
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(appCtx, 6)
                    }
                }
                timerText = timer
                card.addView(timer)

                // Transparent device-load notice
                val note = TextView(appCtx).apply {
                    text = "Phone AI seamless mode active · Phone par thoda extra RAM/CPU load aa sakta hai. Result taiyar hote hi seedha AI Tutor chat mein dikhega."
                    setTextColor(Color.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    gravity = Gravity.CENTER
                    setLineSpacing(dp(appCtx, 2).toFloat(), 1f)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(appCtx, 14)
                        bottomMargin = dp(appCtx, 18)
                    }
                }
                card.addView(note)

                // Row of instant control buttons: Show App | Switch AI
                val actionRow = LinearLayout(appCtx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                val showBtn = Button(appCtx).apply {
                    isAllCaps = false
                    setTextColor(Color.parseColor("#E2E8F0"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTypeface(Typeface.DEFAULT_BOLD)
                    background = roundedBg(
                        fillColor = Color.parseColor("#1E293B"),
                        strokeColor = Color.parseColor("#475569"),
                        strokePx = dp(appCtx, 1),
                        radiusPx = dp(appCtx, 12).toFloat()
                    )
                    layoutParams = LinearLayout.LayoutParams(0, dp(appCtx, 42), 1f).apply {
                        marginEnd = dp(appCtx, 8)
                    }
                    setOnClickListener {
                        val active = InstalledAiAppBridge.getActiveSession()
                        active?.coverRevealedByUser = true
                        hideInternal(appCtx)
                        val snap = FocusSessionStore.getSnapshot(appCtx)
                        if (snap.isActive && snap.remainingMs > 0L) {
                            FocusOverlayLockManager.showAllowedAppReturnPill(appCtx, snap)
                        }
                        Toast.makeText(
                            appCtx,
                            "Showing ${active?.targetAppName ?: "AI app"} — return to AI Tutor anytime.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                showAppBtn = showBtn
                actionRow.addView(showBtn)

                val switchBtn = Button(appCtx).apply {
                    text = "Switch AI"
                    isAllCaps = false
                    setTextColor(Color.parseColor("#FBBF24"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTypeface(Typeface.DEFAULT_BOLD)
                    background = roundedBg(
                        fillColor = Color.parseColor("#2A1F0A"),
                        strokeColor = Color.parseColor("#F59E0B"),
                        strokePx = dp(appCtx, 1),
                        radiusPx = dp(appCtx, 12).toFloat()
                    )
                    layoutParams = LinearLayout.LayoutParams(0, dp(appCtx, 42), 1f)
                    setOnClickListener {
                        rotateToNextAiFromOverlay(appCtx)
                    }
                }
                actionRow.addView(switchBtn)
                card.addView(actionRow)

                // Cancel button -> returns cleanly to Smart Focus AI Tutor
                val cancelBtn = Button(appCtx).apply {
                    text = "Cancel & Back to AI Tutor"
                    isAllCaps = false
                    setTextColor(Color.parseColor("#FB7185"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTypeface(Typeface.DEFAULT_BOLD)
                    background = roundedBg(
                        fillColor = Color.TRANSPARENT,
                        strokeColor = Color.parseColor("#881337"),
                        strokePx = dp(appCtx, 1),
                        radiusPx = dp(appCtx, 12).toFloat()
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(appCtx, 40)
                    ).apply {
                        topMargin = dp(appCtx, 10)
                    }
                    setOnClickListener {
                        InstalledAiAppBridge.clearSession()
                        hideInternal(appCtx)
                        FocusTimerService.bringFocusTimerToFront(appCtx, "AI Tutor")
                    }
                }
                card.addView(cancelBtn)

                container.addView(card)

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.OPAQUE
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                    this.title = "SmartFocusAiSeamlessCover"
                }

                wm.addView(container, params)
                rootView = container
                isShowing = true
                bindSession(session, loadInfo)
                startElapsedTicker()
            } catch (_: Exception) {
                rootView = null
                isShowing = false
            }
        }
    }

    fun updateStatus(message: String, appName: String? = null) {
        if (!isShowing) return
        runOnMain {
            if (!isShowing || rootView == null) return@runOnMain
            statusText?.text = message
            if (!appName.isNullOrBlank()) {
                val session = InstalledAiAppBridge.getActiveSession()
                titleText?.text = buildHeadline(session?.taskType ?: DelegationTaskType.CHAT, appName)
                showAppBtn?.text = "Show $appName"
            }
        }
    }

    fun hide(context: Context) {
        val appCtx = context.applicationContext
        runOnMain {
            cancelPendingHide()
            hideInternal(appCtx)
        }
    }

    fun hideAfterDelay(context: Context, delayMs: Long = 120L) {
        val appCtx = context.applicationContext
        runOnMain {
            cancelPendingHide()
            val r = Runnable {
                pendingHideRunnable = null
                hideInternal(appCtx)
            }
            pendingHideRunnable = r
            mainHandler.postDelayed(r, delayMs)
        }
    }

    private fun rotateToNextAiFromOverlay(appCtx: Context) {
        val session = InstalledAiAppBridge.getActiveSession()
        if (session == null) {
            hideInternal(appCtx)
            FocusTimerService.bringFocusTimerToFront(appCtx, "AI Tutor")
            return
        }
        val nextApp = InstalledAiAppBridge.rotateAfterLimit(
            context = appCtx,
            limitedPackage = session.targetPackage,
            alreadyTried = session.triedPackages.toSet(),
            taskType = session.taskType
        )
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
            startedRt = SystemClock.elapsedRealtime()
            bindSession(rotated, InstalledAiAppBridge.readDeviceLoadInfo(appCtx))
            InstalledAiAppBridge.launchInstalledAiApp(
                context = appCtx,
                targetApp = nextApp,
                visualPrompt = session.fullImagePrompt,
                taskType = session.taskType,
                pdfTitleHint = session.pdfTitleHint,
                showSeamlessCover = true
            )
        } else {
            InstalledAiAppBridge.markAllAppsLimitedFallback(session.targetAppName)
            hideInternal(appCtx)
            Toast.makeText(
                appCtx,
                "All installed AI apps tried — returning to Smart Focus AI...",
                Toast.LENGTH_SHORT
            ).show()
            FocusTimerService.bringFocusTimerToFront(appCtx, "AI Tutor")
        }
    }

    private fun bindSession(session: ActiveAiDelegationSession, loadInfo: DeviceLoadInfo) {
        titleText?.text = buildHeadline(session.taskType, session.targetAppName)
        statusText?.text = session.lastStatusNote.ifBlank { "Connecting to ${session.targetAppName}..." }
        showAppBtn?.text = "Show ${session.targetAppName}"
        loadBadgeText?.text = if (loadInfo.totalBytes > 0L) {
            "⚡ ${loadInfo.level.label.uppercase()} · ${loadInfo.freeGbText} FREE RAM"
        } else {
            "⚡ PHONE AI · ${loadInfo.level.label.uppercase()}"
        }
    }

    private fun buildHeadline(taskType: DelegationTaskType, appName: String): String = when (taskType) {
        DelegationTaskType.CHAT -> "Asking $appName…"
        DelegationTaskType.PDF -> "Creating PDF via $appName…"
        DelegationTaskType.IMAGE -> "Creating Image via $appName…"
    }

    private fun startElapsedTicker() {
        stopElapsedTicker()
        val r = object : Runnable {
            override fun run() {
                if (!isShowing || rootView == null) return
                val sec = ((SystemClock.elapsedRealtime() - startedRt) / 1000L).coerceAtLeast(0L)
                val session = InstalledAiAppBridge.getActiveSession()
                val hint = when (session?.taskType) {
                    DelegationTaskType.IMAGE -> "Images typically take 15–45s"
                    DelegationTaskType.PDF -> "Generating structured notes for PDF"
                    else -> "Returning automatically once done"
                }
                timerText?.text = "${sec}s elapsed · $hint"
                mainHandler.postDelayed(this, 1000L)
            }
        }
        tickRunnable = r
        mainHandler.post(r)
    }

    private fun stopElapsedTicker() {
        tickRunnable?.let { mainHandler.removeCallbacks(it) }
        tickRunnable = null
    }

    private fun cancelPendingHide() {
        pendingHideRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingHideRunnable = null
    }

    private fun hideInternal(appCtx: Context) {
        stopElapsedTicker()
        val view = rootView
        rootView = null
        titleText = null
        statusText = null
        timerText = null
        loadBadgeText = null
        showAppBtn = null
        isShowing = false
        if (view != null) {
            try {
                val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    private fun roundedBg(
        fillColor: Int,
        strokeColor: Int,
        strokePx: Int,
        radiusPx: Float
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokePx > 0) {
            setStroke(strokePx, strokeColor)
        }
    }
}
