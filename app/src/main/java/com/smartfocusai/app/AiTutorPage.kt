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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Slideshow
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
import androidx.compose.runtime.rememberCoroutineScope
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
private const val GURU_IMAGE_API_KEY = "dedicated_image_api_key"
private const val GURU_IMAGE_ACCOUNT_ID = "dedicated_image_account_id"
private const val GURU_PROVIDERS_KEY = "multi_ai_providers"
private const val GURU_SELECTED_KEY = "selected_ai_provider"
internal const val MAX_CHAT_ATTACHED_IMAGES = 6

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
    var savedImageApiKey by mutableStateOf("")
        private set
    var savedImageAccountId by mutableStateOf("")
        private set

    // Editable draft values in Settings UI
    val draftKeys = mutableStateMapOf<String, String>()
    val draftModels = mutableStateMapOf<String, String>()
    var draftCustomName by mutableStateOf("Custom AI")
    var draftCustomUrl by mutableStateOf("")
    var draftTavilyKey by mutableStateOf("")
    var draftImageApiKey by mutableStateOf("")
    var draftImageAccountId by mutableStateOf("")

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
    var loadingStage by mutableStateOf("Thinking...")
        private set
    var readingDocument by mutableStateOf(false)
        private set
    var processingImage by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf("")

    var autoWebSearchEnabled by mutableStateOf(GoogleCloudConnector.isAutoWebSearchEnabled(appCtx))
        private set
    var autoWebImagesEnabled by mutableStateOf(GoogleCloudConnector.isAutoWebImagesEnabled(appCtx))
        private set
    var createPdfMode by mutableStateOf(false)
    var imageGenEngine by mutableStateOf(GoogleCloudConnector.getPreferredImageEngine(appCtx))
        private set
    var chatRouteMode by mutableStateOf(InAppAiPrefs.getChatRouteMode(appCtx))
        private set
    var multiAiRaceEnabled by mutableStateOf(InAppAiPrefs.isMultiAiRaceEnabled(appCtx))
        private set
    var selectedPersona by mutableStateOf(InAppAiPrefs.getSelectedPersona(appCtx))
        private set
    var lastRaceWinnerLabel by mutableStateOf(DirectGoogleChatClient.lastWinnerLabel)
        private set
    var lastRaceLatencyMs by mutableStateOf(DirectGoogleChatClient.lastLatencyMs)
        private set
    private val lastImageAttemptByChat = HashMap<String, Int>()
    var isGoogleDriveConnected by mutableStateOf(GoogleCloudConnector.getState(appCtx).isOAuthConnected)
        private set
    var googleAccountEmail by mutableStateOf(GoogleCloudConnector.getState(appCtx).email)
        private set

    var editingMessageIndex by mutableStateOf<Int?>(null)
    var selectedImagePaths by mutableStateOf<List<String>>(emptyList())
    var selectedImageMime by mutableStateOf<String?>(null)
    var selectedDocumentName by mutableStateOf<String?>(null)
    var selectedDocumentText by mutableStateOf<String?>(null)

    var webQuery by mutableStateOf("")
    var webSearching by mutableStateOf(false)
        private set
    var webError by mutableStateOf("")
    var webProviderLabel by mutableStateOf("")
    var webResults by mutableStateOf<List<GuruWebSource>>(emptyList())
    var webImages by mutableStateOf<List<GuruWebImage>>(emptyList())

    val providerTestResults = mutableStateMapOf<String, String>()
    val providerTesting = mutableStateMapOf<String, Boolean>()
    var tavilyStatusMessage by mutableStateOf("")
    var imageApiStatusMessage by mutableStateOf("")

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
        SecurePrefs.scrubLegacyKeys(
            appCtx,
            GURU_LEGACY_GEMINI_KEY,
            GURU_PROVIDERS_KEY,
            GURU_TAVILY_KEY,
            GURU_IMAGE_API_KEY,
            GURU_IMAGE_ACCOUNT_ID
        )

        val tavily = normalizeSecretKey(SecurePrefs.getString(appCtx, GURU_TAVILY_KEY))
        savedTavilyKey = tavily
        draftTavilyKey = tavily

        val imgKey = normalizeSecretKey(SecurePrefs.getString(appCtx, GURU_IMAGE_API_KEY))
        val imgAcc = normalizeSecretKey(SecurePrefs.getString(appCtx, GURU_IMAGE_ACCOUNT_ID))
        savedImageApiKey = imgKey
        draftImageApiKey = imgKey
        savedImageAccountId = imgAcc
        draftImageAccountId = imgAcc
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
        SecurePrefs.putString(appCtx, GURU_IMAGE_API_KEY, savedImageApiKey)
        SecurePrefs.putString(appCtx, GURU_IMAGE_ACCOUNT_ID, savedImageAccountId)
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

    fun hasReadyDedicatedImageKey(): Boolean =
        GuruImageGenerator.parseDedicatedImageApiConfig(savedImageApiKey, savedImageAccountId)?.isComplete == true

    fun saveImageApiKey(showFeedback: Boolean = false): Boolean {
        val cleanedKey = normalizeSecretKey(draftImageApiKey)
        val cleanedAcc = normalizeSecretKey(draftImageAccountId)
        if (cleanedKey.isBlank()) {
            if (showFeedback) {
                imageApiStatusMessage = "Please enter or paste an Image Generation API key first."
            }
            return false
        }
        val parsed = GuruImageGenerator.parseDedicatedImageApiConfig(cleanedKey, cleanedAcc)
        if (parsed == null) {
            if (showFeedback) {
                imageApiStatusMessage = "Please enter a valid API key."
            }
            return false
        }
        if (parsed.needsAccountId) {
            if (showFeedback) {
                imageApiStatusMessage = "Also paste your Cloudflare Account ID below (or paste accountId:apiToken)."
            }
            return false
        }
        savedImageApiKey = parsed.token
        draftImageApiKey = parsed.token
        savedImageAccountId = parsed.accountId
        draftImageAccountId = parsed.accountId
        persistEncryptedConfigs()
        if (showFeedback) {
            imageApiStatusMessage = "Saved! Auto: ${parsed.provider.displayName} · Best model selected automatically."
        }
        return true
    }

    fun removeImageApiKey() {
        savedImageApiKey = ""
        draftImageApiKey = ""
        savedImageAccountId = ""
        draftImageAccountId = ""
        persistEncryptedConfigs()
        imageApiStatusMessage = "Removed Image Generation API key."
    }

    fun finishSettings(): Boolean {
        saveTavilyKey()
        if (normalizeSecretKey(draftImageApiKey).isNotBlank()) {
            val imgChanged = normalizeSecretKey(draftImageApiKey) != savedImageApiKey ||
                normalizeSecretKey(draftImageAccountId) != savedImageAccountId
            if (imgChanged) {
                saveImageApiKey(showFeedback = true)
            }
        }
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
        val oldPaths = selectedImagePaths
        selectedImagePaths = emptyList()
        selectedImageMime = null
        if (deleteIfUnused && oldPaths.isNotEmpty()) {
            val currentChats = chats
            viewModelScope.launch(Dispatchers.IO) {
                oldPaths.distinct().forEach { oldPath ->
                    AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, oldPath, currentChats)
                }
            }
        }
    }

    fun removePendingImageAt(index: Int, deleteIfUnused: Boolean = true) {
        val current = selectedImagePaths
        if (index !in current.indices) return
        val removed = current[index]
        val updated = current.toMutableList().apply { removeAt(index) }
        selectedImagePaths = updated
        if (updated.isEmpty()) selectedImageMime = null
        if (deleteIfUnused && removed.isNotBlank() && removed !in updated) {
            val currentChats = chats
            viewModelScope.launch(Dispatchers.IO) {
                AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, removed, currentChats)
            }
        }
    }

    fun attachCameraBitmap(bitmap: Bitmap) {
        if (processingImage) return
        if (selectedImagePaths.size >= MAX_CHAT_ATTACHED_IMAGES) {
            statusMessage = "Maximum $MAX_CHAT_ATTACHED_IMAGES images can be attached at once."
            return
        }
        processingImage = true
        statusMessage = ""
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { AiTutorStorage.saveCompressedBitmap(appCtx, bitmap) }
            }
            processingImage = false
            if (result.isSuccess) {
                selectedImagePaths = (selectedImagePaths + result.getOrThrow()).take(MAX_CHAT_ATTACHED_IMAGES)
                selectedImageMime = "image/jpeg"
                selectedDocumentName = null
                selectedDocumentText = null
            } else {
                statusMessage = "Could not save photo: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun attachGalleryUris(uris: List<Uri>) {
        if (processingImage || uris.isEmpty()) return
        val remaining = MAX_CHAT_ATTACHED_IMAGES - selectedImagePaths.size
        if (remaining <= 0) {
            statusMessage = "Maximum $MAX_CHAT_ATTACHED_IMAGES images can be attached at once."
            return
        }
        val toProcess = uris.take(remaining)
        val skippedByCap = (uris.size - toProcess.size).coerceAtLeast(0)
        processingImage = true
        statusMessage = ""
        viewModelScope.launch {
            val (savedPaths, firstMime, failedCount) = withContext(Dispatchers.IO) {
                val paths = mutableListOf<String>()
                var mime: String? = null
                var failed = 0
                for (uri in toProcess) {
                    val res = runCatching { AiTutorStorage.saveCompressedImageFromUri(appCtx, uri) }
                    if (res.isSuccess) {
                        val (p, m) = res.getOrThrow()
                        paths.add(p)
                        if (mime == null) mime = m
                    } else {
                        failed++
                    }
                }
                Triple(paths, mime, failed)
            }
            processingImage = false
            if (savedPaths.isNotEmpty()) {
                selectedImagePaths = (selectedImagePaths + savedPaths).distinct().take(MAX_CHAT_ATTACHED_IMAGES)
                selectedImageMime = firstMime ?: selectedImageMime ?: "image/jpeg"
                selectedDocumentName = null
                selectedDocumentText = null
                statusMessage = when {
                    skippedByCap > 0 && failedCount > 0 ->
                        "Attached ${savedPaths.size} image(s). Max $MAX_CHAT_ATTACHED_IMAGES allowed; $failedCount could not be loaded."
                    skippedByCap > 0 ->
                        "Attached ${savedPaths.size} image(s) (max $MAX_CHAT_ATTACHED_IMAGES images per message)."
                    failedCount > 0 ->
                        "Attached ${savedPaths.size} image(s); $failedCount photo(s) could not be loaded."
                    else -> ""
                }
            } else {
                statusMessage = "Could not load selected photo(s)."
            }
        }
    }

    fun attachGalleryUri(uri: Uri) = attachGalleryUris(listOf(uri))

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
        // Preserve existing photo(s) and document attachments when editing a message!
        selectedImagePaths = message.allImagePaths.take(MAX_CHAT_ATTACHED_IMAGES)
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

    fun toggleAutoWebSearch(enabled: Boolean) {
        autoWebSearchEnabled = enabled
        GoogleCloudConnector.setAutoWebSearchEnabled(appCtx, enabled)
    }

    fun toggleAutoWebImages(enabled: Boolean) {
        autoWebImagesEnabled = enabled
        GoogleCloudConnector.setAutoWebImagesEnabled(appCtx, enabled)
    }

    fun updateImageGenEngine(engine: ImageGenEngine) {
        imageGenEngine = engine
        GoogleCloudConnector.setPreferredImageEngine(appCtx, engine)
    }

    fun refreshConnectorState() {
        val st = GoogleCloudConnector.getState(appCtx)
        isGoogleDriveConnected = st.isOAuthConnected
        googleAccountEmail = st.email
    }

    fun mergeRestoredChats(restored: List<GuruChat>): Int {
        if (restored.isEmpty()) return 0
        val byId = LinkedHashMap<String, GuruChat>()
        chats.forEach { byId[it.id] = it }
        var addedOrUpdated = 0
        restored.forEach { rc ->
            val existing = byId[rc.id]
            if (existing == null || rc.updatedAt > existing.updatedAt) {
                byId[rc.id] = rc
                addedOrUpdated++
            }
        }
        val merged = byId.values.sortedByDescending { it.updatedAt }
        updateAndPersistChats(merged)
        return addedOrUpdated
    }

    fun performWebSearch(queryText: String) {
        val trimmed = queryText.trim()
        if (trimmed.isEmpty() || webSearching) return
        webSearching = true
        webError = ""
        webResults = emptyList()
        webImages = emptyList()
        webProviderLabel = ""

        val keyCopy = savedTavilyKey
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                searchGuruWeb(apiKey = keyCopy, query = trimmed, maxResults = 6, includeImages = true)
            }
            webSearching = false
            if (result.isSuccess) {
                val resp = result.getOrThrow()
                webProviderLabel = resp.providerLabel
                webResults = resp.sources
                webImages = resp.images
                if (resp.sources.isEmpty() && resp.images.isEmpty()) {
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

    private fun buildChatTitle(question: String, imagePaths: List<String>, documentName: String?): String {
        val clean = question.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
        return when {
            clean.isNotBlank() -> clean.take(40)
            !documentName.isNullOrBlank() -> documentName.take(40)
            imagePaths.size > 1 -> "${imagePaths.size} Photos Question"
            imagePaths.isNotEmpty() -> "Photo Question"
            else -> "Untitled Chat"
        }
    }

    fun sendMessage() {
        val editIdx = editingMessageIndex
        val question = messageInput.trim()
        val imagePaths = selectedImagePaths.toList()
        val imagePath = imagePaths.firstOrNull()
        val hasImages = imagePaths.isNotEmpty()
        val imageMime = selectedImageMime
        val docName = selectedDocumentName
        val docText = selectedDocumentText

        val hasAttachment = hasImages || !docText.isNullOrBlank()
        val existingChat = chats.firstOrNull { it.id == currentChatId }
        val baseMessagesPreview = if (editIdx != null && existingChat != null) {
            existingChat.messages.take(editIdx)
        } else {
            existingChat?.messages.orEmpty()
        }
        val lastAssistantMsg = baseMessagesPreview.lastOrNull { !it.isUser && it.text.isNotBlank() }

        val pdfModeActive = createPdfMode
        val emptyQuickPdf = question.isEmpty() && !hasAttachment && pdfModeActive && lastAssistantMsg != null

        if (question.isEmpty() && !hasAttachment && !emptyQuickPdf) return
        if (loading || readingDocument || processingImage) return

        val effectiveQuestion = if (emptyQuickPdf) "Make a PDF of the previous answer" else question

        // Instant in-chat PDF export for whole chat or follow-up ("iska pdf bana do" / "is chat ka pdf bana do")
        val isWholeChatPdf = !hasAttachment &&
            baseMessagesPreview.isNotEmpty() && GuruIntentRouter.isWholeChatPdfRequest(effectiveQuestion)
        val isPrevAnswerPdf = !hasAttachment && !isWholeChatPdf &&
            lastAssistantMsg != null && (emptyQuickPdf || GuruIntentRouter.isPreviousAnswerPdfRequest(effectiveQuestion))

        // Check if user is asking to improve/redo the previous generated image ("nahi aur badhiya banao", "make it realistic")
        val prevMsgWasGeneratedImg = lastAssistantMsg?.isGeneratedImage == true
        val isImageRefinement = !hasAttachment && !pdfModeActive && !isWholeChatPdf && !isPrevAnswerPdf &&
            prevMsgWasGeneratedImg && isImageRefinementRequest(effectiveQuestion)

        // Auto-detect explicit image generation in English, Hindi, Hinglish & 20+ languages (no toggle needed!).
        val isExplicitImageGen = !hasAttachment && !pdfModeActive && !isWholeChatPdf && !isPrevAnswerPdf &&
            (isImageRefinement || GuruIntentRouter.isExplicitImageGenerationRequest(effectiveQuestion))

        val provider = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        val routeMode = chatRouteMode
        val lockedPersonaProviderId = if (routeMode == AiChatRouteMode.GOOGLE_DIRECT && !multiAiRaceEnabled) {
            resolveMatchingConnectedApiProviderId(selectedPersona)
        } else null
        val effectiveProvider = if (lockedPersonaProviderId != null) {
            allProviders().firstOrNull { it.id == lockedPersonaProviderId } ?: provider
        } else provider
        val providerConnected = isProviderSavedConnected(effectiveProvider.id)
        val canUseDirectGoogle = imagePath.isNullOrBlank() && (
            routeMode == AiChatRouteMode.GOOGLE_DIRECT ||
                (routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK && !providerConnected)
            )
        val useDirectGoogleChat = imagePath.isNullOrBlank() && (
            (routeMode == AiChatRouteMode.GOOGLE_DIRECT && lockedPersonaProviderId == null) ||
                (routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK && !providerConnected)
            )
        if (!isExplicitImageGen && !isWholeChatPdf && !isPrevAnswerPdf && !providerConnected && !canUseDirectGoogle) {
            statusMessage = if (!imagePath.isNullOrBlank()) {
                "Image / photo analysis ke liye Settings me API key connect karein (text chat free kaam karta hai)."
            } else {
                "API Key Only mode active — Settings me API key add karein ya Built-in Free AI choose karein."
            }
            screen = "settings"
            return
        }

        val apiKey = savedKeys[effectiveProvider.id].orEmpty()
        val model = savedModels[effectiveProvider.id].orEmpty().ifBlank { effectiveProvider.defaultModel }
        val customEndpoint = savedCustomUrl
        val tavilyKeyCopy = savedTavilyKey
        val geminiKeyCopy = savedKeys["gemini"].orEmpty()
        val openAiKeyCopy = savedKeys["openai"].orEmpty()
        val shouldAutoWeb = autoWebSearchEnabled && GuruIntentRouter.shouldAutoWebSearch(
            effectiveQuestion,
            hasAttachedDocument = !docText.isNullOrBlank(),
            hasAttachedImage = !imagePath.isNullOrBlank()
        )
        val shouldAttachWebImages = autoWebImagesEnabled
        val wantsPdf = pdfModeActive || GuruIntentRouter.isPdfExportRequest(effectiveQuestion)
        val wantsSlides = GuruIntentRouter.isSlidesExportRequest(effectiveQuestion)
        // Prioritize saved dedicated Image Generation API key inside chat; otherwise honor chosen in-app engine.
        val selectedEngine = when {
            hasReadyDedicatedImageKey() && (imageGenEngine == ImageGenEngine.AUTO || imageGenEngine == ImageGenEngine.DEDICATED_KEY) ->
                if (imageGenEngine == ImageGenEngine.DEDICATED_KEY) ImageGenEngine.DEDICATED_KEY else ImageGenEngine.AUTO
            else -> imageGenEngine
        }

        val chat = existingChat ?: GuruChat(
            id = UUID.randomUUID().toString(),
            title = buildChatTitle(effectiveQuestion, imagePaths, docName),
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
            text = effectiveQuestion,
            isUser = true,
            imagePath = imagePath,
            imageMimeType = imageMime,
            imagePaths = if (imagePaths.size > 1) imagePaths else emptyList(),
            documentName = docName,
            documentText = docText
        )

        val updatedChat = chat.copy(
            title = if (editIdx == 0 || chat.messages.isEmpty()) {
                buildChatTitle(effectiveQuestion, imagePaths, docName)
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
                discardedMessages.flatMap { it.allImagePaths }.distinct().forEach { path ->
                    AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, path, newChatList)
                }
            }
        }

        val targetChatId = updatedChat.id
        val chatTitleHint = updatedChat.title
        messageInput = ""
        selectedImagePaths = emptyList()
        selectedImageMime = null
        selectedDocumentName = null
        selectedDocumentText = null
        editingMessageIndex = null
        createPdfMode = false
        loading = true
        statusMessage = ""

        if (isWholeChatPdf || isPrevAnswerPdf) {
            loadingStage = "Creating PDF..."
            val snapshotForChat = chat.copy(messages = baseMessages)
            val prevMsg = lastAssistantMsg
            viewModelScope.launch {
                val pdfOut = withContext(Dispatchers.IO) {
                    val res = if (isWholeChatPdf || prevMsg == null) {
                        GuruPdfGenerator.createChatTranscriptPdf(appCtx, snapshotForChat)
                    } else {
                        val titleFromPrevUser = baseMessages
                            .dropLastWhile { !it.isUser }
                            .lastOrNull()?.text?.take(56)
                            ?.ifBlank { chatTitleHint }
                            ?: chatTitleHint
                        GuruPdfGenerator.createNotesPdf(
                            context = appCtx,
                            title = titleFromPrevUser.ifBlank { "Study Notes" },
                            markdownBody = prevMsg.text,
                            localImagePaths = prevMsg.allImagePaths,
                            remoteImages = prevMsg.webImages.take(2),
                            sources = prevMsg.webSources
                        )
                    }
                    if (res.isFailure) return@withContext Result.failure<Pair<File, String>>(res.exceptionOrNull()!!)
                    val file = res.getOrThrow()
                    val savedWhere = GuruPdfGenerator.saveFileToDownloads(appCtx, file, "application/pdf")
                        .getOrDefault("Downloads/SmartFocusAI/${file.name}")
                    Result.success(file to savedWhere)
                }
                val latestChat = chats.firstOrNull { it.id == targetChatId }
                if (pdfOut.isSuccess && latestChat != null) {
                    val (file, savedWhere) = pdfOut.getOrThrow()
                    val label = if (isWholeChatPdf) "full chat" else "previous answer"
                    val finalChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + GuruChatMessage(
                            text = "Here is the PDF of the **$label** (saved to `$savedWhere`).",
                            isUser = false,
                            pdfFilePath = file.absolutePath,
                            pdfTitle = file.name
                        )
                    )
                    updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                } else if (pdfOut.isFailure) {
                    statusMessage = "PDF failed: ${pdfOut.exceptionOrNull()?.message ?: "Unknown error"}"
                }
                loading = false
                loadingStage = "Thinking..."
            }
            return
        }

        if (isExplicitImageGen) {
            val prevPromptSeed = if (isImageRefinement) {
                lastAssistantMsg?.imagePromptUsed?.takeIf { it.isNotBlank() }
                    ?: lastChatDelegation?.displayPrompt?.takeIf { it.isNotBlank() }
                    ?: baseMessages.lastOrNull { it.isUser }?.text?.let {
                        GuruIntentRouter.extractImageGenerationPrompt(it)
                    }.orEmpty()
            } else {
                ""
            }
            val nextAttempt = if (isImageRefinement) {
                (lastImageAttemptByChat[targetChatId] ?: 1) + 1
            } else {
                1
            }
            lastImageAttemptByChat[targetChatId] = nextAttempt
            loadingStage = if (isImageRefinement) "Refining AI image..." else "Generating AI image..."
            viewModelScope.launch {
                val baseDisplay = if (isImageRefinement && prevPromptSeed.isNotBlank()) {
                    prevPromptSeed
                } else {
                    GuruIntentRouter.extractImageGenerationPrompt(effectiveQuestion)
                }
                val combinedRaw = if (isImageRefinement && prevPromptSeed.isNotBlank()) {
                    buildRefinedImagePrompt(prevPromptSeed, effectiveQuestion, nextAttempt)
                } else {
                    effectiveQuestion
                }

                // Translate non-English / Hinglish prompt into crisp English if a provider key is connected
                var refinedPrompt = if (isImageRefinement && prevPromptSeed.isNotBlank()) {
                    combinedRaw
                } else {
                    baseDisplay
                }
                if (providerConnected && apiKey.isNotBlank() &&
                    (isImageRefinement || GuruIntentRouter.shouldTranslateImagePrompt(combinedRaw))
                ) {
                    loadingStage = "Understanding prompt..."
                    val translated = withContext(Dispatchers.IO) {
                        translatePromptForImageGen(
                            providerId = effectiveProvider.id,
                            apiKey = apiKey,
                            model = model,
                            customApiUrl = customEndpoint,
                            rawPrompt = combinedRaw
                        )
                    }
                    if (!translated.isNullOrBlank()) {
                        refinedPrompt = translated
                    }
                }

                val outcome = generateImageTurn(
                    rawQuestion = effectiveQuestion,
                    displayOverride = baseDisplay,
                    precomputedEnginePrompt = refinedPrompt,
                    preferredEngine = selectedEngine,
                    geminiApiKey = geminiKeyCopy,
                    openAiApiKey = openAiKeyCopy,
                    canTranslate = false,
                    providerId = effectiveProvider.id,
                    providerApiKey = apiKey,
                    providerModel = model,
                    customEndpoint = customEndpoint
                )
                val latestChat = chats.firstOrNull { it.id == targetChatId }
                if (outcome.isSuccess && latestChat != null) {
                    val finalChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + outcome.getOrThrow()
                    )
                    updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                    statusMessage = ""
                } else if (outcome.isFailure) {
                    statusMessage = "Image generation failed: ${outcome.exceptionOrNull()?.message ?: "Unknown error"}"
                }
                loading = false
                loadingStage = "Thinking..."
            }
            return
        }

        // Direct Google / Single AI Persona / Parallel Multi-AI In-App route (100% inside chat!)
        if (useDirectGoogleChat) {
            val (_, activeStageLabel) = resolveActivePersonaAndLabel()
            val stageName = activeStageLabel ?: "Google Direct"
            loadingStage = when {
                routeMode == AiChatRouteMode.GOOGLE_DIRECT && multiAiRaceEnabled && shouldAutoWeb -> "Racing Google + AI..."
                routeMode == AiChatRouteMode.GOOGLE_DIRECT && multiAiRaceEnabled -> "Multi-AI thinking..."
                shouldAutoWeb -> "$stageName · searching web..."
                else -> "$stageName is thinking..."
            }
            viewModelScope.launch {
                val directOutcome = executeDirectGoogleTurn(
                    conversation = updatedMessages,
                    userQuestion = effectiveQuestion,
                    tavilyKey = tavilyKeyCopy,
                    titleHint = chatTitleHint,
                    runLiveSearch = shouldAutoWeb,
                    fetchRealImages = shouldAttachWebImages,
                    wantsPdf = wantsPdf,
                    wantsSlides = wantsSlides,
                    docName = docName,
                    docText = docText
                )

                // Always deliver reply STRAIGHT inside AI Tutor chat — zero blocking overlay!
                val latestChat = chats.firstOrNull { it.id == targetChatId }
                if (directOutcome.isSuccess && latestChat != null) {
                    val finalChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + directOutcome.getOrThrow().first
                    )
                    updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                    statusMessage = ""
                } else if (providerConnected && apiKey.isNotBlank() && multiAiRaceEnabled) {
                    // Fall back to saved API key when in Multi-AI mode (never mix when locked to a single persona)
                    loadingStage = "Finishing with ${effectiveProvider.name}..."
                    val backup = executeEnrichedAiTurn(
                        targetChatId = targetChatId,
                        providerId = effectiveProvider.id,
                        apiKey = apiKey,
                        model = model,
                        customEndpoint = customEndpoint,
                        tavilyKey = tavilyKeyCopy,
                        geminiApiKey = geminiKeyCopy,
                        openAiApiKey = openAiKeyCopy,
                        preferredImageEngine = selectedEngine,
                        conversation = updatedMessages,
                        userQuestion = effectiveQuestion,
                        titleHint = chatTitleHint,
                        runAutoWeb = shouldAutoWeb,
                        fetchRealImages = shouldAttachWebImages,
                        wantsPdf = wantsPdf,
                        wantsSlides = wantsSlides
                    )
                    val freshChat = chats.firstOrNull { it.id == targetChatId }
                    if (backup.isSuccess && freshChat != null) {
                        val finalChat = freshChat.copy(
                            updatedAt = System.currentTimeMillis(),
                            messages = freshChat.messages + backup.getOrThrow()
                        )
                        updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                        statusMessage = ""
                    } else {
                        statusMessage = directOutcome.exceptionOrNull()?.message
                            ?: backup.exceptionOrNull()?.message
                            ?: "Could not fetch answer right now. Please retry."
                    }
                } else {
                    statusMessage = directOutcome.exceptionOrNull()?.message
                        ?: "Could not reach Google/Web right now. Internet check karke retry karein."
                }
                loading = false
                loadingStage = "Thinking..."
            }
            return
        }

        loadingStage = if (shouldAutoWeb) "${effectiveProvider.name} · searching web..." else "${effectiveProvider.name} is thinking..."
        viewModelScope.launch {
            val outcome = executeEnrichedAiTurn(
                targetChatId = targetChatId,
                providerId = effectiveProvider.id,
                apiKey = apiKey,
                model = model,
                customEndpoint = customEndpoint,
                tavilyKey = tavilyKeyCopy,
                geminiApiKey = geminiKeyCopy,
                openAiApiKey = openAiKeyCopy,
                preferredImageEngine = selectedEngine,
                conversation = updatedMessages,
                userQuestion = effectiveQuestion,
                titleHint = chatTitleHint,
                runAutoWeb = shouldAutoWeb,
                fetchRealImages = shouldAttachWebImages,
                wantsPdf = wantsPdf,
                wantsSlides = wantsSlides
            )
            val latestChat = chats.firstOrNull { it.id == targetChatId }
            if (outcome.isSuccess && latestChat != null) {
                val finalChat = latestChat.copy(
                    updatedAt = System.currentTimeMillis(),
                    messages = latestChat.messages + outcome.getOrThrow()
                )
                updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                statusMessage = ""
            } else if (outcome.isFailure) {
                val errMsg = outcome.exceptionOrNull()?.message ?: "Unknown error"
                // Automatic silent in-app backup if user's API key failed (quota/invalid/network)
                val tryAutoBackup = routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK && imagePath.isNullOrBlank()
                var backedUp = false
                if (tryAutoBackup) {
                    loadingStage = "API busy — answering via Built-in Free AI..."
                    val directRes = executeDirectGoogleTurn(
                        conversation = updatedMessages,
                        userQuestion = effectiveQuestion,
                        tavilyKey = tavilyKeyCopy,
                        titleHint = chatTitleHint,
                        runLiveSearch = shouldAutoWeb,
                        fetchRealImages = shouldAttachWebImages,
                        wantsPdf = wantsPdf,
                        wantsSlides = wantsSlides,
                        docName = docName,
                        docText = docText
                    )
                    val fresh = chats.firstOrNull { it.id == targetChatId }
                    if (directRes.isSuccess && fresh != null) {
                        val finalChat = fresh.copy(
                            updatedAt = System.currentTimeMillis(),
                            messages = fresh.messages + directRes.getOrThrow().first
                        )
                        updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                        backedUp = true
                    }
                }
                statusMessage = if (backedUp) {
                    "API key limit/error — answered seamlessly via Direct backup."
                } else {
                    "Failed to get response: $errMsg"
                }
            }
            loading = false
            loadingStage = "Thinking..."
        }
    }

    fun updateChatRouteMode(mode: AiChatRouteMode) {
        chatRouteMode = mode
        InAppAiPrefs.setChatRouteMode(appCtx, mode)
    }

    fun updateMultiAiRaceEnabled(enabled: Boolean) {
        multiAiRaceEnabled = enabled
        InAppAiPrefs.setMultiAiRaceEnabled(appCtx, enabled)
    }

    /**
     * When the user locks a single AI style (Gemini or ChatGPT), maps it to the user's saved
     * official API provider ID if connected — otherwise null (uses keyless in-app engine with
     * that AI's exact personality, 100% inside chat).
     */
    fun resolveMatchingConnectedApiProviderId(persona: AiPersonaStyle): String? {
        return when (persona) {
            AiPersonaStyle.GEMINI -> if (isProviderSavedConnected("gemini")) "gemini" else null
            AiPersonaStyle.CHATGPT -> if (isProviderSavedConnected("openai")) "openai" else null
            else -> null
        }
    }

    /** Returns the active in-app AI persona & clean consistent engine label for replies. */
    fun resolveActivePersonaAndLabel(): Pair<AiPersonaStyle, String?> {
        return when (chatRouteMode) {
            AiChatRouteMode.GOOGLE_DIRECT -> {
                if (multiAiRaceEnabled) {
                    AiPersonaStyle.AUTO_BALANCED to "Multi-AI Race"
                } else {
                    when (selectedPersona) {
                        AiPersonaStyle.GEMINI -> AiPersonaStyle.GEMINI to "Gemini"
                        AiPersonaStyle.CHATGPT -> AiPersonaStyle.CHATGPT to "ChatGPT"
                        AiPersonaStyle.GOOGLE_DIRECT -> AiPersonaStyle.GOOGLE_DIRECT to "Google Direct"
                        AiPersonaStyle.AUTO_BALANCED -> AiPersonaStyle.GOOGLE_DIRECT to "Google Direct"
                    }
                }
            }
            AiChatRouteMode.API_WITH_DIRECT_FALLBACK,
            AiChatRouteMode.API_ONLY -> {
                when (selectedProviderId) {
                    "gemini" -> AiPersonaStyle.GEMINI to "Gemini"
                    "openai" -> AiPersonaStyle.CHATGPT to "ChatGPT"
                    else -> AiPersonaStyle.GOOGLE_DIRECT to "Google Direct"
                }
            }
        }
    }

    /** Locks chat strictly to a single in-app AI personality (disables Multi-AI mixing). */
    fun selectSinglePersona(persona: AiPersonaStyle) {
        selectedPersona = persona
        InAppAiPrefs.setSelectedPersona(appCtx, persona)
        updateMultiAiRaceEnabled(persona == AiPersonaStyle.AUTO_BALANCED)
        updateChatRouteMode(AiChatRouteMode.GOOGLE_DIRECT)
    }

    /** Attaches an image shared into Smart Focus AI from another Android app via ACTION_SEND. */
    fun importSharedImageUri(uri: Uri) {
        attachGalleryUris(listOf(uri))
        screen = "chat"
    }

    /** Pre-fills text shared into Smart Focus AI from another Android app via ACTION_SEND. */
    fun importSharedText(rawText: String) {
        val clean = rawText.trim()
        if (clean.isBlank()) return
        messageInput = if (messageInput.isBlank()) clean else "${messageInput.trim()}

$clean"
        screen = "chat"
    }

    private suspend fun generateImageTurn(
        rawQuestion: String,
        preferredEngine: ImageGenEngine,
        geminiApiKey: String,
        openAiApiKey: String,
        canTranslate: Boolean,
        providerId: String,
        providerApiKey: String,
        providerModel: String,
        customEndpoint: String,
        displayOverride: String? = null,
        precomputedEnginePrompt: String? = null
    ): Result<GuruChatMessage> {
        val displayPrompt = displayOverride?.takeIf { it.isNotBlank() }
            ?: GuruIntentRouter.extractImageGenerationPrompt(rawQuestion)
        var enginePrompt = precomputedEnginePrompt?.takeIf { it.isNotBlank() } ?: displayPrompt

        // Translate Hindi / Hinglish / any non-English prompt into crisp English via the connected LLM
        // for far more accurate image generation (gracefully falls back to raw prompt on any failure).
        if (precomputedEnginePrompt.isNullOrBlank() && canTranslate && GuruIntentRouter.shouldTranslateImagePrompt(rawQuestion)) {
            loadingStage = "Understanding prompt..."
            val translated = withContext(Dispatchers.IO) {
                translatePromptForImageGen(
                    providerId = providerId,
                    apiKey = providerApiKey,
                    model = providerModel,
                    customApiUrl = customEndpoint,
                    rawPrompt = rawQuestion
                )
            }
            if (!translated.isNullOrBlank()) {
                enginePrompt = translated
            }
        }

        loadingStage = "Generating AI image..."
        val imgKeyCopy = savedImageApiKey
        val imgAccCopy = savedImageAccountId
        val genRes = withContext(Dispatchers.IO) {
            GuruImageGenerator.generate(
                context = appCtx,
                prompt = enginePrompt,
                preferredEngine = preferredEngine,
                geminiApiKey = geminiApiKey,
                openAiApiKey = openAiApiKey,
                dedicatedImageApiKey = imgKeyCopy,
                dedicatedImageAccountId = imgAccCopy
            )
        }
        if (genRes.isFailure) return Result.failure(genRes.exceptionOrNull()!!)

        val out = genRes.getOrThrow()
        val caption = buildString {
            append("Here is your generated image for **")
            append(displayPrompt.take(120))
            append("**.")
            if (out.revisedPrompt.isNotBlank()) {
                append("\n\n")
                append(out.revisedPrompt.take(260))
            }
        }
        return Result.success(
            GuruChatMessage(
                text = caption,
                isUser = false,
                imagePath = out.localPath,
                imageMimeType = "image/jpeg",
                isGeneratedImage = true,
                imageEngineLabel = out.engineLabel,
                imagePromptUsed = displayPrompt
            )
        )
    }

    private suspend fun executeEnrichedAiTurn(
        targetChatId: String,
        providerId: String,
        apiKey: String,
        model: String,
        customEndpoint: String,
        tavilyKey: String,
        geminiApiKey: String,
        openAiApiKey: String,
        preferredImageEngine: ImageGenEngine,
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        titleHint: String,
        runAutoWeb: Boolean,
        fetchRealImages: Boolean,
        wantsPdf: Boolean,
        wantsSlides: Boolean
    ): Result<GuruChatMessage> {
        var webContext = ""
        var webSources = emptyList<GuruWebSource>()
        val initialImages = mutableListOf<GuruWebImage>()

        if (runAutoWeb) {
            loadingStage = "Searching the web..."
            val includeInitialImgs = fetchRealImages && GuruIntentRouter.isExplicitShowRealImageRequest(userQuestion)
            val searchRes = withContext(Dispatchers.IO) {
                runCatching {
                    searchGuruWeb(
                        apiKey = tavilyKey,
                        query = userQuestion,
                        maxResults = 5,
                        includeImages = includeInitialImgs
                    )
                }.getOrNull()
            }
            if (searchRes != null && searchRes.isSuccess) {
                val r = searchRes.getOrThrow()
                webContext = r.contextText
                webSources = r.sources
                initialImages.addAll(r.images)
            }
        }

        loadingStage = "Thinking..."
        val aiRes = withContext(Dispatchers.IO) {
            requestAiProvider(
                providerId = providerId,
                apiKey = apiKey,
                model = model,
                messages = conversation,
                customApiUrl = customEndpoint,
                webSearchContext = webContext
            )
        }
        if (aiRes.isFailure) return Result.failure(aiRes.exceptionOrNull()!!)

        // Layer 2: Multilingual automatic AI image generation triggered via `[GENERATE_IMAGE: ...]` tag
        val (withoutGenTag, aiGenImagePrompt) = GuruIntentRouter.extractGenerateImageTag(aiRes.getOrThrow())
        val (strippedText, imageTagQueries) = GuruIntentRouter.extractWebImageTags(withoutGenTag)
        var cleanText = strippedText

        var generatedImagePath: String? = null
        var generatedEngineLabel: String? = null
        val promptToGenerate = aiGenImagePrompt?.takeIf {
            it.isNotBlank() && !GuruIntentRouter.isImageGenerationNegated(userQuestion)
        }

        if (promptToGenerate != null) {
            loadingStage = "Generating AI image..."
            val imgKeyCopy = savedImageApiKey
            val imgAccCopy = savedImageAccountId
            val genRes = withContext(Dispatchers.IO) {
                GuruImageGenerator.generate(
                    context = appCtx,
                    prompt = promptToGenerate,
                    preferredEngine = preferredImageEngine,
                    geminiApiKey = geminiApiKey,
                    openAiApiKey = openAiApiKey,
                    dedicatedImageApiKey = imgKeyCopy,
                    dedicatedImageAccountId = imgAccCopy
                )
            }
            if (genRes.isSuccess) {
                val out = genRes.getOrThrow()
                generatedImagePath = out.localPath
                generatedEngineLabel = out.engineLabel
                if (cleanText.isBlank()) {
                    cleanText = "Here is your generated image."
                }
                // Keep generated-artwork replies clean without unrelated search snippets
                webSources = emptyList()
            } else {
                val errMsg = genRes.exceptionOrNull()?.message ?: "Unknown error"
                cleanText = buildString {
                    if (cleanText.isNotBlank()) {
                        append(cleanText)
                        append("\n\n")
                    }
                    append("*Image generation failed: ")
                    append(errMsg)
                    append(" — tap Regenerate to try again or switch engine in Connectors.*")
                }
            }
        }

        // Fetch REAL web diagrams/photos ONLY when genuinely needed — NEVER spam on casual/normal chat!
        val finalImages = mutableListOf<GuruWebImage>()
        val seenImgUrls = HashSet<String>()
        if (fetchRealImages && generatedImagePath == null && promptToGenerate == null &&
            GuruIntentRouter.shouldAttachRealWebImages(userQuestion, imageTagQueries)
        ) {
            loadingStage = "Fetching real web images..."
            val queries = when {
                imageTagQueries.isNotEmpty() -> imageTagQueries
                GuruIntentRouter.isKnownVisualDiagramConcept(userQuestion) ->
                    listOf(GuruIntentRouter.expandConceptQueryForImages(userQuestion).ifBlank { userQuestion })
                else -> listOf(userQuestion)
            }
            val fetched = withContext(Dispatchers.IO) {
                queries.flatMap { q -> searchWebStudyImages(tavilyKey, q, maxImages = 3) }
            }
            fetched.forEach {
                if (finalImages.size < 4 && seenImgUrls.add(it.imageUrl)) finalImages.add(it)
            }
            if (finalImages.isEmpty()) {
                initialImages.forEach {
                    if (finalImages.size < 3 && seenImgUrls.add(it.imageUrl)) finalImages.add(it)
                }
            }
        }

        // Optional inline PDF when user explicitly asked for PDF ("iska pdf bana do")
        var pdfPath: String? = null
        var pdfTitle: String? = null
        if (wantsPdf) {
            loadingStage = "Creating PDF..."
            val t = titleHint.ifBlank { "Study Notes" }
            val pdfRes = withContext(Dispatchers.IO) {
                GuruPdfGenerator.createNotesPdf(
                    context = appCtx,
                    title = t,
                    markdownBody = cleanText,
                    localImagePaths = listOfNotNull(generatedImagePath),
                    remoteImages = finalImages.take(2),
                    sources = webSources
                )
            }
            if (pdfRes.isSuccess) {
                val f = pdfRes.getOrThrow()
                pdfPath = f.absolutePath
                pdfTitle = "$t.pdf"
                withContext(Dispatchers.IO) {
                    GuruPdfGenerator.saveFileToDownloads(appCtx, f, "application/pdf")
                }
            }
        }

        // Optional inline Google Slides (.pptx) when user asked for Slides / PPT
        var slidesPath: String? = null
        if (wantsSlides) {
            loadingStage = "Creating Google Slides deck..."
            val t = titleHint.ifBlank { "Study Slides" }
            val sRes = withContext(Dispatchers.IO) {
                GuruSlidesGenerator.createPptxFile(appCtx, t, cleanText)
            }
            if (sRes.isSuccess) {
                val f = sRes.getOrThrow()
                slidesPath = f.absolutePath
                withContext(Dispatchers.IO) {
                    GuruPdfGenerator.saveFileToDownloads(
                        appCtx,
                        f,
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                    )
                }
            }
        }

        return Result.success(
            GuruChatMessage(
                text = cleanText,
                isUser = false,
                imagePath = generatedImagePath,
                imageMimeType = if (generatedImagePath != null) "image/jpeg" else null,
                webImages = finalImages,
                webSources = webSources,
                pdfFilePath = pdfPath,
                pdfTitle = pdfTitle,
                slidesFilePath = slidesPath,
                isGeneratedImage = generatedImagePath != null,
                imageEngineLabel = generatedEngineLabel,
                imagePromptUsed = if (generatedImagePath != null) promptToGenerate else null
            )
        )
    }

    /**
     * 100% in-app Direct Google & Keyless AI turn — fetches live Google News RSS, Wikipedia,
     * DuckDuckGo/Tavily facts + real educational web diagrams + optional inline PDF/Slides
     * without ever opening the Google App, Gemini, or ChatGPT, and without burning API keys.
     * Returns `(GuruChatMessage, usedWebDigestOnly)`.
     */
    private suspend fun executeDirectGoogleTurn(
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        tavilyKey: String,
        titleHint: String,
        runLiveSearch: Boolean,
        fetchRealImages: Boolean,
        wantsPdf: Boolean,
        wantsSlides: Boolean,
        docName: String? = null,
        docText: String? = null
    ): Result<Pair<GuruChatMessage, Boolean>> {
        val (activePersona, activeLabel) = resolveActivePersonaAndLabel()
        val shouldRace = chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT && multiAiRaceEnabled
        val directRes = withContext(Dispatchers.IO) {
            DirectGoogleChatClient.answer(
                conversation = conversation,
                userQuestion = userQuestion,
                tavilyApiKey = tavilyKey,
                runLiveSearch = runLiveSearch,
                wantsPdf = wantsPdf,
                documentName = docName,
                documentText = docText,
                raceParallel = shouldRace,
                persona = activePersona,
                customEngineLabel = activeLabel
            )
        }
        if (directRes.isFailure) {
            return Result.failure(directRes.exceptionOrNull() ?: Exception("Direct Google request failed."))
        }
        val payload = directRes.getOrThrow()
        lastRaceWinnerLabel = payload.engineLabel
        lastRaceLatencyMs = payload.latencyMs
        val (withoutGenTag, _) = GuruIntentRouter.extractGenerateImageTag(payload.replyText)
        val (cleanText, imageTagQueries) = GuruIntentRouter.extractWebImageTags(withoutGenTag)

        // Fetch REAL web diagrams/photos ONLY when genuinely needed (explicit request or concrete
        // visual textbook diagram) — NEVER on casual chat, general Q&A, math, coding, or greetings!
        val finalImages = mutableListOf<GuruWebImage>()
        val seenImgUrls = HashSet<String>()
        if (fetchRealImages && GuruIntentRouter.shouldAttachRealWebImages(userQuestion, imageTagQueries)) {
            loadingStage = "Fetching real diagrams..."
            val queries = when {
                imageTagQueries.isNotEmpty() -> imageTagQueries
                GuruIntentRouter.isKnownVisualDiagramConcept(userQuestion) ->
                    listOf(GuruIntentRouter.expandConceptQueryForImages(userQuestion).ifBlank { userQuestion })
                else -> listOf(userQuestion)
            }
            val fetched = withContext(Dispatchers.IO) {
                queries.flatMap { q -> searchWebStudyImages(tavilyKey, q, maxImages = 3) }
            }
            fetched.forEach {
                if (finalImages.size < 3 && seenImgUrls.add(it.imageUrl)) finalImages.add(it)
            }
        }

        var pdfPath: String? = null
        var pdfTitle: String? = null
        if (wantsPdf) {
            loadingStage = "Creating PDF..."
            val t = titleHint.ifBlank { "Study Notes" }
            val pdfRes = withContext(Dispatchers.IO) {
                GuruPdfGenerator.createNotesPdf(
                    context = appCtx,
                    title = t,
                    markdownBody = cleanText,
                    localImagePaths = emptyList(),
                    remoteImages = finalImages.take(2),
                    sources = payload.sources
                )
            }
            if (pdfRes.isSuccess) {
                val f = pdfRes.getOrThrow()
                pdfPath = f.absolutePath
                pdfTitle = "$t.pdf"
                withContext(Dispatchers.IO) {
                    GuruPdfGenerator.saveFileToDownloads(appCtx, f, "application/pdf")
                }
            }
        }

        var slidesPath: String? = null
        if (wantsSlides) {
            loadingStage = "Creating Google Slides deck..."
            val t = titleHint.ifBlank { "Study Slides" }
            val sRes = withContext(Dispatchers.IO) {
                GuruSlidesGenerator.createPptxFile(appCtx, t, cleanText)
            }
            if (sRes.isSuccess) {
                val f = sRes.getOrThrow()
                slidesPath = f.absolutePath
                withContext(Dispatchers.IO) {
                    GuruPdfGenerator.saveFileToDownloads(
                        appCtx,
                        f,
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                    )
                }
            }
        }

        val msg = GuruChatMessage(
            text = cleanText.ifBlank { payload.replyText },
            isUser = false,
            webImages = finalImages,
            webSources = payload.sources,
            pdfFilePath = pdfPath,
            pdfTitle = pdfTitle,
            slidesFilePath = slidesPath
        )
        return Result.success(msg to payload.usedWebDigestOnly)
    }

    fun attachPdfToMessage(chatId: String, messageIndex: Int, titleHint: String, onDone: (String) -> Unit) {
        val chat = chats.firstOrNull { it.id == chatId } ?: return
        val msg = chat.messages.getOrNull(messageIndex) ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                val pdfRes = GuruPdfGenerator.createNotesPdf(
                    context = appCtx,
                    title = titleHint.ifBlank { chat.title },
                    markdownBody = msg.text,
                    localImagePaths = msg.allImagePaths,
                    remoteImages = msg.webImages.take(2),
                    sources = msg.webSources
                )
                if (pdfRes.isFailure) return@withContext Result.failure<Pair<File, String>>(pdfRes.exceptionOrNull()!!)
                val file = pdfRes.getOrThrow()
                val savedWhere = GuruPdfGenerator.saveFileToDownloads(appCtx, file, "application/pdf")
                    .getOrDefault(file.name)
                Result.success(file to savedWhere)
            }
            if (res.isSuccess) {
                val (file, savedWhere) = res.getOrThrow()
                val latest = chats.firstOrNull { it.id == chatId }
                if (latest != null && messageIndex in latest.messages.indices) {
                    val updatedMsgs = latest.messages.toMutableList()
                    updatedMsgs[messageIndex] = updatedMsgs[messageIndex].copy(
                        pdfFilePath = file.absolutePath,
                        pdfTitle = file.name
                    )
                    updateAndPersistChats(
                        listOf(latest.copy(messages = updatedMsgs)) + chats.filterNot { it.id == chatId }
                    )
                }
                onDone("PDF saved to $savedWhere")
            } else {
                onDone("PDF failed: ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun attachSlidesToMessage(chatId: String, messageIndex: Int, titleHint: String, onDone: (String, File?, String?) -> Unit) {
        val chat = chats.firstOrNull { it.id == chatId } ?: return
        val msg = chat.messages.getOrNull(messageIndex) ?: return
        val deckTitle = titleHint.ifBlank { chat.title }
        viewModelScope.launch {
            val out = withContext(Dispatchers.IO) {
                val pptxRes = GuruSlidesGenerator.createPptxFile(appCtx, deckTitle, msg.text)
                if (pptxRes.isFailure) return@withContext Result.failure<Triple<File, String, String?>>(pptxRes.exceptionOrNull()!!)
                val file = pptxRes.getOrThrow()
                val savedWhere = GuruPdfGenerator.saveFileToDownloads(
                    appCtx,
                    file,
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                ).getOrDefault(file.name)
                var cloudLink: String? = null
                if (GoogleCloudConnector.getState(appCtx).isOAuthConnected) {
                    val cloudRes = GoogleCloudConnector.uploadFileToDrive(
                        context = appCtx,
                        file = file,
                        mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        targetName = deckTitle,
                        convertToMimeType = "application/vnd.google-apps.presentation"
                    )
                    if (cloudRes.isSuccess) cloudLink = cloudRes.getOrThrow().webViewLink
                }
                Result.success(Triple(file, savedWhere, cloudLink))
            }
            if (out.isSuccess) {
                val (file, savedWhere, cloudLink) = out.getOrThrow()
                val latest = chats.firstOrNull { it.id == chatId }
                if (latest != null && messageIndex in latest.messages.indices) {
                    val updatedMsgs = latest.messages.toMutableList()
                    updatedMsgs[messageIndex] = updatedMsgs[messageIndex].copy(slidesFilePath = file.absolutePath)
                    updateAndPersistChats(
                        listOf(latest.copy(messages = updatedMsgs)) + chats.filterNot { it.id == chatId }
                    )
                }
                val note = if (cloudLink != null) "Created in Google Slides + saved to $savedWhere"
                else "Slides saved to $savedWhere"
                onDone(note, file, cloudLink)
            } else {
                onDone("Slides failed: ${out.exceptionOrNull()?.message}", null, null)
            }
        }
    }

    fun regenerateLastResponse(targetChat: GuruChat) {
        if (loading || readingDocument || processingImage) return
        val lastUserIdx = targetChat.messages.indexOfLast { it.isUser }
        if (lastUserIdx < 0) return

        val lastQuestion = targetChat.messages[lastUserIdx].text
        val hasDoc = !targetChat.messages[lastUserIdx].documentText.isNullOrBlank()
        val hasImg = targetChat.messages[lastUserIdx].allImagePaths.isNotEmpty()
        val isExplicitImageGen = !hasDoc && !hasImg &&
            GuruIntentRouter.isExplicitImageGenerationRequest(lastQuestion)

        val provider = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        val routeMode = chatRouteMode
        val lockedPersonaProviderId = if (routeMode == AiChatRouteMode.GOOGLE_DIRECT && !multiAiRaceEnabled) {
            resolveMatchingConnectedApiProviderId(selectedPersona)
        } else null
        val effectiveProvider = if (lockedPersonaProviderId != null) {
            allProviders().firstOrNull { it.id == lockedPersonaProviderId } ?: provider
        } else provider
        val providerConnected = isProviderSavedConnected(effectiveProvider.id)
        val wantsPdf = GuruIntentRouter.isPdfExportRequest(lastQuestion)
        val wantsSlides = GuruIntentRouter.isSlidesExportRequest(lastQuestion)
        val useDirectGoogleForChat = !isExplicitImageGen && !hasImg && (
            (routeMode == AiChatRouteMode.GOOGLE_DIRECT && lockedPersonaProviderId == null) ||
                (routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK && !providerConnected)
            )
        if (!isExplicitImageGen && !providerConnected && !useDirectGoogleForChat) {
            statusMessage = "Please add an API key in Settings (or switch mode to Built-in Free AI)."
            return
        }

        val apiKey = savedKeys[effectiveProvider.id].orEmpty()
        val model = savedModels[effectiveProvider.id].orEmpty().ifBlank { effectiveProvider.defaultModel }
        val customEndpoint = savedCustomUrl
        val tavilyKeyCopy = savedTavilyKey
        val geminiKeyCopy = savedKeys["gemini"].orEmpty()
        val openAiKeyCopy = savedKeys["openai"].orEmpty()
        val selectedEngine = when {
            hasReadyDedicatedImageKey() && (imageGenEngine == ImageGenEngine.AUTO || imageGenEngine == ImageGenEngine.DEDICATED_KEY) ->
                if (imageGenEngine == ImageGenEngine.DEDICATED_KEY) ImageGenEngine.DEDICATED_KEY else ImageGenEngine.AUTO
            else -> imageGenEngine
        }
        val shouldAutoWeb = autoWebSearchEnabled && GuruIntentRouter.shouldAutoWebSearch(lastQuestion, hasDoc, hasImg)
        val shouldAttachWebImages = autoWebImagesEnabled

        val conversation = targetChat.messages.take(lastUserIdx + 1)
        val trimmedChat = targetChat.copy(
            updatedAt = System.currentTimeMillis(),
            messages = conversation
        )
        updateAndPersistChats(listOf(trimmedChat) + chats.filterNot { it.id == targetChat.id })

        loading = true
        loadingStage = when {
            isExplicitImageGen -> "Generating AI image..."
            useDirectGoogleForChat -> "Regenerating reply..."
            shouldAutoWeb -> "Searching the web..."
            else -> "Thinking..."
        }
        statusMessage = ""
        val targetId = targetChat.id

        viewModelScope.launch {
            if (useDirectGoogleForChat) {
                val lastUserMsg = targetChat.messages[lastUserIdx]
                val directRes = executeDirectGoogleTurn(
                    conversation = conversation,
                    userQuestion = lastQuestion,
                    tavilyKey = tavilyKeyCopy,
                    titleHint = targetChat.title,
                    runLiveSearch = shouldAutoWeb,
                    fetchRealImages = shouldAttachWebImages,
                    wantsPdf = wantsPdf,
                    wantsSlides = wantsSlides,
                    docName = lastUserMsg.documentName,
                    docText = lastUserMsg.documentText
                )
                val latest = chats.firstOrNull { it.id == targetId }
                if (directRes.isSuccess && latest != null) {
                    val finalChat = latest.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latest.messages + directRes.getOrThrow().first
                    )
                    updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetId })
                    loading = false
                    loadingStage = "Thinking..."
                    return@launch
                }
                if (!providerConnected) {
                    statusMessage = directRes.exceptionOrNull()?.message ?: "Could not refresh reply right now."
                    loading = false
                    loadingStage = "Thinking..."
                    return@launch
                }
            }
            val outcome = if (isExplicitImageGen) {
                val nextAttempt = (lastImageAttemptByChat[targetId] ?: 1) + 1
                lastImageAttemptByChat[targetId] = nextAttempt
                val display = GuruIntentRouter.extractImageGenerationPrompt(lastQuestion)
                val upgraded = buildRefinedImagePrompt(display, "", nextAttempt)
                generateImageTurn(
                    rawQuestion = lastQuestion,
                    displayOverride = display,
                    precomputedEnginePrompt = upgraded,
                    preferredEngine = selectedEngine,
                    geminiApiKey = geminiKeyCopy,
                    openAiApiKey = openAiKeyCopy,
                    canTranslate = providerConnected && apiKey.isNotBlank(),
                    providerId = effectiveProvider.id,
                    providerApiKey = apiKey,
                    providerModel = model,
                    customEndpoint = customEndpoint
                )
            } else {
                executeEnrichedAiTurn(
                    targetChatId = targetId,
                    providerId = effectiveProvider.id,
                    apiKey = apiKey,
                    model = model,
                    customEndpoint = customEndpoint,
                    tavilyKey = tavilyKeyCopy,
                    geminiApiKey = geminiKeyCopy,
                    openAiApiKey = openAiKeyCopy,
                    preferredImageEngine = selectedEngine,
                    conversation = conversation,
                    userQuestion = lastQuestion,
                    titleHint = targetChat.title,
                    runAutoWeb = shouldAutoWeb,
                    fetchRealImages = shouldAttachWebImages,
                    wantsPdf = GuruIntentRouter.isPdfExportRequest(lastQuestion),
                    wantsSlides = GuruIntentRouter.isSlidesExportRequest(lastQuestion)
                )
            }
            val latestChat = chats.firstOrNull { it.id == targetId }
            if (outcome.isSuccess && latestChat != null) {
                val updated = latestChat.copy(
                    updatedAt = System.currentTimeMillis(),
                    messages = latestChat.messages + outcome.getOrThrow()
                )
                updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetId })
            } else if (outcome.isFailure) {
                val errMsg = outcome.exceptionOrNull()?.message ?: "Unknown error"
                var backedUp = false
                if (!isExplicitImageGen && !hasImg && routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK) {
                    val lastUserMsg = targetChat.messages[lastUserIdx]
                    val directRes = executeDirectGoogleTurn(
                        conversation = conversation,
                        userQuestion = lastQuestion,
                        tavilyKey = tavilyKeyCopy,
                        titleHint = targetChat.title,
                        runLiveSearch = shouldAutoWeb,
                        fetchRealImages = shouldAttachWebImages,
                        wantsPdf = wantsPdf,
                        wantsSlides = wantsSlides,
                        docName = lastUserMsg.documentName,
                        docText = lastUserMsg.documentText
                    )
                    val fresh = chats.firstOrNull { it.id == targetId }
                    if (directRes.isSuccess && fresh != null) {
                        val finalChat = fresh.copy(
                            updatedAt = System.currentTimeMillis(),
                            messages = fresh.messages + directRes.getOrThrow().first
                        )
                        updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetId })
                        backedUp = true
                    }
                }
                statusMessage = if (backedUp) {
                    "API key error — answered seamlessly via Direct backup."
                } else {
                    "Regenerate failed: $errMsg"
                }
            }
            loading = false
            loadingStage = "Thinking..."
        }
    }
}

