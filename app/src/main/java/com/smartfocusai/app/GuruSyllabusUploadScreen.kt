package com.smartfocusai.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Item 30a: lets the student upload their OWN syllabus — one per subject, plus an "Other Exam"
 * box for competitive exams (JEE/NEET/NDA, etc.) whose syllabus is hard to find in one place.
 * Reused in three places: (1) right after profile onboarding (fully skippable), (2) a "Manage
 * syllabus" entry point reachable any time afterwards to change/replace an upload, and (3) the
 * "Upload your syllabus first" gate shown when entering Test if nothing was uploaded earlier.
 */
@Composable
fun GuruSyllabusUploadScreen(
    accent: Color,
    vm: AiTutorViewModel,
    title: String,
    subtitle: String,
    showSkip: Boolean,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    onSkip: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf(0) } // bumped to force re-read of uploads after a change
    val uploads = remember(version) { GuruUploadedSyllabus.loadAll(context) }
    val subjects = remember { vm.testSubjectOptions() }
    val board = remember { vm.studentBoard() }
    val classLevel = remember { vm.studentClassLevel() }
    val syllabusLink = remember(board, classLevel) { GuruUploadedSyllabus.officialSyllabusLink(board, classLevel) }

    var busyKey by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf("") }
    var pendingTargetKey by remember { mutableStateOf("") }
    var pendingIsExam by remember { mutableStateOf(false) }

    fun ingest(uri: Uri, targetKey: String, isExam: Boolean) {
        busyKey = targetKey
        errorText = ""
        scope.launch {
            try {
                val (fileName, text) = withContext(Dispatchers.IO) {
                    val name = getGuruDocumentName(context, uri)
                    val mime = context.contentResolver.getType(uri).orEmpty()
                    val file = saveGuruDocument(context, uri)
                    val extracted = try {
                        extractGuruDocumentText(context, file, mime)
                    } finally {
                        file.delete() // only the extracted text is kept long-term, not the raw file
                    }
                    name to extracted
                }
                GuruUploadedSyllabus.save(context, targetKey, isExam, fileName, text)
                version++
            } catch (e: Exception) {
                errorText = e.message ?: "Could not read that file. Try a PDF, DOCX, or TXT file."
            } finally {
                busyKey = null
            }
        }
    }

    val documentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && pendingTargetKey.isNotBlank()) {
            ingest(uri, pendingTargetKey, pendingIsExam)
        }
    }

    var examName by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(vertical = 4.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(accent.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                    .padding(16.dp)
            ) {
                Column {
                    Text(title, color = FocusPalette.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.size(6.dp))
                    Text(subtitle, color = FocusPalette.TextSecondary, fontSize = 13.sp)
                }
            }

            // Direct official syllabus link for the student's own board, surfaced right here so
            // they can go find/download the real document before coming back to upload it.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(FocusPalette.Card, RoundedCornerShape(14.dp))
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(14.dp))
                    .clickable { uriHandler.openUri(syllabusLink) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Link, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("$board official syllabus", color = FocusPalette.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Tap to find/download it (last year's is fine if this year's isn't out yet)",
                        color = FocusPalette.TextMuted, fontSize = 11.5.sp
                    )
                }
            }

            if (errorText.isNotBlank()) {
                Text(errorText, color = FocusPalette.Rose, fontSize = 12.5.sp)
            }

            Text("Your subjects", color = FocusPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            subjects.forEach { subject ->
                // Must also check !isExam -- a same-named "Other Exam" upload (different kind of
                // slot entirely) must never make an unrelated board-subject row show as uploaded.
                val existing = uploads.firstOrNull { it.key == GuruUploadedSyllabus.normalizeKey(subject) && !it.isExam }
                SyllabusSlotRow(
                    label = subject,
                    existing = existing,
                    busy = busyKey == GuruUploadedSyllabus.normalizeKey(subject),
                    accent = accent,
                    onUpload = {
                        pendingTargetKey = subject
                        pendingIsExam = false
                        documentLauncher.launch(arrayOf("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain"))
                    },
                    onRemove = { GuruUploadedSyllabus.remove(context, subject); version++ }
                )
            }

            Spacer(Modifier.size(4.dp))
            Text("Preparing for a competitive exam instead?", color = FocusPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                "JEE, NEET, NDA and similar exams don't always have one easy syllabus page — type the exam name, " +
                    "we'll help you find the official syllabus link, then upload it below.",
                color = FocusPalette.TextMuted, fontSize = 12.sp
            )
            OutlinedTextField(
                value = examName,
                onValueChange = { examName = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("e.g. JEE Main, NEET, NDA") },
                singleLine = true,
                keyboardOptions = KeyboardOptions.Default,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent)
            )
            if (examName.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clickable { uriHandler.openUri(GuruUploadedSyllabus.examSyllabusSearchLink(examName)) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Find ${examName.trim()} official syllabus link", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                val existingExam = uploads.firstOrNull { it.key == GuruUploadedSyllabus.normalizeKey(examName) && it.isExam }
                SyllabusSlotRow(
                    label = examName.trim(),
                    existing = existingExam,
                    busy = busyKey == GuruUploadedSyllabus.normalizeKey(examName),
                    accent = accent,
                    onUpload = {
                        pendingTargetKey = examName.trim()
                        pendingIsExam = true
                        documentLauncher.launch(arrayOf("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain"))
                    },
                    onRemove = { GuruUploadedSyllabus.remove(context, examName, isExam = true); version++ }
                )
            }
        }

        Column(modifier = Modifier.padding(top = 10.dp)) {
            Button(
                onClick = onPrimaryAction,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = accent)
            ) {
                Text(primaryActionLabel, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            if (showSkip && onSkip != null) {
                TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                    Text("Skip for now", color = FocusPalette.TextMuted, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SyllabusSlotRow(
    label: String,
    existing: GuruSyllabusUpload?,
    busy: Boolean,
    accent: Color,
    onUpload: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(FocusPalette.Card, RoundedCornerShape(14.dp))
            .border(1.dp, if (existing != null) FocusPalette.Emerald.copy(alpha = 0.4f) else FocusPalette.Border, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (existing != null) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = FocusPalette.Emerald, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = FocusPalette.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            if (existing != null) {
                val dateStr = remember(existing.uploadedAt) {
                    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(existing.uploadedAt))
                }
                Text("${existing.fileName} · uploaded $dateStr", color = FocusPalette.TextMuted, fontSize = 11.sp)
            } else {
                Text("Not uploaded yet", color = FocusPalette.TextMuted, fontSize = 11.sp)
            }
        }
        if (busy) {
            CircularProgressIndicator(color = accent, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            TextButton(onClick = onUpload) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.size(4.dp))
                Text(if (existing != null) "Replace" else "Upload", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
            if (existing != null) {
                TextButton(onClick = onRemove) {
                    Text("Remove", color = FocusPalette.Rose, fontSize = 12.5.sp)
                }
            }
        }
    }
}
