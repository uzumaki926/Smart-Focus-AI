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

private val bg = Color(0xFF070910)
private val cardBg = Color(0xFF121725)
private val muted = Color(0xFF929BAE)

data class AppFeature(
    val name: String,
    val emoji: String,
    val description: String
)

private val featureList = listOf(
    AppFeature("AI Tutor", "🤖", "Your personal study partner"),
    AppFeature("Daily Routine", "📅", "Plan your day"),
    AppFeature("App Usage", "📊", "Understand your usage"),
    AppFeature("Focus Timer", "⌛", "Enter your focus zone")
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
    var selectedPage by remember { mutableStateOf("Home") }
    var accent by remember { mutableStateOf(accentColors[0].second) }
    var showSettings by remember { mutableStateOf(false) }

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
                Box(modifier = Modifier.weight(1f)) {
                    when (selectedPage) {
                        "Home" -> HomePage(
                            accent = accent,
                            onOpen = { selectedPage = it },
                            onSettings = { showSettings = true }
                        )

                        "AI Tutor" -> FeaturePage(
                            featureList[0], accent
                        )

                        "Daily Routine" -> FeaturePage(
                            featureList[1], accent
                        )

                        "App Usage" -> FeaturePage(
                            featureList[2], accent
                        )

                        "Focus Timer" -> FeaturePage(
                            featureList[3], accent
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
                        Text(
                            "Choose Theme Color",
                            color = Color.White
                        )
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
                                            .background(
                                                item.second,
                                                CircleShape
                                            )
                                    )
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        item.first,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = { showSettings = false }
                        ) {
                            Text("Close", color = accent)
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun HomePage(
    accent: Color,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "SMART FOCUS",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "YOUR PRODUCTIVITY SPACE",
                    color = accent,
                    fontSize = 10.sp,
                    letterSpacing = 2.sp
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .border(1.dp, accent.copy(alpha = 0.5f), CircleShape)
                    .background(cardBg, CircleShape)
                    .clickable { onSettings() },
                contentAlignment = Alignment.Center
            ) {
                Text("⚙", fontSize = 23.sp, color = accent)
            }
        }

        Spacer(Modifier.height(27.dp))

        Text(
            "Welcome Back",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            "Choose your space and stay focused",
            color = muted,
            fontSize = 13.sp
        )

        Spacer(Modifier.height(27.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CircularFeature(
                featureList[0], accent,
                onClick = { onOpen("AI Tutor") }
            )
            CircularFeature(
                featureList[1], accent,
                onClick = { onOpen("Daily Routine") }
            )
        }

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CircularFeature(
                featureList[2], accent,
                onClick = { onOpen("App Usage") }
            )
            CircularFeature(
                featureList[3], accent,
                onClick = { onOpen("Focus Timer") }
            )
        }

        Spacer(Modifier.weight(1f))

        Text(
            "SMALL STEPS • BIG ACHIEVEMENTS",
            color = accent.copy(alpha = 0.8f),
            fontSize = 10.sp,
            letterSpacing = 1.5.sp
        )
    }
}

@Composable
fun CircularFeature(
    feature: AppFeature,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(145.dp)
                .border(
                    width = 1.5.dp,
                    color = accent.copy(alpha = 0.65f),
                    shape = CircleShape
                )
                .background(cardBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(feature.emoji, fontSize = 35.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    feature.name,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "EXPLORE",
                    color = accent,
                    fontSize = 9.sp,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

@Composable
fun FeaturePage(
    feature: AppFeature,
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
                .size(190.dp)
                .border(
                    2.dp,
                    accent.copy(alpha = 0.7f),
                    CircleShape
                )
                .background(cardBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                feature.emoji,
                fontSize = 75.sp
            )
        }

        Spacer(Modifier.height(28.dp))

        Text(
            feature.name,
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(10.dp))

        Text(
            feature.description,
            color = muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(24.dp))

        Text(
            "FEATURE COMING SOON",
            color = accent,
            fontSize = 12.sp,
            letterSpacing = 2.sp
        )

        if (feature.name == "Focus Timer") {
            Spacer(Modifier.height(18.dp))
            Text(
                "⌛",
                fontSize = 48.sp
            )
            Text(
                "Your sand hourglass is coming!",
                color = accent,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
fun BottomNavigation(
    selectedPage: String,
    accent: Color,
    onSelect: (String) -> Unit
) {
    val pages = listOf(
        Triple("AI Tutor", "🤖", "AI"),
        Triple("Daily Routine", "📅", "Routine"),
        Triple("App Usage", "📊", "Usage"),
        Triple("Focus Timer", "⌛", "Focus")
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0D111B))
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 10.dp),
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
                            if (selected) accent
                            else Color.Transparent,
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
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold
                    else FontWeight.Normal
                )
            }
        }
    }
}
