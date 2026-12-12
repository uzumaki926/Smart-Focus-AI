package com.smartfocusai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CLASS_OPTIONS = listOf(
    "6", "7", "8", "9", "10", "11", "12", "College / Other"
)
private val BOARD_OPTIONS = listOf(
    "CBSE", "ICSE", "UP Board", "MP Board", "Maharashtra Board", "Other"
)
private val MEDIUM_OPTIONS = listOf("English", "Hindi")
private val GENDER_OPTIONS = listOf("Male", "Female", "Prefer not to say")
private val STREAM_OPTIONS = listOf("Science", "Commerce", "Arts")

/**
 * One-time "get to know the student" screen shown right after the AI Tutor privacy/API-key
 * onboarding, before the dashboard — the same way a real teacher takes a quick intro on day one
 * (name, class, board, medium, gender). The answers are written to [SmartFocusMemory] as plain,
 * on-device facts (nothing leaves the phone) so every later answer, and the upcoming board/class
 * aware Test feature, can be tailored without asking the student to repeat themselves.
 *
 * Entirely skippable — students who don't want to share this yet can continue straight to chat.
 */
@Composable
fun AiTutorProfileOnboardingScreen(
    accent: Color,
    onDone: () -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var selectedClass by remember { mutableStateOf<String?>(null) }
    var selectedBoard by remember { mutableStateOf<String?>(null) }
    var customBoardName by remember { mutableStateOf("") }
    var selectedMedium by remember { mutableStateOf<String?>(null) }
    var selectedGender by remember { mutableStateOf<String?>(null) }
    var selectedStream by remember { mutableStateOf<String?>(null) }
    var age by remember { mutableStateOf("") }

    val showStream = selectedClass == "11" || selectedClass == "12"
    // "Other" needs the actual board name typed in — without it the AI can't tailor the real
    // syllabus/marking scheme/paper pattern to e.g. Bihar Board, Rajasthan Board, Karnataka Board.
    val showCustomBoard = selectedBoard == "Other"
    val canContinue = name.isNotBlank() && selectedClass != null &&
        selectedBoard != null && (!showCustomBoard || customBoardName.isNotBlank()) &&
        selectedMedium != null && selectedGender != null

    fun saveAndContinue() {
        val boardValue = if (showCustomBoard) customBoardName.trim() else selectedBoard.orEmpty()
        val facts = buildList {
            add("Student name: ${name.trim()}")
            selectedClass?.let { add("Class: $it") }
            if (boardValue.isNotBlank()) add("Board: $boardValue")
            selectedMedium?.let { add("Medium: $it") }
            selectedGender?.let { add("Gender: $it") }
            if (showStream) selectedStream?.let { add("Stream: $it") }
            if (age.trim().isNotEmpty()) add("Age: ${age.trim()}")
        }
        facts.forEach { SmartFocusMemory.addManualFact(context, it) }
        onDone()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.28f), FocusPalette.Cyan.copy(alpha = 0.10f), FocusPalette.Surface)
                        )
                    )
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                    .padding(18.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(Brush.linearGradient(listOf(accent, FocusPalette.CyanDeep)), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(27.dp))
                    }
                    Text(
                        text = "Let's get to know you",
                        color = FocusPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Just like a teacher on day one — this helps the AI tailor every answer and test to your class & board.",
                        color = FocusPalette.TextSecondary,
                        fontSize = 12.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 60) name = it },
                label = { Text("Your name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    cursorColor = accent
                )
            )

            ProfilePickerSection(title = "Class", options = CLASS_OPTIONS, selected = selectedClass, accent = accent) {
                selectedClass = it
                if (it != "11" && it != "12") selectedStream = null
            }
            ProfilePickerSection(title = "Board", options = BOARD_OPTIONS, selected = selectedBoard, accent = accent) {
                selectedBoard = it
            }
            if (showCustomBoard) {
                OutlinedTextField(
                    value = customBoardName,
                    onValueChange = { if (it.length <= 60) customBoardName = it },
                    label = { Text("Your board's name") },
                    placeholder = { Text("e.g. Bihar Board, Rajasthan Board, Karnataka Board") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        cursorColor = accent
                    )
                )
            }
            ProfilePickerSection(title = "Medium of study", options = MEDIUM_OPTIONS, selected = selectedMedium, accent = accent) {
                selectedMedium = it
            }
            ProfilePickerSection(title = "Gender", options = GENDER_OPTIONS, selected = selectedGender, accent = accent) {
                selectedGender = it
            }
            if (showStream) {
                ProfilePickerSection(title = "Stream", options = STREAM_OPTIONS, selected = selectedStream, accent = accent) {
                    selectedStream = it
                }
            }

            OutlinedTextField(
                value = age,
                onValueChange = { raw -> if (raw.length <= 3 && raw.all { it.isDigit() }) age = raw },
                label = { Text("Age (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    cursorColor = accent
                )
            )

            Text(
                text = "Saved only on this device as plain facts the AI can read (My Memory screen shows and lets you edit or delete them anytime).",
                color = FocusPalette.TextMuted,
                fontSize = 10.5.sp
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { saveAndContinue() },
                enabled = canContinue,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier.fillMaxWidth().height(51.dp)
            ) {
                Text("Save & Continue", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
            }
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text("Skip for now", color = FocusPalette.TextMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ProfilePickerSection(
    title: String,
    options: List<String>,
    selected: String?,
    accent: Color,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = FocusPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isSelected) accent else FocusPalette.Surface)
                        .border(
                            1.dp,
                            if (isSelected) accent else FocusPalette.Border,
                            RoundedCornerShape(999.dp)
                        )
                        .clickable { onSelect(option) }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = option,
                        color = if (isSelected) Color.White else FocusPalette.TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
            Spacer(Modifier.width(2.dp))
        }
    }
}

