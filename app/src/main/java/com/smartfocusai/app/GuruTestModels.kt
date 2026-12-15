package com.smartfocusai.app

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One question style the Test Dashboard can generate / grade. */
internal enum class GuruTestType(val id: String, val label: String) {
    MCQ("mcq", "MCQ"),
    VERY_SHORT("very_short", "Very Short Answer"),
    SHORT("short", "Short Answer"),
    LONG("long", "Long / Descriptive Answer"),
    NUMERICAL("numerical", "Numerical");

    companion object {
        fun fromId(id: String): GuruTestType = entries.firstOrNull { it.id == id } ?: MCQ
    }
}

internal data class GuruTestQuestion(
    val id: String,
    val text: String,
    val options: List<String> = emptyList(),
    val correctOptionIndex: Int = -1,
    val referenceAnswer: String = "",
    val marks: Int = 1
)

internal data class GuruTestPaper(
    val id: String,
    val subject: String,
    val chapter: String,
    val typeId: String,
    val board: String,
    val classLevel: String,
    val questions: List<GuruTestQuestion>,
    val createdAt: Long = System.currentTimeMillis()
) {
    val totalMarks: Int get() = questions.sumOf { it.marks }
}

internal data class GuruTestQuestionResult(
    val questionId: String,
    val questionText: String,
    val options: List<String>,
    val correctAnswerDisplay: String,
    val userAnswer: String,
    val marksAwarded: Int,
    val marksTotal: Int,
    val status: String, // "correct" | "wrong" | "unattempted"
    val remark: String = ""
)

internal data class GuruTestAttempt(
    val id: String,
    val subject: String,
    val chapter: String,
    val typeId: String,
    val board: String,
    val classLevel: String,
    val takenAt: Long,
    val totalMarks: Int,
    val obtainedMarks: Int,
    val questionResults: List<GuruTestQuestionResult>
)

/** Static, instant (no network) subject lists per class/stream, plus which subjects carry numericals. */
internal object GuruTestCurriculum {

    val QUESTION_COUNT_OPTIONS = listOf(10, 20, 25, 30, 50, 70, 100)

    private val NUMERICAL_SUBJECTS = setOf(
        "Mathematics", "Physics", "Chemistry", "Science", "Accountancy", "Economics"
    )

    /** Subjects that have both literature/prose-poem chapters AND a separate Grammar section. */
    private val LANGUAGE_SUBJECTS = setOf("English", "Hindi")

    fun subjectsFor(classLevel: String?, stream: String?): List<String> {
        val cls = classLevel?.trim()?.toIntOrNull()
        return when {
            cls == null -> listOf("Mathematics", "Science", "English", "Social Science", "Hindi")
            cls <= 5 -> listOf("Mathematics", "English", "Hindi", "Environmental Studies")
            cls in 6..10 -> listOf("Mathematics", "Science", "Social Science", "English", "Hindi")
            // Hindi stays compulsory for most boards (e.g. UP Board) right through Class 11-12,
            // so it must be offered in every stream here, not just up to Class 10.
            cls in 11..12 -> when (stream?.trim()?.lowercase()) {
                "commerce" -> listOf("Accountancy", "Business Studies", "Economics", "English", "Hindi", "Mathematics")
                "arts" -> listOf("History", "Political Science", "Geography", "Economics", "English", "Hindi")
                else -> listOf("Physics", "Chemistry", "Mathematics", "Biology", "English", "Hindi")
            }
            else -> listOf("Mathematics", "Science", "English", "Hindi")
        }
    }

    fun typesFor(subject: String): List<GuruTestType> {
        val all = GuruTestType.entries
        return if (subject in NUMERICAL_SUBJECTS) all else all.filter { it != GuruTestType.NUMERICAL }
    }

    fun isLanguageSubject(subject: String): Boolean = subject.trim() in LANGUAGE_SUBJECTS

    /** MCQ (tap an option) and Numerical (type one number) are quick enough to actually answer and
     * grade on a phone. Very Short / Short / Long descriptive answers are not — realistically no
     * student types a full written answer into a mobile text box, so those skip typing/grading
     * entirely: just the question is shown, with the real answer available in chat instead. */
    fun needsTypedSubmission(type: GuruTestType): Boolean = type == GuruTestType.MCQ || type == GuruTestType.NUMERICAL

    /** Only MCQ/Numerical ever produce a graded attempt, so only those make sense to offer under
     * the Result dashboard — Long/Short/Very Short never create a Result to look up. */
    fun resultEligibleTypesFor(subject: String): List<GuruTestType> = typesFor(subject).filter { needsTypedSubmission(it) }

    fun defaultMarksFor(type: GuruTestType): Int = when (type) {
        GuruTestType.MCQ -> 1
        GuruTestType.VERY_SHORT -> 1
        GuruTestType.SHORT -> 2
        GuruTestType.LONG -> 5
        GuruTestType.NUMERICAL -> 3
    }
}

