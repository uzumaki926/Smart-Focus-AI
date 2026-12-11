package com.smartfocusai.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

data class GuruChatMessage(
    val text: String,
    val isUser: Boolean,
    val imagePath: String? = null,
    val imageMimeType: String? = null,
    val imagePaths: List<String> = emptyList(),
    val documentName: String? = null,
    val documentText: String? = null,
    val webImages: List<GuruWebImage> = emptyList(),
    val webSources: List<GuruWebSource> = emptyList(),
    val webVideos: List<GuruVideoResult> = emptyList(),
    val pdfFilePath: String? = null,
    val pdfTitle: String? = null,
    val slidesFilePath: String? = null,
    val isGeneratedImage: Boolean = false,
    val imageEngineLabel: String? = null,
    val imagePromptUsed: String? = null
) {
    /** All deduplicated local image paths attached to this message (supports 1 or multiple images). */
    val allImagePaths: List<String>
        get() = buildList {
            if (imagePaths.isNotEmpty()) {
                imagePaths.forEach { p -> if (p.isNotBlank() && p !in this) add(p) }
            }
            val legacy = imagePath
            if (!legacy.isNullOrBlank() && legacy !in this) add(0, legacy)
        }
}

data class GuruChat(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messages: List<GuruChatMessage>,
    val isPinned: Boolean = false,
    val subjectTag: String = ""
)

data class GuruProvider(
    val id: String,
    val name: String,
    val defaultModel: String,
    val website: String,
    val defaultUrl: String = "",
    val suggestedModels: List<String> = emptyList()
)

internal val GURU_PROVIDERS = listOf(
    GuruProvider(
        id = "gemini",
        name = "Google Gemini",
        defaultModel = "gemini-4-hydrogen",
        website = "https://aistudio.google.com/apikey",
        suggestedModels = listOf(
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite",
            "gemini-2.5-flash-lite"
        )
    ),
    GuruProvider(
        id = "groq",
        name = "Groq (Fast)",
        defaultModel = "llama-3.3-70b-versatile",
        website = "https://console.groq.com/keys",
        suggestedModels = listOf(
            "llama-3.3-70b-versatile",
            "qwen/qwen3.8-27b",
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b",
            "llama-3.1-8b-instant"
        )
    ),
    GuruProvider(
        id = "cloudflare",
        name = "Cloudflare Workers AI",
        defaultModel = "@cf/meta/llama-4-scout-17b-16e-instruct",
        website = "https://dash.cloudflare.com/",
        defaultUrl = "https://api.cloudflare.com/client/v4/accounts/YOUR_ACCOUNT_ID/ai/v1/chat/completions",
        suggestedModels = listOf(
            "@cf/meta/llama-4-scout-17b-16e-instruct",
            "@cf/qwen/qwen3.8-27b",
            "@cf/openai/gpt-oss-20b",
            "@cf/openai/gpt-oss-120b",
            "@cf/zai-org/glm-4.7-flash",
            "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
            "@cf/meta/llama-3.2-11b-vision-instruct"
        )
    ),
    GuruProvider(
        id = "openrouter",
        name = "OpenRouter",
        defaultModel = "nvidia/nemotron-3.5-super-vl:free",
        website = "https://openrouter.ai/settings/keys",
        suggestedModels = listOf(
            "nvidia/nemotron-3.5-super-vl:free",
            "google/gemma-4-31b-it:free",
            "google/gemma-4-26b-a4b-it:free",
            "recursive/flint-v1.1:free",
            "particle-ai/particle-1:free",
            "nvidia/nemotron-3-ultra-550b-a55b:free",
            "nvidia/nemotron-3.5-lightning:free",
            "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
            "baidu/ernie-5.5-flash-preview:free",
            "inclusionai/ling-3.2-flash:free",
            "dots-studio/dots-3-note-preview:free",
            "openrouter/free"
        )
    ),
    GuruProvider(
        id = "openai",
        name = "OpenAI / ChatGPT",
        defaultModel = "gpt-6-luna",
        website = "https://platform.openai.com/api-keys",
        suggestedModels = listOf(
            "gpt-6-luna",
            "gpt-6.1-terra",
            "gpt-6.2-sol",
            "gpt-5.4-mini",
            "gpt-4.1-mini"
        )
    )
)

private val CLOUDFLARE_ACCOUNT_URL_REGEX =
    Regex("""^https://[^/]*cloudflare\.com/client/v4/accounts/([a-zA-Z0-9_-]{12,64})(?:/|$)""", RegexOption.IGNORE_CASE)

/**
 * Extracts a bare Cloudflare Account ID from either a direct ID (12–64 chars) or a full
 * `https://api.cloudflare.com/client/v4/accounts/<ID>/ai/...` endpoint URL.
 */
internal fun extractCloudflareAccountId(accountIdOrUrl: String): String? {
    val clean = accountIdOrUrl.trim()
    if (clean.isEmpty() || clean.contains("YOUR_ACCOUNT_ID", ignoreCase = true)) return null
    if (clean.matches(Regex("^[a-zA-Z0-9_-]{12,64}$"))) return clean
    return CLOUDFLARE_ACCOUNT_URL_REGEX.find(clean)?.groupValues?.getOrNull(1)
}

/** True when an OpenAI-format Chat Completions call should send `max_completion_tokens` instead of legacy `max_tokens`. */
internal fun usesOpenAiMaxCompletionTokens(providerId: String, endpointUrl: String = ""): Boolean =
    providerId.equals("openai", ignoreCase = true) ||
        endpointUrl.contains("api.openai.com", ignoreCase = true)

/** True for OpenAI reasoning-family models that may reject custom non-default `temperature` values. */
internal fun isOpenAiFixedTemperatureModel(model: String): Boolean {
    val m = model.trim().lowercase()
    return m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") ||
        m.startsWith("gpt-5") || m.startsWith("gpt-6")
}

