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
        defaultModel = "gemini-2.5-flash",
        website = "https://aistudio.google.com/apikey",
        suggestedModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")
    ),
    GuruProvider(
        id = "groq",
        name = "Groq (Fast Free)",
        defaultModel = "llama-3.3-70b-versatile",
        website = "https://console.groq.com/keys",
        suggestedModels = listOf(
            "llama-3.3-70b-versatile",
            "qwen/qwen3.8-27b",
            "qwen/qwen3-32b",
            "openai/gpt-oss-20b",
            "llama-3.1-8b-instant"
        )
    ),
    GuruProvider(
        id = "cerebras",
        name = "Cerebras (Ultra Fast)",
        defaultModel = "llama-3.3-70b",
        website = "https://cloud.cerebras.ai/",
        suggestedModels = listOf("llama-3.3-70b", "qwen-3-32b", "llama3.1-8b")
    ),
    GuruProvider(
        id = "mistral",
        name = "Mistral AI",
        defaultModel = "mistral-small-latest",
        website = "https://console.mistral.ai/api-keys",
        suggestedModels = listOf("mistral-small-latest", "mistral-medium-latest", "open-mistral-nemo")
    ),
    GuruProvider(
        id = "cloudflare",
        name = "Cloudflare Workers AI",
        defaultModel = "@cf/meta/llama-4-scout-17b-16e-instruct",
        website = "https://dash.cloudflare.com/",
        defaultUrl = "https://api.cloudflare.com/client/v4/accounts/YOUR_ACCOUNT_ID/ai/v1/chat/completions",
        suggestedModels = listOf(
            "@cf/meta/llama-4-scout-17b-16e-instruct",
            "@cf/openai/gpt-oss-20b",
            "@cf/openai/gpt-oss-120b",
            "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
        )
    ),
    GuruProvider(
        id = "openrouter",
        name = "OpenRouter",
        defaultModel = "google/gemma-4-31b-it:free",
        website = "https://openrouter.ai/settings/keys",
        suggestedModels = listOf(
            "google/gemma-4-31b-it:free",
            "qwen/qwen3.8-27b:free",
            "google/gemma-4-26b-a4b-it:free",
            "nvidia/nemotron-3.5-super-vl:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "openrouter/free"
        )
    ),
    GuruProvider(
        id = "openai",
        name = "OpenAI / ChatGPT",
        defaultModel = "gpt-4o-mini",
        website = "https://platform.openai.com/api-keys",
        suggestedModels = listOf("gpt-4o-mini", "gpt-4.1-mini", "gpt-4o")
    )
)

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

/** Extracts text chunk from one Gemini `streamGenerateContent?alt=sse` `data: {...}` line. */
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
                append(parts.optJSONObject(i)?.optString("text", "").orEmpty())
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
        (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
    } catch (_: Exception) {
        false
    }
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
        if (uri.host.isNullOrBlank()) {
            return Result.failure(Exception("Custom API URL must include a valid host name."))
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
            append(parts.optJSONObject(i)?.optString("text", "").orEmpty())
        }
    }.trim()

    if (answer.isBlank()) {
        throw Exception("Gemini returned blank text.")
    }
    return answer
}

