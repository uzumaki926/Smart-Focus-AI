package com.smartfocusai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF080A10)
private val CardColor = Color(0xFF111620)
private val MutedText = Color(0xFF929BAA)

data class Feature(
    val title: String,
    val subtitle: String,
    val emoji: String
)

private val features = listOf(
    Feature("AI Tutor", "Your personal AI study partner", "🤖"),
    Feature("Daily Routine", "Plan your day smartly", "📅"),
    Feature("App Usage", "Understand your screen time", "📊"),
    Feature("Focus Timer", "Focus on what matters", "⌛")
)

private val palettes = listOf(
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
    var accent by remember { mutableStateOf(palettes[0].second) }
    var selectedFeature by remember { mutableStateOf<Feature?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            background = Background,
            surface = CardColor
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Background
        ) {
            if (selectedFeature == null) {
                HomeScreen(
                    accent = accent,
                    onSettings = { showSettings = true },
                    onFeatureClick = { selectedFeature = it }
                )
            } else {
                FeatureScreen(
                    feature = selectedFeature!!,
                    accent = accent,
                    onBack = { selectedFeature = null }
                )
            }

            if (showSettings) {
                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    containerColor = CardColor,
                    title = {
                        Text("Choose Accent Color", color = Color.White)
                    },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            palettes.forEach { palette ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            accent = palette.second
                                            showSettings = false
                                        }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(25.dp)
                                            .background(
                                                palette.second,
                                                CircleShape
                                            )
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        palette.first,
                                        color = Color.White
                                    )
                                    Spacer(Modifier.weight(1f))
                                    if (accent == palette.second) {
                                        Text("✓", color = palette.second)
                                    }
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
fun HomeScreen(
    accent: Color,
    onSettings: () -> Unit,
    onFeatureClick: (Feature) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "SMART FOCUS",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Text(
                    "YOUR PRODUCTIVITY SPACE",
                    fontSize = 10.sp,
                    letterSpacing = 2.sp,
                    color = accent
                )
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(CardColor, CircleShape)
                    .clickable { onSettings() },
                contentAlignment = Alignment.Center
            ) {
                Text("⚙", fontSize = 24.sp, color = accent)
            }
        }

        Spacer(Modifier.height(38.dp))

        Text(
            "Welcome back.",
            fontSize = 29.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(Modifier.height(6.dp))

        Text(
            "Make today count.",
            fontSize = 15.sp,
            color = MutedText
        )

        Spacer(Modifier.height(30.dp))

        Text(
            "YOUR WORKSPACE",
            fontSize = 11.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.Bold,
            color = accent
        )

        Spacer(Modifier.height(15.dp))

        features.forEachIndexed { index, feature ->
            FeatureCard(
                feature = feature,
                accent = accent,
                number = "0${index + 1}",
                onClick = { onFeatureClick(feature) }
            )
            Spacer(Modifier.height(13.dp))
        }

        Spacer(Modifier.height(20.dp))

        Text(
            "SMALL STEPS. BIG ACHIEVEMENTS.",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            fontSize = 10.sp,
            letterSpacing = 1.5.sp,
            color = MutedText
        )

        Spacer(Modifier.height(15.dp))
    }
}

@Composable
fun FeatureCard(
    feature: Feature,
    accent: Color,
    number: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(112.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = CardColor
        ),
        border = BorderStroke(
            1.dp,
            accent.copy(alpha = 0.25f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .background(
                        accent.copy(alpha = 0.12f),
                        RoundedCornerShape(17.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(feature.emoji, fontSize = 27.sp)
            }

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    feature.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(Modifier.height(5.dp))

                Text(
                    feature.subtitle,
                    fontSize = 12.sp,
                    color = MutedText
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(number, fontSize = 11.sp, color = accent)
                Spacer(Modifier.height(8.dp))
                Text("›", fontSize = 27.sp, color = accent)
            }
        }
    }
}

@Composable
fun FeatureScreen(
    feature: Feature,
    accent: Color,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(22.dp)
    ) {
        Text(
            "‹  Back",
            modifier = Modifier.clickable { onBack() },
            color = accent,
            fontSize = 17.sp
        )

        Spacer(Modifier.height(65.dp))

        Text(feature.emoji, fontSize = 55.sp)

        Spacer(Modifier.height(20.dp))

        Text(
            feature.title,
            fontSize = 29.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(Modifier.height(12.dp))

        Text(
            "This feature is coming soon.",
            fontSize = 15.sp,
            color = MutedText
        )

        Spacer(Modifier.height(20.dp))

        Text(
            "We will build this feature step by step.",
            fontSize = 13.sp,
            color = accent
        )
    }
}
