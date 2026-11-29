package com.smartfocusai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    var darkMode by remember { mutableStateOf(true) }
    var selectedTab by remember { mutableStateOf("Home") }

    val colorScheme = if (darkMode) {
        darkColorScheme()
    } else {
        lightColorScheme()
    }

    MaterialTheme(colorScheme = colorScheme) {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    listOf("Home", "AI Tutor", "Focus", "Routine", "Usage")
                        .forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = {},
                                label = { Text(tab) }
                            )
                        }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "SMART FOCUS AI",
                            fontSize = 23.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text("Your smart study partner")
                    }

                    Switch(
                        checked = darkMode,
                        onCheckedChange = { darkMode = it }
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                Text(
                    "Welcome! 👋",
                    fontSize = 28.sp
                )
                Text("Make today productive.")

                Spacer(modifier = Modifier.height(24.dp))

                when (selectedTab) {
                    "Home" -> {
                        FeatureCard("🤖 AI Tutor", "Learn and understand any topic.")
                        FeatureCard("⏱ Focus Mode", "Stay focused on your goals.")
                        FeatureCard("📅 Daily Routine", "Organize your daily tasks.")
                        FeatureCard("📊 App Usage", "Understand your phone usage.")
                    }
                    "AI Tutor" -> {
                        FeatureCard("AI Tutor", "Your AI study assistant is coming soon.")
                    }
                    "Focus" -> {
                        FeatureCard("Focus Mode", "Your focus timer is coming soon.")
                    }
                    "Routine" -> {
                        FeatureCard("Daily Routine", "Your daily planner is coming soon.")
                    }
                    "Usage" -> {
                        FeatureCard("App Usage", "Usage tracking is coming soon.")
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    "Small steps. Big achievements. 🚀",
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun FeatureCard(title: String, description: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(title, fontSize = 20.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Text(description)
        }
    }
}
