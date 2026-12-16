package com.smartfocusai.app

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject

/** Single interactive multiple-choice quiz question extracted from AI Tutor answers or notes. */
data class GuruMcqItem(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String = ""
)

/** Single interactive flashcard (front term/question -> back definition/answer). */
data class GuruFlashcard(
    val front: String,
    val back: String
)

/**
 * Pure, JVM-testable parser extracting interactive MCQ quizzes and tap-to-flip Flashcards
 * directly from any AI Tutor markdown response — zero extra dependencies required.
 */
internal object GuruStudyDeckParser {

    /** Prompt instructing AI Tutor to output clean, structured MCQs + Flashcards if none exist yet. */
    fun buildQuizGenerationPrompt(topicHint: String): String {
        val clean = topicHint.trim().take(160).ifBlank { "the previous topic" }
        return "Create an interactive revision set for **$clean** with **5 Multiple-Choice Questions (MCQs)**.\n" +
            "Format each question strictly like this:\n" +
            "Q1. Question text?\n" +
            "A) Option 1\n" +
            "B) Option 2\n" +
            "C) Option 3\n" +
            "D) Option 4\n" +
            "Answer: B) Short 1-line explanation\n"
    }

    /** Extracts structured A/B/C/D MCQs from Markdown AI output. */
    fun parseMcqs(markdown: String): List<GuruMcqItem> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").lines()
        val results = mutableListOf<GuruMcqItem>()

        var currentQ: String? = null
        val options = mutableListOf<String>()
        var correctIdx = -1
        var explanation = ""

        fun flush() {
            val q = currentQ?.trim().orEmpty()
            if (q.length >= 6 && options.size >= 2) {
                results.add(
                    GuruMcqItem(
                        question = stripMarkdownInline(q),
                        options = options.map { stripMarkdownInline(it) },
                        correctIndex = correctIdx.coerceIn(-1, options.lastIndex),
                        explanation = stripMarkdownInline(explanation.trim())
                    )
                )
            }
            currentQ = null
            options.clear()
            correctIdx = -1
            explanation = ""
        }

        val qStartRegex = Regex("""^(?:\*{0,2}|#{1,4}\s*)(?:Q\.?\s*\d+|\d+)[).:\-]\s+(.+)$""", RegexOption.IGNORE_CASE)
        val optRegex = Regex("""^(?:[-*]\s*)?\*{0,2}\(?([A-Da-d])[).:\]]\*{0,2}\s+(.+)$""")
        val ansRegex = Regex("""^(?:[-*]\s*)?\*{0,2}(?:Correct\s+)?(?:Ans(?:wer)?|उत्तर|सही\s*उत्तर)\*{0,2}\s*[:\-–]\s*\*{0,2}\(?([A-Da-d])\)?[).:\]]?\*{0,2}\s*(.*)$""", RegexOption.IGNORE_CASE)
        val expRegex = Regex("""^(?:[-*]\s*)?\*{0,2}(?:Explanation|Reason|Hint|व्याख्या)\*{0,2}\s*[:\-–]\s*(.+)$""", RegexOption.IGNORE_CASE)

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue

            val optMatch = optRegex.find(line)
            if (optMatch != null && currentQ != null) {
                val optText = optMatch.groupValues[2].trim()
                val isMarkedCorrect = optText.contains("✅") || optText.contains("(correct)", ignoreCase = true)
                val cleanedOpt = optText
                    .replace("✅", "")
                    .replace(Regex("""\(correct\)""", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (isMarkedCorrect) correctIdx = options.size
                options.add(cleanedOpt)
                continue
            }

            val ansMatch = ansRegex.find(line)
            if (ansMatch != null && currentQ != null && options.isNotEmpty()) {
                val letter = ansMatch.groupValues[1].uppercase()[0]
                correctIdx = (letter - 'A').coerceIn(0, options.lastIndex)
                val extra = ansMatch.groupValues[2].trim()
                if (extra.isNotBlank() && explanation.isBlank()) {
                    explanation = extra
                }
                continue
            }

            val expMatch = expRegex.find(line)
            if (expMatch != null && currentQ != null) {
                explanation = expMatch.groupValues[1].trim()
                continue
            }

            val qMatch = qStartRegex.find(line)
            if (qMatch != null) {
                // Only flush if we already accumulated options for the previous question
                if (options.size >= 2) {
                    flush()
                } else if (currentQ != null && !line.contains("?")) {
                    // Could be a numbered list heading before real MCQs
                    currentQ = qMatch.groupValues[1].trim()
                    continue
                }
                currentQ = qMatch.groupValues[1].trim()
                options.clear()
                correctIdx = -1
                explanation = ""
            }
        }
        flush()
        return results.take(20)
    }

