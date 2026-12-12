package com.smartfocusai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Item 30a: lets a student upload their OWN syllabus (a board subject's PDF/DOCX/TXT, or a
 * competitive exam's syllabus) instead of relying only on an automatic online fetch. Once a
 * syllabus is uploaded for a subject/exam, question generation and marking must follow that
 * exact uploaded document — this store is the single source of truth both the Test/Result
 * generation prompts and the onboarding/Test-gate UI read from.
 *
 * Storage mirrors [GuruTestStorage]'s atomic-file pattern so large extracted PDF text never
 * bloats SharedPreferences XML.
 */
internal data class GuruSyllabusUpload(
    /** Normalized lookup key: a subject name (e.g. "mathematics") or a competitive exam name
     * (e.g. "jee main") the student typed in the "Other Exam" box. */
    val key: String,
    /** Human-readable label exactly as typed/selected (subject name or exam name). */
    val displayName: String,
    /** True when this upload is for a competitive exam (via "Other Exam"), false for a normal
     * board subject uploaded from the per-subject slots. */
    val isExam: Boolean,
    /** Original file name the student picked, shown back to them as proof of what's uploaded. */
    val fileName: String,
    val uploadedAt: Long,
    /** Full extracted text from the uploaded document — the authoritative syllabus/pattern
     * content fed into question generation & marking prompts once present. */
    val extractedText: String
)

internal object GuruUploadedSyllabus {

    // Generous budget: this is fed directly into generation prompts as ground truth, so keep much
    // more than the auto-fetched distilled-facts summary (which is capped at ~480 chars) — but
    // still bounded so one huge PDF can't blow out every future prompt's token budget.
    private const val MAX_STORED_CHARS = 12_000
    private val ioLock = Any()

    fun normalizeKey(name: String): String = name.trim().lowercase(java.util.Locale.ROOT)

    private fun file(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "guru_tests")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "syllabus_uploads.json")
    }

    private fun writeAtomically(f: File, content: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        try {
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(f)) {
                f.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
            runCatching { tmp.delete() }
        }
    }

    fun loadAll(context: Context): List<GuruSyllabusUpload> = synchronized(ioLock) {
        val f = file(context)
        if (!f.exists()) return emptyList()
        val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                GuruSyllabusUpload(
                    key = o.optString("key"),
                    displayName = o.optString("displayName"),
                    isExam = o.optBoolean("isExam", false),
                    fileName = o.optString("fileName"),
                    uploadedAt = o.optLong("uploadedAt"),
                    extractedText = o.optString("extractedText")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAll(context: Context, uploads: List<GuruSyllabusUpload>) {
        val arr = JSONArray()
        uploads.forEach { u ->
            arr.put(
                JSONObject()
                    .put("key", u.key)
                    .put("displayName", u.displayName)
                    .put("isExam", u.isExam)
                    .put("fileName", u.fileName)
                    .put("uploadedAt", u.uploadedAt)
                    .put("extractedText", u.extractedText)
            )
        }
        writeAtomically(file(context), arr.toString())
    }

    /** Looks up a board-subject upload by subject name (never an "Other Exam" entry of the same
     * name) -- this is what Test/Result generation and marking prompts read from. */
    fun forKey(context: Context, name: String): GuruSyllabusUpload? {
        val key = normalizeKey(name)
        if (key.isBlank()) return null
        return loadAll(context).firstOrNull { it.key == key && !it.isExam }
    }

    fun forExamKey(context: Context, examName: String): GuruSyllabusUpload? {
        val key = normalizeKey(examName)
        if (key.isBlank()) return null
        return loadAll(context).firstOrNull { it.key == key && it.isExam }
    }

    fun hasAnyUpload(context: Context): Boolean = loadAll(context).isNotEmpty()

    /** Saves (replacing any existing entry of the SAME kind -- subject vs. exam -- for the same
     * name) a newly uploaded syllabus. A subject and an "Other Exam" entry that happen to share
     * one typed name (e.g. both called "Physics") never overwrite or shadow each other, since
     * matching for replacement always checks isExam alongside the normalized key. */
    fun save(context: Context, displayName: String, isExam: Boolean, fileName: String, extractedText: String): GuruSyllabusUpload = synchronized(ioLock) {
        val key = normalizeKey(displayName)
        val entry = GuruSyllabusUpload(
            key = key,
            displayName = displayName.trim(),
            isExam = isExam,
            fileName = fileName,
            uploadedAt = System.currentTimeMillis(),
            extractedText = extractedText.trim().take(MAX_STORED_CHARS)
        )
        val updated = loadAll(context).filterNot { it.key == key && it.isExam == isExam } + entry
        saveAll(context, updated)
        entry
    }

    fun remove(context: Context, name: String, isExam: Boolean = false) = synchronized(ioLock) {
        val key = normalizeKey(name)
        saveAll(context, loadAll(context).filterNot { it.key == key && it.isExam == isExam })
    }

    /** Best-effort direct link to a board's official syllabus/curriculum page, shown right next to
     * the "Add syllabus" section as soon as the student picks their board during onboarding — a
     * generic Google search fallback covers any board not explicitly listed here. */
    fun officialSyllabusLink(board: String, classLevel: String): String {
        val b = board.trim()
        val known = mapOf(
            "cbse" to "https://cbseacademic.nic.in/curriculum.html",
            "icse" to "https://cisce.org/publications.aspx",
            "isc" to "https://cisce.org/publications.aspx",
            "up board" to "https://upmsp.edu.in/",
            "up" to "https://upmsp.edu.in/",
            "maharashtra" to "https://mscepune.in/",
            "msbshse" to "https://mscepune.in/",
            "tamil nadu" to "https://www.tnschools.gov.in/",
            "karnataka" to "https://kseeb.karnataka.gov.in/",
            "rbse" to "https://rajeduboard.rajasthan.gov.in/",
            "rajasthan" to "https://rajeduboard.rajasthan.gov.in/",
            "west bengal" to "https://wbbse.wb.gov.in/",
            "bihar" to "https://biharboardonline.bihar.gov.in/",
            "gujarat" to "https://gseb.org/",
            "ib" to "https://www.ibo.org/programmes/diploma-programme/curriculum/",
            "cambridge" to "https://www.cambridgeinternational.org/programmes-and-qualifications/"
        )
        val hit = known.entries.firstOrNull { b.contains(it.key, ignoreCase = true) }?.value
        return hit ?: ("https://www.google.com/search?q=" +
            java.net.URLEncoder.encode("$b class $classLevel official syllabus pdf", "UTF-8"))
    }

    /** Best-effort web search query to help a student find a competitive exam's official syllabus
     * (JEE, NEET, NDA, etc. whose syllabus is scattered/hard to find on a single official page). */
    fun examSyllabusSearchLink(examName: String): String =
        "https://www.google.com/search?q=" +
            java.net.URLEncoder.encode("$examName official syllabus pdf download", "UTF-8")
}
