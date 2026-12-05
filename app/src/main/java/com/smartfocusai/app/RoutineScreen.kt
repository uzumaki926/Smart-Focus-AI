package com.smartfocusai.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var editingTask by remember { mutableStateOf<RoutineTask?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editTime by remember { mutableStateOf("") }
    var editDur by remember { mutableIntStateOf(25) }

    val completedCount = tasks.count { it.done }
    val progressRatio = if (tasks.isNotEmpty()) {
        completedCount.toFloat() / tasks.size.toFloat()
    } else {
        0f
    }
    val upcomingTask = tasks.firstOrNull { !it.done }
    val sectionTasks = remember(tasks, selectedSection) {
        tasks.filter { it.section == selectedSection }
    }

    val targetEdit = editingTask
    if (targetEdit != null) {
        AlertDialog(
            onDismissRequest = { editingTask = null },
            containerColor = FocusPalette.Surface,
            title = { Text("Edit Routine Task", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Task title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editTime,
                        onValueChange = { editTime = it },
                        label = { Text("Time (optional, e.g. 08:30 AM)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Focus duration",
                        color = FocusPalette.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(15, 25, 45, 60).forEach { dur ->
                            FilterChip(
                                selected = editDur == dur,
                                onClick = { editDur = dur },
                                label = { Text("${dur}m", fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEditTask(targetEdit.id, editTitle, editTime, editDur)
                        editingTask = null
                    }
                ) {
                    Text("Save", color = accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTask = null }) {
                    Text("Cancel", color = FocusPalette.TextMuted)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 2.dp, bottom = 18.dp)
    ) {
        item {
            Text(
                text = "Daily Routine",
                color = FocusPalette.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }

        item {
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, FocusPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Today's Progress",
                            color = FocusPalette.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$completedCount / ${tasks.size} done",
                                color = if (tasks.isNotEmpty() && completedCount == tasks.size) FocusPalette.Emerald else accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (completedCount > 0) {
                                Spacer(Modifier.width(6.dp))
                                IconButton(
                                    onClick = onResetAllDone,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Reset completed checkboxes",
                                        tint = FocusPalette.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progressRatio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = if (progressRatio >= 1f && tasks.isNotEmpty()) FocusPalette.Emerald else accent,
                        trackColor = FocusPalette.Card
                    )

                    if (upcomingTask != null) {
                        Text(
                            text = "Up next: ${upcomingTask.title}" +
                                if (upcomingTask.timeLabel.isNotBlank()) " · ${upcomingTask.timeLabel}" else " · ${upcomingTask.durationMinutes}m",
                            color = FocusPalette.TextMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (tasks.isNotEmpty()) {
                        Text(
                            text = "All routine tasks completed for today!",
                            color = FocusPalette.Emerald,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(FocusPalette.Surface, RoundedCornerShape(14.dp))
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Morning", "Afternoon", "Evening", "Night").forEach { section ->
                    val active = selectedSection == section
                    val count = tasks.count { it.section == section && !it.done }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) accent.copy(alpha = 0.2f) else Color.Transparent)
                            .clickable { onSectionChange(section) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (count > 0) "$section ($count)" else section,
                            color = if (active) accent else FocusPalette.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        item {
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, FocusPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = taskText,
                        onValueChange = onTaskTextChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("New $selectedSection task") },
                        singleLine = true
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = taskTimeLabel,
                            onValueChange = onTaskTimeLabelChange,
                            modifier = Modifier.weight(1f),
                            label = { Text("Time (e.g. 7:00 AM)") },
                            singleLine = true
                        )

                        listOf(15, 25, 45).forEach { dur ->
                            FilterChip(
                                selected = taskDurationMin == dur,
                                onClick = { onTaskDurationChange(dur) },
                                label = { Text("${dur}m", fontSize = 11.sp) }
                            )
                        }
                    }

                    Button(
                        onClick = onAddTask,
                        enabled = taskText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = FocusPalette.OnAccent
                        )
                    ) {
                        Text("Add Task", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onAddTemplateTask("Morning", "Deep Study Block", "7:30 AM", 45) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, FocusPalette.Border)
                        ) {
                            Text("+ Study Template", color = accent, fontSize = 10.sp)
                        }
                        OutlinedButton(
                            onClick = { onAddTemplateTask("Evening", "Review & Notes", "6:30 PM", 25) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, FocusPalette.Border)
                        ) {
                            Text("+ Review Template", color = accent, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        if (sectionTasks.isEmpty()) {
            item {
                Surface(
                    color = FocusPalette.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No tasks scheduled for $selectedSection yet. Add one above or tap a quick template.",
                        color = FocusPalette.TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(sectionTasks, key = { it.id }) { task ->
                Surface(
                    color = FocusPalette.Card,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = task.done,
                            onCheckedChange = { onTaskToggle(task.id, it) },
                            colors = CheckboxDefaults.colors(checkedColor = FocusPalette.Emerald)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                color = if (task.done) FocusPalette.TextMuted else FocusPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    if (task.timeLabel.isNotBlank()) append("${task.timeLabel} · ")
                                    append("${task.durationMinutes} min")
                                },
                                color = FocusPalette.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        if (!task.done) {
                            IconButton(
                                onClick = { onStartTaskFocus(task) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = "Focus on ${task.title}",
                                    tint = FocusPalette.Cyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                editingTask = task
                                editTitle = task.title
                                editTime = task.timeLabel
                                editDur = task.durationMinutes
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = FocusPalette.TextMuted, modifier = Modifier.size(17.dp))
                        }
                        IconButton(
                            onClick = { onDeleteTask(task.id) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = FocusPalette.Rose, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, FocusPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Daily Focus Reminder",
                            color = accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (scheduleEnabled) {
                            StatusBadgePill(
                                label = format12HourLabel(savedScheduleHour, savedScheduleMinute),
                                dotColor = FocusPalette.Emerald
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = scheduleHour,
                            onValueChange = onHourChange,
                            modifier = Modifier.weight(1f),
                            label = { Text("Hour (0–23)") },
                            singleLine = true,
                            isError = scheduleError.isNotBlank(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        Text(":", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = scheduleMinute,
                            onValueChange = onMinuteChange,
                            modifier = Modifier.weight(1f),
                            label = { Text("Minute (0–59)") },
                            singleLine = true,
                            isError = scheduleError.isNotBlank(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }

                    if (scheduleError.isNotBlank()) {
                        Text(
                            text = scheduleError,
                            color = FocusPalette.Rose,
                            fontSize = 11.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf(5, 15, 25, 30, 45, 60).forEach { minutes ->
                            TextButton(
                                onClick = { onDurationChange(minutes) },
                                contentPadding = PaddingValues(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = if (scheduleDuration == minutes) "${minutes}m ✓" else "${minutes}m",
                                    color = if (scheduleDuration == minutes) accent else FocusPalette.TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = if (scheduleDuration == minutes) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onSchedule,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = FocusPalette.OnAccent
                        )
                    ) {
                        Text(
                            if (scheduleEnabled) "Update Daily Reminder" else "Set Daily Reminder",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (scheduleEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Persists across device restarts. Never starts timer without you.",
                                color = FocusPalette.TextMuted,
                                fontSize = 10.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onCancelSchedule) {
                                Text("Turn Off", color = FocusPalette.Rose, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
