package com.smartfocusai.app

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import java.lang.ref.WeakReference
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

data class InstalledApp(
    val name: String,
    val packageName: String
)

object FocusSchedulePrefs {
    const val PREFS = "smart_focus_preferences"
    const val HOUR = "schedule_hour"
    const val MINUTE = "schedule_minute"
    const val DURATION = "schedule_duration"
    const val ENABLED = "schedule_enabled"
    private const val KEY_NOTIF_ASKED = "notification_permission_asked"
    private const val KEY_ROUTINE_DAY = "routine_tasks_day_key"

    fun hasAskedNotificationPermission(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_NOTIF_ASKED, false)

    fun markAskedNotificationPermission(prefs: SharedPreferences) {
        prefs.edit().putBoolean(KEY_NOTIF_ASKED, true).apply()
    }

    fun getRoutineDayKey(prefs: SharedPreferences): String? =
        prefs.getString(KEY_ROUTINE_DAY, null)

    fun setRoutineDayKey(prefs: SharedPreferences, key: String) {
        prefs.edit().putString(KEY_ROUTINE_DAY, key).apply()
    }
}

// S13: explicit allowlist of tab names the "open_tab" intent extra may request. Anything not in
// this set (from a malicious app crafting an intent, or a stale/garbled value) falls back to the
// safe default "Focus" tab instead of being trusted.
private val OPEN_TAB_ALLOWLIST = setOf("Focus Timer", "Focus", "Daily Routine", "Routine", "AI Tutor", "Tools")

private fun isValidTab(raw: String?): Boolean = raw != null && raw in OPEN_TAB_ALLOWLIST

private fun normalizeTabName(raw: String?): String {
    if (!isValidTab(raw)) return "Focus"
    return when (raw) {
        "Focus Timer", "Focus" -> "Focus"
        "Daily Routine", "Routine" -> "Routine"
        "AI Tutor" -> "AI Tutor"
        "Tools" -> "Tools"
        else -> "Focus"
    }
}

class MainActivity : ComponentActivity() {

    companion object {
        @Volatile
        private var splashShownInProcess = false

        @Volatile
        var isForeground: Boolean = false
            private set

        @Volatile
        var lastKnownTaskId: Int = -1
            private set

        @Volatile
        private var activeRef: WeakReference<MainActivity>? = null

        @Volatile
        private var shouldRepinOnResume: Boolean = false

        var routineTasksNonce by mutableIntStateOf(0)
            private set

        fun notifyRoutineTasksChangedExternally() {
            routineTasksNonce++
        }

        fun isScreenPinned(context: Context): Boolean = try {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am != null && am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
        } catch (_: Exception) {
            false
        }

        fun requestScreenPin(context: Context): Boolean {
            val act = activeRef?.get() ?: return false
            return try {
                act.startLockTask()
                true
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    "Enable “App pinning” in Android Security settings or allow Lock Overlay.",
                    Toast.LENGTH_LONG
                ).show()
                false
            }
        }

        var oauthCallbackNonce by mutableIntStateOf(0)
            private set

        var sharedImageNonce by mutableIntStateOf(0)
            private set

        var sharedTextNonce by mutableIntStateOf(0)
            private set

        fun getForegroundActivity(): ComponentActivity? =
            activeRef?.get()?.takeIf { isForeground && !it.isFinishing && !it.isDestroyed }

