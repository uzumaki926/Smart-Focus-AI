package com.smartfocusai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One shared Subject -> Chapter -> Paper Type selector screen, used by BOTH the "Test" dashboard
 * (generates & takes a brand-new paper) and the "Result" dashboard (jumps straight to the
 * already-submitted answers for that exact combination) — per product requirement these two
 * flows must look and behave identically up to the type pick.
 */
@Composable
internal fun GuruTestFlowScreen(vm: AiTutorViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        when (vm.testStep) {
            "syllabus_gate" -> TestSyllabusGateStep(vm)
            "subject" -> TestSubjectStep(vm)
            "category" -> TestCategoryStep(vm)
            "chapter" -> TestChapterStep(vm)
            "type" -> TestTypeStep(vm)
            "count" -> TestCountStep(vm)
            "taking" -> TestTakingStep(vm)
            "outcome" -> if (vm.testFlowMode == "test") TestOutcomeStep(vm) else ResultOutcomeStep(vm)
        }
    }
}

@Composable
private fun StepHeader(title: String, subtitle: String) {
    Column(modifier = Modifier.padding(bottom = 14.dp)) {
        Text(title, color = FocusPalette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        if (subtitle.isNotBlank()) {
            Text(subtitle, color = FocusPalette.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun PickerRow(label: String, accentColor: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(FocusPalette.Card, RoundedCornerShape(16.dp))
            .border(1.dp, FocusPalette.Border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(accentColor, CircleShape)
            )
            Spacer(Modifier.size(10.dp))
            Text(label, color = FocusPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun TestSyllabusGateStep(vm: AiTutorViewModel) {
    // Item 30a: shown once per Test entry when the student skipped syllabus upload during
    // onboarding and still hasn't uploaded anything since -- a nag, never a hard block, so
    // "Continue"/"Skip" both just move on to the normal subject picker either way.
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        GuruSyllabusUploadScreen(
            accent = FocusPalette.Coral,
            vm = vm,
            title = "Upload your syllabus first",
            subtitle = "Questions and marking will follow your exact uploaded syllabus once you add it here. " +
                "You can still continue without uploading -- it's optional.",
            showSkip = true,
            primaryActionLabel = "Continue to Test",
            onPrimaryAction = { vm.backToTestFlowStep("subject") },
            onSkip = { vm.backToTestFlowStep("subject") }
        )
    }
}

@Composable
private fun TestSubjectStep(vm: AiTutorViewModel) {
    val title = if (vm.testFlowMode == "test") "Take a Test" else "Result"
    val subjects = remember { vm.testSubjectOptions() }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        StepHeader(title, "Pick a subject (based on your Class ${vm.studentClassLevel()} profile)")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(subjects) { subject ->
                PickerRow(subject, FocusPalette.Coral) { vm.selectTestSubjectAndLoadChapters(subject) }
            }
        }
    }
}

@Composable
private fun TestCategoryStep(vm: AiTutorViewModel) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        StepHeader(vm.testSelectedSubject, "Pick a section")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(
                listOf(
                    "literature" to "📖 Literature (Prose & Poetry)",
                    "grammar" to "✍️ Grammar"
                )
            ) { (id, label) ->
                PickerRow(label, FocusPalette.Coral) { vm.selectTestCategory(id) }
            }
        }
    }
}

@Composable
private fun TestChapterStep(vm: AiTutorViewModel) {
    val isGrammar = vm.testSelectedCategory == "grammar"
    val noun = if (isGrammar) "topic" else "chapter"
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        val subtitle = if (vm.testSelectedCategory.isNotBlank()) "Pick a ${if (isGrammar) "grammar topic" else "chapter"}" else "Pick a chapter"
        StepHeader(vm.testSelectedSubject, subtitle)
        if (vm.syllabusKnowledgeLoading) {
            Text(
                "🔎 Learning this subject's current-year syllabus, marking scheme & paper pattern from the web in the background…",
                color = FocusPalette.TextMuted,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }
        if (vm.testChapterLoading) {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = FocusPalette.Coral)
                    Spacer(Modifier.size(10.dp))
                    Text(
                        if (isGrammar) "Loading grammar topics…" else "Loading current syllabus chapters…",
                        color = FocusPalette.TextMuted,
                        fontSize = 12.5.sp
                    )
                }
            }
            return
        }
        if (vm.testChapterOptions.isNotEmpty()) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f, fill = false)) {
                items(vm.testChapterOptions) { chapter ->
                    PickerRow(chapter, FocusPalette.Violet) { vm.selectTestChapter(chapter) }
                }
            }
            Spacer(Modifier.size(12.dp))
        }
        if (vm.testChapterError.isNotBlank()) {
            Text(vm.testChapterError, color = FocusPalette.Rose, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 10.dp))
        }
        if (vm.testChapterOptions.isEmpty()) {
            Text("Or type the $noun name:", color = FocusPalette.TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 6.dp))
            OutlinedTextField(
                value = vm.testManualChapterInput,
                onValueChange = { vm.testManualChapterInput = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(if (isGrammar) "e.g. Active and Passive Voice" else "e.g. Light — Reflection and Refraction") },
                singleLine = true
            )
            Spacer(Modifier.size(10.dp))
            Button(
                onClick = { vm.selectTestChapter(vm.testManualChapterInput) },
                enabled = vm.testManualChapterInput.isNotBlank(),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = FocusPalette.Coral)
            ) { Text("Continue") }
        }
    }
}