@Composable
fun AiTutorPage(
    accent: Color,
    vm: AiTutorViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    var showProviderMenu by remember { mutableStateOf(false) }

    val oauthNonce = MainActivity.oauthCallbackNonce
    LaunchedEffect(oauthNonce) {
        if (GoogleCloudConnector.pendingOAuthCallbackUri != null) {
            vm.screen = "connectors"
        }
    }

    val sharedImgNonce = MainActivity.sharedImageNonce
    LaunchedEffect(sharedImgNonce) {
        val sharedUri = InAppAiPrefs.pendingSharedImageUri
        if (sharedUri != null) {
            InAppAiPrefs.pendingSharedImageUri = null
            vm.importSharedImageUri(sharedUri)
            Toast.makeText(context, "Image attached in AI Tutor chat!", Toast.LENGTH_SHORT).show()
        }
    }

    val sharedTxtNonce = MainActivity.sharedTextNonce
    LaunchedEffect(sharedTxtNonce) {
        val sharedTxt = InAppAiPrefs.pendingSharedText
        if (sharedTxt != null) {
            InAppAiPrefs.pendingSharedText = null
            vm.importSharedText(sharedTxt)
            Toast.makeText(context, "Text ready in AI Tutor chat!", Toast.LENGTH_SHORT).show()
        }
    }

    val uploadFileToDriveAction: (File, String, String) -> Unit = { file, mime, targetName ->
        uiScope.launch {
            Toast.makeText(context, "Uploading to Google Drive...", Toast.LENGTH_SHORT).show()
            val r = withContext(Dispatchers.IO) {
                GoogleCloudConnector.uploadFileToDrive(context, file, mime, targetName)
            }
            Toast.makeText(
                context,
                if (r.isSuccess) "Uploaded to Drive → Smart Focus AI/${r.getOrThrow().fileName}"
                else "Drive upload failed: ${r.exceptionOrNull()?.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val uploadRemoteImageToDriveAction: (GuruWebImage) -> Unit = { webImg ->
        uiScope.launch {
            Toast.makeText(context, "Saving image to Google Drive...", Toast.LENGTH_SHORT).show()
            val r = withContext(Dispatchers.IO) {
                val bytes = GuruImageGenerator.fetchImageBytes(webImg.imageUrl)
                    ?: return@withContext Result.failure<DriveUploadResult>(Exception("Could not download image"))
                val safe = sanitizeExportFileName(webImg.title, "Study_Diagram")
                GoogleCloudConnector.uploadBytesToDrive(
                    context = context,
                    bytes = bytes,
                    sourceMimeType = "image/jpeg",
                    targetName = "${safe}_${System.currentTimeMillis() % 10000}.jpg"
                )
            }
            Toast.makeText(
                context,
                if (r.isSuccess) "Saved to Drive → Smart Focus AI"
                else "Drive save failed: ${r.exceptionOrNull()?.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    var showApiKeys by remember { mutableStateOf(false) }
    var showTavilyKey by remember { mutableStateOf(false) }
    var showImageApiKey by remember { mutableStateOf(false) }
    var expandAllProviders by remember { mutableStateOf(false) }
    var chatToDelete by remember { mutableStateOf<GuruChat?>(null) }
    var showAttachmentMenu by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) vm.attachCameraBitmap(bitmap)
    }

    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_CHAT_ATTACHED_IMAGES)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) vm.attachGalleryUris(uris)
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

    val tutorConsentPrefs = remember {
        context.getSharedPreferences(FocusSchedulePrefs.PREFS, Context.MODE_PRIVATE)
    }
    var aiTutorNoticeSeen by remember {
        mutableStateOf(AppConsentPrefs.hasSeenAiTutorNotice(tutorConsentPrefs))
    }
    var aiTutorApiGuideSeen by remember {
        mutableStateOf(AppConsentPrefs.hasSeenAiTutorApiGuide(tutorConsentPrefs))
    }

    if (!aiTutorNoticeSeen) {
        AiTutorFirstLaunchNoticeScreen(
            accent = accent,
            onContinue = {
                AppConsentPrefs.markAiTutorNoticeSeen(tutorConsentPrefs)
                aiTutorNoticeSeen = true
            },
            onConnectApiKey = {
                AppConsentPrefs.markAiTutorNoticeSeen(tutorConsentPrefs)
                aiTutorNoticeSeen = true
            }
        )
        return
    }

    if (!aiTutorApiGuideSeen) {
        AiTutorApiRecommendationScreen(
            accent = accent,
            onOpenKeyWebsite = { url -> openExternalUrl(url) },
            onAddKeyInSettings = {
                AppConsentPrefs.markAiTutorApiGuideSeen(tutorConsentPrefs)
                aiTutorApiGuideSeen = true
                expandAllProviders = true
                vm.statusMessage = ""
                vm.tavilyStatusMessage = ""
                vm.screen = "settings"
            },
            onContinueWithoutKey = {
                AppConsentPrefs.markAiTutorApiGuideSeen(tutorConsentPrefs)
                aiTutorApiGuideSeen = true
            }
        )
        return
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
                        "connectors" -> "Connectors & Cloud"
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
                var dashboardPrompt by remember { mutableStateOf("") }
                val activeEngineLabel = when (vm.chatRouteMode) {
                    AiChatRouteMode.GOOGLE_DIRECT -> if (vm.multiAiRaceEnabled) {
                        "Multi-AI Fast Race · In-App"
                    } else {
                        val (persona, label) = vm.resolveActivePersonaAndLabel()
                        val hasOfficialKey = vm.resolveMatchingConnectedApiProviderId(persona) != null
                        val name = label ?: "Google Direct"
                        if (hasOfficialKey) "Only $name · Official API" else "Only $name · Free In-App"
                    }
                    AiChatRouteMode.API_WITH_DIRECT_FALLBACK,
                    AiChatRouteMode.API_ONLY -> {
                        if (availableProviders.isNotEmpty()) {
                            "API Key: ${activeProvider.name}"
                        } else {
                            "Built-in Free AI Ready (No Key)"
                        }
                    }
                }
                val launchDashboardQuestion: () -> Unit = {
                    val q = dashboardPrompt.trim()
                    if (q.isNotEmpty()) {
                        dashboardPrompt = ""
                        vm.createNewChat(initialInput = q)
                        vm.sendMessage()
                    } else {
                        vm.createNewChat()
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 22.dp)
                ) {
                    // 1) Original Botanical Studio Hero Command Card with instant keyless status & inline "Ask anything…" bar
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(FocusPalette.BotanicalHeroBrush)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(13.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(FocusPalette.Marigold),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = FocusPalette.Ink,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "AI Study Tutor",
                                                color = Color.White,
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                letterSpacing = (-0.4).sp
                                            )
                                            Surface(
                                                color = FocusPalette.Marigold.copy(alpha = 0.22f),
                                                shape = RoundedCornerShape(99.dp),
                                                border = BorderStroke(1.dp, FocusPalette.Marigold.copy(alpha = 0.55f))
                                            ) {
                                                Text(
                                                    text = "IN-APP",
                                                    color = FocusPalette.Marigold,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.5.dp)
                                                    .background(FocusPalette.MintGlow, CircleShape)
                                            )
                                            Text(
                                                text = activeEngineLabel,
                                                color = FocusPalette.CoralMutedText,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            vm.refreshConnectorState()
                                            vm.statusMessage = ""
                                            vm.screen = "connectors"
                                        },
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.16f))
                                    ) {
                                        Icon(
                                            Icons.Default.Extension,
                                            contentDescription = "Connectors",
                                            tint = if (vm.isGoogleDriveConnected) FocusPalette.Marigold else Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    IconButton(
                                        onClick = {
                                            expandAllProviders = false
                                            vm.statusMessage = ""
                                            vm.tavilyStatusMessage = ""
                                            vm.screen = "settings"
                                        },
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.16f))
                                    ) {
                                        Icon(
                                            Icons.Default.Settings,
                                            contentDescription = "API Settings",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Inline instant ask bar (jumps straight into chat & answers fast)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = dashboardPrompt,
                                        onValueChange = { dashboardPrompt = it },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        shape = RoundedCornerShape(99.dp),
                                        placeholder = {
                                            Text(
                                                text = "Ask anything — zero API key...",
                                                fontSize = 13.sp,
                                                color = FocusPalette.TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(onSend = { launchDashboardQuestion() }),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = FocusPalette.Ink,
                                            unfocusedTextColor = FocusPalette.Ink,
                                            focusedContainerColor = FocusPalette.Card,
                                            unfocusedContainerColor = FocusPalette.Card,
                                            focusedBorderColor = FocusPalette.Ink,
                                            unfocusedBorderColor = Color.Transparent,
                                            cursorColor = FocusPalette.Coral
                                        )
                                    )
                                    Surface(
                                        color = FocusPalette.Marigold,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clickable { launchDashboardQuestion() }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (dashboardPrompt.isNotBlank()) Icons.AutoMirrored.Filled.Send else Icons.Default.Add,
                                                contentDescription = if (dashboardPrompt.isNotBlank()) "Ask AI" else "New Chat",
                                                tint = FocusPalette.Ink,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                    }
                                }

                                // Quick 1-tap starter prompt pills
                                val starters = listOf(
                                    "Solve formula" to "Solve this problem step-by-step with clean formulas: ",
                                    "Explain simply" to "Explain this topic in simple, clean bullet points: ",
                                    "Revision notes" to "Make short, bold, exam-ready revision notes on: ",
                                    "5 MCQs quiz" to "Create 5 practice MCQs with answers and brief explanations on: ",
                                    "Generate image" to "Generate a clean educational diagram of: "
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    starters.forEach { (chipLabel, promptText) ->
                                        Surface(
                                            color = Color.White.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(99.dp),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                            modifier = Modifier.clickable {
                                                vm.createNewChat(initialInput = promptText)
                                            }
                                        ) {
                                            Text(
                                                text = chipLabel,
                                                color = Color.White,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2) Genspark-style "Choose Your AI" Multi-AI Selector Card
                    item {
                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.34f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                FocusPalette.Cyan.copy(alpha = 0.08f),
                                                FocusPalette.Surface
                                            )
                                        )
                                    )
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = FocusPalette.Cyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "AI Engine Selector",
                                            color = FocusPalette.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = "Pick your in-app AI style or race fast free models",
                                            color = FocusPalette.TextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Pill 1: Auto Multi-AI Race (DEFAULT fastest in-chat!)
                                    val isAutoRace = vm.chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT && vm.multiAiRaceEnabled
                                    Surface(
                                        color = if (isAutoRace) FocusPalette.Ink else FocusPalette.Card,
                                        shape = RoundedCornerShape(99.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isAutoRace) FocusPalette.Ink else FocusPalette.Border
                                        ),
                                        modifier = Modifier.clickable {
                                            vm.selectSinglePersona(AiPersonaStyle.AUTO_BALANCED)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (isAutoRace) {
                                                Icon(Icons.Default.Check, null, tint = FocusPalette.Marigold, modifier = Modifier.size(13.dp))
                                            }
                                            Text(
                                                text = "Multi-AI Race",
                                                color = if (isAutoRace) Color.White else FocusPalette.TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    // Pill 2: Google Direct (single in-chat grounded flow)
                                    val isGoogleDirectOnly = vm.chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT &&
                                        !vm.multiAiRaceEnabled &&
                                        vm.selectedPersona == AiPersonaStyle.GOOGLE_DIRECT
                                    Surface(
                                        color = if (isGoogleDirectOnly) FocusPalette.Ink else FocusPalette.Card,
                                        shape = RoundedCornerShape(99.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isGoogleDirectOnly) FocusPalette.Ink else FocusPalette.Border
                                        ),
                                        modifier = Modifier.clickable {
                                            vm.selectSinglePersona(AiPersonaStyle.GOOGLE_DIRECT)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (isGoogleDirectOnly) Icons.Default.Check else Icons.Default.Language,
                                                null,
                                                tint = if (isGoogleDirectOnly) FocusPalette.Marigold else FocusPalette.Emerald,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Google Direct",
                                                color = if (isGoogleDirectOnly) Color.White else FocusPalette.TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    // Pill 3: Only Gemini (official API if key saved, else Gemini personality in-chat)
                                    val isGeminiLocked = vm.chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT &&
                                        !vm.multiAiRaceEnabled &&
                                        vm.selectedPersona == AiPersonaStyle.GEMINI
                                    Surface(
                                        color = if (isGeminiLocked) FocusPalette.Ink else FocusPalette.Card,
                                        shape = RoundedCornerShape(99.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isGeminiLocked) FocusPalette.Ink else FocusPalette.Border
                                        ),
                                        modifier = Modifier.clickable {
                                            vm.selectSinglePersona(AiPersonaStyle.GEMINI)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (isGeminiLocked) Icons.Default.Check else Icons.Default.AutoAwesome,
                                                null,
                                                tint = if (isGeminiLocked) FocusPalette.Marigold else FocusPalette.Blue,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Gemini",
                                                color = if (isGeminiLocked) Color.White else FocusPalette.TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = if (isGeminiLocked) FontWeight.Bold else FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    // Pill 4: Only ChatGPT (official API if key saved, else ChatGPT personality in-chat)
                                    val isChatGptLocked = vm.chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT &&
                                        !vm.multiAiRaceEnabled &&
                                        vm.selectedPersona == AiPersonaStyle.CHATGPT
                                    Surface(
                                        color = if (isChatGptLocked) FocusPalette.Ink else FocusPalette.Card,
                                        shape = RoundedCornerShape(99.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isChatGptLocked) FocusPalette.Ink else FocusPalette.Border
                                        ),
                                        modifier = Modifier.clickable {
                                            vm.selectSinglePersona(AiPersonaStyle.CHATGPT)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (isChatGptLocked) Icons.Default.Check else Icons.Default.AutoAwesome,
                                                null,
                                                tint = if (isChatGptLocked) FocusPalette.Marigold else FocusPalette.Violet,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "ChatGPT",
                                                color = if (isChatGptLocked) Color.White else FocusPalette.TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = if (isChatGptLocked) FontWeight.Bold else FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    // Optional BYOK API Key pill
                                    val isApiKey = vm.chatRouteMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK ||
                                        vm.chatRouteMode == AiChatRouteMode.API_ONLY
                                    Surface(
                                        color = if (isApiKey) FocusPalette.Ink else FocusPalette.Card,
                                        shape = RoundedCornerShape(99.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isApiKey) FocusPalette.Ink else FocusPalette.Border
                                        ),
                                        modifier = Modifier.clickable {
                                            if (availableProviders.isNotEmpty()) {
                                                vm.updateChatRouteMode(AiChatRouteMode.API_WITH_DIRECT_FALLBACK)
                                            } else {
                                                expandAllProviders = false
                                                vm.screen = "settings"
                                            }
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (isApiKey) Icons.Default.Check else Icons.Default.Key,
                                                null,
                                                tint = if (isApiKey) FocusPalette.Marigold else FocusPalette.Amber,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = if (availableProviders.isNotEmpty()) activeProvider.name else "API Key",
                                                color = if (isApiKey) Color.White else FocusPalette.TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }

                                val selectorFootNote = when (vm.chatRouteMode) {
                                    AiChatRouteMode.GOOGLE_DIRECT -> if (vm.multiAiRaceEnabled) {
                                        "100% in-app · races parallel free models with live Google grounding for sharp Hinglish/Hindi/English answers."
                                    } else {
                                        val (p, label) = vm.resolveActivePersonaAndLabel()
                                        val hasKey = vm.resolveMatchingConnectedApiProviderId(p) != null
                                        val nm = label ?: "Google Direct"
                                        if (hasKey) {
                                            "Locked strictly to $nm (Official API connected) — clear, direct answers inside chat."
                                        } else {
                                            "Locked strictly to $nm style inside chat. Add a free Groq / OpenRouter / Gemini key in Settings for photos, PDFs & best depth."
                                        }
                                    }
                                    AiChatRouteMode.API_WITH_DIRECT_FALLBACK,
                                    AiChatRouteMode.API_ONLY ->
                                        "Using your encrypted personal API key directly inside chat (best clarity for images, PDFs & study doubts)."
                                }
                                Text(
                                    text = selectorFootNote,
                                    color = FocusPalette.TextMuted,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }

                    // 3) Dedicated Live Feature Toggle Boxes (No-Tavily Web Search + Speed Race Engine)
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Box A: Free Live Google Web Search (No Tavily key required)
                            val webOn = vm.autoWebSearchEnabled
                            Surface(
                                color = FocusPalette.Surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (webOn) FocusPalette.Emerald.copy(alpha = 0.45f) else FocusPalette.Border
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { vm.toggleAutoWebSearch(!webOn) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Icon(
                                            Icons.Default.Language,
                                            contentDescription = null,
                                            tint = if (webOn) FocusPalette.Emerald else FocusPalette.TextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Surface(
                                            color = if (webOn) FocusPalette.Emerald.copy(alpha = 0.18f) else FocusPalette.Card,
                                            shape = RoundedCornerShape(99.dp)
                                        ) {
                                            Text(
                                                text = if (webOn) "ON" else "OFF",
                                                color = if (webOn) FocusPalette.Emerald else FocusPalette.TextMuted,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Google Web Grounding",
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (vm.savedTavilyKey.isNotBlank()) {
                                            "Tavily + Google active"
                                        } else {
                                            "Free · No Tavily key"
                                        },
                                        color = FocusPalette.TextMuted,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Box B: Multi-AI Speed Race & Live Latency
                            val raceOn = vm.multiAiRaceEnabled
                            val latencySummary = if (vm.lastRaceLatencyMs > 0L) {
                                val sec = String.format(java.util.Locale.US, "%.1fs", vm.lastRaceLatencyMs / 1000.0)
                                "Last: $sec · fastest won"
                            } else {
                                "No-open · in-chat replies"
                            }
                            Surface(
                                color = FocusPalette.Surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (raceOn) FocusPalette.Cyan.copy(alpha = 0.45f) else FocusPalette.Border
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { vm.updateMultiAiRaceEnabled(!raceOn) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = if (raceOn) FocusPalette.Cyan else FocusPalette.TextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Surface(
                                            color = if (raceOn) FocusPalette.Cyan.copy(alpha = 0.18f) else FocusPalette.Card,
                                            shape = RoundedCornerShape(99.dp)
                                        ) {
                                            Text(
                                                text = if (raceOn) "RACE" else "SINGLE",
                                                color = if (raceOn) FocusPalette.Cyan else FocusPalette.TextMuted,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Speed & First-Reply",
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = latencySummary,
                                        color = FocusPalette.TextMuted,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // 4) Core Workspace 2x2 Editorial Grid + Dedicated Connectors Card
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TutorFeatureCard(
                                    title = "Chat with AI",
                                    subtitle = "Doubts, PDF, slides & images",
                                    icon = Icons.AutoMirrored.Filled.Send,
                                    gradientColors = listOf(FocusPalette.Ink, Color(0xFF23201E)),
                                    borderColor = FocusPalette.Ink,
                                    iconBg = FocusPalette.Coral,
                                    isDarkCard = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.statusMessage = ""
                                        vm.screen = "chat"
                                    }
                                )
                                TutorFeatureCard(
                                    title = "Web Search",
                                    subtitle = "Free Google · No key",
                                    icon = Icons.Default.Search,
                                    gradientColors = listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                                    borderColor = FocusPalette.Border,
                                    iconBg = FocusPalette.Violet,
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
                                    gradientColors = listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                                    borderColor = FocusPalette.Border,
                                    iconBg = FocusPalette.Coral,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.statusMessage = ""
                                        vm.screen = "documents"
                                    }
                                )
                                TutorFeatureCard(
                                    title = "API Settings",
                                    subtitle = "Optional BYOK keys",
                                    icon = Icons.Default.Settings,
                                    gradientColors = listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                                    borderColor = FocusPalette.Border,
                                    iconBg = FocusPalette.Emerald,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        expandAllProviders = false
                                        vm.statusMessage = ""
                                        vm.screen = "settings"
                                    }
                                )
                            }

                            TutorFeatureCard(
                                title = "Connectors",
                                subtitle = if (vm.isGoogleDriveConnected) {
                                    vm.googleAccountEmail.ifBlank { "15 GB Google Drive Connected" }
                                } else {
                                    "15 GB Google Drive, Keep, Slides & AI Apps"
                                },
                                icon = Icons.Default.Extension,
                                gradientColors = listOf(FocusPalette.Card, FocusPalette.Card),
                                borderColor = FocusPalette.Border,
                                iconBg = FocusPalette.Coral,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    vm.refreshConnectorState()
                                    vm.statusMessage = ""
                                    vm.screen = "connectors"
                                }
                            )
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
                                        label = "Live Search: Tavily + Google Active",
                                        dotColor = FocusPalette.Emerald
                                    )
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        StatusBadgePill(
                                            label = "Free Google + Wiki + DDG · Active",
                                            dotColor = FocusPalette.Emerald
                                        )
                                        Text(
                                            text = "Optional Tavily",
                                            color = FocusPalette.TextMuted,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clickable {
                                                    vm.tavilyStatusMessage = ""
                                                    vm.screen = "settings"
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                // 1-tap quick study search chips
                                val quickTopics = listOf(
                                    "ISRO latest mission",
                                    "Photosynthesis steps",
                                    "Newton laws of motion",
                                    "JEE physics formulas",
                                    "Indian Constitution articles"
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    quickTopics.forEach { topic ->
                                        Surface(
                                            color = FocusPalette.Card,
                                            shape = RoundedCornerShape(99.dp),
                                            border = BorderStroke(1.dp, FocusPalette.BorderStrong),
                                            modifier = Modifier.clickable {
                                                vm.webQuery = topic
                                                vm.performWebSearch(topic)
                                            }
                                        ) {
                                            Text(
                                                text = topic,
                                                color = FocusPalette.TextSecondary,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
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

                    if (vm.webImages.isNotEmpty()) {
                        item {
                            WebImageCarousel(
                                images = vm.webImages,
                                isDriveConnected = vm.isGoogleDriveConnected,
                                onUploadRemoteToDrive = uploadRemoteImageToDriveAction
                            )
                        }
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
                                Text(itemResult.title, color = FocusPalette.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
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
                var confirmRemoveImageApi by remember { mutableStateOf(false) }

                if (confirmRemoveImageApi) {
                    AlertDialog(
                        onDismissRequest = { confirmRemoveImageApi = false },
                        containerColor = FocusPalette.Surface,
                        title = {
                            Text(
                                "Remove Image API Key?",
                                color = FocusPalette.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Text(
                                text = "Image generation will switch back to built-in free keyless engines (and saved Gemini/OpenAI backup if connected).",
                                color = FocusPalette.TextSecondary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    vm.removeImageApiKey()
                                    confirmRemoveImageApi = false
                                    Toast.makeText(context, "Image API key removed", Toast.LENGTH_SHORT).show()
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
                            TextButton(onClick = { confirmRemoveImageApi = false }) {
                                Text("Cancel", color = FocusPalette.TextMuted)
                            }
                        }
                    )
                }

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
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            FocusPalette.Cyan.copy(alpha = 0.14f),
                                            accent.copy(alpha = 0.08f),
                                            FocusPalette.Surface
                                        )
                                    )
                                )
                                .border(
                                    width = 1.dp,
                                    brush = FocusPalette.glassBorder(FocusPalette.Cyan, topAlpha = 0.45f, bottomAlpha = 0.10f),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .padding(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Suggested: Groq · OpenRouter · Gemini",
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "View Guide",
                                        color = FocusPalette.Cyan,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { aiTutorApiGuideSeen = false }
                                    )
                                }
                                Text(
                                    text = "Use any one free API key for fast, accurate answers & image/PDF reading. Without a key, replies may be missing or inaccurate.\nसही और अच्छे जवाब के लिए Groq, OpenRouter या Gemini की API Key लगाएँ।",
                                    color = FocusPalette.TextSecondary,
                                    fontSize = 11.2.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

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
                                        color = FocusPalette.TextPrimary,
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
                                                color = FocusPalette.TextPrimary,
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.ExtraBold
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
                                            color = if (isSelected) FocusPalette.TextPrimary else FocusPalette.TextSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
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

                    // Dedicated Free Image Generation API Key Box (auto-detects provider & picks best model automatically)
                    item {
                        val hasImageKeySaved = vm.hasReadyDedicatedImageKey()
                        val previewCfg = GuruImageGenerator.parseDedicatedImageApiConfig(
                            rawKey = vm.draftImageApiKey.ifBlank { vm.savedImageApiKey },
                            rawAccountId = vm.draftImageAccountId.ifBlank { vm.savedImageAccountId }
                        )
                        val showCloudflareAccountField = previewCfg == null || (
                            previewCfg.provider == DedicatedImageProvider.CLOUDFLARE &&
                                !vm.draftImageApiKey.contains(":")
                            )
                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(
                                1.dp,
                                if (hasImageKeySaved) FocusPalette.Emerald.copy(alpha = 0.45f) else FocusPalette.Violet.copy(alpha = 0.42f)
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
                                            "AI Image Generation",
                                            color = FocusPalette.TextPrimary,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Surface(
                                            color = if (hasImageKeySaved) FocusPalette.Emerald.copy(alpha = 0.16f) else FocusPalette.Card,
                                            shape = RoundedCornerShape(99.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (hasImageKeySaved) FocusPalette.Emerald.copy(alpha = 0.5f) else FocusPalette.Border
                                            )
                                        ) {
                                            Text(
                                                text = if (hasImageKeySaved) "Saved" else "Best Free",
                                                color = if (hasImageKeySaved) FocusPalette.Emerald else FocusPalette.Violet,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "Add a free Cloudflare Workers AI key (~170 free HD FLUX images/day, no credit card, resets daily). You can also paste a Pollinations (sk_...) or Hugging Face (hf_...) key — the app automatically selects the best model for your key!\nसबसे बढ़िया फ़्री इमेज API: Cloudflare Workers AI (~170 HD फ़ोटो/दिन फ़्री, बिना कार्ड)। चाहें तो Pollinations (sk_) या Hugging Face (hf_) की API key भी डाल सकते हैं — बेस्ट मॉडल अपने-आप चुना जाएगा।",
                                    color = FocusPalette.TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )

                                // Primary direct link to get the best free daily Image Generation API key (Cloudflare Workers AI)
                                OutlinedButton(
                                    onClick = { openExternalUrl(GuruImageGenerator.RECOMMENDED_FREE_IMAGE_URL) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = FocusPalette.Violet.copy(alpha = 0.12f)
                                    ),
                                    border = BorderStroke(1.dp, FocusPalette.Violet.copy(alpha = 0.60f))
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FocusPalette.Violet, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = "Get Free Cloudflare Workers AI Key",
                                        color = FocusPalette.Violet,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Quick optional single-key alternative links
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { openExternalUrl(GuruImageGenerator.POLLINATIONS_KEY_URL) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, FocusPalette.BorderStrong)
                                    ) {
                                        Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FocusPalette.TextSecondary, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Pollinations (sk_)", color = FocusPalette.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = { openExternalUrl(GuruImageGenerator.HUGGINGFACE_KEY_URL) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, FocusPalette.BorderStrong)
                                    ) {
                                        Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FocusPalette.TextSecondary, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Hugging Face (hf_)", color = FocusPalette.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                // Read-only Auto Best Model chip (always selected automatically!)
                                val autoProvider = previewCfg?.provider ?: DedicatedImageProvider.CLOUDFLARE
                                Surface(
                                    color = FocusPalette.Card,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, FocusPalette.Border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = FocusPalette.Emerald,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Auto Model (${autoProvider.displayName}): ${autoProvider.autoModelSummary}",
                                            color = FocusPalette.TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp
                                        )
                                    }
                                }

                                if (vm.imageApiStatusMessage.isNotBlank()) {
                                    val iOk = vm.imageApiStatusMessage.startsWith("Saved")
                                    val iRem = vm.imageApiStatusMessage.startsWith("Removed")
                                    val iColor = when {
                                        iOk -> FocusPalette.Emerald
                                        iRem -> FocusPalette.Amber
                                        else -> FocusPalette.Rose
                                    }
                                    Surface(
                                        color = iColor.copy(alpha = 0.13f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, iColor.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = vm.imageApiStatusMessage,
                                            color = iColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(
                                        "Image API Key (Cloudflare Workers AI / Pollinations / Hugging Face)",
                                        color = FocusPalette.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    OutlinedTextField(
                                        value = vm.draftImageApiKey,
                                        onValueChange = {
                                            vm.draftImageApiKey = it
                                            vm.imageApiStatusMessage = ""
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        placeholder = { Text("API Token (or accountId:token / sk_ / hf_)", fontSize = 12.5.sp) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        visualTransformation = if (showImageApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        val clip = readClipboardPlainText(context)
                                                        if (!clip.isNullOrBlank()) {
                                                            vm.draftImageApiKey = normalizeSecretKey(clip)
                                                            vm.imageApiStatusMessage = ""
                                                            Toast.makeText(context, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                        }
                                                    },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.ContentPaste,
                                                        contentDescription = "Paste Image API key",
                                                        tint = FocusPalette.Violet,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { showImageApiKey = !showImageApiKey },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(
                                                        if (showImageApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = "Toggle Image API key visibility",
                                                        tint = FocusPalette.TextMuted,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        },
                                        colors = tutorTextFieldColors()
                                    )
                                }

                                if (showCloudflareAccountField) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            "Cloudflare Account ID (Workers AI → Use REST API)",
                                            color = FocusPalette.TextSecondary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        OutlinedTextField(
                                            value = vm.draftImageAccountId,
                                            onValueChange = {
                                                vm.draftImageAccountId = it
                                                vm.imageApiStatusMessage = ""
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            placeholder = { Text("Only needed for Cloudflare API Token", fontSize = 12.5.sp) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            trailingIcon = {
                                                IconButton(
                                                    onClick = {
                                                        val clip = readClipboardPlainText(context)
                                                        if (!clip.isNullOrBlank()) {
                                                            vm.draftImageAccountId = normalizeSecretKey(clip)
                                                            vm.imageApiStatusMessage = ""
                                                            Toast.makeText(context, "Pasted Account ID", Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                        }
                                                    },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.ContentPaste,
                                                        contentDescription = "Paste Cloudflare Account ID",
                                                        tint = FocusPalette.Violet,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            },
                                            colors = tutorTextFieldColors()
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { vm.saveImageApiKey(showFeedback = true) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = FocusPalette.Violet,
                                            contentColor = Color.White
                                        )
                                    ) {
                                        Text("Save Image Key", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                    if (hasImageKeySaved || vm.draftImageApiKey.isNotBlank() || vm.draftImageAccountId.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                if (hasImageKeySaved) {
                                                    confirmRemoveImageApi = true
                                                } else {
                                                    vm.draftImageApiKey = ""
                                                    vm.draftImageAccountId = ""
                                                    vm.imageApiStatusMessage = ""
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
                                                text = if (hasImageKeySaved) "Remove Key" else "Clear",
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
                                            color = FocusPalette.TextPrimary,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.ExtraBold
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
                                            containerColor = FocusPalette.Coral,
                                            contentColor = FocusPalette.Ink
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
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                vm.refreshConnectorState()
                                vm.screen = "connectors"
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(13.dp),
                            border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Default.Extension, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Connectors (15 GB Drive, Keep, Slides)", color = FocusPalette.Cyan, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            "connectors" -> {
                GuruConnectorsScreen(
                    vm = vm,
                    onOpenSettings = {
                        vm.tavilyStatusMessage = ""
                        vm.statusMessage = ""
                        vm.screen = "settings"
                    }
                )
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
                                vm.refreshConnectorState()
                                vm.statusMessage = ""
                                vm.screen = "connectors"
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Default.Extension,
                                contentDescription = "Connectors",
                                tint = if (vm.isGoogleDriveConnected) FocusPalette.Emerald else FocusPalette.Cyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                expandAllProviders = false
                                vm.tavilyStatusMessage = ""
                                vm.statusMessage = ""
                                vm.screen = "settings"
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "API Settings", tint = FocusPalette.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                        if (currentChat != null) {
                            IconButton(onClick = { chatToDelete = currentChat }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Chat", tint = FocusPalette.Rose, modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = { vm.createNewChat() }, modifier = Modifier.size(34.dp)) {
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
                                            .background(FocusPalette.Coral, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = FocusPalette.Ink, modifier = Modifier.size(26.dp))
                                    }
                                    Text(
                                        text = "What are we studying today?",
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 21.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "Answers, math formulas, real web diagrams, auto image generation (any language) & PDF notes.",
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
                                                        Text(title, color = FocusPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                                        isDriveConnected = vm.isGoogleDriveConnected,
                                        onCopy = {
                                            val cleanCopy = GuruMathAndMarkdown.toCleanPlainText(message.text)
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("AI Response", cleanCopy))
                                            Toast.makeText(context, "Copied clean answer", Toast.LENGTH_SHORT).show()
                                        },
                                        onExportPdf = {
                                            Toast.makeText(context, "Creating PDF...", Toast.LENGTH_SHORT).show()
                                            val hint = currentChat.messages.getOrNull((index - 1).coerceAtLeast(0))
                                                ?.takeIf { it.isUser }?.text?.take(48).orEmpty()
                                            vm.attachPdfToMessage(currentChat.id, index, hint) { info ->
                                                Toast.makeText(context, info, Toast.LENGTH_LONG).show()
                                            }
                                        },
                                        onExportSlides = {
                                            Toast.makeText(context, "Creating Google Slides deck...", Toast.LENGTH_SHORT).show()
                                            val hint = currentChat.messages.getOrNull((index - 1).coerceAtLeast(0))
                                                ?.takeIf { it.isUser }?.text?.take(48).orEmpty()
                                            vm.attachSlidesToMessage(currentChat.id, index, hint) { info, file, cloudLink ->
                                                Toast.makeText(context, info, Toast.LENGTH_LONG).show()
                                                if (!cloudLink.isNullOrBlank()) {
                                                    openExternalWebUrlSafe(context, cloudLink)
                                                } else if (file != null) {
                                                    GuruPdfGenerator.openFileExternally(
                                                        context,
                                                        file,
                                                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                                        targetPackage = if (GoogleCloudConnector.isPackageInstalled(context, GoogleCloudConnector.PKG_GOOGLE_SLIDES)) {
                                                            GoogleCloudConnector.PKG_GOOGLE_SLIDES
                                                        } else null
                                                    )
                                                }
                                            }
                                        },
                                        onSendToKeep = {
                                            val hint = currentChat.messages.getOrNull((index - 1).coerceAtLeast(0))
                                                ?.takeIf { it.isUser }?.text?.take(60)
                                                ?: currentChat.title
                                            val ok = GoogleCloudConnector.sendNoteToGoogleKeep(context, hint, message.text)
                                            if (!ok) {
                                                Toast.makeText(context, "Could not open Google Keep / Notes", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onSaveToDrive = {
                                            val hint = currentChat.messages.getOrNull((index - 1).coerceAtLeast(0))
                                                ?.takeIf { it.isUser }?.text?.take(52)
                                                ?: currentChat.title
                                            if (vm.isGoogleDriveConnected) {
                                                uiScope.launch {
                                                    Toast.makeText(context, "Saving Google Doc to your 15 GB Drive...", Toast.LENGTH_SHORT).show()
                                                    val r = withContext(Dispatchers.IO) {
                                                        GoogleCloudConnector.saveNoteAsGoogleDoc(context, hint, message.text)
                                                    }
                                                    Toast.makeText(
                                                        context,
                                                        if (r.isSuccess) "Saved to Drive → Smart Focus AI"
                                                        else "Drive save failed: ${r.exceptionOrNull()?.message}",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            } else {
                                                vm.refreshConnectorState()
                                                vm.screen = "connectors"
                                                Toast.makeText(context, "Connect Google Drive (15 GB) here", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onUploadFileToDrive = uploadFileToDriveAction,
                                        onUploadRemoteImageToDrive = uploadRemoteImageToDriveAction,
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
                            item { LoadingPill(vm.loadingStage, accent) }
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

                    val pendingImgs = vm.selectedImagePaths
                    if (pendingImgs.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(FocusPalette.Card, RoundedCornerShape(14.dp))
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (pendingImgs.size == 1) {
                                        "1 image attached (max $MAX_CHAT_ATTACHED_IMAGES)"
                                    } else {
                                        "${pendingImgs.size} images attached (max $MAX_CHAT_ATTACHED_IMAGES)"
                                    },
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (pendingImgs.size < MAX_CHAT_ATTACHED_IMAGES) {
                                    TextButton(
                                        onClick = {
                                            MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                            FocusSessionStore.markAllowedExternalLaunch()
                                            photoLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(26.dp)
                                    ) {
                                        Text("+ Add", color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                TextButton(
                                    onClick = { vm.clearPendingImage(deleteIfUnused = true) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Text(
                                        text = if (pendingImgs.size == 1) "Remove" else "Clear all",
                                        color = FocusPalette.Rose,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                pendingImgs.forEachIndexed { idx, imgPath ->
                                    Box(modifier = Modifier.size(56.dp)) {
                                        AsyncChatThumbnail(
                                            path = imgPath,
                                            maxDimPx = 180,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(2.dp)
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.78f))
                                                .clickable { vm.removePendingImageAt(idx, deleteIfUnused = true) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Remove image",
                                                tint = Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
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

                    val hasPrevAiReply = currentChat?.messages?.any { !it.isUser && it.text.isNotBlank() } == true
                    val canSend = !vm.loading && !vm.readingDocument && !vm.processingImage && (
                        vm.messageInput.isNotBlank() ||
                            vm.selectedImagePaths.isNotEmpty() ||
                            !vm.selectedDocumentText.isNullOrBlank() ||
                            (vm.createPdfMode && hasPrevAiReply)
                        )

                    // Compact quick-controls strip inside chat (In-App AI / API Key switcher + Auto Web + Web Photos + PDF)
                    var showRouteMenu by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val routeMode = vm.chatRouteMode
                        val isGoogleDirect = routeMode == AiChatRouteMode.GOOGLE_DIRECT
                        val isAutoBackup = routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK
                        val isHighlighted = isGoogleDirect || isAutoBackup
                        val chipColor = when (routeMode) {
                            AiChatRouteMode.GOOGLE_DIRECT -> FocusPalette.Emerald
                            AiChatRouteMode.API_WITH_DIRECT_FALLBACK -> FocusPalette.Cyan
                            AiChatRouteMode.API_ONLY -> FocusPalette.TextMuted
                        }
                        val (_, personaLabel) = vm.resolveActivePersonaAndLabel()
                        val routeChipText = when (routeMode) {
                            AiChatRouteMode.GOOGLE_DIRECT ->
                                if (vm.multiAiRaceEnabled) "Free · Auto" else "AI · ${personaLabel ?: "Google"}"
                            AiChatRouteMode.API_WITH_DIRECT_FALLBACK -> "Auto · API+Free"
                            AiChatRouteMode.API_ONLY -> "API Key"
                        }
                        Box {
                            Surface(
                                color = if (isHighlighted) chipColor.copy(alpha = 0.14f) else FocusPalette.Surface,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isHighlighted) chipColor.copy(alpha = 0.65f) else FocusPalette.Border
                                ),
                                modifier = Modifier.clickable {
                                    showRouteMenu = true
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = when (routeMode) {
                                            AiChatRouteMode.GOOGLE_DIRECT -> Icons.Default.AutoAwesome
                                            else -> Icons.Default.Key
                                        },
                                        contentDescription = null,
                                        tint = chipColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = routeChipText,
                                        color = if (isHighlighted) chipColor else FocusPalette.TextMuted,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = null,
                                        tint = chipColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showRouteMenu,
                                onDismissRequest = { showRouteMenu = false },
                                modifier = Modifier.background(FocusPalette.Card)
                            ) {
                                AiChatRouteMode.entries.forEach { mode ->
                                    val chosen = vm.chatRouteMode == mode
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = mode.label,
                                                    color = if (chosen) FocusPalette.Emerald else FocusPalette.TextPrimary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium
                                                )
                                                Text(
                                                    text = mode.subtitle,
                                                    color = FocusPalette.TextMuted,
                                                    fontSize = 10.sp,
                                                    maxLines = 2
                                                )
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = when (mode) {
                                                    AiChatRouteMode.GOOGLE_DIRECT -> Icons.Default.Language
                                                    AiChatRouteMode.API_WITH_DIRECT_FALLBACK -> Icons.Default.AutoAwesome
                                                    AiChatRouteMode.API_ONLY -> Icons.Default.Key
                                                },
                                                contentDescription = null,
                                                tint = if (chosen) FocusPalette.Emerald else FocusPalette.TextMuted,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        },
                                        trailingIcon = if (chosen) {
                                            { Icon(Icons.Default.Check, contentDescription = null, tint = FocusPalette.Emerald, modifier = Modifier.size(15.dp)) }
                                        } else null,
                                        onClick = {
                                            vm.updateChatRouteMode(mode)
                                            showRouteMenu = false
                                            Toast.makeText(context, "Mode: ${mode.label}", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                                HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.6f))
                                listOf(
                                    AiPersonaStyle.AUTO_BALANCED to "Multi-AI Fast Race",
                                    AiPersonaStyle.GOOGLE_DIRECT to "Google Direct Style",
                                    AiPersonaStyle.GEMINI to "Gemini Style",
                                    AiPersonaStyle.CHATGPT to "ChatGPT Style"
                                ).forEach { (style, label) ->
                                    val isCur = vm.chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT &&
                                        ((style == AiPersonaStyle.AUTO_BALANCED && vm.multiAiRaceEnabled) ||
                                            (style != AiPersonaStyle.AUTO_BALANCED && !vm.multiAiRaceEnabled && vm.selectedPersona == style))
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (isCur) "★ $label" else label,
                                                color = if (isCur) FocusPalette.Emerald else FocusPalette.TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            vm.selectSinglePersona(style)
                                            showRouteMenu = false
                                            Toast.makeText(context, "AI Style: $label", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                        }
                        val webOn = vm.autoWebSearchEnabled
                        Surface(
                            color = if (webOn) FocusPalette.Blue.copy(alpha = 0.2f) else FocusPalette.Surface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, if (webOn) FocusPalette.Blue.copy(alpha = 0.7f) else FocusPalette.Border),
                            modifier = Modifier.clickable { vm.toggleAutoWebSearch(!webOn) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, tint = if (webOn) FocusPalette.Cyan else FocusPalette.TextMuted, modifier = Modifier.size(12.dp))
                                Text(
                                    text = if (webOn) "Auto Web · ON" else "Auto Web · OFF",
                                    color = if (webOn) FocusPalette.Cyan else FocusPalette.TextMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        val imgOn = vm.autoWebImagesEnabled
                        Surface(
                            color = if (imgOn) FocusPalette.Emerald.copy(alpha = 0.16f) else FocusPalette.Surface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, if (imgOn) FocusPalette.Emerald.copy(alpha = 0.6f) else FocusPalette.Border),
                            modifier = Modifier.clickable { vm.toggleAutoWebImages(!imgOn) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, tint = if (imgOn) FocusPalette.Emerald else FocusPalette.TextMuted, modifier = Modifier.size(12.dp))
                                Text(
                                    text = if (imgOn) "Web Photos · ON" else "Web Photos · OFF",
                                    color = if (imgOn) FocusPalette.Emerald else FocusPalette.TextMuted,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        val pdfOn = vm.createPdfMode
                        Surface(
                            color = if (pdfOn) FocusPalette.Rose.copy(alpha = 0.22f) else FocusPalette.Surface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, if (pdfOn) FocusPalette.Rose else FocusPalette.Rose.copy(alpha = 0.4f)),
                            modifier = Modifier.clickable { vm.createPdfMode = !pdfOn }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = if (pdfOn) Color.White else FocusPalette.Rose, modifier = Modifier.size(12.dp))
                                Text(
                                    text = if (pdfOn) "PDF · ON" else "Create PDF",
                                    color = if (pdfOn) Color.White else FocusPalette.Rose,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, FocusPalette.Border),
                            modifier = Modifier.clickable {
                                vm.refreshConnectorState()
                                vm.screen = "connectors"
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Extension, contentDescription = null, tint = FocusPalette.TextSecondary, modifier = Modifier.size(12.dp))
                                Text("Connectors", color = FocusPalette.TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 2.dp)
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
                                    text = { Text("Photos (Multiple)", color = FocusPalette.TextPrimary) },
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
                            placeholder = {
                                val hint = when {
                                    vm.createPdfMode && hasPrevAiReply -> "PDF topic (or send for last reply)..."
                                    vm.createPdfMode -> "Enter topic for PDF notes..."
                                    else -> "Ask, create image, or make PDF..."
                                }
                                Text(hint, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { vm.sendMessage() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = FocusPalette.TextPrimary,
                                unfocusedTextColor = FocusPalette.TextPrimary,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                cursorColor = FocusPalette.Coral,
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
                                    when {
                                        !canSend -> Brush.linearGradient(listOf(FocusPalette.Border, FocusPalette.Border))
                                        vm.createPdfMode -> Brush.linearGradient(listOf(FocusPalette.Rose, FocusPalette.Amber))
                                        else -> Brush.linearGradient(listOf(accent, FocusPalette.Indigo))
                                    },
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
        val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
        Box(
            modifier = Modifier
                .widthIn(max = 312.dp)
                .clip(shape)
                .background(FocusPalette.BotanicalHeroBrush)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val allImgs = message.allImagePaths
                if (allImgs.size == 1) {
                    AsyncChatThumbnail(
                        path = allImgs.first(),
                        maxDimPx = 640,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 220.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else if (allImgs.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        allImgs.chunked(2).forEach { rowPaths ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowPaths.forEach { path ->
                                    AsyncChatThumbnail(
                                        path = path,
                                        maxDimPx = 420,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(112.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                }
                                if (rowPaths.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                val docName = message.documentName
                if (!docName.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                            .border(1.dp, FocusPalette.Marigold.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = FocusPalette.Marigold, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(docName, color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
    isDriveConnected: Boolean,
    onCopy: () -> Unit,
    onExportPdf: () -> Unit,
    onExportSlides: () -> Unit,
    onSendToKeep: () -> Unit,
    onSaveToDrive: () -> Unit,
    onUploadFileToDrive: (File, String, String) -> Unit,
    onUploadRemoteImageToDrive: (GuruWebImage) -> Unit,
    onRegenerate: () -> Unit
) {
    // Calm Botanical Studio editorial assistant card with crisp sage hairline, clean Markdown,
    // Unicode math, real web diagrams, generated images, inline PDF/Slides exports & Drive/Keep actions.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp))
            .background(FocusPalette.Card)
            .border(
                1.dp,
                FocusPalette.Border,
                RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(FocusPalette.BotanicalHeroBrush, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = FocusPalette.Marigold,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = "AI Tutor",
                color = FocusPalette.TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp
            )
            if (message.webSources.isNotEmpty()) {
                Surface(
                    color = FocusPalette.Blue.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "Web Grounded",
                        color = FocusPalette.Cyan,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                    )
                }
            }
        }

        // 1. Real web educational diagrams/photos (fetched via Tavily / Wikipedia / Wikimedia — NEVER AI-generated)
        if (message.webImages.isNotEmpty()) {
            WebImageCarousel(
                images = message.webImages,
                isDriveConnected = isDriveConnected,
                onUploadRemoteToDrive = onUploadRemoteImageToDrive
            )
        }

        // 2. Explicitly generated AI image (when user asked to generate/draw an image)
        if (message.isGeneratedImage && !message.imagePath.isNullOrBlank()) {
            GeneratedLocalImageCard(
                localPath = message.imagePath,
                engineLabel = message.imageEngineLabel.orEmpty(),
                caption = message.text.take(80),
                isDriveConnected = isDriveConnected,
                onUploadFileToDrive = onUploadFileToDrive
            )
        }

        // 3. Rich Markdown + Unicode Math / Formula Cards
        if (message.text.isNotBlank()) {
            GuruMarkdownText(
                text = message.text,
                accent = accent,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp)
            )
        }

        // 4. Web citation source chips (collapsed by default so every reply stays clean)
        var showSources by remember(message.webSources) { mutableStateOf(false) }
        var showMoreMenu by remember { mutableStateOf(false) }
        if (showSources && message.webSources.isNotEmpty()) {
            WebSourcesChipRow(sources = message.webSources)
        }

        // 5. Inline generated PDF download/open card (only when explicitly requested or exported)
        if (!message.pdfFilePath.isNullOrBlank() && File(message.pdfFilePath).exists()) {
            ExportedFileAttachmentCard(
                filePath = message.pdfFilePath,
                title = message.pdfTitle ?: File(message.pdfFilePath).name,
                isSlides = false,
                isDriveConnected = isDriveConnected,
                onUploadFileToDrive = onUploadFileToDrive
            )
        }

        // 6. Inline generated Google Slides (.pptx) card (only when explicitly requested or exported)
        if (!message.slidesFilePath.isNullOrBlank() && File(message.slidesFilePath).exists()) {
            ExportedFileAttachmentCard(
                filePath = message.slidesFilePath,
                title = File(message.slidesFilePath).name,
                isSlides = true,
                isDriveConnected = isDriveConnected,
                onUploadFileToDrive = onUploadFileToDrive
            )
        }

        // 7. Minimal ChatGPT-style footer: Copy · Regenerate · discreet ⋮ menu (PDF/Slides/Keep/Drive tucked inside)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 2.dp)
        ) {
            MiniActionChip(icon = Icons.Default.ContentCopy, label = "Copy", tint = FocusPalette.TextSecondary, onClick = onCopy)
            if (isLastMessage && !isLoading) {
                MiniActionChip(icon = Icons.Default.Refresh, label = "Regenerate", tint = FocusPalette.TextSecondary, onClick = onRegenerate)
            }
            if (message.webSources.isNotEmpty()) {
                Text(
                    text = if (showSources) "Hide sources" else "Sources (${message.webSources.size})",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showSources = !showSources }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
            Box {
                IconButton(
                    onClick = { showMoreMenu = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Export options",
                        tint = FocusPalette.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false },
                    modifier = Modifier.background(FocusPalette.Surface)
                ) {
                    DropdownMenuItem(
                        text = { Text("Export PDF", color = FocusPalette.TextPrimary, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(17.dp)) },
                        onClick = {
                            showMoreMenu = false
                            onExportPdf()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Create Google Slides", color = FocusPalette.TextPrimary, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Slideshow, contentDescription = null, tint = FocusPalette.Amber, modifier = Modifier.size(17.dp)) },
                        onClick = {
                            showMoreMenu = false
                            onExportSlides()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Send to Google Keep", color = FocusPalette.TextPrimary, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null, tint = FocusPalette.Amber, modifier = Modifier.size(17.dp)) },
                        onClick = {
                            showMoreMenu = false
                            onSendToKeep()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Save to Google Drive", color = FocusPalette.TextPrimary, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.CloudUpload, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(17.dp)) },
                        onClick = {
                            showMoreMenu = false
                            onSaveToDrive()
                        }
                    )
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
    isDarkCard: Boolean = false,
    onClick: () -> Unit
) {
    val titleCol = if (isDarkCard) Color.White else FocusPalette.TextPrimary
    val subCol = if (isDarkCard) Color(0xFFD6CEC6) else FocusPalette.TextMuted
    Box(
        modifier = modifier
            .height(114.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(colors = gradientColors))
            .border(
                width = 1.dp,
                color = if (isDarkCard) Color.Transparent else borderColor,
                shape = RoundedCornerShape(24.dp)
            )
            .clickable(onClick = onClick)
            .padding(15.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (isDarkCard) iconBg else FocusPalette.Border.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (isDarkCard) FocusPalette.Ink else iconBg,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .border(
                            1.dp,
                            if (isDarkCard) Color.White.copy(alpha = 0.25f) else FocusPalette.Ink.copy(alpha = 0.22f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    EditorialDiagonalArrowUpRight(
                        size = 14.dp,
                        color = if (isDarkCard) Color.White else FocusPalette.Ink
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = titleCol,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = subCol,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
