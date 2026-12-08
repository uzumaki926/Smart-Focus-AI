package com.smartfocusai.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class GuruChatMessage(
    val text: String,
    val isUser: Boolean,
    val imagePath: String? = null,
    val imageMimeType: String? = null,
    val documentName: String? = null,
    val documentText: String? = null
)

private data class GuruChat(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messages: List<GuruChatMessage>
)

private data class GuruProvider(
    val id: String,
    val name: String,
    val defaultModel: String,
    val website: String,
    val defaultUrl: String = ""
)

private data class GuruSearchResult(
    val title: String,
    val snippet: String,
    val url: String
)

private const val GURU_PREFS = "smart_focus_ai_tutor"
private const val GURU_CHATS_KEY = "saved_chats"
private const val GURU_API_KEY = "gemini_api_key"
private const val GURU_TAVILY_KEY = "tavily_search_api_key"
private const val GURU_PROVIDERS_KEY = "multi_ai_providers"
private const val GURU_SELECTED_KEY = "selected_ai_provider"

private val GURU_PROVIDERS = listOf(
    GuruProvider(
        "gemini",
        "Google Gemini",
        "gemini-2.5-flash",
        "https://aistudio.google.com/apikey"
    ),
    GuruProvider(
        "openai",
        "OpenAI / ChatGPT",
        "gpt-4o-mini",
        "https://platform.openai.com/api-keys"
    ),
    GuruProvider(
        "groq",
        "Groq",
        "llama-3.3-70b-versatile",
        "https://console.groq.com/keys"
    ),
    GuruProvider(
        "openrouter",
        "OpenRouter",
        "openai/gpt-4o-mini",
        "https://openrouter.ai/settings/keys"
    )
)

private val GuruBlack = Color(0xFF07090E)
private val GuruSurface = Color(0xFF121622)
private val GuruCard = Color(0xFF191F2E)
private val GuruBorder = Color(0xFF2B344A)
private val GuruPurple = Color(0xFF8B5CF6)
private val GuruViolet = Color(0xFF6366F1)
private val GuruBlue = Color(0xFF3B82F6)
private val GuruPink = Color(0xFFEC4899)
private val GuruEmerald = Color(0xFF10B981)
private val GuruText = Color(0xFFF4F5F7)
private val GuruMuted = Color(0xFF9AA4B2)
private val GuruSuccess = Color(0xFF75D69A)
private val GuruError = Color(0xFFFF9999)

private const val GURU_MAX_IMAGE_BYTES = 15L * 1024L * 1024L
private const val GURU_IMAGE_MAX_DIMENSION = 1600
private const val GURU_AI_IMAGE_MAX_BYTES = 2L * 1024L * 1024L

/**
 * Decodes a byte array downsampled to [maxDimension] on its longest side.
 * Returns null (instead of crashing) when the data is not decodable or the
 * device runs out of memory - full-size decoding of camera photos was a main
 * cause of OutOfMemoryError crashes in the AI Tutor screen.
 */
private fun decodeSampledBitmap(
    bytes: ByteArray,
    maxDimension: Int
): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null

        var sample = 1
        while (width / sample > maxDimension || height / sample > maxDimension) {
            sample *= 2
        }

        BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }
}

/**
 * Same as [decodeSampledBitmap] but reads from a file path.
 */
private fun decodeSampledBitmapFromFile(
    path: String,
    maxDimension: Int
): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null

        var sample = 1
        while (width / sample > maxDimension || height / sample > maxDimension) {
            sample *= 2
        }

        BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }
}

private fun compressBitmapToJpegBytes(bitmap: Bitmap): ByteArray {
    val output = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)
    return output.toByteArray()
}

/**
 * Loads image bytes for an AI request. Files above 2 MB are re-encoded
 * (downscaled + JPEG) so base64 request bodies cannot trigger OOM or get
 * rejected by the provider for being too large.
 *
 * Returns the bytes together with an overriding MIME type ("" = keep the
 * original message MIME type).
 */
private fun loadImageBytesForAi(file: File): Pair<ByteArray, String> {
    return if (file.length() <= GURU_AI_IMAGE_MAX_BYTES) {
        file.readBytes() to ""
    } else {
        val bitmap = decodeSampledBitmapFromFile(
            file.absolutePath,
            GURU_IMAGE_MAX_DIMENSION
        ) ?: throw Exception("पुरानी photo file नहीं पढ़ी जा सकी।")
        val bytes = compressBitmapToJpegBytes(bitmap)
        bitmap.recycle()
        bytes to "image/jpeg"
    }
}

private fun saveGuruImage(
    context: Context,
    bytes: ByteArray,
    mimeType: String
): String {
    if (bytes.size > GURU_MAX_IMAGE_BYTES) {
        throw Exception("Photo 15 MB से बड़ी है। कृपया छोटी photo चुनें।")
    }

    val directory = File(context.filesDir, "guru_images")
    if (!directory.exists()) directory.mkdirs()

    val file = File(
        directory,
        "image_${System.currentTimeMillis()}.jpg"
    )

    // Downscale + recompress so chat previews and AI uploads stay small and
    // cannot cause OutOfMemoryError on low-RAM devices.
    val sampled = decodeSampledBitmap(bytes, GURU_IMAGE_MAX_DIMENSION)
    if (sampled != null) {
        file.outputStream().use { output ->
            output.write(compressBitmapToJpegBytes(sampled))
        }
        sampled.recycle()
    } else {
        file.outputStream().use { output -> output.write(bytes) }
    }

    if (!file.exists() || file.length() == 0L) {
        throw Exception("Photo सेव नहीं हो पाई।")
    }

    return file.absolutePath
}

private fun saveGuruBitmap(
    context: Context,
    bitmap: Bitmap
): String {
    val output = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)

    return saveGuruImage(
        context,
        output.toByteArray(),
        "image/jpeg"
    )
}