@Composable
private fun TestTypeStep(vm: AiTutorViewModel) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        StepHeader(vm.testSelectedChapter, "Pick a question type")
        // Result only ever has something to show for MCQ/Numerical — Long/Short/Very Short never
        // produce a graded attempt, so don't offer a dead end here.
        val types = remember {
            if (vm.testFlowMode == "result") {
                GuruTestCurriculum.resultEligibleTypesFor(vm.testSelectedSubject)
            } else {
                GuruTestCurriculum.typesFor(vm.testSelectedSubject)
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(types) { type ->
                PickerRow(type.label, FocusPalette.Emerald) { vm.selectTestType(type) }
            }
        }
    }
}

@Composable
private fun TestCountStep(vm: AiTutorViewModel) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        StepHeader(vm.testSelectedType?.label.orEmpty(), "How many questions?")
        if (vm.testGenerationError.isNotBlank()) {
            Text(vm.testGenerationError, color = FocusPalette.Rose, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 10.dp))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(GuruTestCurriculum.QUESTION_COUNT_OPTIONS) { count ->
                PickerRow("$count questions", FocusPalette.Marigold) { vm.selectTestCount(count) }
            }
        }
    }
}

@Composable
private fun TestTakingStep(vm: AiTutorViewModel) {
    if (vm.testGenerating) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = FocusPalette.Coral)
                Spacer(Modifier.size(12.dp))
                Text(
                    if (vm.testGenerationDone > 0) {
                        "Preparing your ${vm.testGenerationTarget}-question paper… ${vm.testGenerationDone}/${vm.testGenerationTarget} ready"
                    } else {
                        "Preparing your ${vm.testSelectedCount}-question paper…"
                    },
                    color = FocusPalette.TextMuted,
                    fontSize = 13.sp
                )
            }
        }
        return
    }
    val paper = vm.currentTestPaper ?: return
    val type = GuruTestType.fromId(paper.typeId)
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("${paper.subject} · ${paper.chapter}", color = FocusPalette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(6.dp))
            // A small, compact pill instead of a wide text block — keeps this header tight.
            Box(
                modifier = Modifier
                    .background(FocusPalette.Surface, RoundedCornerShape(10.dp))
                    .border(1.dp, FocusPalette.Border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    "${paper.board} · Class ${paper.classLevel} · ${type.label} · ${paper.questions.size} Qs · ${paper.totalMarks} marks",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.sp
                )
            }
        }
        HorizontalDivider(color = FocusPalette.Border)
        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(paper.questions.size) { idx ->
                val q = paper.questions[idx]
                QuestionTakingCard(index = idx + 1, question = q, type = type, vm = vm)
            }
        }
        if (vm.testGradingError.isNotBlank()) {
            Text(vm.testGradingError, color = FocusPalette.Rose, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun QuestionTakingCard(index: Int, question: GuruTestQuestion, type: GuruTestType, vm: AiTutorViewModel) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(FocusPalette.Card, RoundedCornerShape(16.dp))
            .border(1.dp, FocusPalette.Border, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        val questionText = remember(question.text) { GuruMathAndMarkdown.humanizeForPlainText(question.text) }
        Text("Q$index. $questionText  (${question.marks} mark${if (question.marks > 1) "s" else ""})",
            color = FocusPalette.TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.size(10.dp))
        if (type == GuruTestType.MCQ) {
            val selected = vm.testUserAnswers[question.id]?.toIntOrNull()
            question.options.forEachIndexed { i, rawOpt ->
                val opt = remember(rawOpt) { GuruMathAndMarkdown.humanizeForPlainText(rawOpt) }
                val isSelected = selected == i
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(
                            if (isSelected) FocusPalette.CoralWash else FocusPalette.Surface,
                            RoundedCornerShape(12.dp)
                        )
                        .border(
                            1.dp,
                            if (isSelected) FocusPalette.CoralDeep else FocusPalette.Border,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { vm.setTestAnswer(question.id, i.toString()) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val optionLetter = ('A' + i)
                    Text(
                        "$optionLetter. $opt",
                        color = if (isSelected) FocusPalette.CoralDeep else FocusPalette.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        } else if (type == GuruTestType.NUMERICAL) {
            // A single number/short working is quick enough to actually type on a phone.
            var text by remember(question.id) { mutableStateOf(vm.testUserAnswers[question.id].orEmpty()) }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    vm.setTestAnswer(question.id, it)
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Your numeric answer / working") }
            )
        }
        // Long/Short/Very Short: nobody realistically types a full written answer into a phone
        // text box, so there is no input here at all — just the question above. "Answer in chat"
        // only shows up later, per question, on the Result screen once the test is finished.
    }
}

@Composable
private fun TestOutcomeStep(vm: AiTutorViewModel) {
    val attempt = vm.currentTestAttempt ?: return
    OutcomeSummary(attempt = attempt, vm = vm)
}

@Composable
private fun ResultOutcomeStep(vm: AiTutorViewModel) {
    if (!vm.resultLookedUp) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = FocusPalette.Coral)
        }
        return
    }
    val attempt = vm.resultViewAttempt
    if (attempt == null) {
        Column(modifier = Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.size(40.dp))
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = FocusPalette.TextMuted, modifier = Modifier.size(48.dp))
            Spacer(Modifier.size(14.dp))
            Text("No Result yet for ${vm.testSelectedSubject} · ${vm.testSelectedChapter}",
                color = FocusPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Take this test first in the Test dashboard — your Result will show up here.",
                color = FocusPalette.TextMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.size(18.dp))
            Button(
                onClick = { vm.startTestFlow() },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = FocusPalette.CoralDeep)
            ) { Text("Go take the test", color = Color.White, fontWeight = FontWeight.Bold) }
        }
        return
    }
    OutcomeSummary(attempt = attempt, vm = vm)
}

