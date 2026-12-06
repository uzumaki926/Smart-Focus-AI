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
    val messages: List<GuruChatMessage>
)

data class GuruProvider(
    val id: String,
    val name: String,
    val defaultModel: String,
    val website: String,
    val defaultUrl: String = ""
)

internal val GURU_PROVIDERS = listOf(
    GuruProvider(
        id = "gemini",
        name = "Google Gemini",
        defaultModel = "gemini-2.5-flash",
        website = "https://aistudio.google.com/apikey"
    ),
    GuruProvider(
        id = "openai",
        name = "OpenAI / ChatGPT",
        defaultModel = "gpt-4o-mini",
        website = "https://platform.openai.com/api-keys"
    ),
    GuruProvider(
        id = "groq",
        name = "Groq",
        defaultModel = "llama-3.3-70b-versatile",
        website = "https://console.groq.com/keys"
    ),
    GuruProvider(
        id = "openrouter",
        name = "OpenRouter",
        defaultModel = "openai/gpt-4o-mini",
        website = "https://openrouter.ai/settings/keys"
    )
)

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
    systemPromptOverride: String? = null
): Result<String> {
    val cleanKey = normalizeSecretKey(apiKey)
    val cleanModel = model.trim()
    var connection: HttpURLConnection? = null

    return try {
        if (cleanKey.isBlank()) throw Exception("API key is empty.")
        if (cleanModel.isBlank()) throw Exception("Model ID is empty.")

        val isGemini = providerId == "gemini"
        val requestUrl = when (providerId) {
            "gemini" -> {
                val encodedModel = URLEncoder.encode(cleanModel, "UTF-8")
                "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"
            }
            "openai" -> "https://api.openai.com/v1/chat/completions"
            "groq" -> "https://api.groq.com/openai/v1/chat/completions"
            "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
            "custom" -> validateCustomApiEndpoint(customApiUrl).getOrThrow()
            else -> throw Exception("Unsupported AI provider: $providerId")
        }

        val opened = URL(requestUrl).openConnection()
        connection = opened as? HttpURLConnection
            ?: throw Exception("Endpoint must be a valid HTTPS URL.")
        connection.requestMethod = "POST"
        connection.connectTimeout = 20_000
        connection.readTimeout = 90_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")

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

        val webBlock = if (webSearchContext.isNotBlank()) {
            "\n\nLive Web Search Results (use for accurate, up-to-date facts and cite naturally when helpful; never fabricate URLs):\n" +
                webSearchContext.take(4500)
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
                "Formatting rules for crisp, clean mobile reading:\n" +
                "- Write concise, well-structured answers with NO filler, NO emoji spam, and NO decorative ASCII lines (never use ====, ~~~~, ****, or excessive symbols).\n" +
                "- Use clean Markdown only when helpful: short `##` section headings, **bold** for key terms and final answers, short paragraphs, numbered steps, or compact bullet points.\n" +
                "- For math, physics, and chemistry formulas: write clean readable notation (×, ÷, ±, √, π, θ, Δ, α, β, ≤, ≥, ≠, ≈, →, °, superscripts like x², 10⁻³, subscripts like H₂O, CO₂). " +
                "Avoid noisy raw LaTeX text clutter inside normal sentences; for important standalone formulas, place them on their own `$$ ... $$` line so they display inside a clean Formula Card.\n" +
                "- For numerical problems, follow a crisp flow: **Given** → **Formula** → **Step-by-step calculation** → **Final Answer**.\n" +
                "- Built-in AI image generation (ANY language, automatic): The app CAN generate AI images directly inside chat whenever the user asks in ANY language (English, Hindi, Hinglish, Marathi, Bengali, Gujarati, Punjabi, Tamil, Telugu, Urdu, Bhojpuri, Arabic, Spanish, French, Japanese, Chinese, Korean, etc.) to create, generate, draw, paint, sketch, design, imagine, or edit/redo an image, photo, artwork, logo, wallpaper, poster, thumbnail, cartoon, anime, avatar, portrait, sticker, or visual scene (including follow-ups like 'make it darker', 'isko night view me bana do', 'add a rainbow', or restyling an attached photo). " +
                "When they ask for image creation, write a short 1-line friendly reply in the user's language and append ONE hidden tag on its own final line with a rich, detailed ENGLISH visual prompt: `[GENERATE_IMAGE: detailed English visual prompt describing subject, setting, style, lighting, colors]`. The app strips the tag and renders the generated image right inside your message. NEVER say you cannot generate images or that you are a text-only AI. " +
                "CRITICAL: Do NOT use `[GENERATE_IMAGE: ...]` for factual/educational topic explanations or real-world photo lookup requests (like 'purn antarik parvartan samjhao', 'human heart diagram dikhao', 'Taj Mahal ki photo dikhao'), and NEVER use it if the user says not to generate an image.\n" +
                "- STRICT Visual diagrams rule (use SPARINGLY): Append `[WEB_IMAGE: concise English diagram query]` ONLY when the user explicitly asks to see a real photo/image/diagram/map OR asks about a concrete visual textbook diagram (like human heart anatomy, photosynthesis diagram, total internal reflection ray diagram, solar system, water cycle, cell structure, map of a country). Do NOT emit `[WEB_IMAGE: ...]` for casual chat, greetings, advice, motivation, coding, math calculations, essays, emails, translations, vocabulary, news, or normal text answers — only when a picture is genuinely necessary.\n" +
                "- Built-in export capabilities: The app automatically packages your reply into a downloadable A4 PDF when the user asks for a PDF, and into a 16:9 Google Slides (.pptx) deck when they ask for slides. So NEVER say you cannot create/generate a PDF or Slides — directly write crisp, well-structured `##` heading notes ready for the file.\n" +
                "- If a photo is attached, inspect it carefully and explain step-by-step (or restyle via `[GENERATE_IMAGE: ...]` if user asked to draw/transform it). If a document is attached, ground your answer strictly in the document text." +
                webBlock
            )

        val recentMessages = messages.takeLast(MAX_HISTORY_MESSAGES)
        val docBudgets = buildDocumentInclusionPlan(recentMessages)

        val requestJson = if (isGemini) {
            buildGeminiRequest(systemPrompt, recentMessages, docBudgets)
        } else {
            buildOpenAiRequest(cleanModel, systemPrompt, recentMessages, docBudgets)
        }

        connection.outputStream.use {
            it.write(requestJson.toString().toByteArray(Charsets.UTF_8))
        }

        val responseCode = connection.responseCode
        val responseText = if (responseCode in 200..299) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            connection.errorStream?.bufferedReader()?.use { it.readText() }
                ?: "HTTP Error $responseCode"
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

private fun readMultipleImagesBase64(paths: List<String>): List<String> {
    if (paths.isEmpty()) return emptyList()
    val result = mutableListOf<String>()
    var totalBytes = 0L
    for (p in paths) {
        val pair = readBoundedImageBase64(p) ?: continue
        if (totalBytes + pair.second > MAX_TOTAL_INLINE_IMAGE_BYTES_PER_MSG) break
        totalBytes += pair.second
        result.add(pair.first)
    }
    return result
}

internal fun buildGeminiRequest(
    systemPrompt: String,
    recentMessages: List<GuruChatMessage>,
    docBudgets: Map<Int, Int>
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
}

internal fun buildOpenAiRequest(
    model: String,
    systemPrompt: String,
    recentMessages: List<GuruChatMessage>,
    docBudgets: Map<Int, Int>
): JSONObject {
    val apiMessages = JSONArray()
    apiMessages.put(JSONObject().put("role", "system").put("content", systemPrompt))

    recentMessages.forEachIndexed { idx, message ->
        val budget = docBudgets[idx] ?: 0
        val formattedText = if (message.isUser) {
            buildPromptTextForAi(message, includeDocumentBody = budget > 0, docCharBudget = budget)
        } else {
            message.text
        }

        val attachedPaths = if (message.isUser) message.allImagePaths else emptyList()
        if (attachedPaths.isNotEmpty()) {
            val encodedImages = readMultipleImagesBase64(attachedPaths)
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
                    parts.put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:$mime;base64,$encoded"))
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
        .put("temperature", 0.7)
}

/**
 * Translates and lightly enriches a non-English / Hinglish image request into a single crisp
 * English visual prompt using the user's connected AI provider so image models render the exact
 * requested scene accurately. Returns null on failure so callers fall back to the raw prompt.
 */
internal fun translatePromptForImageGen(
    providerId: String,
    apiKey: String,
    model: String,
    customApiUrl: String,
    rawPrompt: String
): String? {
    val cleanInput = rawPrompt.trim()
    if (cleanInput.isBlank() || normalizeSecretKey(apiKey).isBlank()) return null
    val res = runCatching {
        requestAiProvider(
            providerId = providerId,
            apiKey = apiKey,
            model = model,
            messages = listOf(GuruChatMessage(text = cleanInput, isUser = true)),
            customApiUrl = customApiUrl,
            systemPromptOverride = "You are an image-prompt translator. Convert the user's image request from ANY language (Hindi, Hinglish, Urdu, Bengali, Tamil, Arabic, Spanish, Japanese, Chinese, etc.) into ONE crisp, vivid, faithful English image-generation prompt (max 50 words). Preserve all details, style, colors, and any exact text they want printed inside the image. Output ONLY the plain English prompt — no quotes, no preamble, no markdown, no explanations."
        ).getOrNull()
    }.getOrNull() ?: return null

    val (_, tagged) = GuruIntentRouter.extractGenerateImageTag(res)
    val candidate = (tagged ?: res)
        .lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotBlank() }
        .orEmpty()
        .removePrefix("Prompt:")
        .removePrefix("English prompt:")
        .trim()
        .removeSurrounding("\"")
        .removeSurrounding("'")
        .removeSurrounding("`")
        .trim()
        .take(450)

    if (candidate.length < 3) return null
    val lower = candidate.lowercase()
    if (lower.startsWith("i cannot") || lower.startsWith("i can't") || lower.startsWith("sorry,")) {
        return null
    }
    return candidate
}

