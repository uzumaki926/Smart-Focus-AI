package com.smartfocusai.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * Instant, zero-flash full-screen Focus Timer Kiosk overlay backed by TYPE_APPLICATION_OVERLAY.
 *
 * Uses a single applicationContext-scoped WindowManager view instance so switching apps or
 * pressing Home / Recents never spawns competing activities or flashes between windows.
 */
@SuppressLint("StaticFieldLeak", "SetTextI18n")
object FocusOverlayLockManager {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingHideRunnable: Runnable? = null

    @Volatile
    var isFullScreenShowing: Boolean = false
        private set

    /** True only when the lock window is genuinely attached to WindowManager — keeps the
     *  watchdog from trusting a stale flag after the system silently drops the window
     *  (e.g. window/process trim around a Recents swipe). */
    val isFullScreenReallyShowing: Boolean
        get() = isFullScreenShowing && fullScreenView?.isAttachedToWindow == true

    @Volatile
    var isReturnPillShowing: Boolean = false
        private set

    private var fullScreenView: View? = null
    private var fullScreenWasDark: Boolean = false
    private var statusBadgeText: TextView? = null

    private fun resolveOverlayDarkMode(appCtx: Context): Boolean {
        val mode = AppThemeMode.load(appCtx)
        return when (mode) {
            AppThemeMode.DARK -> true
            AppThemeMode.LIGHT -> false
            AppThemeMode.SYSTEM -> (
                appCtx.resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK
                ) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
    }
    private var attemptsBadgeText: TextView? = null
    private var blockedBannerText: TextView? = null
    private var timerDigitsText: TextView? = null
    private var sessionLabelText: TextView? = null
    private var progressFillView: View? = null
    private var progressTrackView: FrameLayout? = null
    private var lastBlockedPkgShown: String = ""

    private var returnPillView: View? = null
    private var returnPillText: TextView? = null

    private fun cancelPendingHide() {
        pendingHideRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingHideRunnable = null
    }

    private fun canDraw(context: Context): Boolean = try {
        Settings.canDrawOverlays(context.applicationContext)
    } catch (_: Exception) {
        false
    }

    private fun isScreenInteractive(context: Context): Boolean = try {
        val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isInteractive != false
    } catch (_: Exception) {
        true
    }

    /**
     * Shows (or updates) the un-dismissable full-screen Focus Timer lock overlay immediately.
     */
    fun showFullScreenLock(
        context: Context,
        snapshot: FocusSessionSnapshot = FocusSessionStore.getSnapshot(context),
        blockedPackage: String = ""
    ) {
        val appCtx = context.applicationContext
        if (!snapshot.isActive || snapshot.isPaused || snapshot.remainingMs <= 0L) {
            hideAll(appCtx)
            return
        }
        if (!canDraw(appCtx) || !isScreenInteractive(appCtx)) return

        runOnMain {
            cancelPendingHide()
            hideReturnPillInternal(appCtx)

            // Never stack the lock window over our own foreground screen: FocusBlockActivity
            // (6 slots + essentials) IS the lock surface — covering it made every tap dead and
            // the screen look frozen. Any blocked-app event arriving while our screen is front
            // must not re-add a window on top of it.
            if (MainActivity.isForeground || FocusBlockActivity.isForeground) {
                if (isFullScreenShowing) {
                    hideFullScreenInternal(appCtx)
                }
                return@runOnMain
            }

            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@runOnMain

            if (blockedPackage.isNotBlank()) {
                lastBlockedPkgShown = blockedPackage
            }

            val wantDark = resolveOverlayDarkMode(appCtx)
            if (fullScreenView != null && isFullScreenShowing && fullScreenWasDark == wantDark &&
                fullScreenView?.isAttachedToWindow == true
            ) {
                fullScreenView?.animate()?.cancel()
                fullScreenView?.alpha = 1f
                bindSnapshotToOverlay(appCtx, snapshot, lastBlockedPkgShown)
                return@runOnMain
            }
            if (fullScreenView != null && fullScreenWasDark != wantDark) {
                hideFullScreenInternal(appCtx)
            }
            fullScreenWasDark = wantDark

            try {
                val root = buildFullScreenOverlayView(appCtx, snapshot, lastBlockedPkgShown)
                // Security: reject any touch that arrives while another app's window is drawn on
                // top of/overlapping this overlay (tapjacking) — a malicious SYSTEM_ALERT_WINDOW
                // app could otherwise intercept or reinterpret a tap meant to dismiss the focus lock.
                root.filterTouchesWhenObscured = true
                val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    flags,
                    PixelFormat.OPAQUE
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                    title = "SmartFocusLockOverlay"
                }
                wm.addView(root, params)
                fullScreenView = root
                isFullScreenShowing = true
                bindSnapshotToOverlay(appCtx, snapshot, lastBlockedPkgShown)
            } catch (_: Exception) {
                fullScreenView = null
                isFullScreenShowing = false
            }
        }
    }