@Composable
private fun OutcomeSummary(attempt: GuruTestAttempt, vm: AiTutorViewModel) {
    val percent = if (attempt.totalMarks > 0) (attempt.obtainedMarks * 100f / attempt.totalMarks) else 0f
    val correctCount = attempt.questionResults.count { it.status == "correct" }
    val wrongCount = attempt.questionResults.count { it.status == "wrong" }
    val unattemptedCount = attempt.questionResults.count { it.status == "unattempted" }
    val (message, color) = remember(percent) {
        when {
            percent >= 85f -> "Excellent work! That's genuinely top-marks performance — keep this up! 🎉" to FocusPalette.Emerald
            percent >= 60f -> "Good job! You've got a solid grip on this chapter — a bit more revision and it's perfect. 👍" to FocusPalette.Coral
            percent >= 35f -> "You're getting there. Revise the chapter once more and try again — real improvement is close! 💪" to FocusPalette.Marigold
            else -> "Don't worry — this is exactly where learning starts. Go through the chapter again and retake the test. You've got this! 🌱" to FocusPalette.Rose
        }
    }
    val dateStr = remember(attempt.takenAt) {
        SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(attempt.takenAt))
    }

    // Back to Dashboard / Retake / Delete live in the header's overflow menu now (see
    // AiTutorPage.kt) — keeps this screen a clean, full-height answer review like a chat.
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(FocusPalette.BotanicalHeroBrush, RoundedCornerShape(24.dp))
                        .padding(18.dp)
                ) {
                    Text("${attempt.subject} · ${attempt.chapter}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("${attempt.board} · Class ${attempt.classLevel} · $dateStr", color = Color.White.copy(alpha = 0.8f), fontSize = 11.5.sp)
                    Spacer(Modifier.size(14.dp))
                    Text("${attempt.obtainedMarks} / ${attempt.totalMarks}", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${"%.0f".format(percent)}% score", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                    Spacer(Modifier.size(10.dp))
                    LinearProgressIndicator(
                        progress = { (percent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                    Spacer(Modifier.size(12.dp))
                    Row {
                        StatChip("Correct", correctCount, FocusPalette.MintGlow)
                        Spacer(Modifier.size(8.dp))
                        StatChip("Wrong", wrongCount, FocusPalette.Rose)
                        Spacer(Modifier.size(8.dp))
                        StatChip("Unattempted", unattemptedCount, FocusPalette.Marigold)
                    }
                }
            }
            item {
                Text(message, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            item {
                Text("Answer Review", color = FocusPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            items(attempt.questionResults.size) { idx ->
                val r = attempt.questionResults[idx]
                ResultQuestionRow(
                    index = idx + 1,
                    result = r,
                    type = GuruTestType.fromId(attempt.typeId),
                    onAskInChat = { vm.askTestQuestionInChat(it) }
                )
            }
        }
    }
}

@Composable
private fun StatChip(label: String, count: Int, color: Color) {
    Column(
        modifier = Modifier
            .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text("$count", color = color, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 10.5.sp)
    }
}

/** MCQ/Numerical answers are one short line — safe to show right here in Result.
 * Short/Very Short/Long descriptive answers are paragraphs — keep Result clean like a chat
 * (question only) and let the student tap through to chat for the full written answer. */
private fun isShortInlineAnswerType(type: GuruTestType): Boolean =
    type == GuruTestType.MCQ || type == GuruTestType.NUMERICAL

@Composable
private fun ResultQuestionRow(
    index: Int,
    result: GuruTestQuestionResult,
    type: GuruTestType,
    onAskInChat: (String) -> Unit
) {
    val (statusLabel, statusColor) = when (result.status) {
        "correct" -> "Correct" to FocusPalette.Emerald
        "wrong" -> "Wrong" to FocusPalette.Rose
        else -> "Unattempted" to FocusPalette.Marigold
    }
    val showInline = isShortInlineAnswerType(type)
    val questionText = remember(result.questionText) { GuruMathAndMarkdown.humanizeForPlainText(result.questionText) }
    val userAnswerText = remember(result.userAnswer) { GuruMathAndMarkdown.humanizeForPlainText(result.userAnswer) }
    val correctAnswerText = remember(result.correctAnswerDisplay) { GuruMathAndMarkdown.humanizeForPlainText(result.correctAnswerDisplay) }
    val remarkText = remember(result.remark) { GuruMathAndMarkdown.humanizeForPlainText(result.remark) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(FocusPalette.Card, RoundedCornerShape(14.dp))
            .border(1.dp, FocusPalette.Border, RoundedCornerShape(14.dp))
            .padding(13.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Q$index. $questionText", color = FocusPalette.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.size(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.background(statusColor.copy(alpha = 0.16f), RoundedCornerShape(99.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(statusLabel, color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.size(8.dp))
            Text("${result.marksAwarded}/${result.marksTotal}", color = FocusPalette.TextMuted, fontSize = 11.5.sp)
        }
        if (showInline) {
            // Short, one-line answers (numbers / option letters) — fine to show right here, and
            // tappable to ask the AI to explain this question further in chat.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clickable { onAskInChat(result.questionText) }
            ) {
                if (result.userAnswer.isNotBlank()) {
                    Text("Your answer: $userAnswerText", color = FocusPalette.TextSecondary, fontSize = 12.5.sp)
                }
                if (result.correctAnswerDisplay.isNotBlank()) {
                    Text("Correct answer: $correctAnswerText", color = FocusPalette.TextSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
                if (result.remark.isNotBlank()) {
                    Text(remarkText, color = FocusPalette.TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
                if (type == GuruTestType.NUMERICAL) {
                    // The final answer alone isn't enough for a numerical — offer the full
                    // worked-out, step-by-step solution in chat too.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clickable {
                                onAskInChat(
                                    "Solve this numerical step by step, showing every step of the working and the formula used:\n${result.questionText}"
                                )
                            }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = FocusPalette.Coral, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Step-by-step answer in chat", color = FocusPalette.Coral, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            // Long/descriptive answer — keep this screen clean like a chat: just the question,
            // plus a tap-through to read the full written answer in chat.
            if (result.remark.isNotBlank()) {
                Text(remarkText, color = FocusPalette.TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clickable { onAskInChat(result.questionText) }
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = FocusPalette.Coral, modifier = Modifier.size(14.dp))
                Spacer(Modifier.size(6.dp))
                Text("Answer in chat", color = FocusPalette.Coral, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
