package com.smartfocusai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val bg = Color(0xFF070910)
private val cardBg = Color(0xFF121725)
private val muted = Color(0xFF929BAE)

data class AppFeature(
    val name: String,
    val emoji: String,
    val description: String
)

private val accentColors = listOf(
    "Cyan" to Color(0xFF00E5FF),
    "Purple" to Color(0xFFB388FF),
    "Green" to Color(0xFF69F0AE),
    "Pink" to Color(0xFFFF80AB),
    "Orange" to Color(0xFFFFAB40)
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
    var selectedPage by remember {
        mutableStateOf("Focus Timer")
    }

    var accent by remember {
        mutableStateOf(accentColors[0].second)
    }

    var showSettings by remember {
        mutableStateOf(false)
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            background = bg,
            surface = cardBg
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = bg
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "SMART FOCUS",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            "YOUR PRODUCTIVITY SPACE",
                            color = accent,
                            fontSize = 9.sp,
                            letterSpacing = 2.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(45.dp)
                            .border(1.dp, accent.copy(alpha = 0.6f), CircleShape)
                            .background(cardBg, CircleShape)
                            .clickable { showSettings = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⚙", fontSize = 23.sp, color = accent)
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedPage) {
                        "Focus Timer" -> FocusTimerPage(accent)
                        "AI Tutor" -> OtherFeaturePage(
                            "AI Tutor", "🤖",
                            "Your personal study partner", accent
                        )
                        "Daily Routine" -> OtherFeaturePage(
                            "Daily Routine", "📅",
                            "Plan your day", accent
                        )
                        "App Usage" -> OtherFeaturePage(
                            "App Usage", "📊",
                            "Understand your usage", accent
                        )
                    }
                }

                BottomNavigation(
                    selectedPage = selectedPage,
                    accent = accent,
                    onSelect = { selectedPage = it }
                )
            }

            if (showSettings) {
                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    containerColor = cardBg,
                    title = {
                        Text("Choose Theme Color", color = Color.White)
                    },
                    text = {
                        Column {
                            accentColors.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            accent = item.second
                                            showSettings = false
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(27.dp)
                                            .background(item.second, CircleShape)
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    Text(item.first, color = Color.White)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showSettings = false }) {
                            Text("Close", color = accent)
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun FocusTimerPage(accent: Color) {
    val timeOptions = listOf(1, 2, 5, 15, 30, 45, 60)

    var selectedMinutes by remember {
        mutableIntStateOf(15)
    }

    var remainingSeconds by remember {
        mutableIntStateOf(15 * 60)
    }

    var isRunning by remember {
        mutableStateOf(false)
    }

    var isCompleted by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(isRunning) {
        if (isRunning) {
            while (remainingSeconds > 0) {
                delay(1000)
                remainingSeconds -= 1
            }

            isRunning = false
            isCompleted = true
        }
    }

    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "FOCUS TIMER",
            color = accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.sp
        )

        Spacer(Modifier.height(20.dp))

        // Circular timer display
        Box(
            modifier = Modifier
                .size(220.dp)
                .border(
                    width = 3.dp,
                    color = accent.copy(alpha = 0.7f),
                    shape = CircleShape
                )
                .background(cardBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("⌛", fontSize = 42.sp)

                Spacer(Modifier.height(8.dp))

                Text(
                    text = String.format("%02d:%02d", minutes, seconds),
                    color = Color.White,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    if (isCompleted) "COMPLETED"
                    else if (isRunning) "FOCUSING"
                    else "READY TO FOCUS",
                    color = accent,
                    fontSize = 10.sp,
                    letterSpacing = 2.sp
                )
            }
        }

        Spacer(Modifier.height(25.dp))

        Text(
            "SELECT FOCUS TIME",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp
        )

        Spacer(Modifier.height(14.dp))

        // Time selection buttons
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val rows = listOf(
                timeOptions.take(4),
                timeOptions.drop(4)
            )

            rows.forEach { rowOptions ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rowOptions.forEach { option ->
                        val selected = selectedMinutes == option

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(43.dp)
                                .background(
                                    if (selected) accent.copy(alpha = 0.18f)
                                    else cardBg,
                                    CircleShape
                                )
                                .border(
                                    1.dp,
                                    if (selected) accent
                                    else Color(0xFF293244),
                                    CircleShape
                                )
                                .clickable(enabled = !isRunning) {
                                    selectedMinutes = option
                                    remainingSeconds = option * 60
                                    isCompleted = false
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "$option min",
                                color = if (selected) accent else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(25.dp))

        // Start button
        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(54.dp)
                .background(
                    if (isRunning) Color(0xFF26313A) else accent,
                    CircleShape
                )
                .clickable(enabled = !isRunning) {
                    if (isCompleted) {
                        remainingSeconds = selectedMinutes * 60
                        isCompleted = false
                    }
                    isRunning = true
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                when {
                    isRunning -> "FOCUS IN PROGRESS"
                    isCompleted -> "START AGAIN"
                    else -> "START FOCUS"
                },
                color = if (isRunning) muted else Color(0xFF071018),
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
        }

        Spacer(Modifier.height(14.dp))

        Text(
            when {
                isRunning -> "Stay focused. Your timer is running."
                isCompleted -> "Great work! Your focus session is complete."
                else -> "Choose your time and begin your focus session."
            },
            color = muted,
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun OtherFeaturePage(
    name: String,
    emoji: String,
    description: String,
    accent: Color
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(175.dp)
                .border(2.dp, accent.copy(alpha = 0.7f), CircleShape)
                .background(cardBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(emoji, fontSize = 75.sp)
        }

        Spacer(Modifier.height(28.dp))

        Text(
            name,
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(10.dp))

        Text(
            description,
            color = muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(25.dp))

        Text(
            "FEATURE COMING SOON",
            color = accent,
            fontSize = 12.sp,
            letterSpacing = 2.sp
        )
    }
}

@Composable
fun BottomNavigation(
    selectedPage: String,
    accent: Color,
    onSelect: (String) -> Unit
) {
    val pages = listOf(
        Triple("AI Tutor", "🤖", "AI Tutor"),
        Triple("Focus Timer", "⌛", "Focus"),
        Triple("Daily Routine", "📅", "Routine"),
        Triple("App Usage", "📊", "Usage")
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0D111B))
            .navigationBarsPadding()
            .padding(horizontal = 7.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        pages.forEach { page ->
            val selected = selectedPage == page.first

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(page.first) }
                    .padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(49.dp)
                        .background(
                            if (selected) accent.copy(alpha = 0.17f)
                            else cardBg,
                            CircleShape
                        )
                        .border(
                            1.dp,
                            if (selected) accent else Color.Transparent,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(page.second, fontSize = 21.sp)
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    page.third,
                    color = if (selected) accent else muted,
                    fontSize = 9.sp,
                    fontWeight = if (selected) FontWeight.Bold
                    else FontWeight.Normal,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
