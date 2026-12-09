package com.smartfocusai.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Free, fully on-device long-term memory for the AI tutor.
 *
 * Facts the student introduces about themselves (name, class, target exam, board,
 * favourite subject…) are extracted with lightweight local regexes, deduplicated and
 * stored in SharedPreferences — no server, no API cost, nothing leaves the phone.
 * On every send the memory block is appended to the system instruction so the model
 * can personalise answers naturally.
 *
 * The student stays in control: sending "forget memory" / "clear memory" wipes it.
 */
internal object SmartFocusMemory {

    private const val PREFS = "smart_focus_ai_memory"
    private const val KEY_FACTS = "facts_json"
    private const val MAX_FACTS = 12

    private val clearCommandRegex = Regex(
        """(?i)^\s*(forget|clear|reset|delete)\s+(your\s+)?(all\s+)?(user\s+)?memory\b|^\s*memory\s+(clear|forget|reset)\b|^\s*yaad\s+mat\s+rakh"""
    )

    /** Facts that are single-value preferences: a new reading replaces the old one. */
    private val updatablePrefixes = listOf("Language:", "Explanation level:")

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
        "CAT" to Regex("""(?i)\bcat\s+exam\b|\bmba\s+entrance\b"""),
        "NDA" to Regex("""(?i)\bnda\b""")
    )

    /** Extracts facts from an outgoing user message and persists new ones. */
    fun ingest(context: Context, message: String) {
        val msg = message.trim()
        if (msg.isEmpty()) return
        val prefs = prefs(context)
        if (clearCommandRegex.containsMatchIn(msg)) {
            save(prefs, emptyList())
            return
        }
        val facts = extractFacts(msg)
        if (facts.isEmpty()) return
        val existing = load(prefs).toMutableList()
        var changed = false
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
                existing.add(fact)
                changed = true
            }
        }
        while (existing.size > MAX_FACTS) {
            existing.removeAt(0)
            changed = true
        }
        if (changed) save(prefs, existing)
    }

    /** Returns the memory block to append to the system instruction ("" when empty). */
    fun recall(context: Context): String {
        val facts = load(prefs(context))
        if (facts.isEmpty()) return ""
        return facts.joinToString("\n") { "- $it" }
    }

    fun clear(context: Context) {
        save(prefs(context), emptyList())
    }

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
