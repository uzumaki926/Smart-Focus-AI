package com.smartfocusai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Atomic file-based storage for Test Dashboard papers and submitted Result attempts.
 * Mirrors [AiTutorStorage]'s pattern (tmp-file + rename) so large generated papers / long
 * answer-sheet history stay out of SharedPreferences XML.
 */
internal object GuruTestStorage {

    private const val MAX_STORED_ATTEMPTS = 500

    private val ioLock = Any()

    private fun dir(context: Context): File {
        val d = File(context.applicationContext.filesDir, "guru_tests")
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun papersFile(context: Context) = File(dir(context), "papers.json")
    private fun attemptsFile(context: Context) = File(dir(context), "attempts.json")

    private fun writeAtomically(file: File, content: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
            runCatching { tmp.delete() }
        }
    }

    // ---------- Papers (the generated test papers, kept so Result can show them later) ----------

    fun loadPapers(context: Context): List<GuruTestPaper> = synchronized(ioLock) {
        val file = papersFile(context)
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        parsePapersJson(raw)
    }

    fun savePaper(context: Context, paper: GuruTestPaper) = synchronized(ioLock) {
        val existing = loadPapers(context).toMutableList()
        existing.removeAll { it.id == paper.id }
        existing.add(0, paper)
        writeAtomically(papersFile(context), serializePapersJson(existing))
    }

    fun findPaper(context: Context, paperId: String): GuruTestPaper? =
        loadPapers(context).firstOrNull { it.id == paperId }

    // ---------- Attempts (submitted/graded results) ----------

    fun loadAttempts(context: Context): List<GuruTestAttempt> = synchronized(ioLock) {
        val file = attemptsFile(context)
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        parseAttemptsJson(raw)
    }

    fun saveAttempt(context: Context, attempt: GuruTestAttempt) = synchronized(ioLock) {
        val existing = loadAttempts(context).toMutableList()
        existing.add(0, attempt)
        val bounded = existing.take(MAX_STORED_ATTEMPTS)
        writeAtomically(attemptsFile(context), serializeAttemptsJson(bounded))
    }

    /** Most recent attempt(s) matching subject+chapter+type, newest first — used by the Result dashboard. */
    fun attemptsFor(context: Context, subject: String, chapter: String, typeId: String): List<GuruTestAttempt> =
        loadAttempts(context).filter {
            it.subject.equals(subject, ignoreCase = true) &&
                it.chapter.equals(chapter, ignoreCase = true) &&
                it.typeId == typeId
        }