    /**
     * Generates tap-to-flip Flashcards from any AI study reply:
     * 1) Converts parsed MCQs directly to Question -> Answer cards if present.
     * 2) Extracts `- **Term**: Definition` bold bullet pairs (and plain `- Term: Definition`).
     * 2c) Extracts a single bold key term inside an ordinary explanatory sentence/paragraph —
     *     the most common shape of a normal AI Tutor answer (bold terms in flowing prose).
     * 3) Extracts `## Heading` + first body paragraph pairs.
     * 4) Last resort: chunks a plain conversational paragraph answer (no quiz/bullet/heading
     *    structure at all) into a handful of revision cards, so "Cards" is never left empty for
     *    an ordinary doubt-clearing answer.
     */
    fun parseFlashcards(markdown: String): List<GuruFlashcard> {
        if (markdown.isBlank()) return emptyList()
        val cards = mutableListOf<GuruFlashcard>()
        val seen = HashSet<String>()

        fun addCard(front: String, back: String) {
            val f = stripMarkdownInline(front).trim()
            val b = stripMarkdownInline(back).trim()
            if (f.length >= 3 && b.length >= 6 && seen.add(f.lowercase())) {
                cards.add(GuruFlashcard(front = f.take(200), back = b.take(500)))
            }
        }

        // 1. MCQs -> Flashcards
        val mcqs = parseMcqs(markdown)
        mcqs.forEach { m ->
            if (m.correctIndex in m.options.indices) {
                val ansText = buildString {
                    append(m.options[m.correctIndex])
                    if (m.explanation.isNotBlank() &&
                        !m.explanation.equals(m.options[m.correctIndex], ignoreCase = true)
                    ) {
                        append("\n\n").append(m.explanation)
                    }
                }
                addCard(m.question, ansText)
            }
        }

        val lines = markdown.replace("\r\n", "\n").lines()

        // 2. Bold term-definition bullets (`- **Inertia**: Tendency to resist change...`)
        val boldBulletRegex = Regex("""^(?:[-*•]|\d+[).])\s+\*\*([^*]{2,90})\*\*\s*(?:[:\-–—]|->|=>)\s*(.{8,420})$""")
        for (raw in lines) {
            val m = boldBulletRegex.find(raw.trim()) ?: continue
            addCard(m.groupValues[1], m.groupValues[2])
        }

        // 2b. Plain (non-bold) "Term - definition" / "Term: definition" bullet lines — some AI
        // replies list key terms without bold markup.
        val plainTermLineRegex = Regex("""^(?:[-*•]|\d+[).])\s+([A-Za-z][A-Za-z0-9 '/\-]{1,60})\s*[:\-–—]\s+(.{8,420})$""")
        for (raw in lines) {
            val trimmed = raw.trim()
            if (boldBulletRegex.containsMatchIn(trimmed)) continue
            val m = plainTermLineRegex.find(trimmed) ?: continue
            addCard(m.groupValues[1], m.groupValues[2])
        }

        // 2c. A single bold key term inside an ordinary explanatory sentence/paragraph line, e.g.
        // "**Photosynthesis** is the process by which green plants make their own food." This is
        // the single most common shape of a normal AI Tutor answer (bold key terms in flowing
        // prose, not bullet lists) — without this rule most everyday answers produced zero
        // flashcards and the "Cards" button looked broken even though nothing was wrong with it.
        val singleBoldRegex = Regex("""\*\*([^*]{2,70})\*\*""")
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("|") || line.startsWith("```")) continue
            val matches = singleBoldRegex.findAll(line).toList()
            if (matches.size == 1 && line.length in 20..420) {
                addCard(matches[0].groupValues[1], line)
            }
        }

        // 3. Markdown headings (`## Heading` -> following explanation lines)
        if (cards.size < 4) {
            var activeHeading: String? = null
            val bodyBuf = StringBuilder()
            fun flushHeading() {
                val h = activeHeading?.trim().orEmpty()
                val body = bodyBuf.toString().trim()
                if (h.length >= 3 && body.length >= 16) {
                    addCard(h, body.take(420))
                }
                activeHeading = null
                bodyBuf.clear()
            }
            for (raw in lines) {
                val line = raw.trim()
                val hm = Regex("""^#{1,4}\s+(.+)$""").find(line)
                if (hm != null) {
                    flushHeading()
                    val headingText = hm.groupValues[1].trim()
                    if (!headingText.contains("video", ignoreCase = true) &&
                        !headingText.contains("source", ignoreCase = true)
                    ) {
                        activeHeading = headingText
                    }
                } else if (activeHeading != null && line.isNotEmpty() && !line.startsWith("```") && bodyBuf.length < 400) {
                    if (bodyBuf.isNotEmpty()) bodyBuf.append(" ")
                    bodyBuf.append(line.removePrefix("- ").removePrefix("* "))
                }
            }
            flushHeading()
        }

        // 4. Last-resort paragraph/sentence chunking: a plain conversational answer with no
        // quiz/bullet/bold/heading structure at all (the most common reply shape for a direct
        // doubt) would otherwise leave "Cards" permanently empty. Chunk it into readable pieces
        // instead so there is always something useful to revise from.
        if (cards.size < 3) {
            var paragraphs = markdown.replace("\r\n", "\n")
                .split(Regex("\n\\s*\n"))
                .map { it.trim() }
                .filter { p -> p.isNotBlank() && !p.startsWith("#") && !p.startsWith("```") && !p.startsWith("|") }

            paragraphs = if (paragraphs.size <= 1) {
                // No blank-line paragraph breaks at all (one continuous block) — fall back to
                // grouping sentences into readable ~250-char chunks.
                val flatPlain = stripMarkdownInline(markdown.replace("\n", " ")).replace(Regex("\\s+"), " ").trim()
                val sentences = flatPlain.split(Regex("(?<=[.?!])\\s+")).filter { it.isNotBlank() }
                val chunks = mutableListOf<String>()
                val buf = StringBuilder()
                for (s in sentences) {
                    if (buf.isNotEmpty() && buf.length + s.length > 260) {
                        chunks.add(buf.toString().trim())
                        buf.clear()
                    }
                    if (buf.isNotEmpty()) buf.append(" ")
                    buf.append(s)
                }
                if (buf.isNotEmpty()) chunks.add(buf.toString().trim())
                chunks.filter { it.length in 40..480 }
            } else {
                paragraphs.filter { it.length in 40..480 }
            }

            for (raw in paragraphs) {
                if (cards.size >= 20) break
                val singleLine = raw.replace(Regex("\\s+"), " ").trim()
                val plainPreview = stripMarkdownInline(singleLine)
                val firstClause = plainPreview.substringBefore(". ").substringBefore(":").trim()
                val front = if (firstClause.length in 3..70) firstClause else plainPreview.take(60)
                addCard(front, singleLine)
            }
        }

        return cards.take(20)
    }

    private fun stripMarkdownInline(raw: String): String =
        raw.replace(Regex("""\*\*(.+?)\*\*"""), "$1")
            .replace(Regex("""__(.+?)__"""), "$1")
            .replace(Regex("""`([^`]+)`"""), "$1")
            .replace(Regex("""\[([^]]+)]\([^)]+\)"""), "$1")
            .replace(Regex("""\s+"""), " ")
            .trim()
}

