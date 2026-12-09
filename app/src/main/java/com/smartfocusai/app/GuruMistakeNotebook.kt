package com.smartfocusai.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

internal data class GuruMistake(
    val id: String,
    val topic: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val selectedIndex: Int,
    val explanation: String,
    val missedCount: Int,
    val reviewCount: Int,
    val nextReviewAt: Long,
    val mastered: Boolean
)

/** Local-only missed-quiz notebook. Questions and answers never leave the device through this store. */
internal object GuruMistakeNotebook {
    const val PREFS_NAME = "smart_focus_mistake_notebook"
    private const val KEY = "mistakes_v1"
    private const val LIMIT = 150
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun idFor(topic: String, question: String): String {
        val bytes = (topic.trim().lowercase() + "\n" + question.trim().lowercase()).toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(bytes).take(12).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun load(prefs: SharedPreferences): List<GuruMistake> = runCatching {
        val arr = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val optionsArray = o.optJSONArray("options") ?: JSONArray()
                val options = (0 until optionsArray.length()).map { optionsArray.optString(it) }
                val correct = o.optInt("correctIndex", -1)
                if (o.optString("question").isBlank() || correct !in options.indices) continue
                add(GuruMistake(
                    id = o.optString("id"),
                    topic = o.optString("topic"),
                    question = o.optString("question"),
                    options = options,
                    correctIndex = correct,
                    selectedIndex = o.optInt("selectedIndex", -1),
                    explanation = o.optString("explanation"),
                    missedCount = o.optInt("missedCount", 1),
                    reviewCount = o.optInt("reviewCount", 0),
                    nextReviewAt = o.optLong("nextReviewAt", 0),
                    mastered = o.optBoolean("mastered", false)
                ))
            }
        }
    }.getOrDefault(emptyList())

    private fun save(prefs: SharedPreferences, entries: List<GuruMistake>) {
        val arr = JSONArray()
        entries.take(LIMIT).forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id); put("topic", m.topic); put("question", m.question)
                put("options", JSONArray(m.options)); put("correctIndex", m.correctIndex)
                put("selectedIndex", m.selectedIndex); put("explanation", m.explanation)
                put("missedCount", m.missedCount); put("reviewCount", m.reviewCount)
                put("nextReviewAt", m.nextReviewAt); put("mastered", m.mastered)
            })
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    /** Unknown-answer MCQs and correct choices are intentionally not logged as mistakes. */
    fun recordWrong(prefs: SharedPreferences, topic: String, item: GuruMcqItem, picked: Int, now: Long = System.currentTimeMillis()): Boolean {
        if (item.options.size > 8 || item.correctIndex !in item.options.indices ||
            picked !in item.options.indices || picked == item.correctIndex) return false
        val cleanTopic = topic.trim().take(160)
        val question = item.question.trim().take(500)
        if (question.isBlank()) return false
        val id = idFor(cleanTopic, question)
        val previous = load(prefs)
        val existing = previous.firstOrNull { it.id == id }
        val entry = GuruMistake(
            id, cleanTopic, question, item.options.take(8).map { it.take(400) }, item.correctIndex, picked,
            item.explanation.take(800), (existing?.missedCount ?: 0) + 1, 0, now, false
        )
        save(prefs, listOf(entry) + previous.filterNot { it.id == id })
        return true
    }

    /** Manual review schedules the next revisit in 1, 3, 7, then 14 days; no notifications are sent. */
    fun markReviewed(prefs: SharedPreferences, id: String, now: Long = System.currentTimeMillis()) {
        val delays = intArrayOf(1, 3, 7, 14)
        save(prefs, load(prefs).map { m ->
            if (m.id != id) m else {
                val delay = delays[m.reviewCount.coerceIn(0, delays.lastIndex)]
                m.copy(reviewCount = m.reviewCount + 1, nextReviewAt = now + delay * DAY_MS)
            }
        })
    }

    fun setMastered(prefs: SharedPreferences, id: String, mastered: Boolean) {
        save(prefs, load(prefs).map { if (it.id == id) it.copy(mastered = mastered) else it })
    }

    fun delete(prefs: SharedPreferences, id: String) = save(prefs, load(prefs).filterNot { it.id == id })
}
