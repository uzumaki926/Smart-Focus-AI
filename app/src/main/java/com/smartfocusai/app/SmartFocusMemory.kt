package com.smartfocusai.app

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import org.json.JSONArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Free, fully on-device long-term memory for the AI tutor.
 *
 * Facts the student introduces about themselves (name, class, target exam, board,
 * favourite subject…) are extracted with lightweight local regexes, deduplicated and
 * stored in SharedPreferences — no server, no API cost, nothing leaves the phone.
 * On every send the memory block is appended to the system instruction so the model
 * can personalise answers naturally.
 *
 * The student stays in control: a dedicated "My Memory" screen shows every stored fact
 * (with add & delete), the live capacity meter, and every change is mirrored to a plain
 * text file in the phone's own files: `Documents/Smart Focus Memory/smart_focus_memory.txt`.
 *
 * Capacity rule: the memory may use at most **7% of the phone's total storage**
 * (64 GB → ~4.5 GB, 128 GB → ~9 GB, 256 GB → ~18 GB …) plus a ROM-scaled fact-count
 * ceiling, so it can never slow the phone down. Only genuinely useful facts are kept —
 * never raw chat logs.
 *
 * The student stays in control: sending "forget memory" / "clear memory" wipes it.
 */
internal object SmartFocusMemory {

    private const val PREFS = "smart_focus_ai_memory"
    private const val KEY_FACTS = "facts_json"

    /** Memory budget = this share of the phone's total storage (7%). */
    private const val STORAGE_SHARE = 7
    /** Hard sanity ceiling on stored facts (efficiency guard; byte budget is the real limit). */
    private const val ABSOLUTE_MAX_FACTS = 600
    /** Facts injected into the chat prompt (latest N) so answers stay fast & light. */
    private const val MAX_INJECTED_FACTS = 60
    /** One fact is capped so a single note can never bloat the store. */
    private const val MAX_SINGLE_FACT_CHARS = 500

    private const val FOLDER_DISPLAY = "Smart Focus Memory"
    private const val FILE_NAME = "smart_focus_memory.txt"

    private val syncExecutor = Executors.newSingleThreadExecutor()

    enum class AddResult { OK, EMPTY, DUPLICATE, FULL }

    /** Live capacity snapshot for the My Memory screen. */
    data class StorageInfo(
        val factCount: Int,
        val usedBytes: Long,
        val capBytes: Long,
        val totalBytes: Long
    )

    private val clearCommandRegex = Regex(
        """(?i)^\s*(forget|clear|reset|delete)\s+(your\s+)?(all\s+)?(user\s+)?memory\b|^\s*memory\s+(clear|forget|reset)\b|^\s*yaad\s+mat\s+rakh"""
    )

    /** Facts that are single-value preferences: a new reading replaces the old one. */
    private val updatablePrefixes = listOf(
        "Language:", "Explanation level:",
        // Student profile fields collected once by the AI Tutor profile onboarding screen —
        // each is a single current value, so a later save must replace, not duplicate, it.
        "Student name:", "Class:", "Board:", "Medium:", "Gender:", "Stream:", "Age:"
    )

    private val devanagariRegex = Regex("""[\u0900-\u097F]""")
    private val hinglishSignalRegex = Regex(
        """(?i)\b(kaise|kaisi|kaisa|kyun|kyu|kya|hai|hain|hoon|batao|bata|samajh|nahi|nhi|chahiye|banao|bana|karo|raha|rahe|rahi|padhai|yaar|bhai|accha|achha|theek|thik|dikhao|mujhe|mera|meri|tum|kitna|kaun|kab|aaj|kal|hoon|bolо|bolo)\b"""
    )
    private val englishSignalRegex = Regex(
        """(?i)\b(the|and|what|how|this|that|please|explain|because|should|would|about|between|difference|question)\b"""
    )
    private val simpleLevelRegex = Regex(
        """(?i)\b(samajh\s*nahi|nahi\s*samajh|nhi\s*samajh|simple\s*me|simple\s*mein|asaan|easy\s*(way|me|mein|batao)|explain\s*like|bilkul\s*basic|basic\s*se|dobara\s*samjhao|thoda\s*easy|aur\s*easy)\b|समझ\s*नहीं"""
    )
    private val deepLevelRegex = Regex(
        """(?i)\b(deep\s*dive|in[- ]depth|advanced|detailed|detail\s*me|detail\s*mein|derivations?\s*ke\s*saath|exhaustive)\b"""
    )