/**
 * Pure, safe local JSON backup & restore utility (NEVER exports secret API keys!).
 * Allows students to back up & restore all AI Tutor chats and Routine tasks in 1 tap
 * without setting up Google Cloud Console OAuth credentials.
 */
internal object SmartFocusLocalBackup {
    private const val BACKUP_FORMAT_VERSION = 1

    fun buildBackupJson(
        chats: List<GuruChat>,
        routineTasks: List<RoutineTask>,
        exportedAtMs: Long = System.currentTimeMillis()
    ): String {
        val root = JSONObject()
        root.put("app", "SmartFocusAI")
        root.put("version", BACKUP_FORMAT_VERSION)
        root.put("exportedAtMs", exportedAtMs)
        root.put("note", "API keys are intentionally excluded for security.")
        root.put("chats", JSONArray(AiTutorStorage.serializeChatsJson(chats)))

        val tasksArr = JSONArray()
        routineTasks.forEach { t ->
            tasksArr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("section", t.section)
                    .put("timeLabel", t.timeLabel)
                    .put("title", t.title)
                    .put("durationMinutes", t.durationMinutes)
                    .put("done", t.done)
                    .put("reminderEnabled", t.reminderEnabled)
                    .put("dateKey", t.dateKey)
            )
        }
        root.put("routineTasks", tasksArr)
        return root.toString(2)
    }

    data class ParsedBackup(
        val chats: List<GuruChat>,
        val routineTasks: List<RoutineTask>
    )

    fun parseBackupJson(rawJson: String): Result<ParsedBackup> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "Backup file is empty." }

        // Support legacy raw chat array backups as well
        if (trimmed.startsWith("[")) {
            val chats = AiTutorStorage.parseChatsJson(trimmed)
            return@runCatching ParsedBackup(chats = chats, routineTasks = emptyList())
        }

        val root = JSONObject(trimmed)
        val chatsArr = root.optJSONArray("chats")
        val chats = if (chatsArr != null) {
            AiTutorStorage.parseChatsJson(chatsArr.toString())
        } else {
            emptyList()
        }

        val tasks = mutableListOf<RoutineTask>()
        val tArr = root.optJSONArray("routineTasks")
        if (tArr != null) {
            for (i in 0 until tArr.length()) {
                val obj = tArr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                if (title.isEmpty()) continue
                tasks.add(
                    RoutineTask(
                        id = obj.optString("id").takeIf { it.isNotBlank() }
                            ?: "restored_${System.currentTimeMillis()}_$i",
                        section = obj.optString("section", "Morning").ifBlank { "Morning" },
                        timeLabel = obj.optString("timeLabel", "08:00 AM").ifBlank { "08:00 AM" },
                        title = title,
                        durationMinutes = obj.optInt("durationMinutes", 30).coerceIn(5, 360),
                        done = obj.optBoolean("done", false),
                        reminderEnabled = obj.optBoolean("reminderEnabled", false),
                        dateKey = obj.optString("dateKey", "")
                    )
                )
            }
        }
        ParsedBackup(chats = chats, routineTasks = tasks)
    }

    fun exportFromDevice(context: Context, chats: List<GuruChat>): String {
        val tasks = loadSavedRoutineTasks(context)
        return buildBackupJson(chats = chats, routineTasks = tasks)
    }
}

