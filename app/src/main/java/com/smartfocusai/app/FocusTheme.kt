package com.smartfocusai.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object FocusPalette {
    // Deep Obsidian-Midnight OLED dark hierarchy (crisp matte contrast, zero muddy grey)
    val Bg = Color(0xFF050811)
    val BgElevated = Color(0xFF0A0F1D)
    val Surface = Color(0xFF0F1524)
    val Card = Color(0xFF151D30)
    val CardSoft = Color(0xFF1C263D)
    val Border = Color(0xFF212D46)
    val BorderStrong = Color(0xFF314266)

    // Core luminous accents
    val CyanGlow = Color(0xFF00E5FF)
    val Cyan = Color(0xFF38BDF8)
    val CyanDeep = Color(0xFF0284C7)
    val Periwinkle = Color(0xFFAEC7FF)
    val Emerald = Color(0xFF10B981)
    val Lime = Color(0xFFBDF73B)
    val LimeDeep = Color(0xFF98DB1F)
    val Lavender = Color(0xFFA78BFA)
    val Violet = Color(0xFF8B5CF6)
    val PurpleGlow = Color(0xFFA855F7)
    val Indigo = Color(0xFF6366F1)
    val Blue = Color(0xFF3B82F6)
    val Pink = Color(0xFFEC4899)
    val Amber = Color(0xFFF59E0B)
    val Coral = Color(0xFFFF7A59)
    val Rose = Color(0xFFF87171)

    val TextPrimary = Color(0xFFF5F7FC)
    val TextSecondary = Color(0xFFC7D2E5)
    val TextMuted = Color(0xFF8A97B0)
    val OnAccent = Color(0xFF040C14)

    /** Subtle top-lit specular hairline border for elevated glass / hero surfaces. */
    fun glassBorder(
        accent: Color = Color.White,
        topAlpha: Float = 0.26f,
        bottomAlpha: Float = 0.06f
    ): Brush = Brush.verticalGradient(
        colors = listOf(
            accent.copy(alpha = topAlpha),
            Border.copy(alpha = 0.55f),
            accent.copy(alpha = bottomAlpha)
        )
    )

    /** Deep floating charcoal-obsidian bottom pill dock gradient. */
    val DockSurfaceBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF131929),
            Color(0xFF090D17)
        )
    )

    /** Luminous Study Timer primary Start CTA gradient (Cyan -> Electric Blue). */
    val StartButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF00E5FF),
            Color(0xFF22B8FA),
            Color(0xFF3B82F6)
        )
    )

    /** Luminous Study Timer Pause / Strict CTA gradient (Indigo-Violet -> Purple). */
    val PauseButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF7C3AED),
            Color(0xFF9353FF),
            Color(0xFFA855F7)
        )
    )

    /** Emerald-Teal extend / secondary focus pill gradient. */
    val ExtendButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF0EA5E9),
            Color(0xFF10B981)
        )
    )

    /** Electric Lime habit/routine primary pill button gradient. */
    val LimeCtaBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFFC9FA4C),
            Color(0xFFA9E92B)
        )
    )

    val HeroGradientIdle = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF071529),
            Color(0xFF091121),
            Surface
        )
    )

    val HeroGradientRunning = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF051D2B),
            Color(0xFF081427),
            Surface
        )
    )

    val HeroGradientStrict = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF1B0F38),
            Color(0xFF0E1228),
            Surface
        )
    )

    val ColorScheme = darkColorScheme(
        primary = Cyan,
        onPrimary = OnAccent,
        secondary = Violet,
        onSecondary = Color.White,
        tertiary = Emerald,
        onTertiary = OnAccent,
        background = Bg,
        onBackground = TextPrimary,
        surface = Surface,
        onSurface = TextPrimary,
        surfaceVariant = Card,
        onSurfaceVariant = TextMuted,
        outline = Border,
        error = Rose
    )
}

@Composable
internal fun StatusBadgePill(
    label: String,
    dotColor: Color,
    borderColor: Color = dotColor.copy(alpha = 0.42f),
    backgroundColor: Color = dotColor.copy(alpha = 0.12f),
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
                    .background(dotColor.copy(alpha = 0.25f), CircleShape),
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
    val endDate = Date(nowWallMs + remainingSeconds.coerceAtLeast(0) * 1000L)
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(endDate)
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