    private val examChecks = listOf(
        "JEE" to Regex("""(?i)\bjee\s*(main|advanced)?\b"""),
        "NEET" to Regex("""(?i)\bneet\b"""),
        "UPSC" to Regex("""(?i)\bupsc\b"""),
        "SSC" to Regex("""(?i)\bssc\b"""),
        "CLAT" to Regex("""(?i)\bclat\b"""),
        "CAT" to Regex("""(?i)\bcat\s*exam\b|\bmba\s*entrance\b"""),
        "NDA" to Regex("""(?i)\bnda\b""")
    )

    /** Extracts facts from an outgoing user message and persists new ones. */
    fun ingest(context: Context, message: String) {
        val msg = message.trim()
        if (msg.isEmpty()) return
        val prefs = prefs(context)
        if (clearCommandRegex.containsMatchIn(msg)) {
            save(prefs, emptyList())
            scheduleFolderSync(context)
            return
        }
        val facts = extractFacts(msg)
        if (facts.isEmpty()) return
        val existing = load(prefs).toMutableList()
        var changed = false
        val cap = storageCapBytes()
        for (fact in facts) {
            val prefix = fact.substringBefore(':') + ":"
            if (prefix in updatablePrefixes) {
                val hadOld = existing.removeAll { it.startsWith("$prefix ") }
                if (hadOld) changed = true
                existing.add(fact)
                changed = true
                continue
            }
            if (existing.none { it.equals(fact, ignoreCase = true) }) {
                // Stop noting new facts once the storage budget is spent ("ab nahi ho sakta").
                if (bytesOf(existing + fact) > cap) continue
                existing.add(fact)
                changed = true
            }
        }
        enforceCaps(existing, cap)
        if (changed) {
            save(prefs, existing)
            scheduleFolderSync(context)
        }
    }

    /** Returns the memory block to append to the system instruction ("" when empty). */
    fun recall(context: Context): String {
        val facts = load(prefs(context))
        if (facts.isEmpty()) return ""
        // Chat prompt stays light: inject only the latest facts, never the whole store.
        val injected = if (facts.size > MAX_INJECTED_FACTS) facts.takeLast(MAX_INJECTED_FACTS) else facts
        val bullets = injected.joinToString("\n") { "- $it" }
        return if (injected.size < facts.size) {
            "(${facts.size} memories stored — showing the latest ${injected.size})\n$bullets"
        } else {
            bullets
        }
    }

    /** All stored facts for the My Memory screen. */
    fun facts(context: Context): List<String> = load(prefs(context))

    /** Live capacity numbers for the My Memory screen. */
    fun storageInfo(context: Context): StorageInfo {
        val facts = load(prefs(context))
        val total = totalStorageBytes()
        return StorageInfo(
            factCount = facts.size,
            usedBytes = bytesOf(facts),
            capBytes = storageCapBytes(total),
            totalBytes = total
        )
    }

    /** Adds a fact written by the student themselves from the My Memory screen. */
    fun addManualFact(context: Context, raw: String): AddResult {
        val text = raw.trim().take(MAX_SINGLE_FACT_CHARS)
        if (text.isEmpty()) return AddResult.EMPTY
        val prefs = prefs(context)
        val existing = load(prefs).toMutableList()
        if (existing.any { it.equals(text, ignoreCase = true) }) return AddResult.DUPLICATE
        val cap = storageCapBytes()
        if (bytesOf(existing + text) > cap) return AddResult.FULL
        val prefix = text.substringBefore(':') + ":"
        if (prefix in updatablePrefixes) existing.removeAll { it.startsWith("$prefix ") }
        existing.add(text)
        enforceCaps(existing, cap)
        save(prefs, existing)
        scheduleFolderSync(context)
        return AddResult.OK
    }

