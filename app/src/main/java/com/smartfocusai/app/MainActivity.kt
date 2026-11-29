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
    AppFeature("Focus Timer", "⌛", "Enter your focus zone"),
    AppFeature("Daily Routine", "📅", "Plan your day"),
    AppFeature("App Usage", "📊", "Understand your usage")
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

    // App khulte hi Focus Timer page khulega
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

                // Top Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 20.dp,
                            vertical = 15.dp
                        ),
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
                            .border(
                                1.dp,
                                accent.copy(alpha = 0.6f),
                                CircleShape
                            )
                            .background(
                                cardBg,
                                CircleShape
                            )
                            .clickable {
                                showSettings = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "⚙",
                            fontSize = 23.sp,
                            color = accent
                        )
                    }
                }

                // Sirf selected feature ka page dikhega
                Box(
                    modifier = Modifier.weight(1f)
                ) {
                    val selectedFeature = featureList.first {
                        it.name == selectedPage
                    }

                    FeaturePage(
                        feature = selectedFeature,
                        accent = accent
                    )
                }

                // Bottom navigation
                BottomNavigation(
                    selectedPage = selectedPage,
                    accent = accent,
                    onSelect = {
                        selectedPage = it
                    }
                )
            }

            // Theme settings
            if (showSettings) {
                AlertDialog(
                    onDismissRequest = {
                        showSettings = false
                    },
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

                                    Spacer(
                                        Modifier.width(14.dp)
                                    )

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
                            onClick = {
                                showSettings = false
                            }
                        ) {
                            Text(
                                "Close",
                                color = accent
                            )
                        }
                    }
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

        Text(
            feature.name.uppercase(),
            color = accent,
            fontSize = 13.sp,
            letterSpacing = 3.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(30.dp))

        // Ab ek samay par sirf ek feature ka icon dikhega
        Box(
            modifier = Modifier
                .size(175.dp)
                .border(
                    2.dp,
                    accent.copy(alpha = 0.7f),
                    CircleShape
                )
                .background(
                    cardBg,
                    CircleShape
                ),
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

        if (feature.name == "Focus Timer") {
            Spacer(Modifier.height(25.dp))

            Text(
                "⌛",
                fontSize = 42.sp
            )

            Spacer(Modifier.height(8.dp))

            Text(
                "YOUR FOCUS SPACE",
                color = accent,
                fontSize = 12.sp,
                letterSpacing = 2.sp
            )

            Spacer(Modifier.height(12.dp))

            Text(
                "Sand hourglass timer coming soon",
                color = muted,
                fontSize = 12.sp
            )
        } else {
            Spacer(Modifier.height(25.dp))

            Text(
                "FEATURE COMING SOON",
                color = accent,
                fontSize = 12.sp,
                letterSpacing = 2.sp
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
    // Button order: AI Tutor, Focus Timer,
    // Daily Routine, App Usage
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
            .padding(
                horizontal = 7.dp,
                vertical = 10.dp
            ),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        pages.forEach { page ->

            val selected = selectedPage == page.first

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        onSelect(page.first)
                    }
                    .padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(49.dp)
                        .background(
                            if (selected) {
                                accent.copy(alpha = 0.17f)
                            } else {
                                cardBg
                            },
                            CircleShape
                        )
                        .border(
                            1.dp,
                            if (selected) {
                                accent
                            } else {
                                Color.Transparent
                            },
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        page.second,
                        fontSize = 21.sp
                    )
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    page.third,
                    color = if (selected) accent else muted,
                    fontSize = 9.sp,
                    fontWeight = if (selected) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Normal
                    },
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