internal fun parseOpenAiCompatibleAnswer(responseBody: String): String {
    val response = JSONObject(responseBody)
    val choices = response.optJSONArray("choices")
    if (choices == null || choices.length() == 0) {
        throw Exception("AI provider returned no response choices.")
    }

    val messageObj = choices.optJSONObject(0)?.optJSONObject("message")
        ?: throw Exception("AI provider returned an invalid response payload.")

    val content = messageObj.opt("content")
    val answer = when (content) {
        is String -> content.trim()
        is JSONArray -> buildString {
            for (i in 0 until content.length()) {
                append(content.optJSONObject(i)?.optString("text", "").orEmpty())
            }
        }.trim()
        else -> ""
    }

    if (answer.isBlank()) {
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
    systemPromptOverride: String? = null,
    onPartialText: ((String) -> Unit)? = null,
    isCancelled: (() -> Boolean)? = null
): Result<String> {
    val cleanKey = normalizeSecretKey(apiKey)
    val cleanModel = model.trim()
    var connection: HttpURLConnection? = null

    return try {
        if (cleanKey.isBlank()) throw Exception("API key is empty.")
        if (cleanModel.isBlank()) throw Exception("Model ID is empty.")

        val isGemini = providerId == "gemini"
        val wantsStream = onPartialText != null &&
            providerId in setOf("gemini", "openai", "groq", "cerebras", "mistral", "openrouter", "cloudflare")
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
            "cerebras" -> "https://api.cerebras.ai/v1/chat/completions"
            "mistral" -> "https://api.mistral.ai/v1/chat/completions"
            "cloudflare" -> resolveCloudflareWorkersAiUrl(customApiUrl).getOrThrow()
            "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
            "custom" -> validateCustomApiEndpoint(customApiUrl).getOrThrow()
            else -> throw Exception("Unsupported AI provider: $providerId")
        }

        val opened = URL(requestUrl).openConnection()
        connection = opened as? HttpURLConnection
            ?: throw Exception("Endpoint must be a valid HTTPS URL.")
        connection.requestMethod = "POST"
        connection.connectTimeout = 20_000
        connection.readTimeout = 120_000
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
            "\n\n" + ocrPhotoContext.take(10_000)
        } else ""

        val personaIntro = if (isGemini) {
            "You are Smart Focus AI Tutor speaking with Google Gemini's warm, approachable, bright, and sharp conversational personality. "
        } else {
            "You are Smart Focus AI Tutor speaking with ChatGPT's calm, articulate, deeply helpful, and friendly conversational personality. "
        }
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
                "ADAPTIVE RESPONSE LENGTH (up to 5,000 words maximum):\n" +
                "- Match your word count strictly to the topic and user prompt — NEVER pad a simple question with fluff, and NEVER cut a deep topic short.\n" +
                "- Casual chat / greeting / tiny fact → crisp 1–4 sentences.\n" +
                "- Normal concept or short doubt → focused, clear ~150–650 words.\n" +
                "- Deep-dive, full chapter, one-shot notes, essay, complete guide, long exam answer, or explicit detail request → rich, exhaustive, well-structured notes up to ~5,000 words (intuition, theory, derivations/formulas, tables, worked examples, real-life applications, common mistakes, and revision checklist).\n" +
                "Formatting rules for crisp, clean mobile reading:\n" +
                "- Clean Markdown only when helpful: short `##` section headings, **bold** for key terms and final answers, short paragraphs, numbered steps, or compact bullet points. NO emoji spam and NO decorative ASCII lines (never use ====, ~~~~, or ****).\n" +
                "- For math, physics, and chemistry formulas: write clean readable notation (×, ÷, ±, √, π, θ, Δ, α, β, ≤, ≥, ≠, ≈, →, °, superscripts like x², 10⁻³, subscripts like H₂O, CO₂). " +
                "Avoid noisy raw LaTeX text clutter inside normal sentences; for important standalone formulas, place them on their own `$$ ... $$` line so they display inside a clean Formula Card.\n" +
                "- For numerical problems, follow a crisp flow: **Given** → **Formula** → **Step-by-step calculation** → **Final Answer**.\n" +
                "- Real Web Study Images ONLY (NO AI image generation): Synthetic AI image generation is disabled in this app. For visual teaching, the app fetches REAL educational photos & diagrams from the web. Append `[WEB_IMAGE: concise English diagram query]` ONLY when the user asks to see a real photo/image/diagram/map OR asks about a visual textbook concept (like human heart anatomy, photosynthesis diagram, total internal reflection ray diagram, solar system, water cycle, cell structure, circuit diagram, map of a country). Do NOT emit `[WEB_IMAGE: ...]` for casual chat, greetings, coding, math calculations, essays, emails, or normal text answers. NEVER emit `[GENERATE_IMAGE: ...]`. If the user asks to AI-generate fictional art, politely note that AI image generation is turned off and real web images are fetched for study topics instead.\n" +
                "- Study Videos & One-Shot Lectures: Whenever verified video links are provided below, include clickable `[Video Title](URL)` Markdown links AND explicitly tell the user **where each video is hosted** (platform & channel name, e.g., YouTube • Physics Wallah, Khan Academy, NPTEL, MIT OCW). NEVER fabricate or alter any URL.\n" +
                "- Built-in export capabilities: The app automatically packages your reply into a downloadable A4 PDF when the user asks for a PDF, and into a 16:9 Google Slides (.pptx) deck when they ask for slides. So NEVER say you cannot create/generate a PDF or Slides — directly write crisp, well-structured `##` heading notes ready for the file.\n" +
                "- PHOTO / WORKSHEET / EXAM QUESTION PRECISION: Whenever a photo is attached (or OCR photo text is provided below), inspect EVERY question number and sub-part carefully from top to bottom. " +
                "Understand Indian student shorthand accurately: e.g. '3 ka 1' / '3 ka first' = Question 3 part (i)/(a)/(1); '1 ka 3' / '1 ka third' = Question 1 part (iii)/(c)/(3); 'प्रश्न 3 का (i)' = Q3(i). " +
                "BEFORE solving each requested question/part, quote or transcribe the EXACT problem statement verbatim (double-checking every digit, +, -, ×, ÷, = sign, decimal, exponent/power, square root, bracket, and fraction numerator/denominator). " +
                "Solve ONLY the specific parts the user asked for (if multiple parts like Q3(i) and Q1(iii) are requested, solve each under its own clear heading). " +
                "If any digit, symbol, or cropped line in the photo is genuinely blurry or unreadable, explicitly tell the user which exact spot is unclear instead of guessing wrong.\n" +
                "- If a document (PDF/DOCX/TXT) is attached, ground your answer strictly in the document text." +
                ocrBlock +
                videoBlock +
                webBlock
            )

        val recentMessages = messages.takeLast(MAX_HISTORY_MESSAGES)
        val docBudgets = buildDocumentInclusionPlan(recentMessages)
        val lastUserText = recentMessages.lastOrNull { it.isUser }?.text.orEmpty()
        val isDeepRequest = GuruIntentRouter.wantsLongDetailedAnswer(lastUserText) ||
            GuruIntentRouter.isPdfExportRequest(lastUserText) ||
            GuruIntentRouter.isSlidesExportRequest(lastUserText)
        val maxTokens = when {
            isGemini -> 8_192
            isDeepRequest -> 7_500
            else -> 4_096
        }

        val effectiveMaxImgBytes = when (providerId) {
            "groq" -> 3L * 1024L * 1024L // Groq base64 request payload limit is ~4 MB
            else -> MAX_TOTAL_INLINE_IMAGE_BYTES_PER_MSG
        }
        val useHighDetailImages = providerId == "openai" || providerId == "openrouter"
        val requestJson = if (isGemini) {
            buildGeminiRequest(systemPrompt, recentMessages, docBudgets, maxOutputTokens = maxTokens)
        } else {
            buildOpenAiRequest(
                model = cleanModel,
                systemPrompt = systemPrompt,
                recentMessages = recentMessages,
                docBudgets = docBudgets,
                maxTokens = maxTokens,
                includeImages = includeImages,
                highDetailImages = useHighDetailImages,
                maxTotalImageBytes = effectiveMaxImgBytes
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
                            onPartialText?.invoke(acc.toString())
                        }
                    }
                }
            }
            val streamed = acc.toString().trim()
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
                systemPromptOverride = systemPromptOverride,
                onPartialText = null,
                isCancelled = isCancelled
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
                systemPromptOverride = systemPromptOverride,
                onPartialText = null,
                isCancelled = isCancelled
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