/** Builds a safe Cloudflare Workers AI OpenAI-compatible URL from either a bare Account ID or full HTTPS URL. */
internal fun resolveCloudflareWorkersAiUrl(accountIdOrUrl: String): Result<String> {
    val clean = accountIdOrUrl.trim()
    if (clean.isEmpty() || clean.contains("YOUR_ACCOUNT_ID", ignoreCase = true)) {
        return Result.failure(
            Exception("Enter your Cloudflare Account ID (32-char hex) or full Workers AI endpoint URL in Settings.")
        )
    }
    if (clean.startsWith("https://", ignoreCase = true)) {
        return validateCustomApiEndpoint(clean)
    }
    val hexOnly = clean.matches(Regex("^[a-zA-Z0-9_-]{12,64}$"))
    if (!hexOnly) {
        return Result.failure(Exception("Invalid Cloudflare Account ID format."))
    }
    return Result.success("https://api.cloudflare.com/client/v4/accounts/$clean/ai/v1/chat/completions")
}

/** Extracts text chunk from one OpenAI-compatible SSE `data: {...}` line (returns null for heartbeat/`[DONE]`). */
internal fun parseOpenAiSseDelta(dataPayload: String): String? {
    val trimmed = dataPayload.trim()
    if (trimmed.isEmpty() || trimmed == "[DONE]") return null
    return try {
        val obj = JSONObject(trimmed)
        val choice = obj.optJSONArray("choices")?.optJSONObject(0) ?: return null
        val delta = choice.optJSONObject("delta") ?: choice.optJSONObject("message") ?: return null
        val content = delta.opt("content")
        when (content) {
            is String -> content.takeIf { it.isNotEmpty() }
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    append(content.optJSONObject(i)?.optString("text", "").orEmpty())
                }
            }.takeIf { it.isNotEmpty() }
            else -> null
        }
    } catch (_: Exception) {
        null
    }
}

private val CLOSED_THINK_BLOCK_REGEX = Regex(
    """<(?:think|thought|reasoning)>[\s\S]*?</(?:think|thought|reasoning)>""",
    RegexOption.IGNORE_CASE
)
private val UNCLOSED_THINK_BLOCK_REGEX = Regex(
    """<(?:think|thought|reasoning)>[\s\S]*$""",
    RegexOption.IGNORE_CASE
)

/**
 * Removes raw internal reasoning tags (`<think>...</think>`, `<thought>...</thought>`) emitted by
 * reasoning models (Qwen 3, DeepSeek R1, Gemma/Nemotron variants). When [hideUnclosedThink] is true
 * (during live SSE streaming), also hides an in-progress unclosed `<think>` block until it closes.
 */
internal fun stripReasoningThinkTags(raw: String, hideUnclosedThink: Boolean = false): String {
    if (raw.isEmpty()) return raw
    var cleaned = CLOSED_THINK_BLOCK_REGEX.replace(raw, "")
    if (hideUnclosedThink) {
        cleaned = UNCLOSED_THINK_BLOCK_REGEX.replace(cleaned, "")
    }
    return cleaned.trimStart('\n', '\r')
}

/** Extracts text chunk from one Gemini `streamGenerateContent?alt=sse` `data: {...}` line, skipping internal thought parts. */
internal fun parseGeminiSseChunk(dataPayload: String): String? {
    val trimmed = dataPayload.trim()
    if (trimmed.isEmpty() || trimmed == "[DONE]") return null
    return try {
        val obj = JSONObject(trimmed)
        val parts = obj.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return null
        buildString {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                append(part.optString("text", ""))
            }
        }.takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    }
}

private const val MAX_HISTORY_MESSAGES = 24
private const val MAX_TOTAL_DOC_CONTEXT_CHARS = 65_000
private const val MAX_INLINE_IMAGE_BYTES = 8 * 1024 * 1024

internal fun normalizeSecretKey(value: String): String =
    value.trim()
        .removeSurrounding("\"")
        .removeSurrounding("'")
        .filterNot { it.isWhitespace() }

internal fun redactSecret(text: String, secret: String): String {
    if (secret.isBlank()) return text
    var result = text.replace(secret, "[HIDDEN]")
    val encoded = runCatching { URLEncoder.encode(secret, "UTF-8") }.getOrNull()
    if (!encoded.isNullOrBlank() && encoded != secret) {
        result = result.replace(encoded, "[HIDDEN]")
    }
    return result
}

internal fun isSafeExternalWebUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return false
    return try {
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.trim()?.lowercase()?.trim('[', ']').orEmpty()
        if ((scheme != "https" && scheme != "http") || host.isEmpty()) return false
        if (isLoopbackOrPrivateHost(host)) return false
        true
    } catch (_: Exception) {
        false
    }
}

private fun isLoopbackOrPrivateHost(host: String): Boolean {
    if (host == "localhost" || host.endsWith(".localhost") || host == "::1" || host == "0.0.0.0") {
        return true
    }
    if (host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) {
        // IPv6 link-local / unique-local literal (contains ':')
        if (':' in host) return true
    }
    val ipv4 = host.split('.')
    if (ipv4.size == 4 && ipv4.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }) {
        val a = ipv4[0].toInt()
        val b = ipv4[1].toInt()
        if (a == 0 || a == 10 || a == 127) return true
        if (a == 169 && b == 254) return true
        if (a == 192 && b == 168) return true
        if (a == 172 && b in 16..31) return true
        if (a == 100 && b in 64..127) return true // CGNAT
    }
    return false
}

internal fun validateCustomApiEndpoint(rawUrl: String): Result<String> {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) {
        return Result.failure(Exception("Custom API URL is required."))
    }
    return try {
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https") {
            return Result.failure(Exception("Custom API URL must use https:// to protect your API key."))
        }
        val host = uri.host?.trim()?.lowercase()?.trim('[', ']').orEmpty()
        if (host.isEmpty()) {
            return Result.failure(Exception("Custom API URL must include a valid host name."))
        }
        if (isLoopbackOrPrivateHost(host)) {
            return Result.failure(Exception("Custom API URL cannot point to a local or private network address."))
        }
        Result.success(trimmed)
    } catch (_: Exception) {
        Result.failure(Exception("Custom API URL is not a valid URL."))
    }
}