    /**
     * Hides the full-screen lock while the user is inside an allowed app (Phone, SMS, Contacts,
     * or a Study Slot) and displays a compact movable floating return capsule at the top edge.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun showAllowedAppReturnPill(
        context: Context,
        snapshot: FocusSessionSnapshot = FocusSessionStore.getSnapshot(context)
    ) {
        val appCtx = context.applicationContext
        if (!snapshot.isActive || snapshot.isPaused || snapshot.remainingMs <= 0L) {
            hideAll(appCtx)
            return
        }
        if (!canDraw(appCtx)) return

        runOnMain {
            hideFullScreenInternal(appCtx)
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@runOnMain

            if (returnPillView != null && isReturnPillShowing) {
                returnPillText?.text = buildPillLabel(snapshot)
                return@runOnMain
            }

            try {
                val pillParams = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.END
                    x = dp(appCtx, 12)
                    y = dp(appCtx, 42)
                    title = "SmartFocusReturnPill"
                }

                val pill = TextView(appCtx).apply {
                    text = buildPillLabel(snapshot)
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                    setPadding(dp(appCtx, 12), dp(appCtx, 7), dp(appCtx, 12), dp(appCtx, 7))
                    background = roundedBg(
                        fillColor = Color.argb(242, 20, 20, 20),
                        strokeColor = Color.parseColor("#F2B73F"),
                        strokePx = dp(appCtx, 1).coerceAtLeast(2),
                        radiusPx = dp(appCtx, 99).toFloat()
                    )
                    elevation = dp(appCtx, 8).toFloat()
                }

                // Support tapping to return AND dragging so the pill never covers app buttons.
                var initialX = 0
                var initialY = 0
                var touchStartX = 0f
                var touchStartY = 0f
                var moved = false
                pill.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            initialX = pillParams.x
                            initialY = pillParams.y
                            touchStartX = event.rawX
                            touchStartY = event.rawY
                            moved = false
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = (touchStartX - event.rawX).toInt()
                            val dy = (event.rawY - touchStartY).toInt()
                            if (abs(dx) > dp(appCtx, 6) || abs(dy) > dp(appCtx, 6)) {
                                moved = true
                            }
                            if (moved) {
                                pillParams.x = (initialX + dx).coerceAtLeast(0)
                                pillParams.y = (initialY + dy).coerceAtLeast(dp(appCtx, 24))
                                try {
                                    wm.updateViewLayout(pill, pillParams)
                                } catch (_: Exception) {
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (!moved) {
                                v.performClick()
                                FocusSessionStore.clearAllowedExternalSession()
                                FocusTimerService.bringFocusTimerToFront(appCtx, "Focus")
                                val latest = FocusSessionStore.getSnapshot(appCtx)
                                if (latest.isActive && !latest.isPaused && latest.remainingMs > 0L) {
                                    showFullScreenLock(appCtx, latest)
                                }
                            }
                            true
                        }
                        else -> false
                    }
                }

                // Security: same tapjacking defense as the full-screen lock overlay above — drop
                // any touch that arrives while another app's window overlaps this return pill.
                pill.filterTouchesWhenObscured = true
                wm.addView(pill, pillParams)
                returnPillView = pill
                returnPillText = pill
                isReturnPillShowing = true
            } catch (_: Exception) {
                returnPillView = null
                returnPillText = null
                isReturnPillShowing = false
            }
        }
    }

    /**
     * Updates the live countdown digits/progress on whichever overlay element is currently visible.
     */
    fun updateIfVisible(context: Context, snapshot: FocusSessionSnapshot) {
        val appCtx = context.applicationContext
        if (!snapshot.isActive || snapshot.isPaused || snapshot.remainingMs <= 0L) {
            if (isFullScreenShowing || isReturnPillShowing) {
                hideAll(appCtx)
            }
            return
        }
        if (!isFullScreenShowing && !isReturnPillShowing) return

        runOnMain {
            if (isFullScreenShowing && fullScreenView != null) {
                bindSnapshotToOverlay(appCtx, snapshot, lastBlockedPkgShown)
            }
            if (isReturnPillShowing && returnPillText != null) {
                returnPillText?.text = buildPillLabel(snapshot)
            }
        }
    }