/**
 * Interactive Botanical Studio dialog for practicing MCQ Quizzes and Tap-to-Flip Flashcards
 * directly from any AI Tutor explanation.
 */
@Composable
internal fun InteractiveStudyDeckDialog(
    sourceMarkdown: String,
    topicHint: String,
    onDismiss: () -> Unit,
    onAskAiForQuiz: (String) -> Unit,
    initialTab: String? = null
) {
    val context = LocalContext.current
    val notebookPrefs = remember(context) { GuruMistakeNotebook.prefs(context) }
    var mistakes by remember { mutableStateOf(GuruMistakeNotebook.load(notebookPrefs)) }
    val mcqs = remember(sourceMarkdown) { GuruStudyDeckParser.parseMcqs(sourceMarkdown) }
    val cards = remember(sourceMarkdown) { GuruStudyDeckParser.parseFlashcards(sourceMarkdown) }
    var activeTab by remember(mcqs, cards) {
        mutableStateOf(initialTab ?: if (mcqs.isNotEmpty()) "quiz" else "cards")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = FocusPalette.Card,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, FocusPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 640.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(FocusPalette.BotanicalHeroBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        // Decorative — the "Study Deck" title text beside it is the accessible name.
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = FocusPalette.Marigold, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Study Deck",
                            color = FocusPalette.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${mcqs.size} MCQs · ${cards.size} Flashcards ready",
                            color = FocusPalette.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close study deck", tint = FocusPalette.TextSecondary)
                    }
                }

                // Mode switcher pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudyDeckTabPill(
                        label = "Flashcards (${cards.size})",
                        selected = activeTab == "cards",
                        modifier = Modifier.weight(1f),
                        onClick = { activeTab = "cards" }
                    )
                    StudyDeckTabPill(
                        label = "MCQ (${mcqs.size})",
                        selected = activeTab == "quiz",
                        modifier = Modifier.weight(1f),
                        onClick = { activeTab = "quiz" }
                    )
                    StudyDeckTabPill(
                        label = "Mistakes (${mistakes.size})",
                        selected = activeTab == "mistakes",
                        modifier = Modifier.weight(1f),
                        onClick = { mistakes = GuruMistakeNotebook.load(notebookPrefs); activeTab = "mistakes" }
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeTab == "cards") {
                        if (cards.isEmpty()) {
                            EmptyDeckNotice(
                                message = "No structured key points or terms were found in this reply. Ask the AI for practice MCQs + Flashcards in one tap!",
                                buttonLabel = "Generate 5 MCQs & Cards",
                                onAction = {
                                    onDismiss()
                                    onAskAiForQuiz(GuruStudyDeckParser.buildQuizGenerationPrompt(topicHint))
                                }
                            )
                        } else {
                            FlashcardDeckBody(cards = cards)
                        }
                    } else if (activeTab == "mistakes") {
                        MistakeNotebookBody(
                            entries = mistakes,
                            onReview = { id -> GuruMistakeNotebook.markReviewed(notebookPrefs, id); mistakes = GuruMistakeNotebook.load(notebookPrefs) },
                            onMaster = { id, mastered -> GuruMistakeNotebook.setMastered(notebookPrefs, id, mastered); mistakes = GuruMistakeNotebook.load(notebookPrefs) },
                            onDelete = { id -> GuruMistakeNotebook.delete(notebookPrefs, id); mistakes = GuruMistakeNotebook.load(notebookPrefs) },
                            onIncorrect = { mistake, picked ->
                                GuruMistakeNotebook.recordWrong(
                                    notebookPrefs, mistake.topic,
                                    GuruMcqItem(mistake.question, mistake.options, mistake.correctIndex, mistake.explanation), picked
                                )
                                mistakes = GuruMistakeNotebook.load(notebookPrefs)
                            }
                        )
                    } else {
                        if (mcqs.isEmpty()) {
                            EmptyDeckNotice(
                                message = "This message has no A/B/C/D quiz questions. Generate an interactive 5-question quiz on this topic from the AI in one tap!",
                                buttonLabel = "Generate 5-MCQ Quiz",
                                onAction = {
                                    onDismiss()
                                    onAskAiForQuiz(GuruStudyDeckParser.buildQuizGenerationPrompt(topicHint))
                                }
                            )
                        } else {
                            McqQuizBody(mcqs = mcqs, onIncorrect = { _, item, picked ->
                                GuruMistakeNotebook.recordWrong(notebookPrefs, topicHint, item, picked)
                                mistakes = GuruMistakeNotebook.load(notebookPrefs)
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyDeckTabPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) FocusPalette.Coral else FocusPalette.Surface,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, if (selected) FocusPalette.Coral else FocusPalette.Border),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else FocusPalette.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        )
    }
}

