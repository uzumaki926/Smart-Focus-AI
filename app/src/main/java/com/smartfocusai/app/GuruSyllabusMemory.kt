package com.smartfocusai.app

import android.content.Context
import org.json.JSONObject
import java.util.Calendar

/**
 * Requirement #5: lets the AI Tutor learn — via real web search — the CURRENT academic year's
 * syllabus, the board's actual exam marking scheme, and the board's real exam paper structure
 * for the student's class/board/subject, then store a compact distilled summary in
 * [SmartFocusMemory] so every future answer (chat AND the Test/Result dashboard) can use it.
 *
 * One set of 3 facts is kept per subject, tagged with the academic year they were fetched for,
 * so stale knowledge from a previous year is refreshed instead of silently reused forever.
 */
internal object GuruSyllabusMemory {

    private const val MAX_FACT_CHARS = 480

    /** Indian school academic year runs roughly April → March, e.g. "2026-27". */
    fun currentAcademicYear(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) // 0 = January
        val startYear = if (month >= Calendar.APRIL) year else year - 1
        return "$startYear-${(startYear + 1).toString().takeLast(2)}"
    }

    private fun syllabusPrefix(subject: String) = "Syllabus ${subject.trim()}:"
    private fun markingSchemePrefix(subject: String) = "MarkingScheme ${subject.trim()}:"
    private fun paperStructurePrefix(subject: String) = "PaperStructure ${subject.trim()}:"
    private fun attemptedPrefix(subject: String) = "SyllabusAttempted ${subject.trim()}:"

    private val INTERNAL_FACT_PREFIXES = listOf("Syllabus ", "MarkingScheme ", "PaperStructure ", "SyllabusAttempted ")

    /** True for the background syllabus/marking-scheme/paper-structure cache facts this object
     * writes — these power test generation & grading behind the scenes and aren't something the
     * student typed or would recognise as "about them", so the My Memory screen hides them. */
    fun isInternalFact(fact: String): Boolean = INTERNAL_FACT_PREFIXES.any { fact.startsWith(it) }

    /** True once we've already tried to fetch this subject's syllabus knowledge for the current
     * academic year — whether or not the web search actually turned up anything useful to save.
     * Without this, a subject whose search came back empty would keep showing the "learning
     * syllabus" loading hint and re-querying every single time it's reselected. */
    fun hasFreshKnowledge(context: Context, subject: String): Boolean {
        val year = currentAcademicYear()
        val facts = SmartFocusMemory.facts(context)
        val syllabusTag = syllabusPrefix(subject)
        val attemptedTag = attemptedPrefix(subject)
        return facts.any { (it.startsWith(syllabusTag) || it.startsWith(attemptedTag)) && it.contains("[$year]") }
    }

    /** Records that this subject's syllabus knowledge was already (attempted to be) fetched this
     * academic year — call this once the fetch attempt finishes, success or not, so it is never
     * retried again and again within the same year. */
    fun markAttempted(context: Context, subject: String) {
        val year = currentAcademicYear()
        val prefix = attemptedPrefix(subject)
        SmartFocusMemory.facts(context).filter { it.startsWith(prefix) }.forEach { SmartFocusMemory.deleteFact(context, it) }
        SmartFocusMemory.addManualFact(context, "$prefix checked [$year]")
    }

    private fun storedBody(context: Context, prefix: String): String {
        val fact = SmartFocusMemory.facts(context).firstOrNull { it.startsWith(prefix) } ?: return ""
        // Strip "Prefix:" and the trailing "[2026-27]" year tag, leaving just the useful body text.
        return fact.substringAfter(":").substringBeforeLast("[").trim()
    }

    fun storedSyllabus(context: Context, subject: String): String = storedBody(context, syllabusPrefix(subject))
    fun storedMarkingScheme(context: Context, subject: String): String = storedBody(context, markingSchemePrefix(subject))
    fun storedPaperStructure(context: Context, subject: String): String = storedBody(context, paperStructurePrefix(subject))

    /**
     * Replaces any older fact for this exact (kind, subject) pair before saving the new one.
     * The trailing "[year]" freshness tag is always kept intact — only the body is truncated —
     * so [hasFreshKnowledge] never mis-fires on a long summary getting cut mid-tag.
     */
    private fun upsert(context: Context, prefix: String, subject: String, year: String, body: String) {
        if (body.isBlank()) return
        SmartFocusMemory.facts(context)
            .filter { it.startsWith(prefix) }
            .forEach { SmartFocusMemory.deleteFact(context, it) }
        val yearTag = " [$year]"
        val budget = (MAX_FACT_CHARS - prefix.length - 1 - yearTag.length).coerceAtLeast(40)
        val trimmedBody = body.trim().take(budget)
        val fact = "$prefix $trimmedBody$yearTag"
        SmartFocusMemory.addManualFact(context, fact)
    }

    fun saveDistilled(
        context: Context,
        subject: String,
        syllabus: String,
        markingScheme: String,
        paperStructure: String
    ) {
        val year = currentAcademicYear()
        upsert(context, syllabusPrefix(subject), subject, year, syllabus)
        upsert(context, markingSchemePrefix(subject), subject, year, markingScheme)
        upsert(context, paperStructurePrefix(subject), subject, year, paperStructure)
    }

    fun syllabusSearchQuery(board: String, classLevel: String, subject: String, year: String): String =
        "$board Class $classLevel $subject syllabus $year official topics chapters".take(300)

    fun markingAndPatternSearchQuery(board: String, classLevel: String, subject: String, year: String): String =
        "$board Class $classLevel $subject exam pattern marking scheme question paper design blueprint $year".take(300)

    /** Third, topic-depth query: fetches the chapter-wise/unit-wise full topic breakdown so the
     * distilled syllabus isn't just chapter names but the complete sub-topic list too. */
    fun topicWiseSearchQuery(board: String, classLevel: String, subject: String, year: String): String =
        "$board Class $classLevel $subject complete chapter wise topic sub-topic list syllabus $year breakdown".take(300)

    /** Builds the JSON-only distillation prompt fed one raw web-search context blob at a time. */
    fun buildDistillPrompt(
        subject: String,
        board: String,
        classLevel: String,
        year: String,
        rawWebText: String
    ): String {
        return """
            Below is raw web search text about the $board board, Class $classLevel, subject "$subject", for academic year $year.
            Extract ONLY reliable, concrete facts actually present in the text below — never invent or guess numbers.
            Raw web text:
            $rawWebText
            Reply with ONLY a raw JSON object, no markdown code fences, no extra text, shaped exactly like:
            {"syllabus": "comma or semicolon separated list of EVERY chapter/unit name actually found, including topic/sub-topic names when present, or empty string if not found", "markingScheme": "description of how marks are actually awarded/deducted per question type if found, or empty string", "paperStructure": "description of the real exam paper's sections, question counts and mark distribution if found, or empty string"}
            Keep "syllabus" under 1400 characters (list the full chapter/topic breakdown, not a sample) and the other two values under 700 characters each.
        """.trimIndent()
    }

    /** Best-effort parse of the distillation reply; returns null fields (not exception) when missing. */
    fun parseDistillResponse(raw: String): Triple<String, String, String>? = runCatching {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start == -1 || end == -1 || end < start) return null
        val obj = JSONObject(raw.substring(start, end + 1))
        Triple(
            obj.optString("syllabus").trim(),
            obj.optString("markingScheme").trim(),
            obj.optString("paperStructure").trim()
        )
    }.getOrNull()
}