    fun hideFullScreen(context: Context) {
        val appCtx = context.applicationContext
        runOnMain { hideFullScreenInternal(appCtx) }
    }

    /**
     * Smoothly removes the overlay one brief moment AFTER MainActivity draws its resumed dark frame
     * so transitioning back into the app never flashes the Home screen or a distracting app behind it.
     */
    fun hideAfterActivityDrawn(context: Context, delayMs: Long = 110L) {
        val appCtx = context.applicationContext
        runOnMain {
            hideReturnPillInternal(appCtx)
            if (fullScreenView == null || !isFullScreenShowing) return@runOnMain
            cancelPendingHide()
            val r = Runnable {
                pendingHideRunnable = null
                if (MainActivity.isForeground || FocusBlockActivity.isForeground || !FocusSessionStore.isFocusScreenLocked(appCtx)) {
                    lastBlockedPkgShown = ""
                    hideFullScreenInternal(appCtx)
                }
            }
            pendingHideRunnable = r
            mainHandler.postDelayed(r, delayMs)
        }
    }

    fun hideAll(context: Context) {
        val appCtx = context.applicationContext
        lastBlockedPkgShown = ""
        runOnMain {
            cancelPendingHide()
            hideFullScreenInternal(appCtx)
            hideReturnPillInternal(appCtx)
        }
    }

