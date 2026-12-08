package com.smartfocusai.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

class FocusBlockActivity : ComponentActivity() {

    companion object {
        const val EXTRA_BLOCKED_PACKAGE = "extra_blocked_package"
    }

    private val blockedPackageState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        blockedPackageState.value =
            intent?.getStringExtra(EXTRA_BLOCKED_PACKAGE).orEmpty()

        setContent {
            FocusBlockScreen(
                blockedPackage = blockedPackageState.value,
                onReturnToFocus = {
                    val returnIntent = Intent(this, MainActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                        putExtra("open_tab", "Focus")
                    }
                    startActivity(returnIntent)
                    finish()
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The activity is launched with SINGLE_TOP | CLEAR_TOP from the
        // accessibility service; without updating the state here the screen
        // kept showing the previously blocked app's label.
        setIntent(intent)
        blockedPackageState.value =
            intent.getStringExtra(EXTRA_BLOCKED_PACKAGE).orEmpty()
    }
}

@Composable
private fun FocusBlockScreen(
    blockedPackage: String,
    onReturnToFocus: () -> Unit
) {
    val context = LocalContext.current
    val modePrefs = remember {
        context.getSharedPreferences(
            AccessibilityHelper.FOCUS_MODE_PREFS,
            Context.MODE_PRIVATE
        )
    }

    var selectedMinutes by remember {
        mutableIntStateOf(
            modePrefs.getInt(AccessibilityHelper.KEY_SELECTED_DURATION_MIN, 25)
        )
    }
    var remainingSeconds by remember {
        mutableIntStateOf(AccessibilityHelper.getRemainingFocusSeconds(context))
    }
    var isActive by remember {
        mutableStateOf(
            modePrefs.getBoolean(AccessibilityHelper.KEY_SESSION_ACTIVE, false)
        )
    }

    val allowedPackages = remember {
        AccessibilityHelper.getSlotPackages(context)
    }

    val appLabel = remember(blockedPackage) {
        if (blockedPackage.isBlank()) {
            "Selected App"
        } else {
            try {
                val info = context.packageManager.getApplicationInfo(blockedPackage, 0)
                context.packageManager.getApplicationLabel(info).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                blockedPackage
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val activeNow = modePrefs.getBoolean(
                AccessibilityHelper.KEY_SESSION_ACTIVE,
                false
            )
            val remNow = AccessibilityHelper.getRemainingFocusSeconds(context)
            selectedMinutes = modePrefs.getInt(
                AccessibilityHelper.KEY_SELECTED_DURATION_MIN,
                selectedMinutes
            )
            remainingSeconds = remNow
            isActive = activeNow && remNow > 0
            if (!isActive) {
                onReturnToFocus()
                break
            }
            delay(500L)
        }
    }

    BackHandler(enabled = true) {
        onReturnToFocus()
    }

    val formattedTime = String.format(
        Locale.getDefault(),
        "%02d:%02d",
        remainingSeconds / 60,
        remainingSeconds % 60
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A1412),
                        Color(0xFF07090F),
                        Color(0xFF0B1020)
                    )
                )
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(Color(0xFF38BDF8).copy(alpha = 0.14f), CircleShape)
                    .border(1.5.dp, Color(0xFF38BDF8).copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🛡",
                    fontSize = 30.sp
                )
            }

            Text(
                text = "App blocked during your Focus session.",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = "$appLabel is paused while you stay in focus mode.",
                color = Color(0xFF9AA7BD),
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )

            Surface(
                color = Color(0xFF121726),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0xFF232C42)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "REMAINING FOCUS TIME",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )

                    Text(
                        text = formattedTime,
                        color = Color.White,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Bold
                    )

                    HorizontalDivider(color = Color(0xFF232C42))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Selected Duration",
                                color = Color(0xFF8C96A8),
                                fontSize = 11.sp
                            )
                            Text(
                                text = "$selectedMinutes min",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Allowed Slot Apps",
                                color = Color(0xFF8C96A8),
                                fontSize = 11.sp
                            )
                            Text(
                                text = "${allowedPackages.size} / 6 + AI Tutor",
                                color = Color(0xFF8B5CF6),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (allowedPackages.isNotEmpty()) {
                        Text(
                            text = "Allowed apps: ${
                                allowedPackages.joinToString(", ") { pkg ->
                                    try {
                                        val info = context.packageManager.getApplicationInfo(pkg, 0)
                                        context.packageManager.getApplicationLabel(info).toString()
                                    } catch (_: Exception) {
                                        pkg
                                    }
                                }
                            }",
                            color = Color(0xFFB8C2D4),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Button(
                onClick = onReturnToFocus,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF38BDF8),
                    contentColor = Color(0xFF061018)
                )
            ) {
                Text(
                    text = "Return to Focus Timer",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}