/** Builds the exact instructions sent to the AI to generate one test paper or grade one attempt. */
internal object GuruTestPrompts {

    fun buildGenerationPrompt(
        subject: String,
        chapter: String,
        type: GuruTestType,
        count: Int,
        board: String,
        classLevel: String,
        medium: String,
        avoidRepeatingQuestions: List<String>,
        syllabusContext: String = "",
        paperStructureContext: String = "",
        uploadedSyllabusContext: String = ""
    ): String {
        val typeInstruction = when (type) {
            GuruTestType.MCQ -> "multiple-choice questions, each with exactly 4 options and exactly one correct option"
            GuruTestType.VERY_SHORT -> "very short answer questions (one-line answers, 1 mark each)"
            GuruTestType.SHORT -> "short answer questions (2-3 marks each, a few lines)"
            GuruTestType.LONG -> "long / descriptive answer questions (5 marks each, detailed answers)"
            GuruTestType.NUMERICAL -> "numerical problems that end in one clear final numeric answer"
        }
        val schema = if (type == GuruTestType.MCQ) {
            """Each item must look like {"q": "question text", "options": ["A","B","C","D"], "correct": 0, "marks": 1} where "correct" is the 0-based index of the right option."""
        } else {
            """Each item must look like {"q": "question text", "answer": "a concise correct/model answer used only for grading reference", "marks": ${GuruTestCurriculum.defaultMarksFor(type)}}."""
        }
        val avoidBlock = if (avoidRepeatingQuestions.isNotEmpty()) {
            "\nThe student already attempted these questions on this chapter before — do not repeat them unless a question is genuinely important enough that real exams ask it again and again:\n" +
                avoidRepeatingQuestions.joinToString("\n") { "- $it" }
        } else ""
        val syllabusBlock = if (syllabusContext.isNotBlank()) {
            "\nReal current-year ($board) syllabus for this subject (from web search) — stay within these topics: $syllabusContext"
        } else ""
        val structureBlock = if (paperStructureContext.isNotBlank()) {
            "\nReal $board exam paper structure (from web search) — match this question style/weightage where relevant: $paperStructureContext"
        } else ""
        // Item 30a: a syllabus the student uploaded themselves is ground truth and overrides the
        // web-searched context above — question topics/pattern must follow it exactly.
        val uploadedBlock = if (uploadedSyllabusContext.isNotBlank()) {
            "\nThe student uploaded their OWN official syllabus document for this subject — it is the single source of truth and OVERRIDES any other syllabus/pattern assumption above. Every question must strictly match the topics, depth and question pattern described in it:\n$uploadedSyllabusContext"
        } else ""
        // Physics/Chemistry/Maths/Biology lean heavily on exact notation (equations, chemical
        // formulas, units, Greek letters, matrices) — a question that drops this into plain ASCII
        // text instead of real notation becomes genuinely unreadable (e.g. "H2O" vs "H_2O", a
        // garbled run of numbers instead of an actual matrix). Spell out exactly how to write it.
        val notationBlock = if (subject.trim() in setOf("Physics", "Chemistry", "Mathematics", "Biology", "Science")) {
            "\nWrite every equation, formula, chemical reaction and unit exactly the way it is printed in the real textbook, using proper LaTeX so it renders correctly — not plain ASCII approximations: " +
                "wrap inline math in single \$...\$ and standalone/important equations in \$\$...\$\$; " +
                "use real subscripts/superscripts, e.g. H_2O, CO_2, x^2, v_0 (never plain H2O or x2 as bare text); " +
                "use proper Greek letters and symbols, e.g. \\theta, \\pi, \\alpha, \\Delta, \\omega, \\rightarrow, \\rightleftharpoons, °C, Ω, µ; " +
                "write a chemical equation as a real balanced equation with \\rightarrow or \\rightleftharpoons between reactants and products, e.g. \$2H_2 + O_2 \\rightarrow 2H_2O\$; " +
                "write a matrix or determinant using \\begin{bmatrix}...\\end{bmatrix} / \\begin{vmatrix}...\\end{vmatrix} with rows separated by \\\\ and columns by &, never as a bare run of numbers with no structure; " +
                "always include correct SI units (kg, m/s, N, J, mol, etc.) exactly where a real textbook question would."
        } else ""
        return """
            Create exactly $count $typeInstruction for a Class $classLevel $board board exam on the subject "$subject", chapter "$chapter".
            Only include questions that are genuinely important or exam-likely for this board and class — real past-paper style questions, not trivia from every corner of the chapter, written exactly the way they would appear in the real printed textbook/question bank (clear, precise, unambiguous).
            Write the question text in the $medium medium.
            Reply with ONLY a raw JSON array, no markdown code fences, no extra text before or after it.
            $schema$avoidBlock$syllabusBlock$structureBlock$uploadedBlock$notationBlock
        """.trimIndent()
    }

