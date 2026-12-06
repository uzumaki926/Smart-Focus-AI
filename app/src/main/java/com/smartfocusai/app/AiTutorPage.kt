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
import androidx.compose.material.icons.filled.PhoneAndroid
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
    var chatRouteMode by mutableStateOf(InstalledAiAppBridge.getChatRouteMode(appCtx))
        private set
    var seamlessCoverEnabled by mutableStateOf(InstalledAiAppBridge.isSeamlessCoverEnabled(appCtx))
        private set
    var multiAiRaceEnabled by mutableStateOf(InstalledAiAppBridge.isMultiAiRaceEnabled(appCtx))
        private set
    var preferredChatAiPkg by mutableStateOf(InstalledAiAppBridge.getPreferredChatAiApp(appCtx))
        private set
    var lastRaceWinnerLabel by mutableStateOf(DirectGoogleChatClient.lastWinnerLabel)
        private set
    var lastRaceLatencyMs by mutableStateOf(DirectGoogleChatClient.lastLatencyMs)
        private set
    var installedDashboardAiApps by mutableStateOf(
        InstalledAiAppBridge.discoverInstalledAiApps(appCtx, taskType = DelegationTaskType.CHAT)
    )
        private set
    var primaryChatAiLabel by mutableStateOf(
        InstalledAiAppBridge.discoverInstalledAiApps(appCtx, taskType = DelegationTaskType.CHAT)
            .firstOrNull { !it.isLimited }?.displayName
            ?: ""
    )
        private set
    var pendingFlashDelegation by mutableStateOf<PendingFlashDelegation?>(null)
    var activeDelegationUi by mutableStateOf<ActiveAiDelegationSession?>(InstalledAiAppBridge.getActiveSession())
        private set
    private val lastImageAttemptByChat = HashMap<String, Int>()
    private val lastDelegatedPkgByChat = HashMap<String, String>()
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

        // Check if user is asking to improve/redo the previous generated image ("nahi aur badhiya banao", "dusre ai se banao")
        val lastChatDelegation = activeDelegationUi?.takeIf { existingChat != null && it.chatId == existingChat.id }
        val prevMsgWasGeneratedImg = lastAssistantMsg?.isGeneratedImage == true ||
            lastChatDelegation?.taskType == DelegationTaskType.IMAGE
        val isImageRefinement = !hasAttachment && !pdfModeActive && !isWholeChatPdf && !isPrevAnswerPdf &&
            prevMsgWasGeneratedImg && InstalledAiAppBridge.isImageRefinementRequest(effectiveQuestion)

        // Auto-detect explicit image generation in English, Hindi, Hinglish & 20+ languages (no toggle needed!).
        // Any other language, dialect, typo, or conversational follow-up ("isko night view banao") is
        // automatically caught inside executeEnrichedAiTurn via the AI's `[GENERATE_IMAGE: ...]` tag.
        val isExplicitImageGen = !hasAttachment && !pdfModeActive && !isWholeChatPdf && !isPrevAnswerPdf &&
            (isImageRefinement || GuruIntentRouter.isExplicitImageGenerationRequest(effectiveQuestion))

        val provider = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        val routeMode = chatRouteMode
        val lockedPhoneProviderId = if (routeMode == AiChatRouteMode.PHONE_AI) {
            resolveMatchingConnectedApiProviderId(preferredChatAiPkg)
        } else null
        val effectiveProvider = if (lockedPhoneProviderId != null) {
            allProviders().firstOrNull { it.id == lockedPhoneProviderId } ?: provider
        } else provider
        val providerConnected = isProviderSavedConnected(effectiveProvider.id)
        val canUseDirectGoogle = imagePath.isNullOrBlank() && (
            routeMode == AiChatRouteMode.GOOGLE_DIRECT ||
                routeMode == AiChatRouteMode.PHONE_AI ||
                (routeMode == AiChatRouteMode.API_WITH_PHONE_FALLBACK && !providerConnected)
            )
        // Strict No-Overlay Policy: NEVER pop up the blocking "Connecting to Gemini/ChatGPT" screen
        // during chat. Stay 100% inside AI Tutor chat using the selected AI's official API key if
        // saved, or its direct in-app personality engine if no key is saved!
        val canRouteChatViaPhoneAi = false
        val useDirectGoogleChat = imagePath.isNullOrBlank() && (
            routeMode == AiChatRouteMode.GOOGLE_DIRECT ||
                (routeMode == AiChatRouteMode.PHONE_AI && lockedPhoneProviderId == null) ||
                (routeMode == AiChatRouteMode.API_WITH_PHONE_FALLBACK && !providerConnected)
            )
        if (!isExplicitImageGen && !isWholeChatPdf && !isPrevAnswerPdf && !providerConnected && !canUseDirectGoogle) {
            statusMessage = if (!imagePath.isNullOrBlank()) {
                "Image / photo analysis ke liye Settings me API key connect karein (text chat free kaam karta hai)."
            } else {
                "API Key Only mode active — Settings me API key add karein ya Google Direct / Gemini / ChatGPT choose karein."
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
        // When user explicitly selected a dedicated Image Generation API key, prioritize it inside chat;
        // otherwise honor Phone AI mode or preferred image engine!
        val selectedEngine = when {
            hasReadyDedicatedImageKey() && (imageGenEngine == ImageGenEngine.PHONE_AI_APPS || imageGenEngine == ImageGenEngine.AUTO || imageGenEngine == ImageGenEngine.DEDICATED_KEY) ->
                if (imageGenEngine == ImageGenEngine.DEDICATED_KEY) ImageGenEngine.DEDICATED_KEY else ImageGenEngine.AUTO
            routeMode == AiChatRouteMode.PHONE_AI -> ImageGenEngine.PHONE_AI_APPS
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
            val wantsSwitchApp = isImageRefinement && InstalledAiAppBridge.wantsSwitchToDifferentAiApp(effectiveQuestion)
            val prevUsedPkg = lastChatDelegation?.targetPackage ?: lastDelegatedPkgByChat[targetChatId]

            if (wantsSwitchApp && !prevUsedPkg.isNullOrBlank() &&
                effectiveQuestion.lowercase().let {
                    it.contains("limit") || it.contains("quota") || it.contains("लिमिट")
                }
            ) {
                InstalledAiAppBridge.markAppLimitReached(appCtx, prevUsedPkg)
            }

            loadingStage = if (selectedEngine == ImageGenEngine.PHONE_AI_APPS) {
                "Preparing installed AI app..."
            } else {
                "Generating AI image..."
            }
            viewModelScope.launch {
                val baseDisplay = if (isImageRefinement && prevPromptSeed.isNotBlank()) {
                    prevPromptSeed
                } else {
                    GuruIntentRouter.extractImageGenerationPrompt(effectiveQuestion)
                }
                val combinedRaw = if (isImageRefinement && prevPromptSeed.isNotBlank()) {
                    InstalledAiAppBridge.buildRefinedImagePrompt(prevPromptSeed, effectiveQuestion, nextAttempt)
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
                            providerId = provider.id,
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

                // Preferred flow: delegate to installed AI apps on phone (with Device Load Flash Screen & limit rotation)
                if (selectedEngine == ImageGenEngine.PHONE_AI_APPS) {
                    val reason = when {
                        wantsSwitchApp && !prevUsedPkg.isNullOrBlank() ->
                            "Switching to another installed AI app on your phone..."
                        isImageRefinement ->
                            "Attempt #$nextAttempt · Aur badhiya aur high-detail image ke liye prompt upgrade kiya gaya hai."
                        else -> ""
                    }
                    val prepared = prepareFlashDelegationIfAvailable(
                        chatId = targetChatId,
                        userPrompt = effectiveQuestion,
                        displayPrompt = baseDisplay,
                        fullImagePrompt = refinedPrompt,
                        attemptNumber = nextAttempt,
                        isRefinement = isImageRefinement,
                        excludePackages = if (wantsSwitchApp && !prevUsedPkg.isNullOrBlank()) setOf(prevUsedPkg) else emptySet(),
                        preferPreinstalled = isImageRefinement && !wantsSwitchApp,
                        reasonBanner = reason
                    )
                    if (prepared) {
                        loading = false
                        loadingStage = "Thinking..."
                        return@launch
                    }
                    // No installed AI app available (or all hit daily limit) -> seamless fallback to built-in AI!
                }

                val outcome = generateImageTurn(
                    rawQuestion = effectiveQuestion,
                    displayOverride = baseDisplay,
                    precomputedEnginePrompt = refinedPrompt,
                    preferredEngine = if (selectedEngine == ImageGenEngine.PHONE_AI_APPS) ImageGenEngine.AUTO else selectedEngine,
                    geminiApiKey = geminiKeyCopy,
                    openAiApiKey = openAiKeyCopy,
                    canTranslate = false,
                    providerId = provider.id,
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

        // 1) Silent Connected Phone AI route (ONLY runs when Seamless Cover is active — zero app screen shown!)
        if (canRouteChatViaPhoneAi) {
            val taskType = if (wantsPdf) DelegationTaskType.PDF else DelegationTaskType.CHAT
            val contextualPrompt = InstalledAiAppBridge.buildConversationAwarePrompt(
                previousMessages = baseMessages,
                currentQuestion = effectiveQuestion,
                docName = docName,
                docText = docText
            )
            loadingStage = if (wantsPdf) "Building PDF (Fast Race)..." else "Racing connected AI..."
            viewModelScope.launch {
                val started = prepareFlashDelegationIfAvailable(
                    chatId = targetChatId,
                    userPrompt = effectiveQuestion,
                    displayPrompt = effectiveQuestion,
                    fullImagePrompt = contextualPrompt,
                    attemptNumber = 1,
                    isRefinement = false,
                    taskType = taskType,
                    pdfTitleHint = chatTitleHint
                )
                if (started) {
                    val launchedSessionId = InstalledAiAppBridge.getActiveSession()?.id
                    // Multi-AI Race: run in-app Direct Google/Cloud race IN PARALLEL with the connected
                    // phone AI app — whoever returns a synthesized AI reply FIRST wins immediately and
                    // dismisses the overlay automatically so the user never gets stuck waiting!
                    if (multiAiRaceEnabled && launchedSessionId != null) {
                        viewModelScope.launch {
                            val raceOutcome = executeDirectGoogleTurn(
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
                            val payloadPair = raceOutcome.getOrNull()
                            val stillWaitingSame = InstalledAiAppBridge.getActiveSession()?.id == launchedSessionId &&
                                InstalledAiAppBridge.pendingDeliveredResult == null
                            if (payloadPair != null && !payloadPair.second && stillWaitingSame) {
                                // Direct parallel cloud AI beat the phone AI app!
                                InstalledAiAppBridge.clearSession()
                                activeDelegationUi = null
                                val freshChat = chats.firstOrNull { it.id == targetChatId }
                                if (freshChat != null) {
                                    val finalChat = freshChat.copy(
                                        updatedAt = System.currentTimeMillis(),
                                        messages = freshChat.messages + payloadPair.first
                                    )
                                    updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                                }
                                FocusTimerService.bringFocusTimerToFront(appCtx, "AI Tutor")
                                AiDelegationOverlayManager.hideAfterDelay(appCtx, delayMs = 200L)
                            }
                        }
                    }
                    loading = false
                    loadingStage = "Thinking..."
                    return@launch
                }
                // Silent fallback strictly inside AI Tutor chat (never opens external app!)
                loadingStage = "Searching Google directly..."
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
                val latestChat = chats.firstOrNull { it.id == targetChatId }
                if (directOutcome.isSuccess && latestChat != null) {
                    val finalChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + directOutcome.getOrThrow().first
                    )
                    updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                    statusMessage = ""
                } else if (providerConnected && apiKey.isNotBlank()) {
                    val outcome = executeEnrichedAiTurn(
                        targetChatId = targetChatId,
                        providerId = provider.id,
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
                    if (outcome.isSuccess && freshChat != null) {
                        val finalChat = freshChat.copy(
                            updatedAt = System.currentTimeMillis(),
                            messages = freshChat.messages + outcome.getOrThrow()
                        )
                        updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                        statusMessage = ""
                    } else if (outcome.isFailure) {
                        statusMessage = "Failed: ${outcome.exceptionOrNull()?.message ?: "Unknown error"}"
                    }
                } else {
                    statusMessage = directOutcome.exceptionOrNull()?.message
                        ?: "Unable to connect right now. Please check internet and retry."
                }
                loading = false
                loadingStage = "Thinking..."
            }
            return
        }

        // 2) Direct Google / Single AI Persona / Parallel Multi-AI In-App route (zero overlay popup, zero app open!)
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
                } else if (providerConnected && apiKey.isNotBlank() && routeMode != AiChatRouteMode.PHONE_AI) {
                    // Only fall back to saved API key when not locked to a different single AI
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
                // Automatic silent backup if user's API key failed (quota/invalid/network) — never opens external app!
                val tryAutoBackup = routeMode == AiChatRouteMode.API_WITH_PHONE_FALLBACK && imagePath.isNullOrBlank()
                var backedUp = false
                if (tryAutoBackup) {
                    val taskType = if (wantsPdf) DelegationTaskType.PDF else DelegationTaskType.CHAT
                    val contextualPrompt = InstalledAiAppBridge.buildConversationAwarePrompt(
                        previousMessages = baseMessages,
                        currentQuestion = effectiveQuestion,
                        docName = docName,
                        docText = docText
                    )
                    backedUp = prepareFlashDelegationIfAvailable(
                        chatId = targetChatId,
                        userPrompt = effectiveQuestion,
                        displayPrompt = effectiveQuestion,
                        fullImagePrompt = contextualPrompt,
                        attemptNumber = 1,
                        isRefinement = false,
                        taskType = taskType,
                        pdfTitleHint = chatTitleHint,
                        autoFromApiFailure = true
                    )
                    if (!backedUp) {
                        loadingStage = "API busy — answering via Direct Google..."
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
        InstalledAiAppBridge.setChatRouteMode(appCtx, mode)
        refreshDetectedChatAiName()
    }

    fun updateSeamlessCoverEnabled(enabled: Boolean) {
        seamlessCoverEnabled = enabled
        InstalledAiAppBridge.setSeamlessCoverEnabled(appCtx, enabled)
    }

    fun updateMultiAiRaceEnabled(enabled: Boolean) {
        multiAiRaceEnabled = enabled
        InstalledAiAppBridge.setMultiAiRaceEnabled(appCtx, enabled)
    }

    /**
     * When the user locks a single AI (e.g. Gemini or ChatGPT), maps it to the user's saved
     * official API provider ID if they connected that key — otherwise null (uses keyless in-app
     * engine with that AI's exact personality and zero external app popup).
     */
    fun resolveMatchingConnectedApiProviderId(pkg: String): String? {
        return when (pkg) {
            InstalledAiAppBridge.GEMINI_PACKAGE -> if (isProviderSavedConnected("gemini")) "gemini" else null
            InstalledAiAppBridge.CHATGPT_PACKAGE -> if (isProviderSavedConnected("openai")) "openai" else null
            else -> null
        }
    }

    /** Returns the active single-AI persona & clean consistent engine label for in-app replies. */
    fun resolveActivePersonaAndLabel(): Pair<AiPersonaStyle, String?> {
        return when (chatRouteMode) {
            AiChatRouteMode.GOOGLE_DIRECT -> {
                if (multiAiRaceEnabled) {
                    AiPersonaStyle.AUTO_BALANCED to "Multi-AI Race"
                } else {
                    AiPersonaStyle.GOOGLE_DIRECT to "Google Direct"
                }
            }
            AiChatRouteMode.PHONE_AI -> {
                val chosenApp = installedDashboardAiApps.firstOrNull { it.packageName == preferredChatAiPkg }
                val persona = DirectGoogleChatClient.resolvePersonaFromPackage(
                    preferredChatAiPkg,
                    chosenApp?.displayName
                )
                val label = when (persona) {
                    AiPersonaStyle.GEMINI -> "Gemini"
                    AiPersonaStyle.CHATGPT -> "ChatGPT"
                    AiPersonaStyle.GOOGLE_DIRECT -> "Google Direct"
                    AiPersonaStyle.AUTO_BALANCED -> chosenApp?.displayName?.takeIf { it.isNotBlank() } ?: "Google Direct"
                }
                persona to label
            }
            AiChatRouteMode.API_WITH_PHONE_FALLBACK,
            AiChatRouteMode.API_ONLY -> {
                when (selectedProviderId) {
                    "gemini" -> AiPersonaStyle.GEMINI to "Gemini"
                    "openai" -> AiPersonaStyle.CHATGPT to "ChatGPT"
                    else -> AiPersonaStyle.GOOGLE_DIRECT to "Google Direct"
                }
            }
        }
    }

    /** Locks chat strictly to a single AI (turns OFF multi-AI mixing & shows zero external popup). */
    fun selectSingleAiChoice(packageName: String) {
        updateMultiAiRaceEnabled(false)
        InstalledAiAppBridge.setPreferredChatAiApp(appCtx, packageName)
        preferredChatAiPkg = packageName
        updateChatRouteMode(AiChatRouteMode.PHONE_AI)
        refreshDetectedChatAiName()
    }

    /** Genspark-style 1-tap AI app selection directly from the AI Dashboard or Chat dropdown. */
    fun selectDashboardAiApp(app: InstalledAiAppInfo) {
        if (app.isLimited) {
            InstalledAiAppBridge.clearAppLimit(appCtx, app.packageName)
        }
        // Strictly single-AI selection: disable Multi-AI racing so no other random AIs mix in!
        updateMultiAiRaceEnabled(false)
        InstalledAiAppBridge.setPreferredChatAiApp(appCtx, app.packageName)
        if (app.supportsImage) {
            InstalledAiAppBridge.setPreferredAiApp(appCtx, app.packageName)
        }
        preferredChatAiPkg = app.packageName
        updateChatRouteMode(AiChatRouteMode.PHONE_AI)
        refreshDetectedChatAiName()
    }

    fun refreshDetectedChatAiName() {
        val list = InstalledAiAppBridge.discoverInstalledAiApps(appCtx, taskType = DelegationTaskType.CHAT)
        installedDashboardAiApps = list
        preferredChatAiPkg = InstalledAiAppBridge.getPreferredChatAiApp(appCtx)
        primaryChatAiLabel = list
            .firstOrNull { !it.isLimited }
            ?.displayName
            .orEmpty()
    }

    private suspend fun prepareFlashDelegationIfAvailable(
        chatId: String,
        userPrompt: String,
        displayPrompt: String,
        fullImagePrompt: String,
        attemptNumber: Int,
        isRefinement: Boolean,
        excludePackages: Set<String> = emptySet(),
        preferPreinstalled: Boolean = false,
        reasonBanner: String = "",
        triedPackages: List<String> = emptyList(),
        taskType: DelegationTaskType = DelegationTaskType.IMAGE,
        pdfTitleHint: String = "",
        autoFromApiFailure: Boolean = false,
        preferPackage: String? = null,
        allowVisibleFallbackDialog: Boolean = false
    ): Boolean {
        // Strict In-App Policy: NEVER pop up the blocking "Connecting to Gemini/ChatGPT/Google"
        // full-screen overlay automatically during chat, regenerate, or image generation!
        if (!allowVisibleFallbackDialog) return false
        val canCover = InstalledAiAppBridge.canRunSeamlessCover(appCtx)

        val (installed, loadInfo) = withContext(Dispatchers.IO) {
            InstalledAiAppBridge.discoverInstalledAiApps(appCtx, taskType = taskType) to
                InstalledAiAppBridge.readDeviceLoadInfo(appCtx)
        }
        if (installed.isEmpty()) return false
        val picked = InstalledAiAppBridge.selectNextAvailableApp(
            installedApps = installed,
            excludePackages = excludePackages,
            preferPreinstalled = preferPreinstalled,
            taskType = taskType,
            preferPackage = preferPackage
        ) ?: return false

        // Launch silently behind our dark Smart Focus AI processing cover (shows subtle RAM load
        // badge, live stage status, Instant In-App, Switch AI, and Cancel) — zero external app flash!
        if (canCover) {
            val session = InstalledAiAppBridge.startSession(
                chatId = chatId,
                displayPrompt = displayPrompt.ifBlank { fullImagePrompt },
                fullImagePrompt = fullImagePrompt.ifBlank { displayPrompt },
                targetApp = picked,
                attemptNumber = attemptNumber,
                triedPackages = triedPackages,
                taskType = taskType,
                pdfTitleHint = pdfTitleHint,
                useSeamlessCover = true
            )
            activeDelegationUi = session
            lastDelegatedPkgByChat[chatId] = picked.packageName
            val launchRes = InstalledAiAppBridge.launchInstalledAiApp(
                context = appCtx,
                targetApp = picked,
                visualPrompt = fullImagePrompt.ifBlank { displayPrompt },
                taskType = taskType,
                pdfTitleHint = pdfTitleHint,
                showSeamlessCover = true
            )
            if (launchRes.isSuccess) return true
            // Launch failed — clear cleanly so caller completes directly inside AI Tutor chat!
            InstalledAiAppBridge.clearSession()
            activeDelegationUi = null
            if (!allowVisibleFallbackDialog) return false
        }

        if (!allowVisibleFallbackDialog) return false

        pendingFlashDelegation = PendingFlashDelegation(
            chatId = chatId,
            userPrompt = userPrompt,
            displayPrompt = displayPrompt.ifBlank { fullImagePrompt },
            fullImagePrompt = fullImagePrompt.ifBlank { displayPrompt },
            targetApp = picked,
            allInstalledApps = installed,
            attemptNumber = attemptNumber,
            isRefinement = isRefinement,
            loadInfo = loadInfo,
            reasonBanner = reasonBanner,
            triedPackages = triedPackages,
            taskType = taskType,
            pdfTitleHint = pdfTitleHint,
            autoFromApiFailure = autoFromApiFailure
        )
        return true
    }

    fun confirmLaunchFlashDelegation(chosenApp: InstalledAiAppInfo) {
        val pending = pendingFlashDelegation ?: return
        pendingFlashDelegation = null
        // Clear limit cooldown if user explicitly tapped a previously-limited app chip
        if (chosenApp.isLimited) {
            InstalledAiAppBridge.clearAppLimit(appCtx, chosenApp.packageName)
        }
        val useCover = InstalledAiAppBridge.canRunSeamlessCover(appCtx)
        val session = InstalledAiAppBridge.startSession(
            chatId = pending.chatId,
            displayPrompt = pending.displayPrompt,
            fullImagePrompt = pending.fullImagePrompt,
            targetApp = chosenApp,
            attemptNumber = pending.attemptNumber,
            triedPackages = pending.triedPackages,
            taskType = pending.taskType,
            pdfTitleHint = pending.pdfTitleHint,
            useSeamlessCover = useCover
        )
        activeDelegationUi = session
        lastDelegatedPkgByChat[pending.chatId] = chosenApp.packageName
        statusMessage = ""

        val launchRes = InstalledAiAppBridge.launchInstalledAiApp(
            context = appCtx,
            targetApp = chosenApp,
            visualPrompt = pending.fullImagePrompt,
            taskType = pending.taskType,
            pdfTitleHint = pending.pdfTitleHint,
            showSeamlessCover = useCover
        )
        if (launchRes.isFailure) {
            val next = InstalledAiAppBridge.rotateAfterLimit(
                context = appCtx,
                limitedPackage = chosenApp.packageName,
                alreadyTried = session.triedPackages.toSet(),
                taskType = pending.taskType
            )
            if (next != null) {
                viewModelScope.launch {
                    prepareFlashDelegationIfAvailable(
                        chatId = pending.chatId,
                        userPrompt = pending.userPrompt,
                        displayPrompt = pending.displayPrompt,
                        fullImagePrompt = pending.fullImagePrompt,
                        attemptNumber = pending.attemptNumber,
                        isRefinement = pending.isRefinement,
                        excludePackages = (session.triedPackages + chosenApp.packageName).toSet(),
                        reasonBanner = "${chosenApp.displayName} open nahi ho paya — switching to ${next.displayName}.",
                        triedPackages = session.triedPackages,
                        taskType = pending.taskType,
                        pdfTitleHint = pending.pdfTitleHint
                    )
                }
            } else {
                InstalledAiAppBridge.clearSession()
                activeDelegationUi = null
                if (pending.taskType == DelegationTaskType.IMAGE) {
                    runBuiltInImageFallback(pending.chatId, pending.displayPrompt, pending.fullImagePrompt)
                } else {
                    statusMessage = "Could not open any installed AI app. Please retry or check API key in Settings."
                }
            }
        }
    }

    fun cancelFlashDelegation() {
        pendingFlashDelegation = null
    }

    fun fallbackFlashDelegationToBuiltIn() {
        val pending = pendingFlashDelegation ?: return
        pendingFlashDelegation = null
        InstalledAiAppBridge.clearSession()
        activeDelegationUi = null
        if (pending.taskType == DelegationTaskType.IMAGE) {
            runBuiltInImageFallback(pending.chatId, pending.displayPrompt, pending.fullImagePrompt)
        }
    }

    fun reopenActiveDelegatedApp(): Boolean {
        val session = InstalledAiAppBridge.getActiveSession() ?: run {
            activeDelegationUi = null
            return false
        }
        val appInfo = InstalledAiAppInfo(packageName = session.targetPackage, displayName = session.targetAppName)
        val res = InstalledAiAppBridge.launchInstalledAiApp(
            context = appCtx,
            targetApp = appInfo,
            visualPrompt = session.fullImagePrompt,
            taskType = session.taskType,
            pdfTitleHint = session.pdfTitleHint,
            showSeamlessCover = false // User explicitly clicked Re-open to inspect/paste/save
        )
        if (res.isFailure) {
            statusMessage = res.exceptionOrNull()?.message ?: "Could not re-open ${session.targetAppName}."
            return false
        }
        return true
    }

    fun markActiveDelegationLimitAndSwitchNext() {
        val session = InstalledAiAppBridge.getActiveSession() ?: run {
            activeDelegationUi = null
            return
        }
        val oldName = session.targetAppName
        val oldPkg = session.targetPackage
        val next = InstalledAiAppBridge.rotateAfterLimit(
            context = appCtx,
            limitedPackage = oldPkg,
            alreadyTried = session.triedPackages.toSet(),
            taskType = session.taskType
        )
        refreshDetectedChatAiName()
        if (next != null) {
            InstalledAiAppBridge.clearSession()
            activeDelegationUi = null
            viewModelScope.launch {
                val ok = prepareFlashDelegationIfAvailable(
                    chatId = session.chatId,
                    userPrompt = session.displayPrompt,
                    displayPrompt = session.displayPrompt,
                    fullImagePrompt = session.fullImagePrompt,
                    attemptNumber = session.attemptNumber,
                    isRefinement = session.attemptNumber > 1,
                    excludePackages = (session.triedPackages + oldPkg).toSet(),
                    reasonBanner = "$oldName ki limit aa gayi — automatically switching to ${next.displayName}!",
                    triedPackages = session.triedPackages,
                    taskType = session.taskType,
                    pdfTitleHint = session.pdfTitleHint
                )
                if (!ok && session.taskType == DelegationTaskType.IMAGE) {
                    runBuiltInImageFallback(session.chatId, session.displayPrompt, session.fullImagePrompt)
                }
            }
        } else {
            InstalledAiAppBridge.clearSession()
            activeDelegationUi = null
            if (session.taskType == DelegationTaskType.IMAGE) {
                statusMessage = "Sabhi installed AI apps ki limit full hai — built-in AI se image bana rahe hain..."
                runBuiltInImageFallback(session.chatId, session.displayPrompt, session.fullImagePrompt)
            } else {
                fallbackActiveChatToApiIfPossible(session)
            }
        }
    }

    fun useBuiltInForActiveDelegation() {
        val session = InstalledAiAppBridge.getActiveSession() ?: run {
            activeDelegationUi = null
            return
        }
        InstalledAiAppBridge.clearSession()
        activeDelegationUi = null
        if (session.taskType == DelegationTaskType.IMAGE) {
            runBuiltInImageFallback(session.chatId, session.displayPrompt, session.fullImagePrompt)
        } else {
            fallbackActiveChatToApiIfPossible(session)
        }
    }

    fun hasActiveProviderApiKey(): Boolean {
        val p = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        return isProviderSavedConnected(p.id) && savedKeys[p.id].orEmpty().isNotBlank()
    }

    fun fallbackActiveChatDelegationToApiKey() {
        val session = InstalledAiAppBridge.getActiveSession() ?: run {
            activeDelegationUi = null
            return
        }
        InstalledAiAppBridge.clearSession()
        activeDelegationUi = null
        fallbackActiveChatToApiIfPossible(session)
    }

    private fun fallbackActiveChatToApiIfPossible(session: ActiveAiDelegationSession) {
        val targetChat = chats.firstOrNull { it.id == session.chatId } ?: return
        val provider = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        val apiKey = savedKeys[provider.id].orEmpty()
        val hasApi = isProviderSavedConnected(provider.id) && apiKey.isNotBlank()
        val model = savedModels[provider.id].orEmpty().ifBlank { provider.defaultModel }
        val customEndpoint = savedCustomUrl
        val tavilyKeyCopy = savedTavilyKey
        val geminiKeyCopy = savedKeys["gemini"].orEmpty()
        val openAiKeyCopy = savedKeys["openai"].orEmpty()
        val wantsPdf = session.taskType == DelegationTaskType.PDF

        loading = true
        loadingStage = if (wantsPdf) "Building PDF inside AI Tutor..." else "Answering via Direct Google..."
        statusMessage = ""
        viewModelScope.launch {
            // Try free in-app Direct Google first so API key quota isn't consumed unnecessarily!
            val directRes = executeDirectGoogleTurn(
                conversation = targetChat.messages,
                userQuestion = session.displayPrompt,
                tavilyKey = tavilyKeyCopy,
                titleHint = session.pdfTitleHint.ifBlank { targetChat.title },
                runLiveSearch = autoWebSearchEnabled && GuruIntentRouter.shouldAutoWebSearch(session.displayPrompt, false, false),
                fetchRealImages = autoWebImagesEnabled,
                wantsPdf = wantsPdf,
                wantsSlides = false
            )
            val latest = chats.firstOrNull { it.id == targetChat.id }
            if (directRes.isSuccess && latest != null) {
                val updated = latest.copy(
                    updatedAt = System.currentTimeMillis(),
                    messages = latest.messages + directRes.getOrThrow().first
                )
                updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetChat.id })
                loading = false
                loadingStage = "Thinking..."
                return@launch
            }

            if (hasApi) {
                loadingStage = if (wantsPdf) "Creating PDF via API key..." else "Answering via API key..."
                val outcome = executeEnrichedAiTurn(
                    targetChatId = targetChat.id,
                    providerId = provider.id,
                    apiKey = apiKey,
                    model = model,
                    customEndpoint = customEndpoint,
                    tavilyKey = tavilyKeyCopy,
                    geminiApiKey = geminiKeyCopy,
                    openAiApiKey = openAiKeyCopy,
                    preferredImageEngine = imageGenEngine,
                    conversation = targetChat.messages,
                    userQuestion = session.displayPrompt,
                    titleHint = session.pdfTitleHint.ifBlank { targetChat.title },
                    runAutoWeb = autoWebSearchEnabled && GuruIntentRouter.shouldAutoWebSearch(session.displayPrompt, false, false),
                    fetchRealImages = autoWebImagesEnabled,
                    wantsPdf = wantsPdf,
                    wantsSlides = false
                )
                val fresh = chats.firstOrNull { it.id == targetChat.id }
                if (outcome.isSuccess && fresh != null) {
                    val updated = fresh.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = fresh.messages + outcome.getOrThrow()
                    )
                    updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetChat.id })
                } else if (outcome.isFailure) {
                    statusMessage = "Fallback failed: ${outcome.exceptionOrNull()?.message ?: "Unknown error"}"
                }
            } else {
                statusMessage = directRes.exceptionOrNull()?.message
                    ?: "Could not complete request right now. Please retry."
            }
            loading = false
            loadingStage = "Thinking..."
        }
    }

    fun dismissActiveDelegation() {
        AiDelegationOverlayManager.hide(appCtx)
        InstalledAiAppBridge.clearSession()
        activeDelegationUi = null
    }

    fun consumePendingDeliveredResult() {
        val delivered = InstalledAiAppBridge.pendingDeliveredResult
        if (delivered == null) {
            // Also check if background cover signaled a silent in-app fallback (never dumps user out!)
            val active = InstalledAiAppBridge.getActiveSession()
            if (active != null && (active.silentFallbackToInApp || active.allAppsLimitedFallback)) {
                InstalledAiAppBridge.clearSession()
                activeDelegationUi = null
                if (!loading) {
                    if (active.taskType == DelegationTaskType.IMAGE) {
                        runBuiltInImageFallback(active.chatId, active.displayPrompt, active.fullImagePrompt)
                    } else {
                        fallbackActiveChatToApiIfPossible(active)
                    }
                }
            }
            return
        }
        InstalledAiAppBridge.pendingDeliveredResult = null
        activeDelegationUi = InstalledAiAppBridge.getActiveSession()

        when (delivered.taskType) {
            DelegationTaskType.IMAGE -> {
                val uri = delivered.imageUri ?: return
                importResolvedDelegatedImage(
                    uri = uri,
                    targetChatId = delivered.chatId,
                    appName = delivered.appName,
                    displayPrompt = delivered.displayPrompt,
                    rotatedFromAppName = delivered.rotatedFromAppName
                )
            }

            DelegationTaskType.CHAT, DelegationTaskType.PDF -> {
                val text = delivered.replyText?.trim().orEmpty()
                if (text.isEmpty()) return
                appendDeliveredTextOrPdf(
                    targetChatId = delivered.chatId,
                    taskType = delivered.taskType,
                    appName = delivered.appName,
                    replyText = text,
                    pdfTitleHint = delivered.pdfTitleHint.ifBlank { delivered.displayPrompt.take(56) },
                    rotatedFromAppName = delivered.rotatedFromAppName
                )
            }
        }
    }

    fun importDelegatedTextReply(rawReply: String, fromExternalShare: Boolean = false) {
        val cleaned = rawReply.trim()
        if (cleaned.isEmpty()) {
            statusMessage = "Clipboard is empty — copy the reply from your AI app first."
            return
        }
        val session = InstalledAiAppBridge.getActiveSession()
        if (session == null) {
            if (fromExternalShare) {
                // No active delegation -> drop shared text into composer so user can ask AI Tutor about it!
                if (currentChatId == null) createNewChat()
                messageInput = cleaned
                screen = "chat"
            }
            return
        }
        if (cleaned == session.outboundPromptSent.trim()) {
            statusMessage = "Clipboard still holds your sent prompt — copy the AI app's answer first."
            return
        }
        InstalledAiAppBridge.clearSession()
        activeDelegationUi = null
        appendDeliveredTextOrPdf(
            targetChatId = session.chatId,
            taskType = if (session.taskType == DelegationTaskType.PDF) DelegationTaskType.PDF else DelegationTaskType.CHAT,
            appName = session.targetAppName,
            replyText = cleaned,
            pdfTitleHint = session.pdfTitleHint.ifBlank { session.displayPrompt.take(56) },
            rotatedFromAppName = session.rotatedFromAppName
        )
    }

    private fun appendDeliveredTextOrPdf(
        targetChatId: String,
        taskType: DelegationTaskType,
        appName: String,
        replyText: String,
        pdfTitleHint: String,
        rotatedFromAppName: String?
    ) {
        val latestChat = chats.firstOrNull { it.id == targetChatId } ?: return
        val prefix = rotatedFromAppName?.let {
            "*($it limit reached — auto-switched to $appName)*\n\n"
        }.orEmpty()
        val bodyWithBadge = "${prefix}${replyText}\n\n*— Answered via $appName (Phone AI)*"

        if (taskType == DelegationTaskType.PDF) {
            loading = true
            loadingStage = "Building A4 PDF from $appName notes..."
            statusMessage = ""
            val safeTitle = pdfTitleHint.trim().ifBlank { latestChat.title.ifBlank { "Study Notes" } }
            viewModelScope.launch {
                val pdfOut = withContext(Dispatchers.IO) {
                    val res = GuruPdfGenerator.createNotesPdf(
                        context = appCtx,
                        title = safeTitle,
                        markdownBody = replyText,
                        localImagePaths = emptyList(),
                        remoteImages = emptyList(),
                        sources = emptyList()
                    )
                    if (res.isFailure) return@withContext Result.failure<Pair<File, String>>(res.exceptionOrNull()!!)
                    val file = res.getOrThrow()
                    val savedWhere = GuruPdfGenerator.saveFileToDownloads(appCtx, file, "application/pdf")
                        .getOrDefault("Downloads/SmartFocusAI/${file.name}")
                    Result.success(file to savedWhere)
                }
                val freshChat = chats.firstOrNull { it.id == targetChatId }
                if (freshChat != null) {
                    val msg = if (pdfOut.isSuccess) {
                        val (file, savedWhere) = pdfOut.getOrThrow()
                        GuruChatMessage(
                            text = "${prefix}Your PDF **\"$safeTitle\"** is ready (generated via **$appName** — saved to `$savedWhere`).\n\n$replyText",
                            isUser = false,
                            pdfFilePath = file.absolutePath,
                            pdfTitle = safeTitle,
                            imageEngineLabel = "Via $appName (Phone AI)"
                        )
                    } else {
                        GuruChatMessage(
                            text = bodyWithBadge + "\n\n*(PDF build error: ${pdfOut.exceptionOrNull()?.message})*",
                            isUser = false,
                            imageEngineLabel = "Via $appName (Phone AI)"
                        )
                    }
                    updateAndPersistChats(
                        listOf(freshChat.copy(updatedAt = System.currentTimeMillis(), messages = freshChat.messages + msg)) +
                            chats.filterNot { it.id == targetChatId }
                    )
                    currentChatId = targetChatId
                    screen = "chat"
                }
                loading = false
                loadingStage = "Thinking..."
            }
        } else {
            val updated = latestChat.copy(
                updatedAt = System.currentTimeMillis(),
                messages = latestChat.messages + GuruChatMessage(
                    text = bodyWithBadge,
                    isUser = false,
                    imageEngineLabel = "Via $appName (Phone AI)"
                )
            )
            updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetChatId })
            currentChatId = targetChatId
            screen = "chat"
            statusMessage = ""
        }
    }

    fun tryAutoDetectDelegatedImage(onNeedManualPicker: () -> Unit) {
        val session = InstalledAiAppBridge.getActiveSession()
        if (session == null) {
            activeDelegationUi = null
            onNeedManualPicker()
            return
        }
        viewModelScope.launch {
            val newestUri = withContext(Dispatchers.IO) {
                InstalledAiAppBridge.findNewestExternalImageSince(appCtx, session.startedAtMs)
            }
            if (newestUri != null) {
                importDelegatedImageUri(newestUri)
            } else {
                onNeedManualPicker()
            }
        }
    }

    fun syncActiveDelegationOnResume() {
        refreshDetectedChatAiName()
        // First consume any result auto-captured by AppBlockerService!
        if (InstalledAiAppBridge.pendingDeliveredResult != null) {
            consumePendingDeliveredResult()
            return
        }
        val session = InstalledAiAppBridge.getActiveSession()
        activeDelegationUi = session
        if (session == null) return

        // If Accessibility hit limit, timeout, login gate, or user tapped "Instant In-App",
        // automatically finish right inside AI Tutor chat (never strand user outside!)
        if (session.allAppsLimitedFallback || session.silentFallbackToInApp) {
            InstalledAiAppBridge.clearSession()
            activeDelegationUi = null
            if (!loading) {
                if (session.taskType == DelegationTaskType.IMAGE) {
                    runBuiltInImageFallback(session.chatId, session.displayPrompt, session.fullImagePrompt)
                } else {
                    fallbackActiveChatToApiIfPossible(session)
                }
            }
            return
        }

        // If MediaStore read access is already granted for IMAGE tasks, auto-import newest saved image
        if (session.taskType == DelegationTaskType.IMAGE &&
            InstalledAiAppBridge.hasMediaImagesPermission(appCtx) &&
            !processingImage
        ) {
            viewModelScope.launch {
                val newestUri = withContext(Dispatchers.IO) {
                    InstalledAiAppBridge.findNewestExternalImageSince(appCtx, session.startedAtMs)
                }
                if (newestUri != null && InstalledAiAppBridge.getActiveSession()?.id == session.id) {
                    importDelegatedImageUri(newestUri)
                }
            }
        }
    }

    fun importDelegatedImageUri(uri: Uri) {
        val session = InstalledAiAppBridge.getActiveSession()
        val targetChatId = session?.chatId ?: currentChatId
        if (targetChatId == null) {
            createNewChat()
            attachGalleryUri(uri)
            return
        }
        importResolvedDelegatedImage(
            uri = uri,
            targetChatId = targetChatId,
            appName = session?.targetAppName ?: "Installed AI App",
            displayPrompt = session?.displayPrompt?.takeIf { it.isNotBlank() } ?: "your request",
            rotatedFromAppName = session?.rotatedFromAppName
        )
    }

    private fun importResolvedDelegatedImage(
        uri: Uri,
        targetChatId: String,
        appName: String,
        displayPrompt: String,
        rotatedFromAppName: String?
    ) {
        if (processingImage) return
        processingImage = true
        statusMessage = ""
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { AiTutorStorage.saveCompressedImageFromUri(appCtx, uri) }
            }
            processingImage = false
            if (saved.isSuccess) {
                val (localPath, mime) = saved.getOrThrow()
                val latestChat = chats.firstOrNull { it.id == targetChatId }
                if (latestChat != null) {
                    val rotatedPrefix = rotatedFromAppName?.let {
                        "*($it limit reached — auto-switched to $appName)*\n\n"
                    }.orEmpty()
                    val caption = buildString {
                        append(rotatedPrefix)
                        append("Here is your generated image via **")
                        append(appName)
                        append("** for **")
                        append(displayPrompt.take(120))
                        append("**.\n\n*Agar aur badhiya chahiye to likhein: “nahi aur badhiya banao” ya “dusre AI se banao”.*")
                    }
                    val updatedChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + GuruChatMessage(
                            text = caption,
                            isUser = false,
                            imagePath = localPath,
                            imageMimeType = mime,
                            isGeneratedImage = true,
                            imageEngineLabel = "Via $appName (Phone App)",
                            imagePromptUsed = displayPrompt
                        )
                    )
                    updateAndPersistChats(listOf(updatedChat) + chats.filterNot { it.id == targetChatId })
                    currentChatId = targetChatId
                    screen = "chat"
                }
                InstalledAiAppBridge.clearSession()
                activeDelegationUi = null
            } else {
                statusMessage = "Could not import image: ${saved.exceptionOrNull()?.message ?: "Unknown error"}"
            }
        }
    }

    private fun runBuiltInImageFallback(
        targetChatId: String,
        displayPrompt: String,
        enginePrompt: String
    ) {
        if (loading) return
        val geminiKeyCopy = savedKeys["gemini"].orEmpty()
        val openAiKeyCopy = savedKeys["openai"].orEmpty()
        val imgKeyCopy = savedImageApiKey
        val imgAccCopy = savedImageAccountId
        loading = true
        loadingStage = "Generating AI image (built-in)..."
        viewModelScope.launch {
            val genRes = withContext(Dispatchers.IO) {
                GuruImageGenerator.generate(
                    context = appCtx,
                    prompt = enginePrompt.ifBlank { displayPrompt },
                    preferredEngine = ImageGenEngine.AUTO,
                    geminiApiKey = geminiKeyCopy,
                    openAiApiKey = openAiKeyCopy,
                    dedicatedImageApiKey = imgKeyCopy,
                    dedicatedImageAccountId = imgAccCopy
                )
            }
            val latestChat = chats.firstOrNull { it.id == targetChatId }
            if (genRes.isSuccess && latestChat != null) {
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
                val finalChat = latestChat.copy(
                    updatedAt = System.currentTimeMillis(),
                    messages = latestChat.messages + GuruChatMessage(
                        text = caption,
                        isUser = false,
                        imagePath = out.localPath,
                        imageMimeType = "image/jpeg",
                        isGeneratedImage = true,
                        imageEngineLabel = out.engineLabel,
                        imagePromptUsed = displayPrompt
                    )
                )
                updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                statusMessage = ""
            } else if (genRes.isFailure) {
                statusMessage = "Image generation failed: ${genRes.exceptionOrNull()?.message ?: "Unknown error"}"
            }
            loading = false
            loadingStage = "Thinking..."
        }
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
            var delegatedToPhoneApp = false
            if (preferredImageEngine == ImageGenEngine.PHONE_AI_APPS && !wantsPdf) {
                val nextAttempt = (lastImageAttemptByChat[targetChatId] ?: 0) + 1
                lastImageAttemptByChat[targetChatId] = nextAttempt
                delegatedToPhoneApp = prepareFlashDelegationIfAvailable(
                    chatId = targetChatId,
                    userPrompt = userQuestion,
                    displayPrompt = GuruIntentRouter.extractImageGenerationPrompt(userQuestion),
                    fullImagePrompt = promptToGenerate,
                    attemptNumber = nextAttempt,
                    isRefinement = nextAttempt > 1
                )
            }
            if (delegatedToPhoneApp) {
                if (cleanText.isBlank()) {
                    cleanText = "Installed AI app ke zariye image taiyar ki ja rahi hai…"
                }
                webSources = emptyList()
            } else {
                loadingStage = "Generating AI image..."
                val imgKeyCopy = savedImageApiKey
                val imgAccCopy = savedImageAccountId
                val genRes = withContext(Dispatchers.IO) {
                    GuruImageGenerator.generate(
                        context = appCtx,
                        prompt = promptToGenerate,
                        preferredEngine = if (preferredImageEngine == ImageGenEngine.PHONE_AI_APPS) ImageGenEngine.AUTO else preferredImageEngine,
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
        val lockedPhoneProviderId = if (routeMode == AiChatRouteMode.PHONE_AI) {
            resolveMatchingConnectedApiProviderId(preferredChatAiPkg)
        } else null
        val effectiveProvider = if (lockedPhoneProviderId != null) {
            allProviders().firstOrNull { it.id == lockedPhoneProviderId } ?: provider
        } else provider
        val providerConnected = isProviderSavedConnected(effectiveProvider.id)
        val wantsPdf = GuruIntentRouter.isPdfExportRequest(lastQuestion)
        val wantsSlides = GuruIntentRouter.isSlidesExportRequest(lastQuestion)
        // Strict No-Overlay Policy: never pop up "Connecting to Gemini/ChatGPT" on regenerate either!
        val usePhoneAiForChat = false
        val useDirectGoogleForChat = !isExplicitImageGen && !hasImg && (
            routeMode == AiChatRouteMode.GOOGLE_DIRECT ||
                (routeMode == AiChatRouteMode.PHONE_AI && lockedPhoneProviderId == null) ||
                (routeMode == AiChatRouteMode.API_WITH_PHONE_FALLBACK && !providerConnected)
            )
        if (!isExplicitImageGen && !providerConnected && !useDirectGoogleForChat) {
            statusMessage = "Please add an API key in Settings (or switch mode to Direct Google)."
            return
        }

        val apiKey = savedKeys[effectiveProvider.id].orEmpty()
        val model = savedModels[effectiveProvider.id].orEmpty().ifBlank { effectiveProvider.defaultModel }
        val customEndpoint = savedCustomUrl
        val tavilyKeyCopy = savedTavilyKey
        val geminiKeyCopy = savedKeys["gemini"].orEmpty()
        val openAiKeyCopy = savedKeys["openai"].orEmpty()
        val selectedEngine = when {
            hasReadyDedicatedImageKey() && (imageGenEngine == ImageGenEngine.PHONE_AI_APPS || imageGenEngine == ImageGenEngine.AUTO || imageGenEngine == ImageGenEngine.DEDICATED_KEY) ->
                if (imageGenEngine == ImageGenEngine.DEDICATED_KEY) ImageGenEngine.DEDICATED_KEY else ImageGenEngine.AUTO
            routeMode == AiChatRouteMode.PHONE_AI -> ImageGenEngine.PHONE_AI_APPS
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
            usePhoneAiForChat -> "Answering via connected AI..."
            useDirectGoogleForChat -> "Fetching from Google directly..."
            shouldAutoWeb -> "Searching the web..."
            else -> "Thinking..."
        }
        statusMessage = ""
        val targetId = targetChat.id

        viewModelScope.launch {
            if (usePhoneAiForChat) {
                val lastUserMsg = targetChat.messages[lastUserIdx]
                val contextualPrompt = InstalledAiAppBridge.buildConversationAwarePrompt(
                    previousMessages = targetChat.messages.take(lastUserIdx),
                    currentQuestion = lastQuestion,
                    docName = lastUserMsg.documentName,
                    docText = lastUserMsg.documentText
                )
                val started = prepareFlashDelegationIfAvailable(
                    chatId = targetId,
                    userPrompt = lastQuestion,
                    displayPrompt = lastQuestion,
                    fullImagePrompt = contextualPrompt,
                    attemptNumber = 2,
                    isRefinement = true,
                    taskType = if (wantsPdf) DelegationTaskType.PDF else DelegationTaskType.CHAT,
                    pdfTitleHint = targetChat.title
                )
                if (started) {
                    loading = false
                    loadingStage = "Thinking..."
                    return@launch
                }
            }
            if (useDirectGoogleForChat || usePhoneAiForChat) {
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
            if (isExplicitImageGen && selectedEngine == ImageGenEngine.PHONE_AI_APPS) {
                val nextAttempt = (lastImageAttemptByChat[targetId] ?: 1) + 1
                lastImageAttemptByChat[targetId] = nextAttempt
                val display = GuruIntentRouter.extractImageGenerationPrompt(lastQuestion)
                val upgraded = InstalledAiAppBridge.buildRefinedImagePrompt(display, "", nextAttempt)
                val prepared = prepareFlashDelegationIfAvailable(
                    chatId = targetId,
                    userPrompt = lastQuestion,
                    displayPrompt = display,
                    fullImagePrompt = upgraded,
                    attemptNumber = nextAttempt,
                    isRefinement = true,
                    preferPreinstalled = true,
                    reasonBanner = "Attempt #$nextAttempt · Regenerating higher-quality image via installed AI app."
                )
                if (prepared) {
                    loading = false
                    loadingStage = "Thinking..."
                    return@launch
                }
            }
            val outcome = if (isExplicitImageGen) {
                generateImageTurn(
                    rawQuestion = lastQuestion,
                    preferredEngine = if (selectedEngine == ImageGenEngine.PHONE_AI_APPS) ImageGenEngine.AUTO else selectedEngine,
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
                var backedUp = !isExplicitImageGen && !hasImg &&
                    routeMode == AiChatRouteMode.API_WITH_PHONE_FALLBACK &&
                    prepareFlashDelegationIfAvailable(
                        chatId = targetId,
                        userPrompt = lastQuestion,
                        displayPrompt = lastQuestion,
                        fullImagePrompt = lastQuestion,
                        attemptNumber = 2,
                        isRefinement = true,
                        taskType = if (wantsPdf) DelegationTaskType.PDF else DelegationTaskType.CHAT,
                        pdfTitleHint = targetChat.title,
                        autoFromApiFailure = true
                    )
                if (!backedUp && !isExplicitImageGen && !hasImg && routeMode == AiChatRouteMode.API_WITH_PHONE_FALLBACK) {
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
        val sharedUri = InstalledAiAppBridge.pendingSharedImageUri
        if (sharedUri != null) {
            InstalledAiAppBridge.pendingSharedImageUri = null
            vm.screen = "chat"
            vm.importDelegatedImageUri(sharedUri)
            Toast.makeText(context, "Image imported into AI Tutor chat!", Toast.LENGTH_SHORT).show()
        }
    }

    val sharedTxtNonce = MainActivity.sharedTextNonce
    LaunchedEffect(sharedTxtNonce) {
        val sharedTxt = InstalledAiAppBridge.pendingSharedText
        if (sharedTxt != null) {
            InstalledAiAppBridge.pendingSharedText = null
            vm.screen = "chat"
            vm.importDelegatedTextReply(sharedTxt, fromExternalShare = true)
            Toast.makeText(context, "Reply imported into AI Tutor chat!", Toast.LENGTH_SHORT).show()
        }
    }

    val deliveredNonce = MainActivity.delegationResultNonce
    LaunchedEffect(deliveredNonce) {
        if (InstalledAiAppBridge.pendingDeliveredResult != null) {
            vm.screen = "chat"
            vm.consumePendingDeliveredResult()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.syncActiveDelegationOnResume()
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

    val delegatedImagePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            vm.importDelegatedImageUri(uri)
        }
    }

    val pendingFlash = vm.pendingFlashDelegation
    if (pendingFlash != null) {
        AiDelegationFlashOverlay(
            pending = pendingFlash,
            onLaunchApp = { chosenApp ->
                Toast.makeText(
                    context,
                    "Connected to ${chosenApp.displayName} in background...",
                    Toast.LENGTH_SHORT
                ).show()
                vm.confirmLaunchFlashDelegation(chosenApp)
            },
            onUseBuiltInLightAi = {
                Toast.makeText(context, "Using lightweight built-in AI...", Toast.LENGTH_SHORT).show()
                vm.fallbackFlashDelegationToBuiltIn()
            },
            onCancel = { vm.cancelFlashDelegation() }
        )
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
                        "Only Google Direct · In-App"
                    }
                    AiChatRouteMode.PHONE_AI -> {
                        val chosen = when (vm.preferredChatAiPkg) {
                            InstalledAiAppBridge.GEMINI_PACKAGE -> "Gemini"
                            InstalledAiAppBridge.CHATGPT_PACKAGE -> "ChatGPT"
                            else -> vm.installedDashboardAiApps
                                .firstOrNull { it.packageName == vm.preferredChatAiPkg }
                                ?.displayName
                                ?: vm.primaryChatAiLabel.ifBlank { "Google Direct" }
                        }
                        val hasOfficialKey = vm.resolveMatchingConnectedApiProviderId(vm.preferredChatAiPkg) != null
                        if (hasOfficialKey) "Only $chosen · Official API" else "Only $chosen · Free In-App"
                    }
                    AiChatRouteMode.API_WITH_PHONE_FALLBACK,
                    AiChatRouteMode.API_ONLY -> {
                        if (availableProviders.isNotEmpty()) {
                            "API Key: ${activeProvider.name}"
                        } else {
                            "Google Direct Ready (No Key Needed)"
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
                    // 1) Aurora Hero Command Card with instant keyless status & inline "Ask anything…" bar
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            accent.copy(alpha = 0.28f),
                                            FocusPalette.Cyan.copy(alpha = 0.11f),
                                            FocusPalette.Surface
                                        )
                                    )
                                )
                                .border(
                                    width = 1.dp,
                                    brush = FocusPalette.glassBorder(accent = accent, topAlpha = 0.58f, bottomAlpha = 0.12f),
                                    shape = RoundedCornerShape(24.dp)
                                )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(
                                                Brush.linearGradient(listOf(accent, FocusPalette.CyanDeep)),
                                                RoundedCornerShape(13.dp)
                                            )
                                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(13.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = Color.White,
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
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Surface(
                                                color = FocusPalette.Emerald.copy(alpha = 0.16f),
                                                shape = RoundedCornerShape(99.dp),
                                                border = BorderStroke(1.dp, FocusPalette.Emerald.copy(alpha = 0.45f))
                                            ) {
                                                Text(
                                                    text = "FREE",
                                                    color = FocusPalette.Emerald,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .background(FocusPalette.Emerald, CircleShape)
                                            )
                                            Text(
                                                text = activeEngineLabel,
                                                color = FocusPalette.Emerald,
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
                                            .size(36.dp)
                                            .background(FocusPalette.Card.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                                    ) {
                                        Icon(
                                            Icons.Default.Extension,
                                            contentDescription = "Connectors",
                                            tint = if (vm.isGoogleDriveConnected) FocusPalette.Emerald else FocusPalette.Cyan,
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
                                            .size(36.dp)
                                            .background(FocusPalette.Card.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                                    ) {
                                        Icon(
                                            Icons.Default.Settings,
                                            contentDescription = "API Settings",
                                            tint = FocusPalette.TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Inline Genspark-style instant ask bar (jumps straight into chat & answers fast)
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
                                        shape = RoundedCornerShape(14.dp),
                                        placeholder = {
                                            Text(
                                                text = "Ask anything — zero API key...",
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(onSend = { launchDashboardQuestion() }),
                                        colors = tutorTextFieldColors()
                                    )
                                    Surface(
                                        color = accent,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clickable { launchDashboardQuestion() }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (dashboardPrompt.isNotBlank()) Icons.AutoMirrored.Filled.Send else Icons.Default.Add,
                                                contentDescription = if (dashboardPrompt.isNotBlank()) "Ask AI" else "New Chat",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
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
                                            color = FocusPalette.Card.copy(alpha = 0.92f),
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
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Pick your AI or race all in parallel (first reply wins)",
                                            color = FocusPalette.TextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                    IconButton(
                                        onClick = { vm.refreshDetectedChatAiName() },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = "Refresh installed AI apps",
                                            tint = FocusPalette.TextSecondary,
                                            modifier = Modifier.size(16.dp)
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
                                        color = if (isAutoRace) FocusPalette.Cyan.copy(alpha = 0.22f) else FocusPalette.Card,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isAutoRace) FocusPalette.Cyan else FocusPalette.BorderStrong
                                        ),
                                        modifier = Modifier.clickable {
                                            vm.updateMultiAiRaceEnabled(true)
                                            vm.updateChatRouteMode(AiChatRouteMode.GOOGLE_DIRECT)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (isAutoRace) {
                                                Icon(Icons.Default.Check, null, tint = FocusPalette.Cyan, modifier = Modifier.size(13.dp))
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
                                    val isGoogleDirectOnly = vm.chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT && !vm.multiAiRaceEnabled
                                    Surface(
                                        color = if (isGoogleDirectOnly) FocusPalette.Emerald.copy(alpha = 0.20f) else FocusPalette.Card,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isGoogleDirectOnly) FocusPalette.Emerald else FocusPalette.BorderStrong
                                        ),
                                        modifier = Modifier.clickable {
                                            vm.updateMultiAiRaceEnabled(false)
                                            vm.updateChatRouteMode(AiChatRouteMode.GOOGLE_DIRECT)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (isGoogleDirectOnly) Icons.Default.Check else Icons.Default.Language,
                                                null,
                                                tint = FocusPalette.Emerald,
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
                                    val isGeminiLocked = vm.chatRouteMode == AiChatRouteMode.PHONE_AI &&
                                        vm.preferredChatAiPkg == InstalledAiAppBridge.GEMINI_PACKAGE
                                    Surface(
                                        color = if (isGeminiLocked) FocusPalette.Blue.copy(alpha = 0.24f) else FocusPalette.Card,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isGeminiLocked) FocusPalette.Blue else FocusPalette.BorderStrong
                                        ),
                                        modifier = Modifier.clickable {
                                            vm.selectSingleAiChoice(InstalledAiAppBridge.GEMINI_PACKAGE)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (isGeminiLocked) Icons.Default.Check else Icons.Default.AutoAwesome,
                                                null,
                                                tint = FocusPalette.Blue,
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
                                    val isChatGptLocked = vm.chatRouteMode == AiChatRouteMode.PHONE_AI &&
                                        vm.preferredChatAiPkg == InstalledAiAppBridge.CHATGPT_PACKAGE
                                    Surface(
                                        color = if (isChatGptLocked) accent.copy(alpha = 0.24f) else FocusPalette.Card,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isChatGptLocked) accent else FocusPalette.BorderStrong
                                        ),
                                        modifier = Modifier.clickable {
                                            vm.selectSingleAiChoice(InstalledAiAppBridge.CHATGPT_PACKAGE)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (isChatGptLocked) Icons.Default.Check else Icons.Default.AutoAwesome,
                                                null,
                                                tint = accent,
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

                                    // Dynamic pills: any other unique installed AI apps on this phone
                                    vm.installedDashboardAiApps
                                        .filterNot {
                                            it.packageName == InstalledAiAppBridge.GEMINI_PACKAGE ||
                                                it.packageName == InstalledAiAppBridge.CHATGPT_PACKAGE ||
                                                it.packageName == InstalledAiAppBridge.GOOGLE_APP_PACKAGE
                                        }
                                        .forEach { appInfo ->
                                            val selected = vm.chatRouteMode == AiChatRouteMode.PHONE_AI &&
                                                vm.preferredChatAiPkg == appInfo.packageName
                                            Surface(
                                                color = if (selected) accent.copy(alpha = 0.24f) else FocusPalette.Card,
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    when {
                                                        selected -> accent
                                                        appInfo.isLimited -> FocusPalette.Amber.copy(alpha = 0.55f)
                                                        else -> FocusPalette.BorderStrong
                                                    }
                                                ),
                                                modifier = Modifier.clickable {
                                                    vm.selectDashboardAiApp(appInfo)
                                                }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        if (selected) Icons.Default.Check else Icons.Default.PhoneAndroid,
                                                        null,
                                                        tint = if (selected) accent else FocusPalette.TextSecondary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = appInfo.displayName,
                                                        color = if (selected) Color.White else FocusPalette.TextPrimary,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }

                                    // Optional BYOK API Key pill
                                    val isApiKey = vm.chatRouteMode == AiChatRouteMode.API_WITH_PHONE_FALLBACK ||
                                        vm.chatRouteMode == AiChatRouteMode.API_ONLY
                                    Surface(
                                        color = if (isApiKey) FocusPalette.Amber.copy(alpha = 0.20f) else FocusPalette.Card,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isApiKey) FocusPalette.Amber else FocusPalette.BorderStrong
                                        ),
                                        modifier = Modifier.clickable {
                                            if (availableProviders.isNotEmpty()) {
                                                vm.updateChatRouteMode(AiChatRouteMode.API_WITH_PHONE_FALLBACK)
                                            } else {
                                                expandAllProviders = false
                                                vm.screen = "settings"
                                            }
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                if (isApiKey) Icons.Default.Check else Icons.Default.Key,
                                                null,
                                                tint = FocusPalette.Amber,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = if (availableProviders.isNotEmpty()) activeProvider.name else "API Key",
                                                color = if (isApiKey) Color.White else FocusPalette.TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }

                                val selectorFootNote = when (vm.chatRouteMode) {
                                    AiChatRouteMode.GOOGLE_DIRECT -> if (vm.multiAiRaceEnabled) {
                                        "Zero popup · stays 100% inside chat. Fast parallel engines race and first reply wins."
                                    } else {
                                        "Locked strictly to Google Direct inside chat — zero popup, no switching to other AIs."
                                    }
                                    AiChatRouteMode.PHONE_AI -> {
                                        val chosen = when (vm.preferredChatAiPkg) {
                                            InstalledAiAppBridge.GEMINI_PACKAGE -> "Gemini"
                                            InstalledAiAppBridge.CHATGPT_PACKAGE -> "ChatGPT"
                                            else -> vm.installedDashboardAiApps
                                                .firstOrNull { it.packageName == vm.preferredChatAiPkg }
                                                ?.displayName ?: "Selected AI"
                                        }
                                        val hasKey = vm.resolveMatchingConnectedApiProviderId(vm.preferredChatAiPkg) != null
                                        if (hasKey) {
                                            "Locked strictly to $chosen (Official API connected) — zero popup, no other AI mixed."
                                        } else {
                                            "Locked strictly to $chosen personality in-chat (zero popup). Add API key in Settings for images, PDFs & official API."
                                        }
                                    }
                                    AiChatRouteMode.API_WITH_PHONE_FALLBACK,
                                    AiChatRouteMode.API_ONLY ->
                                        "Using your encrypted personal API key (zero popup, works for images & PDFs)."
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
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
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
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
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

                    // 4) Core Workspace 2x2 Grid + Dedicated Connectors Card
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
                                    subtitle = "Free Google · No key",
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
                                    subtitle = "Optional BYOK keys",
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

                            TutorFeatureCard(
                                title = "Connectors",
                                subtitle = if (vm.isGoogleDriveConnected) {
                                    vm.googleAccountEmail.ifBlank { "15 GB Google Drive Connected" }
                                } else {
                                    "15 GB Google Drive, Keep, Slides & AI Apps"
                                },
                                icon = Icons.Default.Extension,
                                gradientColors = listOf(Color(0xFF0A3A52), Color(0xFF0E1D33)),
                                borderColor = FocusPalette.Cyan.copy(alpha = 0.6f),
                                iconBg = FocusPalette.CyanDeep,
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
                                        color = Color.White,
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
                                            color = Color.White,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold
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

                    val waitingDelegation = vm.activeDelegationUi
                    if (waitingDelegation != null &&
                        (currentChat == null || waitingDelegation.chatId == currentChat.id)
                    ) {
                        ActiveAiDelegationBannerCard(
                            session = waitingDelegation,
                            onImportImage = {
                                vm.tryAutoDetectDelegatedImage(
                                    onNeedManualPicker = {
                                        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                        FocusSessionStore.markAllowedExternalLaunch()
                                        delegatedImagePickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                            },
                            onPasteTextReply = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                val clipTxt = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                vm.importDelegatedTextReply(clipTxt, fromExternalShare = false)
                            },
                            onReopenApp = {
                                if (vm.reopenActiveDelegatedApp()) {
                                    Toast.makeText(
                                        context,
                                        "Syncing with ${waitingDelegation.targetAppName}...",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onMarkLimitSwitchNext = {
                                vm.markActiveDelegationLimitAndSwitchNext()
                            },
                            onUseBuiltInFallback = {
                                vm.useBuiltInForActiveDelegation()
                            },
                            canTryApiKey = vm.hasActiveProviderApiKey(),
                            onTryApiKey = {
                                vm.fallbackActiveChatDelegationToApiKey()
                            },
                            onDismiss = { vm.dismissActiveDelegation() }
                        )
                    }

                    // Compact quick-controls strip inside chat (Phone AI / API Key switcher + Auto Web + Web Photos + PDF)
                    var showRouteMenu by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // In-Chat Direct Google / Connected Phone AI / API Key source selector
                        val routeMode = vm.chatRouteMode
                        val isGoogleDirect = routeMode == AiChatRouteMode.GOOGLE_DIRECT
                        val isPhoneMode = routeMode == AiChatRouteMode.PHONE_AI
                        val isAutoBackup = routeMode == AiChatRouteMode.API_WITH_PHONE_FALLBACK
                        val isHighlighted = isGoogleDirect || isPhoneMode || isAutoBackup
                        val chipColor = when (routeMode) {
                            AiChatRouteMode.GOOGLE_DIRECT -> FocusPalette.Emerald
                            AiChatRouteMode.PHONE_AI -> FocusPalette.Violet
                            AiChatRouteMode.API_WITH_PHONE_FALLBACK -> FocusPalette.Cyan
                            AiChatRouteMode.API_ONLY -> FocusPalette.TextMuted
                        }
                        val preferredLabel = vm.primaryChatAiLabel.takeIf { it.isNotBlank() }?.let { raw ->
                            when {
                                raw.contains("ChatGPT", ignoreCase = true) -> "ChatGPT"
                                raw.contains("Gemini", ignoreCase = true) -> "Gemini"
                                raw.contains("Copilot", ignoreCase = true) -> "Copilot"
                                raw.contains("Google", ignoreCase = true) -> "Google"
                                else -> raw.take(12)
                            }
                        }
                        val routeChipText = when (routeMode) {
                            AiChatRouteMode.GOOGLE_DIRECT -> "Google · Direct"
                            AiChatRouteMode.PHONE_AI ->
                                if (preferredLabel != null) "AI · $preferredLabel" else "Connected AI"
                            AiChatRouteMode.API_WITH_PHONE_FALLBACK ->
                                if (preferredLabel != null) "Auto · API+$preferredLabel" else "Auto · API+Free"
                            AiChatRouteMode.API_ONLY -> "API Key"
                        }
                        Box {
                            Surface(
                                color = if (isHighlighted) chipColor.copy(alpha = 0.2f) else FocusPalette.Surface,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isHighlighted) chipColor.copy(alpha = 0.78f) else FocusPalette.Border
                                ),
                                modifier = Modifier.clickable {
                                    vm.refreshDetectedChatAiName()
                                    showRouteMenu = true
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 9.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = when (routeMode) {
                                            AiChatRouteMode.GOOGLE_DIRECT -> Icons.Default.Language
                                            AiChatRouteMode.PHONE_AI -> Icons.Default.PhoneAndroid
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
                                modifier = Modifier.background(FocusPalette.Surface)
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
                                                    AiChatRouteMode.PHONE_AI -> Icons.Default.PhoneAndroid
                                                    AiChatRouteMode.API_WITH_PHONE_FALLBACK -> Icons.Default.AutoAwesome
                                                    AiChatRouteMode.API_ONLY -> Icons.Default.Key
                                                },
                                                contentDescription = null,
                                                tint = if (chosen) FocusPalette.Emerald else FocusPalette.TextMuted,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        },
                                        trailingIcon = if (chosen) {
                                            { Icon(Icons.Default.Check, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(15.dp)) }
                                        } else null,
                                        onClick = {
                                            vm.updateChatRouteMode(mode)
                                            showRouteMenu = false
                                            Toast.makeText(context, "Mode: ${mode.label}", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }

                                val chatApps = InstalledAiAppBridge.discoverInstalledAiApps(
                                    context,
                                    taskType = DelegationTaskType.CHAT
                                )
                                if (chatApps.isNotEmpty()) {
                                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.6f))
                                    chatApps.take(6).forEachIndexed { idx, app ->
                                        val isTop = idx == 0 && !app.isLimited
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = when {
                                                        app.isLimited -> "${app.displayName} (Limit · tap to reset)"
                                                        isTop -> "★ ${app.displayName} (Chat #1)"
                                                        else -> "Use ${app.displayName} for Chat"
                                                    },
                                                    color = when {
                                                        app.isLimited -> FocusPalette.Rose
                                                        isTop -> FocusPalette.Emerald
                                                        else -> FocusPalette.TextSecondary
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isTop) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                if (app.isLimited) {
                                                    InstalledAiAppBridge.clearAppLimit(context, app.packageName)
                                                    Toast.makeText(context, "${app.displayName} limit cleared", Toast.LENGTH_SHORT).show()
                                                    vm.refreshDetectedChatAiName()
                                                } else {
                                                    vm.selectDashboardAiApp(app)
                                                    Toast.makeText(context, "Locked to ${app.displayName} (in-chat)", Toast.LENGTH_SHORT).show()
                                                }
                                                showRouteMenu = false
                                            }
                                        )
                                    }
                                }

                                HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.6f))
                                val accOk = AccessibilityHelper.isEnabled(context)
                                val ovOk = AccessibilityHelper.hasOverlayPermission(context)
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = when {
                                                !vm.seamlessCoverEnabled -> "Hide AI App Screen: OFF (tap to turn ON)"
                                                accOk && ovOk -> "Hide AI App Screen: ON ✓ (Seamless)"
                                                !accOk -> "Enable Accessibility for No-Open mode"
                                                else -> "Enable Overlay for No-Open mode"
                                            },
                                            color = if (vm.seamlessCoverEnabled && accOk && ovOk) FocusPalette.Emerald else FocusPalette.Amber,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    onClick = {
                                        showRouteMenu = false
                                        when {
                                            !vm.seamlessCoverEnabled -> vm.updateSeamlessCoverEnabled(true)
                                            !accOk -> AccessibilityHelper.openSettings(context)
                                            !ovOk -> AccessibilityHelper.openOverlaySettings(context)
                                            else -> vm.updateSeamlessCoverEnabled(false)
                                        }
                                    }
                                )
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
    // Open, ChatGPT-style editorial layout with crisp Markdown, Unicode math, real web diagrams,
    // downloadable AI-generated images, inline PDF/Slides exports, and Google Keep/Slides/Drive actions.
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
                        leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(17.dp)) },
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
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(112.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(colors = gradientColors))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        borderColor.copy(alpha = 0.85f),
                        borderColor.copy(alpha = 0.25f)
                    )
                ),
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .padding(14.dp)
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
                        .background(iconBg.copy(alpha = 0.26f), RoundedCornerShape(12.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                }
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(Color.White.copy(alpha = 0.08f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = FocusPalette.TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = FocusPalette.TextPrimary.copy(alpha = 0.74f),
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