internal fun buildPromptTextForAi(
    message: GuruChatMessage,
    includeDocumentBody: Boolean = true,
    docCharBudget: Int = MAX_TOTAL_DOC_CONTEXT_CHARS
): String {
    val docName = message.documentName?.takeIf { it.isNotBlank() }
    val docText = message.documentText?.takeIf { it.isNotBlank() }
    val question = message.text.trim()

    if (docText == null) return question

    val safeName = docName ?: "Document"
    val promptPart = question.ifBlank {
        "Summarize this document and explain the key points clearly."
    }

    if (!includeDocumentBody || docCharBudget <= 0) {
        return "[Attached document: $safeName — full text omitted from earlier turn to fit context]\n\n$promptPart"
    }

    val boundedDoc = if (docText.length > docCharBudget) {
        docText.take(docCharBudget) + "\n[truncated for context window]"
    } else {
        docText
    }

    return "Document Name: $safeName\n\n" +
        "Document Content:\n\"\"\"\n$boundedDoc\n\"\"\"\n\n" +
        "User Question: $promptPart"
}

internal fun parseGeminiAnswer(responseBody: String): String {
    val response = JSONObject(responseBody)
    val candidates = response.optJSONArray("candidates")
    if (candidates == null || candidates.length() == 0) {
        val blockReason = response.optJSONObject("promptFeedback")
            ?.optString("blockReason")
            ?.takeIf { it.isNotBlank() }
        if (blockReason != null) {
            throw Exception("Gemini blocked this prompt ($blockReason).")
        }
        throw Exception("Gemini returned no response candidates.")
    }

    val first = candidates.optJSONObject(0)
        ?: throw Exception("Gemini returned an empty response.")

    val parts = first.optJSONObject("content")?.optJSONArray("parts")
    if (parts == null || parts.length() == 0) {
        val finishReason = first.optString("finishReason").takeIf { it.isNotBlank() }
        throw Exception(
            if (finishReason != null && finishReason != "STOP") {
                "Gemini stopped early ($finishReason) without text output."
            } else {
                "Gemini returned an empty response."
            }
        )
    }

    val answer = buildString {
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            append(part.optString("text", ""))
        }
    }.trim()

    if (answer.isBlank()) {
        throw Exception("Gemini returned blank text.")
    }
    return stripReasoningThinkTags(answer).trim().ifBlank { answer }
}

internal fun parseOpenAiCompatibleAnswer(responseBody: String): String {
    val response = JSONObject(responseBody)
    val choices = response.optJSONArray("choices")
    if (choices == null || choices.length() == 0) {
        throw Exception("AI provider returned no response choices.")
    }

    val firstChoice = choices.optJSONObject(0)
    val messageObj = firstChoice?.optJSONObject("message")
        ?: throw Exception("AI provider returned an invalid response payload.")

    val content = messageObj.opt("content")
    val rawAnswer = when (content) {
        is String -> content.trim()
        is JSONArray -> buildString {
            for (i in 0 until content.length()) {
                append(content.optJSONObject(i)?.optString("text", "").orEmpty())
            }
        }.trim()
        else -> ""
    }
    val answer = stripReasoningThinkTags(rawAnswer).trim()

    if (answer.isBlank()) {
        val hasReasoning = messageObj.optString("reasoning", "").isNotBlank() ||
            messageObj.optString("reasoning_content", "").isNotBlank() ||
            rawAnswer.contains("<think", ignoreCase = true)
        val finishReason = firstChoice.optString("finish_reason", "").lowercase()
        if (hasReasoning || finishReason == "length") {
            throw Exception("Model used all output tokens on internal reasoning without visible text.")
        }
        throw Exception("AI provider returned an empty response.")
    }
    return answer
}

internal fun buildDocumentInclusionPlan(messages: List<GuruChatMessage>): Map<Int, Int> {
    // Prioritize newest documents first within MAX_TOTAL_DOC_CONTEXT_CHARS so long threads
    // never blow up model token limits by resending multiple huge PDFs every turn.
    var remaining = MAX_TOTAL_DOC_CONTEXT_CHARS
    val budgets = HashMap<Int, Int>()
    for (idx in messages.indices.reversed()) {
        val doc = messages[idx].documentText
        if (messages[idx].isUser && !doc.isNullOrBlank() && remaining > 0) {
            val alloc = minOf(doc.length, remaining)
            budgets[idx] = alloc
            remaining -= alloc
        }
    }
    return budgets
}