    private fun hideFullScreenInternal(appCtx: Context) {
        val view = fullScreenView
        fullScreenView = null
        statusBadgeText = null
        attemptsBadgeText = null
        blockedBannerText = null
        timerDigitsText = null
        sessionLabelText = null
        progressFillView = null
        progressTrackView = null
        isFullScreenShowing = false
        if (view != null) {
            try {
                val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
    }

    private fun hideReturnPillInternal(appCtx: Context) {
        val view = returnPillView
        returnPillView = null
        returnPillText = null
        isReturnPillShowing = false
        if (view != null) {
            try {
                val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
    }

    private fun buildPillLabel(snapshot: FocusSessionSnapshot): String {
        val time = formatCountdownClock(snapshot.remainingSeconds)
        return if (snapshot.isPaused) "⏸ $time · Focus" else "🔒 $time · Focus"
    }

    private fun buildFullScreenOverlayView(
        appCtx: Context,
        snapshot: FocusSessionSnapshot,
        blockedPackage: String
    ): View {
        val root = object : FrameLayout(appCtx) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                // Swallow Back/Search/Menu so pressing hardware Back never escapes the lock screen.
                if (event.keyCode == KeyEvent.KEYCODE_BACK ||
                    event.keyCode == KeyEvent.KEYCODE_MENU ||
                    event.keyCode == KeyEvent.KEYCODE_SEARCH
                ) {
                    if (event.action == KeyEvent.ACTION_UP) {
                        Toast.makeText(
                            appCtx,
                            "Focus screen locked until timer completes.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            val isDarkOverlay = resolveOverlayDarkMode(appCtx)
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (isDarkOverlay) {
                    intArrayOf(
                        Color.parseColor("#0B1410"),
                        Color.parseColor("#0F1B15"),
                        Color.parseColor("#182A21")
                    )
                } else {
                    intArrayOf(
                        Color.parseColor("#F2F5F1"),
                        Color.parseColor("#F2F5F1"),
                        Color.parseColor("#E7EFE8")
                    )
                }
            )
            requestFocus()
        }

        val scroll = ScrollView(appCtx).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        val content = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(appCtx, 22), dp(appCtx, 58), dp(appCtx, 22), dp(appCtx, 42))
        }

        // Top badge row: lock status + blocked attempt counter
        val badgeRow = LinearLayout(appCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val statusBadge = TextView(appCtx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(Typeface.DEFAULT_BOLD)
            letterSpacing = 0.08f
            setPadding(dp(appCtx, 13), dp(appCtx, 6), dp(appCtx, 13), dp(appCtx, 6))
        }
        statusBadgeText = statusBadge
        badgeRow.addView(statusBadge)

        val attemptsBadge = TextView(appCtx).apply {
            setTextColor(Color.parseColor("#B91C1C"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(appCtx, 10), dp(appCtx, 6), dp(appCtx, 10), dp(appCtx, 6))
            background = roundedBg(
                fillColor = Color.argb(45, 244, 63, 94),
                strokeColor = Color.argb(140, 244, 63, 94),
                strokePx = dp(appCtx, 1),
                radiusPx = dp(appCtx, 99).toFloat()
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(appCtx, 8) }
            visibility = View.GONE
        }
        attemptsBadgeText = attemptsBadge
        badgeRow.addView(attemptsBadge)
        content.addView(badgeRow)

        // Optional blocked app pill
        val blockedBanner = TextView(appCtx).apply {
            setTextColor(Color.parseColor("#92400E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(appCtx, 14), dp(appCtx, 8), dp(appCtx, 14), dp(appCtx, 8))
            background = roundedBg(
                fillColor = Color.argb(38, 245, 158, 11),
                strokeColor = Color.argb(130, 245, 158, 11),
                strokePx = dp(appCtx, 1),
                radiusPx = dp(appCtx, 12).toFloat()
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(appCtx, 16) }
            visibility = View.GONE
        }
        blockedBannerText = blockedBanner
        content.addView(blockedBanner)

        // Hero timer glass card
        val timerCard = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(appCtx, 22), dp(appCtx, 28), dp(appCtx, 22), dp(appCtx, 26))
            background = roundedBg(
                fillColor = Color.parseColor("#0F211E"),
                strokeColor = Color.argb(
                    210,
                    if (snapshot.strictMode) 123 else 234,
                    if (snapshot.strictMode) 63 else 100,
                    if (snapshot.strictMode) 242 else 59
                ),
                strokePx = dp(appCtx, 2),
                radiusPx = dp(appCtx, 28).toFloat()
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(appCtx, 20) }
        }

        val labelView = TextView(appCtx).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(Typeface.DEFAULT_BOLD)
            letterSpacing = 0.04f
        }
        sessionLabelText = labelView
        timerCard.addView(labelView)

        val digitsView = TextView(appCtx).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 60f)
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(appCtx, 6)
                bottomMargin = dp(appCtx, 14)
            }
        }
        timerDigitsText = digitsView
        timerCard.addView(digitsView)

        // Horizontal progress bar
        val track = FrameLayout(appCtx).apply {
            background = roundedBg(
                fillColor = Color.parseColor("#1C3732"),
                strokeColor = Color.TRANSPARENT,
                strokePx = 0,
                radiusPx = dp(appCtx, 99).toFloat()
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(appCtx, 7)
            )
        }
        val fill = View(appCtx).apply {
            background = roundedBg(
                fillColor = if (snapshot.strictMode) Color.parseColor("#6B4CE6") else Color.parseColor("#1B6B5C"),
                strokeColor = Color.TRANSPARENT,
                strokePx = 0,
                radiusPx = dp(appCtx, 99).toFloat()
            )
            layoutParams = FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        track.addView(fill)
        progressTrackView = track
        progressFillView = fill
        timerCard.addView(track)

        val subtitle = TextView(appCtx).apply {
            text = "Return to the timer or open a study shortcut. Android screen pinning is controlled separately."
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(appCtx, 3).toFloat(), 1f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(appCtx, 14) }
        }
        timerCard.addView(subtitle)

        // Primary actions: Return to Focus + AI Tutor
        val primaryRow = LinearLayout(appCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(appCtx, 18) }
        }

        val focusBtn = makeActionButton(
            ctx = appCtx,
            label = "Open Timer",
            bgColor = Color.parseColor("#1B6B5C"),
            textColor = Color.WHITE,
            strokeColor = Color.TRANSPARENT
        ) {
            FocusSessionStore.clearAllowedExternalSession()
            FocusTimerService.bringFocusTimerToFront(appCtx, "Focus")
            mainHandler.postDelayed({
                if (isFullScreenShowing && !MainActivity.isForeground && FocusSessionStore.isFocusScreenLocked(appCtx)) {
                    FocusTimerService.bringFocusTimerToFront(appCtx, "Focus")
                }
            }, 900L)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(appCtx, 48), 1f).apply {
                marginEnd = dp(appCtx, 8)
            }
        }
        primaryRow.addView(focusBtn)