    fun buildChapterListPrompt(subject: String, board: String, classLevel: String, knownSyllabusContext: String = "", uploadedSyllabusContext: String = ""): String {
        // The web-search excerpt is supplementary confirmation, never a hard cap — a short or
        // partial excerpt (the search engine only grabbed one page/section) must never cause the
        // model to shorten its own, more complete knowledge of the full official chapter list.
        val knownBlock = if (knownSyllabusContext.isNotBlank()) {
            "\nReal current-year syllabus excerpt found via web search for this subject (use it to fix names/order/spelling, but it may be incomplete — your final list must still include every chapter from your own knowledge even if a chapter isn't mentioned in this excerpt): $knownSyllabusContext"
        } else ""
        // For a language subject (English/Hindi) this list is the Literature section only — Grammar
        // has its own separate topic list via buildGrammarTopicListPrompt, so don't mix the two.
        val literatureOnlyBlock = if (GuruTestCurriculum.isLanguageSubject(subject)) {
            "\nList ONLY the prose, poetry and supplementary-reader chapter/lesson names (literature) here — do NOT include Grammar topics, they are handled separately."
        } else ""
        // Item 30a: the student's own uploaded syllabus overrides general knowledge — the chapter
        // list must come from it when present.
        val uploadedBlock = if (uploadedSyllabusContext.isNotBlank()) {
            "\nThe student uploaded their OWN official syllabus document for this subject — base the chapter list strictly on it instead of general assumptions:\n$uploadedSyllabusContext"
        } else ""
        return """
            List EVERY chapter or unit name, in syllabus order, for Class $classLevel $board board subject "$subject" for the current academic year — the COMPLETE official textbook table of contents, not a short sample. A full-year NCERT/state-board textbook for one subject almost always has somewhere between 8 and 20 chapters; if you can only think of 2-3, you are very likely missing most of the book — think harder and list all of them.
            Reply with ONLY a raw JSON array of chapter name strings, no markdown code fences, no extra text, for example ["Chapter 1 name","Chapter 2 name"].$knownBlock$literatureOnlyBlock$uploadedBlock
        """.trimIndent()
    }

    /** Separate Grammar topic list for a language subject (English/Hindi) — e.g. Tenses, Voice,
     * Sandhi, Samas — kept apart from the Literature chapter list above. */
    fun buildGrammarTopicListPrompt(subject: String, board: String, classLevel: String): String {
        return """
            List the COMPLETE set of $subject Grammar topics taught across the full-year Class $classLevel $board board $subject syllabus for the current academic year — every single topic, in syllabus/teaching order (for English this means the whole spread: Tenses, Active and Passive Voice, Voice, Narration/Reported Speech, Modals, Articles, Prepositions, Conjunctions, Clauses, Determiners, Quantifiers, Question Tags, Phrasal Verbs, Idioms & Phrases, Punctuation, Spelling, Vocabulary, Comprehension skills etc.; for Hindi: Sandhi, Samas, Alankar, Vachya, Karak, Kaal, Muhavare, Paryayvachi/Vilom Shabd, Utpreksha, Alochana etc. — keep only the ones genuinely in this board's syllabus, in the same language/script the subject is normally taught in).
            A full-year board syllabus almost always covers at least 15–30 distinct grammar topics — if you can only think of a handful, you are truncating: think harder and list every topic actually taught during the year. Never return a sample or summary subset.
            Reply with ONLY a raw JSON array of topic name strings, in a sensible teaching order, no markdown code fences, no extra text, for example ["Tenses","Active and Passive Voice","Narration"].
        """.trimIndent()
    }

    fun buildGradingPrompt(
        items: List<Pair<GuruTestQuestion, String>>,
        board: String,
        classLevel: String,
        markingSchemeContext: String = "",
        uploadedSyllabusContext: String = ""
    ): String {
        val itemsJson = JSONArray()
        items.forEachIndexed { idx, pair ->
            val (question, answer) = pair
            itemsJson.put(
                JSONObject()
                    .put("index", idx)
                    .put("question", question.text)
                    .put("referenceAnswer", question.referenceAnswer)
                    .put("studentAnswer", answer)
                    .put("maxMarks", question.marks)
            )
        }
        val schemeBlock = if (markingSchemeContext.isNotBlank()) {
            "\nThe real $board marking scheme for this subject (from web search) — award marks exactly the way this scheme describes, same to same, not your own guess: $markingSchemeContext"
        } else ""
        // Item 30a: the student's own uploaded syllabus/exam pattern overrides the web-searched
        // marking scheme when present — grade strictly to it.
        val uploadedBlock = if (uploadedSyllabusContext.isNotBlank()) {
            "\nThe student uploaded their OWN official syllabus/marking-scheme document — grade strictly following it, overriding any other marking assumption above:\n$uploadedSyllabusContext"
        } else ""
        return """
            You are grading a Class $classLevel $board board exam answer sheet. For each item below, award marks out of its maxMarks the way a real, fair board examiner would (partial marks are fine for partially correct numerical or descriptive answers), and give one short remark per item.
            Items (JSON): $itemsJson$schemeBlock$uploadedBlock
            Reply with ONLY a raw JSON array, no markdown code fences, no extra text: one object per item, same order, each shaped like {"index":0,"marksAwarded":2,"remark":"short remark"}.
        """.trimIndent()
    }
}

