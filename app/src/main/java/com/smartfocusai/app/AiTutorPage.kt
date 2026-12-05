package com.smartfocusai.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

private const val GURU_PREFS = "smart_focus_ai_tutor"
private const val GURU_LEGACY_GEMINI_KEY = "gemini_api_key"
private const val GURU_TAVILY_KEY = "tavily_search_api_key"
private const val GURU_PROVIDERS_KEY = "multi_ai_providers"
private const val GURU_SELECTED_KEY = "selected_ai_provider"

class AiTutorViewModel(application: Application) : AndroidViewModel(application) {

    private val appCtx: Context get() = getApplication<Application>().applicationContext
    private val metaPrefs = appCtx.getSharedPreferences(GURU_PREFS, Context.MODE_PRIVATE)

    // Saved provider credentials (used for actual API calls & "Connected" status)
    val savedKeys = mutableStateMapOf<String, String>()
    val savedModels = mutableStateMapOf<String, String>()
    var savedCustomName by mutableStateOf("Custom AI")
        private set
    var savedCustomUrl by mutableStateOf("")
        private set
    var savedTavilyKey by mutableStateOf("")
        private set

    // Editable draft values in Settings UI
    val draftKeys = mutableStateMapOf<String, String>()
    val draftModels = mutableStateMapOf<String, String>()
    var draftCustomName by mutableStateOf("Custom AI")
    var draftCustomUrl by mutableStateOf("")
    var draftTavilyKey by mutableStateOf("")

    var selectedProviderId by mutableStateOf(
        metaPrefs.getString(GURU_SELECTED_KEY, "gemini") ?: "gemini"
    )

    var chats by mutableStateOf<List<GuruChat>>(emptyList())
        private set
    var currentChatId by mutableStateOf("")
    var screen by mutableStateOf("dashboard")

    var messageInput by mutableStateOf("")
    var loading by mutableStateOf(false)
        private set
    var readingDocument by mutableStateOf(false)
        private set
    var processingImage by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf("")

    var editingMessageIndex by mutableStateOf<Int?>(null)
    var selectedImagePath by mutableStateOf<String?>(null)
    var selectedImageMime by mutableStateOf<String?>(null)
    var selectedDocumentName by mutableStateOf<String?>(null)
    var selectedDocumentText by mutableStateOf<String?>(null)

    var webQuery by mutableStateOf("")
    var webSearching by mutableStateOf(false)
        private set
    var webError by mutableStateOf("")
    var webProviderLabel by mutableStateOf("")
    var webResults by mutableStateOf<List<GuruWebSource>>(emptyList())

    val providerTestResults = mutableStateMapOf<String, String>()
    val providerTesting = mutableStateMapOf<String, Boolean>()
    var tavilyStatusMessage by mutableStateOf("")