        fun releaseScreenPinIfActive(forAllowedLaunch: Boolean): Boolean {
            val act = activeRef?.get() ?: return false
            return try {
                val pinned = isScreenPinned(act)
                if (pinned) {
                    shouldRepinOnResume = forAllowedLaunch
                    act.stopLockTask()
                    true
                } else {
                    if (!forAllowedLaunch) shouldRepinOnResume = false
                    false
                }
            } catch (_: Exception) {
                if (!forAllowedLaunch) shouldRepinOnResume = false
                false
            }
        }
    }

    private var requestedTabState by mutableStateOf("Focus")
    private var requestedTabNonce by mutableIntStateOf(0)
    private var externalPresetState by mutableStateOf<FocusPresetRequest?>(null)
    private val lockHandler = Handler(Looper.getMainLooper())
    private val snapBackDelaysMs = longArrayOf(0L, 450L)
    private val activeSnapRunnables = mutableListOf<Runnable>()
    private var pendingPauseLockRunnable: Runnable? = null
    private var lastActivitySnapRt: Long = 0L

    private fun cancelPauseLock() {
        pendingPauseLockRunnable?.let { lockHandler.removeCallbacks(it) }
        pendingPauseLockRunnable = null
    }

    private val hardBackBlockCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            Toast.makeText(
                this@MainActivity,
                "Focus screen locked — unlocks automatically when the timer reaches 00:00.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private val sessionPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        lockHandler.post {
            hardBackBlockCallback.isEnabled = FocusSessionStore.isFocusScreenLocked(applicationContext)
        }
    }

    private fun isDeviceInteractive(): Boolean = try {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isInteractive != false
    } catch (_: Exception) {
        true
    }

    private fun cancelSnapBacks() {
        activeSnapRunnables.forEach { lockHandler.removeCallbacks(it) }
        activeSnapRunnables.clear()
    }

    private fun engageInstantFocusLock() {
        val appCtx = applicationContext
        val snap = FocusSessionStore.getSnapshot(appCtx)
        if (!snap.isActive || snap.remainingMs <= 0L) return

        // When Overlay permission is granted, ONLY display the single persistent full-screen Kiosk
        // Overlay — NEVER spam startActivity/moveTaskToFront loops that collide and flash against
        // incoming apps or the launcher! User taps "Open Timer" / "AI Tutor" on the overlay when ready.
        if (AccessibilityHelper.hasOverlayPermission(appCtx)) {
            cancelSnapBacks()
            FocusOverlayLockManager.showFullScreenLock(appCtx, snap)
            return
        }

        // Fallback when Overlay permission is NOT granted: pull MainActivity back cleanly with debounce
        val nowRt = android.os.SystemClock.elapsedRealtime()
        if (nowRt - lastActivitySnapRt < 1_400L) return
        lastActivitySnapRt = nowRt
        cancelSnapBacks()
        snapBackDelaysMs.forEach { delayMs ->
            val r = Runnable {
                if (!isForeground &&
                    isDeviceInteractive() &&
                    FocusSessionStore.isFocusScreenLocked(appCtx) &&
                    !FocusSessionStore.hasActiveAllowedExternalSession() &&
                    !FocusSessionStore.isPermissionSetupInProgress()
                ) {
                    FocusTimerService.bringFocusTimerToFront(appCtx, "Focus")
                }
            }
            activeSnapRunnables.add(r)
            if (delayMs == 0L) {
                r.run()
            } else {
                lockHandler.postDelayed(r, delayMs)
            }
        }
    }

    fun applySystemBarsForTheme(isDark: Boolean) {
        val style = if (isDark) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission result handled dynamically via FocusTimerService.canPostNotifications */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        val initialMode = AppThemeMode.load(this)
        FocusPalette.themeMode = initialMode
        val sysNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val initialDark = when (initialMode) {
            AppThemeMode.DARK -> true
            AppThemeMode.LIGHT -> false
            AppThemeMode.SYSTEM -> sysNight
        }
        FocusPalette.isDarkMode = initialDark
        applySystemBarsForTheme(initialDark)
        super.onCreate(savedInstanceState)

        activeRef = WeakReference(this)
        lastKnownTaskId = taskId

        // Registered BEFORE setContent so inner Compose BackHandlers (AI Tutor, sub-screens) run first,
        // and any Back press reaching the root Focus screen is synchronously blocked (including Android 14/15 predictive back).
        hardBackBlockCallback.isEnabled = FocusSessionStore.isFocusScreenLocked(applicationContext)
        onBackPressedDispatcher.addCallback(this, hardBackBlockCallback)
        FocusSessionStore.registerListener(applicationContext, sessionPrefListener)

        // 1.5: restore the live foreground timer notification/ticker when the app is reopened
        // after its process died mid-session (OS memory kill, force-stop, crash). The store
        // already restores correct remaining/paused/blocked state to the UI on its own, but the
        // actual FocusTimerService instance and its ongoing notification do not come back without
        // an explicit restart - and a foreground-launch context like this one (the user just
        // opened the app) is required to legally call startForegroundService() again, unlike a
        // background broadcast receiver. Only do this for a session that is actually running
        // (not paused, not already expired): a paused session has nothing to tick/notify, and an
        // already-expired one is completed exactly once by FocusHubScreen's own
        // reconcileIfExpired() on first load (unchanged) - restarting the service for either
        // would just start it and have it immediately stop itself with no visible effect.
        run {
            val snap = FocusSessionStore.getSnapshot(applicationContext)
            if (snap.isActive && !snap.isPaused && snap.remainingMs > 0L && !FocusTimerService.isServiceRunning) {
                FocusTimerService.start(applicationContext)
            }
        }

        // Process share/OAuth/preset intents ONLY on fresh creation. On rotation or process
        // recreation the same intent re-runs here and would duplicate the shared-text/image
        // import, re-exchange an already-used OAuth code (invalid_grant), or re-show the preset
        // dialog. New intents for this singleTask activity always arrive via onNewIntent below.
        if (savedInstanceState == null) {
            handleNavigationIntent(intent)
        }

        setContent {
            SmartFocusApp(
                requestedTab = requestedTabState,
                requestedTabNonce = requestedTabNonce,
                externalPreset = externalPresetState,
                onExternalPresetConsumed = { externalPresetState = null },
                shouldShowSplash = !splashShownInProcess,
                onSplashFinished = { splashShownInProcess = true },
                onPrivacyReady = { requestNotificationPermissionOnce() },
                onExitBeforeConsent = { finish() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        activeRef = WeakReference(this)
        isForeground = true
        lastKnownTaskId = taskId
        cancelPauseLock()
        cancelSnapBacks()
        FocusSessionStore.clearAllowedExternalSession()
        // Wait briefly for our Compose frame to draw before lifting the overlay — zero flash!
        FocusOverlayLockManager.hideAfterActivityDrawn(applicationContext, delayMs = 110L)

        val lockedNow = FocusSessionStore.isFocusScreenLocked(applicationContext)
        hardBackBlockCallback.isEnabled = lockedNow
        if (lockedNow && shouldRepinOnResume) {
            shouldRepinOnResume = false
            runCatching { startLockTask() }
        } else if (!lockedNow) {
            shouldRepinOnResume = false
        }
    }

    override fun onPause() {
        isForeground = false
        super.onPause()
        // Fires the VERY MILLISECOND a gesture swipe-up, Recents, or Home press starts (no 1-2s gap
        // waiting for onStop() while the user could tap another app icon!).
        if (!isDeviceInteractive() || isChangingConfigurations || FocusBlockActivity.isForeground) return
        val appCtx = applicationContext
        if (AccessibilityHelper.hasOverlayPermission(appCtx) &&
            FocusSessionStore.isFocusScreenLocked(appCtx) &&
            !FocusSessionStore.hasActiveAllowedExternalSession() &&
            !FocusSessionStore.isPermissionSetupInProgress()
        ) {
            cancelPauseLock()
            val r = Runnable {
                pendingPauseLockRunnable = null
                if (!isForeground &&
                    isDeviceInteractive() &&
                    !FocusBlockActivity.isForeground &&
                    FocusSessionStore.isFocusScreenLocked(appCtx) &&
                    !FocusSessionStore.hasActiveAllowedExternalSession() &&
                    !FocusSessionStore.isPermissionSetupInProgress()
                ) {
                    FocusOverlayLockManager.showFullScreenLock(
                        appCtx,
                        FocusSessionStore.getSnapshot(appCtx)
                    )
                }
            }
            pendingPauseLockRunnable = r
            lockHandler.postDelayed(r, 45L)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        cancelPauseLock()
        // Fires immediately when user taps Home or Recents (or switches via gesture).
        if (!isDeviceInteractive() || isChangingConfigurations) return
        if (FocusSessionStore.isFocusScreenLocked(applicationContext) &&
            !FocusSessionStore.consumeAllowedExternalLaunch() &&
            !FocusSessionStore.hasActiveAllowedExternalSession() &&
            !FocusSessionStore.isPermissionSetupInProgress()
        ) {
            engageInstantFocusLock()
        }
    }

    override fun onStop() {
        super.onStop()
        cancelPauseLock()
        // Backup safety net for gesture Recents swipe-up, notification-shade app launch, or split-screen
        if (!isDeviceInteractive() || isChangingConfigurations || FocusBlockActivity.isForeground) return
        if (FocusSessionStore.isFocusScreenLocked(applicationContext) &&
            !FocusSessionStore.hasActiveAllowedExternalSession() &&
            !FocusSessionStore.isPermissionSetupInProgress()
        ) {
            engageInstantFocusLock()
        }
    }

    override fun onDestroy() {
        cancelPauseLock()
        cancelSnapBacks()
        FocusSessionStore.unregisterListener(applicationContext, sessionPrefListener)
        if (activeRef?.get() === this) {
            activeRef = null
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    private fun handleNavigationIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val sharedUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (sharedUri != null) {
                InAppAiPrefs.pendingSharedImageUri = sharedUri
                sharedImageNonce++
                requestedTabState = "AI Tutor"
                requestedTabNonce++
                return
            }
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (sharedText.isNotEmpty()) {
                InAppAiPrefs.pendingSharedText = sharedText
                sharedTextNonce++
                requestedTabState = "AI Tutor"
                requestedTabNonce++
                return
            }
        }
        val dataUri = intent?.data
        if (dataUri != null && dataUri.scheme == "com.smartfocusai.app") {
            // Only the registered OAuth redirect may trigger callback handling — any website
            // can mint a link with this scheme, and it must not switch tabs or fake a sign-in
            // attempt. Accept both URI forms of the registered "com.smartfocusai.app:/oauth2redirect".
            val isRegisteredRedirect = dataUri.path == "/oauth2redirect" ||
                (dataUri.host == "oauth2redirect" && dataUri.path.isNullOrEmpty())
            if (isRegisteredRedirect) {
                GoogleCloudConnector.pendingOAuthCallbackUri = dataUri
                oauthCallbackNonce++
                requestedTabState = "AI Tutor"
                requestedTabNonce++
                return
            }
            // Any other link using our scheme is ignored (falls through, no tab change).
        }
        val tab = intent?.getStringExtra("open_tab")
        if (!tab.isNullOrBlank()) {
            requestedTabState = normalizeTabName(tab)
            requestedTabNonce++
        }
        val presetMin = intent?.getIntExtra("preset_duration", -1) ?: -1
        if (presetMin in 1..360) {
            externalPresetState = FocusPresetRequest(
                id = System.nanoTime(),
                durationMinutes = presetMin,
                label = intent?.getStringExtra("preset_label").orEmpty()
            )
        }
    }

    private fun requestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return

        val prefs = getSharedPreferences(FocusSchedulePrefs.PREFS, Context.MODE_PRIVATE)
        if (!FocusSchedulePrefs.hasAskedNotificationPermission(prefs)) {
            FocusSchedulePrefs.markAskedNotificationPermission(prefs)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

internal fun loadSavedRoutineTasks(context: Context): List<RoutineTask> {
    val prefs = context.applicationContext.getSharedPreferences(FocusSchedulePrefs.PREFS, Context.MODE_PRIVATE)
    return loadRoutineTasks(prefs)
}

internal fun mergeRestoredRoutineTasks(context: Context, restored: List<RoutineTask>): Int {
    if (restored.isEmpty()) return 0
    val prefs = context.applicationContext.getSharedPreferences(FocusSchedulePrefs.PREFS, Context.MODE_PRIVATE)
    val existing = loadRoutineTasks(prefs)
    val byId = LinkedHashMap<String, RoutineTask>()
    existing.forEach { byId[it.id] = it }
    var added = 0
    restored.forEach { task ->
        if (!byId.containsKey(task.id)) {
            byId[task.id] = task
            added++
        }
    }
    if (added > 0) {
        val merged = byId.values.toList()
        persistRoutineTasks(prefs, merged)
        RoutineTaskAlarmReceiver.syncAllTaskReminders(context, merged)
        android.os.Handler(Looper.getMainLooper()).post {
            MainActivity.notifyRoutineTasksChangedExternally()
        }
    }
    return added
}

private fun loadRoutineTasks(prefs: SharedPreferences): List<RoutineTask> {
    val todayKey = FocusSessionStore.dayKey()
    val savedDayKey = FocusSchedulePrefs.getRoutineDayKey(prefs)
    val shouldResetChecks = savedDayKey != null && savedDayKey != todayKey
    if (savedDayKey != todayKey) {
        FocusSchedulePrefs.setRoutineDayKey(prefs, todayKey)
    }

    val list = mutableListOf<RoutineTask>()
    try {
        val array = JSONArray(prefs.getString("routine_tasks", "[]"))
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val dateKey = item.optString("dateKey", "")
            list.add(
                RoutineTask(
                    id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                    section = item.optString("section", "Morning"),
                    title = item.optString("title", ""),
                    // Daily tasks reset their done flag each new day; dated one-shot tasks keep their state.
                    done = if (shouldResetChecks && dateKey.isBlank()) false else item.optBoolean("done", false),
                    timeLabel = item.optString("timeLabel", ""),
                    durationMinutes = item.optInt("durationMinutes", 25).coerceAtLeast(5),
                    reminderEnabled = item.optBoolean("reminderEnabled", false),
                    dateKey = dateKey
                )
            )
        }
    } catch (_: Exception) {
        // Corrupt/unreadable payload: stash the raw string first so no later write can
        // silently destroy it. The parsed list still falls through as before (empty view),
        // but the original bytes remain recoverable from the backup key.
        runCatching {
            val raw = prefs.getString("routine_tasks", null)
            if (!raw.isNullOrBlank()) {
                prefs.edit().putString("routine_tasks_unreadable_backup", raw).apply()
            }
        }
    }
    if (shouldResetChecks && list.isNotEmpty()) {
        persistRoutineTasks(prefs, list)
    }
    return list
}

private fun persistRoutineTasks(prefs: SharedPreferences, tasks: List<RoutineTask>) {
    val array = JSONArray()
    tasks.forEach { task ->
        array.put(
            JSONObject()
                .put("id", task.id)
                .put("section", task.section)
                .put("title", task.title)
                .put("done", task.done)
                .put("timeLabel", task.timeLabel)
                .put("durationMinutes", task.durationMinutes)
                .put("reminderEnabled", task.reminderEnabled)
                .put("dateKey", task.dateKey)
        )
    }
    prefs.edit().putString("routine_tasks", array.toString()).apply()
}

private fun persistSlot(prefs: SharedPreferences, slotIndex: Int, packages: List<String>) {
    prefs.edit().putStringSet("slot_$slotIndex", packages.toSet()).apply()
}

@Composable
fun SmartFocusApp(
    requestedTab: String = "Focus",
    requestedTabNonce: Int = 0,
    externalPreset: FocusPresetRequest? = null,
    onExternalPresetConsumed: () -> Unit = {},
    shouldShowSplash: Boolean = false,
    onSplashFinished: () -> Unit = {},
    onPrivacyReady: () -> Unit = {},
    onExitBeforeConsent: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(FocusSchedulePrefs.PREFS, Context.MODE_PRIVATE)
    }

    var showSplash by remember { mutableStateOf(shouldShowSplash) }
    var privacyAccepted by remember { mutableStateOf(AppConsentPrefs.isPrivacyPolicyAccepted(prefs)) }
    var permissionsOnboardingDone by remember {
        val initialOverlay = AccessibilityHelper.hasOverlayPermission(context)
        mutableStateOf(
            !AppConsentPrefs.shouldShowPermissionsOnboarding(
                prefs = prefs,
                hasOverlayPermission = initialOverlay,
                hasAccessibilityPermission = true
            )
        )
    }
    var selectedPage by rememberSaveable { mutableStateOf(requestedTab) }
    var pendingFocusPreset by remember { mutableStateOf<FocusPresetRequest?>(null) }
    // New vs Classic UI chrome (persisted; New is the default, Classic stays one tap away).
    var useNewUi by remember { mutableStateOf(UiStylePrefs.useNewUi(context)) }

    LaunchedEffect(privacyAccepted, permissionsOnboardingDone, showSplash) {
        if (privacyAccepted && permissionsOnboardingDone && !showSplash) {
            onPrivacyReady()
        }
    }

    // Focus-session completion feedback that survives navigation: the Focus tab's own ticker
    // (FocusHubScreen.syncFromStore) only runs while that tab is composed, so a session ending
    // while the user is on Routine/AI Tutor previously produced no in-app feedback at all (only
    // the system notification). This app-wide poller catches the same completedBannerPending
    // transition and surfaces a Snackbar on any other tab, without consuming the banner flag -
    // visiting Focus afterwards still shows the full FocusCompletionView exactly as before.
    val completionSnackbarHostState = remember { SnackbarHostState() }
    var lastSnackbarCompletionKey by rememberSaveable { mutableStateOf<String?>(null) }
    val completionPollerLifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            // The composition survives onStop, so without this STARTED guard the prefs poll
            // would keep waking once per second while the app sits in the background.
            if (completionPollerLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                val snap = FocusSessionStore.getSnapshot(context)
                val completion = snap.lastCompletion
                if (snap.completedBannerPending && completion != null && selectedPage != "Focus") {
                    val key = "${completion.todayCompletedSessions}_${completion.minutes}_${completion.label}"
                    if (key != lastSnackbarCompletionKey) {
                        lastSnackbarCompletionKey = key
                        completionSnackbarHostState.showSnackbar(
                            message = "Session complete - ${completion.minutes} min of ${completion.label}. Open Focus to see details.",
                            duration = SnackbarDuration.Long
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(requestedTabNonce) {
        if (requestedTabNonce > 0) {
            selectedPage = requestedTab
        }
    }

    LaunchedEffect(externalPreset?.id) {
        if (externalPreset != null) {
            pendingFocusPreset = externalPreset
            selectedPage = "Focus"
            onExternalPresetConsumed()
        }
    }

    var showAppPicker by remember { mutableStateOf(false) }
    var selectedSlot by remember { mutableIntStateOf(0) }

    val slots = remember {
        List(6) { index ->
            mutableStateListOf<String>().apply {
                val saved = prefs.getStringSet("slot_$index", emptySet()) ?: emptySet()
                saved.sorted().firstOrNull()?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }

    val installedApps = remember { mutableStateListOf<InstalledApp>() }
    var restrictedInstalledCount by remember { mutableIntStateOf(0) }

    val tasks = remember {
        mutableStateListOf<RoutineTask>().apply {
            addAll(loadRoutineTasks(prefs))
        }
    }
    val externalRoutineNonce = MainActivity.routineTasksNonce
    LaunchedEffect(externalRoutineNonce) {
        if (externalRoutineNonce > 0) {
            tasks.clear()
            tasks.addAll(loadRoutineTasks(prefs))
        }
    }

    var taskText by rememberSaveable { mutableStateOf("") }
    var taskTimeLabel by rememberSaveable { mutableStateOf("") }
    var taskDurationMin by rememberSaveable { mutableIntStateOf(25) }
    var selectedSection by rememberSaveable { mutableStateOf("Morning") }

    var savedHour by remember { mutableIntStateOf(prefs.getInt(FocusSchedulePrefs.HOUR, 8)) }
    var savedMinute by remember { mutableIntStateOf(prefs.getInt(FocusSchedulePrefs.MINUTE, 0)) }
    var scheduleHour by rememberSaveable { mutableStateOf(savedHour.toString()) }
    var scheduleMinute by rememberSaveable { mutableStateOf(savedMinute.toString().padStart(2, '0')) }
    var scheduleDuration by rememberSaveable { mutableIntStateOf(prefs.getInt(FocusSchedulePrefs.DURATION, 25)) }
    var scheduleEnabled by rememberSaveable { mutableStateOf(prefs.getBoolean(FocusSchedulePrefs.ENABLED, false)) }
    var scheduleError by remember { mutableStateOf("") }

    LaunchedEffect(showSplash) {
        if (showSplash) {
            delay(750L)
            showSplash = false
            onSplashFinished()
        }
    }

    LaunchedEffect(Unit) {
        val (apps, restrictedCount) = withContext(Dispatchers.IO) {
            try {
                val pm = context.packageManager
                val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val resolved = pm.queryIntentActivities(launcherIntent, 0)
                val seen = HashSet<String>()
                val restricted = 0
                val allowedList = mutableListOf<InstalledApp>()

                for (info in resolved) {
                    val pkg = info.activityInfo?.packageName ?: continue
                    if (pkg == context.packageName || !seen.add(pkg)) continue
                    val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
                    allowedList.add(InstalledApp(name = label, packageName = pkg))
                }
                allowedList.sortedBy { it.name.lowercase() } to restricted
            } catch (_: Exception) {
                emptyList<InstalledApp>() to 0
            }
        }
        installedApps.clear()
        installedApps.addAll(apps)
        restrictedInstalledCount = restrictedCount
    }

    var isFocusLocked by remember {
        mutableStateOf(FocusSessionStore.isFocusScreenLocked(context))
    }
    DisposableEffect(context) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            isFocusLocked = FocusSessionStore.isFocusScreenLocked(context)
        }
        FocusSessionStore.registerListener(context, listener)
        isFocusLocked = FocusSessionStore.isFocusScreenLocked(context)
        onDispose { FocusSessionStore.unregisterListener(context, listener) }
    }
    LaunchedEffect(isFocusLocked, selectedPage) {
        if (isFocusLocked && selectedPage != "Focus" && selectedPage != "AI Tutor") {
            selectedPage = "Focus"
        }
    }
    // Lightweight 1s safety check ONLY while a Focus session is actively locked (zero idle polling!)
    LaunchedEffect(isFocusLocked) {
        while (isFocusLocked) {
            delay(1_000L)
            val stillLocked = FocusSessionStore.isFocusScreenLocked(context)
            if (stillLocked != isFocusLocked) {
                isFocusLocked = stillLocked
            }
        }
    }

    BackHandler(enabled = selectedPage != "Focus") {
        selectedPage = "Focus"
    }

    // Prevent hardware Back / gesture Back from closing or minimizing the timer while ANY Focus session is active
    BackHandler(enabled = selectedPage == "Focus" && isFocusLocked) {
        Toast.makeText(
            context,
            "Focus screen locked — unlocks automatically when the timer reaches 00:00.",
            Toast.LENGTH_SHORT
        ).show()
    }

    // Load persisted Botanical Studio / Botanical Night / System Auto theme preference
    LaunchedEffect(Unit) {
        FocusPalette.themeMode = AppThemeMode.load(context)
        SmartFocusWidgetProvider.refreshAll(context)
    }
    val systemDark = isSystemInDarkTheme()
    val resolvedDark = when (FocusPalette.themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }
    SideEffect {
        if (FocusPalette.isDarkMode != resolvedDark) {
            FocusPalette.isDarkMode = resolvedDark
        }
    }
    LaunchedEffect(resolvedDark) {
        (context as? MainActivity)?.applySystemBarsForTheme(resolvedDark)
    }

    MaterialTheme(colorScheme = FocusPalette.ColorScheme) {
        if (showSplash) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(FocusPalette.Surface, FocusPalette.Bg, FocusPalette.CardSoft)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                SplashWelcomeBranding()
            }
        } else if (!privacyAccepted) {
            PrivacyPolicyConsentGateScreen(
                onAccepted = {
                    AppConsentPrefs.markPrivacyPolicyAccepted(prefs)
                    privacyAccepted = true
                    val hasOverlayNow = AccessibilityHelper.hasOverlayPermission(context)
                    if (hasOverlayNow) {
                        AppConsentPrefs.markPermissionsOnboardingSeen(prefs)
                        permissionsOnboardingDone = true
                    } else {
                        permissionsOnboardingDone = false
                    }
                },
                onExitApp = onExitBeforeConsent
            )
        } else if (!permissionsOnboardingDone) {
            AppPermissionsOnboardingScreen(
                onContinue = {
                    AppConsentPrefs.markPermissionsOnboardingSeen(prefs)
                    permissionsOnboardingDone = true
                },
                onSkipForNow = {
                    AppConsentPrefs.markPermissionsOnboardingSeen(prefs)
                    permissionsOnboardingDone = true
                },
                onExitApp = onExitBeforeConsent
            )
        } else {
            val view = LocalView.current
            val lightBars = !FocusPalette.isDarkMode
            SideEffect {
                val win = (view.context as? Activity)?.window
                if (win != null) {
                    val controller = WindowCompat.getInsetsController(win, view)
                    controller.isAppearanceLightStatusBars = lightBars
                    controller.isAppearanceLightNavigationBars = lightBars
                }
            }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = FocusPalette.Bg
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(FocusPalette.Bg)
                        // Neo UI: soft aurora wash — Marigold glow from the top, teal glow from
                        // the bottom, layered over the base color. Classic UI keeps the flat bg.
                        .then(
                            if (useNewUi) {
                                // Dark mode needs much stronger glows — at 0.13 the marigold
                                // wash was invisible on the near-black dark background.
                                val topAlpha = if (FocusPalette.isDarkMode) 0.34f else 0.13f
                                val bottomAlpha = if (FocusPalette.isDarkMode) 0.26f else 0.10f
                                Modifier
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                FocusPalette.Marigold.copy(alpha = topAlpha),
                                                FocusPalette.Marigold.copy(alpha = 0f),
                                                FocusPalette.Marigold.copy(alpha = 0f)
                                            )
                                        )
                                    )
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                FocusPalette.Coral.copy(alpha = 0f),
                                                FocusPalette.Coral.copy(alpha = 0f),
                                                FocusPalette.Coral.copy(alpha = bottomAlpha)
                                            )
                                        )
                                    )
                            } else {
                                Modifier
                            }
                        )
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    val renderMainPage: @Composable (String) -> Unit = { page ->
                            when (page) {
                                "Focus" -> FocusHubPage(
                                    slots = slots,
                                    installedApps = installedApps,
                                    restrictedInstalledCount = restrictedInstalledCount,
                                    pendingPreset = pendingFocusPreset,
                                    onPresetConsumed = { pendingFocusPreset = null },
                                    onRequestEditSlot = { slotIdx ->
                                        selectedSlot = slotIdx
                                        showAppPicker = true
                                    },
                                    onOpenSlotApp = { pkg ->
                                        if (!AccessibilityHelper.launchAllowedPackage(context, pkg)) {
                                            Toast.makeText(context, "Could not open app", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    usingNewUi = useNewUi,
                                    onToggleUiStyle = {
                                        val next = !useNewUi
                                        UiStylePrefs.setUseNewUi(context, next)
                                        useNewUi = next
                                    }
                                )

                                "Routine" -> DailyRoutinePage(
                                    allTasks = tasks.toList(),
                                    taskText = taskText,
                                    taskTimeLabel = taskTimeLabel,
                                    taskDurationMin = taskDurationMin,
                                    selectedSection = selectedSection,
                                    accent = FocusPalette.Lime,
                                    scheduleHour = scheduleHour,
                                    scheduleMinute = scheduleMinute,
                                    scheduleDuration = scheduleDuration,
                                    scheduleEnabled = scheduleEnabled,
                                    scheduleError = scheduleError,
                                    savedScheduleHour = savedHour,
                                    savedScheduleMinute = savedMinute,
                                    onTaskTextChange = { taskText = it },
                                    onTaskTimeLabelChange = { taskTimeLabel = it },
                                    onTaskDurationChange = { taskDurationMin = it },
                                    onSectionChange = { selectedSection = it },
                                    onAddTask = { dateKey ->
                                        val clean = taskText.trim()
                                        if (clean.isNotEmpty()) {
                                            val canRemind = RoutineTaskAlarmReceiver.parseTaskStartTime(taskTimeLabel.trim()) != null
                                            val newTask = RoutineTask(
                                                section = selectedSection,
                                                title = clean,
                                                done = false,
                                                timeLabel = taskTimeLabel.trim(),
                                                durationMinutes = taskDurationMin,
                                                reminderEnabled = canRemind,
                                                dateKey = dateKey
                                            )
                                            val scheduled = canRemind && RoutineTaskAlarmReceiver.scheduleTaskReminder(context, newTask)
                                            tasks.add(if (canRemind && !scheduled) newTask.copy(reminderEnabled = false) else newTask)
                                            persistRoutineTasks(prefs, tasks)
                                            taskText = ""
                                            taskTimeLabel = ""
                                        }
                                    },
                                    onAddTemplateTask = { sec, title, timeStr, dur, dateKey ->
                                        val canRemind = RoutineTaskAlarmReceiver.parseTaskStartTime(timeStr) != null
                                        val newTask = RoutineTask(
                                            section = sec,
                                            title = title,
                                            done = false,
                                            timeLabel = timeStr,
                                            durationMinutes = dur,
                                            reminderEnabled = canRemind,
                                            dateKey = dateKey
                                        )
                                        val scheduled = canRemind && RoutineTaskAlarmReceiver.scheduleTaskReminder(context, newTask)
                                        tasks.add(if (canRemind && !scheduled) newTask.copy(reminderEnabled = false) else newTask)
                                        persistRoutineTasks(prefs, tasks)
                                    },
                                    onAddTaskWithReminder = { sec, title, timeStr, dur, wantReminder, dateKey ->
                                        val canRemind = wantReminder && RoutineTaskAlarmReceiver.parseTaskStartTime(timeStr) != null
                                        val newTask = RoutineTask(
                                            section = sec,
                                            title = title,
                                            done = false,
                                            timeLabel = timeStr,
                                            durationMinutes = dur,
                                            reminderEnabled = canRemind,
                                            dateKey = dateKey
                                        )
                                        val scheduled = canRemind && RoutineTaskAlarmReceiver.scheduleTaskReminder(context, newTask)
                                        val finalTask = if (canRemind && !scheduled) newTask.copy(reminderEnabled = false) else newTask
                                        tasks.add(finalTask)
                                        persistRoutineTasks(prefs, tasks)
                                        if (scheduled) {
                                            val whenLabel = if (dateKey.isNotBlank()) "on $dateKey" else "daily"
                                            Toast.makeText(context, "Reminder set $whenLabel at $timeStr", Toast.LENGTH_SHORT).show()
                                        } else if (wantReminder) {
                                            Toast.makeText(context, "Added! Set a start time (e.g. 07:00 AM) or an earlier time to enable the alarm.", Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    onTaskToggle = { id, checked ->
                                        val idx = tasks.indexOfFirst { it.id == id }
                                        if (idx >= 0) {
                                            tasks[idx] = tasks[idx].copy(done = checked)
                                            persistRoutineTasks(prefs, tasks)
                                        }
                                    },
                                    onEditTask = { id, newTitle, newTime, newDur, dateKey ->
                                        val idx = tasks.indexOfFirst { it.id == id }
                                        if (idx >= 0) {
                                            val updated = tasks[idx].copy(
                                                title = newTitle.trim().ifBlank { tasks[idx].title },
                                                timeLabel = newTime.trim(),
                                                durationMinutes = newDur.coerceAtLeast(5),
                                                dateKey = dateKey
                                            )
                                            tasks[idx] = updated
                                            persistRoutineTasks(prefs, tasks)
                                            if (updated.reminderEnabled) {
                                                val ok = RoutineTaskAlarmReceiver.scheduleTaskReminder(context, updated)
                                                if (!ok) {
                                                    tasks[idx] = updated.copy(reminderEnabled = false)
                                                    persistRoutineTasks(prefs, tasks)
                                                }
                                            }
                                        }
                                    },
                                    onDeleteTask = { id ->
                                        val idx = tasks.indexOfFirst { it.id == id }
                                        if (idx >= 0) {
                                            RoutineTaskAlarmReceiver.cancelTaskReminder(context, id)
                                            tasks.removeAt(idx)
                                            persistRoutineTasks(prefs, tasks)
                                        }
                                    },
                                    onToggleTaskReminder = { id ->
                                        val idx = tasks.indexOfFirst { it.id == id }
                                        if (idx >= 0) {
                                            val current = tasks[idx]
                                            if (current.reminderEnabled) {
                                                RoutineTaskAlarmReceiver.cancelTaskReminder(context, current.id)
                                                tasks[idx] = current.copy(reminderEnabled = false)
                                                persistRoutineTasks(prefs, tasks)
                                                Toast.makeText(context, "Reminder off for \"${current.title}\"", Toast.LENGTH_SHORT).show()
                                            } else {
                                                val parsed = RoutineTaskAlarmReceiver.parseTaskStartTime(current.timeLabel)
                                                if (parsed == null) {
                                                    Toast.makeText(
                                                        context,
                                                        "Edit task and add a start time (e.g. 07:00 AM) to enable a reminder.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                } else {
                                                    val enabledTask = current.copy(reminderEnabled = true)
                                                    val scheduled = RoutineTaskAlarmReceiver.scheduleTaskReminder(context, enabledTask)
                                                    if (scheduled) {
                                                        tasks[idx] = enabledTask
                                                        persistRoutineTasks(prefs, tasks)
                                                        Toast.makeText(
                                                            context,
                                                            "Reminder set for ${current.timeLabel}" +
                                                                (if (current.dateKey.isNotBlank()) " · ${current.dateKey}" else " (daily)"),
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    } else {
                                                        Toast.makeText(context, "Could not schedule reminder alarm.", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    onResetAllDone = {
                                        for (i in tasks.indices) {
                                            if (tasks[i].done) tasks[i] = tasks[i].copy(done = false)
                                        }
                                        persistRoutineTasks(prefs, tasks)
                                    },
                                    onStartTaskFocus = { task ->
                                        pendingFocusPreset = FocusPresetRequest(
                                            id = System.nanoTime(),
                                            durationMinutes = task.durationMinutes,
                                            label = task.title
                                        )
                                        selectedPage = "Focus"
                                    },
                                    onHourChange = {
                                        scheduleHour = it.filter(Char::isDigit).take(2)
                                        scheduleError = ""
                                    },
                                    onMinuteChange = {
                                        scheduleMinute = it.filter(Char::isDigit).take(2)
                                        scheduleError = ""
                                    },
                                    onDurationChange = { scheduleDuration = it },
                                    onSchedule = {
                                        val hour = scheduleHour.toIntOrNull()
                                        val minute = scheduleMinute.toIntOrNull()
                                        if (hour == null || hour !in 0..23) {
                                            scheduleError = "Please enter an hour between 0 and 23."
                                        } else if (minute == null || minute !in 0..59) {
                                            scheduleError = "Please enter minutes between 0 and 59."
                                        } else {
                                            scheduleError = ""
                                            savedHour = hour
                                            savedMinute = minute
                                            scheduleMinute = minute.toString().padStart(2, '0')
                                            prefs.edit()
                                                .putInt(FocusSchedulePrefs.HOUR, hour)
                                                .putInt(FocusSchedulePrefs.MINUTE, minute)
                                                .putInt(FocusSchedulePrefs.DURATION, scheduleDuration)
                                                .putBoolean(FocusSchedulePrefs.ENABLED, true)
                                                .apply()
                                            scheduleEnabled = true
                                            scheduleDailyNotification(context, hour, minute)
                                        }
                                    },
                                    onCancelSchedule = {
                                        cancelDailyNotification(context)
                                        scheduleEnabled = false
                                        scheduleError = ""
                                        prefs.edit().putBoolean(FocusSchedulePrefs.ENABLED, false).apply()
                                    },
                                    usingNewUi = useNewUi
                                )

                                "Tools" -> ToolsHubPage(
                                    onOpenAiTutorScreen = { selectedPage = "AI Tutor" },
                                    usingNewUi = useNewUi
                                )

                                "AI Tutor" -> AiTutorPage(
                                    accent = FocusPalette.Violet,
                                    onExitToToolsHub = { selectedPage = "Tools" },
                                    usingNewUi = useNewUi
                                )

                                else -> AiTutorPage(accent = FocusPalette.Violet, usingNewUi = useNewUi)
                            }
                    }

                    // Unified page host: pages switch INSTANTLY (no slide transition and no
                    // book-curl animation anywhere) and the capsule dock shows labeled nav
                    // destinations. Focus-lock behavior is unchanged — Routine/Tools taps stay
                    // Toast-gated while locked, and locked Routine shows as "Locked".
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        renderMainPage(selectedPage)
                    }

                    Spacer(Modifier.height(10.dp))

                    // Shared navigation actions — single source of truth for BOTH docks, so the
                    // Strict-Focus Toast gates behave identically in Classic and Neo UI.
                    val goFocus: () -> Unit = { selectedPage = "Focus" }
                    val goRoutine: () -> Unit = {
                        if (isFocusLocked) {
                            Toast.makeText(context, "Stay on Focus Timer or AI Tutor until session ends.", Toast.LENGTH_SHORT).show()
                        } else {
                            selectedPage = "Routine"
                        }
                    }
                    val goAiTutor: () -> Unit = { selectedPage = "AI Tutor" }
                    val goTools: () -> Unit = {
                        if (isFocusLocked) {
                            Toast.makeText(context, "Stay on Focus Timer or AI Tutor until session ends.", Toast.LENGTH_SHORT).show()
                        } else {
                            selectedPage = "Tools"
                        }
                    }

                    if (!useNewUi) {
                        // Classic dock — original Matte Jet-Black Editorial capsule, untouched.
                        // (Focus · Routine · AI Tutor · Tools)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(FocusPalette.DockSurfaceBrush)
                                .border(1.dp, Color(0xFF23423C), RoundedCornerShape(99.dp))
                                .padding(vertical = 6.dp, horizontal = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BottomNavDestination(
                                icon = Icons.Default.Timer,
                                label = "Focus",
                                selected = selectedPage == "Focus",
                                accent = FocusPalette.Marigold,
                                activeBrush = FocusPalette.MarigoldPillBrush,
                                activeContentColor = FocusPalette.Ink,
                                modifier = Modifier.weight(1f),
                                onClick = goFocus
                            )
                            BottomNavDestination(
                                icon = Icons.Default.Schedule,
                                label = if (isFocusLocked) "Locked" else "Routine",
                                selected = selectedPage == "Routine",
                                accent = FocusPalette.Marigold,
                                activeBrush = FocusPalette.MarigoldPillBrush,
                                activeContentColor = FocusPalette.Ink,
                                modifier = Modifier.weight(1f),
                                onClick = goRoutine
                            )
                            BottomNavDestination(
                                icon = Icons.Default.AutoAwesome,
                                label = "AI Tutor",
                                selected = selectedPage == "AI Tutor",
                                accent = FocusPalette.Marigold,
                                activeBrush = FocusPalette.MarigoldPillBrush,
                                activeContentColor = FocusPalette.Ink,
                                modifier = Modifier.weight(1f),
                                onClick = goAiTutor
                            )
                            BottomNavDestination(
                                icon = Icons.Default.Build,
                                label = "Tools",
                                selected = selectedPage == "Tools",
                                accent = FocusPalette.Marigold,
                                activeBrush = FocusPalette.MarigoldPillBrush,
                                activeContentColor = FocusPalette.Ink,
                                modifier = Modifier.weight(1f),
                                onClick = goTools
                            )
                        }
                    } else {
                        // Neo dock — glassy floating segmented card with a solid marigold
                        // active pill. Same four labeled destinations, same locked behavior.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .shadow(12.dp, RoundedCornerShape(28.dp))
                                .clip(RoundedCornerShape(28.dp))
                                .background(FocusPalette.CardSoft.copy(alpha = 0.96f))
                                .border(1.dp, FocusPalette.BorderStrong, RoundedCornerShape(28.dp))
                                .padding(vertical = 6.dp, horizontal = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NeoBottomNavDestination(
                                icon = Icons.Default.Timer,
                                label = "Focus",
                                selected = selectedPage == "Focus",
                                accent = FocusPalette.Marigold,
                                modifier = Modifier.weight(1f),
                                onClick = goFocus
                            )
                            NeoBottomNavDestination(
                                icon = Icons.Default.Schedule,
                                label = if (isFocusLocked) "Locked" else "Routine",
                                selected = selectedPage == "Routine",
                                accent = FocusPalette.Marigold,
                                modifier = Modifier.weight(1f),
                                onClick = goRoutine
                            )
                            NeoBottomNavDestination(
                                icon = Icons.Default.AutoAwesome,
                                label = "AI Tutor",
                                selected = selectedPage == "AI Tutor",
                                accent = FocusPalette.Marigold,
                                modifier = Modifier.weight(1f),
                                onClick = goAiTutor
                            )
                            NeoBottomNavDestination(
                                icon = Icons.Default.Build,
                                label = "Tools",
                                selected = selectedPage == "Tools",
                                accent = FocusPalette.Marigold,
                                modifier = Modifier.weight(1f),
                                onClick = goTools
                            )
                        }
                    }
                }
                SnackbarHost(
                    hostState = completionSnackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 64.dp)
                ) { data ->
                    Snackbar(snackbarData = data)
                }
                }
            }
        }

        if (showAppPicker) {
            FocusAppPickerDialog(
                slotIndex = selectedSlot,
                slots = slots,
                installedApps = installedApps,
                restrictedInstalledCount = restrictedInstalledCount,
                onSelectApp = { pkg ->
                    slots[selectedSlot].clear()
                    slots[selectedSlot].add(pkg)
                    persistSlot(prefs, selectedSlot, slots[selectedSlot])
                    AccessibilityHelper.invalidateAllowlistCache()
                    showAppPicker = false
                },
                onRemoveCurrent = {
                    slots[selectedSlot].clear()
                    persistSlot(prefs, selectedSlot, emptyList())
                    AccessibilityHelper.invalidateAllowlistCache()
                    showAppPicker = false
                },
                onDismiss = { showAppPicker = false }
            )
        }
    }
}

@Composable
private fun BottomNavDestination(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accent: Color,
    activeBrush: Brush,
    activeContentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // Labeled destination: icon above the visible name (like a standard bottom nav). The
    // Text is the accessible name; the icon is decorative (contentDescription = null).
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(99.dp))
            .then(
                if (selected) {
                    Modifier
                        .background(activeBrush)
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(99.dp))
                } else {
                    Modifier.background(Color.Transparent)
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) activeContentColor else Color(0xFFD6CEC6),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) activeContentColor else Color(0xFFD6CEC6),
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * Neo-UI variant of the labeled bottom-nav destination: solid marigold active pill with ink
 * content, theme-adaptive muted inactive state (the classic dock hardcodes its inactive color
 * for the jet-black capsule, which would vanish on the light Neo card).
 */
@Composable
private fun NeoBottomNavDestination(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(99.dp))
            .then(
                if (selected) {
                    Modifier.background(accent)
                } else {
                    Modifier.background(Color.Transparent)
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) FocusPalette.Ink else FocusPalette.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) FocusPalette.Ink else FocusPalette.TextSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@android.annotation.SuppressLint("MissingPermission")
fun scheduleDailyNotification(
    context: Context,
    hour: Int,
    minute: Int
) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context.applicationContext, TimerNotificationReceiver::class.java)
    val pendingIntent = PendingIntent.getBroadcast(
        context.applicationContext,
        TimerNotificationReceiver.REMINDER_NOTIFICATION_ID,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        set(Calendar.MINUTE, minute.coerceIn(0, 59))
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= System.currentTimeMillis()) {
            add(Calendar.DAY_OF_YEAR, 1)
        }
    }

    try {
        if (RoutineTaskAlarmReceiver.canScheduleExactAlarms(context)) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                pendingIntent
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                pendingIntent
            )
        }
    } catch (_: Exception) {
    }
}

fun cancelDailyNotification(context: Context) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context.applicationContext, TimerNotificationReceiver::class.java)
    val pendingIntent = PendingIntent.getBroadcast(
        context.applicationContext,
        TimerNotificationReceiver.REMINDER_NOTIFICATION_ID,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    alarmManager.cancel(pendingIntent)
}

@Composable
private fun SplashWelcomeBranding() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(204.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            FocusPalette.Coral.copy(alpha = 0.24f),
                            FocusPalette.CoralSoft.copy(alpha = 0.28f),
                            Color.Transparent
                        )
                    ),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.smart_focus_logo),
                contentDescription = "Smart Focus AI Logo",
                modifier = Modifier
                    .size(144.dp)
                    .clip(RoundedCornerShape(34.dp))
                    .border(
                        width = 2.dp,
                        color = FocusPalette.Border,
                        shape = RoundedCornerShape(34.dp)
                    ),
                contentScale = ContentScale.Fit
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "SMART FOCUS AI",
            color = FocusPalette.Ink,
            fontSize = 25.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.6.sp
        )
        Spacer(Modifier.height(10.dp))
        StatusBadgePill(
            label = "Deep Work · Focus Timer · AI Tutor",
            dotColor = FocusPalette.Coral,
            borderColor = FocusPalette.Border,
            backgroundColor = FocusPalette.CardSoft,
            textColor = FocusPalette.TextSecondary
        )
    }
}