/** Robust, best-effort parsing of the AI's raw text replies for test generation / grading. */
internal object GuruTestJsonParser {

    private fun extractJsonArrayText(raw: String): String? {
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start == -1 || end == -1 || end < start) return null
        return raw.substring(start, end + 1)
    }

    fun parseStringArray(raw: String): List<String>? = runCatching {
        val cleaned = extractJsonArrayText(raw) ?: return null
        val arr = JSONArray(cleaned)
        val out = (0 until arr.length()).map { arr.optString(it).trim() }.filter { it.isNotBlank() }
        out.ifEmpty { null }
    }.getOrNull()

    fun parseGeneratedQuestions(raw: String, type: GuruTestType): List<GuruTestQuestion>? = runCatching {
        val cleaned = extractJsonArrayText(raw) ?: return null
        val arr = JSONArray(cleaned)
        val out = mutableListOf<GuruTestQuestion>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            // Centralized sanitizer: fixes the same narrow "literal backslash+n instead of a real
            // newline" glitch chat replies are fixed for (see AiTutorViewModel), so a multi-part
            // question/answer a model wrote with intended line breaks never shows that artifact on
            // a quiz question card.
            val text = GuruMathAndMarkdown.fixDoubleEscapedNewlines(
                o.optString("q").ifBlank { o.optString("question") }.trim()
            )
            if (text.isBlank()) continue
            val marks = o.optInt("marks", GuruTestCurriculum.defaultMarksFor(type)).coerceIn(1, 20)
            if (type == GuruTestType.MCQ) {
                val optsArr = o.optJSONArray("options") ?: continue
                val opts = (0 until optsArr.length())
                    .map { GuruMathAndMarkdown.fixDoubleEscapedNewlines(optsArr.optString(it).trim()) }
                    .filter { it.isNotBlank() }
                if (opts.size < 2) continue
                val correct = o.optInt("correct", -1)
                if (correct < 0 || correct >= opts.size) continue
                out.add(
                    GuruTestQuestion(
                        id = UUID.randomUUID().toString(),
                        text = text,
                        options = opts,
                        correctOptionIndex = correct,
                        marks = marks
                    )
                )
            } else {
                val answer = GuruMathAndMarkdown.fixDoubleEscapedNewlines(o.optString("answer").trim())
                out.add(
                    GuruTestQuestion(
                        id = UUID.randomUUID().toString(),
                        text = text,
                        referenceAnswer = answer,
                        marks = marks
                    )
                )
            }
        }
        out.ifEmpty { null }
    }.getOrNull()

    /** Maps the AI's graded `{"index":..}` replies back onto [attempted] (question, student answer) in order. */
    fun parseGradingResponse(
        raw: String,
        attempted: List<Pair<GuruTestQuestion, String>>
    ): List<GuruTestQuestionResult>? = runCatching {
        val cleaned = extractJsonArrayText(raw) ?: return null
        val arr = JSONArray(cleaned)
        val byIndex = HashMap<Int, JSONObject>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val idx = o.optInt("index", -1)
            if (idx >= 0) byIndex[idx] = o
        }
        if (byIndex.isEmpty()) return null
        attempted.mapIndexed { idx, pair ->
            val (q, studentAnswer) = pair
            val o = byIndex[idx]
            val marksAwarded = (o?.optInt("marksAwarded", 0) ?: 0).coerceIn(0, q.marks)
            val remark = GuruMathAndMarkdown.fixDoubleEscapedNewlines(o?.optString("remark").orEmpty())
            val status = if (marksAwarded >= q.marks) "correct" else if (marksAwarded <= 0) "wrong" else "correct"
            GuruTestQuestionResult(
                questionId = q.id,
                questionText = q.text,
                options = emptyList(),
                correctAnswerDisplay = q.referenceAnswer,
                userAnswer = studentAnswer,
                marksAwarded = marksAwarded,
                marksTotal = q.marks,
                status = status,
                remark = remark
            )
        }
    }.getOrNull()
}