        val tutorBtn = makeActionButton(
            ctx = appCtx,
            label = "AI Tutor",
            bgColor = Color.parseColor("#0F211E"),
            textColor = Color.WHITE,
            strokeColor = Color.parseColor("#0F211E")
        ) {
            FocusSessionStore.clearAllowedExternalSession()
            FocusTimerService.bringFocusTimerToFront(appCtx, "AI Tutor")
            mainHandler.postDelayed({
                if (isFullScreenShowing && !MainActivity.isForeground && FocusSessionStore.isFocusScreenLocked(appCtx)) {
                    FocusTimerService.bringFocusTimerToFront(appCtx, "AI Tutor")
                }
            }, 900L)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(appCtx, 48), 1f).apply {
                marginStart = dp(appCtx, 8)
            }
        }
        primaryRow.addView(tutorBtn)
        timerCard.addView(primaryRow)
        content.addView(timerCard)

        // Always-allowed Essentials card: Phone, SMS, Contacts
        val isDarkOverlay = resolveOverlayDarkMode(appCtx)
        val essentialsCard = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(appCtx, 16), dp(appCtx, 14), dp(appCtx, 16), dp(appCtx, 14))
            background = roundedBg(
                fillColor = if (isDarkOverlay) Color.parseColor("#172C27") else Color.parseColor("#DFEAE0"),
                strokeColor = if (isDarkOverlay) Color.parseColor("#28453E") else Color.argb(95, 16, 185, 129),
                strokePx = dp(appCtx, 1),
                radiusPx = dp(appCtx, 20).toFloat()
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(appCtx, 16) }
        }
        essentialsCard.addView(
            makeSectionHeader(
                appCtx,
                "ESSENTIAL SHORTCUTS",
                if (isDarkOverlay) Color.parseColor("#9AD9C7") else Color.parseColor("#3C504B")
            )
        )

        val essentialApps = AccessibilityHelper.resolveEssentialQuickApps(appCtx)
        val essRow = LinearLayout(appCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(appCtx, 10) }
        }
        essentialApps.forEachIndexed { idx, item ->
            val iconEmoji = when (item.id) {
                "dialer" -> "📞"
                "sms" -> "💬"
                else -> "👤"
            }
            val tile = makeAppTile(
                ctx = appCtx,
                title = item.label,
                packageName = item.packageName,
                fallbackText = iconEmoji,
                accentColor = Color.parseColor("#1B6B5C")
            ) {
                if (!AccessibilityHelper.launchEssentialApp(appCtx, item.id, item.packageName)) {
                    Toast.makeText(appCtx, "${item.label} app unavailable", Toast.LENGTH_SHORT).show()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = dp(appCtx, 8)
                }
            }
            essRow.addView(tile)
        }
        essentialsCard.addView(essRow)

        // Optional study shortcuts; this version does not inspect or block other apps.
        essentialsCard.addView(
            makeSectionHeader(
                appCtx,
                "STUDY SHORTCUTS",
                Color.parseColor("#1B6B5C")
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(appCtx, 16) }
            }
        )

        val slotPackages = AccessibilityHelper.getSlotPackages(appCtx)
        if (slotPackages.isEmpty()) {
            essentialsCard.addView(
                TextView(appCtx).apply {
                    text = "No study shortcuts yet. Add them on the Focus screen."
                    setTextColor(Color.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(appCtx, 6) }
                }
            )
        } else {
            val slotScroll = HorizontalScrollView(appCtx).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(appCtx, 10) }
            }
            val slotRow = LinearLayout(appCtx).apply { orientation = LinearLayout.HORIZONTAL }
            val pm = appCtx.packageManager
            slotPackages.forEachIndexed { idx, pkg ->
                val appLabel = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg.substringAfterLast('.')
                }
                val tile = makeAppTile(
                    ctx = appCtx,
                    title = appLabel,
                    packageName = pkg,
                    fallbackText = appLabel.take(1).uppercase(),
                    accentColor = Color.parseColor("#38BDF8")
                ) {
                    if (!AccessibilityHelper.launchAllowedPackage(appCtx, pkg)) {
                        Toast.makeText(appCtx, "Could not open $appLabel", Toast.LENGTH_SHORT).show()
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(dp(appCtx, 88), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (idx > 0) marginStart = dp(appCtx, 8)
                    }
                }
                slotRow.addView(tile)
            }
            slotScroll.addView(slotRow)
            essentialsCard.addView(slotScroll)
        }
        content.addView(essentialsCard)

        // Spacer + bottom auto-unlock notice (End Focus Session removed during active focus)
        val bottomSpacer = View(appCtx).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f).apply {
                topMargin = dp(appCtx, 20)
            }
        }
        content.addView(bottomSpacer)

        content.addView(
            TextView(appCtx).apply {
                text = if (snapshot.strictMode) {
                    "Strict Mode · Unlocks automatically when timer reaches 00:00"
                } else {
                    "Focus Locked · Unlocks automatically when timer reaches 00:00"
                }
                setTextColor(if (snapshot.strictMode) Color.parseColor("#6B4CE6") else Color.parseColor("#647872"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(Typeface.DEFAULT_BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(appCtx, 12), dp(appCtx, 10), dp(appCtx, 12), dp(appCtx, 10))
            }
        )

        scroll.addView(content)
        root.addView(scroll)
        return root
    }

    private fun bindSnapshotToOverlay(
        appCtx: Context,
        snapshot: FocusSessionSnapshot,
        blockedPackage: String
    ) {
        val statusColor = when {
            snapshot.isPaused -> Color.parseColor("#B45309")
            snapshot.strictMode -> Color.parseColor("#6B4CE6")
            else -> Color.parseColor("#1B6B5C")
        }
        statusBadgeText?.apply {
            text = when {
                snapshot.isPaused -> "● PAUSED · SCREEN LOCKED"
                snapshot.strictMode -> "● STRICT FOCUS LOCK"
                else -> "● FOCUS SCREEN LOCKED"
            }
            setTextColor(statusColor)
            background = roundedBg(
                fillColor = Color.argb(38, Color.red(statusColor), Color.green(statusColor), Color.blue(statusColor)),
                strokeColor = Color.argb(145, Color.red(statusColor), Color.green(statusColor), Color.blue(statusColor)),
                strokePx = dp(appCtx, 1),
                radiusPx = dp(appCtx, 99).toFloat()
            )
        }

        // Legacy per-app attempts badge stays hidden; the notice banner now carries the lock
        // message whenever a specific app was just intercepted (and stays hidden otherwise).
        attemptsBadgeText?.visibility = View.GONE
        blockedBannerText?.apply {
            if (blockedPackage.isNotBlank()) {
                text = "Focus timer is on — you cannot use this app until it reaches 00:00."
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }

        sessionLabelText?.text = snapshot.label.ifBlank { "Deep Focus" }
        timerDigitsText?.text = formatCountdownClock(snapshot.remainingSeconds)

        val track = progressTrackView
        val fill = progressFillView
        if (track != null && fill != null) {
            val totalSec = snapshot.plannedSeconds.coerceAtLeast(1)
            val frac = ((totalSec - snapshot.remainingSeconds).toFloat() / totalSec.toFloat()).coerceIn(0f, 1f)
            track.post {
                val w = track.width
                if (w > 0) {
                    val lp = fill.layoutParams
                    lp.width = (w * frac).toInt().coerceAtLeast(dp(appCtx, 6))
                    fill.layoutParams = lp
                }
            }
        }
    }

    private fun makeSectionHeader(ctx: Context, title: String, color: Int): TextView =
        TextView(ctx).apply {
            text = title
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(Typeface.DEFAULT_BOLD)
            letterSpacing = 0.09f
        }

    private fun makeActionButton(
        ctx: Context,
        label: String,
        bgColor: Int,
        textColor: Int,
        strokeColor: Int,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        setTypeface(Typeface.DEFAULT_BOLD)
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        background = roundedBg(
            fillColor = bgColor,
            strokeColor = strokeColor,
            strokePx = if (strokeColor == Color.TRANSPARENT) 0 else dp(ctx, 1).coerceAtLeast(2),
            radiusPx = dp(ctx, 14).toFloat()
        )
        setOnClickListener { onClick() }
    }

    private fun makeAppTile(
        ctx: Context,
        title: String,
        packageName: String?,
        fallbackText: String,
        accentColor: Int,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        isClickable = true
        isFocusable = true
        setPadding(dp(ctx, 8), dp(ctx, 10), dp(ctx, 8), dp(ctx, 10))
        val isDarkTile = resolveOverlayDarkMode(ctx)
        background = roundedBg(
            fillColor = if (isDarkTile) Color.parseColor("#12231F") else Color.parseColor("#FFFFFF"),
            strokeColor = if (isDarkTile) Color.parseColor("#28453E") else Color.parseColor("#D1DFD3"),
            strokePx = dp(ctx, 1),
            radiusPx = dp(ctx, 16).toFloat()
        )

        val drawable = if (!packageName.isNullOrBlank()) {
            try {
                ctx.packageManager.getApplicationIcon(packageName)
            } catch (_: Exception) {
                null
            }
        } else null

        if (drawable != null) {
            addView(
                ImageView(ctx).apply {
                    setImageDrawable(drawable)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(ctx, 32), dp(ctx, 32))
                }
            )
        } else {
            addView(
                TextView(ctx).apply {
                    text = fallbackText
                    setTextColor(if (isDarkTile) Color.parseColor("#ECF2EE") else Color.parseColor("#0E1D1A"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(ctx, 32), dp(ctx, 32))
                    background = roundedBg(
                        fillColor = Color.argb(45, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                        strokeColor = Color.TRANSPARENT,
                        strokePx = 0,
                        radiusPx = dp(ctx, 10).toFloat()
                    )
                }
            )
        }

        addView(
            TextView(ctx).apply {
                text = title
                setTextColor(if (isDarkTile) Color.parseColor("#ECF2EE") else Color.parseColor("#0E1D1A"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(Typeface.DEFAULT_BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(ctx, 6) }
            }
        )

        setOnClickListener { onClick() }
    }

    private fun roundedBg(
        fillColor: Int,
        strokeColor: Int,
        strokePx: Int,
        radiusPx: Float
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokePx > 0 && strokeColor != Color.TRANSPARENT) {
            setStroke(strokePx, strokeColor)
        }
    }

    private fun dp(ctx: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            ctx.resources.displayMetrics
        ).toInt()

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
