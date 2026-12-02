package com.smartfocusai.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext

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

private const val GURU_PREFS = "smart_focus_ai_tutor"
private const val GURU_CHATS_KEY = "saved_chats"
private const val GURU_NAME_KEY = "user_name"
private const val GURU_API_KEY = "gemini_api_key"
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

private fun saveGuruImage(
    context: Context,
    bytes: ByteArray,
    mimeType: String
): String {
    val directory = File(context.filesDir, "guru_images")
    if (!directory.exists()) directory.mkdirs()

    val extension = when {
        mimeType.contains("png") -> "png"
        mimeType.contains("webp") -> "webp"
        else -> "jpg"
    }

    val file = File(
        directory,
        "image_${System.currentTimeMillis()}.$extension"
    )

    file.writeBytes(bytes)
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

    val oldName = remember {
        context.getSharedPreferences(
            "ai_guru_preferences",
            Context.MODE_PRIVATE
        ).getString("user_name", "").orEmpty()
    }

    var userName by remember {
        mutableStateOf(
            prefs.getString(GURU_NAME_KEY, null) ?: oldName
        )
    }

    val savedProviderJson = remember {
        prefs.getString(GURU_PROVIDERS_KEY, null)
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

    var screen by remember {
        mutableStateOf(
            if (userName.isBlank()) "name" else "dashboard"
        )
    }

    var nameInput by remember { mutableStateOf("") }
    var messageInput by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var readingDocument by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }

    var showMenu by remember { mutableStateOf(false) }
    var showChatList by remember { mutableStateOf(true) }
    var showProviderMenu by remember { mutableStateOf(false) }
    var showApiKeys by remember { mutableStateOf(false) }
    var editingMessageIndex by remember { mutableStateOf<Int?>(null) }
    var expandAllProviders by remember { mutableStateOf(false) }

    var selectedImagePath by remember { mutableStateOf<String?>(null) }
    var selectedImageMime by remember { mutableStateOf<String?>(null) }
    var selectedDocumentName by remember { mutableStateOf<String?>(null) }
    var selectedDocumentText by remember { mutableStateOf<String?>(null) }
    var showAttachmentMenu by remember { mutableStateOf(false) }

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
                val mime = context.contentResolver.getType(uri)
                    ?: "image/jpeg"

                val bytes = context.contentResolver
                    .openInputStream(uri)
                    ?.use { it.readBytes() }
                    ?: throw Exception("Photo पढ़ी नहीं जा सकी।")

                selectedImagePath = saveGuruImage(
                    context,
                    bytes,
                    mime
                )
                selectedImageMime = mime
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
        showMenu = false
        showProviderMenu = false
        showAttachmentMenu = false
        statusMessage = ""
        screen = if (userName.isBlank()) "name" else "dashboard"
    }

    BackHandler(enabled = screen != "dashboard" && screen != "name") {
        navigateToDashboard()
    }

    LaunchedEffect(
        currentChatId,
        currentChat?.messages?.size,
        loading,
        readingDocument,
        selectedImagePath,
        selectedDocumentName,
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
            .putString(GURU_SELECTED_KEY, selectedProviderId)
            .apply()
    }

    fun openProviderWebsite(provider: GuruProvider) {
        if (provider.website.isBlank()) return

        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(provider.website))
            )
        } catch (_: Exception) {
            statusMessage = "वेबसाइट नहीं खुल पाई। Chrome में खोलें।"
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

    fun createNewChat(keepDocument: Boolean = false) {
        currentChatId = ""
        messageInput = ""
        selectedImagePath = null
        selectedImageMime = null
        if (!keepDocument) {
            selectedDocumentName = null
            selectedDocumentText = null
        }
        editingMessageIndex = null
        statusMessage = ""
        showMenu = false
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
        showMenu = false
        statusMessage = ""
        screen = "chat"
    }

    fun deleteChat(chatId: String) {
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
                userName = userName.ifBlank { "User" },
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
            return cleanQuestion.take(32)
        }
        if (!documentName.isNullOrBlank()) {
            return documentName.take(32)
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
        val nameForRequest = userName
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
                userName = nameForRequest,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GuruBlack)
    ) {
        if (screen != "dashboard") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                GuruSurface,
                                Color(0xFF1A1630)
                            )
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (screen != "name") {
                    IconButton(
                        onClick = { navigateToDashboard() }
                    ) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = GuruText
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (screen) {
                            "settings" -> "AI Settings"
                            "name" -> "स्वागत है"
                            "documents" -> "Read Documents"
                            "web_search" -> "Web Search"
                            "history" -> "Chat History"
                            else -> "AI Guru Ji"
                        },
                        color = GuruText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        if (screen == "chat" && availableProviders.isNotEmpty()) {
                            "${activeProvider.name} • ${userName.ifBlank { "User" }}"
                        } else if (userName.isNotBlank()) {
                            "आपसे बात कर रहे हैं, $userName"
                        } else {
                            "आपका AI साथी"
                        },
                        color = GuruMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (screen == "chat" && userName.isNotBlank()) {
                    IconButton(
                        onClick = {
                            showMenu = !showMenu
                            showChatList = true
                        }
                    ) {
                        Icon(
                            Icons.Default.Menu,
                            contentDescription = "Menu",
                            tint = GuruText
                        )
                    }

                    IconButton(onClick = { createNewChat() }) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(
                                    GuruPurple.copy(alpha = 0.22f),
                                    CircleShape
                                )
                                .border(
                                    1.dp,
                                    GuruPurple.copy(alpha = 0.6f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "New Chat",
                                tint = GuruText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = GuruBorder.copy(alpha = 0.7f), thickness = 1.dp)
        }

        when {
            screen == "dashboard" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "SMART FOCUS AI",
                                    color = GuruPurple,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                                Text(
                                    text = "AI Tutor",
                                    color = GuruText,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Surface(
                                color = GuruCard,
                                shape = RoundedCornerShape(20.dp),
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
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (availableProviders.isNotEmpty()) {
                                            activeProvider.name
                                        } else {
                                            "Setup AI"
                                        },
                                        color = GuruText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            Color(0xFF281B4B),
                                            Color(0xFF191D36),
                                            Color(0xFF121622)
                                        )
                                    )
                                )
                                .border(
                                    width = 1.dp,
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            GuruPurple.copy(alpha = 0.7f),
                                            GuruBlue.copy(alpha = 0.35f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(22.dp)
                                )
                                .padding(18.dp)
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        modifier = Modifier.size(44.dp),
                                        shape = CircleShape,
                                        color = GuruCard,
                                        border = BorderStroke(
                                            1.dp,
                                            GuruPurple.copy(alpha = 0.6f)
                                        )
                                    ) {
                                        Image(
                                            painter = painterResource(
                                                id = R.drawable.guru_ji
                                            ),
                                            contentDescription = "AI Guru Ji",
                                            modifier = Modifier.padding(4.dp)
                                        )
                                    }

                                    Spacer(Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Welcome back, ${userName.ifBlank { "Friend" }}",
                                            color = GuruMuted,
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = "What would you like to do today?",
                                            color = GuruText,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { createNewChat() },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GuruPurple
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "New Chat",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                    }

                                    if (availableProviders.isEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                expandAllProviders = true
                                                statusMessage = ""
                                                screen = "settings"
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                GuruPurple.copy(alpha = 0.7f)
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                "Connect API",
                                                color = GuruText,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "AI Tools",
                                color = GuruText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DashboardFeatureCard(
                                    title = "Chat with AI",
                                    subtitle = "Ask doubts & solve problems",
                                    icon = Icons.Default.Send,
                                    gradientColors = listOf(
                                        Color(0xFF4C1D95),
                                        Color(0xFF2E1065)
                                    ),
                                    borderColor = GuruPurple.copy(alpha = 0.65f),
                                    iconBg = GuruPurple,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        statusMessage = ""
                                        screen = "chat"
                                    }
                                )

                                DashboardFeatureCard(
                                    title = "Web Search",
                                    subtitle = "Explore topics & links",
                                    icon = Icons.Default.Search,
                                    gradientColors = listOf(
                                        Color(0xFF1E3A8A),
                                        Color(0xFF172554)
                                    ),
                                    borderColor = GuruBlue.copy(alpha = 0.65f),
                                    iconBg = GuruBlue,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        statusMessage = ""
                                        screen = "web_search"
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DashboardFeatureCard(
                                    title = "Read Documents",
                                    subtitle = "PDF, DOCX & TXT study",
                                    icon = Icons.Default.Description,
                                    gradientColors = listOf(
                                        Color(0xFF701A75),
                                        Color(0xFF3B0764)
                                    ),
                                    borderColor = GuruPink.copy(alpha = 0.65f),
                                    iconBg = GuruPink,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        statusMessage = ""
                                        screen = "documents"
                                    }
                                )

                                DashboardFeatureCard(
                                    title = "Settings",
                                    subtitle = "API keys & AI models",
                                    icon = Icons.Default.Settings,
                                    gradientColors = listOf(
                                        Color(0xFF064E3B),
                                        Color(0xFF1E1B4B)
                                    ),
                                    borderColor = GuruEmerald.copy(alpha = 0.65f),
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
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )

                            TextButton(
                                onClick = {
                                    statusMessage = ""
                                    screen = "history"
                                }
                            ) {
                                Text(
                                    text = "View All",
                                    color = GuruPurple,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (chats.isEmpty()) {
                        item {
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, GuruBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "No recent conversations yet",
                                        color = GuruText,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Tap 'Chat with AI' or 'New Chat' to start learning.",
                                        color = GuruMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    } else {
                        items(chats.take(4), key = { it.id }) { chat ->
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, GuruBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openExistingChat(chat.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = 14.dp,
                                        vertical = 12.dp
                                    ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .background(
                                                GuruPurple.copy(alpha = 0.16f),
                                                RoundedCornerShape(11.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Send,
                                            contentDescription = null,
                                            tint = GuruPurple,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Spacer(Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = chat.title.ifBlank { "Untitled" },
                                            color = GuruText,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${chat.messages.size} संदेश • ${formatGuruRelativeTime(chat.updatedAt)}",
                                            color = GuruMuted,
                                            fontSize = 11.sp
                                        )
                                    }

                                    Icon(
                                        Icons.Default.ArrowForward,
                                        contentDescription = "Open Chat",
                                        tint = GuruMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            screen == "documents" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            Color(0xFF4A154B),
                                            Color(0xFF21173B),
                                            GuruSurface
                                        )
                                    )
                                )
                                .border(
                                    1.dp,
                                    GuruPink.copy(alpha = 0.6f),
                                    RoundedCornerShape(22.dp)
                                )
                                .padding(18.dp)
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .background(
                                                GuruPink.copy(alpha = 0.22f),
                                                RoundedCornerShape(13.dp)
                                            )
                                            .border(
                                                1.dp,
                                                GuruPink.copy(alpha = 0.5f),
                                                RoundedCornerShape(13.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            tint = GuruPink,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Choose Document",
                                            color = GuruText,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.height(2.dp))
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
                                    shape = RoundedCornerShape(14.dp),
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
                                shape = RoundedCornerShape(16.dp),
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
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = "Document पढ़ा जा रहा है, कृपया प्रतीक्षा करें...",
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
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, GuruError.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = statusMessage,
                                    color = GuruError,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    if (!selectedDocumentName.isNullOrBlank() && !selectedDocumentText.isNullOrBlank()) {
                        item {
                            Surface(
                                color = GuruSurface,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, GuruPurple.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .background(
                                                    GuruSuccess.copy(alpha = 0.15f),
                                                    RoundedCornerShape(12.dp)
                                                )
                                                .border(
                                                    1.dp,
                                                    GuruSuccess.copy(alpha = 0.45f),
                                                    RoundedCornerShape(12.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Description,
                                                contentDescription = null,
                                                tint = GuruSuccess,
                                                modifier = Modifier.size(22.dp)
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
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = selectedDocumentName ?: "Document",
                                                color = GuruText,
                                                fontSize = 15.sp,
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
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GuruPurple
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            Icons.Default.Send,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp)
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

            screen == "web_search" -> {
                var webQuery by remember { mutableStateOf("") }
                var searchedOnce by remember { mutableStateOf(false) }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Surface(
                            color = GuruSurface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, GuruBlue.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Smart Web Search",
                                    color = GuruText,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                OutlinedTextField(
                                    value = webQuery,
                                    onValueChange = { webQuery = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    placeholder = { Text("Search any topic...") },
                                    colors = guruTextFieldColors()
                                )

                                Button(
                                    onClick = {
                                        if (webQuery.isNotBlank()) {
                                            searchedOnce = true
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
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
                                    Text("Search", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    item {
                        Surface(
                            color = GuruCard,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, GuruBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (searchedOnce) {
                                        "Live Web Search API Not Connected Yet"
                                    } else {
                                        "Web Search Preview"
                                    },
                                    color = GuruText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Live internet search provider अभी connect नहीं किया गया है। इसे अगले चरण में जोड़ा जाएगा।",
                                    color = GuruMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            screen == "history" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Button(
                            onClick = { createNewChat() },
                            shape = RoundedCornerShape(14.dp),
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
                                shape = RoundedCornerShape(16.dp),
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
                                            text = "${chat.messages.size} संदेश • ${formatGuruRelativeTime(chat.updatedAt)}",
                                            color = GuruMuted,
                                            fontSize = 11.sp
                                        )
                                    }

                                    IconButton(
                                        onClick = { deleteChat(chat.id) }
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

            screen == "settings" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            Color(0xFF281B4B),
                                            Color(0xFF171B2C),
                                            GuruSurface
                                        )
                                    )
                                )
                                .border(
                                    1.dp,
                                    GuruPurple.copy(alpha = 0.55f),
                                    RoundedCornerShape(20.dp)
                                )
                                .padding(16.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Connect Your AI",
                                    color = GuruText,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Google, OpenAI, Groq और OpenRouter में से कोई भी जोड़ें। अपना Custom API भी जोड़ सकते हैं।",
                                    color = GuruMuted,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }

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
                            shape = RoundedCornerShape(18.dp),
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
                                                fontSize = 16.sp,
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
                                            if (expanded) "बंद करें" else "सेटअप",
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
                                                "इस AI को इस्तेमाल करें"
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
                                        placeholder = { Text("अपनी API Key डालें") },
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
                                        placeholder = { Text("Model ID डालें") },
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

                                        Text(
                                            "यह Custom विकल्प OpenAI-compatible Chat Completions API के लिए है।",
                                            color = GuruMuted,
                                            fontSize = 10.sp
                                        )
                                    } else {
                                        Text(
                                            "Default Model: ${provider.defaultModel}",
                                            color = GuruMuted,
                                            fontSize = 10.sp
                                        )

                                        Text(
                                            "API Key बनाने के लिए यहाँ टैप करें →",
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
                                                    "Test Connection"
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
                                            Text("इस API को हटाएँ", fontSize = 12.sp)
                                        }
                                    }
                                }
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
                                    screen = if (userName.isBlank()) "name" else "dashboard"
                                    statusMessage = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GuruPurple
                            )
                        ) {
                            Text(
                                "Continue to AI Tutor",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        Text(
                            "API Key आपके फोन की ऐप सेटिंग्स में सेव होती है। इसे किसी के साथ साझा न करें। API इस्तेमाल करने पर संबंधित Provider के नियम और शुल्क लागू हो सकते हैं।",
                            color = GuruMuted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            screen == "name" -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        "नमस्ते! 🙏",
                        color = GuruText,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        "सबसे पहले अपना नाम बताइए।",
                        color = GuruMuted,
                        fontSize = 15.sp
                    )

                    Spacer(Modifier.height(22.dp))

                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("आपका नाम") },
                        colors = guruTextFieldColors()
                    )

                    Spacer(Modifier.height(14.dp))

                    Button(
                        onClick = {
                            val name = nameInput.trim()
                            if (name.isNotEmpty()) {
                                userName = name
                                prefs.edit()
                                    .putString(GURU_NAME_KEY, name)
                                    .apply()
                                currentChatId = ""
                                screen = "dashboard"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent
                        )
                    ) {
                        Text("आगे बढ़ें")
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF0C0A18),
                                    GuruBlack
                                )
                            )
                        )
                ) {

                    if (showMenu) {
                        Surface(
                            color = GuruSurface,
                            border = BorderStroke(1.dp, GuruPurple.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MenuAction(
                                        text = "History",
                                        selected = showChatList,
                                        accent = GuruPurple,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        showChatList = !showChatList
                                    }

                                    MenuAction(
                                        text = "API जोड़ें",
                                        selected = false,
                                        accent = GuruPurple,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        showMenu = false
                                        expandAllProviders = true
                                        statusMessage = ""
                                        screen = "settings"
                                    }

                                    MenuAction(
                                        text = "Settings",
                                        selected = false,
                                        accent = GuruPurple,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        showMenu = false
                                        expandAllProviders = false
                                        statusMessage = ""
                                        screen = "settings"
                                    }
                                }

                                if (showChatList) {
                                    Text(
                                        "आपकी पुरानी Chats",
                                        color = GuruMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    if (chats.isEmpty()) {
                                        Text(
                                            "अभी कोई पुरानी chat नहीं है।",
                                            color = GuruMuted,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 210.dp),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            items(chats, key = { it.id }) { chat ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(
                                                            if (currentChatId == chat.id) {
                                                                GuruCard
                                                            } else {
                                                                GuruBlack
                                                            },
                                                            RoundedCornerShape(12.dp)
                                                        )
                                                        .border(
                                                            1.dp,
                                                            if (currentChatId == chat.id) {
                                                                GuruPurple.copy(alpha = 0.6f)
                                                            } else {
                                                                GuruBorder.copy(alpha = 0.6f)
                                                            },
                                                            RoundedCornerShape(12.dp)
                                                        )
                                                        .clickable {
                                                            openExistingChat(chat.id)
                                                        }
                                                        .padding(
                                                            start = 11.dp,
                                                            top = 7.dp,
                                                            bottom = 7.dp,
                                                            end = 4.dp
                                                        ),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            chat.title.ifBlank { "Untitled" },
                                                            color = GuruText,
                                                            fontSize = 13.sp,
                                                            maxLines = 1,
                                                            fontWeight = FontWeight.Medium
                                                        )

                                                        Text(
                                                            "${chat.messages.size} संदेश",
                                                            color = GuruMuted,
                                                            fontSize = 10.sp
                                                        )
                                                    }

                                                    IconButton(
                                                        onClick = { deleteChat(chat.id) },
                                                        modifier = Modifier.size(34.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Delete,
                                                            contentDescription = "Delete Chat",
                                                            tint = Color(0xFFFF7777),
                                                            modifier = Modifier.size(17.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (availableProviders.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Surface(
                                color = GuruCard,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, GuruPurple.copy(alpha = 0.55f)),
                                modifier = Modifier.clickable {
                                    showProviderMenu = true
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = 14.dp,
                                        vertical = 8.dp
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
                                        "AI: ${activeProvider.name}",
                                        color = GuruText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "  ▼",
                                        color = GuruPurple,
                                        fontSize = 10.sp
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
                    }

                    LazyColumn(
                        state = chatListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(vertical = 14.dp)
                    ) {
                        if (currentChat == null || currentChat.messages.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 36.dp, start = 8.dp, end = 8.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    Color(0xFF281B4B),
                                                    GuruSurface
                                                )
                                            )
                                        )
                                        .border(
                                            1.dp,
                                            GuruPurple.copy(alpha = 0.55f),
                                            RoundedCornerShape(22.dp)
                                        )
                                        .padding(22.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.size(54.dp),
                                            shape = CircleShape,
                                            color = GuruCard,
                                            border = BorderStroke(1.dp, GuruPurple.copy(alpha = 0.65f))
                                        ) {
                                            Image(
                                                painter = painterResource(
                                                    id = R.drawable.guru_ji
                                                ),
                                                contentDescription = "AI Guru Ji",
                                                modifier = Modifier.padding(5.dp)
                                            )
                                        }

                                        Text(
                                            "नमस्ते $userName!",
                                            color = GuruText,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold
                                        )

                                        Text(
                                            "मैं AI Guru Ji हूँ। आज मैं आपकी क्या मदद कर सकता हूँ?",
                                            color = GuruMuted,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        } else {
                            itemsIndexed(
                                currentChat.messages,
                                key = { index, _ -> "${currentChat.id}_$index" }
                            ) { index, message ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (message.isUser) {
                                        Arrangement.End
                                    } else {
                                        Arrangement.Start
                                    },
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (!message.isUser) {
                                        Surface(
                                            modifier = Modifier.size(34.dp),
                                            shape = CircleShape,
                                            color = GuruCard,
                                            border = BorderStroke(1.dp, GuruPurple.copy(alpha = 0.55f))
                                        ) {
                                            Image(
                                                painter = painterResource(
                                                    id = R.drawable.guru_ji
                                                ),
                                                contentDescription = "AI Guru Ji",
                                                modifier = Modifier.padding(3.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                    }

                                    Column(
                                        horizontalAlignment = if (message.isUser) {
                                            Alignment.End
                                        } else {
                                            Alignment.Start
                                        }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .widthIn(max = 295.dp)
                                                .clip(
                                                    RoundedCornerShape(
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = if (message.isUser) 18.dp else 6.dp,
                                                        bottomEnd = if (message.isUser) 6.dp else 18.dp
                                                    )
                                                )
                                                .background(
                                                    if (message.isUser) {
                                                        Brush.linearGradient(
                                                            colors = listOf(
                                                                GuruPurple.copy(alpha = 0.42f),
                                                                GuruViolet.copy(alpha = 0.28f)
                                                            )
                                                        )
                                                    } else {
                                                        Brush.verticalGradient(
                                                            colors = listOf(
                                                                GuruCard,
                                                                GuruSurface
                                                            )
                                                        )
                                                    }
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (message.isUser) {
                                                        GuruPurple.copy(alpha = 0.7f)
                                                    } else {
                                                        GuruBorder
                                                    },
                                                    shape = RoundedCornerShape(
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = if (message.isUser) 18.dp else 6.dp,
                                                        bottomEnd = if (message.isUser) 6.dp else 18.dp
                                                    )
                                                )
                                                .padding(11.dp)
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(7.dp)
                                            ) {
                                                val path = message.imagePath
                                                if (!path.isNullOrBlank()) {
                                                    val bitmap = remember(path) {
                                                        BitmapFactory.decodeFile(path)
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
                                                                RoundedCornerShape(12.dp)
                                                            )
                                                            .border(
                                                                1.dp,
                                                                GuruPink.copy(alpha = 0.45f),
                                                                RoundedCornerShape(12.dp)
                                                            )
                                                            .padding(8.dp),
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
                                                        fontSize = 14.sp,
                                                        lineHeight = 20.sp
                                                    )
                                                }
                                            }
                                        }

                                        if (message.isUser) {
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
                                                modifier = Modifier.height(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Edit,
                                                    contentDescription = null,
                                                    tint = GuruPurple,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    "Edit",
                                                    color = GuruPurple,
                                                    fontSize = 11.sp
                                                )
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
                                    Text(
                                        "AI Guru Ji जवाब तैयार कर रहे हैं...",
                                        color = GuruMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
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
                                .background(GuruCard)
                                .border(1.dp, GuruPurple.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "मैसेज Edit कर रहे हैं",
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
                                Text("Cancel", color = GuruMuted)
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GuruSurface)
                            .border(1.dp, GuruBorder.copy(alpha = 0.7f))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        if (!selectedImagePath.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .background(GuruCard, RoundedCornerShape(14.dp))
                                    .border(1.dp, GuruPurple.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val preview = remember(selectedImagePath) {
                                    BitmapFactory.decodeFile(selectedImagePath)
                                }

                                if (preview != null) {
                                    Image(
                                        bitmap = preview.asImageBitmap(),
                                        contentDescription = "Selected photo",
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(GuruBlack)
                                    )
                                }

                                Spacer(Modifier.width(10.dp))

                                Text(
                                    "Photo तैयार है",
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
                                    Text("हटाएँ", color = GuruError)
                                }
                            }
                        }

                        if (!selectedDocumentName.isNullOrBlank() && !selectedDocumentText.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .background(GuruCard, RoundedCornerShape(14.dp))
                                    .border(1.dp, GuruPink.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Description,
                                    contentDescription = null,
                                    tint = GuruPink,
                                    modifier = Modifier.size(22.dp)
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
                                    Text("हटाएँ", color = GuruError)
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
                                .background(
                                    GuruCard,
                                    RoundedCornerShape(28.dp)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (canSend) {
                                        GuruPurple.copy(alpha = 0.7f)
                                    } else {
                                        GuruBorder
                                    },
                                    shape = RoundedCornerShape(28.dp)
                                )
                                .padding(horizontal = 5.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Box {
                                IconButton(
                                    onClick = {
                                        showAttachmentMenu = true
                                    },
                                    enabled = !loading && !readingDocument,
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(
                                                GuruPurple.copy(alpha = 0.2f),
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = "Add attachment",
                                            tint = GuruPurple,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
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
                                            cameraLauncher.launch(null)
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
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 1.dp),
                                placeholder = {
                                    Text("अपना सवाल लिखें...")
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

                            Spacer(Modifier.width(3.dp))

                            IconButton(
                                onClick = {
                                    sendMessage(editingMessageIndex)
                                },
                                enabled = canSend,
                                modifier = Modifier
                                    .size(43.dp)
                                    .background(
                                        if (canSend) {
                                            Brush.linearGradient(
                                                colors = listOf(GuruPurple, GuruViolet)
                                            )
                                        } else {
                                            Brush.linearGradient(
                                                colors = listOf(Color(0xFF3A4152), Color(0xFF3A4152))
                                            )
                                        },
                                        CircleShape
                                    )
                            ) {
                                Icon(
                                    Icons.Default.Send,
                                    contentDescription = "Send",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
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
            .height(136.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(colors = gradientColors))
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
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
                        .size(38.dp)
                        .background(
                            iconBg.copy(alpha = 0.25f),
                            RoundedCornerShape(11.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Icon(
                    imageVector = Icons.Default.ArrowForward,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = GuruText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = GuruText.copy(alpha = 0.75f),
                    fontSize = 11.sp,
                    maxLines = 2,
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
private fun MenuAction(
    text: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        color = if (selected) accent.copy(alpha = 0.18f) else GuruCard,
        shape = RoundedCornerShape(10.dp)
    ) {
        Box(
            modifier = Modifier.padding(
                horizontal = 5.dp,
                vertical = 11.dp
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = if (selected) accent else GuruText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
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

        result.sortedByDescending { it.updatedAt }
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
            "तुम AI Guru Ji हो। उपयोगकर्ता का नाम $userName है। " +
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

                    val encoded = Base64.encodeToString(
                        imageFile.readBytes(),
                        Base64.NO_WRAP
                    )

                    parts.put(
                        JSONObject()
                            .put(
                                "inlineData",
                                JSONObject()
                                    .put(
                                        "mimeType",
                                        message.imageMimeType ?: "image/jpeg"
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

                    val mime = message.imageMimeType ?: "image/jpeg"
                    val encoded = Base64.encodeToString(
                        imageFile.readBytes(),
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
