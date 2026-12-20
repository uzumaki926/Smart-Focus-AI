package com.smartfocusai.app

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** User-selectable theme mode: Botanical Studio daylight, Botanical Night OLED dark, or System Auto. */
internal enum class AppThemeMode(val id: String, val label: String) {
    LIGHT("light", "Day"),
    DARK("dark", "Night"),
    SYSTEM("system", "Auto");

    fun next(): AppThemeMode = when (this) {
        LIGHT -> DARK
        DARK -> SYSTEM
        SYSTEM -> LIGHT
    }

    companion object {
        private const val PREFS = "smart_focus_theme_prefs"
        private const val KEY_MODE = "app_theme_mode"

        fun fromId(raw: String?): AppThemeMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: LIGHT

        fun load(context: Context): AppThemeMode {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return fromId(prefs.getString(KEY_MODE, LIGHT.id))
        }

        fun save(context: Context, mode: AppThemeMode) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MODE, mode.id)
                .apply()
        }
    }
}

internal object FocusPalette {
    /** Reactive Compose theme state — flips the entire app cleanly between Botanical Studio & Botanical Night. */
    var themeMode by mutableStateOf(AppThemeMode.LIGHT)
    var isDarkMode by mutableStateOf(false)

    // Reactive daylight / night botanical surface hierarchy
    // Night values retuned to the Forest/EmeraldMint/Gold/Lavender palette spec (Dec 2026 UI pass).
    val Bg: Color get() = if (isDarkMode) Color(0xFF0B1410) else Color(0xFFF2F5F1)
    val BgElevated: Color get() = if (isDarkMode) Color(0xFF0F1B15) else Color(0xFFFFFFFF)
    val Surface: Color get() = if (isDarkMode) Color(0xFF182A21) else Color(0xFFE7EFE8)
    val Card: Color get() = if (isDarkMode) Color(0xFF13221B) else Color(0xFFFFFFFF)
    val CardSoft: Color get() = if (isDarkMode) Color(0xFF1E352A) else Color(0xFFDFEAE0)
    val Border: Color get() = if (isDarkMode) Color(0xFF274638) else Color(0xFFD1DFD3)
    val BorderStrong: Color get() = if (isDarkMode) Color(0xFF2E5245) else Color(0xFFB1C4B4)

    // Forest-obsidian ink & warm gold highlight helpers
    val Ink: Color get() = Color(0xFF070D0A)
    val InkPill: Color get() = Color(0xFF0F1B15)
    val TooltipBg: Color get() = if (isDarkMode) Color(0xFF2B2A1E) else Color(0xFFFEF6DF)

    // Signature Warm Gold secondary pop (active dock capsule, Today bar, glow accents)
    val Marigold: Color get() = if (isDarkMode) Color(0xFFF7C143) else Color(0xFFF2B73F)
    val MarigoldDeep: Color get() = if (isDarkMode) Color(0xFFE5AA22) else Color(0xFFC98712)
    val MarigoldWash: Color get() = if (isDarkMode) Color(0xFF2B2516) else Color(0xFFFEF3D6)

    // Signature Deep Forest EmeraldMint primary brand family
    val Coral: Color get() = if (isDarkMode) Color(0xFF299D78) else Color(0xFF1B6B5C)
    val CoralDeep: Color get() = if (isDarkMode) Color(0xFF1E7A5D) else Color(0xFF124E43)
    val CoralMid: Color get() = if (isDarkMode) Color(0xFF35B88E) else Color(0xFF39A28A)
    val CoralSoft: Color get() = Color(0xFF5FD3A8)
    val CoralWash: Color get() = if (isDarkMode) Color(0xFF17382B) else Color(0xFFE1F2EC)
    val CoralMutedText: Color get() = Color(0xFFD4EEE7)