    /** Removes one fact from the My Memory screen. */
    fun deleteFact(context: Context, fact: String) {
        val prefs = prefs(context)
        val existing = load(prefs).toMutableList()
        if (existing.remove(fact)) {
            save(prefs, existing)
            scheduleFolderSync(context)
        }
    }

    fun clear(context: Context) {
        save(prefs(context), emptyList())
        scheduleFolderSync(context)
    }

    // ---------------------------------------------------------------------
    // Storage capacity (7% of the phone's ROM) & efficiency guards
    // ---------------------------------------------------------------------

    private fun totalStorageBytes(): Long = runCatching {
        StatFs(Environment.getExternalStorageDirectory().path).totalBytes
    }.getOrDefault(8L * 1024L * 1024L * 1024L)

    private fun storageCapBytes(total: Long = totalStorageBytes()): Long =
        (total / 100L) * STORAGE_SHARE

    /** ROM-scaled fact ceiling: 64 GB → 192, 128 GB → 378, 256 GB+ → 600 (hard cap). */
    private fun maxFactsFor(total: Long = totalStorageBytes()): Int {
        val gb = total / (1024L * 1024L * 1024L)
        return (gb * 3L).toInt().coerceIn(30, ABSOLUTE_MAX_FACTS)
    }

    private fun bytesOf(facts: List<String>): Long =
        facts.joinToString("\n").toByteArray(Charsets.UTF_8).size.toLong()

    private fun enforceCaps(facts: MutableList<String>, cap: Long) {
        while (facts.size > maxFactsFor() || bytesOf(facts) > cap) {
            if (facts.isEmpty()) break
            facts.removeAt(0)
        }
    }

    // ---------------------------------------------------------------------
    // Phone-files mirror: Documents/Smart Focus Memory/smart_focus_memory.txt
    // ---------------------------------------------------------------------

