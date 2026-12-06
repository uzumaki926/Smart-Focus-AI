package com.smartfocusai.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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

internal object FocusPalette {
    // Unified Warm Editorial Paper hierarchy (matching Focus Timer aesthetic app-wide)
    val Bg = Color(0xFFF4F0EC)            // Warm alabaster cream canvas
    val BgElevated = Color(0xFFFAF7F4)    // Crisp elevated paper white
    val Surface = Color(0xFFECE5DE)       // Soft warm beige surface / info card
    val Card = Color(0xFFFAF7F4)          // Primary crisp paper card
    val CardSoft = Color(0xFFE7DDD3)      // Warm sand/beige chips, icon wells, circular buttons
    val Border = Color(0xFFDBD0C4)        // Subtle warm editorial hairline border
    val BorderStrong = Color(0xFFC5B8AA)  // Stronger divider / focused outline

    // Editorial ink & tooltip helpers
    val Ink = Color(0xFF141414)           // Solid matte jet-black (cores, bars, pills, dock)
    val InkPill = Color(0xFF2E2C2A)       // Inner dark pill on matte jet-black
    val TooltipBg = Color(0xFFF3ECE5)     // Floating chart tooltip cream pill

    // Signature Terracotta-Coral primary family
    val Coral = Color(0xFFEA643B)         // Primary terracotta-coral hero & CTA
    val CoralDeep = Color(0xFFD14F28)     // Pressed / strong terracotta
    val CoralMid = Color(0xFFF09172)      // Mid-coral sweep stop
    val CoralSoft = Color(0xFFF5C4B2)     // Soft peach sweep stop
    val CoralWash = Color(0xFFF5E5DF)     // Soft coral ring/chip wash
    val CoralMutedText = Color(0xFF5A2312)// High-contrast warm dark caption on coral

    // High-contrast secondary accents tuned for WCAG AA/AAA readability on warm paper
    val CyanGlow = Color(0xFFEA643B)      // Harmonized primary accent -> terracotta coral
    val Cyan = Color(0xFF0E7490)          // Rich editorial teal-blue
    val CyanDeep = Color(0xFF155E75)      // Deep slate-teal
    val Periwinkle = Color(0xFF5B5CE6)    // Clean editorial periwinkle-indigo
    val Emerald = Color(0xFF15803D)       // Crisp forest green
    val Lime = Color(0xFFEA643B)          // Routine primary accent -> terracotta coral
    val LimeDeep = Color(0xFFD14F28)      // Routine secondary coral
    val Lavender = Color(0xFF6D28D9)      // Deep readable violet on cream/white
    val Violet = Color(0xFF7B3FF2)        // Signature mini-chart & AI violet
    val VioletLight = Color(0xFFA983FA)   // Diagonal-stripe lavender highlight
    val PurpleGlow = Color(0xFF7B3FF2)    // AI Tutor violet highlight
    val Indigo = Color(0xFF4F46E5)        // Editorial indigo
    val Blue = Color(0xFF1D4ED8)          // Rich readable cobalt blue
    val Pink = Color(0xFFBE185D)          // Rich berry pink
    val Amber = Color(0xFFB45309)         // Warm burnt amber
    val Rose = Color(0xFFDC2626)          // Crisp crimson rose

    // Typography inks
    val TextPrimary = Color(0xFF161412)   // Rich charcoal-black ink
    val TextSecondary = Color(0xFF4F4842) // Warm dark espresso body text
    val TextMuted = Color(0xFF7B726A)     // Warm editorial taupe caption
    val OnAccent = Color(0xFF141414)      // Bold ink on terracotta-coral buttons

    /** Subtle warm editorial border gradient for cards & hero panels. */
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

    /** Matte jet-black floating capsule bottom navigation dock. */
    val DockSurfaceBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF1A1817),
            Color(0xFF141414)
        )
    )

    /** Primary Terracotta-Coral pill CTA gradient. */
    val StartButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFFEA643B),
            Color(0xFFF0734B)
        )
    )

    /** Solid Matte Jet-Black secondary/pause CTA gradient. */
    val PauseButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF141414),
            Color(0xFF2B2826)
        )
    )

    /** Editorial Violet accent pill CTA gradient. */
    val ExtendButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF7B3FF2),
            Color(0xFF9353FF)
        )
    )

    /** Routine primary Terracotta-Coral CTA pill gradient. */
    val LimeCtaBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFFEA643B),
            Color(0xFFF0734B)
        )
    )

    val HeroGradientIdle = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFFAF7F4),
            Color(0xFFF2EBE4),
            Surface
        )
    )

    val HeroGradientRunning = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFFCEEE9),
            Color(0xFFF6E7DF),
            Surface
        )
    )

    val HeroGradientStrict = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFF3EEFD),
            Color(0xFFECE5DE),
            Surface
        )
    )

    val ColorScheme = lightColorScheme(
        primary = Coral,
        onPrimary = Ink,
        secondary = Violet,
        onSecondary = Color.White,
        tertiary = Emerald,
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

@Composable
internal fun EditorialCoralGridEmblem(
    size: Dp,
    tint: Color = FocusPalette.Coral
) {
    Canvas(modifier = Modifier.size(size)) {
        val gap = this.size.width * 0.16f
        val cell = (this.size.width - gap) / 2f
        val corner = CornerRadius(cell * 0.32f, cell * 0.32f)
        for (r in 0..1) {
            for (c in 0..1) {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(c * (cell + gap), r * (cell + gap)),
                    size = Size(cell, cell),
                    cornerRadius = corner
                )
            }
        }
    }
}

@Composable
internal fun EditorialDiagonalArrowUpRight(
    size: Dp,
    color: Color = FocusPalette.Ink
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
    numColor: Color = FocusPalette.Ink,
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