    init {
        loadSavedProviderConfigs()
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = AiTutorStorage.loadChats(appCtx)
            withContext(Dispatchers.Main) {
                chats = loaded
            }
        }
    }

    private fun loadSavedProviderConfigs() {
        GURU_PROVIDERS.forEach {
            savedKeys[it.id] = ""
            savedModels[it.id] = it.defaultModel
            draftKeys[it.id] = ""
            draftModels[it.id] = it.defaultModel
        }
        savedKeys["custom"] = ""
        savedModels["custom"] = ""
        draftKeys["custom"] = ""
        draftModels["custom"] = ""

        val providerJson = SecurePrefs.getString(appCtx, GURU_PROVIDERS_KEY)
        if (providerJson.isNotBlank()) {
            try {
                val root = JSONObject(providerJson)
                GURU_PROVIDERS.forEach { provider ->
                    val obj = root.optJSONObject(provider.id)
                    val key = normalizeSecretKey(obj?.optString("key", "").orEmpty())
                    val model = obj?.optString("model", "").orEmpty().trim().ifBlank { provider.defaultModel }
                    savedKeys[provider.id] = key
                    savedModels[provider.id] = model
                    draftKeys[provider.id] = key
                    draftModels[provider.id] = model
                }
                val customObj = root.optJSONObject("custom")
                if (customObj != null) {
                    val key = normalizeSecretKey(customObj.optString("key", ""))
                    val model = customObj.optString("model", "").trim()
                    val name = customObj.optString("name", "Custom AI").ifBlank { "Custom AI" }
                    val url = customObj.optString("url", "").trim()
                    savedKeys["custom"] = key
                    savedModels["custom"] = model
                    savedCustomName = name
                    savedCustomUrl = url
                    draftKeys["custom"] = key
                    draftModels["custom"] = model
                    draftCustomName = name
                    draftCustomUrl = url
                }
            } catch (_: Exception) {
            }
        }

        // Migrate legacy single Gemini key if present
        val legacyGemini = normalizeSecretKey(
            SecurePrefs.getString(appCtx, GURU_LEGACY_GEMINI_KEY)
        )
        if (savedKeys["gemini"].isNullOrBlank() && legacyGemini.isNotBlank()) {
            savedKeys["gemini"] = legacyGemini
            draftKeys["gemini"] = legacyGemini
            persistEncryptedConfigs()
        }
        SecurePrefs.scrubLegacyKeys(appCtx, GURU_LEGACY_GEMINI_KEY, GURU_PROVIDERS_KEY, GURU_TAVILY_KEY)

        val tavily = normalizeSecretKey(SecurePrefs.getString(appCtx, GURU_TAVILY_KEY))
        savedTavilyKey = tavily
        draftTavilyKey = tavily
    }

    private fun persistEncryptedConfigs() {
        val json = JSONObject()
        GURU_PROVIDERS.forEach { provider ->
            json.put(
                provider.id,
                JSONObject()
                    .put("key", savedKeys[provider.id].orEmpty())
                    .put("model", savedModels[provider.id].orEmpty().ifBlank { provider.defaultModel })
            )
        }
        json.put(
            "custom",
            JSONObject()
                .put("name", savedCustomName.ifBlank { "Custom AI" })
                .put("key", savedKeys["custom"].orEmpty())
                .put("model", savedModels["custom"].orEmpty())
                .put("url", savedCustomUrl)
        )

        SecurePrefs.putString(appCtx, GURU_PROVIDERS_KEY, json.toString())
        SecurePrefs.putString(appCtx, GURU_TAVILY_KEY, savedTavilyKey)
        metaPrefs.edit().putString(GURU_SELECTED_KEY, selectedProviderId).apply()
    }

    fun allProviders(): List<GuruProvider> =
        GURU_PROVIDERS + GuruProvider(
            id = "custom",
            name = savedCustomName.ifBlank { "Custom AI" },
            defaultModel = "",
            website = "",
            defaultUrl = savedCustomUrl
        )

    fun isProviderSavedConnected(providerId: String): Boolean {
        val hasKey = !savedKeys[providerId].isNullOrBlank()
        if (!hasKey) return false
        return if (providerId == "custom") {
            savedCustomUrl.isNotBlank() && !savedModels["custom"].isNullOrBlank()
        } else {
            true
        }
    }

    fun availableProviders(): List<GuruProvider> =
        allProviders().filter { isProviderSavedConnected(it.id) }

    fun setActiveProvider(providerId: String) {
        if (!isProviderSavedConnected(providerId)) return
        selectedProviderId = providerId
        metaPrefs.edit().putString(GURU_SELECTED_KEY, providerId).apply()
        statusMessage = ""
    }

    fun saveProvider(provider: GuruProvider): Boolean {
        val key = normalizeSecretKey(draftKeys[provider.id].orEmpty())
        if (key.isBlank()) {
            providerTestResults[provider.id] = "Please enter an API key first."
            return false
        }
        val model = draftModels[provider.id].orEmpty().trim().ifBlank { provider.defaultModel }
        if (provider.id == "custom") {
            val urlValidation = validateCustomApiEndpoint(draftCustomUrl)
            if (urlValidation.isFailure) {
                providerTestResults["custom"] =
                    urlValidation.exceptionOrNull()?.message ?: "Invalid custom API URL."
                return false
            }
            if (model.isBlank()) {
                providerTestResults["custom"] = "Custom Model ID is required."
                return false
            }
            savedCustomName = draftCustomName.trim().ifBlank { "Custom AI" }
            savedCustomUrl = urlValidation.getOrThrow()
            draftCustomName = savedCustomName
            draftCustomUrl = savedCustomUrl
        }

        savedKeys[provider.id] = key
        savedModels[provider.id] = model
        draftKeys[provider.id] = key
        draftModels[provider.id] = model

        if (!isProviderSavedConnected(selectedProviderId)) {
            selectedProviderId = provider.id
        }
        persistEncryptedConfigs()
        providerTestResults[provider.id] = "Saved securely on device."
        return true
    }

    fun saveTavilyKey(showFeedback: Boolean = false) {
        val cleaned = normalizeSecretKey(draftTavilyKey)
        if (showFeedback && cleaned.isBlank()) {
            tavilyStatusMessage = "Please enter or paste a Tavily API key first."
            return
        }
        savedTavilyKey = cleaned
        draftTavilyKey = cleaned
        persistEncryptedConfigs()
        if (showFeedback) {
            tavilyStatusMessage = "Saved securely on device."
        }
    }

    fun removeTavilyKey() {
        savedTavilyKey = ""
        draftTavilyKey = ""
        persistEncryptedConfigs()
        tavilyStatusMessage = "Removed Tavily API key."
    }

    fun finishSettings(): Boolean {
        saveTavilyKey()
        // Validate and persist any provider where the user entered a draft key
        allProviders().forEach { provider ->
            val draft = normalizeSecretKey(draftKeys[provider.id].orEmpty())
            val existing = savedKeys[provider.id].orEmpty()
            val draftChanged = draft != existing ||
                draftModels[provider.id].orEmpty().trim() != savedModels[provider.id].orEmpty() ||
                (provider.id == "custom" && (draftCustomUrl.trim() != savedCustomUrl || draftCustomName.trim() != savedCustomName))
            if (draft.isNotBlank() && draftChanged) {
                if (!saveProvider(provider)) {
                    statusMessage = providerTestResults[provider.id].orEmpty()
                    return false
                }
            }
        }

        val firstAvailable = availableProviders().firstOrNull()
        if (firstAvailable != null && !isProviderSavedConnected(selectedProviderId)) {
            selectedProviderId = firstAvailable.id
            persistEncryptedConfigs()
        }
        statusMessage = ""
        screen = "dashboard"
        return true
    }

    fun deleteProvider(provider: GuruProvider) {
        savedKeys[provider.id] = ""
        draftKeys[provider.id] = ""
        if (provider.id == "custom") {
            savedCustomUrl = ""
            draftCustomUrl = ""
            savedModels["custom"] = ""
            draftModels["custom"] = ""
        }
        providerTestResults[provider.id] = "Removed API key."
        if (selectedProviderId == provider.id) {
            selectedProviderId = availableProviders().firstOrNull()?.id ?: "gemini"
        }
        persistEncryptedConfigs()
    }

    fun testProvider(provider: GuruProvider) {
        val key = normalizeSecretKey(draftKeys[provider.id].orEmpty())
        if (key.isBlank()) {
            providerTestResults[provider.id] = "Please enter an API key first."
            return
        }
        val model = draftModels[provider.id].orEmpty().trim().ifBlank { provider.defaultModel }
        val customUrl = if (provider.id == "custom") {
            val check = validateCustomApiEndpoint(draftCustomUrl)
            if (check.isFailure) {
                providerTestResults["custom"] = check.exceptionOrNull()?.message ?: "Invalid URL."
                return
            }
            if (model.isBlank()) {
                providerTestResults["custom"] = "Custom Model ID is required."
                return
            }
            check.getOrThrow()
        } else {
            ""
        }

        providerTesting[provider.id] = true
        providerTestResults[provider.id] = "Testing connection..."

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                requestAiProvider(
                    providerId = provider.id,
                    apiKey = key,
                    model = model,
                    messages = listOf(GuruChatMessage("Reply with OK to confirm connection.", true)),
                    customApiUrl = customUrl
                )
            }
            providerTesting[provider.id] = false
            providerTestResults[provider.id] = if (result.isSuccess) {
                "Connection successful"
            } else {
                "Connection failed: ${result.exceptionOrNull()?.message ?: "Unknown error"}"
            }
        }
    }

    private fun updateAndPersistChats(updated: List<GuruChat>) {
        chats = updated
        viewModelScope.launch(Dispatchers.IO) {
            AiTutorStorage.saveChats(appCtx, updated)
        }
    }

    fun clearPendingImage(deleteIfUnused: Boolean = true) {
        val oldPath = selectedImagePath
        selectedImagePath = null
        selectedImageMime = null
        if (deleteIfUnused && !oldPath.isNullOrBlank()) {
            val currentChats = chats
            viewModelScope.launch(Dispatchers.IO) {
                AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, oldPath, currentChats)
            }
        }
    }

    fun attachCameraBitmap(bitmap: Bitmap) {
        if (processingImage) return
        processingImage = true
        statusMessage = ""
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { AiTutorStorage.saveCompressedBitmap(appCtx, bitmap) }
            }
            processingImage = false
            if (result.isSuccess) {
                clearPendingImage(deleteIfUnused = true)
                selectedImagePath = result.getOrThrow()
                selectedImageMime = "image/jpeg"
                selectedDocumentName = null
                selectedDocumentText = null
            } else {
                statusMessage = "Could not save photo: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun attachGalleryUri(uri: Uri) {
        if (processingImage) return
        processingImage = true
        statusMessage = ""
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { AiTutorStorage.saveCompressedImageFromUri(appCtx, uri) }
            }
            processingImage = false
            if (result.isSuccess) {
                val (path, mime) = result.getOrThrow()
                clearPendingImage(deleteIfUnused = true)
                selectedImagePath = path
                selectedImageMime = mime
                selectedDocumentName = null
                selectedDocumentText = null
            } else {
                statusMessage = "Could not load photo: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun attachDocumentUri(uri: Uri, mimeType: String) {
        if (readingDocument || loading) return
        readingDocument = true
        statusMessage = ""
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                var savedFile: File? = null
                try {
                    val docName = getGuruDocumentName(appCtx, uri)
                    val file = saveGuruDocument(appCtx, uri)
                    savedFile = file
                    val text = extractGuruDocumentText(appCtx, file, mimeType)
                    Result.success(docName to text)
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    runCatching { savedFile?.delete() }
                }
            }
            readingDocument = false
            if (result.isSuccess) {
                val (docName, extracted) = result.getOrThrow()
                clearPendingImage(deleteIfUnused = true)
                selectedDocumentName = docName
                selectedDocumentText = extracted
            } else {
                statusMessage = result.exceptionOrNull()?.message ?: "Could not read document."
            }
        }
    }

    fun createNewChat(keepDocument: Boolean = false, initialInput: String = "") {
        currentChatId = ""
        messageInput = initialInput
        clearPendingImage(deleteIfUnused = true)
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
        clearPendingImage(deleteIfUnused = true)
        selectedDocumentName = null
        selectedDocumentText = null
        statusMessage = ""
        screen = "chat"
    }

    fun startEditingMessage(index: Int, message: GuruChatMessage) {
        if (loading || readingDocument || processingImage) return
        clearPendingImage(deleteIfUnused = true)
        editingMessageIndex = index
        messageInput = message.text
        // Preserve existing photo and document attachments when editing a message!
        selectedImagePath = message.imagePath
        selectedImageMime = message.imageMimeType
        selectedDocumentName = message.documentName
        selectedDocumentText = message.documentText
    }

    fun cancelEditing() {
        editingMessageIndex = null
        messageInput = ""
        clearPendingImage(deleteIfUnused = true)
        selectedDocumentName = null
        selectedDocumentText = null
    }

    fun deleteChat(chatId: String) {
        val removed = chats.firstOrNull { it.id == chatId }
        val remaining = chats.filterNot { it.id == chatId }
        updateAndPersistChats(remaining)
        if (currentChatId == chatId) {
            currentChatId = ""
        }
        if (removed != null) {
            viewModelScope.launch(Dispatchers.IO) {
                AiTutorStorage.deleteImagesForChat(appCtx, removed, remaining)
            }
        }
    }

    fun performWebSearch(queryText: String) {
        val trimmed = queryText.trim()
        if (trimmed.isEmpty() || webSearching) return
        webSearching = true
        webError = ""
        webResults = emptyList()
        webProviderLabel = ""

        val keyCopy = savedTavilyKey
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                searchGuruWeb(apiKey = keyCopy, query = trimmed, maxResults = 6)
            }
            webSearching = false
            if (result.isSuccess) {
                val resp = result.getOrThrow()
                webProviderLabel = resp.providerLabel
                webResults = resp.sources
                if (resp.sources.isEmpty()) {
                    webError = if (keyCopy.isBlank()) {
                        "No instant summary found for this topic. Try broader terms, or add an optional free Tavily key in Settings for full web search."
                    } else {
                        "No results found. Try different search keywords."
                    }
                }
            } else {
                webError = result.exceptionOrNull()?.message ?: "Web search failed."
            }
        }
    }

    private fun buildChatTitle(question: String, imagePath: String?, documentName: String?): String {
        val clean = question.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
        return when {
            clean.isNotBlank() -> clean.take(40)
            !documentName.isNullOrBlank() -> documentName.take(40)
            !imagePath.isNullOrBlank() -> "Photo Question"
            else -> "Untitled Chat"
        }
    }

    fun sendMessage() {
        val editIdx = editingMessageIndex
        val question = messageInput.trim()
        val imagePath = selectedImagePath
        val imageMime = selectedImageMime
        val docName = selectedDocumentName
        val docText = selectedDocumentText

        val hasAttachment = !imagePath.isNullOrBlank() || !docText.isNullOrBlank()
        if (question.isEmpty() && !hasAttachment) return
        if (loading || readingDocument || processingImage) return

        val provider = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        if (!isProviderSavedConnected(provider.id)) {
            statusMessage = "Please add and save an API key in Settings first."
            screen = "settings"
            return
        }

        val apiKey = savedKeys[provider.id].orEmpty()
        val model = savedModels[provider.id].orEmpty().ifBlank { provider.defaultModel }
        val customEndpoint = savedCustomUrl

        val existingChat = chats.firstOrNull { it.id == currentChatId }
        val chat = existingChat ?: GuruChat(
            id = UUID.randomUUID().toString(),
            title = buildChatTitle(question, imagePath, docName),
            updatedAt = System.currentTimeMillis(),
            messages = emptyList()
        ).also { currentChatId = it.id }

        val discardedMessages = if (editIdx != null && editIdx < chat.messages.size) {
            chat.messages.drop(editIdx)
        } else {
            emptyList()
        }
        val baseMessages = if (editIdx != null) chat.messages.take(editIdx) else chat.messages

        val updatedMessages = baseMessages + GuruChatMessage(
            text = question,
            isUser = true,
            imagePath = imagePath,
            imageMimeType = imageMime,
            documentName = docName,
            documentText = docText
        )

        val updatedChat = chat.copy(
            title = if (editIdx == 0 || chat.messages.isEmpty()) {
                buildChatTitle(question, imagePath, docName)
            } else {
                chat.title
            },
            updatedAt = System.currentTimeMillis(),
            messages = updatedMessages
        )

        val newChatList = listOf(updatedChat) + chats.filterNot { it.id == updatedChat.id }
        updateAndPersistChats(newChatList)

        // Clean up any images from truncated/replaced messages
        if (discardedMessages.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                discardedMessages.mapNotNull { it.imagePath }.distinct().forEach { path ->
                    AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, path, newChatList)
                }
            }
        }

        val targetChatId = updatedChat.id
        messageInput = ""
        selectedImagePath = null
        selectedImageMime = null
        selectedDocumentName = null
        selectedDocumentText = null
        editingMessageIndex = null
        loading = true
        statusMessage = ""

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                requestAiProvider(
                    providerId = provider.id,
                    apiKey = apiKey,
                    model = model,
                    messages = updatedMessages,
                    customApiUrl = customEndpoint
                )
            }
            val latestChat = chats.firstOrNull { it.id == targetChatId }
            if (result.isSuccess && latestChat != null) {
                val finalChat = latestChat.copy(
                    updatedAt = System.currentTimeMillis(),
                    messages = latestChat.messages + GuruChatMessage(
                        text = result.getOrThrow(),
                        isUser = false
                    )
                )
                updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                statusMessage = ""
            } else if (result.isFailure) {
                statusMessage = "Failed to get response: ${result.exceptionOrNull()?.message ?: "Unknown error"}"
            }
            loading = false
        }
    }

    fun regenerateLastResponse(targetChat: GuruChat) {
        if (loading || readingDocument || processingImage) return
        val lastUserIdx = targetChat.messages.indexOfLast { it.isUser }
        if (lastUserIdx < 0) return

        val provider = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        if (!isProviderSavedConnected(provider.id)) {
            statusMessage = "Please add and save an API key in Settings first."
            return
        }

        val apiKey = savedKeys[provider.id].orEmpty()
        val model = savedModels[provider.id].orEmpty().ifBlank { provider.defaultModel }
        val customEndpoint = savedCustomUrl

        val conversation = targetChat.messages.take(lastUserIdx + 1)
        val trimmedChat = targetChat.copy(
            updatedAt = System.currentTimeMillis(),
            messages = conversation
        )
        updateAndPersistChats(listOf(trimmedChat) + chats.filterNot { it.id == targetChat.id })

        loading = true
        statusMessage = ""
        val targetId = targetChat.id

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                requestAiProvider(
                    providerId = provider.id,
                    apiKey = apiKey,
                    model = model,
                    messages = conversation,
                    customApiUrl = customEndpoint
                )
            }
            val latestChat = chats.firstOrNull { it.id == targetId }
            if (result.isSuccess && latestChat != null) {
                val updated = latestChat.copy(
                    updatedAt = System.currentTimeMillis(),
                    messages = latestChat.messages + GuruChatMessage(result.getOrThrow(), isUser = false)
                )
                updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetId })
            } else if (result.isFailure) {
                statusMessage = "Regenerate failed: ${result.exceptionOrNull()?.message ?: "Unknown error"}"
            }
            loading = false
        }
    }
}