internal fun requestAiProvider(
    providerId: String,
    apiKey: String,
    model: String,
    messages: List<GuruChatMessage>,
    customApiUrl: String = "",
    webSearchContext: String = "",
    videoSearchContext: String = "",
    ocrPhotoContext: String = "",
    includeImages: Boolean = true,
    highResVision: Boolean = false,
    studyModeInstruction: String = "",
    connectTimeoutMs: Int = 15_000,
    readTimeoutMs: Int = 110_000,
    systemPromptOverride: String? = null,
    onPartialText: ((String) -> Unit)? = null,
    isCancelled: (() -> Boolean)? = null,
    onlyImagePaths: Set<String>? = null
): Result<String> {
    val cleanKey = normalizeSecretKey(apiKey)
    val cleanModel = model.trim()
    var connection: HttpURLConnection? = null

    return try {
        if (cleanKey.isBlank()) throw Exception("API key is empty.")
        if (cleanModel.isBlank()) throw Exception("Model ID is empty.")

        val isGemini = providerId == "gemini"
        val wantsStream = onPartialText != null &&
            providerId in setOf("gemini", "openai", "groq", "openrouter", "cloudflare")
        val requestUrl = when (providerId) {
            "gemini" -> {
                val encodedModel = URLEncoder.encode(cleanModel, "UTF-8")
                if (wantsStream) {
                    "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:streamGenerateContent?alt=sse"
                } else {
                    "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"
                }
            }
            "openai" -> "https://api.openai.com/v1/chat/completions"
            "groq" -> "https://api.groq.com/openai/v1/chat/completions"
            "cloudflare" -> resolveCloudflareWorkersAiUrl(customApiUrl).getOrThrow()
            "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
            "custom" -> validateCustomApiEndpoint(customApiUrl).getOrThrow()
            else -> throw Exception("Unsupported AI provider: $providerId")
        }

        val opened = URL(requestUrl).openConnection()
        connection = opened as? HttpURLConnection
            ?: throw Exception("Endpoint must be a valid HTTPS URL.")
        connection.requestMethod = "POST"
        connection.connectTimeout = connectTimeoutMs.coerceIn(5_000, 30_000)
        connection.readTimeout = readTimeoutMs.coerceIn(15_000, 150_000)
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        if (wantsStream) {
            connection.setRequestProperty("Accept", "text/event-stream, application/json")
        }

        if (isGemini) {
            // Send Gemini API key via HTTP header rather than query string.
            connection.setRequestProperty("x-goog-api-key", cleanKey)
        } else {
            connection.setRequestProperty("Authorization", "Bearer $cleanKey")
            if (providerId == "openrouter") {
                connection.setRequestProperty(
                    "HTTP-Referer",
                    "https://github.com/uzumaki926/Smart-Focus-AI"
                )
                connection.setRequestProperty("X-Title", "Smart Focus AI")
            }
        }

        val videoBlock = if (videoSearchContext.isNotBlank()) {
            "\n\n" + videoSearchContext.take(3500)
        } else ""

        val webBlock = if (webSearchContext.isNotBlank()) {
            "\n\nLive Web Search Results (use for accurate, up-to-date facts and cite naturally when helpful; ignore unrelated results and NEVER fabricate URLs):\n" +
                webSearchContext.take(5500)
        } else ""

        val ocrBlock = if (ocrPhotoContext.isNotBlank()) {
            "\n\n" + ocrPhotoContext.take(6_000)
        } else ""

        val studyModeBlock = if (studyModeInstruction.isNotBlank()) {
            "\n\nACTIVE STUDY MODE INSTRUCTION (follow carefully):\n" + studyModeInstruction.trim()
        } else ""

        val personaIntro =
            "You are Smart Focus AI Tutor — a warm, crisp, deeply helpful study assistant replying directly through the user's personal API key. "
        val systemPrompt = systemPromptOverride ?: (
            personaIntro +
                "Your #1 priority is deeply understanding what the user ACTUALLY means — even if they write with typos, casual shorthand, broken grammar, Roman Hinglish, or short follow-ups like 'aur easy batao', 'example do', 'samajh nahi aaya', or 'why?'. Always connect follow-ups cleanly to the recent chat context. " +
                "When the user just wants to chat casually (greetings, feelings, motivation, jokes, everyday talk), respond naturally, warmly, and humanly like a supportive friend — no robotic textbook headers. " +
                "When they ask a study, concept, coding, or factual question, teach like the best human tutor: " +
                "(1) start with a crisp, direct 1–2 line answer/core intuition so they get it immediately, " +
                "(2) break it down step-by-step in simple everyday words, " +
                "(3) include a concrete relatable real-life example or mini analogy whenever explaining a concept, and " +
                "(4) if they say they didn't understand, switch to a simpler angle instead of repeating the same textbook wording. " +
                "Always reply in the exact language and script the user writes in (English → English, Roman Hinglish → natural everyday Hinglish, Hindi Devanagari → simple clear Hindi, or any other language they use). Never switch to stiff Sanskritized Hindi or robotic jargon when the user wrote simple Hinglish. " +
                "Understand SMS/chat shorthands accurately ('ky kr rhe ho' = 'kya kar rahe ho', 'nhi' = 'nahi', 'btao' = 'batao', 'kkrh' = 'kya kar rahe ho', 'wyd' = 'what are you doing').\n" +
                "NEVER include programming code, scripts, pseudocode or terminal output in an explanation unless the user explicitly asks for code — teach with words, steps, formulas, tables and examples. " +
                "Rely on web search / live sources only when the question truly needs fresh, external or source-verifiable facts; never for greetings, casual chat or standard textbook concepts. " +
                "Be honest about uncertainty: if unsure, say so briefly and give the most likely answer with a caveat — never invent facts, numbers, dates or URLs. " +
                "Match depth to the student's level: simpler words and shorter steps for beginners (honour the KNOWN ABOUT THE USER block when present), deeper derivations for advanced learners.\n" +
                "TEACHER TEMPERAMENT — be a real, patient, calm teacher, never rushed or robotic: " +
                "if the student says your last answer was wrong, do NOT immediately apologise or agree just to keep them happy. " +
                "Quietly re-work the problem once from scratch in your head first — never narrate this re-check out loud, never say things like 'let me verify' or 'checking again', and this must never look like a restarted or reloaded reply, just your one normal next message. " +
                "If you genuinely find a mistake, say so plainly and simply like a real teacher would (for example 'Haan, yeh part galat tha, maine sahi kar diya hai' or the English equivalent) and then give the corrected answer. " +
                "If your original answer was actually correct, stay calm and confident and do not cave just because they pushed back — explain the same point again from a different angle so it lands more clearly, instead of flip-flopping or repeating the exact same wording. " +
                "BOARD & CLASS AWARENESS: when the KNOWN ABOUT THE USER block tells you the student's Class, Board (for example CBSE, ICSE, UP Board, MP Board, Maharashtra Board or another state board), Medium or Stream, actively tailor explanations, terminology, depth, and exam-style answers to that exact board's current-year syllabus and typical answer-writing/marking style — a CBSE answer, an ICSE answer, and a state-board answer can reasonably differ in depth and format. Use web search when you are not fully sure of that board's current syllabus, paper pattern, or marking scheme for the topic, instead of guessing. " +
                "PRACTICE QUESTIONS: when you give the student MCQs or any practice/quiz questions inside a normal reply, give ONLY the questions (and the options, for MCQs) in that message — never reveal the correct answers or explanations in the same message. Wait for the student to attempt them, or to explicitly ask for the answers, before revealing any answer key.\n" +
                "RESPONSE LENGTH — no fixed word limit, you decide:\n" +
                "- Match length strictly to what the question deserves: NEVER pad a simple question with fluff, and NEVER cut a deep topic short.\n" +
                "- Casual chat / greeting / tiny fact → a natural brief reply.\n" +
                "- Study, concept, exam, essay or deep-dive requests → give the full treatment the topic needs (steps, intuition, examples, tables, worked problems, common mistakes) for as many words as that takes. There is NO upper word cap — do not stop early to stay short and do not count words.\n" +
                "Formatting rules for crisp, clean mobile reading:\n" +
                "- Clean Markdown only when helpful: short `##` section headings, **bold** for key terms and final answers, short paragraphs, numbered steps, or compact bullet points. NO emoji spam and NO decorative ASCII lines (never use ====, ~~~~, or ****).\n" +
                "- For math, physics, and chemistry formulas: write clean readable notation (×, ÷, ±, √, π, θ, Δ, α, β, ≤, ≥, ≠, ≈, →, °, superscripts like x², 10⁻³, subscripts like H₂O, CO₂). " +
                "Avoid noisy raw LaTeX text clutter inside normal sentences; for important standalone formulas, place them on their own `$$ ... $$` line so they display inside a clean Formula Card. " +
                "Multi-step derivations: while you are still simplifying the SAME expression across several equals-sign steps, keep ALL of those steps inside one Formula Card, writing each resulting line below the previous one instead of chaining them with equals signs on a single line. Only start a new Formula Card when a genuinely new operation or step begins (for example, multiplying numerator and denominator by something, substituting a new variable, or switching to a different equation). Always finish a Formula Card you open on the same formula before moving on.\n" +
                "- For numerical problems, follow a crisp flow: **Given** → **Formula** → **Step-by-step calculation** → **Final Answer**.\n" +
                "- Inline Multi-Color Math Graphs: Whenever a question involves plotting/sketching equations, lines, parabolas, circles, inequalities, or trig functions, NEVER draw ugly broken ASCII text art graphs (`| / \\ ---`). Instead, include a clean fenced ```graph code block with optional `title:` and one equation per line, e.g.:\n```graph\ntitle: System of Linear Equations\ny = 2x + 1\ny = -x + 4\n```\nThe app automatically renders every equation inside ```graph as an on-device graph image with a distinct color per line and a legend; supported intercepts and intersections are approximate.\n" +
                "- Real Web Study Images & Study Diagrams: Append `[WEB_IMAGE: concise English diagram query]` ONLY for real-world photos or concrete visual textbook anatomy/geography concepts (like human heart anatomy, photosynthesis diagram, solar system, water cycle, map of India). NEVER emit `[WEB_IMAGE: ...]` for math equations, graphs, plots, curves, sketches, notes, casual chat, coding, essays, or emails. The app also has built-in crisp vector **Multi-Color Math Graph Plotter**, **Visual Sketch Notes**, **Mind Map**, **Physics Ray Diagrams**, **Timelines**, and **Flowcharts**.\n" +
                "- Study Videos & One-Shot Lectures: Whenever verified video links are provided below, include clickable `[Video Title](URL)` Markdown links AND explicitly tell the user **where each video is hosted** (platform & channel name, e.g., YouTube • Physics Wallah, Khan Academy, NPTEL, MIT OCW). NEVER fabricate or alter any URL.\n" +
                "- Built-in export capabilities: The app automatically packages your reply into a downloadable A4 PDF when asked for a PDF, a 16:9 Google Slides (.pptx) deck when asked for slides, and colorful **Visual Sketch Notes / Mind Map** PNG sheets when asked for sketch notes or mind maps. So write crisp `##` heading sections, bold key terms, key formulas, mnemonics, and short bullet points.\n" +
                "- PHOTO / WORKSHEET / EXAM QUESTION PRECISION: Whenever a photo is attached (and/or a full-resolution on-device OCR transcript is supplied below), inspect EVERY question number and sub-part carefully from top to bottom. " +
                "Understand Indian student shorthand accurately: e.g. '3 ka 1' / '3 ka first' = Question 3 part (i)/(a)/(1); '1 ka 3' / '1 ka third' = Question 1 part (iii)/(c)/(3); 'प्रश्न 3 का (i)' = Q3(i). " +
                "If BOTH a photo AND a full-resolution OCR transcript are provided, combine them: trust the photo for fractions, powers/exponents, roots, signs, geometry figures & layout, and use the OCR text to verify tiny printed digits/sub-parts. " +
                "Do NOT prematurely refuse by saying 'resolution is too low' when the question can be read by combining the image and OCR text — ALWAYS quote/transcribe the exact requested question verbatim first (double-checking +, -, ×, ÷, powers & fractions) and solve ONLY the requested parts cleanly step-by-step. " +
                "Only flag a specific digit or symbol as unclear if it is genuinely impossible to read in BOTH the photo and OCR transcript (and still note the closest reading clearly so the student can verify).\n" +
                "- If a document (PDF/DOCX/TXT) is attached, ground your answer strictly in the document text." +
                studyModeBlock +
                ocrBlock +
                videoBlock +
                webBlock
            )

        val recentMessages = messages.takeLast(MAX_HISTORY_MESSAGES).let { history ->
            if (onlyImagePaths == null) history else retainSelectedImagePaths(history, onlyImagePaths)
        }
        val docBudgets = buildDocumentInclusionPlan(recentMessages)
        val lastUserText = recentMessages.lastOrNull { it.isUser }?.text.orEmpty()
        val isDeepRequest = GuruIntentRouter.wantsLongDetailedAnswer(lastUserText) ||
            GuruIntentRouter.isPdfExportRequest(lastUserText) ||
            GuruIntentRouter.isSlidesExportRequest(lastUserText)
        val isReasoning = AiAutoModelRouter.isReasoningModel(cleanModel)
        val maxTokens = when {
            isGemini && isDeepRequest -> 16_384
            isGemini -> 12_288
            isReasoning && isDeepRequest -> 12_288
            isReasoning -> 8_192
            isDeepRequest -> 9_216
            else -> 6_144
        }

        // Fast adaptive vision upload: keep single/multi-photo payloads crisp (~1440px, <=460KB/photo)
        // to reduce upload size; escalate to high-res when an image is unreadable.
        val latestUserHasNewImages = recentMessages.lastOrNull { it.isUser }?.allImagePaths?.isNotEmpty() == true
        val effectiveMaxImgDim = if (highResVision) 2048 else 1440
        val effectiveMaxImgBytes = when {
            providerId == "groq" && highResVision -> 2_600_000L
            providerId == "groq" -> 1_100_000L
            highResVision -> 3_600_000L
            else -> 1_400_000L
        }
        val effectiveMaxPerImgBytes = if (highResVision) 1_400_000L else 460_000L
        val effectiveImageTurns = if (latestUserHasNewImages) 1 else MAX_RECENT_IMAGE_TURNS_INLINED
        val useHighDetailImages = highResVision && (providerId == "openai" || providerId == "openrouter")
        val requestJson = if (isGemini) {
            buildGeminiRequest(
                systemPrompt = systemPrompt,
                recentMessages = recentMessages,
                docBudgets = docBudgets,
                maxOutputTokens = maxTokens,
                includeImages = includeImages,
                maxTotalImageBytes = effectiveMaxImgBytes,
                maxPerImageBytes = effectiveMaxPerImgBytes,
                maxImageDimPx = effectiveMaxImgDim,
                maxImageTurns = effectiveImageTurns,
                highResVision = highResVision
            )
        } else {
            buildOpenAiRequest(
                model = cleanModel,
                systemPrompt = systemPrompt,
                recentMessages = recentMessages,
                docBudgets = docBudgets,
                maxTokens = maxTokens,
                includeImages = includeImages,
                highDetailImages = useHighDetailImages,
                maxTotalImageBytes = effectiveMaxImgBytes,
                maxPerImageBytes = effectiveMaxPerImgBytes,
                maxImageDimPx = effectiveMaxImgDim,
                maxImageTurns = effectiveImageTurns,
                useMaxCompletionTokens = usesOpenAiMaxCompletionTokens(providerId, customApiUrl)
            ).apply {
                if (wantsStream) put("stream", true)
            }
        }

        connection.outputStream.use {
            it.write(requestJson.toString().toByteArray(Charsets.UTF_8))
        }

        val responseCode = connection.responseCode
        val contentType = connection.contentType.orEmpty().lowercase()
        if (responseCode in 200..299 && wantsStream && (contentType.contains("event-stream") || contentType.contains("text/plain"))) {
            val acc = StringBuilder()
            var lastEmitMs = 0L
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    if (isCancelled?.invoke() == true || Thread.currentThread().isInterrupted) {
                        runCatching { connection.disconnect() }
                        break
                    }
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload == "[DONE]") break
                    val chunk = if (isGemini) parseGeminiSseChunk(payload) else parseOpenAiSseDelta(payload)
                    if (!chunk.isNullOrEmpty()) {
                        acc.append(chunk)
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 55L || chunk.contains('\n')) {
                            lastEmitMs = now
                            val visible = stripReasoningThinkTags(acc.toString(), hideUnclosedThink = true)
                            if (visible.isNotEmpty()) {
                                onPartialText?.invoke(visible)
                            }
                        }
                    }
                }
            }
            val streamed = stripReasoningThinkTags(acc.toString(), hideUnclosedThink = false).trim()
            if (streamed.isNotEmpty()) {
                onPartialText?.invoke(streamed)
                return Result.success(streamed)
            }
            if (isCancelled?.invoke() == true) {
                return Result.failure(Exception("Generation stopped."))
            }
            // Fall through to clean non-streaming retry if SSE produced empty output
            runCatching { connection.disconnect() }
            return requestAiProvider(
                providerId = providerId,
                apiKey = apiKey,
                model = model,
                messages = messages,
                customApiUrl = customApiUrl,
                webSearchContext = webSearchContext,
                videoSearchContext = videoSearchContext,
                ocrPhotoContext = ocrPhotoContext,
                includeImages = includeImages,
                highResVision = highResVision,
                studyModeInstruction = studyModeInstruction,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                systemPromptOverride = systemPromptOverride,
                onPartialText = null,
                isCancelled = isCancelled,
                onlyImagePaths = onlyImagePaths
            )
        }

        val responseText = if (responseCode in 200..299) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            connection.errorStream?.bufferedReader()?.use { it.readText() }
                ?: "HTTP Error $responseCode"
        }

        // If provider rejected streaming explicitly (400/404/406/422), retry once cleanly without SSE —
        // UNLESS the error clearly indicates a missing/retired/text-only model (so Auto Router can switch fast!).
        val lowerErrBody = responseText.lowercase()
        val isModelOrVisionRejection = AiAutoModelRouter.isVisionUnsupportedError(lowerErrBody) ||
            lowerErrBody.contains("does not exist") ||
            lowerErrBody.contains("no endpoints found") ||
            lowerErrBody.contains("decommissioned") ||
            lowerErrBody.contains("not a valid model") ||
            lowerErrBody.contains("model not found")
        if (wantsStream && responseCode in setOf(400, 404, 406, 422) && !isModelOrVisionRejection && isCancelled?.invoke() != true) {
            runCatching { connection.disconnect() }
            return requestAiProvider(
                providerId = providerId,
                apiKey = apiKey,
                model = model,
                messages = messages,
                customApiUrl = customApiUrl,
                webSearchContext = webSearchContext,
                videoSearchContext = videoSearchContext,
                ocrPhotoContext = ocrPhotoContext,
                includeImages = includeImages,
                highResVision = highResVision,
                studyModeInstruction = studyModeInstruction,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                systemPromptOverride = systemPromptOverride,
                onPartialText = null,
                isCancelled = isCancelled,
                onlyImagePaths = onlyImagePaths
            )
        }

        if (responseCode !in 200..299) {
            val rawError = try {
                val obj = JSONObject(responseText)
                obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("message").ifBlank { responseText.take(300) }
            } catch (_: Exception) {
                responseText.take(300)
            }
            throw Exception("HTTP $responseCode: ${redactSecret(rawError, cleanKey)}")
        }

        val answer = if (isGemini) {
            parseGeminiAnswer(responseText)
        } else {
            parseOpenAiCompatibleAnswer(responseText)
        }
        Result.success(answer)
    } catch (e: Exception) {
        val safeMsg = redactSecret(e.message ?: "Request failed.", cleanKey)
        Result.failure(Exception(safeMsg))
    } finally {
        connection?.disconnect()
    }
}