    // Distinct, accessible secondary accents tuned for WCAG AA/AAA readability in both light & night modes
    val CyanGlow: Color get() = Coral
    val Cyan: Color get() = if (isDarkMode) Color(0xFF47C7B7) else Color(0xFF0F766E)
    val CyanDeep: Color get() = if (isDarkMode) Color(0xFF299D78) else Color(0xFF115E59)
    val Periwinkle: Color get() = if (isDarkMode) Color(0xFF818CF8) else Color(0xFF4F5FD8)
    val Emerald: Color get() = if (isDarkMode) Color(0xFF5FD3A8) else Color(0xFF1B6B5C)
    val MintGlow: Color get() = Color(0xFF35B88E)
    val Terracotta: Color get() = if (isDarkMode) Color(0xFFEA8B64) else Color(0xFFD96F43)
    val Olive: Color get() = if (isDarkMode) Color(0xFF7EC864) else Color(0xFF4E8538)
    val Lime: Color get() = Coral
    val LimeDeep: Color get() = CoralDeep
    val Lavender: Color get() = if (isDarkMode) Color(0xFFB8A9E8) else Color(0xFF5E3DC9)
    val Violet: Color get() = if (isDarkMode) Color(0xFF9B89D9) else Color(0xFF6B4CE6)
    val VioletLight: Color get() = Color(0xFFB8A9E8)
    val PurpleGlow: Color get() = Violet
    val Indigo: Color get() = if (isDarkMode) Color(0xFF7C8CEB) else Color(0xFF3F51C9)
    val Blue: Color get() = if (isDarkMode) Color(0xFF60A5FA) else Color(0xFF2563C8)
    val Pink: Color get() = if (isDarkMode) Color(0xFFF472A8) else Color(0xFFBE2B68)
    val Amber: Color get() = if (isDarkMode) Color(0xFFF5B841) else Color(0xFFB9770E)
    val Rose: Color get() = if (isDarkMode) Color(0xFFEF6C7A) else Color(0xFFC93B4B)

    // Typography inks
    val TextPrimary: Color get() = if (isDarkMode) Color(0xFFECF4F0) else Color(0xFF0E1D1A)
    val TextSecondary: Color get() = if (isDarkMode) Color(0xFFB4C8C1) else Color(0xFF3C504B)
    val TextMuted: Color get() = if (isDarkMode) Color(0xFF7E9890) else Color(0xFF647872)
    val OnAccent: Color get() = Color(0xFFFFFFFF)

    /** Subtle sage hairline border gradient for cards & hero panels. */
    fun glassBorder(
        accent: Color = Border,
        topAlpha: Float = 0.42f,
        bottomAlpha: Float = 0.16f
    ): Brush = Brush.verticalGradient(
        colors = listOf(
            if (accent == Color.White) Border else accent.copy(alpha = topAlpha),
            Border.copy(alpha = 0.85f),
            if (accent == Color.White) Border.copy(alpha = 0.65f) else accent.copy(alpha = bottomAlpha)
        )
    )

    /** Deep forest-obsidian floating capsule bottom navigation dock. */
    val DockSurfaceBrush: Brush
        get() = Brush.verticalGradient(
            colors = if (isDarkMode) {
                listOf(Color(0xFF182A21), Color(0xFF0B1410))
            } else {
                listOf(Color(0xFF142A26), Color(0xFF0E1E1B))
            }
        )

    /** Signature Deep Forest EmeraldMint diagonal hero gradient. */
    val BotanicalHeroBrush: Brush
        get() = Brush.linearGradient(
            colors = if (isDarkMode) {
                listOf(Color(0xFF217D60), Color(0xFF164938), Color(0xFF112E24))
            } else {
                listOf(Color(0xFF114239), Color(0xFF1B6B5C), Color(0xFF288471))
            }
        )

    /** Signature Warm Gold floating dock / highlight pill gradient. */
    val MarigoldPillBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFFF7C143),
            Color(0xFFE5AA22)
        )
    )

    /** Primary Deep Forest EmeraldMint pill CTA gradient. */
    val StartButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF1A5944),
            Color(0xFF227257)
        )
    )

    /** Solid Forest-Obsidian secondary/pause CTA gradient. */
    val PauseButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF0B1410),
            Color(0xFF182A21)
        )
    )

    /** Studio Lavender accent pill CTA gradient. */
    val ExtendButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF7D6BC2),
            Color(0xFF9B89D9)
        )
    )

    /** Routine primary Forest EmeraldMint CTA pill gradient. */
    val LimeCtaBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF1A5944),
            Color(0xFF227257)
        )
    )

    val HeroGradientIdle: Brush
        get() = Brush.verticalGradient(
            colors = if (isDarkMode) {
                listOf(Color(0xFF173A2D), Color(0xFF11241C), Surface)
            } else {
                listOf(Color(0xFFFFFFFF), Color(0xFFF0F5F1), Surface)
            }
        )

    val HeroGradientRunning: Brush
        get() = Brush.verticalGradient(
            colors = if (isDarkMode) {
                listOf(Color(0xFF164938), Color(0xFF112E24), Surface)
            } else {
                listOf(Color(0xFFE6F4EE), Color(0xFFDCF0E8), Surface)
            }
        )

    val HeroGradientStrict: Brush
        get() = Brush.verticalGradient(
            colors = if (isDarkMode) {
                listOf(Color(0xFF1F1B33), Color(0xFF171E29), Surface)
            } else {
                listOf(Color(0xFFEEEBFC), Color(0xFFE5E9F2), Surface)
            }
        )

    val ColorScheme
        get() = if (isDarkMode) {
            darkColorScheme(
                primary = Coral,
                onPrimary = Color.White,
                secondary = Marigold,
                onSecondary = Ink,
                tertiary = Violet,
                onTertiary = Color.White,
                background = Bg,
                onBackground = TextPrimary,
                surface = Card,
                onSurface = TextPrimary,
                surfaceVariant = CardSoft,
                onSurfaceVariant = TextMuted,
                outline = Border,
                error = Rose,
                onError = Color.White
            )
        } else {
            lightColorScheme(
                primary = Coral,
                onPrimary = Color.White,
                secondary = Marigold,
                onSecondary = Ink,
                tertiary = Violet,
                onTertiary = Color.White,
                background = Bg,
                onBackground = TextPrimary,
                surface = Card,
                onSurface = TextPrimary,
                surfaceVariant = CardSoft,
                onSurfaceVariant = TextMuted,
                outline = Border,
                error = Rose,
                onError = Color.White
            )
        }
}