    /** Distinct (subject, chapter, type) combos the student has already attempted, newest first — drives the Result picker. */
    fun attemptedCombos(context: Context): List<GuruTestAttempt> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<GuruTestAttempt>()
        for (a in loadAttempts(context)) {
            val key = "${a.subject}|${a.chapter}|${a.typeId}"
            if (seen.add(key)) out.add(a)
        }
        return out
    }

    fun questionTextsFor(context: Context, subject: String, chapter: String, typeId: String, limit: Int = 40): List<String> =
        attemptsFor(context, subject, chapter, typeId)
            .flatMap { it.questionResults.map { r -> r.questionText } }
            .distinct()
            .take(limit)

    /** Permanently deletes one specific attempt by id. A "Test" and its "Result" are the same
     * stored attempt record, so deleting it here removes both at once. */
    fun deleteAttempt(context: Context, attemptId: String) = synchronized(ioLock) {
        val remaining = loadAttempts(context).filterNot { it.id == attemptId }
        writeAtomically(attemptsFile(context), serializeAttemptsJson(remaining))
    }

    /** Clears any generated papers left over for this subject+chapter+type combo — tidies up
     * storage once the only attempt referencing them has been deleted. */
    fun deletePapersFor(context: Context, subject: String, chapter: String, typeId: String) = synchronized(ioLock) {
        val remaining = loadPapers(context).filterNot {
            it.subject.equals(subject, ignoreCase = true) &&
                it.chapter.equals(chapter, ignoreCase = true) &&
                it.typeId == typeId
        }
        writeAtomically(papersFile(context), serializePapersJson(remaining))
    }

    // ---------- JSON (de)serialization ----------

    private fun serializePapersJson(papers: List<GuruTestPaper>): String {
        val arr = JSONArray()
        papers.forEach { p ->
            val qArr = JSONArray()
            p.questions.forEach { q ->
                qArr.put(
                    JSONObject()
                        .put("id", q.id)
                        .put("text", q.text)
                        .put("options", JSONArray(q.options))
                        .put("correctOptionIndex", q.correctOptionIndex)
                        .put("referenceAnswer", q.referenceAnswer)
                        .put("marks", q.marks)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("subject", p.subject)
                    .put("chapter", p.chapter)
                    .put("typeId", p.typeId)
                    .put("board", p.board)
                    .put("classLevel", p.classLevel)
                    .put("createdAt", p.createdAt)
                    .put("questions", qArr)
            )
        }
        return arr.toString()
    }

    private fun parsePapersJson(raw: String): List<GuruTestPaper> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val qArr = o.optJSONArray("questions") ?: JSONArray()
            val questions = (0 until qArr.length()).mapNotNull { qi ->
                val qo = qArr.optJSONObject(qi) ?: return@mapNotNull null
                val optsArr = qo.optJSONArray("options") ?: JSONArray()
                GuruTestQuestion(
                    id = qo.optString("id"),
                    text = qo.optString("text"),
                    options = (0 until optsArr.length()).map { optsArr.optString(it) },
                    correctOptionIndex = qo.optInt("correctOptionIndex", -1),
                    referenceAnswer = qo.optString("referenceAnswer"),
                    marks = qo.optInt("marks", 1)
                )
            }
            GuruTestPaper(
                id = o.optString("id"),
                subject = o.optString("subject"),
                chapter = o.optString("chapter"),
                typeId = o.optString("typeId"),
                board = o.optString("board"),
                classLevel = o.optString("classLevel"),
                questions = questions,
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }.getOrDefault(emptyList())

    private fun serializeAttemptsJson(attempts: List<GuruTestAttempt>): String {
        val arr = JSONArray()
        attempts.forEach { a ->
            val rArr = JSONArray()
            a.questionResults.forEach { r ->
                rArr.put(
                    JSONObject()
                        .put("questionId", r.questionId)
                        .put("questionText", r.questionText)
                        .put("options", JSONArray(r.options))
                        .put("correctAnswerDisplay", r.correctAnswerDisplay)
                        .put("userAnswer", r.userAnswer)
                        .put("marksAwarded", r.marksAwarded)
                        .put("marksTotal", r.marksTotal)
                        .put("status", r.status)
                        .put("remark", r.remark)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("subject", a.subject)
                    .put("chapter", a.chapter)
                    .put("typeId", a.typeId)
                    .put("board", a.board)
                    .put("classLevel", a.classLevel)
                    .put("takenAt", a.takenAt)
                    .put("totalMarks", a.totalMarks)
                    .put("obtainedMarks", a.obtainedMarks)
                    .put("questionResults", rArr)
            )
        }
        return arr.toString()
    }

    private fun parseAttemptsJson(raw: String): List<GuruTestAttempt> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val rArr = o.optJSONArray("questionResults") ?: JSONArray()
            val results = (0 until rArr.length()).mapNotNull { ri ->
                val ro = rArr.optJSONObject(ri) ?: return@mapNotNull null
                val optsArr = ro.optJSONArray("options") ?: JSONArray()
                GuruTestQuestionResult(
                    questionId = ro.optString("questionId"),
                    questionText = ro.optString("questionText"),
                    options = (0 until optsArr.length()).map { optsArr.optString(it) },
                    correctAnswerDisplay = ro.optString("correctAnswerDisplay"),
                    userAnswer = ro.optString("userAnswer"),
                    marksAwarded = ro.optInt("marksAwarded", 0),
                    marksTotal = ro.optInt("marksTotal", 1),
                    status = ro.optString("status", "unattempted"),
                    remark = ro.optString("remark")
                )
            }
            GuruTestAttempt(
                id = o.optString("id"),
                subject = o.optString("subject"),
                chapter = o.optString("chapter"),
                typeId = o.optString("typeId"),
                board = o.optString("board"),
                classLevel = o.optString("classLevel"),
                takenAt = o.optLong("takenAt", System.currentTimeMillis()),
                totalMarks = o.optInt("totalMarks", 0),
                obtainedMarks = o.optInt("obtainedMarks", 0),
                questionResults = results
            )
        }
    }.getOrDefault(emptyList())
}
