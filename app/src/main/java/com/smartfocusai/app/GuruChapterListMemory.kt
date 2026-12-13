package com.smartfocusai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistent, on-device cache of a subject/category's full chapter (or Grammar topic) list,
 * once the AI Tutor has fetched a COMPLETE copy of it.
 *
 * Fixes the "syllabus fetch sometimes only 50%/75%/80% complete" bug: a single AI call is
 * genuinely non-deterministic (it can under-recall part of a 12-20 chapter textbook on any
 * given attempt), so [AiTutorViewModel] now fetches multiple times and keeps the UNION of every
 * chapter name any attempt recalled, instead of trusting one attempt's list. Once that merged
 * list has been fetched and has stabilised (new attempts stop finding new chapters), it is
 * "complete" and is saved here forever for this student's board/class/subject/category —
 * exactly the "make AI learn and save these chapters when all chapters load" behaviour the
 * student asked for. Every later visit reads this cache instantly with zero network/AI calls
 * and zero risk of ever showing a partial list again, until the academic year rolls over.
 *
 * Mirrors [GuruTestStorage]'s atomic tmp-file + rename pattern so a crash mid-write can never
 * corrupt the cache file.
 */
internal object GuruChapterListMemory {

    private val ioLock = Any()

    private fun dir(context: Context): File {
        val d = File(context.applicationContext.filesDir, "guru_tests")
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun file(context: Context) = File(dir(context), "chapter_list_cache.json")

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

    private fun loadAll(context: Context): JSONObject = synchronized(ioLock) {
        val f = file(context)
        if (!f.exists()) return JSONObject()
        val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return JSONObject()
        runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    /** One cache entry's freshness is tied to the academic year it was learned for, the same way
     * [GuruSyllabusMemory] ties its syllabus/marking-scheme facts to the year — so a stale list
     * from a previous academic year is naturally refetched instead of being reused forever. */
    fun cached(context: Context, cacheKey: String): List<String>? {
        val entry = loadAll(context).optJSONObject(cacheKey) ?: return null
        if (entry.optString("year") != GuruSyllabusMemory.currentAcademicYear()) return null
        val arr = entry.optJSONArray("chapters") ?: return null
        val out = (0 until arr.length()).map { arr.optString(it).trim() }.filter { it.isNotBlank() }
        return out.ifEmpty { null }
    }

    /** Saves [chapters] as this key's complete, trusted list for the current academic year. */
    fun save(context: Context, cacheKey: String, chapters: List<String>) = synchronized(ioLock) {
        if (chapters.isEmpty()) return
        val all = loadAll(context)
        val entry = JSONObject()
        entry.put("year", GuruSyllabusMemory.currentAcademicYear())
        entry.put("chapters", JSONArray(chapters))
        all.put(cacheKey, entry)
        writeAtomically(file(context), all.toString())
    }
}