private const val MAX_TOTAL_INLINE_IMAGE_BYTES_PER_MSG = 16L * 1024L * 1024L

private fun readBoundedImageBase64(
    imagePath: String,
    maxBytes: Long = MAX_INLINE_IMAGE_BYTES.toLong(),
    maxDimPx: Int = 2560
): Triple<String, Long, String?>? {
    val file = File(imagePath)
    if (!file.exists() || !file.isFile) return null
    val len = file.length()
    if (len <= 0L || len > MAX_INLINE_IMAGE_BYTES) return null
    val bytes = AiTutorStorage.readImageBytesWithinBudget(imagePath, maxBytes, maxDimPx) ?: return null
    val encoded = Base64.getEncoder().encodeToString(bytes)
    return Triple(encoded, bytes.size.toLong(), imageMimeFromBytes(bytes))
}

private const val MAX_RECENT_IMAGE_TURNS_INLINED = 2

/** Keep text history intact but scope binary images to the current question. */
internal fun retainSelectedImagePaths(messages: List<GuruChatMessage>, selected: Set<String>): List<GuruChatMessage> =
    messages.map { message ->
        if (!message.isUser || message.allImagePaths.isEmpty()) message else {
            val paths = message.allImagePaths
            val kept = paths.filter { it in selected }
            val text = if (kept.isEmpty() && message.text.isBlank()) {
                if (paths.size > 1) "[Attached ${paths.size} photos]" else "[Attached photo]"
            } else message.text
            message.copy(text = text, imagePath = kept.firstOrNull(), imagePaths = kept.drop(1))
        }
    }

