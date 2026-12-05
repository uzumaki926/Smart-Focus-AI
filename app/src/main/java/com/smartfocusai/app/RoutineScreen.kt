package com.smartfocusai.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

data class RoutineTask(
    val id: String = UUID.randomUUID().toString(),
    val section: String,
    val title: String,
    val done: Boolean = false,
    val timeLabel: String = "",
    val durationMinutes: Int = 25
)

private data class RoutineSectionMeta(
    val key: String,
    val label: String,
    val color: Color,
    val icon: ImageVector,
    val windowHint: String,
    val presetTimes: List<String>
)

private data class RoutineTemplateItem(
    val section: String,
    val title: String,
    val timeLabel: String,
    val durationMinutes: Int,
    val tag: String
)

private data class WeekDayChip(
    val dayShort: String,
    val dayNumber: String,
    val isToday: Boolean,
    val isPast: Boolean
)

private val ROUTINE_SECTIONS = listOf(
    RoutineSectionMeta(
        key = "Morning",
        label = "Morning",
        color = FocusPalette.Amber,
        icon = Icons.Rounded.WbSunny,
        windowHint = "5 AM – 12 PM",
        presetTimes = listOf("6:00 AM", "7:00 AM", "8:30 AM", "10:00 AM")
    ),
    RoutineSectionMeta(
        key = "Afternoon",
        label = "Afternoon",
        color = FocusPalette.Cyan,
        icon = Icons.Rounded.LightMode,
        windowHint = "12 PM – 5 PM",
        presetTimes = listOf("12:30 PM", "2:00 PM", "3:30 PM", "4:30 PM")
    ),
    RoutineSectionMeta(
        key = "Evening",
        label = "Evening",
        color = FocusPalette.Violet,
        icon = Icons.Rounded.NightsStay,
        windowHint = "5 PM – 9 PM",
        presetTimes = listOf("5:30 PM", "6:30 PM", "7:30 PM", "8:30 PM")
    ),
    RoutineSectionMeta(
        key = "Night",
        label = "Night",
        color = FocusPalette.Blue,
        icon = Icons.Rounded.Bedtime,
        windowHint = "9 PM – 12 AM",
        presetTimes = listOf("9:15 PM", "10:00 PM", "10:45 PM", "11:15 PM")
    )
)

private val ROUTINE_TEMPLATES = listOf(
    RoutineTemplateItem("Morning", "Morning Deep Study", "6:30 AM", 50, "Deep Work"),
    RoutineTemplateItem("Morning", "Formula & Vocab Sprint", "8:00 AM", 25, "Recall"),
    RoutineTemplateItem("Afternoon", "Problem Solving / PYQs", "2:00 PM", 45, "Practice"),
    RoutineTemplateItem("Afternoon", "Mock Test & Analysis", "3:30 PM", 60, "Exam"),
    RoutineTemplateItem("Evening", "Concept Notes Revision", "6:00 PM", 35, "Review"),
    RoutineTemplateItem("Evening", "Coding / DSA Block", "7:30 PM", 50, "Skill"),
    RoutineTemplateItem("Night", "Quick Flashcard Recap", "9:30 PM", 20, "Memory"),
    RoutineTemplateItem("Night", "Plan Tomorrow's Top 3", "10:15 PM", 15, "Reset")
)

private val DURATION_PRESETS = listOf(15, 25, 30, 45, 60, 90, 120)

private fun sectionMetaOf(section: String): RoutineSectionMeta =
    ROUTINE_SECTIONS.firstOrNull { it.key.equals(section, ignoreCase = true) }
        ?: ROUTINE_SECTIONS.first()

private fun format12HourLabel(hour24: Int, minute: Int): String {
    val h = hour24.coerceIn(0, 23)
    val m = minute.coerceIn(0, 59)
    val amPm = if (h < 12) "AM" else "PM"
    val displayHour = when {
        h == 0 -> 12
        h > 12 -> h - 12
        else -> h
    }
    return String.format(Locale.getDefault(), "%d:%02d %s", displayHour, m, amPm)
}

private fun formatMinutesCompact(totalMinutes: Int): String {
    val safe = totalMinutes.coerceAtLeast(0)
    val hrs = safe / 60
    val mins = safe % 60
    return when {
        hrs == 0 -> "${mins}m"
        mins == 0 -> "${hrs}h"
        else -> "${hrs}h ${mins}m"
    }
}