@Composable
internal fun EditorialCoralGridEmblem(
    size: Dp,
    tint: Color = FocusPalette.Coral
) {
    // Original Botanical Studio compass-spark emblem (distinct rounded diamond + marigold center dot)
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val petal = Path().apply {
            moveTo(cx, 0f)
            quadraticTo(cx + w * 0.14f, cy - h * 0.14f, w, cy)
            quadraticTo(cx + w * 0.14f, cy + h * 0.14f, cx, h)
            quadraticTo(cx - w * 0.14f, cy + h * 0.14f, 0f, cy)
            quadraticTo(cx - w * 0.14f, cy - h * 0.14f, cx, 0f)
            close()
        }
        drawPath(path = petal, color = tint)
        drawCircle(
            color = FocusPalette.Marigold,
            radius = (w * 0.16f).coerceAtLeast(1.2f),
            center = Offset(cx, cy)
        )
    }
}

@Composable
internal fun EditorialDiagonalArrowUpRight(
    size: Dp,
    color: Color = FocusPalette.TextPrimary
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.22f
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val bl = Offset(pad, h - pad)
        val tr = Offset(w - pad, pad)
        drawLine(color = color, start = bl, end = tr, strokeWidth = stroke.width, cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(w * 0.42f, pad)
            lineTo(tr.x, tr.y)
            lineTo(tr.x, h * 0.58f)
        }
        drawPath(path = head, color = color, style = stroke)
    }
}

@Composable
internal fun EditorialCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    containerColor: Color = FocusPalette.CardSoft,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

internal fun formatEditorialMinutes(totalMinutes: Int): String {
    val safe = totalMinutes.coerceAtLeast(0)
    val hrs = safe / 60
    val mins = safe % 60
    return when {
        hrs == 0 -> "${mins}min"
        mins == 0 -> "${hrs}hr"
        else -> "${hrs}hr ${mins}min"
    }
}

internal fun buildEditorialMixedDuration(
    totalMinutes: Int,
    numSizeSp: Float,
    unitSizeSp: Float,
    numColor: Color = FocusPalette.TextPrimary,
    unitColor: Color = numColor
): AnnotatedString {
    val safe = totalMinutes.coerceAtLeast(0)
    val hrs = safe / 60
    val mins = safe % 60
    return buildAnnotatedString {
        if (hrs > 0) {
            append(
                AnnotatedString(
                    text = "$hrs",
                    spanStyle = SpanStyle(color = numColor, fontSize = numSizeSp.sp, fontWeight = FontWeight.ExtraBold)
                )
            )
            append(
                AnnotatedString(
                    text = "hr",
                    spanStyle = SpanStyle(color = unitColor, fontSize = unitSizeSp.sp, fontWeight = FontWeight.Bold)
                )
            )
            if (mins > 0) append(" ")
        }
        if (mins > 0 || hrs == 0) {
            append(
                AnnotatedString(
                    text = "$mins",
                    spanStyle = SpanStyle(color = numColor, fontSize = numSizeSp.sp, fontWeight = FontWeight.ExtraBold)
                )
            )
            append(
                AnnotatedString(
                    text = "min",
                    spanStyle = SpanStyle(color = unitColor, fontSize = unitSizeSp.sp, fontWeight = FontWeight.Bold)
                )
            )
        }
    }
}

