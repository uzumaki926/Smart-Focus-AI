package com.smartfocusai.app

import android.os.Bundle
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private val accentOptions = listOf(
    "Blue" to Color(0xFF448AFF),
    "Purple" to Color(0xFFBB86FC),
    "Green" to Color(0xFF00D6A0),
    "Orange" to Color(0xFFFFA726),
    "Pink" to Color(0xFFFF5C9A),
    "Cyan" to Color(0xFF00BCD4)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SmartFocusApp()
        }
    }
}

@Composable
fun SmartFocusApp() {
    val context = androidx.compose.ui.platform.LocalContext.current

    var showSplash by remember { mutableStateOf(true) }
    var selectedPage by remember { mutableStateOf("Focus Timer") }
    var selectedAccent by remember { mutableIntStateOf(0) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var selectedSlot by remember { mutableIntStateOf(0) }

    val accent = accentOptions[selectedAccent].second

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
        delay(2500)
        showSplash = false
    }

    LaunchedEffect(Unit) {
        val pm = context.packageManager

        val blockedPackages = setOf(
            "com.instagram.android",
            "com.facebook.katana",
            "com.facebook.lite",
            "com.facebook.orca",
            "com.google.android.youtube"
        )

        try {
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
                    installedApps.add(
                        InstalledApp(
                            pm.getApplicationLabel(app).toString(),
                            packageName
                        )
                    )
                }
            }

            installedApps.sortBy { it.name.lowercase() }
        } catch (_: Exception) {
        }
    }

    val darkColors = darkColorScheme(
        primary = accent,
        onPrimary = Color.Black,
        secondary = accent,
        background = Color(0xFF080A0F),
        onBackground = Color.White,
        surface = Color(0xFF151922),
        onSurface = Color.White
    )

    MaterialTheme(colorScheme = darkColors) {

        if (showSplash) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF080A0F)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "WELCOME",
                        color = Color(0xFF2196F3),
                        fontSize = 42.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    )

                    Spacer(Modifier.height(2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text("❤️", fontSize = 17.sp)

                        Spacer(Modifier.width(5.dp))

                        Text(
                            "made with love by",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Spacer(Modifier.width(5.dp))

                        Text(
                            "Siddharth",
                            color = Color(0xFF2196F3),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.width(5.dp))

                        Text("❤️", fontSize = 17.sp)
                    }
                }
            }
        } else {

            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color(0xFF080A0F)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 15.dp, vertical = 12.dp)
                ) {

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "SMART FOCUS AI",
                                color = accent,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                "Stay focused. Stay productive.",
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                        }

                        TextButton(
                            onClick = { showThemeDialog = true }
                        ) {
                            Text(
                                "● Theme",
                                color = accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (selectedPage) {

                            "Focus Timer" -> {
                                FocusTimerPage(
                                    slots = slots,
                                    accent = accent,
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
                                    selectedSection = selectedSection,
                                    accent = accent,
                                    onTaskTextChange = {
                                        taskText = it
                                    },
                                    onSectionChange = {
                                        selectedSection = it
                                    },
                                    onAddTask = {
                                        if (taskText.isNotBlank()) {
                                            tasks.add(
                                                RoutineTask(
                                                    selectedSection,
                                                    taskText.trim()
                                                )
                                            )
                                            taskText = ""
                                        }
                                    },
                                    onTaskChange = { index, checked ->
                                        tasks[index] =
                                            tasks[index].copy(done = checked)
                                    },
                                    onDeleteTask = {
                                        tasks.removeAt(it)
                                    }
                                )
                            }

                            "AI Tutor" -> {
                                PlaceholderPage(
                                    "AI Tutor",
                                    "Your AI learning space",
                                    accent
                                )
                            }

                            "App Usage" -> {
                                PlaceholderPage(
                                    "App Usage",
                                    "Your app usage information",
                                    accent
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Color(0xFF151922),
                                RoundedCornerShape(25.dp)
                            )
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NavigationCircle(
                            "AI", "AI Tutor", selectedPage, accent
                        ) {
                            selectedPage = "AI Tutor"
                        }

                        NavigationCircle(
                            "⌛", "Focus", selectedPage, accent
                        ) {
                            selectedPage = "Focus Timer"
                        }

                        NavigationCircle(
                            "✓", "Routine", selectedPage, accent
                        ) {
                            selectedPage = "Daily Routine"
                        }

                        NavigationCircle(
                            "▣", "Usage", selectedPage, accent
                        ) {
                            selectedPage = "App Usage"
                        }
                    }
                }
            }
        }

        if (showThemeDialog) {
            AlertDialog(
                onDismissRequest = { showThemeDialog = false },
                containerColor = Color(0xFF151922),
                title = {
                    Text("Choose Theme Colour", color = Color.White)
                },
                text = {
                    Column {
                        accentOptions.forEachIndexed { index, option ->
                            TextButton(
                                onClick = {
                                    selectedAccent = index
                                    showThemeDialog = false
                                }
                            ) {
                                Text(
                                    "●  ${option.first}",
                                    color = option.second,
                                    fontSize = 17.sp
                                )

                                if (selectedAccent == index) {
                                    Text("  ✓", color = Color.White)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { showThemeDialog = false }
                    ) {
                        Text("Close", color = accent)
                    }
                }
            )
        }

        if (showAppPicker) {
            AlertDialog(
                onDismissRequest = { showAppPicker = false },
                containerColor = Color(0xFF151922),
                title = {
                    Text(
                        "Slot ${selectedSlot + 1} - Choose Apps",
                        color = Color.White
                    )
                },
                text = {
                    Column {
                        Text(
                            "Select the apps you want in this slot.",
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )

                        Spacer(Modifier.height(8.dp))

                        if (installedApps.isEmpty()) {
                            Text(
                                "Apps load nahi hui hain. Thodi der baad dobara kholo.",
                                color = Color.White
                            )
                        }

                        LazyColumn(
                            modifier = Modifier.heightIn(max = 400.dp)
                        ) {
                            items(
                                installedApps,
                                key = { it.packageName }
                            ) { app ->

                                val checked =
                                    slots[selectedSlot].contains(
                                        app.packageName
                                    )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { value ->
                                            if (value) {
                                                if (!checked) {
                                                    slots[selectedSlot].add(
                                                        app.packageName
                                                    )
                                                }
                                            } else {
                                                slots[selectedSlot].remove(
                                                    app.packageName
                                                )
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = accent
                                        )
                                    )

                                    Text(
                                        app.name,
                                        color = Color.White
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
                        Text("Done", color = accent)
                    }
                }
            )
        }
    }
}

@Composable
fun NavigationCircle(
    symbol: String,
    label: String,
    selectedPage: String,
    accent: Color,
    onClick: () -> Unit
) {
    val isSelected = when (label) {
        "Focus" -> selectedPage == "Focus Timer"
        "Routine" -> selectedPage == "Daily Routine"
        else -> selectedPage == label
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.size(49.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isSelected)
                    accent
                else
                    Color(0xFF29303D),
                contentColor = if (isSelected)
                    Color.Black
                else
                    Color.White
            )
        ) {
            Text(
                symbol,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(4.dp))

        Text(
            label,
            color = if (isSelected) accent else Color.LightGray,
            fontSize = 10.sp
        )
    }
}

@Composable
fun FocusTimerPage(
    slots: List<MutableList<String>>,
    accent: Color,
    onSlotClick: (Int) -> Unit
) {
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
            color = Color.White,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .size(180.dp)
                .background(
                    Color(0xFF151922),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    String.format(
                        "%02d:%02d",
                        remainingSeconds / 60,
                        remainingSeconds % 60
                    ),
                    color = accent,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "FOCUS TIME",
                    color = Color.White,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Text(
            when {
                completed -> "Focus session complete!"
                isRunning -> "Stay focused"
                else -> "Choose your focus time"
            },
            color = Color.LightGray
        )

        Spacer(Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf(5, 15, 25, 30, 45, 60).forEach { minutes ->
                TextButton(
                    onClick = {
                        if (!isRunning) {
                            remainingSeconds = minutes * 60
                            completed = false
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 5.dp)
                ) {
                    Text(
                        "$minutes",
                        color = accent,
                        fontSize = 12.sp
                    )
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
            enabled = !isRunning && remainingSeconds > 0,
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color.Black
            )
        ) {
            Text(
                "START FOCUS",
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(15.dp))

        Text(
            "YOUR 6 APP SLOTS",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(8.dp))

        for (row in 0..2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (column in 0..1) {
                    val index = row * 2 + column

                    OutlinedButton(
                        onClick = { onSlotClick(index) },
                        modifier = Modifier
                            .weight(1f)
                            .height(76.dp),
                        shape = RoundedCornerShape(17.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "SLOT ${index + 1}",
                                color = accent,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                "${slots[index].size} Apps",
                                color = Color.LightGray,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(5.dp))
        }

        Text(
            "Tap a slot to add apps",
            color = Color.LightGray,
            fontSize = 11.sp
        )
    }
}

@Composable
fun DailyRoutinePage(
    tasks: List<RoutineTask>,
    taskText: String,
    selectedSection: String,
    accent: Color,
    onTaskTextChange: (String) -> Unit,
    onSectionChange: (String) -> Unit,
    onAddTask: () -> Unit,
    onTaskChange: (Int, Boolean) -> Unit,
    onDeleteTask: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Text(
            "DAILY ROUTINE",
            color = Color.White,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            "Plan your day, one task at a time.",
            color = Color.LightGray,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf(
                "Morning",
                "Afternoon",
                "Evening",
                "Night"
            ).forEach { section ->

                val selected = selectedSection == section

                TextButton(
                    onClick = { onSectionChange(section) },
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    Text(
                        section,
                        color = if (selected) accent else Color.LightGray,
                        fontSize = 10.sp,
                        fontWeight = if (selected)
                            FontWeight.Bold
                        else
                            FontWeight.Normal
                    )
                }
            }
        }

        OutlinedTextField(
            value = taskText,
            onValueChange = onTaskTextChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Write a new task") },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = accent,
                unfocusedBorderColor = Color.Gray,
                focusedLabelColor = accent,
                unfocusedLabelColor = Color.LightGray,
                cursorColor = accent
            )
        )

        Spacer(Modifier.height(8.dp))

        Button(
            onClick = onAddTask,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = Color.Black
            )
        ) {
            Text("＋  ADD TASK", fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(12.dp))

        val sectionTasks = tasks.indices.filter {
            tasks[it].section == selectedSection
        }

        Text(
            "$selectedSection Tasks (${sectionTasks.size})",
            color = Color.White,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(5.dp))

        if (sectionTasks.isEmpty()) {
            Text(
                "No tasks yet. Add your first task!",
                color = Color.LightGray,
                fontSize = 13.sp
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f)
        ) {
            items(sectionTasks) { index ->
                val task = tasks[index]

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(
                            Color(0xFF151922),
                            RoundedCornerShape(13.dp)
                        )
                        .padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = task.done,
                        onCheckedChange = {
                            onTaskChange(index, it)
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = accent
                        )
                    )

                    Text(
                        task.title,
                        modifier = Modifier.weight(1f),
                        color = if (task.done)
                            Color.Gray
                        else
                            Color.White
                    )

                    TextButton(
                        onClick = { onDeleteTask(index) }
                    ) {
                        Text("Delete", color = Color(0xFFFF7777))
                    }
                }
            }
        }
    }
}

@Composable
fun PlaceholderPage(
    title: String,
    message: String,
    accent: Color
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            title,
            color = accent,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(15.dp))

        Text(
            message,
            color = Color.White,
            fontSize = 15.sp
        )
    }
}