internal fun parseRoutineTimeSortKey(timeLabel: String): Int {
    val clean = timeLabel.trim().uppercase(Locale.US)
    if (clean.isEmpty()) return Int.MAX_VALUE
    val match = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(AM|PM)?$""").find(clean) ?: return Int.MAX_VALUE
    val rawHour = match.groupValues[1].toIntOrNull() ?: return Int.MAX_VALUE
    val minute = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
    val period = match.groupValues[3]
    val hour24 = when {
        period == "AM" -> if (rawHour == 12) 0 else rawHour.coerceIn(0, 11)
        period == "PM" -> if (rawHour == 12) 12 else (rawHour + 12).coerceIn(12, 23)
        else -> rawHour.coerceIn(0, 23)
    }
    return hour24 * 60 + minute
}

private fun buildCurrentWeekStrip(): List<WeekDayChip> {
    val todayCal = Calendar.getInstance()
    val todayDayOfYear = todayCal.get(Calendar.DAY_OF_YEAR)
    val todayYear = todayCal.get(Calendar.YEAR)

    val cal = Calendar.getInstance().apply {
        firstDayOfWeek = Calendar.MONDAY
        val dayOfWeek = get(Calendar.DAY_OF_WEEK)
        val offsetFromMonday = if (dayOfWeek == Calendar.SUNDAY) 6 else dayOfWeek - Calendar.MONDAY
        add(Calendar.DAY_OF_YEAR, -offsetFromMonday)
    }
    val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
    val out = ArrayList<WeekDayChip>(7)
    for (i in 0 until 7) {
        val yr = cal.get(Calendar.YEAR)
        val doy = cal.get(Calendar.DAY_OF_YEAR)
        val isToday = yr == todayYear && doy == todayDayOfYear
        val isPast = yr < todayYear || (yr == todayYear && doy < todayDayOfYear)
        out.add(
            WeekDayChip(
                dayShort = dayFmt.format(cal.time).take(3).uppercase(Locale.getDefault()),
                dayNumber = cal.get(Calendar.DAY_OF_MONTH).toString(),
                isToday = isToday,
                isPast = isPast
            )
        )
        cal.add(Calendar.DAY_OF_YEAR, 1)
    }
    return out
}

@Composable
internal fun DailyRoutinePage(
    tasks: List<RoutineTask>,
    taskText: String,
    taskTimeLabel: String,
    taskDurationMin: Int,
    selectedSection: String,
    accent: Color,
    scheduleHour: String,
    scheduleMinute: String,
    scheduleDuration: Int,
    scheduleEnabled: Boolean,
    scheduleError: String,
    savedScheduleHour: Int,
    savedScheduleMinute: Int,
    onTaskTextChange: (String) -> Unit,
    onTaskTimeLabelChange: (String) -> Unit,
    onTaskDurationChange: (Int) -> Unit,
    onSectionChange: (String) -> Unit,
    onAddTask: () -> Unit,
    onAddTemplateTask: (String, String, String, Int) -> Unit,
    onTaskToggle: (String, Boolean) -> Unit,
    onEditTask: (String, String, String, Int) -> Unit,
    onDeleteTask: (String) -> Unit,
    onResetAllDone: () -> Unit,
    onStartTaskFocus: (RoutineTask) -> Unit,
    onHourChange: (String) -> Unit,
    onMinuteChange: (String) -> Unit,
    onDurationChange: (Int) -> Unit,
    onSchedule: () -> Unit,
    onCancelSchedule: () -> Unit
) {
    // "All" shows a continuous full-day timeline; section keys focus on a single time block.
    var viewFilter by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogSection by remember { mutableStateOf(selectedSection) }
    var reminderExpanded by remember { mutableStateOf(scheduleError.isNotBlank()) }

    var editingTask by remember { mutableStateOf<RoutineTask?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editTime by remember { mutableStateOf("") }
    var editDur by remember { mutableIntStateOf(25) }

    val weekDays = remember { buildCurrentWeekStrip() }
    val todayHeader = remember {
        SimpleDateFormat("EEEE · MMM d", Locale.getDefault())
            .format(Date())
            .uppercase(Locale.getDefault())
    }

    // Derived directly from `tasks` (never stale-cached with remember(tasks)) so every add,
    // delete, edit, toggle, template tap, and reset renders on the very next frame.
    val totalCount = tasks.size
    val completedCount = tasks.count { it.done }
    val totalMinutes = tasks.sumOf { it.durationMinutes.coerceAtLeast(0) }
    val doneMinutes = tasks.filter { it.done }.sumOf { it.durationMinutes.coerceAtLeast(0) }
    val remainingMinutes = (totalMinutes - doneMinutes).coerceAtLeast(0)
    val rawProgress = if (totalCount > 0) completedCount.toFloat() / totalCount.toFloat() else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "routine_ring_progress"
    )

    val orderedAllTasks = ROUTINE_SECTIONS.flatMap { meta ->
        tasks.withIndex()
            .filter { it.value.section.equals(meta.key, ignoreCase = true) }
            .sortedWith(
                compareBy<IndexedValue<RoutineTask>> { parseRoutineTimeSortKey(it.value.timeLabel) }
                    .thenBy { it.index }
            )
            .map { it.value }
    } + tasks.filter { t ->
        ROUTINE_SECTIONS.none { it.key.equals(t.section, ignoreCase = true) }
    }

    val nextPendingTask = orderedAllTasks.firstOrNull { !it.done }
    val activeQuickAddSection = if (viewFilter == "All") selectedSection else viewFilter
    val activeQuickMeta = sectionMetaOf(activeQuickAddSection)

    val openAddModal: (String) -> Unit = { targetSec ->
        addDialogSection = targetSec
        onSectionChange(targetSec)
        showAddDialog = true
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Editorial Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = todayHeader,
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Daily Routine",
                    color = FocusPalette.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = when {
                        totalCount == 0 -> "Design your structured focus blocks"
                        completedCount == totalCount -> "All $totalCount blocks done · ${formatMinutesCompact(totalMinutes)} logged"
                        else -> "$completedCount of $totalCount done · ${formatMinutesCompact(remainingMinutes)} left today"
                    },
                    color = FocusPalette.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (completedCount > 0) {
                    Surface(
                        onClick = onResetAllDone,
                        shape = CircleShape,
                        color = FocusPalette.Card,
                        border = BorderStroke(1.dp, FocusPalette.Border)
                    ) {
                        Box(
                            modifier = Modifier.size(38.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reset completed tasks",
                                tint = FocusPalette.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(accent, FocusPalette.CyanDeep)
                            )
                        )
                        .clickable { openAddModal(activeQuickAddSection) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New routine block",
                            tint = FocusPalette.OnAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "New",
                            color = FocusPalette.OnAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // 2. 7-Day Current Week Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            weekDays.forEach { day ->
                val bg = when {
                    day.isToday -> Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.24f), FocusPalette.Card)
                    )
                    else -> Brush.verticalGradient(
                        listOf(FocusPalette.Surface, FocusPalette.Surface)
                    )
                }
                val borderColor = if (day.isToday) accent.copy(alpha = 0.85f) else FocusPalette.Border.copy(alpha = 0.65f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .border(if (day.isToday) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = day.dayShort.take(2),
                        color = if (day.isToday) accent else FocusPalette.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Medium,
                        letterSpacing = 0.4.sp
                    )
                    Text(
                        text = day.dayNumber,
                        color = when {
                            day.isToday -> FocusPalette.TextPrimary
                            day.isPast -> FocusPalette.TextMuted.copy(alpha = 0.72f)
                            else -> FocusPalette.TextSecondary
                        },
                        fontSize = 14.sp,
                        fontWeight = if (day.isToday) FontWeight.ExtraBold else FontWeight.SemiBold
                    )
                    Box(
                        modifier = Modifier
                            .size(if (day.isToday) 5.dp else 3.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    day.isToday && completedCount == totalCount && totalCount > 0 -> FocusPalette.Emerald
                                    day.isToday -> accent
                                    else -> Color.Transparent
                                }
                            )
                    )
                }
            }
        }

        // 3. Hero Progress Ring & Next-Up Spotlight Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = FocusPalette.Surface,
            border = BorderStroke(1.dp, FocusPalette.BorderStrong.copy(alpha = 0.75f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0A2233),
                                FocusPalette.Surface,
                                Color(0xFF14132B)
                            )
                        )
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Animated Circular Ring
                    Box(
                        modifier = Modifier.size(92.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val ringStart = if (completedCount == totalCount && totalCount > 0) FocusPalette.Emerald else accent
                        val ringMid = if (completedCount == totalCount && totalCount > 0) FocusPalette.Cyan else FocusPalette.Violet
                        Canvas(modifier = Modifier.size(92.dp)) {
                            val strokeW = 9.dp.toPx()
                            val inset = strokeW / 2f
                            val arcSize = Size(size.width - strokeW, size.height - strokeW)
                            val topLeft = Offset(inset, inset)
                            drawArc(
                                color = Color(0xFF1F2D49),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                            val sweep = (animatedProgress * 360f).coerceIn(0f, 360f)
                            if (sweep > 0.5f) {
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        colors = listOf(ringStart, ringMid, FocusPalette.Emerald, ringStart)
                                    ),
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${(animatedProgress * 100f).toInt()}%",
                                color = FocusPalette.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "$completedCount/$totalCount",
                                color = FocusPalette.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Stats & Section Distribution
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HeroMetricPill(
                                label = "Planned",
                                value = formatMinutesCompact(totalMinutes),
                                valueColor = FocusPalette.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            HeroMetricPill(
                                label = "Done",
                                value = formatMinutesCompact(doneMinutes),
                                valueColor = FocusPalette.Emerald,
                                modifier = Modifier.weight(1f)
                            )
                            HeroMetricPill(
                                label = "Left",
                                value = formatMinutesCompact(remainingMinutes),
                                valueColor = if (remainingMinutes == 0 && totalCount > 0) FocusPalette.Emerald else FocusPalette.Amber,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Day Balance Bar across Morning / Afternoon / Evening / Night
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Color(0xFF1E2B44)),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (totalMinutes > 0) {
                                    ROUTINE_SECTIONS.forEach { sec ->
                                        val mins = tasks
                                            .filter { it.section.equals(sec.key, ignoreCase = true) }
                                            .sumOf { it.durationMinutes.coerceAtLeast(1) }
                                        if (mins > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(mins.toFloat())
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(99.dp))
                                                    .background(sec.color)
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                ROUTINE_SECTIONS.forEach { sec ->
                                    val cnt = tasks.count { it.section.equals(sec.key, ignoreCase = true) }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(if (cnt > 0) sec.color else sec.color.copy(alpha = 0.28f))
                                        )
                                        Text(
                                            text = "${sec.label.take(3)} $cnt",
                                            color = if (cnt > 0) FocusPalette.TextSecondary else FocusPalette.TextMuted.copy(alpha = 0.6f),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Next-Up Spotlight Strip
                if (nextPendingTask != null) {
                    val nextMeta = sectionMetaOf(nextPendingTask.section)
                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.65f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(nextMeta.color.copy(alpha = 0.10f))
                            .border(1.dp, nextMeta.color.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(nextMeta.color.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = nextMeta.icon,
                                contentDescription = null,
                                tint = nextMeta.color,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "UP NEXT · ${nextMeta.label.uppercase(Locale.getDefault())}",
                                color = nextMeta.color,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = nextPendingTask.title,
                                color = FocusPalette.TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = buildString {
                                if (nextPendingTask.timeLabel.isNotBlank()) {
                                    append(nextPendingTask.timeLabel)
                                    append(" · ")
                                }
                                append("${nextPendingTask.durationMinutes} min")
                            }
                            Text(
                                text = sub,
                                color = FocusPalette.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        Surface(
                            onClick = { onStartTaskFocus(nextPendingTask) },
                            shape = RoundedCornerShape(11.dp),
                            color = nextMeta.color
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Start focus timer",
                                    tint = FocusPalette.OnAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Focus",
                                    color = FocusPalette.OnAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                } else if (totalCount > 0) {
                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.65f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(FocusPalette.Emerald.copy(alpha = 0.14f))
                            .border(1.dp, FocusPalette.Emerald.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = FocusPalette.Emerald,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Day complete! Every single routine block finished.",
                            color = FocusPalette.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 4. Time-of-Day Filter Pills (All + 4 color-coded sections)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionFilterPill(
                label = "All Day",
                countBadge = "$completedCount/$totalCount",
                icon = Icons.Rounded.ViewAgenda,
                tint = accent,
                selected = viewFilter == "All",
                onClick = { viewFilter = "All" }
            )
            ROUTINE_SECTIONS.forEach { sec ->
                val secList = tasks.filter { it.section.equals(sec.key, ignoreCase = true) }
                val secDone = secList.count { it.done }
                SectionFilterPill(
                    label = sec.label,
                    countBadge = if (secList.isEmpty()) "0" else "$secDone/${secList.size}",
                    icon = sec.icon,
                    tint = sec.color,
                    selected = viewFilter == sec.key,
                    onClick = {
                        viewFilter = sec.key
                        onSectionChange(sec.key)
                    }
                )
            }
        }

        // 5. Instant Inline Quick-Add Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = FocusPalette.Card,
            border = BorderStroke(
                width = 1.dp,
                color = if (taskText.isNotBlank()) activeQuickMeta.color.copy(alpha = 0.7f) else FocusPalette.Border
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(activeQuickMeta.color.copy(alpha = 0.16f))
                        .clickable { openAddModal(activeQuickAddSection) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = activeQuickMeta.icon,
                        contentDescription = activeQuickMeta.label,
                        tint = activeQuickMeta.color,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (taskText.isEmpty()) {
                        Text(
                            text = "Quick add to ${activeQuickMeta.label} (${taskDurationMin}m)…",
                            color = FocusPalette.TextMuted,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = taskText,
                        onValueChange = onTaskTextChange,
                        singleLine = true,
                        cursorBrush = SolidColor(activeQuickMeta.color),
                        textStyle = TextStyle(
                            color = FocusPalette.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val clean = taskText.trim()
                                if (clean.isNotEmpty()) {
                                    if (activeQuickAddSection == selectedSection) {
                                        onAddTask()
                                    } else {
                                        onAddTemplateTask(
                                            activeQuickAddSection,
                                            clean,
                                            taskTimeLabel.trim(),
                                            taskDurationMin
                                        )
                                        onTaskTextChange("")
                                        onTaskTimeLabelChange("")
                                    }
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                IconButton(
                    onClick = { openAddModal(activeQuickAddSection) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Set time, section & duration",
                        tint = FocusPalette.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }

                val canAdd = taskText.isNotBlank()
                Surface(
                    onClick = {
                        val clean = taskText.trim()
                        if (clean.isNotEmpty()) {
                            if (activeQuickAddSection == selectedSection) {
                                onAddTask()
                            } else {
                                onAddTemplateTask(
                                    activeQuickAddSection,
                                    clean,
                                    taskTimeLabel.trim(),
                                    taskDurationMin
                                )
                                onTaskTextChange("")
                                onTaskTimeLabelChange("")
                            }
                        } else {
                            openAddModal(activeQuickAddSection)
                        }
                    },
                    shape = RoundedCornerShape(11.dp),
                    color = if (canAdd) activeQuickMeta.color else FocusPalette.CardSoft
                ) {
                    Box(
                        modifier = Modifier.size(34.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add task",
                            tint = if (canAdd) FocusPalette.OnAccent else FocusPalette.TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        // 6. Vertical Visual Timeline
        if (viewFilter == "All") {
            if (orderedAllTasks.isEmpty()) {
                RoutineEmptyStateCard(
                    title = "Your timeline is wide open",
                    subtitle = "Tap + New above or pick a quick-start block below to plan your day in minutes.",
                    icon = Icons.Rounded.AutoAwesome,
                    tint = accent,
                    onAddClick = { openAddModal(selectedSection) }
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    ROUTINE_SECTIONS.forEach { sec ->
                        val items = tasks.withIndex()
                            .filter { it.value.section.equals(sec.key, ignoreCase = true) }
                            .sortedWith(
                                compareBy<IndexedValue<RoutineTask>> { parseRoutineTimeSortKey(it.value.timeLabel) }
                                    .thenBy { it.index }
                            )
                            .map { it.value }

                        if (items.isNotEmpty()) {
                            TimelineSectionGroup(
                                meta = sec,
                                items = items,
                                nextPendingId = nextPendingTask?.id,
                                onAddToSection = { openAddModal(sec.key) },
                                onToggle = onTaskToggle,
                                onStartFocus = onStartTaskFocus,
                                onEdit = { task ->
                                    editingTask = task
                                    editTitle = task.title
                                    editTime = task.timeLabel
                                    editDur = task.durationMinutes
                                },
                                onDelete = onDeleteTask
                            )
                        }
                    }

                    // Any legacy tasks with custom/unknown section keys
                    val customTasks = tasks.filter { t ->
                        ROUTINE_SECTIONS.none { it.key.equals(t.section, ignoreCase = true) }
                    }
                    if (customTasks.isNotEmpty()) {
                        TimelineSectionGroup(
                            meta = RoutineSectionMeta(
                                key = "Other",
                                label = "Other Blocks",
                                color = FocusPalette.Emerald,
                                icon = Icons.Rounded.Schedule,
                                windowHint = "Anytime",
                                presetTimes = emptyList()
                            ),
                            items = customTasks,
                            nextPendingId = nextPendingTask?.id,
                            onAddToSection = { openAddModal(selectedSection) },
                            onToggle = onTaskToggle,
                            onStartFocus = onStartTaskFocus,
                            onEdit = { task ->
                                editingTask = task
                                editTitle = task.title
                                editTime = task.timeLabel
                                editDur = task.durationMinutes
                            },
                            onDelete = onDeleteTask
                        )
                    }
                }
            }
        } else {
            val meta = sectionMetaOf(viewFilter)
            val filteredItems = tasks.withIndex()
                .filter { it.value.section.equals(meta.key, ignoreCase = true) }
                .sortedWith(
                    compareBy<IndexedValue<RoutineTask>> { parseRoutineTimeSortKey(it.value.timeLabel) }
                        .thenBy { it.index }
                )
                .map { it.value }

            if (filteredItems.isEmpty()) {
                RoutineEmptyStateCard(
                    title = "No ${meta.label.lowercase(Locale.getDefault())} blocks yet",
                    subtitle = "${meta.windowHint} · Add a time-blocked task and launch it directly in Focus Timer.",
                    icon = meta.icon,
                    tint = meta.color,
                    onAddClick = { openAddModal(meta.key) }
                )
            } else {
                TimelineSectionGroup(
                    meta = meta,
                    items = filteredItems,
                    nextPendingId = nextPendingTask?.id,
                    onAddToSection = { openAddModal(meta.key) },
                    onToggle = onTaskToggle,
                    onStartFocus = onStartTaskFocus,
                    onEdit = { task ->
                        editingTask = task
                        editTitle = task.title
                        editTime = task.timeLabel
                        editDur = task.durationMinutes
                    },
                    onDelete = onDeleteTask
                )
            }
        }

        // 7. Quick-Start Templates Carousel
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = FocusPalette.Amber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Quick-Start Blocks",
                        color = FocusPalette.TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Tap to add",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.sp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ROUTINE_TEMPLATES.forEach { tpl ->
                    val tplMeta = sectionMetaOf(tpl.section)
                    Surface(
                        onClick = {
                            onAddTemplateTask(tpl.section, tpl.title, tpl.timeLabel, tpl.durationMinutes)
                            // Ensure newly added block is immediately visible if user was filtering another section
                            if (viewFilter != "All" && !viewFilter.equals(tpl.section, ignoreCase = true)) {
                                viewFilter = tpl.section
                                onSectionChange(tpl.section)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = FocusPalette.Surface,
                        border = BorderStroke(1.dp, tplMeta.color.copy(alpha = 0.28f)),
                        modifier = Modifier.width(184.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(tplMeta.color.copy(alpha = 0.14f))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(tplMeta.color)
                                    )
                                    Text(
                                        text = tpl.section,
                                        color = tplMeta.color,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(tplMeta.color.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add template",
                                        tint = tplMeta.color,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Text(
                                text = tpl.title,
                                color = FocusPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${tpl.timeLabel} · ${tpl.durationMinutes}m · ${tpl.tag}",
                                color = FocusPalette.TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 8. Collapsible Daily Focus Reminder Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = FocusPalette.Surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (scheduleEnabled) FocusPalette.Emerald.copy(alpha = 0.40f) else FocusPalette.Border
            )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { reminderExpanded = !reminderExpanded }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (scheduleEnabled) FocusPalette.Emerald.copy(alpha = 0.16f)
                                else FocusPalette.Card
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (scheduleEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                            contentDescription = null,
                            tint = if (scheduleEnabled) FocusPalette.Emerald else FocusPalette.TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Daily Focus Reminder",
                            color = FocusPalette.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (scheduleEnabled) {
                                "Active · ${format12HourLabel(savedScheduleHour, savedScheduleMinute)} (${scheduleDuration}m session)"
                            } else {
                                "Off · Tap to schedule a daily study nudge"
                            },
                            color = if (scheduleEnabled) FocusPalette.Emerald else FocusPalette.TextMuted,
                            fontSize = 11.5.sp
                        )
                    }
                    Icon(
                        imageVector = if (reminderExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (reminderExpanded) "Collapse" else "Expand",
                        tint = FocusPalette.TextMuted
                    )
                }

                AnimatedVisibility(
                    visible = reminderExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.65f))

                        // Quick preset times
                        val reminderPresets = listOf(
                            Triple("06", "30", "6:30 AM"),
                            Triple("09", "00", "9:00 AM"),
                            Triple("18", "00", "6:00 PM"),
                            Triple("21", "00", "9:00 PM")
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            reminderPresets.forEach { (hh, mm, label) ->
                                val isSel = scheduleHour.padStart(2, '0') == hh && scheduleMinute.padStart(2, '0') == mm
                                Surface(
                                    onClick = {
                                        onHourChange(hh)
                                        onMinuteChange(mm)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSel) accent.copy(alpha = 0.18f) else FocusPalette.Card,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSel) accent.copy(alpha = 0.65f) else FocusPalette.Border
                                    )
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isSel) accent else FocusPalette.TextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = scheduleHour,
                                onValueChange = onHourChange,
                                label = { Text("Hour (0-23)", fontSize = 11.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = routineFieldColors(accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = ":",
                                color = FocusPalette.TextPrimary,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedTextField(
                                value = scheduleMinute,
                                onValueChange = onMinuteChange,
                                label = { Text("Min (0-59)", fontSize = 11.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = routineFieldColors(accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val previewH = scheduleHour.toIntOrNull()
                        val previewM = scheduleMinute.toIntOrNull()
                        if (previewH != null && previewH in 0..23 && previewM != null && previewM in 0..59) {
                            Text(
                                text = "Will remind daily at ${format12HourLabel(previewH, previewM)}",
                                color = FocusPalette.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }

                        // Duration presets
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(15, 25, 30, 45, 60, 90).forEach { dur ->
                                val isSel = scheduleDuration == dur
                                Surface(
                                    onClick = { onDurationChange(dur) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSel) FocusPalette.Emerald.copy(alpha = 0.18f) else FocusPalette.Card,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSel) FocusPalette.Emerald.copy(alpha = 0.7f) else FocusPalette.Border
                                    )
                                ) {
                                    Text(
                                        text = "${dur}m",
                                        color = if (isSel) FocusPalette.Emerald else FocusPalette.TextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        if (scheduleError.isNotBlank()) {
                            Text(
                                text = scheduleError,
                                color = FocusPalette.Rose,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onSchedule,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = FocusPalette.OnAccent
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (scheduleEnabled) "Update Reminder" else "Save Reminder",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp
                                )
                            }
                            if (scheduleEnabled) {
                                OutlinedButton(
                                    onClick = onCancelSchedule,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = FocusPalette.Rose)
                                ) {
                                    Text(
                                        text = "Turn Off",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }

    // Add New Routine Modal Dialog
    if (showAddDialog) {
        val modalMeta = sectionMetaOf(addDialogSection)
        RoutineEditorDialog(
            heading = "New Routine Block",
            confirmLabel = "Add Block",
            accentColor = modalMeta.color,
            title = taskText,
            timeLabel = taskTimeLabel,
            durationMinutes = taskDurationMin,
            selectedSection = addDialogSection,
            allowSectionChange = true,
            presetTimes = modalMeta.presetTimes,
            onTitleChange = onTaskTextChange,
            onTimeChange = onTaskTimeLabelChange,
            onDurationChange = onTaskDurationChange,
            onSectionPick = { sec ->
                addDialogSection = sec
                onSectionChange(sec)
            },
            onDismiss = { showAddDialog = false },
            onConfirm = {
                val clean = taskText.trim()
                if (clean.isNotEmpty()) {
                    onAddTemplateTask(
                        addDialogSection,
                        clean,
                        taskTimeLabel.trim(),
                        taskDurationMin
                    )
                    onTaskTextChange("")
                    onTaskTimeLabelChange("")
                    if (viewFilter != "All" && !viewFilter.equals(addDialogSection, ignoreCase = true)) {
                        viewFilter = addDialogSection
                    }
                    showAddDialog = false
                }
            }
        )
    }

    // Edit Existing Routine Modal Dialog
    val currentEdit = editingTask
    if (currentEdit != null) {
        val editMeta = sectionMetaOf(currentEdit.section)
        RoutineEditorDialog(
            heading = "Edit Routine Block",
            confirmLabel = "Save Changes",
            accentColor = editMeta.color,
            title = editTitle,
            timeLabel = editTime,
            durationMinutes = editDur,
            selectedSection = currentEdit.section,
            allowSectionChange = false,
            presetTimes = editMeta.presetTimes,
            onTitleChange = { editTitle = it },
            onTimeChange = { editTime = it },
            onDurationChange = { editDur = it },
            onSectionPick = {},
            onDismiss = { editingTask = null },
            onConfirm = {
                if (editTitle.trim().isNotEmpty()) {
                    onEditTask(currentEdit.id, editTitle, editTime, editDur)
                    editingTask = null
                }
            }
        )
    }
}

@Composable
private fun HeroMetricPill(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0B1426).copy(alpha = 0.8f))
            .border(1.dp, FocusPalette.Border.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
        Text(
            text = label,
            color = FocusPalette.TextMuted,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun SectionFilterPill(
    label: String,
    countBadge: String,
    icon: ImageVector,
    tint: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) tint.copy(alpha = 0.18f) else FocusPalette.Surface,
        label = "pill_bg"
    )
    val border by animateColorAsState(
        targetValue = if (selected) tint.copy(alpha = 0.78f) else FocusPalette.Border,
        label = "pill_border"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = bg,
        border = BorderStroke(if (selected) 1.4.dp else 1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) tint else FocusPalette.TextMuted,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                color = if (selected) FocusPalette.TextPrimary else FocusPalette.TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (selected) tint.copy(alpha = 0.28f) else FocusPalette.Card)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    text = countBadge,
                    color = if (selected) tint else FocusPalette.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun TimelineSectionGroup(
    meta: RoutineSectionMeta,
    items: List<RoutineTask>,
    nextPendingId: String?,
    onAddToSection: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onStartFocus: (RoutineTask) -> Unit,
    onEdit: (RoutineTask) -> Unit,
    onDelete: (String) -> Unit
) {
    val doneInSec = items.count { it.done }
    val secMinutes = items.sumOf { it.durationMinutes.coerceAtLeast(0) }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Section Header Banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(meta.color.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = meta.icon,
                    contentDescription = null,
                    tint = meta.color,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = meta.label.uppercase(Locale.getDefault()),
                color = meta.color,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.0.sp
            )
            Text(
                text = "· $doneInSec/${items.size} · ${formatMinutesCompact(secMinutes)}",
                color = FocusPalette.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = meta.color.copy(alpha = 0.22f)
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(meta.color.copy(alpha = 0.12f))
                    .clickable(onClick = onAddToSection),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add to ${meta.label}",
                    tint = meta.color,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // Timeline Rows
        items.forEachIndexed { idx, task ->
            key(task.id) {
                TimelineTaskRow(
                    task = task,
                    sectionColor = meta.color,
                    isFirst = idx == 0,
                    isLast = idx == items.lastIndex,
                    isNextUp = task.id == nextPendingId,
                    onToggle = { onToggle(task.id, !task.done) },
                    onStartFocus = { onStartFocus(task) },
                    onEdit = { onEdit(task) },
                    onDelete = { onDelete(task.id) }
                )
            }
        }
    }
}

@Composable
private fun TimelineTaskRow(
    task: RoutineTask,
    sectionColor: Color,
    isFirst: Boolean,
    isLast: Boolean,
    isNextUp: Boolean,
    onToggle: () -> Unit,
    onStartFocus: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val nodeBg by animateColorAsState(
        targetValue = when {
            task.done -> FocusPalette.Emerald
            isNextUp -> sectionColor.copy(alpha = 0.22f)
            else -> FocusPalette.Bg
        },
        label = "node_bg"
    )
    val nodeBorder by animateColorAsState(
        targetValue = when {
            task.done -> FocusPalette.Emerald
            isNextUp -> sectionColor
            else -> sectionColor.copy(alpha = 0.55f)
        },
        label = "node_border"
    )
    val cardBorder by animateColorAsState(
        targetValue = when {
            task.done -> FocusPalette.Border.copy(alpha = 0.45f)
            isNextUp -> sectionColor.copy(alpha = 0.65f)
            else -> FocusPalette.Border
        },
        label = "card_border"
    )
    val cardColor = when {
        task.done -> FocusPalette.Surface.copy(alpha = 0.72f)
        isNextUp -> FocusPalette.CardSoft
        else -> FocusPalette.Card
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        // Left Time Gutter
        Column(
            modifier = Modifier
                .width(58.dp)
                .padding(top = 15.dp, end = 6.dp),
            horizontalAlignment = Alignment.End
        ) {
            if (task.timeLabel.isNotBlank()) {
                val parts = task.timeLabel.trim().split(" ")
                Text(
                    text = parts.firstOrNull().orEmpty(),
                    color = if (task.done) FocusPalette.TextMuted.copy(alpha = 0.6f) else FocusPalette.TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
                if (parts.size > 1) {
                    Text(
                        text = parts.drop(1).joinToString(" "),
                        color = FocusPalette.TextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            } else {
                Text(
                    text = "${task.durationMinutes}m",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "FLEX",
                    color = FocusPalette.TextMuted.copy(alpha = 0.55f),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // Vertical Spine & Interactive Check Node
        Column(
            modifier = Modifier
                .width(26.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(16.dp)
                    .background(
                        if (isFirst) Color.Transparent
                        else if (task.done) FocusPalette.Emerald.copy(alpha = 0.45f)
                        else sectionColor.copy(alpha = 0.30f)
                    )
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(nodeBg)
                    .border(if (isNextUp) 2.2.dp else 1.8.dp, nodeBorder, CircleShape)
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                if (task.done) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Completed",
                        tint = FocusPalette.OnAccent,
                        modifier = Modifier.size(14.dp)
                    )
                } else if (isNextUp) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(sectionColor)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .weight(1f)
                    .background(
                        if (isLast) Color.Transparent
                        else if (task.done) FocusPalette.Emerald.copy(alpha = 0.40f)
                        else sectionColor.copy(alpha = 0.25f)
                    )
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Task Block Card
        Surface(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 2.dp else 10.dp)
                .alpha(if (task.done) 0.72f else 1f),
            shape = RoundedCornerShape(16.dp),
            color = cardColor,
            border = BorderStroke(1.dp, cardBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Colored Left Accent Bar
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(if (task.done) FocusPalette.Emerald else sectionColor)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = task.title,
                            color = if (task.done) FocusPalette.TextMuted else FocusPalette.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        (if (task.done) FocusPalette.Emerald else sectionColor).copy(alpha = 0.14f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${task.durationMinutes} min",
                                    color = if (task.done) FocusPalette.Emerald else sectionColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (isNextUp && !task.done) {
                                Text(
                                    text = "NEXT",
                                    color = sectionColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.7.sp
                                )
                            } else if (task.done) {
                                Text(
                                    text = "Done",
                                    color = FocusPalette.Emerald,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Compact Actions: Focus Play, Edit, Delete
                    if (!task.done) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(sectionColor.copy(alpha = 0.16f))
                                .clickable(onClick = onStartFocus),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Start focus session",
                                tint = sectionColor,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onEdit),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit task",
                            tint = FocusPalette.TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onDelete),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete task",
                            tint = FocusPalette.Rose.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutineEmptyStateCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onAddClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = FocusPalette.Surface,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(tint.copy(alpha = 0.08f), FocusPalette.Surface)
                    )
                )
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = title,
                color = FocusPalette.TextPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = FocusPalette.TextMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Button(
                onClick = onAddClick,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = tint,
                    contentColor = FocusPalette.OnAccent
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Add Routine Block",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun RoutineEditorDialog(
    heading: String,
    confirmLabel: String,
    accentColor: Color,
    title: String,
    timeLabel: String,
    durationMinutes: Int,
    selectedSection: String,
    allowSectionChange: Boolean,
    presetTimes: List<String>,
    onTitleChange: (String) -> Unit,
    onTimeChange: (String) -> Unit,
    onDurationChange: (Int) -> Unit,
    onSectionPick: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = FocusPalette.BgElevated,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = heading,
                        color = FocusPalette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = FocusPalette.TextMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                if (allowSectionChange) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "TIME OF DAY",
                            color = FocusPalette.TextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ROUTINE_SECTIONS.forEach { sec ->
                                val isSel = sec.key.equals(selectedSection, ignoreCase = true)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isSel) sec.color.copy(alpha = 0.20f) else FocusPalette.Card)
                                        .border(
                                            if (isSel) 1.5.dp else 1.dp,
                                            if (isSel) sec.color else FocusPalette.Border,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable { onSectionPick(sec.key) }
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = sec.icon,
                                        contentDescription = sec.label,
                                        tint = if (isSel) sec.color else FocusPalette.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = sec.label.take(4),
                                        color = if (isSel) FocusPalette.TextPrimary else FocusPalette.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    label = { Text("What will you focus on?") },
                    placeholder = { Text("e.g. Organic Chemistry PYQs", color = FocusPalette.TextMuted) },
                    singleLine = true,
                    colors = routineFieldColors(accentColor),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "START TIME (OPTIONAL)",
                        color = FocusPalette.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    if (presetTimes.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            presetTimes.forEach { pt ->
                                val isSel = timeLabel.trim().equals(pt, ignoreCase = true)
                                Surface(
                                    onClick = { onTimeChange(if (isSel) "" else pt) },
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (isSel) accentColor.copy(alpha = 0.22f) else FocusPalette.Card,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSel) accentColor else FocusPalette.Border
                                    )
                                ) {
                                    Text(
                                        text = pt,
                                        color = if (isSel) accentColor else FocusPalette.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = timeLabel,
                        onValueChange = onTimeChange,
                        placeholder = { Text("e.g. 6:30 AM", color = FocusPalette.TextMuted) },
                        singleLine = true,
                        colors = routineFieldColors(accentColor),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "DURATION · ${durationMinutes} MIN",
                        color = FocusPalette.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DURATION_PRESETS.forEach { dur ->
                            val isSel = durationMinutes == dur
                            Surface(
                                onClick = { onDurationChange(dur) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSel) accentColor.copy(alpha = 0.22f) else FocusPalette.Card,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSel) accentColor else FocusPalette.Border
                                )
                            ) {
                                Text(
                                    text = formatMinutesCompact(dur),
                                    color = if (isSel) accentColor else FocusPalette.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(13.dp),
                        border = BorderStroke(1.dp, FocusPalette.BorderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = FocusPalette.TextSecondary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = title.trim().isNotEmpty(),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = FocusPalette.OnAccent,
                            disabledContainerColor = FocusPalette.CardSoft,
                            disabledContentColor = FocusPalette.TextMuted
                        ),
                        modifier = Modifier.weight(1.4f)
                    ) {
                        Text(confirmLabel, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun routineFieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = accent,
    unfocusedBorderColor = FocusPalette.Border,
    focusedLabelColor = accent,
    unfocusedLabelColor = FocusPalette.TextMuted,
    focusedTextColor = FocusPalette.TextPrimary,
    unfocusedTextColor = FocusPalette.TextPrimary,
    cursorColor = accent,
    focusedContainerColor = FocusPalette.Card,
    unfocusedContainerColor = FocusPalette.Surface
)