private fun readBoundedImageBase64(imagePath: String): Pair<String, Long>? {
    val file = File(imagePath)
    if (!file.exists() || !file.isFile) return null
    val len = file.length()
    if (len <= 0L || len > MAX_INLINE_IMAGE_BYTES) return null
    val encoded = Base64.getEncoder().encodeToString(file.readBytes())
    return encoded to len
}

private const val MAX_RECENT_IMAGE_TURNS_INLINED = 2

private fun readMultipleImagesBase64(
    paths: List<String>,
    maxTotalBytes: Long = MAX_TOTAL_INLINE_IMAGE_BYTES_PER_MSG
): List<String> {
    if (paths.isEmpty()) return emptyList()
    val result = mutableListOf<String>()
    var totalBytes = 0L
    for (p in paths) {
        val pair = readBoundedImageBase64(p) ?: continue
        if (totalBytes + pair.second > maxTotalBytes) break
        totalBytes += pair.second
        result.add(pair.first)
    }
    return result
}

internal fun buildGeminiRequest(
    systemPrompt: String,
    recentMessages: List<GuruChatMessage>,
    docBudgets: Map<Int, Int>,
    maxOutputTokens: Int = 8_192
): JSONObject {
    val contents = JSONArray()
    recentMessages.forEachIndexed { idx, message ->
        val parts = JSONArray()
        val budget = docBudgets[idx] ?: 0
        val formattedText = if (message.isUser) {
            buildPromptTextForAi(message, includeDocumentBody = budget > 0, docCharBudget = budget)
        } else {
            message.text
        }

        val attachedPaths = if (message.isUser) message.allImagePaths else emptyList()
        if (formattedText.isNotBlank()) {
            parts.put(JSONObject().put("text", formattedText))
        } else if (attachedPaths.size > 1) {
            parts.put(JSONObject().put("text", "Please analyze these ${attachedPaths.size} attached images together."))
        }

        if (attachedPaths.isNotEmpty()) {
            val encodedImages = readMultipleImagesBase64(attachedPaths)
            if (encodedImages.isNotEmpty()) {
                val mime = message.imageMimeType ?: "image/jpeg"
                encodedImages.forEach { encoded ->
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
        }

        if (parts.length() > 0) {
            contents.put(
                JSONObject()
                    .put("role", if (message.isUser) "user" else "model")
                    .put("parts", parts)
            )
        }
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
        .put(
            "generationConfig",
            JSONObject().put("maxOutputTokens", maxOutputTokens.coerceIn(512, 8_192))
        )
}

internal fun buildOpenAiRequest(
    model: String,
    systemPrompt: String,
    recentMessages: List<GuruChatMessage>,
    docBudgets: Map<Int, Int>,
    maxTokens: Int = 7_500,
    includeImages: Boolean = true,
    highDetailImages: Boolean = false,
    maxTotalImageBytes: Long = MAX_TOTAL_INLINE_IMAGE_BYTES_PER_MSG
): JSONObject {
    val apiMessages = JSONArray()
    apiMessages.put(JSONObject().put("role", "system").put("content", systemPrompt))

    // Only inline binary images from the most recent image-bearing user turns so older photos
    // in long chats never overflow provider payload limits (e.g. Groq 4 MB / 5-image cap).
    val inlinedImageTurnIndices = if (includeImages) {
        recentMessages.indices
            .filter { recentMessages[it].isUser && recentMessages[it].allImagePaths.isNotEmpty() }
            .takeLast(MAX_RECENT_IMAGE_TURNS_INLINED)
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
            val encodedImages = readMultipleImagesBase64(attachedPaths, maxTotalBytes = maxTotalImageBytes)
            if (encodedImages.isNotEmpty()) {
                val mime = message.imageMimeType ?: "image/jpeg"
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
                encodedImages.forEach { encoded ->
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

    return JSONObject()
        .put("model", model)
        .put("messages", apiMessages)
        .put("temperature", 0.65)
        .put("max_tokens", maxTokens.coerceIn(512, 8_192))
}