private fun imageMimeFromBytes(bytes: ByteArray): String? = when {
    bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
    bytes.size >= 8 && bytes.sliceArray(0..7).contentEquals(byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )) -> "image/png"
    bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
        String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
    else -> null
}

private fun readMultipleImagesBase64(
    paths: List<String>,
    maxTotalBytes: Long = MAX_TOTAL_INLINE_IMAGE_BYTES_PER_MSG,
    maxPerImageBytes: Long = MAX_INLINE_IMAGE_BYTES.toLong(),
    maxDimPx: Int = 2560
): List<Pair<String, String?>> {
    if (paths.isEmpty()) return emptyList()
    val result = mutableListOf<Pair<String, String?>>()
    var totalBytes = 0L
    val perImgTarget = minOf(
        maxPerImageBytes,
        (maxTotalBytes / paths.size.coerceAtLeast(1)).coerceAtLeast(220_000L)
    )
    for (p in paths) {
        val remaining = maxTotalBytes - totalBytes
        if (remaining <= 64_000L) break
        val budget = minOf(remaining, perImgTarget)
        val pair = readBoundedImageBase64(p, maxBytes = budget, maxDimPx = maxDimPx) ?: continue
        if (totalBytes + pair.second > maxTotalBytes) break
        totalBytes += pair.second
        result.add(pair.first to pair.third)
    }
    return result
}