@Composable
private fun EmptyDeckNotice(
    message: String,
    buttonLabel: String,
    onAction: () -> Unit
) {
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = message,
                color = FocusPalette.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Coral, contentColor = Color.White)
            ) {
                Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(buttonLabel, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun FlashcardDeckBody(cards: List<GuruFlashcard>) {
    var index by remember(cards) { mutableIntStateOf(0) }
    var flipped by remember(cards) { mutableStateOf(false) }
    val mastered = remember(cards) { mutableStateMapOf<Int, Boolean>() }
    var retryQueue by remember(cards) { mutableStateOf<List<Int>?>(null) }
    val order = retryQueue ?: cards.indices.toList()
    val safeIdx = index.coerceIn(0, order.lastIndex)
    val originalIdx = order[safeIdx]
    val card = cards[originalIdx]
    val masteredCount = mastered.values.count { it }

    LinearProgressIndicator(
        progress = { (safeIdx + 1).toFloat() / order.size.toFloat() },
        color = FocusPalette.Coral,
        trackColor = FocusPalette.Surface,
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(999.dp))
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("${if (retryQueue != null) "Retry" else "Card"} ${safeIdx + 1} of ${order.size}", color = FocusPalette.TextMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        Text("Mastered: $masteredCount / ${cards.size}", color = FocusPalette.Emerald, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }

    Surface(
        color = if (flipped) FocusPalette.CoralWash else FocusPalette.Surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, if (flipped) FocusPalette.Coral else FocusPalette.BorderStrong),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 190.dp)
            .clickable { flipped = !flipped }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = if (flipped) FocusPalette.Coral else FocusPalette.Marigold,
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = if (flipped) "ANSWER · TAP TO FLIP" else "CONCEPT · TAP TO REVEAL",
                    color = if (flipped) Color.White else FocusPalette.Ink,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            val displayText = remember(card, flipped) {
                GuruMathAndMarkdown.humanizeForPlainText(if (flipped) card.back else card.front)
            }
            Text(
                text = displayText,
                color = FocusPalette.TextPrimary,
                fontSize = if (flipped) 14.sp else 17.sp,
                fontWeight = if (flipped) FontWeight.Medium else FontWeight.ExtraBold,
                lineHeight = if (flipped) 21.sp else 24.sp,
                textAlign = TextAlign.Center
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = {
                mastered[originalIdx] = false
                flipped = false
                index = (safeIdx + 1) % order.size
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text("Missed It", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = FocusPalette.TextSecondary)
        }
        Button(
            onClick = {
                mastered[originalIdx] = true
                flipped = false
                index = (safeIdx + 1) % order.size
            },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Coral, contentColor = Color.White),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.Check, null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Got It ✓", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }

    val missedIndices = mastered.filterValues { !it }.keys.sorted()
    if (missedIndices.isNotEmpty() || retryQueue != null) {
        OutlinedButton(onClick = {
            retryQueue = if (retryQueue == null) missedIndices else null
            index = 0
            flipped = false
        }, modifier = Modifier.fillMaxWidth()) {
            Text(if (retryQueue == null) "Retry Missed (${missedIndices.size})" else "All Cards",
                color = FocusPalette.Coral, fontSize = 12.sp)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        OutlinedButton(
            onClick = {
                flipped = false
                index = if (safeIdx > 0) safeIdx - 1 else order.lastIndex
            },
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Prev", fontSize = 12.sp, color = FocusPalette.TextPrimary)
        }
        OutlinedButton(
            onClick = {
                flipped = false
                index = (safeIdx + 1) % order.size
            },
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Next", fontSize = 12.sp, color = FocusPalette.TextPrimary)
        }
    }
}

@Composable
private fun McqQuizBody(mcqs: List<GuruMcqItem>, onIncorrect: (Int, GuruMcqItem, Int) -> Unit = { _, _, _ -> }) {
    val selected = remember(mcqs) { mutableStateMapOf<Int, Int>() }
    val gradableCount = mcqs.count { it.correctIndex >= 0 }
    val score = mcqs.indices.count { i ->
        val c = mcqs[i].correctIndex
        c >= 0 && selected[i] == c
    }

    if (selected.size == mcqs.size && gradableCount > 0) {
        Surface(
            color = FocusPalette.CoralWash,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, FocusPalette.Coral),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Score: $score / $gradableCount",
                        color = FocusPalette.Coral,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (score * 100 / gradableCount >= 80) "Great revision!" else "Review the answers you got wrong once.",
                        color = FocusPalette.TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
                OutlinedButton(
                    onClick = { selected.clear() },
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(14.dp), tint = FocusPalette.Coral)
                    Spacer(Modifier.width(4.dp))
                    Text("Retry", fontSize = 11.5.sp, color = FocusPalette.Coral)
                }
            }
        }
    }

    mcqs.forEachIndexed { qIdx, item ->
        val picked = selected[qIdx]
        Surface(
            color = FocusPalette.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, FocusPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                val questionText = remember(item.question) { GuruMathAndMarkdown.humanizeForPlainText(item.question) }
                Text(
                    text = "Q${qIdx + 1}. $questionText",
                    color = FocusPalette.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 19.sp
                )
                item.options.forEachIndexed { oIdx, rawOptText ->
                    val optText = remember(rawOptText) { GuruMathAndMarkdown.humanizeForPlainText(rawOptText) }
                    val letter = ('A' + oIdx)
                    val isPicked = picked == oIdx
                    val isCorrect = item.correctIndex == oIdx
                    val revealed = picked != null
                    val bg = when {
                        revealed && isCorrect -> FocusPalette.Emerald.copy(alpha = 0.18f)
                        revealed && isPicked && !isCorrect && item.correctIndex >= 0 -> FocusPalette.Rose.copy(alpha = 0.16f)
                        isPicked -> FocusPalette.CoralWash
                        else -> FocusPalette.Card
                    }
                    val border = when {
                        revealed && isCorrect -> FocusPalette.Emerald
                        revealed && isPicked && !isCorrect && item.correctIndex >= 0 -> FocusPalette.Rose
                        isPicked -> FocusPalette.Coral
                        else -> FocusPalette.Border
                    }
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = picked == null) {
                                selected[qIdx] = oIdx
                                if (item.correctIndex in item.options.indices && oIdx != item.correctIndex) onIncorrect(qIdx, item, oIdx)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "$letter)",
                                color = if (revealed && isCorrect) FocusPalette.Emerald else FocusPalette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = optText,
                                color = FocusPalette.TextPrimary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (picked != null && item.explanation.isNotBlank()) {
                    val explanationText = remember(item.explanation) { GuruMathAndMarkdown.humanizeForPlainText(item.explanation) }
                    Text(
                        text = "Tip: $explanationText",
                        color = FocusPalette.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}


@Composable
private fun MistakeNotebookBody(
    entries: List<GuruMistake>,
    onReview: (String) -> Unit,
    onMaster: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onIncorrect: (GuruMistake, Int) -> Unit
) {
    var practicing by remember { mutableStateOf(false) }
    var practiceEntries by remember { mutableStateOf<List<GuruMistake>>(emptyList()) }
    if (entries.isEmpty()) {
        Text("Wrong MCQ answers will appear here on this device. Nothing is uploaded by the notebook.",
            color = FocusPalette.TextMuted, fontSize = 13.sp, lineHeight = 19.sp)
        return
    }
    val unmastered = entries.filterNot { it.mastered }
    OutlinedButton(onClick = {
        if (!practicing) practiceEntries = unmastered
        practicing = !practicing
    }, modifier = Modifier.fillMaxWidth()) {
        Text(if (practicing) "Back to notebook" else "Practice unmastered (${unmastered.size})", color = FocusPalette.Coral)
    }
    if (practicing) {
        if (practiceEntries.isEmpty()) Text("No unmastered mistakes yet.", color = FocusPalette.TextMuted, fontSize = 12.sp)
        else McqQuizBody(
            practiceEntries.map { GuruMcqItem(it.question, it.options, it.correctIndex, it.explanation) },
            onIncorrect = { index, _, picked -> onIncorrect(practiceEntries[index], picked) }
        )
        return
    }
    val now = System.currentTimeMillis()
    entries.forEach { item ->
        Surface(color = FocusPalette.Surface, shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, FocusPalette.Border), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(GuruMathAndMarkdown.humanizeForPlainText(item.question), color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                if (item.topic.isNotBlank()) Text(item.topic, color = FocusPalette.TextMuted, fontSize = 10.5.sp, maxLines = 1)
                Text("Answer: ${GuruMathAndMarkdown.humanizeForPlainText(item.options[item.correctIndex])}", color = FocusPalette.Emerald, fontSize = 12.sp)
                if (item.explanation.isNotBlank()) Text(GuruMathAndMarkdown.humanizeForPlainText(item.explanation), color = FocusPalette.TextSecondary, fontSize = 12.sp)
                val due = if (item.mastered) "Mastered" else if (item.nextReviewAt <= now) "Due for review" else "Review scheduled"
                Text("$due · missed ${item.missedCount} time(s)", color = FocusPalette.TextMuted, fontSize = 10.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("Reviewed", color = FocusPalette.Coral, fontSize = 11.sp,
                        modifier = Modifier.clickable { onReview(item.id) }.padding(5.dp))
                    Text(if (item.mastered) "Unmark" else "Mastered", color = FocusPalette.Emerald, fontSize = 11.sp,
                        modifier = Modifier.clickable { onMaster(item.id, !item.mastered) }.padding(5.dp))
                    Text("Delete", color = FocusPalette.Rose, fontSize = 11.sp,
                        modifier = Modifier.clickable { onDelete(item.id) }.padding(5.dp))
                }
            }
        }
    }
}
