package com.smartfocusai.app

import android.os.Bundle
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

data class InstalledApp(
    val name: String,
    val packageName: String
)

data class RoutineTask(
    val section: String,
    val title: String,
    val done: Boolean = false
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme()
            ) {
                SmartFocusApp()
            }
        }
    }
}

@Composable
fun SmartFocusApp() {
    val context = androidx.compose.ui.platform.LocalContext.current

    var selectedPage by remember { mutableStateOf("Focus Timer") }
    var selectedSlot by remember { mutableIntStateOf(0) }
    var showAppPicker by remember { mutableStateOf(false) }

    val slots = remember {
        List(6) { mutableStateListOf<String>() }
    }

    val installedApps = remember {
        mutableStateListOf<InstalledApp>()
    }

    val tasks = remember {
        mutableStateListOf<RoutineTask>()
    }

    var taskText by remember { mutableStateOf("") }
    var selectedSection by remember { mutableStateOf("Morning") }

    LaunchedEffect(Unit) {
        val pm = context.packageManager

        val blockedPackages = setOf(
            "com.instagram.android",
            "com.facebook.katana",
            "com.facebook.lite",
            "com.google.android.youtube"
        )

        val apps = pm.getInstalledApplications(
            PackageManager.GET_META_DATA
        )

        installedApps.clear()

        apps.forEach { app ->
            val packageName = app.packageName

            if (
                packageName != context.packageName &&
                packageName !in blockedPackages &&
                pm.getLaunchIntentForPackage(packageName) != null
            ) {
                val name = pm.getApplicationLabel(app).toString()

                installedApps.add(
                    InstalledApp(name, packageName)
                )
            }
        }

        installedApps.sortBy { it.name.lowercase() }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = androidx.compose.ui.graphics.Color(0xFF080A0F)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Text(
                text = "SMART FOCUS AI",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(Modifier.height(20.dp))

            when (selectedPage) {
                "Focus Timer" -> {
                    FocusTimerPage(
                        slots = slots,
                        onSlotClick = {
                            selectedSlot = it
                            showAppPicker = true
                        }
                    )
                }

                "Daily Routine" -> {
                    DailyRoutinePage(
                        tasks = tasks,
                        taskText = taskText,
                        onTaskTextChange = { taskText = it },
                        selectedSection = selectedSection,
                        onSectionChange = { selectedSection = it },
                        onAddTask = {
                            if (taskText.isNotBlank()) {
                                tasks.add(
                                    RoutineTask(
                                        section = selectedSection,
                                        title = taskText.trim()
                                    )
                                )
                                taskText = ""
                            }
                        },
                        onTaskChange = { index, done ->
                            tasks[index] = tasks[index].copy(done = done)
                        },
                        onDeleteTask = { index ->
                            tasks.removeAt(index)
                        }
                    )
                }

                "AI Tutor" -> {
                    PlaceholderPage(
                        "AI Tutor",
                        "AI Tutor feature yahan aayega."
                    )
                }

                "App Usage" -> {
                    PlaceholderPage(
                        "App Usage",
                        "App Usage feature yahan aayega."
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavigationCircle("AI", "AI Tutor", selectedPage) {
                    selectedPage = "AI Tutor"
                }

                NavigationCircle("⌛", "Focus Timer", selectedPage) {
                    selectedPage = "Focus Timer"
                }

                NavigationCircle("✓", "Daily Routine", selectedPage) {
                    selectedPage = "Daily Routine"
                }

                NavigationCircle("▣", "App Usage", selectedPage) {
                    selectedPage = "App Usage"
                }
            }
        }
    }

    if (showAppPicker) {
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = {
                Text("Slot ${selectedSlot + 1} - Apps")
            },
            text = {
                Column {
                    Text("Is slot mein add karne ke liye apps chuno.")
                    Spacer(Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier.heightIn(max = 400.dp)
                    ) {
                        items(installedApps) { app ->
                            val isSelected =
                                slots[selectedSlot].contains(app.packageName)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            if (!slots[selectedSlot].contains(app.packageName)) {
                                                slots[selectedSlot].add(app.packageName)
                                            }
                                        } else {
                                            slots[selectedSlot].remove(app.packageName)
                                        }
                                    }
                                )

                                Text(
                                    text = app.name,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAppPicker = false }
                ) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
fun NavigationCircle(
    symbol: String,
    label: String,
    selectedPage: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.size(54.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (selectedPage == label)
                    MaterialTheme.colorScheme.primary
                else
                    androidx.compose.ui.graphics.Color(0xFF202633)
            )
        ) {
            Text(symbol)
        }

        Spacer(Modifier.height(4.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
fun FocusTimerPage(
    slots: List<MutableList<String>>,
    onSlotClick: (Int) -> Unit
) {
    var selectedMinutes by remember { mutableIntStateOf(25) }
    var remainingSeconds by remember { mutableIntStateOf(1500) }
    var isRunning by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }

    LaunchedEffect(isRunning) {
        while (isRunning && remainingSeconds > 0) {
            delay(1000)
            remainingSeconds--
        }

        if (remainingSeconds == 0) {
            isRunning = false
            completed = true
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "FOCUS TIMER",
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(15.dp))

        Text(
            text = String.format(
                "%02d:%02d",
                remainingSeconds / 60,
                remainingSeconds % 60
            ),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.primary
        )

        Text(
            if (completed) "Focus session complete!"
            else if (isRunning) "Stay focused"
            else "Choose your focus time"
        )

        Spacer(Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            listOf(5, 15, 25, 30, 45, 60).forEach { minutes ->
                TextButton(
                    onClick = {
                        if (!isRunning) {
                            selectedMinutes = minutes
                            remainingSeconds = minutes * 60
                            completed = false
                        }
                    }
                ) {
                    Text("$minutes")
                }
            }
        }

        Button(
            onClick = {
                if (!isRunning && remainingSeconds > 0) {
                    isRunning = true
                    completed = false
                }
            },
            enabled = !isRunning && remainingSeconds > 0
        ) {
            Text("START FOCUS")
        }

        Spacer(Modifier.height(22.dp))

        Text(
            "YOUR APP SLOTS",
            style = MaterialTheme.typography.titleMedium
        )

        Spacer(Modifier.height(10.dp))

        for (row in 0..2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (column in 0..1) {
                    val index = row * 2 + column

                    OutlinedButton(
                        onClick = { onSlotClick(index) },
                        modifier = Modifier
                            .weight(1f)
                            .padding(5.dp)
                            .height(95.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("SLOT ${index + 1}")
                            Text(
                                "${slots[index].size} Apps",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        Text(
            "Slot par tap karke apps add karo.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun DailyRoutinePage(
    tasks: List<RoutineTask>,
    taskText: String,
    onTaskTextChange: (String) -> Unit,
    selectedSection: String,
    onSectionChange: (String) -> Unit,
    onAddTask: () -> Unit,
    onTaskChange: (Int, Boolean) -> Unit,
    onDeleteTask: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            "DAILY ROUTINE",
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Morning", "Afternoon", "Evening", "Night").forEach {
                TextButton(onClick = { onSectionChange(it) }) {
                    Text(
                        if (selectedSection == it) "● $it" else it
                    )
                }
            }
        }

        OutlinedTextField(
            value = taskText,
            onValueChange = onTaskTextChange,
            label = { Text("Naya task likho") },
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = onAddTask,
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Text("Add Task")
        }

        Spacer(Modifier.height(15.dp))

        LazyColumn {
            items(tasks.indices.toList()) { index ->
                val task = tasks[index]

                if (task.section == selectedSection) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = task.done,
                            onCheckedChange = {
                                onTaskChange(index, it)
                            }
                        )

                        Text(
                            task.title,
                            modifier = Modifier.weight(1f)
                        )

                        TextButton(
                            onClick = { onDeleteTask(index) }
                        ) {
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaceholderPage(
    title: String,
    message: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(15.dp))

        Text(message)
    }
}
