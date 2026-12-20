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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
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
import androidx.compose.material.icons.rounded.Timer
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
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
    val durationMinutes: Int = 25,
    val reminderEnabled: Boolean = false,
    /** "" = daily recurring task; "yyyy-MM-dd" = one-shot task that only exists (and rings) on that date. */
    val dateKey: String = ""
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
    val date: LocalDate,
    val dayShort: String,
    val dayNumber: String,
    val isToday: Boolean,
    val isPast: Boolean,
    val isSelected: Boolean
)

private val ROUTINE_SECTIONS: List<RoutineSectionMeta>
    get() = listOf(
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

/** Builds the Mon–Sun strip for the week containing [anchor], marking today/past/selected. */
private fun buildWeekStrip(anchor: LocalDate, today: LocalDate, selected: LocalDate): List<WeekDayChip> {
    val monday = anchor.minusDays((anchor.dayOfWeek.value - 1).toLong())
    val out = ArrayList<WeekDayChip>(7)
    for (i in 0 until 7) {
        val d = monday.plusDays(i.toLong())
        out.add(
            WeekDayChip(
                date = d,
                dayShort = d.dayOfWeek
                    .getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
                    .take(3)
                    .uppercase(Locale.getDefault()),
                dayNumber = d.dayOfMonth.toString(),
                isToday = d == today,
                isPast = d.isBefore(today),
                isSelected = d == selected
            )
        )
    }
    return out
}

@Composable
internal fun DailyRoutinePage(
    allTasks: List<RoutineTask>,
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
    onAddTask: (String) -> Unit,
    onAddTemplateTask: (String, String, String, Int, String) -> Unit,
    onAddTaskWithReminder: ((String, String, String, Int, Boolean, String) -> Unit)? = null,
    onTaskToggle: (String, Boolean) -> Unit,
    onEditTask: (String, String, String, Int, String) -> Unit,
    onDeleteTask: (String) -> Unit,
    onToggleTaskReminder: (String) -> Unit = {},
    onResetAllDone: () -> Unit,
    onStartTaskFocus: (RoutineTask) -> Unit,
    onHourChange: (String) -> Unit,
    onMinuteChange: (String) -> Unit,
    onDurationChange: (Int) -> Unit,
    onSchedule: () -> Unit,
    onCancelSchedule: () -> Unit,
    usingNewUi: Boolean = false
) {
    // "All" shows a continuous full-day timeline; section keys focus on a single time block.
    var viewFilter by remember { mutableStateOf("All") }
    var statusFilter by remember { mutableStateOf("All") } // "All" | "Active" | "Done"
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogReminder by remember { mutableStateOf(true) }
    var addDialogDateKey by remember { mutableStateOf("") }
    var editReminder by remember { mutableStateOf(false) }
    val routineContext = LocalContext.current
    var exactAlarmsAllowed by remember {
        mutableStateOf(RoutineTaskAlarmReceiver.canScheduleExactAlarms(routineContext))
    }
    val routineLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(routineLifecycleOwner, routineContext) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                exactAlarmsAllowed = RoutineTaskAlarmReceiver.canScheduleExactAlarms(routineContext)
            }
        }
        routineLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { routineLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var addDialogSection by remember { mutableStateOf(selectedSection) }
    var reminderExpanded by remember { mutableStateOf(scheduleError.isNotBlank()) }

    var editingTask by remember { mutableStateOf<RoutineTask?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editTime by remember { mutableStateOf("") }
    var editDur by remember { mutableIntStateOf(25) }

    val dayEpoch = rememberLocalDayEpoch()
    val todayDate = remember(dayEpoch) { LocalDate.now() }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    val selectedDateKey = selectedDate.toString()
    val weekDays = remember(selectedDate, todayDate) { buildWeekStrip(selectedDate, todayDate, selectedDate) }
    // Show only tasks for the viewed date plus undated daily tasks (legacy behaviour).
    val tasks = allTasks.filter { it.dateKey.isBlank() || it.dateKey == selectedDateKey }
    val greetingEyebrow = remember(dayEpoch) {
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greet = when {
            hr < 12 -> "GOOD MORNING"
            hr < 17 -> "GOOD AFTERNOON"
            hr < 21 -> "GOOD EVENING"
            else -> "GOOD NIGHT"
        }
        val dateStr = SimpleDateFormat("EEE · MMM d", Locale.getDefault())
            .format(Date())
            .uppercase(Locale.getDefault())
        "$greet · $dateStr"
    }

    // Derived directly from `tasks` (never stale-cached with remember(tasks)) so every add,
    // delete, edit, toggle, template tap, and reset renders on the very next frame.
    val totalCount = tasks.size
    val completedCount = tasks.count { it.done }
    val pendingCount = (totalCount - completedCount).coerceAtLeast(0)
    val totalMinutes = tasks.sumOf { it.durationMinutes.coerceAtLeast(0) }
    val doneMinutes = tasks.filter { it.done }.sumOf { it.durationMinutes.coerceAtLeast(0) }
    val remainingMinutes = (totalMinutes - doneMinutes).coerceAtLeast(0)
    val rawProgress = if (totalCount > 0) completedCount.toFloat() / totalCount.toFloat() else 0f
    val rawTimeProgress = if (totalMinutes > 0) doneMinutes.toFloat() / totalMinutes.toFloat() else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "routine_ring_progress"
    )
    val animatedTimeProgress by animateFloatAsState(
        targetValue = rawTimeProgress,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "routine_time_ring_progress"
    )

    val statusFilteredTasks = when (statusFilter) {
        "Active" -> tasks.filter { !it.done }
        "Done" -> tasks.filter { it.done }
        else -> tasks
    }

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
        // Viewing another day? New blocks land on that date; viewing today → daily task.
        addDialogDateKey = if (selectedDate.isEqual(todayDate)) "" else selectedDateKey
        showAddDialog = true
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        // 1. Editorial Greeting Header + Terracotta-Coral Capsule CTA
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EditorialCoralGridEmblem(size = 11.dp)
                    Text(
                        text = greetingEyebrow,
                        color = FocusPalette.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.1.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Daily Routine",
                    color = FocusPalette.TextPrimary,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.6).sp
                )
                Text(
                    text = when {
                        totalCount == 0 -> "Build your daily study & habit blocks"
                        completedCount == totalCount -> "All $totalCount done · ${formatMinutesCompact(totalMinutes)} logged!"
                        else -> "$completedCount of $totalCount done · ${formatMinutesCompact(remainingMinutes)} left${if (selectedDate.isEqual(todayDate)) " today" else ""}"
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
                        color = FocusPalette.CardSoft
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reset completed tasks",
                                tint = FocusPalette.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (usingNewUi) FocusPalette.Marigold else FocusPalette.Coral)
                        .clickable { openAddModal(activeQuickAddSection) }
                        .padding(horizontal = 15.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New routine block",
                            tint = if (usingNewUi) FocusPalette.Ink else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "New block",
                            color = if (usingNewUi) FocusPalette.Ink else Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Viewed-date header with one-tap return to today
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedDate.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())),
                color = FocusPalette.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            if (!selectedDate.isEqual(todayDate)) {
                Surface(
                    onClick = { selectedDate = todayDate },
                    shape = RoundedCornerShape(999.dp),
                    color = FocusPalette.CardSoft,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "Go to Today",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Editorial 7-Day Calendar Strip — navigate weeks with ‹ › and tap a day to select it
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { selectedDate = selectedDate.minusDays(7) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous week",
                    tint = FocusPalette.TextMuted,
                    modifier = Modifier.size(22.dp)
                )
            }
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
            weekDays.forEach { day ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .then(
                                when {
                                    day.isToday -> Modifier.background(
                                        if (FocusPalette.isDarkMode) FocusPalette.Coral else FocusPalette.Ink
                                    )
                                    day.isSelected -> Modifier.background(accent.copy(alpha = 0.16f))
                                    else -> Modifier.background(FocusPalette.CardSoft)
                                }
                            )
                            .then(
                                if (day.isSelected && !day.isToday) {
                                    Modifier.border(1.5.dp, accent, RoundedCornerShape(16.dp))
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { selectedDate = day.date }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = day.dayShort.take(3).lowercase(Locale.getDefault())
                                .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                            color = if (day.isToday) Color(0xFFD6CEC6) else FocusPalette.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                        Text(
                            text = day.dayNumber,
                            color = when {
                                day.isToday -> Color.White
                                day.isSelected -> accent
                                day.isPast -> FocusPalette.TextSecondary.copy(alpha = 0.78f)
                                else -> FocusPalette.TextPrimary
                            },
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }

                    // Circular daily check-in status badge below each day pill
                    val dotFill = when {
                        day.isToday && completedCount == totalCount && totalCount > 0 -> FocusPalette.Emerald
                        day.isToday && completedCount > 0 -> FocusPalette.Coral
                        day.isToday -> FocusPalette.Coral
                        day.isPast -> FocusPalette.Violet.copy(alpha = 0.16f)
                        else -> Color.Transparent
                    }
                    val dotStroke = when {
                        day.isToday -> Color.Transparent
                        day.isPast -> FocusPalette.Violet.copy(alpha = 0.48f)
                        else -> FocusPalette.BorderStrong
                    }
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(dotFill)
                            .then(
                                if (dotStroke != Color.Transparent) {
                                    Modifier.border(1.2.dp, dotStroke, CircleShape)
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            day.isToday && completedCount > 0 -> Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp)
                            )
                            day.isToday -> Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(FocusPalette.TextPrimary)
                            )
                            day.isPast -> Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(FocusPalette.Violet)
                            )
                        }
                    }
                }
            }
            }
            IconButton(
                onClick = { selectedDate = selectedDate.plusDays(7) },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Next week",
                    tint = FocusPalette.TextMuted,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // 3. 2-Column Daily Check-in Circular Ring Cards (Blocks & Focus Time)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Daily check-in",
                    color = FocusPalette.TextPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(FocusPalette.Card)
                        .border(1.dp, FocusPalette.Border, RoundedCornerShape(7.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "$completedCount/$totalCount",
                        color = FocusPalette.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Left Check-in Card: Blocks Completed (Editorial Violet Ring + Black Core)
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(24.dp),
                    color = if (usingNewUi) FocusPalette.Card else FocusPalette.CardSoft,
                    border = if (usingNewUi) BorderStroke(1.dp, FocusPalette.Border) else null
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(FocusPalette.Lavender.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = FocusPalette.Lavender,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = "Blocks",
                                color = FocusPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        Box(
                            modifier = Modifier.size(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(100.dp)) {
                                val strokeW = 9.5.dp.toPx()
                                val inset = strokeW / 2f
                                val arcSize = Size(size.width - strokeW, size.height - strokeW)
                                drawArc(
                                    color = FocusPalette.Border,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )
                                val sweep = (animatedProgress * 360f).coerceIn(0f, 360f)
                                if (sweep > 0.5f) {
                                    drawArc(
                                        brush = Brush.sweepGradient(
                                            0.00f to FocusPalette.VioletLight,
                                            0.50f to FocusPalette.Violet,
                                            0.75f to FocusPalette.Violet,
                                            1.00f to FocusPalette.VioletLight
                                        ),
                                        startAngle = -90f,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = arcSize,
                                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(FocusPalette.Ink),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "$completedCount/$totalCount",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Text(
                                        text = "done",
                                        color = Color(0xFFD6CEC6),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(FocusPalette.BgElevated)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${(animatedProgress * 100f).toInt()}%",
                                color = FocusPalette.Lavender,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = if (pendingCount == 0 && totalCount > 0) "Complete" else "$pendingCount left",
                                color = FocusPalette.TextMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Right Check-in Card: Focus Time Logged (Editorial Coral Ring + Black Core)
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(24.dp),
                    color = if (usingNewUi) FocusPalette.Card else FocusPalette.CardSoft,
                    border = if (usingNewUi) BorderStroke(1.dp, FocusPalette.Border) else null
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(FocusPalette.Lime.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Timer,
                                    contentDescription = null,
                                    tint = FocusPalette.Lime,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = "Study time",
                                color = FocusPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        Box(
                            modifier = Modifier.size(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(100.dp)) {
                                val strokeW = 9.5.dp.toPx()
                                val inset = strokeW / 2f
                                val arcSize = Size(size.width - strokeW, size.height - strokeW)
                                drawArc(
                                    color = FocusPalette.CoralWash,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )
                                val sweep = (animatedTimeProgress * 360f).coerceIn(0f, 360f)
                                if (sweep > 0.5f) {
                                    drawArc(
                                        brush = Brush.sweepGradient(
                                            0.00f to FocusPalette.CoralSoft,
                                            0.50f to FocusPalette.CoralMid,
                                            0.75f to FocusPalette.Coral,
                                            1.00f to FocusPalette.CoralSoft
                                        ),
                                        startAngle = -90f,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = arcSize,
                                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(FocusPalette.Ink),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = formatMinutesCompact(doneMinutes),
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Text(
                                        text = "of ${formatMinutesCompact(totalMinutes)}",
                                        color = Color(0xFFD6CEC6),
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Compact day-balance color segment strip inside bottom inset
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(FocusPalette.Card)
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(FocusPalette.CardSoft),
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
                            Text(
                                text = "${formatMinutesCompact(remainingMinutes)} left",
                                color = FocusPalette.TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Signature Botanical Studio Up-Next Hero Spotlight Banner with Warm Marigold Play Circle
            if (nextPendingTask != null) {
                val nextMeta = sectionMetaOf(nextPendingTask.section)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(FocusPalette.BotanicalHeroBrush)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = nextMeta.icon,
                            contentDescription = null,
                            tint = FocusPalette.Marigold,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "UP NEXT · ${nextMeta.label.uppercase(Locale.getDefault())}",
                            color = FocusPalette.CoralMutedText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = nextPendingTask.title,
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = buildString {
                            if (nextPendingTask.timeLabel.isNotBlank()) {
                                append(nextPendingTask.timeLabel)
                                append(" · ")
                            }
                            append(formatEditorialMinutes(nextPendingTask.durationMinutes))
                        }
                        Text(
                            text = sub,
                            color = FocusPalette.CoralMutedText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(FocusPalette.Marigold)
                            .clickable { onStartTaskFocus(nextPendingTask) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Start focus timer",
                            tint = FocusPalette.Ink,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            } else if (totalCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(FocusPalette.Coral)
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Day complete! Every routine block finished.",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. Today Header + Rounded Segmented Status Toggle (All | Active | Done)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Today",
                        color = FocusPalette.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(FocusPalette.Card)
                            .border(1.dp, FocusPalette.Border, RoundedCornerShape(7.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "$completedCount/$totalCount",
                            color = FocusPalette.TextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }

            // Capsule Segmented Filter (All / Active / Completed) — Matte Jet-Black Active Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (usingNewUi) FocusPalette.Card else FocusPalette.CardSoft)
                    .then(
                        if (usingNewUi) Modifier.border(1.dp, FocusPalette.Border, RoundedCornerShape(99.dp))
                        else Modifier
                    )
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    Triple("All", "All", totalCount),
                    Triple("Active", "Active", pendingCount),
                    Triple("Done", "Completed", completedCount)
                ).forEach { (key, label, cnt) ->
                    val selected = statusFilter == key
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(99.dp))
                            .then(
                                if (selected) Modifier.background(
                                    if (usingNewUi) FocusPalette.Marigold
                                    else if (FocusPalette.isDarkMode) FocusPalette.Coral else FocusPalette.Ink
                                )
                                else Modifier.background(Color.Transparent)
                            )
                            .clickable { statusFilter = key }
                            .padding(vertical = 8.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (cnt > 0) "$label ($cnt)" else label,
                            color = if (selected) {
                                if (usingNewUi) FocusPalette.Ink else Color.White
                            } else FocusPalette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Time-of-Day Filter Pills (All Day + 4 color-coded sections)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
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
        }

        // 5. Instant Inline Quick-Add Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (usingNewUi) FocusPalette.Card else FocusPalette.Surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (taskText.isNotBlank()) FocusPalette.Lime.copy(alpha = 0.72f) else FocusPalette.Border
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
                                    if (statusFilter == "Done") statusFilter = "All"
                                    if (activeQuickAddSection == selectedSection) {
                                        onAddTask(if (selectedDate.isEqual(todayDate)) "" else selectedDateKey)
                                    } else {
                                        onAddTemplateTask(
                                            activeQuickAddSection,
                                            clean,
                                            taskTimeLabel.trim(),
                                            taskDurationMin,
                                            if (selectedDate.isEqual(todayDate)) "" else selectedDateKey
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
                            if (statusFilter == "Done") statusFilter = "All"
                            if (activeQuickAddSection == selectedSection) {
                                onAddTask(if (selectedDate.isEqual(todayDate)) "" else selectedDateKey)
                            } else {
                                onAddTemplateTask(
                                    activeQuickAddSection,
                                    clean,
                                    taskTimeLabel.trim(),
                                    taskDurationMin,
                                    if (selectedDate.isEqual(todayDate)) "" else selectedDateKey
                                )
                                onTaskTextChange("")
                                onTaskTimeLabelChange("")
                            }
                        } else {
                            openAddModal(activeQuickAddSection)
                        }
                    },
                    shape = CircleShape,
                    color = if (canAdd) FocusPalette.Lime else FocusPalette.CardSoft
                ) {
                    Box(
                        modifier = Modifier.size(36.dp),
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
            if (statusFilteredTasks.isEmpty()) {
                RoutineEmptyStateCard(
                    title = when (statusFilter) {
                        "Active" -> "All blocks completed!"
                        "Done" -> "No completed blocks yet"
                        else -> "Your timeline is wide open"
                    },
                    subtitle = when (statusFilter) {
                        "Active" -> "Awesome discipline — switch to Completed or tap + New block to add more."
                        "Done" -> "Tap the circle on any task as you finish it."
                        else -> "Tap + New block above or pick a quick-start block below to plan your day."
                    },
                    icon = Icons.Rounded.AutoAwesome,
                    tint = accent,
                    onAddClick = { openAddModal(selectedSection) }
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    ROUTINE_SECTIONS.forEach { sec ->
                        val items = statusFilteredTasks.withIndex()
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
                                    editReminder = task.reminderEnabled
                                },
                                onDelete = onDeleteTask,
                                onToggleReminder = onToggleTaskReminder
                            )
                        }
                    }

                    // Any legacy tasks with custom/unknown section keys
                    val customTasks = statusFilteredTasks.filter { t ->
                        ROUTINE_SECTIONS.none { it.key.equals(t.section, ignoreCase = true) }
                    }
                    if (customTasks.isNotEmpty()) {
                        TimelineSectionGroup(
                            meta = RoutineSectionMeta(
                                key = "Other",
                                label = "Other Blocks",
                                color = FocusPalette.Lime,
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
                                    editReminder = task.reminderEnabled
                            },
                            onDelete = onDeleteTask,
                            onToggleReminder = onToggleTaskReminder
                        )
                    }
                }
            }
        } else {
            val meta = sectionMetaOf(viewFilter)
            val filteredItems = statusFilteredTasks.withIndex()
                .filter { it.value.section.equals(meta.key, ignoreCase = true) }
                .sortedWith(
                    compareBy<IndexedValue<RoutineTask>> { parseRoutineTimeSortKey(it.value.timeLabel) }
                        .thenBy { it.index }
                )
                .map { it.value }

            if (filteredItems.isEmpty()) {
                RoutineEmptyStateCard(
                    title = when (statusFilter) {
                        "Active" -> "All ${meta.label.lowercase(Locale.getDefault())} blocks done!"
                        "Done" -> "No completed ${meta.label.lowercase(Locale.getDefault())} blocks"
                        else -> "No ${meta.label.lowercase(Locale.getDefault())} blocks yet"
                    },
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
                                    editReminder = task.reminderEnabled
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
                            onAddTemplateTask(tpl.section, tpl.title, tpl.timeLabel, tpl.durationMinutes, if (selectedDate.isEqual(todayDate)) "" else selectedDateKey)
                            // Ensure newly added block is immediately visible if user was filtering another section or Completed
                            if (statusFilter == "Done") statusFilter = "All"
                            if (viewFilter != "All" && !viewFilter.equals(tpl.section, ignoreCase = true)) {
                                viewFilter = tpl.section
                                onSectionChange(tpl.section)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (usingNewUi) FocusPalette.Card else FocusPalette.Surface,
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
            color = if (usingNewUi) FocusPalette.Card else FocusPalette.Surface,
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
                        if (!exactAlarmsAllowed) {
                            Surface(
                                color = FocusPalette.MarigoldWash,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, FocusPalette.Amber.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Exact alarms are off — task reminders may be delayed a few minutes on Android 12+.",
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { RoutineTaskAlarmReceiver.openExactAlarmSettings(routineContext) }
                                    ) {
                                        Text("Allow Exact", color = FocusPalette.Coral, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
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
            reminderEnabled = addDialogReminder,
            showReminderToggle = true,
            onReminderToggle = { addDialogReminder = it },
            dateKey = addDialogDateKey,
            specificDateKey = selectedDateKey,
            onDateKeyChange = { addDialogDateKey = it },
            onTitleChange = onTaskTextChange,
            onTimeChange = onTaskTimeLabelChange,
            onDurationChange = onTaskDurationChange,
            onSectionPick = { sec ->
                addDialogSection = sec
                onSectionChange(sec)
            },
            onDismiss = {
                addDialogReminder = true
                showAddDialog = false
            },
            onConfirm = {
                val clean = taskText.trim()
                if (clean.isNotEmpty()) {
                    val trimmedTime = taskTimeLabel.trim()
                    if (onAddTaskWithReminder != null) {
                        onAddTaskWithReminder(
                            addDialogSection,
                            clean,
                            trimmedTime,
                            taskDurationMin,
                            addDialogReminder,
                            addDialogDateKey
                        )
                    } else {
                        onAddTemplateTask(
                            addDialogSection,
                            clean,
                            trimmedTime,
                            taskDurationMin,
                            addDialogDateKey
                        )
                    }
                    onTaskTextChange("")
                    onTaskTimeLabelChange("")
                    addDialogReminder = false
                    addDialogDateKey = ""
                    if (viewFilter != "All" && !viewFilter.equals(addDialogSection, ignoreCase = true)) {
                        viewFilter = addDialogSection
                    }
                    if (statusFilter == "Done") statusFilter = "All"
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
            reminderEnabled = editReminder,
            showReminderToggle = true,
            onReminderToggle = { editReminder = it },
            dateKey = currentEdit.dateKey,
            specificDateKey = currentEdit.dateKey.ifBlank { selectedDateKey },
            onDateKeyChange = { editingTask = currentEdit.copy(dateKey = it) },
            onTitleChange = { editTitle = it },
            onTimeChange = { editTime = it },
            onDurationChange = { editDur = it },
            onSectionPick = {},
            onDismiss = { editingTask = null },
            onConfirm = {
                if (editTitle.trim().isNotEmpty()) {
                    val wasReminding = currentEdit.reminderEnabled
                    onEditTask(currentEdit.id, editTitle, editTime, editDur, currentEdit.dateKey)
                    if (editReminder != wasReminding) {
                        onToggleTaskReminder(currentEdit.id)
                    }
                    editingTask = null
                }
            }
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
        targetValue = if (selected) (if (FocusPalette.isDarkMode) FocusPalette.Coral else FocusPalette.Ink) else FocusPalette.CardSoft,
        label = "pill_bg"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(99.dp),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) FocusPalette.Coral else tint,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                color = if (selected) Color.White else FocusPalette.TextPrimary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (selected) Color.White.copy(alpha = 0.16f) else FocusPalette.Card)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    text = countBadge,
                    color = if (selected) Color.White else FocusPalette.TextSecondary,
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
    onDelete: (String) -> Unit,
    onToggleReminder: (String) -> Unit = {}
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
                    onDelete = { onDelete(task.id) },
                    onToggleReminder = { onToggleReminder(task.id) }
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
    onDelete: () -> Unit,
    onToggleReminder: () -> Unit = {}
) {
    val nodeBg by animateColorAsState(
        targetValue = when {
            task.done -> FocusPalette.Lime
            isNextUp -> sectionColor.copy(alpha = 0.22f)
            else -> FocusPalette.Bg
        },
        label = "node_bg"
    )
    val nodeBorder by animateColorAsState(
        targetValue = when {
            task.done -> FocusPalette.Lime
            isNextUp -> sectionColor
            else -> FocusPalette.BorderStrong
        },
        label = "node_border"
    )
    val cardBorder by animateColorAsState(
        targetValue = when {
            task.done -> FocusPalette.Border.copy(alpha = 0.45f)
            isNextUp -> FocusPalette.Lime.copy(alpha = 0.50f)
            else -> FocusPalette.Border
        },
        label = "card_border"
    )
    val cardColor = when {
        task.done -> FocusPalette.Surface.copy(alpha = 0.72f)
        isNextUp -> FocusPalette.Card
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
                        fontSize = 10.sp,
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
                    fontSize = 10.sp,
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

        // Task Block Card (Sleek Matte Rounded Habit Row)
        Surface(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 2.dp else 10.dp)
                .alpha(if (task.done) 0.68f else 1f),
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
            border = BorderStroke(1.dp, cardBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(start = 13.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Soft vertical indicator dot
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (task.done) FocusPalette.Lime else sectionColor)
                )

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
                                .clip(RoundedCornerShape(99.dp))
                                .background(
                                    (if (task.done) FocusPalette.Lime else sectionColor).copy(alpha = 0.14f)
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${task.durationMinutes} min",
                                color = if (task.done) FocusPalette.Lime else sectionColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (isNextUp && !task.done) {
                            Text(
                                text = "UP NEXT",
                                color = FocusPalette.Lime,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                        } else if (task.done) {
                            Text(
                                text = "Done",
                                color = FocusPalette.Lime,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Crisp circular Play button (Focus), Edit, Delete
                if (!task.done) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(FocusPalette.BgElevated)
                            .border(1.dp, sectionColor.copy(alpha = 0.55f), CircleShape)
                            .clickable(onClick = onStartFocus),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Start focus session",
                            tint = sectionColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Per-task daily reminder alarm bell toggle
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (task.reminderEnabled) FocusPalette.MarigoldWash else Color.Transparent
                        )
                        .clickable(onClick = onToggleReminder),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (task.reminderEnabled) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.NotificationsNone
                        },
                        contentDescription = if (task.reminderEnabled) "Disable task reminder" else "Enable task reminder",
                        tint = if (task.reminderEnabled) FocusPalette.MarigoldDeep else FocusPalette.TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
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
                        .clip(CircleShape)
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete task",
                        tint = FocusPalette.Rose.copy(alpha = 0.85f),
                        modifier = Modifier.size(15.dp)
                    )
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
    reminderEnabled: Boolean = false,
    showReminderToggle: Boolean = false,
    onReminderToggle: (Boolean) -> Unit = {},
    dateKey: String = "",
    specificDateKey: String = "",
    onDateKeyChange: (String) -> Unit = {},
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

                // DATE: daily (recurring) vs one specific day
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "DATE",
                        color = FocusPalette.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val specificLabel = if (specificDateKey.isNotBlank()) {
                            runCatching {
                                LocalDate.parse(specificDateKey)
                                    .format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
                            }.getOrDefault(specificDateKey)
                        } else ""
                        val dateOptions = buildList {
                            add("" to "Har roz (Daily)")
                            if (specificDateKey.isNotBlank()) add(specificDateKey to specificLabel)
                        }
                        dateOptions.forEach { (key, label) ->
                            val isSel = dateKey == key
                            Surface(
                                onClick = { onDateKeyChange(key) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSel) accentColor.copy(alpha = 0.18f) else FocusPalette.Card,
                                border = BorderStroke(
                                    if (isSel) 1.5.dp else 1.dp,
                                    if (isSel) accentColor else FocusPalette.Border
                                )
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSel) FocusPalette.TextPrimary else FocusPalette.TextMuted,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 9.dp, horizontal = 6.dp)
                                )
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

                if (showReminderToggle) {
                    val hasValidTime = RoutineTaskAlarmReceiver.parseTaskStartTime(timeLabel) != null
                    Surface(
                        color = if (reminderEnabled && hasValidTime) FocusPalette.MarigoldWash else FocusPalette.Surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (reminderEnabled && hasValidTime) FocusPalette.Marigold.copy(alpha = 0.7f) else FocusPalette.Border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onReminderToggle(!reminderEnabled) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (reminderEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                                contentDescription = null,
                                tint = if (reminderEnabled && hasValidTime) FocusPalette.MarigoldDeep else FocusPalette.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (reminderEnabled) "Daily Alarm Reminder: ON" else "Daily Alarm Reminder: OFF",
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (hasValidTime) "Alerts daily at $timeLabel" else "Pick or type a start time (e.g. 07:00 AM) above",
                                    color = FocusPalette.TextMuted,
                                    fontSize = 10.5.sp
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