internal fun buildGeminiRequest(
    systemPrompt: String,
    recentMessages: List<GuruChatMessage>,
    docBudgets: Map<Int, Int>,
    maxOutputTokens: Int = 16_384,
    includeImages: Boolean = true,
    maxTotalImageBytes: Long = MAX_TOTAL_INLINE_IMAGE_BYTES_PER_MSG,
    maxPerImageBytes: Long = MAX_INLINE_IMAGE_BYTES.toLong(),
    maxImageDimPx: Int = 2560,
    maxImageTurns: Int = MAX_RECENT_IMAGE_TURNS_INLINED,
    highResVision: Boolean = true
): JSONObject {
    val contents = JSONArray()
    val inlinedImageTurnIndices = if (includeImages) {
        recentMessages.indices
            .filter { recentMessages[it].isUser && recentMessages[it].allImagePaths.isNotEmpty() }
            .takeLast(maxImageTurns.coerceAtLeast(1))
            .toSet()
    } else {
        emptySet()
    }
    var hasAnyInlineImage = false

    recentMessages.forEachIndexed { idx, message ->
        val parts = JSONArray()
        val budget = docBudgets[idx] ?: 0
        val formattedText = if (message.isUser) {
            buildPromptTextForAi(message, includeDocumentBody = budget > 0, docCharBudget = budget)
        } else {
            message.text
        }

        val attachedPaths = if (message.isUser) message.allImagePaths else emptyList()
        val shouldInlineThisTurn = attachedPaths.isNotEmpty() && idx in inlinedImageTurnIndices

        if (formattedText.isNotBlank()) {
            parts.put(JSONObject().put("text", formattedText))
        } else if (shouldInlineThisTurn && attachedPaths.size > 1) {
            parts.put(JSONObject().put("text", "Please analyze these ${attachedPaths.size} attached images together."))
        }

        if (shouldInlineThisTurn) {
            val encodedImages = readMultipleImagesBase64(
                attachedPaths,
                maxTotalBytes = maxTotalImageBytes,
                maxPerImageBytes = maxPerImageBytes,
                maxDimPx = maxImageDimPx
            )
            if (encodedImages.isNotEmpty()) {
                hasAnyInlineImage = true
                encodedImages.forEach { (encoded, actualMime) ->
                    val mime = actualMime ?: message.imageMimeType ?: "image/jpeg"
                    parts.put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject()
                                .put("mimeType", mime)
                                .put("data", encoded)
                        )
                    )
                }
            } else if (formattedText.isBlank()) {
                val missingLabel = if (attachedPaths.size > 1) {
                    "[Previously attached images are no longer on device]"
                } else {
                    "[Previously attached image is no longer on device]"
                }
                parts.put(JSONObject().put("text", missingLabel))
            }
        } else if (attachedPaths.isNotEmpty() && formattedText.isBlank()) {
            val label = if (attachedPaths.size > 1) "[Attached ${attachedPaths.size} photos]" else "[Attached photo]"
            parts.put(JSONObject().put("text", label))
        }

        if (parts.length() > 0) {
            contents.put(
                JSONObject()
                    .put("role", if (message.isUser) "user" else "model")
                    .put("parts", parts)
            )
        }
    }

    val genConfig = JSONObject().put("maxOutputTokens", maxOutputTokens.coerceIn(512, 16_384))
    if (hasAnyInlineImage) {
        genConfig.put("mediaResolution", if (highResVision) "MEDIA_RESOLUTION_HIGH" else "MEDIA_RESOLUTION_MEDIUM")
    }

    return JSONObject()
        .put("contents", contents)
        .put(
            "systemInstruction",
            JSONObject().put(
                "parts",
                JSONArray().put(JSONObject().put("text", systemPrompt))
            )
        )
        .put("generationConfig", genConfig)
}