    /** Mirrors the memory to the phone's file storage off the main thread (debounced by a single worker). */
    fun scheduleFolderSync(context: Context) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            runCatching { writeMemoryFolder(appCtx) }
        }
    }

    private fun writeMemoryFolder(context: Context) {
        val facts = load(prefs(context))
        val total = totalStorageBytes()
        val content = buildString {
            appendLine("Smart Focus AI — My Memory")
            appendLine("Updated: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())}")
            appendLine(
                "${facts.size} memories · ${humanBytes(bytesOf(facts))} used of " +
                    "${humanBytes(storageCapBytes(total))} limit (7% of ${humanBytes(total)} phone storage)"
            )
            appendLine()
            appendLine("What Smart Focus AI has learned about you:")
            if (facts.isEmpty()) {
                appendLine("- (nothing yet — chat naturally or add notes in the app's My Memory screen)")
            } else {
                facts.forEach { appendLine("- $it") }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writeToMediaStore(context, content)
        } else {
            writeToPublicLegacy(context, content)
        }
    }

    /** Android 10+: create/update the file inside Documents/Smart Focus Memory with no permissions. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeToMediaStore(context: Context, content: String) {
        val resolver = context.contentResolver
        val relativePath = Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER_DISPLAY + "/"
        var uri: android.net.Uri? = null
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf(FILE_NAME, "$FOLDER_DISPLAY%"),
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                uri = ContentUris.withAppendedId(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    cursor.getLong(0)
                )
            }
        }
        val target = uri ?: run {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, FILE_NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        }
        resolver.openOutputStream(target, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } ?: return
        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        resolver.update(target, done, null, null)
    }

    /** Android 8–9: public Documents folder (WRITE_EXTERNAL_STORAGE), app-specific fallback. */
    private fun writeToPublicLegacy(context: Context, content: String) {
        val publicOk = runCatching {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                FOLDER_DISPLAY
            )
            dir.mkdirs()
            File(dir, FILE_NAME).writeText(content, Charsets.UTF_8)
        }.isSuccess
        if (!publicOk) {
            runCatching {
                val base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
                    ?: context.filesDir
                val dir = File(base, FOLDER_DISPLAY)
                dir.mkdirs()
                File(dir, FILE_NAME).writeText(content, Charsets.UTF_8)
            }
        }
    }

    private fun humanBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    /** Format helper for the My Memory screen capacity card. */
    fun formatBytes(bytes: Long): String = humanBytes(bytes)

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(prefs: SharedPreferences): List<String> {
        val raw = prefs.getString(KEY_FACTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun save(prefs: SharedPreferences, facts: List<String>) {
        val arr = JSONArray()
        facts.forEach { arr.put(it) }
        prefs.edit().putString(KEY_FACTS, arr.toString()).apply()
    }

    private fun extractFacts(msg: String): List<String> {
        val facts = linkedSetOf<String>()

        Regex("""(?i)\bmy name is ([A-Za-z][A-Za-z .]{1,26})""").find(msg)
            ?.groupValues?.get(1)?.trim()
            ?.split(Regex("""\s+"""))?.take(3)?.joinToString(" ")
            ?.let { if (it.isNotBlank()) facts += "Name: $it" }

        Regex("""(?i)mera\s+naam\s+([A-Za-z][A-Za-z .]{1,24}?)\s*(hai|ho|hoon)""").find(msg)
            ?.groupValues?.get(1)?.trim()
            ?.let { if (it.isNotBlank()) facts += "Name: $it" }

        Regex("""(?i)\bclass\s+(9th|10th|11th|12th|9|10|11|12)\b""").find(msg)
            ?.groupValues?.get(1)?.trim()
            ?.let { raw ->
                val normalized = if (raw.endsWith("th", ignoreCase = true)) raw else "${raw}th"
                facts += "Class: $normalized"
            }

        for ((name, re) in examChecks) {
            if (re.containsMatchIn(msg)) facts += "Target exam: $name"
        }

        Regex("""(?i)\b(cbse|icse)\s+(board|class)?""").find(msg)
            ?.groupValues?.get(1)?.trim()
            ?.let { facts += "Board: ${it.uppercase()}" }

        Regex("""(?i)my\s+favou?rite\s+subject(?:\s+is)?\s+(?:is\s+)?([A-Za-z]{3,15})""").find(msg)
            ?.groupValues?.get(1)?.trim()
            ?.let { if (it.isNotBlank()) facts += "Favourite subject: $it" }

        // Preferred reply language — single updatable fact so the tutor always answers
        // in the language the student actually writes in.
        val hinglishHits = hinglishSignalRegex.findAll(msg).count()
        val englishHits = englishSignalRegex.findAll(msg).count()
        val language = when {
            devanagariRegex.containsMatchIn(msg) -> "Language: Hindi (reply in Devanagari Hindi)"
            hinglishHits >= 2 -> "Language: Hinglish (reply in natural Roman Hinglish)"
            hinglishHits == 0 && englishHits >= 3 -> "Language: English (reply in English)"
            else -> null
        }
        language?.let { facts += it }

        // How deeply the student wants explanations — single updatable fact.
        val level = when {
            simpleLevelRegex.containsMatchIn(msg) ->
                "Explanation level: prefers simple explanations — everyday words, short steps, one example at a time"
            deepLevelRegex.containsMatchIn(msg) ->
                "Explanation level: prefers detailed in-depth explanations with derivations and edge cases"
            else -> null
        }
        level?.let { facts += it }

        return facts.toList()
    }
}