@Composable
internal fun StatusBadgePill(
    label: String,
    dotColor: Color,
    borderColor: Color = dotColor.copy(alpha = 0.35f),
    backgroundColor: Color = FocusPalette.CardSoft,
    textColor: Color = FocusPalette.TextPrimary,
    modifier: Modifier = Modifier
) {
    Surface(
        color = backgroundColor,
        shape = RoundedCornerShape(99.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .background(dotColor.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(5.5.dp)
                        .background(dotColor, CircleShape)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun formatCountdownClock(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }
}

internal fun formatEndClockTime(remainingSeconds: Int, nowWallMs: Long = System.currentTimeMillis()): String {
    val endMs = nowWallMs + remainingSeconds.coerceAtLeast(0) * 1000L
    val endCal = Calendar.getInstance().apply { timeInMillis = endMs }
    val nowCal = Calendar.getInstance().apply { timeInMillis = nowWallMs }
    // A session crossing midnight would otherwise show next-day's clock time with no way to
    // tell it isn't today — append the date only in that case.
    val crossesMidnight = endCal.get(Calendar.YEAR) != nowCal.get(Calendar.YEAR) ||
        endCal.get(Calendar.DAY_OF_YEAR) != nowCal.get(Calendar.DAY_OF_YEAR)
    val pattern = if (crossesMidnight) "h:mm a, d MMM" else "h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(endMs))
}

internal fun formatRelativeTimestamp(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (timestampMs <= 0L) return "Recently"
    val diff = (nowMs - timestampMs).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    return when {
        minutes < 1L -> "Just now"
        minutes < 60L -> "${minutes}m ago"
        hours < 24L -> "${hours}h ago"
        days < 7L -> "${days}d ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMs))
    }
}

/** Pure, JVM-testable 7-day weekly study report computed from FocusSessionRecord logs. */
internal data class WeeklyStudyDayBar(
    val dayLabel: String,
    val minutes: Int,
    val isToday: Boolean
)

internal data class WeeklyStudyReportSummary(
    val days: List<WeeklyStudyDayBar>,
    val totalMinutes: Int,
    val completedSessions: Int,
    val totalBlockedAttempts: Int,
    val activeDaysCount: Int,
    val bestDayLabel: String,
    val bestDayMinutes: Int
)

internal fun computeWeeklyStudyReport(
    logs: List<FocusSessionRecord>,
    nowMs: Long = System.currentTimeMillis()
): WeeklyStudyReportSummary {
    val dayFmt = SimpleDateFormat("EEE", Locale.US)
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val buckets = LinkedHashMap<String, Int>()
    val labels = LinkedHashMap<String, String>()
    val keys = mutableListOf<String>()
    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
    cal.add(Calendar.DAY_OF_YEAR, -6)
    for (i in 0 until 7) {
        val d = cal.time
        val k = keyFmt.format(d)
        keys.add(k)
        buckets[k] = 0
        labels[k] = dayFmt.format(d).take(3)
        cal.add(Calendar.DAY_OF_YEAR, 1)
    }

    val startCal = Calendar.getInstance().apply {
        timeInMillis = nowMs
        add(Calendar.DAY_OF_YEAR, -6)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val cutoff = startCal.timeInMillis
    var sessions = 0
    var blocked = 0
    logs.forEach { rec ->
        if (rec.timestamp >= cutoff && rec.timestamp <= nowMs + 60_000L) {
            val k = keyFmt.format(Date(rec.timestamp))
            if (buckets.containsKey(k)) {
                buckets[k] = (buckets[k] ?: 0) + rec.minutes.coerceAtLeast(0)
                if (rec.status.equals("Completed", ignoreCase = true) || rec.minutes > 0) sessions++
                blocked += rec.blockedAttempts.coerceAtLeast(0)
            }
        }
    }

    val bars = keys.mapIndexed { idx, k ->
        WeeklyStudyDayBar(
            dayLabel = labels[k].orEmpty(),
            minutes = buckets[k] ?: 0,
            isToday = idx == keys.lastIndex
        )
    }
    val total = bars.sumOf { it.minutes }
    val activeDays = bars.count { it.minutes > 0 }
    val best = bars.maxByOrNull { it.minutes }
    return WeeklyStudyReportSummary(
        days = bars,
        totalMinutes = total,
        completedSessions = sessions,
        totalBlockedAttempts = blocked,
        activeDaysCount = activeDays,
        bestDayLabel = best?.takeIf { it.minutes > 0 }?.dayLabel ?: "—",
        bestDayMinutes = best?.minutes ?: 0
    )
}

/** Clean 1-tap theme switcher pill cycling Botanical Studio (Day) -> Botanical Night (Night) -> Auto. */
@Composable
internal fun BotanicalThemeTogglePill(
    compact: Boolean = true,
    onChanged: ((AppThemeMode) -> Unit)? = null
) {
    val context = LocalContext.current
    val mode = FocusPalette.themeMode
    val symbol = when (mode) {
        AppThemeMode.LIGHT -> "☀"
        AppThemeMode.DARK -> "☾"
        AppThemeMode.SYSTEM -> "◐"
    }
    Surface(
        color = FocusPalette.CardSoft,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier
            .semantics {
                role = Role.Button
                contentDescription = "Theme: ${mode.label}. Tap to switch Day, Night, or Auto."
            }
            .clickable {
                val next = mode.next()
                FocusPalette.themeMode = next
                AppThemeMode.save(context, next)
                onChanged?.invoke(next)
            }
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 9.dp else 12.dp,
                vertical = if (compact) 6.dp else 7.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(text = symbol, color = FocusPalette.Coral, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            if (!compact) {
                Text(
                    text = "Theme: ${mode.label}",
                    color = FocusPalette.TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/** 7-Day Botanical Weekly Study Report card rendered inside Focus History & Insights. */
@Composable
internal fun WeeklyStudyReportCard(
    logs: List<FocusSessionRecord>,
    currentStreakDays: Int
) {
    val dayEpoch = rememberLocalDayEpoch()
    val report = remember(logs, dayEpoch) { computeWeeklyStudyReport(logs) }
    val maxMin = (report.days.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(30)
    val totalStr = if (report.totalMinutes >= 60) {
        "${report.totalMinutes / 60}h ${report.totalMinutes % 60}m"
    } else {
        "${report.totalMinutes}m"
    }
    Surface(
        color = FocusPalette.Card,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "WEEKLY STUDY REPORT (7 DAYS)",
                        color = FocusPalette.Coral,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "$totalStr focused · ${report.activeDaysCount}/7 days active",
                        color = FocusPalette.TextPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Surface(
                    color = FocusPalette.MarigoldWash,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${currentStreakDays}d streak",
                        color = FocusPalette.MarigoldDeep,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                report.days.forEach { bar ->
                    val frac = (bar.minutes.toFloat() / maxMin.toFloat()).coerceIn(0.08f, 1f)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (bar.minutes > 0) {
                            Text(
                                text = "${bar.minutes}m",
                                color = if (bar.isToday) FocusPalette.Coral else FocusPalette.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height((48f * frac).dp)
                                .clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                                .background(
                                    when {
                                        bar.isToday && bar.minutes > 0 -> FocusPalette.Marigold
                                        bar.minutes > 0 -> FocusPalette.Coral
                                        else -> FocusPalette.CardSoft
                                    }
                                )
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = bar.dayLabel,
                            color = if (bar.isToday) FocusPalette.TextPrimary else FocusPalette.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = if (bar.isToday) FontWeight.ExtraBold else FontWeight.Medium
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WeeklyStatChip(label = "Best Day", value = if (report.bestDayMinutes > 0) "${report.bestDayLabel} (${report.bestDayMinutes}m)" else "—", modifier = Modifier.weight(1f))
                WeeklyStatChip(label = "Sessions", value = "${report.completedSessions}", modifier = Modifier.weight(1f))
                WeeklyStatChip(label = "Blocked", value = "${report.totalBlockedAttempts}", modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WeeklyStatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, color = FocusPalette.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(text = label, color = FocusPalette.TextMuted, fontSize = 10.sp, maxLines = 1)
        }
    }
}

/**
 * Local calendar-day token (epoch day) that flips at device-local midnight. Key remember()
 * blocks on it so date labels and "today" markers never keep serving yesterday's date when a
 * screen stays composed across midnight; a once-a-day wakeup forces the recomposition that a
 * screen without its own ticker would otherwise never get.
 */
@Composable
internal fun rememberLocalDayEpoch(): Long {
    var epoch by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            val nextMidnight = LocalDate.now().plusDays(1)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            delay((nextMidnight - now).coerceAtLeast(1_000L) + 250L)
            epoch = LocalDate.now().toEpochDay()
        }
    }
    return epoch
}