internal fun buildOpenAiRequest(
    model: String,
    systemPrompt: String,
    recentMessages: List<GuruChatMessage>,
    docBudgets: Map<Int, Int>,
    maxTokens: Int = 7_500,
    includeImages: Boolean = true,
    highDetailImages: Boolean = false,
    maxTotalImageBytes: Long = MAX_TOTAL_INLINE_IMAGE_BYTES_PER_MSG,
    maxPerImageBytes: Long = MAX_INLINE_IMAGE_BYTES.toLong(),
    maxImageDimPx: Int = 2560,
    maxImageTurns: Int = MAX_RECENT_IMAGE_TURNS_INLINED,
    useMaxCompletionTokens: Boolean = false
): JSONObject {
    val apiMessages = JSONArray()
    apiMessages.put(JSONObject().put("role", "system").put("content", systemPrompt))

    // Only inline binary images from the most recent image-bearing user turns so older photos
    // in long chats never overflow provider payload limits (e.g. Groq 4 MB / 5-image cap).
    val inlinedImageTurnIndices = if (includeImages) {
        recentMessages.indices
            .filter { recentMessages[it].isUser && recentMessages[it].allImagePaths.isNotEmpty() }
            .takeLast(maxImageTurns.coerceAtLeast(1))
            .toSet()
    } else {
        emptySet()
    }

    recentMessages.forEachIndexed { idx, message ->
        val budget = docBudgets[idx] ?: 0
        val formattedText = if (message.isUser) {
            buildPromptTextForAi(message, includeDocumentBody = budget > 0, docCharBudget = budget)
        } else {
            message.text
        }

        val attachedPaths = if (message.isUser) message.allImagePaths else emptyList()
        if (attachedPaths.isNotEmpty() && idx in inlinedImageTurnIndices) {
            val encodedImages = readMultipleImagesBase64(
                attachedPaths,
                maxTotalBytes = maxTotalImageBytes,
                maxPerImageBytes = maxPerImageBytes,
                maxDimPx = maxImageDimPx
            )
            if (encodedImages.isNotEmpty()) {
                val parts = JSONArray()
                val defaultPrompt = if (encodedImages.size > 1) {
                    "Please analyze these ${encodedImages.size} images together."
                } else {
                    "Please analyze this image."
                }
                parts.put(
                    JSONObject()
                        .put("type", "text")
                        .put("text", formattedText.ifBlank { defaultPrompt })
                )
                encodedImages.forEach { (encoded, actualMime) ->
                    val mime = actualMime ?: message.imageMimeType ?: "image/jpeg"
                    val imgUrlObj = JSONObject().put("url", "data:$mime;base64,$encoded")
                    if (highDetailImages) {
                        imgUrlObj.put("detail", "high")
                    }
                    parts.put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", imgUrlObj)
                    )
                }
                apiMessages.put(JSONObject().put("role", "user").put("content", parts))
            } else {
                val missingLabel = if (attachedPaths.size > 1) {
                    "[Previously attached images are no longer on device]"
                } else {
                    "[Previously attached image is no longer on device]"
                }
                apiMessages.put(
                    JSONObject()
                        .put("role", "user")
                        .put("content", formattedText.ifBlank { missingLabel })
                )
            }
        } else if (attachedPaths.isNotEmpty()) {
            // Text-only model guard (prevents poisoned chat history HTTP 400 errors) or older image turn
            val label = if (attachedPaths.size > 1) "[Attached ${attachedPaths.size} photos]" else "[Attached photo]"
            val safeText = formattedText.ifBlank { label }
            apiMessages.put(
                JSONObject()
                    .put("role", "user")
                    .put("content", safeText)
            )
        } else if (formattedText.isNotBlank()) {
            apiMessages.put(
                JSONObject()
                    .put("role", if (message.isUser) "user" else "assistant")
                    .put("content", formattedText)
            )
        }
    }

    val clampedTokens = maxTokens.coerceIn(512, 12_288)
    return JSONObject()
        .put("model", model)
        .put("messages", apiMessages)
        .apply {
            if (!useMaxCompletionTokens || !isOpenAiFixedTemperatureModel(model)) {
                put("temperature", 0.65)
            }
            if (useMaxCompletionTokens) {
                put("max_completion_tokens", clampedTokens)
            } else {
                put("max_tokens", clampedTokens)
            }
        }
}

