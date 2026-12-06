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

internal object FocusPalette {
    // Original "Botanical Studio" daylight hierarchy — airy mist-linen canvas, pure studio-white cards,
    // deep forest-obsidian ink, botanical emerald-teal primary hero, and warm marigold highlights.
    val Bg = Color(0xFFF2F5F1)            // Mist linen canvas
    val BgElevated = Color(0xFFFFFFFF)    // Pure studio white elevated card
    val Surface = Color(0xFFE7EFE8)       // Soft sage-linen nested surface / info tray
    val Card = Color(0xFFFFFFFF)          // Crisp pure studio-white card
    val CardSoft = Color(0xFFDFEAE0)      // Muted eucalyptus tint for icon wells & chips
    val Border = Color(0xFFD1DFD3)        // Subtle sage hairline border
    val BorderStrong = Color(0xFFB1C4B4)  // Stronger botanical outline / divider

    // Forest-obsidian ink & warm marigold highlight helpers
    val Ink = Color(0xFF0F211E)           // Deep forest-obsidian (dock, active pills, timer core, code)
    val InkPill = Color(0xFF1C3732)       // Deep canopy inner pill
    val TooltipBg = Color(0xFFFEF6DF)     // Warm ivory-marigold chart tooltip pill

    // Signature Warm Marigold secondary pop (active dock capsule, Today bar, glow accents)
    val Marigold = Color(0xFFF2B73F)      // Warm golden marigold
    val MarigoldDeep = Color(0xFFC98712)  // Rich amber-gold
    val MarigoldWash = Color(0xFFFEF3D6)  // Soft butter-marigold wash

    // Signature Deep Botanical Teal primary brand family (replaces prior coral across app)
    val Coral = Color(0xFF1B6B5C)         // Primary deep botanical teal hero & CTA
    val CoralDeep = Color(0xFF124E43)     // Pressed / deep canopy teal
    val CoralMid = Color(0xFF39A28A)      // Mid eucalyptus-jade sweep stop
    val CoralSoft = Color(0xFF9AD9C7)     // Soft mint-sage sweep stop
    val CoralWash = Color(0xFFE1F2EC)     // Whisper mint ring/chip wash
    val CoralMutedText = Color(0xFFD4EEE7)// Crisp high-contrast mint-ivory caption on botanical hero

    // Distinct, accessible secondary accents tuned for WCAG AA/AAA readability
    val CyanGlow = Color(0xFF1B6B5C)      // Harmonized primary accent -> botanical teal
    val Cyan = Color(0xFF0F766E)          // Rich studio teal
    val CyanDeep = Color(0xFF115E59)      // Deep slate-teal
    val Periwinkle = Color(0xFF4F5FD8)    // Clean studio cobalt-indigo
    val Emerald = Color(0xFF1B6B5C)       // Brand botanical emerald-teal
    val MintGlow = Color(0xFF47B89B)      // Luminous mint-sage highlight on dark cards
    val Terracotta = Color(0xFFD96F43)    // Warm terracotta accent for Routine energy
    val Olive = Color(0xFF4E8538)         // Calm olive-sage for completed habits & streaks
    val Lime = Color(0xFF1B6B5C)          // Routine primary accent -> botanical teal
    val LimeDeep = Color(0xFF124E43)      // Routine secondary canopy teal
    val Lavender = Color(0xFF5E3DC9)      // Deep readable plum-indigo
    val Violet = Color(0xFF6B4CE6)        // Crisp studio indigo-violet (AI PDF / Image / Deep lock)
    val VioletLight = Color(0xFFA792F7)   // Soft pastel lavender highlight
    val PurpleGlow = Color(0xFF6B4CE6)    // AI Tutor violet highlight
    val Indigo = Color(0xFF3F51C9)        // Editorial indigo
    val Blue = Color(0xFF2563C8)          // Rich readable cobalt blue (Web search / Study links)
    val Pink = Color(0xFFBE2B68)          // Rich berry rose
    val Amber = Color(0xFFB9770E)         // Warm golden-amber text on light surfaces
    val Rose = Color(0xFFC93B4B)          // Crisp crimson rose for alerts / blocks

    // Typography inks
    val TextPrimary = Color(0xFF0E1D1A)   // Deep forest-charcoal ink
    val TextSecondary = Color(0xFF3C504B) // Calm slate-pine body text
    val TextMuted = Color(0xFF647872)     // Soft sage-slate caption
    val OnAccent = Color(0xFFFFFFFF)      // Crisp white text on deep botanical teal buttons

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
    val DockSurfaceBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF142A26),
            Color(0xFF0E1E1B)
        )
    )

    /** Signature Deep Botanical Teal diagonal hero gradient. */
    val BotanicalHeroBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF114239),
            Color(0xFF1B6B5C),
            Color(0xFF288471)
        )
    )

    /** Signature Warm Marigold floating dock / highlight pill gradient. */
    val MarigoldPillBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFFF5C351),
            Color(0xFFECAC2A)
        )
    )

    /** Primary Deep Botanical Teal pill CTA gradient. */
    val StartButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF15584B),
            Color(0xFF25806E)
        )
    )

    /** Solid Forest-Obsidian secondary/pause CTA gradient. */
    val PauseButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF0F211E),
            Color(0xFF203B36)
        )
    )

    /** Studio Plum-Indigo accent pill CTA gradient. */
    val ExtendButtonBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF5D3FD3),
            Color(0xFF7B5EF0)
        )
    )

    /** Routine primary Botanical Teal CTA pill gradient. */
    val LimeCtaBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF15584B),
            Color(0xFF25806E)
        )
    )

    val HeroGradientIdle = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFFFFFFF),
            Color(0xFFF0F5F1),
            Surface
        )
    )

    val HeroGradientRunning = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFE6F4EE),
            Color(0xFFDCF0E8),
            Surface
        )
    )

    val HeroGradientStrict = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFEEEBFC),
            Color(0xFFE5E9F2),
            Surface
        )
    )

    val ColorScheme = lightColorScheme(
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