@Composable
fun AiTutorPage(
    accent: Color,
    vm: AiTutorViewModel = viewModel()
) {
    val context = LocalContext.current
    var showProviderMenu by remember { mutableStateOf(false) }
    var showApiKeys by remember { mutableStateOf(false) }
    var showTavilyKey by remember { mutableStateOf(false) }
    var expandAllProviders by remember { mutableStateOf(false) }
    var chatToDelete by remember { mutableStateOf<GuruChat?>(null) }
    var showAttachmentMenu by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) vm.attachCameraBitmap(bitmap)
    }

    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) vm.attachGalleryUri(uri)
    }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            vm.attachDocumentUri(uri, mime)
        }
    }

    val allProviders = vm.allProviders()
    val availableProviders = vm.availableProviders()
    val activeProvider = allProviders.firstOrNull { it.id == vm.selectedProviderId } ?: GURU_PROVIDERS.first()
    val currentChat = vm.chats.firstOrNull { it.id == vm.currentChatId }
    val chatListState = rememberLazyListState()

    fun openExternalUrl(url: String) {
        if (!isSafeExternalWebUrl(url)) {
            vm.statusMessage = "Blocked unsafe link scheme."
            return
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())))
        } catch (_: Exception) {
            vm.statusMessage = "Could not open browser for this link."
        }
    }

    fun navigateToDashboard() {
        showProviderMenu = false
        showAttachmentMenu = false
        vm.statusMessage = ""
        vm.screen = "dashboard"
    }

    BackHandler(enabled = vm.screen != "dashboard") {
        navigateToDashboard()
    }

    LaunchedEffect(
        vm.currentChatId,
        currentChat?.messages?.size,
        vm.loading,
        vm.readingDocument,
        vm.screen
    ) {
        if (vm.screen == "chat") {
            val lastIndex = chatListState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                chatListState.animateScrollToItem(lastIndex)
            }
        }
    }

    val deleteTarget = chatToDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { chatToDelete = null },
            containerColor = FocusPalette.Surface,
            title = { Text("Delete Chat?", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Permanently delete “${deleteTarget.title.ifBlank { "Untitled" }}” and any attached images?",
                    color = FocusPalette.TextMuted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteChat(deleteTarget.id)
                        chatToDelete = null
                    }
                ) {
                    Text("Delete", color = FocusPalette.Rose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { chatToDelete = null }) {
                    Text("Cancel", color = FocusPalette.TextMuted)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FocusPalette.Bg)
    ) {
        if (vm.screen != "dashboard" && vm.screen != "chat") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { navigateToDashboard() }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = FocusPalette.TextPrimary
                    )
                }
                Text(
                    text = when (vm.screen) {
                        "settings" -> "AI Providers & Keys"
                        "documents" -> "Read Documents"
                        "web_search" -> "Web Search"
                        "history" -> "Chat History"
                        else -> ""
                    },
                    color = FocusPalette.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.7f))
        }

        when (vm.screen) {
            "dashboard" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 20.dp)
                ) {
                    item {
                        // Sleek hero header card
                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                accent.copy(alpha = 0.18f),
                                                FocusPalette.Cyan.copy(alpha = 0.06f),
                                                FocusPalette.Surface
                                            )
                                        )
                                    )
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .background(accent.copy(alpha = 0.24f), RoundedCornerShape(12.dp))
                                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "AI Study Tutor",
                                            color = Color.White,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = if (availableProviders.isNotEmpty()) {
                                                "Active: ${activeProvider.name}"
                                            } else {
                                                "Connect a free API key to start"
                                            },
                                            color = if (availableProviders.isNotEmpty()) FocusPalette.Emerald else FocusPalette.Amber,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            expandAllProviders = false
                                            vm.statusMessage = ""
                                            vm.tavilyStatusMessage = ""
                                            vm.screen = "settings"
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(FocusPalette.Card.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                                    ) {
                                        Icon(
                                            Icons.Default.Settings,
                                            contentDescription = "API Settings",
                                            tint = FocusPalette.TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Button(
                                    onClick = { vm.createNewChat() },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Start New Study Chat", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }

                                // Quick 1-tap starter prompt pills
                                val starters = listOf(
                                    "Solve formula" to "Solve this problem step-by-step with clean formulas: ",
                                    "Explain simply" to "Explain this topic in simple, clean bullet points: ",
                                    "Revision notes" to "Make short, bold, exam-ready revision notes on: ",
                                    "5 MCQs quiz" to "Create 5 practice MCQs with answers and brief explanations on: "
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    starters.forEach { (chipLabel, promptText) ->
                                        Surface(
                                            color = FocusPalette.Card.copy(alpha = 0.9f),
                                            shape = RoundedCornerShape(99.dp),
                                            border = BorderStroke(1.dp, FocusPalette.BorderStrong),
                                            modifier = Modifier.clickable {
                                                vm.createNewChat(initialInput = promptText)
                                            }
                                        ) {
                                            Text(
                                                text = chipLabel,
                                                color = FocusPalette.TextPrimary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TutorFeatureCard(
                                    title = "Chat with AI",
                                    subtitle = "Ask & solve doubts",
                                    icon = Icons.AutoMirrored.Filled.Send,
                                    gradientColors = listOf(Color(0xFF3B1D7A), Color(0xFF1D1638)),
                                    borderColor = accent.copy(alpha = 0.55f),
                                    iconBg = accent,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.statusMessage = ""
                                        vm.screen = "chat"
                                    }
                                )
                                TutorFeatureCard(
                                    title = "Web Search",
                                    subtitle = "Research topics",
                                    icon = Icons.Default.Search,
                                    gradientColors = listOf(Color(0xFF15346E), Color(0xFF121D38)),
                                    borderColor = FocusPalette.Blue.copy(alpha = 0.55f),
                                    iconBg = FocusPalette.Blue,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.webError = ""
                                        vm.statusMessage = ""
                                        vm.screen = "web_search"
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TutorFeatureCard(
                                    title = "Read Documents",
                                    subtitle = "PDF, DOCX & TXT",
                                    icon = Icons.Default.Description,
                                    gradientColors = listOf(Color(0xFF561860), Color(0xFF281236)),
                                    borderColor = FocusPalette.Pink.copy(alpha = 0.55f),
                                    iconBg = FocusPalette.Pink,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.statusMessage = ""
                                        vm.screen = "documents"
                                    }
                                )
                                TutorFeatureCard(
                                    title = "API Settings",
                                    subtitle = "Encrypted BYOK keys",
                                    icon = Icons.Default.Settings,
                                    gradientColors = listOf(Color(0xFF0A4236), Color(0xFF122334)),
                                    borderColor = FocusPalette.Emerald.copy(alpha = 0.55f),
                                    iconBg = FocusPalette.Emerald,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        expandAllProviders = false
                                        vm.statusMessage = ""
                                        vm.screen = "settings"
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
                                color = FocusPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (vm.chats.isNotEmpty()) {
                                TextButton(onClick = { vm.screen = "history" }) {
                                    Text("View All (${vm.chats.size})", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    if (vm.chats.isEmpty()) {
                        item {
                            Surface(
                                color = FocusPalette.Surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, FocusPalette.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No saved chats yet. Allowed automatically during Focus sessions so you can study without leaving the app.",
                                    color = FocusPalette.TextMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(vm.chats.take(6), key = { it.id }) { chat ->
                            ChatSummaryRow(
                                chat = chat,
                                accent = accent,
                                onOpen = { vm.openExistingChat(chat.id) },
                                onDelete = { chatToDelete = chat }
                            )
                        }
                    }
                }
            }

            "documents" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp)
                ) {
                    item {
                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, FocusPalette.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .background(FocusPalette.Pink.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Description, contentDescription = null, tint = FocusPalette.Pink, modifier = Modifier.size(22.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text("Upload Study Document", color = FocusPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Text("PDF, DOCX, or TXT · up to 15 MB", color = FocusPalette.TextMuted, fontSize = 12.sp)
                                    }
                                }

                                Button(
                                    onClick = {
                                        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                        FocusSessionStore.markAllowedExternalLaunch()
                                        documentLauncher.launch(
                                            arrayOf(
                                                "application/pdf",
                                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                "text/plain"
                                            )
                                        )
                                    },
                                    enabled = !vm.readingDocument && !vm.loading,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (vm.readingDocument) "Reading document..." else "Choose Document",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (vm.readingDocument) {
                        item {
                            LoadingPill("Extracting document text...", accent)
                        }
                    }

                    if (vm.statusMessage.isNotBlank()) {
                        item { ErrorBanner(vm.statusMessage) }
                    }

                    if (!vm.selectedDocumentName.isNullOrBlank() && !vm.selectedDocumentText.isNullOrBlank()) {
                        item {
                            Surface(
                                color = FocusPalette.Surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Description, contentDescription = null, tint = FocusPalette.Emerald, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Ready for AI Tutor", color = FocusPalette.Emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = vm.selectedDocumentName.orEmpty(),
                                                color = FocusPalette.TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${vm.selectedDocumentText.orEmpty().length} characters extracted",
                                                color = FocusPalette.TextMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = { vm.createNewChat(keepDocument = true) },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Ask AI About This Document", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "web_search" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp)
                ) {
                    item {
                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, FocusPalette.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = vm.webQuery,
                                    onValueChange = {
                                        vm.webQuery = it
                                        vm.webError = ""
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    placeholder = { Text("Search any study topic...") },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { vm.performWebSearch(vm.webQuery) }),
                                    colors = tutorTextFieldColors()
                                )

                                Button(
                                    onClick = { vm.performWebSearch(vm.webQuery) },
                                    enabled = !vm.webSearching && vm.webQuery.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Blue),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (vm.webSearching) "Searching..." else "Search", fontWeight = FontWeight.Bold)
                                }

                                if (vm.savedTavilyKey.isNotBlank()) {
                                    StatusBadgePill(
                                        label = "Using Tavily Web Search",
                                        dotColor = FocusPalette.Emerald
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Using free DuckDuckGo Instant Answers. Add a free Tavily API key for full live web search.",
                                            color = FocusPalette.TextSecondary,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { openExternalUrl("https://app.tavily.com/home") },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.55f))
                                            ) {
                                                Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(13.dp))
                                                Spacer(Modifier.width(5.dp))
                                                Text("Get Free Tavily Key", color = FocusPalette.Cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    vm.tavilyStatusMessage = ""
                                                    vm.screen = "settings"
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                border = BorderStroke(1.dp, FocusPalette.BorderStrong)
                                            ) {
                                                Text("Add in Settings", color = FocusPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (vm.webSearching) {
                        item { LoadingPill("Searching the web...", FocusPalette.Blue) }
                    }

                    if (vm.webError.isNotBlank()) {
                        item { ErrorBanner(vm.webError) }
                    }

                    if (vm.webProviderLabel.isNotBlank() && vm.webResults.isNotEmpty()) {
                        item {
                            Text(
                                text = "${vm.webResults.size} results · ${vm.webProviderLabel}",
                                color = FocusPalette.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    items(vm.webResults, key = { it.url }) { itemResult ->
                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, FocusPalette.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(itemResult.title, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
                                Text(itemResult.snippet, color = FocusPalette.TextSecondary, fontSize = 14.sp, lineHeight = 21.sp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (isSafeExternalWebUrl(itemResult.url)) {
                                        OutlinedButton(
                                            onClick = { openExternalUrl(itemResult.url) },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, FocusPalette.Blue.copy(alpha = 0.6f)),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FocusPalette.Blue, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("Open Link", color = FocusPalette.TextPrimary, fontSize = 12.sp)
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            vm.createNewChat(
                                                initialInput = "Explain “${itemResult.title}” clearly based on: ${itemResult.snippet}"
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Ask AI", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "history" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp)
                ) {
                    item {
                        Button(
                            onClick = { vm.createNewChat() },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Chat", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (vm.chats.isEmpty()) {
                        item {
                            Text("No saved chats yet.", color = FocusPalette.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                        }
                    } else {
                        items(vm.chats, key = { it.id }) { chat ->
                            ChatSummaryRow(
                                chat = chat,
                                accent = accent,
                                onOpen = { vm.openExistingChat(chat.id) },
                                onDelete = { chatToDelete = chat }
                            )
                        }
                    }
                }
            }

            "settings" -> {
                var providerToRemove by remember { mutableStateOf<GuruProvider?>(null) }
                var confirmRemoveTavily by remember { mutableStateOf(false) }

                val pendingProviderRemoval = providerToRemove
                if (pendingProviderRemoval != null) {
                    AlertDialog(
                        onDismissRequest = { providerToRemove = null },
                        containerColor = FocusPalette.Surface,
                        title = {
                            Text(
                                "Remove API Key?",
                                color = FocusPalette.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Text(
                                text = "Remove the saved ${pendingProviderRemoval.name} API key from this device?",
                                color = FocusPalette.TextSecondary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    vm.deleteProvider(pendingProviderRemoval)
                                    providerToRemove = null
                                    Toast.makeText(context, "API key removed", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FocusPalette.Rose,
                                    contentColor = Color.White
                                )
                            ) {
                                Text("Remove", fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { providerToRemove = null }) {
                                Text("Cancel", color = FocusPalette.TextMuted)
                            }
                        }
                    )
                }

                if (confirmRemoveTavily) {
                    AlertDialog(
                        onDismissRequest = { confirmRemoveTavily = false },
                        containerColor = FocusPalette.Surface,
                        title = {
                            Text(
                                "Remove Tavily Key?",
                                color = FocusPalette.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Text(
                                text = "Web search will switch back to free DuckDuckGo Instant Answers.",
                                color = FocusPalette.TextSecondary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    vm.removeTavilyKey()
                                    confirmRemoveTavily = false
                                    Toast.makeText(context, "Tavily key removed", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FocusPalette.Rose,
                                    contentColor = Color.White
                                )
                            ) {
                                Text("Remove", fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmRemoveTavily = false }) {
                                Text("Cancel", color = FocusPalette.TextMuted)
                            }
                        }
                    )
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 26.dp)
                ) {
                    item {
                        Surface(
                            color = FocusPalette.Emerald.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, FocusPalette.Emerald.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(FocusPalette.Emerald.copy(alpha = 0.18f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = FocusPalette.Emerald, modifier = Modifier.size(18.dp))
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${availableProviders.size} AI Provider${if (availableProviders.size == 1) "" else "s"} Connected",
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Keys are encrypted on device with Android Keystore (AES-256-GCM) and never uploaded to any third-party server.",
                                        color = FocusPalette.TextSecondary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "AI PROVIDERS",
                            color = FocusPalette.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    items(allProviders, key = { it.id }) { provider ->
                        val isConnected = vm.isProviderSavedConnected(provider.id)
                        val isSelected = vm.selectedProviderId == provider.id && isConnected
                        val draftKeyNow = vm.draftKeys[provider.id].orEmpty()
                        val hasUnsavedDraft = normalizeSecretKey(draftKeyNow) != vm.savedKeys[provider.id].orEmpty()
                        var expanded by remember(provider.id, expandAllProviders) {
                            mutableStateOf(expandAllProviders || (provider.id == "gemini" && availableProviders.isEmpty()))
                        }

                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(
                                if (isSelected) 1.5.dp else 1.dp,
                                when {
                                    isSelected -> accent.copy(alpha = 0.85f)
                                    isConnected -> FocusPalette.Emerald.copy(alpha = 0.45f)
                                    else -> FocusPalette.Border
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                provider.name,
                                                color = Color.White,
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Surface(
                                                color = when {
                                                    isSelected -> accent.copy(alpha = 0.22f)
                                                    isConnected -> FocusPalette.Emerald.copy(alpha = 0.16f)
                                                    hasUnsavedDraft && draftKeyNow.isNotBlank() -> FocusPalette.Amber.copy(alpha = 0.16f)
                                                    else -> FocusPalette.Card
                                                },
                                                shape = RoundedCornerShape(99.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    when {
                                                        isSelected -> accent.copy(alpha = 0.6f)
                                                        isConnected -> FocusPalette.Emerald.copy(alpha = 0.5f)
                                                        hasUnsavedDraft && draftKeyNow.isNotBlank() -> FocusPalette.Amber.copy(alpha = 0.5f)
                                                        else -> FocusPalette.Border
                                                    }
                                                )
                                            ) {
                                                Text(
                                                    text = when {
                                                        isSelected -> "Active"
                                                        isConnected -> "Saved"
                                                        hasUnsavedDraft && draftKeyNow.isNotBlank() -> "Unsaved"
                                                        else -> "Not Set"
                                                    },
                                                    color = when {
                                                        isSelected -> accent
                                                        isConnected -> FocusPalette.Emerald
                                                        hasUnsavedDraft && draftKeyNow.isNotBlank() -> FocusPalette.Amber
                                                        else -> FocusPalette.TextMuted
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Model: ${vm.savedModels[provider.id].orEmpty().ifBlank { provider.defaultModel.ifBlank { "Custom" } }}",
                                            color = FocusPalette.TextMuted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (isConnected && !expanded) {
                                        IconButton(
                                            onClick = { providerToRemove = provider },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Remove ${provider.name} API key",
                                                tint = FocusPalette.Rose,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        color = if (expanded) FocusPalette.Card else accent.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (expanded) FocusPalette.BorderStrong else accent.copy(alpha = 0.45f)
                                        ),
                                        modifier = Modifier.clickable { expanded = !expanded }
                                    ) {
                                        Text(
                                            text = if (expanded) "Hide" else if (isConnected) "Edit" else "Add Key",
                                            color = if (expanded) FocusPalette.TextSecondary else accent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                        )
                                    }
                                }

                                val testResult = vm.providerTestResults[provider.id]
                                if (!testResult.isNullOrBlank()) {
                                    val ok = testResult.startsWith("Saved") || testResult.startsWith("Connection successful")
                                    val removed = testResult.startsWith("Removed")
                                    val busy = testResult.startsWith("Testing")
                                    val tint = when {
                                        ok -> FocusPalette.Emerald
                                        removed -> FocusPalette.Amber
                                        busy -> accent
                                        else -> FocusPalette.Rose
                                    }
                                    Surface(
                                        color = tint.copy(alpha = 0.13f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = testResult,
                                            color = tint,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }

                                if (isConnected) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) accent.copy(alpha = 0.16f) else FocusPalette.BgElevated)
                                            .border(
                                                1.dp,
                                                if (isSelected) accent.copy(alpha = 0.5f) else FocusPalette.Border,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable { vm.setActiveProvider(provider.id) }
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { vm.setActiveProvider(provider.id) },
                                            colors = RadioButtonDefaults.colors(selectedColor = accent)
                                        )
                                        Text(
                                            text = if (isSelected) "Active Default AI" else "Set as Active AI",
                                            color = if (isSelected) Color.White else FocusPalette.TextSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.padding(end = 8.dp).size(17.dp))
                                        }
                                    }
                                }

                                if (expanded) {
                                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.65f))

                                    if (provider.id == "custom") {
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Text("Provider Name", color = FocusPalette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            OutlinedTextField(
                                                value = vm.draftCustomName,
                                                onValueChange = { vm.draftCustomName = it },
                                                modifier = Modifier.fillMaxWidth(),
                                                placeholder = { Text("e.g. Together AI / DeepSeek", fontSize = 13.5.sp) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(14.dp),
                                                colors = tutorTextFieldColors()
                                            )
                                        }
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("API Key", color = FocusPalette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            if (provider.id != "custom" && provider.website.isNotBlank()) {
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(accent.copy(alpha = 0.14f))
                                                        .clickable { openExternalUrl(provider.website) }
                                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text("Get API Key", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
                                                }
                                            }
                                        }
                                        OutlinedTextField(
                                            value = draftKeyNow,
                                            onValueChange = {
                                                vm.draftKeys[provider.id] = it
                                                vm.providerTestResults.remove(provider.id)
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            placeholder = { Text("Paste your ${provider.name} key", fontSize = 13.5.sp) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            visualTransformation = if (showApiKeys) VisualTransformation.None else PasswordVisualTransformation(),
                                            trailingIcon = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    IconButton(
                                                        onClick = {
                                                            val clip = readClipboardPlainText(context)
                                                            if (!clip.isNullOrBlank()) {
                                                                vm.draftKeys[provider.id] = normalizeSecretKey(clip)
                                                                vm.providerTestResults.remove(provider.id)
                                                                Toast.makeText(context, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
                                                            } else {
                                                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                            }
                                                        },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.ContentPaste,
                                                            contentDescription = "Paste API key",
                                                            tint = accent,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { showApiKeys = !showApiKeys },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(
                                                            if (showApiKeys) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                            contentDescription = "Toggle key visibility",
                                                            tint = FocusPalette.TextMuted,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            colors = tutorTextFieldColors()
                                        )
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text("Model ID", color = FocusPalette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        OutlinedTextField(
                                            value = vm.draftModels[provider.id].orEmpty(),
                                            onValueChange = {
                                                vm.draftModels[provider.id] = it
                                                vm.providerTestResults.remove(provider.id)
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            placeholder = { Text(provider.defaultModel.ifBlank { "e.g. gpt-4o-mini" }, fontSize = 13.5.sp) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            colors = tutorTextFieldColors()
                                        )
                                    }

                                    if (provider.id == "custom") {
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Text("HTTPS Chat Completions Endpoint", color = FocusPalette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            OutlinedTextField(
                                                value = vm.draftCustomUrl,
                                                onValueChange = {
                                                    vm.draftCustomUrl = it
                                                    vm.providerTestResults.remove("custom")
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                placeholder = { Text("https://api.example.com/v1/chat/completions", fontSize = 13.sp) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(14.dp),
                                                colors = tutorTextFieldColors()
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = { vm.saveProvider(provider) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                                        ) {
                                            Text("Save Key", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { vm.testProvider(provider) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                                            enabled = vm.providerTesting[provider.id] != true
                                        ) {
                                            Text(
                                                text = if (vm.providerTesting[provider.id] == true) "Testing..." else "Test Key",
                                                color = FocusPalette.TextPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }

                                    if (isConnected || draftKeyNow.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                if (isConnected) {
                                                    providerToRemove = provider
                                                } else {
                                                    vm.draftKeys[provider.id] = ""
                                                    vm.providerTestResults.remove(provider.id)
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(42.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = FocusPalette.Rose.copy(alpha = 0.08f)
                                            ),
                                            border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.55f))
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (isConnected) "Remove API Key" else "Clear Key Field",
                                                color = FocusPalette.Rose,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "WEB SEARCH (OPTIONAL)",
                            color = FocusPalette.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )
                    }

                    item {
                        val hasTavilySaved = vm.savedTavilyKey.isNotBlank()
                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(
                                1.dp,
                                if (hasTavilySaved) FocusPalette.Emerald.copy(alpha = 0.45f) else FocusPalette.Cyan.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(11.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            "Tavily Web Search",
                                            color = Color.White,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Surface(
                                            color = if (hasTavilySaved) FocusPalette.Emerald.copy(alpha = 0.16f) else FocusPalette.Card,
                                            shape = RoundedCornerShape(99.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (hasTavilySaved) FocusPalette.Emerald.copy(alpha = 0.5f) else FocusPalette.Border
                                            )
                                        ) {
                                            Text(
                                                text = if (hasTavilySaved) "Saved" else "Optional",
                                                color = if (hasTavilySaved) FocusPalette.Emerald else FocusPalette.TextMuted,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "Free tier gives 1,000 live web searches/month. Without a key, Smart Focus AI automatically uses DuckDuckGo Instant Answers.",
                                    color = FocusPalette.TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )

                                // Direct tappable link button to get a free Tavily API key
                                OutlinedButton(
                                    onClick = { openExternalUrl("https://app.tavily.com/home") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = FocusPalette.Cyan.copy(alpha = 0.10f)
                                    ),
                                    border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.55f))
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = "Get Free Tavily API Key (app.tavily.com)",
                                        color = FocusPalette.Cyan,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                if (vm.tavilyStatusMessage.isNotBlank()) {
                                    val tOk = vm.tavilyStatusMessage.startsWith("Saved")
                                    val tRem = vm.tavilyStatusMessage.startsWith("Removed")
                                    val tColor = when {
                                        tOk -> FocusPalette.Emerald
                                        tRem -> FocusPalette.Amber
                                        else -> FocusPalette.Rose
                                    }
                                    Surface(
                                        color = tColor.copy(alpha = 0.13f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, tColor.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = vm.tavilyStatusMessage,
                                            color = tColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text("Tavily API Key", color = FocusPalette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    OutlinedTextField(
                                        value = vm.draftTavilyKey,
                                        onValueChange = {
                                            vm.draftTavilyKey = it
                                            vm.tavilyStatusMessage = ""
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        placeholder = { Text("tvly-...", fontSize = 13.5.sp) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        visualTransformation = if (showTavilyKey) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        val clip = readClipboardPlainText(context)
                                                        if (!clip.isNullOrBlank()) {
                                                            vm.draftTavilyKey = normalizeSecretKey(clip)
                                                            vm.tavilyStatusMessage = ""
                                                            Toast.makeText(context, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                        }
                                                    },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.ContentPaste,
                                                        contentDescription = "Paste Tavily API key",
                                                        tint = FocusPalette.Cyan,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { showTavilyKey = !showTavilyKey },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(
                                                        if (showTavilyKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = "Toggle Tavily key visibility",
                                                        tint = FocusPalette.TextMuted,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        },
                                        colors = tutorTextFieldColors()
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { vm.saveTavilyKey(showFeedback = true) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = FocusPalette.Cyan,
                                            contentColor = FocusPalette.OnAccent
                                        )
                                    ) {
                                        Text("Save Tavily Key", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                    if (hasTavilySaved || vm.draftTavilyKey.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                if (hasTavilySaved) {
                                                    confirmRemoveTavily = true
                                                } else {
                                                    vm.draftTavilyKey = ""
                                                    vm.tavilyStatusMessage = ""
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = FocusPalette.Rose.copy(alpha = 0.08f)
                                            ),
                                            border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.55f))
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = if (hasTavilySaved) "Remove Key" else "Clear",
                                                color = FocusPalette.Rose,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        if (vm.statusMessage.isNotBlank()) {
                            ErrorBanner(vm.statusMessage)
                            Spacer(Modifier.height(8.dp))
                        }
                        Button(
                            onClick = { vm.finishSettings() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) {
                            Text("Save All & Done", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        }
                    }
                }
            }

            else -> {
                // Active Chat screen
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { navigateToDashboard() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = FocusPalette.TextPrimary, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(4.dp))

                        if (availableProviders.isNotEmpty()) {
                            Box {
                                Surface(
                                    color = FocusPalette.Card,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, FocusPalette.Border),
                                    modifier = Modifier.clickable { showProviderMenu = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.size(7.dp).background(accent, CircleShape))
                                        Spacer(Modifier.width(7.dp))
                                        Text(activeProvider.name, color = FocusPalette.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        Text("  ▼", color = FocusPalette.TextMuted, fontSize = 9.sp)
                                    }
                                }
                                DropdownMenu(
                                    expanded = showProviderMenu,
                                    onDismissRequest = { showProviderMenu = false },
                                    modifier = Modifier.background(FocusPalette.Surface)
                                ) {
                                    availableProviders.forEach { provider ->
                                        DropdownMenuItem(
                                            text = { Text(provider.name, color = FocusPalette.TextPrimary) },
                                            onClick = {
                                                vm.setActiveProvider(provider.id)
                                                showProviderMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            StatusBadgePill(
                                label = "Connect API Key",
                                dotColor = FocusPalette.Amber,
                                modifier = Modifier.clickable {
                                    expandAllProviders = true
                                    vm.screen = "settings"
                                }
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        IconButton(
                            onClick = {
                                expandAllProviders = false
                                vm.tavilyStatusMessage = ""
                                vm.statusMessage = ""
                                vm.screen = "settings"
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "API Settings", tint = FocusPalette.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                        if (currentChat != null) {
                            IconButton(onClick = { chatToDelete = currentChat }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Chat", tint = FocusPalette.Rose, modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = { vm.createNewChat() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Add, contentDescription = "New Chat", tint = FocusPalette.TextPrimary, modifier = Modifier.size(20.dp))
                        }
                    }

                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.5f))

                    LazyColumn(
                        state = chatListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(top = 14.dp, bottom = 14.dp)
                    ) {
                        if (currentChat == null || currentChat.messages.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 36.dp, start = 12.dp, end = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .background(
                                                Brush.linearGradient(listOf(accent.copy(alpha = 0.35f), FocusPalette.Cyan.copy(alpha = 0.25f))),
                                                RoundedCornerShape(16.dp)
                                            )
                                            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                                    }
                                    Text(
                                        text = "What are we studying today?",
                                        color = Color.White,
                                        fontSize = 21.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Clean explanations, step-by-step math formulas, photo doubts, and PDF/DOCX notes.",
                                        color = FocusPalette.TextMuted,
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    val chatStarters = listOf(
                                        "Quadratic Formula" to "Explain the quadratic formula step-by-step with an example.",
                                        "Physics Formulas" to "Give me key Kinematics equations of motion cleanly with units.",
                                        "Simple Summary" to "Explain photosynthesis in simple bold bullet points.",
                                        "Quick Revision Quiz" to "Give me 5 practice MCQs with answers on Newton's Laws."
                                    )
                                    chatStarters.chunked(2).forEach { pair ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            pair.forEach { (title, prompt) ->
                                                Surface(
                                                    color = FocusPalette.Surface,
                                                    shape = RoundedCornerShape(14.dp),
                                                    border = BorderStroke(1.dp, FocusPalette.Border),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable {
                                                            vm.messageInput = prompt
                                                        }
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(12.dp),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                        Text(prompt, color = FocusPalette.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            itemsIndexed(
                                currentChat.messages,
                                key = { index, _ -> "${currentChat.id}_$index" }
                            ) { index, message ->
                                if (message.isUser) {
                                    UserMessageBubble(
                                        message = message,
                                        accent = accent,
                                        enabled = !vm.loading && !vm.readingDocument && !vm.processingImage,
                                        onEdit = { vm.startEditingMessage(index, message) }
                                    )
                                } else {
                                    AssistantMessageBubble(
                                        message = message,
                                        accent = accent,
                                        isLastMessage = index == currentChat.messages.lastIndex,
                                        isLoading = vm.loading,
                                        onCopy = {
                                            val cleanCopy = GuruMathAndMarkdown.toCleanPlainText(message.text)
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("AI Response", cleanCopy))
                                            Toast.makeText(context, "Copied clean answer", Toast.LENGTH_SHORT).show()
                                        },
                                        onRegenerate = { vm.regenerateLastResponse(currentChat) }
                                    )
                                }
                            }
                        }

                        if (vm.processingImage) {
                            item { LoadingPill("Optimizing photo...", accent) }
                        }
                        if (vm.readingDocument) {
                            item { LoadingPill("Reading document...", FocusPalette.Pink) }
                        }
                        if (vm.loading) {
                            item { LoadingPill("Thinking...", accent) }
                        }
                    }

                    if (vm.statusMessage.isNotBlank()) {
                        ErrorBanner(vm.statusMessage, modifier = Modifier.padding(vertical = 4.dp))
                    }

                    if (vm.editingMessageIndex != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(FocusPalette.Card, RoundedCornerShape(12.dp))
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Editing message", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { vm.cancelEditing() }) {
                                Text("Cancel", color = FocusPalette.TextMuted, fontSize = 12.sp)
                            }
                        }
                    }

                    val pendingImg = vm.selectedImagePath
                    if (!pendingImg.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(FocusPalette.Card, RoundedCornerShape(14.dp))
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncChatThumbnail(
                                path = pendingImg,
                                maxDimPx = 180,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(9.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Image attached", color = FocusPalette.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { vm.clearPendingImage(deleteIfUnused = true) }) {
                                Text("Remove", color = FocusPalette.Rose, fontSize = 12.sp)
                            }
                        }
                    }

                    if (!vm.selectedDocumentName.isNullOrBlank() && !vm.selectedDocumentText.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(FocusPalette.Card, RoundedCornerShape(14.dp))
                                .border(1.dp, FocusPalette.Pink.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = FocusPalette.Pink, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = vm.selectedDocumentName.orEmpty(),
                                color = FocusPalette.TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    vm.selectedDocumentName = null
                                    vm.selectedDocumentText = null
                                }
                            ) {
                                Text("Remove", color = FocusPalette.Rose, fontSize = 12.sp)
                            }
                        }
                    }

                    val canSend = !vm.loading && !vm.readingDocument && !vm.processingImage && (
                        vm.messageInput.isNotBlank() ||
                            !vm.selectedImagePath.isNullOrBlank() ||
                            !vm.selectedDocumentText.isNullOrBlank()
                        )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp)
                            .background(FocusPalette.Card, RoundedCornerShape(26.dp))
                            .border(
                                1.dp,
                                if (canSend) accent.copy(alpha = 0.65f) else FocusPalette.Border,
                                RoundedCornerShape(26.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box {
                            IconButton(
                                onClick = { showAttachmentMenu = true },
                                enabled = !vm.loading && !vm.readingDocument && !vm.processingImage,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Add attachment", tint = FocusPalette.TextMuted)
                            }

                            DropdownMenu(
                                expanded = showAttachmentMenu,
                                onDismissRequest = { showAttachmentMenu = false },
                                modifier = Modifier.background(FocusPalette.Surface)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Camera", color = FocusPalette.TextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null, tint = accent) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                        FocusSessionStore.markAllowedExternalLaunch()
                                        cameraLauncher.launch(null)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Photos", color = FocusPalette.TextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, tint = FocusPalette.Blue) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                        FocusSessionStore.markAllowedExternalLaunch()
                                        photoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Documents (PDF/DOCX/TXT)", color = FocusPalette.TextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, tint = FocusPalette.Pink) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                        FocusSessionStore.markAllowedExternalLaunch()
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
                            value = vm.messageInput,
                            onValueChange = { vm.messageInput = it },
                            modifier = Modifier.weight(1f),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.5.sp, lineHeight = 22.sp),
                            placeholder = { Text("Message AI Tutor...", fontSize = 15.sp) },
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { vm.sendMessage() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = FocusPalette.TextPrimary,
                                unfocusedTextColor = FocusPalette.TextPrimary,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                cursorColor = Color.White,
                                focusedPlaceholderColor = FocusPalette.TextMuted,
                                unfocusedPlaceholderColor = FocusPalette.TextMuted
                            )
                        )

                        Spacer(Modifier.width(4.dp))

                        IconButton(
                            onClick = { vm.sendMessage() },
                            enabled = canSend,
                            modifier = Modifier
                                .size(40.dp)
                                .background(
                                    if (canSend) Brush.linearGradient(listOf(accent, FocusPalette.Indigo))
                                    else Brush.linearGradient(listOf(FocusPalette.Border, FocusPalette.Border)),
                                    CircleShape
                                )
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AsyncChatThumbnail(
    path: String,
    maxDimPx: Int,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(path, maxDimPx) { mutableStateOf<Bitmap?>(null) }
    var isLoaded by remember(path, maxDimPx) { mutableStateOf(false) }
    LaunchedEffect(path, maxDimPx) {
        bitmap = withContext(Dispatchers.IO) {
            AiTutorStorage.decodeThumbnail(path, maxDimPx)
        }
        isLoaded = true
    }
    val currentBitmap = bitmap
    if (currentBitmap != null) {
        Image(
            bitmap = currentBitmap.asImageBitmap(),
            contentDescription = "Attached photo",
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(FocusPalette.Bg),
            contentAlignment = Alignment.Center
        ) {
            if (isLoaded) {
                Text("Image unavailable", color = FocusPalette.TextMuted, fontSize = 10.sp)
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = FocusPalette.Cyan
                )
            }
        }
    }
}

@Composable
private fun UserMessageBubble(
    message: GuruChatMessage,
    accent: Color,
    enabled: Boolean,
    onEdit: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(shape)
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.36f), FocusPalette.Indigo.copy(alpha = 0.25f))))
                .border(1.dp, accent.copy(alpha = 0.55f), shape)
                .padding(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val imgPath = message.imagePath
                if (!imgPath.isNullOrBlank()) {
                    AsyncChatThumbnail(
                        path = imgPath,
                        maxDimPx = 640,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 220.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                val docName = message.documentName
                if (!docName.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(FocusPalette.Bg.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .border(1.dp, FocusPalette.Pink.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = FocusPalette.Pink, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(docName, color = FocusPalette.TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (message.text.isNotBlank()) {
                    Text(message.text, color = Color.White, fontSize = 15.5.sp, lineHeight = 23.sp)
                }
            }
        }
        TextButton(
            onClick = onEdit,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            modifier = Modifier.height(26.dp)
        ) {
            Icon(Icons.Default.Edit, contentDescription = null, tint = FocusPalette.TextMuted, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text("Edit", color = FocusPalette.TextMuted, fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun AssistantMessageBubble(
    message: GuruChatMessage,
    accent: Color,
    isLastMessage: Boolean,
    isLoading: Boolean,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit
) {
    // Open, ChatGPT-style editorial layout with crisp Markdown & Unicode math formulas
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(
                        Brush.linearGradient(listOf(accent.copy(alpha = 0.85f), FocusPalette.Cyan.copy(alpha = 0.75f))),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = "AI Tutor",
                color = FocusPalette.TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp
            )
        }

        GuruMarkdownText(
            text = message.text,
            accent = accent,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp)
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 2.dp)
        ) {
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, FocusPalette.Border.copy(alpha = 0.75f)),
                modifier = Modifier.clickable(onClick = onCopy)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = FocusPalette.TextSecondary, modifier = Modifier.size(13.dp))
                    Text("Copy", color = FocusPalette.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            if (isLastMessage && !isLoading) {
                Surface(
                    color = FocusPalette.Surface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border.copy(alpha = 0.75f)),
                    modifier = Modifier.clickable(onClick = onRegenerate)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Regenerate", tint = FocusPalette.TextSecondary, modifier = Modifier.size(13.dp))
                        Text("Regenerate", color = FocusPalette.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatSummaryRow(
    chat: GuruChat,
    accent: Color,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chat.title.ifBlank { "Untitled" },
                    color = FocusPalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${chat.messages.size} messages · ${formatRelativeTimestamp(chat.updatedAt)}",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Chat", tint = FocusPalette.Rose, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TutorFeatureCard(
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
            .height(108.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(colors = gradientColors))
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(iconBg.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(15.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = FocusPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = FocusPalette.TextPrimary.copy(alpha = 0.72f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun LoadingPill(label: String, color: Color) {
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(color = color, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Text(label, color = FocusPalette.TextSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ErrorBanner(message: String, modifier: Modifier = Modifier) {
    Surface(
        color = FocusPalette.Rose.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            color = FocusPalette.Rose,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

private fun readClipboardPlainText(context: Context): String? {
    return try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.coerceToText(context)?.toString()
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun tutorTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = FocusPalette.TextPrimary,
    focusedContainerColor = FocusPalette.Card,
    unfocusedContainerColor = FocusPalette.BgElevated,
    focusedBorderColor = FocusPalette.Cyan.copy(alpha = 0.75f),
    unfocusedBorderColor = FocusPalette.BorderStrong.copy(alpha = 0.8f),
    focusedLabelColor = FocusPalette.Cyan,
    unfocusedLabelColor = FocusPalette.TextMuted,
    cursorColor = FocusPalette.Cyan,
    focusedPlaceholderColor = FocusPalette.TextMuted.copy(alpha = 0.8f),
    unfocusedPlaceholderColor = FocusPalette.TextMuted.copy(alpha = 0.7f)
)