@Composable
fun AiTutorPage(accent: Color) {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(GURU_PREFS, Context.MODE_PRIVATE)
    }

    val userName = "User"

    val savedProviderJson = remember {
        prefs.getString(GURU_PROVIDERS_KEY, null)
    }

    var tavilyKey by remember {
        mutableStateOf(prefs.getString(GURU_TAVILY_KEY, "").orEmpty())
    }

    val providerKeys = remember {
        mutableStateMapOf<String, String>().apply {
            GURU_PROVIDERS.forEach { put(it.id, "") }

            if (!savedProviderJson.isNullOrBlank()) {
                try {
                    val saved = JSONObject(savedProviderJson)
                    GURU_PROVIDERS.forEach {
                        put(
                            it.id,
                            saved.optJSONObject(it.id)
                                ?.optString("key", "").orEmpty()
                        )
                    }
                } catch (_: Exception) {
                }
            }

            val oldKey = prefs.getString(GURU_API_KEY, "").orEmpty()
            if (this["gemini"].isNullOrBlank() && oldKey.isNotBlank()) {
                put("gemini", oldKey)
            }

            put(
                "custom",
                try {
                    JSONObject(savedProviderJson ?: "{}")
                        .optJSONObject("custom")
                        ?.optString("key", "").orEmpty()
                } catch (_: Exception) {
                    ""
                }
            )
        }
    }

    val providerModels = remember {
        mutableStateMapOf<String, String>().apply {
            GURU_PROVIDERS.forEach {
                put(it.id, it.defaultModel)
            }

            if (!savedProviderJson.isNullOrBlank()) {
                try {
                    val saved = JSONObject(savedProviderJson)
                    GURU_PROVIDERS.forEach { provider ->
                        val model = saved.optJSONObject(provider.id)
                            ?.optString("model", "").orEmpty()
                        if (model.isNotBlank()) put(provider.id, model)
                    }
                } catch (_: Exception) {
                }
            }

            put(
                "custom",
                try {
                    JSONObject(savedProviderJson ?: "{}")
                        .optJSONObject("custom")
                        ?.optString("model", "").orEmpty()
                } catch (_: Exception) {
                    ""
                }
            )
        }
    }

    var customName by remember {
        mutableStateOf(
            try {
                JSONObject(savedProviderJson ?: "{}")
                    .optJSONObject("custom")
                    ?.optString("name", "Custom AI")
                    ?: "Custom AI"
            } catch (_: Exception) {
                "Custom AI"
            }
        )
    }

    var customUrl by remember {
        mutableStateOf(
            try {
                JSONObject(savedProviderJson ?: "{}")
                    .optJSONObject("custom")
                    ?.optString("url", "").orEmpty()
            } catch (_: Exception) {
                ""
            }
        )
    }

    var selectedProviderId by remember {
        mutableStateOf(
            prefs.getString(GURU_SELECTED_KEY, "gemini") ?: "gemini"
        )
    }

    var chats by remember {
        mutableStateOf(
            loadGuruChats(prefs.getString(GURU_CHATS_KEY, "[]"))
        )
    }

    var currentChatId by remember { mutableStateOf("") }
    var screen by remember { mutableStateOf("dashboard") }

    var messageInput by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var readingDocument by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }

    var showProviderMenu by remember { mutableStateOf(false) }
    var showApiKeys by remember { mutableStateOf(false) }
    var editingMessageIndex by remember { mutableStateOf<Int?>(null) }
    var expandAllProviders by remember { mutableStateOf(false) }
    var chatToDelete by remember { mutableStateOf<GuruChat?>(null) }

    var selectedImagePath by remember { mutableStateOf<String?>(null) }
    var selectedImageMime by remember { mutableStateOf<String?>(null) }
    var selectedDocumentName by remember { mutableStateOf<String?>(null) }
    var selectedDocumentText by remember { mutableStateOf<String?>(null) }
    var showAttachmentMenu by remember { mutableStateOf(false) }

    var webQuery by remember { mutableStateOf("") }
    var webSearching by remember { mutableStateOf(false) }
    var webError by remember { mutableStateOf("") }
    var webResults by remember { mutableStateOf<List<GuruSearchResult>>(emptyList()) }

    val providerTestResults = remember {
        mutableStateMapOf<String, String>()
    }

    val providerTesting = remember {
        mutableStateMapOf<String, Boolean>()
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            try {
                selectedImagePath = saveGuruBitmap(context, bitmap)
                selectedImageMime = "image/jpeg"
                selectedDocumentName = null
                selectedDocumentText = null
                statusMessage = ""
            } catch (e: Exception) {
                statusMessage = "Photo सेव नहीं हो पाई: ${e.message}"
            }
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                // Read with a hard size cap instead of unbounded readBytes():
                // huge camera images previously could OOM-crash the app here.
                val bytes = context.contentResolver
                    .openInputStream(uri)
                    ?.use { input ->
                        val buffer = ByteArray(8192)
                        val output = ByteArrayOutputStream()
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            total += count
                            if (total > GURU_MAX_IMAGE_BYTES) {
                                throw Exception(
                                    "Photo 15 MB से बड़ी है। कृपया छोटी photo चुनें।"
                                )
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                    ?: throw Exception("Photo पढ़ी नहीं जा सकी।")

                // saveGuruImage always stores a recompressed JPEG.
                selectedImagePath = saveGuruImage(
                    context,
                    bytes,
                    "image/jpeg"
                )
                selectedImageMime = "image/jpeg"
                selectedDocumentName = null
                selectedDocumentText = null
                statusMessage = ""
            } catch (e: Exception) {
                statusMessage = "Photo नहीं खुली: ${e.message}"
            }
        }
    }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && !readingDocument && !loading) {
            readingDocument = true
            statusMessage = ""

            val appContext = context.applicationContext
            val mime = context.contentResolver.getType(uri).orEmpty()

            thread {
                var savedFile: File? = null
                val result = runCatching {
                    val docName = getGuruDocumentName(appContext, uri)
                    val file = saveGuruDocument(appContext, uri)
                    savedFile = file
                    val extractedText = extractGuruDocumentText(
                        context = appContext,
                        file = file,
                        mimeType = mime
                    )
                    Pair(docName, extractedText)
                }

                try {
                    savedFile?.delete()
                } catch (_: Exception) {
                }

                Handler(Looper.getMainLooper()).post {
                    readingDocument = false

                    if (result.isSuccess) {
                        val (docName, extractedText) = result.getOrThrow()
                        selectedDocumentName = docName
                        selectedDocumentText = extractedText
                        selectedImagePath = null
                        selectedImageMime = null
                        statusMessage = ""
                    } else {
                        statusMessage = result.exceptionOrNull()?.message
                            ?: "Document पढ़ा नहीं जा सका।"
                    }
                }
            }
        }
    }

    val allProviders = remember(customName, customUrl) {
        GURU_PROVIDERS + GuruProvider(
            id = "custom",
            name = customName.ifBlank { "Custom AI" },
            defaultModel = "",
            website = "",
            defaultUrl = customUrl
        )
    }

    val availableProviders = allProviders.filter {
        !providerKeys[it.id].isNullOrBlank()
    }

    val activeProvider = allProviders.firstOrNull {
        it.id == selectedProviderId
    } ?: GURU_PROVIDERS.first()

    val currentChat = chats.firstOrNull {
        it.id == currentChatId
    }

    val chatListState = rememberLazyListState()

    fun navigateToDashboard() {
        showProviderMenu = false
        showAttachmentMenu = false
        statusMessage = ""
        screen = "dashboard"
    }

    BackHandler(enabled = screen != "dashboard") {
        navigateToDashboard()
    }

    LaunchedEffect(
        currentChatId,
        currentChat?.messages?.size,
        loading,
        readingDocument,
        screen
    ) {
        if (screen == "chat") {
            val lastIndex = chatListState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                chatListState.animateScrollToItem(lastIndex)
            }
        }
    }

    fun saveChats(updated: List<GuruChat>) {
        chats = updated
        prefs.edit()
            .putString(GURU_CHATS_KEY, saveGuruChats(updated))
            .apply()
    }

    fun normalizeApiKey(value: String): String {
        return value.trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .filterNot { it.isWhitespace() }
    }

    fun saveAllProviderConfigs() {
        val json = JSONObject()

        GURU_PROVIDERS.forEach { provider ->
            json.put(
                provider.id,
                JSONObject()
                    .put(
                        "key",
                        normalizeApiKey(providerKeys[provider.id] ?: "")
                    )
                    .put(
                        "model",
                        providerModels[provider.id]
                            ?.trim()
                            ?.ifBlank { provider.defaultModel }
                            ?: provider.defaultModel
                    )
            )
        }

        json.put(
            "custom",
            JSONObject()
                .put("name", customName.trim().ifBlank { "Custom AI" })
                .put(
                    "key",
                    normalizeApiKey(providerKeys["custom"] ?: "")
                )
                .put("model", providerModels["custom"].orEmpty().trim())
                .put("url", customUrl.trim())
        )

        prefs.edit()
            .putString(GURU_PROVIDERS_KEY, json.toString())
            .putString(GURU_API_KEY, providerKeys["gemini"].orEmpty())
            .putString(GURU_TAVILY_KEY, normalizeApiKey(tavilyKey))
            .putString(GURU_SELECTED_KEY, selectedProviderId)
            .apply()
    }

    fun openExternalUrl(url: String) {
        if (url.isBlank()) return

        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
            )
        } catch (_: Exception) {
            statusMessage = "लिंक नहीं खुल पाया। ब्राउज़र में खोलें।"
        }
    }

    fun openProviderWebsite(provider: GuruProvider) {
        openExternalUrl(provider.website)
    }

    fun performWebSearch(queryText: String) {
        val trimmed = queryText.trim()
        if (trimmed.isEmpty() || webSearching) return

        webSearching = true
        webError = ""
        webResults = emptyList()

        val keyCopy = tavilyKey
        thread {
            val clientResult = searchGuruWeb(apiKey = keyCopy, query = trimmed, maxResults = 6)
            val fallbackResult = if (clientResult.isSuccess && clientResult.getOrThrow().sources.isNotEmpty()) {
                Result.success(
                    clientResult.getOrThrow().sources.map { src ->
                        GuruSearchResult(
                            title = src.title,
                            snippet = clientResult.getOrThrow().contextText
                                .substringAfter("${src.title}\n", "")
                                .substringBefore("\n\n")
                                .removePrefix("URL: ${src.url}\n")
                                .removePrefix("Summary: ")
                                .ifBlank { src.title },
                            url = src.url
                        )
                    }
                )
            } else {
                runWebSearch(trimmed)
            }

            Handler(Looper.getMainLooper()).post {
                webSearching = false
                if (fallbackResult.isSuccess) {
                    webResults = fallbackResult.getOrThrow()
                    if (webResults.isEmpty()) {
                        webError = "कोई परिणाम नहीं मिला। कृपया दूसरे शब्दों से खोजें।"
                    }
                } else {
                    webError = fallbackResult.exceptionOrNull()?.message
                        ?: "Web search में समस्या आई।"
                }
            }
        }
    }

    fun saveProvider(provider: GuruProvider) {
        val key = normalizeApiKey(providerKeys[provider.id] ?: "")

        if (key.isBlank()) {
            providerTestResults[provider.id] = "पहले API Key डालें।"
            return
        }

        if (provider.id == "custom") {
            if (customUrl.trim().isBlank()) {
                providerTestResults["custom"] =
                    "Custom API URL डालना जरूरी है।"
                return
            }

            if (providerModels["custom"].orEmpty().isBlank()) {
                providerTestResults["custom"] =
                    "Custom Model ID डालना जरूरी है।"
                return
            }
        }

        providerKeys[provider.id] = key
        saveAllProviderConfigs()
        providerTestResults[provider.id] = "Settings सेव हो गईं।"
    }

    fun deleteProvider(provider: GuruProvider) {
        providerKeys[provider.id] = ""
        providerTestResults.remove(provider.id)
        saveAllProviderConfigs()

        if (selectedProviderId == provider.id) {
            val next = allProviders.firstOrNull {
                !providerKeys[it.id].isNullOrBlank()
            }

            selectedProviderId = next?.id ?: "gemini"
            saveAllProviderConfigs()
        }
    }

    fun createNewChat(
        keepDocument: Boolean = false,
        initialInput: String = ""
    ) {
        currentChatId = ""
        messageInput = initialInput
        selectedImagePath = null
        selectedImageMime = null
        if (!keepDocument) {
            selectedDocumentName = null
            selectedDocumentText = null
        }
        editingMessageIndex = null
        statusMessage = ""
        screen = "chat"
    }

    fun openExistingChat(chatId: String) {
        currentChatId = chatId
        editingMessageIndex = null
        messageInput = ""
        selectedImagePath = null
        selectedImageMime = null
        selectedDocumentName = null
        selectedDocumentText = null
        statusMessage = ""
        screen = "chat"
    }

    fun confirmDeleteChat(chatId: String) {
        saveChats(chats.filterNot { it.id == chatId })

        if (currentChatId == chatId) {
            currentChatId = ""
        }
    }

    fun testProvider(provider: GuruProvider) {
        val key = normalizeApiKey(providerKeys[provider.id] ?: "")

        if (key.isBlank()) {
            providerTestResults[provider.id] = "पहले API Key डालें।"
            return
        }

        val model = providerModels[provider.id]
            ?.trim()
            ?.ifBlank { provider.defaultModel }
            ?: provider.defaultModel

        if (provider.id == "custom" &&
            (customUrl.isBlank() || model.isBlank())
        ) {
            providerTestResults["custom"] =
                "API URL और Model ID दोनों डालें।"
            return
        }

        providerTesting[provider.id] = true
        providerTestResults[provider.id] = "कनेक्शन टेस्ट हो रहा है..."

        val url = if (provider.id == "custom") customUrl.trim() else ""

        thread {
            val result = requestAiProvider(
                providerId = provider.id,
                apiKey = key,
                model = model,
                userName = userName,
                messages = listOf(
                    GuruChatMessage(
                        "नमस्ते, केवल कनेक्शन टेस्ट करें।",
                        true
                    )
                ),
                customApiUrl = url
            )

            Handler(Looper.getMainLooper()).post {
                providerTesting[provider.id] = false

                providerTestResults[provider.id] =
                    if (result.isSuccess) {
                        "✓ Connection Successful"
                    } else {
                        "कनेक्शन असफल: ${
                            result.exceptionOrNull()?.message
                                ?: "अज्ञात समस्या"
                        }"
                    }
            }
        }
    }

    fun buildChatTitle(
        question: String,
        imagePath: String?,
        documentName: String?
    ): String {
        val cleanQuestion = question
            .replace("\n", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleanQuestion.isNotBlank()) {
            return cleanQuestion.take(36)
        }
        if (!documentName.isNullOrBlank()) {
            return documentName.take(36)
        }
        if (imagePath != null) {
            return "Photo Question"
        }
        return "Untitled"
    }

    fun sendMessage(editingIndex: Int? = null) {
        val question = messageInput.trim()
        val imagePath = selectedImagePath
        val imageMime = selectedImageMime
        val docName = selectedDocumentName
        val docText = selectedDocumentText

        val hasAttachment = !imagePath.isNullOrBlank() || !docText.isNullOrBlank()
        if (question.isEmpty() && !hasAttachment) return
        if (loading || readingDocument) return

        val provider = allProviders.firstOrNull {
            it.id == selectedProviderId
        } ?: GURU_PROVIDERS.first()

        val key = normalizeApiKey(providerKeys[provider.id] ?: "")

        if (key.isBlank()) {
            statusMessage = "पहले Settings में API Key जोड़ें।"
            screen = "settings"
            return
        }

        if (provider.id == "custom" &&
            (customUrl.isBlank() ||
                providerModels["custom"].orEmpty().isBlank())
        ) {
            statusMessage = "Custom API URL और Model ID सेट करें।"
            screen = "settings"
            return
        }

        var chat = chats.firstOrNull {
            it.id == currentChatId
        }

        if (chat == null) {
            chat = GuruChat(
                id = System.currentTimeMillis().toString(),
                title = buildChatTitle(question, imagePath, docName),
                updatedAt = System.currentTimeMillis(),
                messages = emptyList()
            )

            currentChatId = chat.id
        }

        val baseMessages = if (editingIndex != null) {
            chat.messages.take(editingIndex)
        } else {
            chat.messages
        }

        val inheritedDocName = if (editingIndex != null && docName.isNullOrBlank()) {
            chat.messages.getOrNull(editingIndex)?.documentName
        } else {
            docName
        }

        val inheritedDocText = if (editingIndex != null && docText.isNullOrBlank()) {
            chat.messages.getOrNull(editingIndex)?.documentText
        } else {
            docText
        }

        val updatedMessages = baseMessages + GuruChatMessage(
            text = question,
            isUser = true,
            imagePath = imagePath,
            imageMimeType = imageMime,
            documentName = inheritedDocName,
            documentText = inheritedDocText
        )

        val updatedChat = chat.copy(
            title = if (editingIndex == 0 || chat.messages.isEmpty()) {
                buildChatTitle(question, imagePath, inheritedDocName)
            } else {
                chat.title
            },
            updatedAt = System.currentTimeMillis(),
            messages = updatedMessages
        )

        saveChats(
            listOf(updatedChat) +
                chats.filterNot { it.id == updatedChat.id }
        )

        val selectedChatId = updatedChat.id
        val model = providerModels[provider.id]
            ?.trim()
            ?.ifBlank { provider.defaultModel }
            ?: provider.defaultModel

        val conversation = updatedMessages
        val customEndpoint = customUrl.trim()

        messageInput = ""
        selectedImagePath = null
        selectedImageMime = null
        selectedDocumentName = null
        selectedDocumentText = null
        editingMessageIndex = null
        loading = true
        statusMessage = ""

        thread {
            val result = requestAiProvider(
                providerId = provider.id,
                apiKey = key,
                model = model,
                userName = userName,
                messages = conversation,
                customApiUrl = customEndpoint
            )

            Handler(Looper.getMainLooper()).post {
                val latestChat = chats.firstOrNull {
                    it.id == selectedChatId
                }

                if (result.isSuccess && latestChat != null) {
                    val finalChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + GuruChatMessage(
                            text = result.getOrThrow(),
                            isUser = false
                        )
                    )

                    saveChats(
                        listOf(finalChat) +
                            chats.filterNot { it.id == selectedChatId }
                    )

                    statusMessage = ""
                } else {
                    statusMessage =
                        "जवाब नहीं मिला: ${
                            result.exceptionOrNull()?.message
                                ?: "अज्ञात समस्या"
                        }"
                }

                loading = false
            }
        }
    }

    fun regenerateLastResponse(targetChat: GuruChat) {
        if (loading || readingDocument) return
        val lastUserIdx = targetChat.messages.indexOfLast { it.isUser }
        if (lastUserIdx < 0) return

        val provider = allProviders.firstOrNull {
            it.id == selectedProviderId
        } ?: GURU_PROVIDERS.first()
        val key = normalizeApiKey(providerKeys[provider.id] ?: "")
        if (key.isBlank()) {
            statusMessage = "पहले Settings में API Key जोड़ें।"
            return
        }

        val conversation = targetChat.messages.take(lastUserIdx + 1)
        val trimmedChat = targetChat.copy(
            updatedAt = System.currentTimeMillis(),
            messages = conversation
        )
        saveChats(listOf(trimmedChat) + chats.filterNot { it.id == targetChat.id })

        val model = providerModels[provider.id]
            ?.trim()
            ?.ifBlank { provider.defaultModel }
            ?: provider.defaultModel
        val customEndpoint = customUrl.trim()

        loading = true
        statusMessage = ""

        thread {
            val result = requestAiProvider(
                providerId = provider.id,
                apiKey = key,
                model = model,
                userName = userName,
                messages = conversation,
                customApiUrl = customEndpoint
            )

            Handler(Looper.getMainLooper()).post {
                val latestChat = chats.firstOrNull { it.id == targetChat.id }
                if (result.isSuccess && latestChat != null) {
                    val updated = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + GuruChatMessage(
                            text = result.getOrThrow(),
                            isUser = false
                        )
                    )
                    saveChats(listOf(updated) + chats.filterNot { it.id == targetChat.id })
                } else {
                    statusMessage = "Regenerate असफल: ${result.exceptionOrNull()?.message ?: "अज्ञात समस्या"}"
                }
                loading = false
            }
        }
    }

    if (chatToDelete != null) {
        val targetChat = chatToDelete!!
        AlertDialog(
            onDismissRequest = { chatToDelete = null },
            containerColor = GuruSurface,
            titleContentColor = GuruText,
            textContentColor = GuruMuted,
            title = {
                Text(
                    text = "Delete Chat?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "\"${targetChat.title.ifBlank { "Untitled" }}\" को हमेशा के लिए हटाना चाहते हैं?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteChat(targetChat.id)
                        chatToDelete = null
                    }
                ) {
                    Text(
                        text = "Delete",
                        color = Color(0xFFFF7777),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { chatToDelete = null }) {
                    Text(
                        text = "Cancel",
                        color = GuruMuted
                    )
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GuruBlack)
    ) {
        if (screen != "dashboard" && screen != "chat") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GuruSurface)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { navigateToDashboard() }
                ) {
                    Icon(
                        Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = GuruText
                    )
                }

                Text(
                    text = when (screen) {
                        "settings" -> "AI Providers & Settings"
                        "documents" -> "Read Documents"
                        "web_search" -> "Web Search"
                        "history" -> "Chat History"
                        else -> ""
                    },
                    color = GuruText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = GuruBorder.copy(alpha = 0.6f), thickness = 1.dp)
        }

        when (screen) {
            "dashboard" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = GuruCard,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, GuruBorder),
                                modifier = Modifier.clickable {
                                    expandAllProviders = false
                                    statusMessage = ""
                                    screen = "settings"
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp,
                                        vertical = 7.dp
                                    ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(
                                                if (availableProviders.isNotEmpty()) {
                                                    GuruSuccess
                                                } else {
                                                    GuruError
                                                },
                                                CircleShape
                                            )
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = if (availableProviders.isNotEmpty()) {
                                            activeProvider.name
                                        } else {
                                            "Connect API"
                                        },
                                        color = GuruText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            Button(
                                onClick = { createNewChat() },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GuruPurple
                                ),
                                contentPadding = PaddingValues(
                                    horizontal = 14.dp,
                                    vertical = 8.dp
                                )
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "New Chat",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                DashboardFeatureCard(
                                    title = "Chat with AI",
                                    subtitle = "Ask & solve anything",
                                    icon = Icons.Default.Send,
                                    gradientColors = listOf(
                                        Color(0xFF3B1D7A),
                                        Color(0xFF1F163D)
                                    ),
                                    borderColor = GuruPurple.copy(alpha = 0.55f),
                                    iconBg = GuruPurple,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        statusMessage = ""
                                        screen = "chat"
                                    }
                                )

                                DashboardFeatureCard(
                                    title = "Web Search",
                                    subtitle = "Explore topics",
                                    icon = Icons.Default.Search,
                                    gradientColors = listOf(
                                        Color(0xFF18316E),
                                        Color(0xFF131E3D)
                                    ),
                                    borderColor = GuruBlue.copy(alpha = 0.55f),
                                    iconBg = GuruBlue,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        webError = ""
                                        statusMessage = ""
                                        screen = "web_search"
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                DashboardFeatureCard(
                                    title = "Read Documents",
                                    subtitle = "PDF, DOCX & TXT",
                                    icon = Icons.Default.Description,
                                    gradientColors = listOf(
                                        Color(0xFF591663),
                                        Color(0xFF2B133B)
                                    ),
                                    borderColor = GuruPink.copy(alpha = 0.55f),
                                    iconBg = GuruPink,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        statusMessage = ""
                                        screen = "documents"
                                    }
                                )

                                DashboardFeatureCard(
                                    title = "Settings",
                                    subtitle = "AI Providers & Keys",
                                    icon = Icons.Default.Settings,
                                    gradientColors = listOf(
                                        Color(0xFF0A4236),
                                        Color(0xFF152436)
                                    ),
                                    borderColor = GuruEmerald.copy(alpha = 0.55f),
                                    iconBg = GuruEmerald,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        expandAllProviders = false
                                        statusMessage = ""
                                        screen = "settings"
                                    }
                                )
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent Chats",
                                color = GuruText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )

                            if (chats.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        statusMessage = ""
                                        screen = "history"
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "View All (${chats.size})",
                                        color = GuruPurple,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    if (chats.isEmpty()) {
                        item {
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, GuruBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No saved chats yet. Start a new chat above.",
                                    color = GuruMuted,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(chats.take(6), key = { it.id }) { chat ->
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, GuruBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openExistingChat(chat.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        start = 12.dp,
                                        top = 8.dp,
                                        bottom = 8.dp,
                                        end = 4.dp
                                    ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(
                                                GuruPurple.copy(alpha = 0.16f),
                                                RoundedCornerShape(10.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Send,
                                            contentDescription = null,
                                            tint = GuruPurple,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    Spacer(Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = chat.title.ifBlank { "Untitled" },
                                            color = GuruText,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${chat.messages.size} messages • ${formatGuruRelativeTime(chat.updatedAt)}",
                                            color = GuruMuted,
                                            fontSize = 11.sp
                                        )
                                    }

                                    IconButton(
                                        onClick = { chatToDelete = chat },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete Chat",
                                            tint = Color(0xFFFF7777),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "documents" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
                ) {
                    item {
                        Surface(
                            color = GuruSurface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, GuruBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .background(
                                                GuruPink.copy(alpha = 0.18f),
                                                RoundedCornerShape(12.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            tint = GuruPink,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Choose Document",
                                            color = GuruText,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Supported formats: PDF, DOCX, TXT",
                                            color = GuruMuted,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("PDF", "DOCX", "TXT").forEach { ext ->
                                        Surface(
                                            color = GuruCard,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, GuruBorder)
                                        ) {
                                            Text(
                                                text = ext,
                                                color = GuruText,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(
                                                    horizontal = 10.dp,
                                                    vertical = 4.dp
                                                )
                                            )
                                        }
                                    }
                                }

                                Button(
                                    onClick = {
                                        documentLauncher.launch(
                                            arrayOf(
                                                "application/pdf",
                                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                "text/plain"
                                            )
                                        )
                                    },
                                    enabled = !readingDocument && !loading,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GuruPurple
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (readingDocument) {
                                            "Document पढ़ा जा रहा है..."
                                        } else {
                                            "Choose Document"
                                        },
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    if (readingDocument) {
                        item {
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, GuruPurple.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = GuruPurple,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Document पढ़ा जा रहा है...",
                                        color = GuruText,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    if (statusMessage.isNotBlank()) {
                        item {
                            Surface(
                                color = GuruError.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, GuruError.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = statusMessage,
                                    color = GuruError,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    if (!selectedDocumentName.isNullOrBlank() && !selectedDocumentText.isNullOrBlank()) {
                        item {
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, GuruPurple.copy(alpha = 0.65f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(
                                                    GuruSuccess.copy(alpha = 0.15f),
                                                    RoundedCornerShape(10.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Description,
                                                contentDescription = null,
                                                tint = GuruSuccess,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Selected Document",
                                                color = GuruSuccess,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = selectedDocumentName ?: "Document",
                                                color = GuruText,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            createNewChat(keepDocument = true)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GuruPurple
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            Icons.Default.Send,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Ask AI About This Document",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "web_search" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
                ) {
                    item {
                        Surface(
                            color = GuruSurface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, GuruBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = webQuery,
                                    onValueChange = {
                                        webQuery = it
                                        webError = ""
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    placeholder = { Text("Search any topic...") },
                                    keyboardOptions = KeyboardOptions(
                                        imeAction = ImeAction.Search
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onSearch = { performWebSearch(webQuery) }
                                    ),
                                    colors = guruTextFieldColors()
                                )

                                Button(
                                    onClick = { performWebSearch(webQuery) },
                                    enabled = !webSearching && webQuery.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GuruBlue
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (webSearching) "Searching..." else "Search",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    if (webSearching) {
                        item {
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, GuruBlue.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = GuruBlue,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Searching the web...",
                                        color = GuruMuted,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    if (webError.isNotBlank()) {
                        item {
                            Surface(
                                color = GuruError.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, GuruError.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = webError,
                                    color = GuruError,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    items(webResults) { itemResult ->
                        Surface(
                            color = GuruSurface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, GuruBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = itemResult.title,
                                    color = GuruText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                Text(
                                    text = itemResult.snippet,
                                    color = GuruMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (itemResult.url.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { openExternalUrl(itemResult.url) },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, GuruBlue.copy(alpha = 0.6f)),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                Icons.Default.OpenInNew,
                                                contentDescription = null,
                                                tint = GuruBlue,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "Open Link",
                                                color = GuruText,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            val summaryPrompt =
                                                "Explain more about \"${itemResult.title}\" based on: ${itemResult.snippet}"
                                            createNewChat(initialInput = summaryPrompt)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GuruPurple
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.Send,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Ask AI",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "history" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Button(
                            onClick = { createNewChat() },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GuruPurple
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("New Chat", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (chats.isEmpty()) {
                        item {
                            Text(
                                text = "अभी कोई पुरानी chat सेव नहीं है।",
                                color = GuruMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 20.dp)
                            )
                        }
                    } else {
                        items(chats, key = { it.id }) { chat ->
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, GuruBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openExistingChat(chat.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        start = 14.dp,
                                        top = 10.dp,
                                        bottom = 10.dp,
                                        end = 6.dp
                                    ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = chat.title.ifBlank { "Untitled" },
                                            color = GuruText,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = "${chat.messages.size} messages • ${formatGuruRelativeTime(chat.updatedAt)}",
                                            color = GuruMuted,
                                            fontSize = 11.sp
                                        )
                                    }

                                    IconButton(
                                        onClick = { chatToDelete = chat }
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete Chat",
                                            tint = Color(0xFFFF7777),
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "settings" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
                ) {
                    items(allProviders, key = { it.id }) { provider ->
                        val isConnected = !providerKeys[provider.id].isNullOrBlank()
                        val isSelected = selectedProviderId == provider.id && isConnected

                        var expanded by remember(
                            provider.id,
                            expandAllProviders
                        ) {
                            mutableStateOf(
                                expandAllProviders || !isConnected
                            )
                        }

                        Surface(
                            color = GuruSurface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = when {
                                    isSelected -> GuruPurple.copy(alpha = 0.8f)
                                    isConnected -> GuruSuccess.copy(alpha = 0.45f)
                                    else -> GuruBorder
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val testResult = providerTestResults[provider.id]

                                if (!testResult.isNullOrBlank()) {
                                    Surface(
                                        color = when {
                                            testResult.contains("Successful") ||
                                                testResult.contains("सेव") ->
                                                GuruSuccess.copy(alpha = 0.14f)
                                            testResult.contains("टेस्ट हो रहा") ->
                                                GuruPurple.copy(alpha = 0.16f)
                                            else -> GuruError.copy(alpha = 0.14f)
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            testResult,
                                            color = when {
                                                testResult.contains("Successful") ||
                                                    testResult.contains("सेव") ->
                                                    GuruSuccess
                                                testResult.contains("टेस्ट हो रहा") ->
                                                    GuruPurple
                                                else -> GuruError
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(
                                                horizontal = 10.dp,
                                                vertical = 6.dp
                                            )
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                provider.name,
                                                color = GuruText,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )

                                            Surface(
                                                color = if (isConnected) {
                                                    GuruSuccess.copy(alpha = 0.16f)
                                                } else {
                                                    GuruCard
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isConnected) {
                                                        GuruSuccess.copy(alpha = 0.5f)
                                                    } else {
                                                        GuruBorder
                                                    }
                                                )
                                            ) {
                                                Text(
                                                    text = if (isConnected) "Connected" else "Not Connected",
                                                    color = if (isConnected) GuruSuccess else GuruMuted,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(
                                                        horizontal = 7.dp,
                                                        vertical = 3.dp
                                                    )
                                                )
                                            }
                                        }

                                        Spacer(Modifier.height(3.dp))

                                        Text(
                                            text = if (provider.id == "custom") {
                                                providerModels["custom"].orEmpty().ifBlank { "Custom Endpoint" }
                                            } else {
                                                "Model: ${providerModels[provider.id]?.ifBlank { provider.defaultModel } ?: provider.defaultModel}"
                                            },
                                            color = GuruMuted,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    TextButton(onClick = { expanded = !expanded }) {
                                        Text(
                                            if (expanded) "Close" else "Edit",
                                            color = GuruPurple,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                if (isConnected) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isSelected) {
                                                    GuruPurple.copy(alpha = 0.16f)
                                                } else {
                                                    GuruCard
                                                }
                                            )
                                            .clickable {
                                                selectedProviderId = provider.id
                                                saveAllProviderConfigs()
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = selectedProviderId == provider.id,
                                            onClick = {
                                                selectedProviderId = provider.id
                                                saveAllProviderConfigs()
                                            },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = GuruPurple
                                            )
                                        )
                                        Text(
                                            text = if (isSelected) {
                                                "Active Default AI"
                                            } else {
                                                "Set as Active AI"
                                            },
                                            color = if (isSelected) GuruText else GuruMuted,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = null,
                                                tint = GuruPurple,
                                                modifier = Modifier
                                                    .padding(end = 8.dp)
                                                    .size(16.dp)
                                            )
                                        }
                                    }
                                }

                                if (expanded) {
                                    if (provider.id == "custom") {
                                        OutlinedTextField(
                                            value = customName,
                                            onValueChange = { customName = it },
                                            modifier = Modifier.fillMaxWidth(),
                                            label = { Text("Custom Provider Name") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = guruTextFieldColors()
                                        )
                                    }

                                    OutlinedTextField(
                                        value = providerKeys[provider.id] ?: "",
                                        onValueChange = {
                                            providerKeys[provider.id] = it
                                            providerTestResults.remove(provider.id)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("API Key") },
                                        placeholder = { Text("Enter API Key") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        visualTransformation = if (showApiKeys) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        trailingIcon = {
                                            IconButton(
                                                onClick = {
                                                    showApiKeys = !showApiKeys
                                                }
                                            ) {
                                                Icon(
                                                    if (showApiKeys) {
                                                        Icons.Default.VisibilityOff
                                                    } else {
                                                        Icons.Default.Visibility
                                                    },
                                                    contentDescription = "Show API Key",
                                                    tint = GuruMuted
                                                )
                                            }
                                        },
                                        colors = guruTextFieldColors()
                                    )

                                    OutlinedTextField(
                                        value = providerModels[provider.id]
                                            ?: provider.defaultModel,
                                        onValueChange = {
                                            providerModels[provider.id] = it
                                            providerTestResults.remove(provider.id)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("Model ID") },
                                        placeholder = { Text("Enter Model ID") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = guruTextFieldColors()
                                    )

                                    if (provider.id == "custom") {
                                        OutlinedTextField(
                                            value = customUrl,
                                            onValueChange = {
                                                customUrl = it
                                                providerTestResults.remove("custom")
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            label = {
                                                Text("API URL / Chat Completions Endpoint")
                                            },
                                            placeholder = {
                                                Text("https://example.com/v1/chat/completions")
                                            },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = guruTextFieldColors()
                                        )
                                    } else {
                                        Text(
                                            "Get API Key →",
                                            color = GuruPurple,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.clickable {
                                                openProviderWebsite(provider)
                                            }
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { saveProvider(provider) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = GuruPurple
                                            )
                                        ) {
                                            Text("Save", fontWeight = FontWeight.SemiBold)
                                        }

                                        OutlinedButton(
                                            onClick = { testProvider(provider) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                GuruPurple.copy(alpha = 0.6f)
                                            ),
                                            enabled = providerTesting[provider.id] != true
                                        ) {
                                            Text(
                                                text = if (providerTesting[provider.id] == true) {
                                                    "Testing..."
                                                } else {
                                                    "Test"
                                                },
                                                color = GuruText,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }

                                    if (isConnected) {
                                        OutlinedButton(
                                            onClick = {
                                                deleteProvider(provider)
                                                expanded = false
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                Color(0xFFFF7777).copy(alpha = 0.5f)
                                            ),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = Color(0xFFFF7777)
                                            )
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text("Remove API Key", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Surface(
                            color = GuruSurface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, GuruBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Web Search Key (Optional)",
                                    color = GuruText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                OutlinedTextField(
                                    value = tavilyKey,
                                    onValueChange = { tavilyKey = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Tavily API Key") },
                                    placeholder = { Text("Leave blank for public search") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = guruTextFieldColors()
                                )
                            }
                        }
                    }

                    item {
                        if (statusMessage.isNotBlank()) {
                            Text(
                                statusMessage,
                                color = GuruError,
                                fontSize = 12.sp
                            )
                        }

                        Button(
                            onClick = {
                                saveAllProviderConfigs()

                                val firstAvailable = allProviders.firstOrNull {
                                    !providerKeys[it.id].isNullOrBlank()
                                }

                                if (firstAvailable == null) {
                                    statusMessage =
                                        "कम से कम एक API Key जोड़ें और Save करें।"
                                } else {
                                    if (
                                        providerKeys[selectedProviderId].isNullOrBlank()
                                    ) {
                                        selectedProviderId = firstAvailable.id
                                        saveAllProviderConfigs()
                                    }

                                    expandAllProviders = false
                                    screen = "dashboard"
                                    statusMessage = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GuruPurple
                            )
                        ) {
                            Text(
                                "Done",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(GuruBlack)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { navigateToDashboard() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.ArrowBack,
                                contentDescription = "Back",
                                tint = GuruText,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(Modifier.width(4.dp))

                        if (availableProviders.isNotEmpty()) {
                            Box {
                                Surface(
                                    color = GuruCard,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, GuruBorder),
                                    modifier = Modifier.clickable {
                                        showProviderMenu = true
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            horizontal = 12.dp,
                                            vertical = 6.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .background(GuruPurple, CircleShape)
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = activeProvider.name,
                                            color = GuruText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "  ▼",
                                            color = GuruMuted,
                                            fontSize = 9.sp
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showProviderMenu,
                                    onDismissRequest = { showProviderMenu = false },
                                    modifier = Modifier.background(GuruSurface)
                                ) {
                                    availableProviders.forEach { provider ->
                                        DropdownMenuItem(
                                            text = { Text(provider.name, color = GuruText) },
                                            onClick = {
                                                selectedProviderId = provider.id
                                                saveAllProviderConfigs()
                                                showProviderMenu = false
                                                statusMessage = ""
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(
                                color = GuruCard,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, GuruBorder),
                                modifier = Modifier.clickable {
                                    expandAllProviders = true
                                    screen = "settings"
                                }
                            ) {
                                Text(
                                    text = "Connect API",
                                    color = GuruMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp,
                                        vertical = 6.dp
                                    )
                                )
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        if (currentChat != null) {
                            IconButton(
                                onClick = { chatToDelete = currentChat },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete Chat",
                                    tint = Color(0xFFFF7777),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = { createNewChat() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "New Chat",
                                tint = GuruText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    LazyColumn(
                        state = chatListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        if (currentChat == null || currentChat.messages.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 64.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "How can I help you today?",
                                        color = GuruMuted,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                currentChat.messages,
                                key = { index, _ -> "${currentChat.id}_$index" }
                            ) { index, message ->
                                if (message.isUser) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .widthIn(max = 310.dp)
                                                .clip(
                                                    RoundedCornerShape(
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = 18.dp,
                                                        bottomEnd = 4.dp
                                                    )
                                                )
                                                .background(
                                                    Brush.linearGradient(
                                                        colors = listOf(
                                                            GuruPurple.copy(alpha = 0.38f),
                                                            GuruViolet.copy(alpha = 0.26f)
                                                        )
                                                    )
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = GuruPurple.copy(alpha = 0.6f),
                                                    shape = RoundedCornerShape(
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = 18.dp,
                                                        bottomEnd = 4.dp
                                                    )
                                                )
                                                .padding(12.dp)
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                val path = message.imagePath
                                                if (!path.isNullOrBlank()) {
                                                    val bitmap = remember(path) {
                                                        decodeSampledBitmapFromFile(
                                                            path,
                                                            1080
                                                        )
                                                    }

                                                    if (bitmap != null) {
                                                        Image(
                                                            bitmap = bitmap.asImageBitmap(),
                                                            contentDescription = "Attached photo",
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .heightIn(max = 220.dp)
                                                        )
                                                    } else {
                                                        Text(
                                                            "Photo उपलब्ध नहीं है",
                                                            color = GuruMuted,
                                                            fontSize = 11.sp
                                                        )
                                                    }
                                                }

                                                val docName = message.documentName
                                                if (!docName.isNullOrBlank()) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(
                                                                GuruBlack.copy(alpha = 0.45f),
                                                                RoundedCornerShape(10.dp)
                                                            )
                                                            .border(
                                                                1.dp,
                                                                GuruPink.copy(alpha = 0.45f),
                                                                RoundedCornerShape(10.dp)
                                                            )
                                                            .padding(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Description,
                                                            contentDescription = null,
                                                            tint = GuruPink,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = docName,
                                                            color = GuruText,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }

                                                if (message.text.isNotBlank()) {
                                                    Text(
                                                        text = message.text,
                                                        color = GuruText,
                                                        fontSize = 15.sp,
                                                        lineHeight = 22.sp
                                                    )
                                                }
                                            }
                                        }

                                        TextButton(
                                            onClick = {
                                                if (!loading && !readingDocument) {
                                                    editingMessageIndex = index
                                                    messageInput = message.text
                                                    selectedImagePath = null
                                                    selectedImageMime = null
                                                    selectedDocumentName = message.documentName
                                                    selectedDocumentText = message.documentText
                                                }
                                            },
                                            enabled = !loading && !readingDocument,
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                            modifier = Modifier.height(26.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = null,
                                                tint = GuruMuted,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                "Edit",
                                                color = GuruMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                } else {
                                    val isLastMessage = index == currentChat.messages.lastIndex
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(
                                                    RoundedCornerShape(
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = 4.dp,
                                                        bottomEnd = 18.dp
                                                    )
                                                )
                                                .background(GuruSurface)
                                                .border(
                                                    width = 1.dp,
                                                    color = GuruBorder,
                                                    shape = RoundedCornerShape(
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = 4.dp,
                                                        bottomEnd = 18.dp
                                                    )
                                                )
                                                .padding(14.dp)
                                        ) {
                                            Text(
                                                text = message.text,
                                                color = GuruText,
                                                fontSize = 15.sp,
                                                lineHeight = 23.sp,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }

                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TextButton(
                                                onClick = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                                        as ClipboardManager
                                                    clipboard.setPrimaryClip(
                                                        ClipData.newPlainText("AI Response", message.text)
                                                    )
                                                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                                modifier = Modifier.height(26.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.ContentCopy,
                                                    contentDescription = "Copy",
                                                    tint = GuruMuted,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("Copy", color = GuruMuted, fontSize = 11.sp)
                                            }

                                            if (isLastMessage && !loading) {
                                                TextButton(
                                                    onClick = { regenerateLastResponse(currentChat) },
                                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                                    modifier = Modifier.height(26.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Refresh,
                                                        contentDescription = "Regenerate",
                                                        tint = GuruMuted,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Regenerate", color = GuruMuted, fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (readingDocument) {
                            item {
                                Surface(
                                    color = GuruSurface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, GuruPink.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        "Document पढ़ा जा रहा है...",
                                        color = GuruMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        if (loading) {
                            item {
                                Surface(
                                    color = GuruSurface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, GuruPurple.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = GuruPurple,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            "Thinking...",
                                            color = GuruMuted,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (statusMessage.isNotBlank()) {
                        Surface(
                            color = GuruError.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, GuruError.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                statusMessage,
                                color = GuruError,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (editingMessageIndex != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .background(GuruCard, RoundedCornerShape(12.dp))
                                .border(1.dp, GuruPurple.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Editing message",
                                color = GuruPurple,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )

                            TextButton(
                                onClick = {
                                    editingMessageIndex = null
                                    messageInput = ""
                                    selectedImagePath = null
                                    selectedImageMime = null
                                    selectedDocumentName = null
                                    selectedDocumentText = null
                                }
                            ) {
                                Text("Cancel", color = GuruMuted, fontSize = 12.sp)
                            }
                        }
                    }

                    if (!selectedImagePath.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .background(GuruCard, RoundedCornerShape(14.dp))
                                .border(1.dp, GuruPurple.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val preview = remember(selectedImagePath) {
                                selectedImagePath?.let { path ->
                                    decodeSampledBitmapFromFile(path, 512)
                                }
                            }

                            if (preview != null) {
                                Image(
                                    bitmap = preview.asImageBitmap(),
                                    contentDescription = "Selected photo",
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(GuruBlack)
                                )
                            }

                            Spacer(Modifier.width(10.dp))

                            Text(
                                "Image attached",
                                color = GuruText,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )

                            TextButton(
                                onClick = {
                                    selectedImagePath = null
                                    selectedImageMime = null
                                }
                            ) {
                                Text("Remove", color = GuruError, fontSize = 12.sp)
                            }
                        }
                    }

                    if (!selectedDocumentName.isNullOrBlank() && !selectedDocumentText.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .background(GuruCard, RoundedCornerShape(14.dp))
                                .border(1.dp, GuruPink.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Description,
                                contentDescription = null,
                                tint = GuruPink,
                                modifier = Modifier.size(20.dp)
                            )

                            Spacer(Modifier.width(8.dp))

                            Text(
                                text = selectedDocumentName ?: "Document",
                                color = GuruText,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            TextButton(
                                onClick = {
                                    selectedDocumentName = null
                                    selectedDocumentText = null
                                }
                            ) {
                                Text("Remove", color = GuruError, fontSize = 12.sp)
                            }
                        }
                    }

                    val canSend = !loading && !readingDocument && (
                        messageInput.isNotBlank() ||
                            !selectedImagePath.isNullOrBlank() ||
                            !selectedDocumentText.isNullOrBlank()
                        )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .background(
                                GuruCard,
                                RoundedCornerShape(26.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (canSend) {
                                    GuruPurple.copy(alpha = 0.65f)
                                } else {
                                    GuruBorder
                                },
                                shape = RoundedCornerShape(26.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box {
                            IconButton(
                                onClick = {
                                    showAttachmentMenu = true
                                },
                                enabled = !loading && !readingDocument,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Add attachment",
                                    tint = GuruMuted,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showAttachmentMenu,
                                onDismissRequest = {
                                    showAttachmentMenu = false
                                },
                                modifier = Modifier.background(GuruSurface)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Camera", color = GuruText) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.CameraAlt,
                                            contentDescription = null,
                                            tint = GuruPurple
                                        )
                                    },
                                    onClick = {
                                        showAttachmentMenu = false
                                        try {
                                            cameraLauncher.launch(null)
                                        } catch (_: Exception) {
                                            statusMessage =
                                                "इस device पर camera उपलब्ध नहीं है।"
                                        }
                                    }
                                )

                                DropdownMenuItem(
                                    text = { Text("Photos", color = GuruText) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Image,
                                            contentDescription = null,
                                            tint = GuruBlue
                                        )
                                    },
                                    onClick = {
                                        showAttachmentMenu = false
                                        photoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )

                                DropdownMenuItem(
                                    text = { Text("Documents", color = GuruText) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            tint = GuruPink
                                        )
                                    },
                                    onClick = {
                                        showAttachmentMenu = false
                                        documentLauncher.launch(
                                            arrayOf(
                                                "application/pdf",
                                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                "text/plain"
                                            )
                                        )
                                    }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = messageInput,
                            onValueChange = { messageInput = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text("Message...")
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(22.dp),
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    sendMessage(editingMessageIndex)
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = GuruText,
                                unfocusedTextColor = GuruText,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                cursorColor = Color.White,
                                focusedPlaceholderColor = GuruMuted,
                                unfocusedPlaceholderColor = GuruMuted
                            )
                        )

                        Spacer(Modifier.width(4.dp))

                        IconButton(
                            onClick = {
                                sendMessage(editingMessageIndex)
                            },
                            enabled = canSend,
                            modifier = Modifier
                                .size(40.dp)
                                .background(
                                    if (canSend) {
                                        Brush.linearGradient(
                                            colors = listOf(GuruPurple, GuruViolet)
                                        )
                                    } else {
                                        Brush.linearGradient(
                                            colors = listOf(Color(0xFF2D3446), Color(0xFF2D3446))
                                        )
                                    },
                                    CircleShape
                                )
                        ) {
                            Icon(
                                Icons.Default.Send,
                                contentDescription = "Send",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun runWebSearch(query: String): Result<List<GuruSearchResult>> {
    var connection: HttpURLConnection? = null

    return try {
        val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
        val endpoint =
            "https://api.duckduckgo.com/?q=$encodedQuery&format=json&no_html=1&skip_disambig=1"

        connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.setRequestProperty("User-Agent", "SmartFocusAI/1.0")

        val code = connection.responseCode
        if (code !in 200..299) {
            throw Exception("Search HTTP $code")
        }

        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val results = mutableListOf<GuruSearchResult>()

        val heading = json.optString("Heading").trim()
        val abstractText = json.optString("AbstractText").trim()
        val abstractUrl = json.optString("AbstractURL").trim()

        if (abstractText.isNotBlank()) {
            results.add(
                GuruSearchResult(
                    title = heading.ifBlank { query.trim() },
                    snippet = abstractText,
                    url = abstractUrl
                )
            )
        }

        fun collectTopics(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                if (results.size >= 8) break
                val item = arr.optJSONObject(i) ?: continue
                if (item.has("Topics")) {
                    collectTopics(item.optJSONArray("Topics"))
                } else {
                    val text = item.optString("Text").trim()
                    val firstUrl = item.optString("FirstURL").trim()
                    if (text.isNotBlank()) {
                        val titlePart = text.substringBefore(" - ").trim().ifBlank { text }
                        results.add(
                            GuruSearchResult(
                                title = titlePart,
                                snippet = text,
                                url = firstUrl
                            )
                        )
                    }
                }
            }
        }

        collectTopics(json.optJSONArray("RelatedTopics"))
        Result.success(results)
    } catch (e: Exception) {
        Result.failure(e)
    } finally {
        connection?.disconnect()
    }
}

@Composable
private fun DashboardFeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    gradientColors: List<Color>,
    borderColor: Color,
    iconBg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(114.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(colors = gradientColors))
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            iconBg.copy(alpha = 0.25f),
                            RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Icon(
                    imageVector = Icons.Default.ArrowForward,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = GuruText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = GuruText.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun formatGuruRelativeTime(timestamp: Long): String {
    if (timestamp <= 0L) return "Recently"
    val diff = System.currentTimeMillis() - timestamp
    val minutes = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    return when {
        minutes < 1L -> "Just now"
        minutes < 60L -> "${minutes}m ago"
        hours < 24L -> "${hours}h ago"
        days < 7L -> "${days}d ago"
        else -> "${days / 7L}w ago"
    }
}

@Composable
private fun guruTextFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = GuruText,
        unfocusedTextColor = GuruText,
        focusedBorderColor = Color(0xFF66758C),
        unfocusedBorderColor = Color(0xFF3A4352),
        focusedLabelColor = Color(0xFFB9C6D8),
        unfocusedLabelColor = GuruMuted,
        cursorColor = Color.White,
        focusedPlaceholderColor = GuruMuted,
        unfocusedPlaceholderColor = GuruMuted
    )

private fun loadGuruChats(json: String?): List<GuruChat> {
    return try {
        val array = JSONArray(json ?: "[]")
        val result = mutableListOf<GuruChat>()

        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val messageArray = obj.optJSONArray("messages") ?: JSONArray()
            val messages = mutableListOf<GuruChatMessage>()

            for (j in 0 until messageArray.length()) {
                val msg = messageArray.getJSONObject(j)

                messages.add(
                    GuruChatMessage(
                        text = msg.optString("text"),
                        isUser = msg.optBoolean("isUser"),
                        imagePath = msg.optString("imagePath")
                            .takeIf { it.isNotBlank() && it != "null" },
                        imageMimeType = msg.optString("imageMimeType")
                            .takeIf { it.isNotBlank() && it != "null" },
                        documentName = msg.optString("documentName")
                            .takeIf { it.isNotBlank() && it != "null" },
                        documentText = msg.optString("documentText")
                            .takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }

            result.add(
                GuruChat(
                    id = obj.optString("id"),
                    title = obj.optString("title", "Untitled"),
                    updatedAt = obj.optLong("updatedAt"),
                    messages = messages
                )
            )
        }

        // Duplicate chat ids would crash LazyColumn ("Key was already used"),
        // so de-duplicate defensively before returning.
        result.distinctBy { it.id }.sortedByDescending { it.updatedAt }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveGuruChats(chats: List<GuruChat>): String {
    val array = JSONArray()

    chats.forEach { chat ->
        val messageArray = JSONArray()

        chat.messages.forEach { message ->
            messageArray.put(
                JSONObject()
                    .put("text", message.text)
                    .put("isUser", message.isUser)
                    .put("imagePath", message.imagePath ?: "")
                    .put("imageMimeType", message.imageMimeType ?: "")
                    .put("documentName", message.documentName ?: "")
                    .put("documentText", message.documentText ?: "")
            )
        }

        array.put(
            JSONObject()
                .put("id", chat.id)
                .put("title", chat.title)
                .put("updatedAt", chat.updatedAt)
                .put("messages", messageArray)
        )
    }

    return array.toString()
}

private fun buildPromptTextForAi(message: GuruChatMessage): String {
    val docName = message.documentName?.takeIf { it.isNotBlank() }
    val docText = message.documentText?.takeIf { it.isNotBlank() }
    val question = message.text.trim()

    if (docText == null) {
        return question
    }

    val safeName = docName ?: "Document"
    val promptPart = if (question.isNotBlank()) {
        question
    } else {
        "इस Document का सारांश दें और मुख्य बातें समझाएँ।"
    }

    return "Document Name: $safeName\n\n" +
        "Document Content:\n\"\"\"\n$docText\n\"\"\"\n\n" +
        "User Question: $promptPart"
}

private fun requestAiProvider(
    providerId: String,
    apiKey: String,
    model: String,
    userName: String,
    messages: List<GuruChatMessage>,
    customApiUrl: String = ""
): Result<String> {
    var connection: HttpURLConnection? = null

    return try {
        val cleanKey = apiKey.trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .filterNot { it.isWhitespace() }

        if (cleanKey.isBlank()) throw Exception("API Key खाली है।")
        if (model.isBlank()) throw Exception("Model ID खाली है।")

        val isGemini = providerId == "gemini"

        val requestUrl = when (providerId) {
            "gemini" -> {
                val encodedKey = URLEncoder.encode(cleanKey, "UTF-8")
                val encodedModel = URLEncoder.encode(model, "UTF-8")
                "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent?key=$encodedKey"
            }

            "openai" -> "https://api.openai.com/v1/chat/completions"
            "groq" -> "https://api.groq.com/openai/v1/chat/completions"
            "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"

            "custom" -> {
                if (customApiUrl.isBlank()) {
                    throw Exception("Custom API URL खाली है।")
                }
                customApiUrl.trim()
            }

            else -> throw Exception("यह AI Provider उपलब्ध नहीं है।")
        }

        connection = URL(requestUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 90000
        connection.doOutput = true

        connection.setRequestProperty(
            "Content-Type",
            "application/json; charset=UTF-8"
        )

        if (!isGemini) {
            connection.setRequestProperty(
                "Authorization",
                "Bearer $cleanKey"
            )

            if (providerId == "openrouter") {
                connection.setRequestProperty(
                    "HTTP-Referer",
                    "https://github.com/uzumaki926/Smart-Focus-AI"
                )
                connection.setRequestProperty("X-Title", "Smart Focus AI")
            }
        }

        val systemPrompt =
            "तुम एक सहायक AI Tutor हो। उपयोगकर्ता का नाम $userName है। " +
            "उसे सरल, स्पष्ट और उपयोगी हिंदी या उसकी भाषा में जवाब दो। " +
            "अगर उपयोगकर्ता ने फोटो भेजी है तो फोटो को ध्यान से देखकर सवाल का जवाब दो। " +
            "अगर उपयोगकर्ता ने Document या उसका टेक्स्ट भेजा है तो उसी Document की जानकारी के आधार पर सटीक जवाब दो। " +
            "जवाब को साफ और पढ़ने में आसान रखो। " +
            "बिना जरूरत special characters, सजावटी चिन्ह या emojis का इस्तेमाल मत करो। " +
            "Heading की जरूरत हो तो सामान्य शब्दों के साथ colon लगाओ। " +
            "सूची जरूरी हो तो साधारण dash या numbering इस्तेमाल करो। " +
            "गणित, code या वैज्ञानिक notation जरूरी हो तो सही notation बनाए रखो। " +
            "छोटे और स्पष्ट paragraphs में जवाब दो। बातचीत के पिछले संदेशों का ध्यान रखो।"

        val recentMessages = messages.takeLast(24)

        val request = if (isGemini) {
            val contents = JSONArray()

            recentMessages.forEach { message ->
                val parts = JSONArray()
                val formattedText = if (message.isUser) {
                    buildPromptTextForAi(message)
                } else {
                    message.text
                }

                if (formattedText.isNotBlank()) {
                    parts.put(JSONObject().put("text", formattedText))
                }

                val imagePath = message.imagePath
                if (message.isUser && !imagePath.isNullOrBlank()) {
                    val imageFile = File(imagePath)

                    if (!imageFile.exists()) {
                        throw Exception("पुरानी photo file नहीं मिली।")
                    }

                    val (imageBytes, recompressedMime) =
                        loadImageBytesForAi(imageFile)
                    val encoded = Base64.encodeToString(
                        imageBytes,
                        Base64.NO_WRAP
                    )

                    parts.put(
                        JSONObject()
                            .put(
                                "inlineData",
                                JSONObject()
                                    .put(
                                        "mimeType",
                                        recompressedMime.ifBlank {
                                            message.imageMimeType ?: "image/jpeg"
                                        }
                                    )
                                    .put("data", encoded)
                            )
                    )
                }

                contents.put(
                    JSONObject()
                        .put(
                            "role",
                            if (message.isUser) "user" else "model"
                        )
                        .put("parts", parts)
                )
            }

            JSONObject()
                .put("contents", contents)
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put("text", systemPrompt)
                        )
                    )
                )
        } else {
            val apiMessages = JSONArray()

            apiMessages.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", systemPrompt)
            )

            recentMessages.forEach { message ->
                val imagePath = message.imagePath
                val formattedText = if (message.isUser) {
                    buildPromptTextForAi(message)
                } else {
                    message.text
                }

                if (message.isUser && !imagePath.isNullOrBlank()) {
                    val imageFile = File(imagePath)

                    if (!imageFile.exists()) {
                        throw Exception("पुरानी photo file नहीं मिली।")
                    }

                    val (imageBytes, recompressedMime) =
                        loadImageBytesForAi(imageFile)
                    val mime = recompressedMime.ifBlank {
                        message.imageMimeType ?: "image/jpeg"
                    }
                    val encoded = Base64.encodeToString(
                        imageBytes,
                        Base64.NO_WRAP
                    )

                    val parts = JSONArray()

                    if (formattedText.isNotBlank()) {
                        parts.put(
                            JSONObject()
                                .put("type", "text")
                                .put("text", formattedText)
                        )
                    } else {
                        parts.put(
                            JSONObject()
                                .put("type", "text")
                                .put("text", "इस फोटो का विश्लेषण करो।")
                        )
                    }

                    parts.put(
                        JSONObject()
                            .put("type", "image_url")
                            .put(
                                "image_url",
                                JSONObject().put(
                                    "url",
                                    "data:$mime;base64,$encoded"
                                )
                            )
                    )

                    apiMessages.put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", parts)
                    )
                } else {
                    apiMessages.put(
                        JSONObject()
                            .put(
                                "role",
                                if (message.isUser) "user" else "assistant"
                            )
                            .put("content", formattedText)
                    )
                }
            }

            JSONObject()
                .put("model", model)
                .put("messages", apiMessages)
                .put("temperature", 0.7)
        }

        connection.outputStream.use {
            it.write(request.toString().toByteArray(Charsets.UTF_8))
        }

        val responseCode = connection.responseCode

        val responseText = if (responseCode in 200..299) {
            connection.inputStream
                .bufferedReader()
                .use { it.readText() }
        } else {
            connection.errorStream
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: "HTTP Error $responseCode"
        }

        if (responseCode !in 200..299) {
            val errorMessage = try {
                JSONObject(responseText)
                    .optJSONObject("error")
                    ?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: JSONObject(responseText)
                        .optString("message")
                        .ifBlank { responseText }
            } catch (_: Exception) {
                responseText
            }

            throw Exception("HTTP $responseCode: $errorMessage")
        }

        val response = JSONObject(responseText)

        val answer = if (isGemini) {
            val candidates = response.optJSONArray("candidates")
                ?: throw Exception("Gemini से कोई जवाब नहीं मिला।")

            if (candidates.length() == 0) {
                throw Exception("Gemini ने खाली जवाब दिया।")
            }

            val parts = candidates
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")

            buildString {
                for (i in 0 until parts.length()) {
                    append(parts.getJSONObject(i).optString("text", ""))
                }
            }.trim()
        } else {
            val choices = response.optJSONArray("choices")
                ?: throw Exception("AI से कोई जवाब नहीं मिला।")

            if (choices.length() == 0) {
                throw Exception("AI ने खाली जवाब दिया।")
            }

            val content = choices
                .getJSONObject(0)
                .getJSONObject("message")
                .opt("content")

            when (content) {
                is String -> content.trim()

                is JSONArray -> {
                    buildString {
                        for (i in 0 until content.length()) {
                            val part = content.optJSONObject(i)
                            append(part?.optString("text", "").orEmpty())
                        }
                    }.trim()
                }

                else -> ""
            }
        }

        if (answer.isBlank()) {
            throw Exception("AI का जवाब खाली है।")
        }

        Result.success(answer)
    } catch (e: Exception) {
        Result.failure(e)
    } finally {
        connection?.disconnect()
    }
}
