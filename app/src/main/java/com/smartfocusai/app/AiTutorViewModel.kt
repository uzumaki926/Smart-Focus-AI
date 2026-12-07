package com.smartfocusai.app

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

private const val GURU_PREFS = "smart_focus_ai_tutor"
private const val GURU_LEGACY_GEMINI_KEY = "gemini_api_key"
private const val GURU_TAVILY_KEY = "tavily_search_api_key"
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
    var loadingStage by mutableStateOf("Thinking...")
        private set
    var streamingReplyText by mutableStateOf("")
        private set
    private var activeGenerationJob: kotlinx.coroutines.Job? = null
    private var activeCancelFlag = java.util.concurrent.atomic.AtomicBoolean(false)
    private var activeGenerationChatId: String = ""

    var savedCloudflareAccountId by mutableStateOf("")
        private set
    var draftCloudflareAccountId by mutableStateOf("")

    var recentWebSearches by mutableStateOf<List<String>>(emptyList())
        private set
    private var webSearchJob: kotlinx.coroutines.Job? = null
    private var pendingHiddenWebContext: String = ""
    private var pendingHiddenWebSources: List<GuruWebSource> = emptyList()
    private var pendingHiddenWebVideos: List<GuruVideoResult> = emptyList()

    var readingDocument by mutableStateOf(false)
        private set
    var processingImage by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf("")
    var statusIsInfo by mutableStateOf(false)

    fun setInfoNotice(msg: String) {
        statusIsInfo = true
        statusMessage = msg
    }

    fun setErrorNotice(msg: String) {
        statusIsInfo = false
        statusMessage = msg
    }

    fun clearStatusNotice() {
        statusIsInfo = false
        statusMessage = ""
    }

    private val persistMutex = Mutex()
    private val pendingPersistChats = java.util.concurrent.atomic.AtomicReference<List<GuruChat>?>(null)

    override fun onCleared() {
        activeCancelFlag.set(true)
        activeGenerationJob?.cancel()
        webSearchJob?.cancel()
        super.onCleared()
    }

    var autoWebSearchEnabled by mutableStateOf(GoogleCloudConnector.isAutoWebSearchEnabled(appCtx))
        private set
    var autoWebImagesEnabled by mutableStateOf(GoogleCloudConnector.isAutoWebImagesEnabled(appCtx))
        private set
    var createPdfMode by mutableStateOf(false)
    var chatRouteMode by mutableStateOf(InAppAiPrefs.getChatRouteMode(appCtx))
        private set
    var selectedPersona by mutableStateOf(InAppAiPrefs.getSelectedPersona(appCtx))
        private set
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
    var webVideos by mutableStateOf<List<GuruVideoResult>>(emptyList())

    val providerTestResults = mutableStateMapOf<String, String>()
    val providerTesting = mutableStateMapOf<String, Boolean>()
    var tavilyStatusMessage by mutableStateOf("")

    init {
        loadSavedProviderConfigs()
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = AiTutorStorage.loadChats(appCtx)
            val savedRecent = runCatching {
                val arr = org.json.JSONArray(metaPrefs.getString("guru_recent_web_searches", "[]"))
                (0 until arr.length()).mapNotNull { i -> arr.optString(i).trim().takeIf { it.isNotEmpty() } }
            }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                chats = loaded
                recentWebSearches = savedRecent.take(8)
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
                    if (provider.id == "cloudflare") {
                        val cfAcc = obj?.optString("accountId", "").orEmpty().trim()
                        savedCloudflareAccountId = cfAcc
                        draftCloudflareAccountId = cfAcc
                    }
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
            GURU_TAVILY_KEY
        )

        val tavily = normalizeSecretKey(SecurePrefs.getString(appCtx, GURU_TAVILY_KEY))
        savedTavilyKey = tavily
        draftTavilyKey = tavily
    }

    private fun persistEncryptedConfigs() {
        val json = JSONObject()
        GURU_PROVIDERS.forEach { provider ->
            val pObj = JSONObject()
                .put("key", savedKeys[provider.id].orEmpty())
                .put("model", savedModels[provider.id].orEmpty().ifBlank { provider.defaultModel })
            if (provider.id == "cloudflare") {
                pObj.put("accountId", savedCloudflareAccountId.trim())
            }
            json.put(provider.id, pObj)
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
        return when (providerId) {
            "custom" -> savedCustomUrl.isNotBlank() && !savedModels["custom"].isNullOrBlank()
            "cloudflare" -> savedCloudflareAccountId.isNotBlank()
            else -> true
        }
    }

    fun availableProviders(): List<GuruProvider> =
        allProviders().filter { isProviderSavedConnected(it.id) }

    fun setActiveProvider(providerId: String) {
        if (!isProviderSavedConnected(providerId)) return
        selectedProviderId = providerId
        metaPrefs.edit().putString(GURU_SELECTED_KEY, providerId).apply()
        clearStatusNotice()
    }

    /** Switches BOTH provider & route mode when user picks a provider from the in-chat top bar dropdown. */
    fun selectApiProviderFromChatBar(providerId: String) {
        if (!isProviderSavedConnected(providerId)) return
        selectedProviderId = providerId
        metaPrefs.edit().putString(GURU_SELECTED_KEY, providerId).apply()
        if (chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT) {
            chatRouteMode = AiChatRouteMode.API_WITH_DIRECT_FALLBACK
            InAppAiPrefs.setChatRouteMode(appCtx, chatRouteMode)
        }
        val pName = allProviders().firstOrNull { it.id == providerId }?.name ?: providerId
        setInfoNotice("Switched chat engine to $pName (API key).")
    }

    /** Switches straight back to Built-in Free AI from the in-chat top bar dropdown. */
    fun selectFreeAiFromChatBar() {
        chatRouteMode = AiChatRouteMode.GOOGLE_DIRECT
        InAppAiPrefs.setChatRouteMode(appCtx, chatRouteMode)
        val (_, label) = resolveActivePersonaAndLabel()
        setInfoNotice("Switched chat engine to ${label ?: "Smart Tutor"} (Free in-app AI).")
    }

    /** Formats an entire chat conversation as clean plain text for 1-tap Copy / Share. */
    fun formatWholeChatForCopy(chat: GuruChat): String = buildString {
        append(chat.title.ifBlank { "Smart Focus AI Chat" })
        if (chat.subjectTag.isNotBlank()) append(" [${chat.subjectTag}]")
        append("\n")
        append("─".repeat(32))
        append("\n\n")
        chat.messages.forEach { msg ->
            append(if (msg.isUser) "You:\n" else "AI Tutor:\n")
            append(GuruMathAndMarkdown.toCleanPlainText(msg.text))
            append("\n\n")
        }
    }.trim()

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
        if (provider.id == "cloudflare") {
            val cfCheck = resolveCloudflareWorkersAiUrl(draftCloudflareAccountId)
            if (cfCheck.isFailure) {
                providerTestResults["cloudflare"] =
                    cfCheck.exceptionOrNull()?.message ?: "Enter your Cloudflare Account ID."
                return false
            }
            savedCloudflareAccountId = draftCloudflareAccountId.trim()
            draftCloudflareAccountId = savedCloudflareAccountId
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
                (provider.id == "cloudflare" && draftCloudflareAccountId.trim() != savedCloudflareAccountId) ||
                (provider.id == "custom" && (draftCustomUrl.trim() != savedCustomUrl || draftCustomName.trim() != savedCustomName))
            if (draft.isNotBlank() && draftChanged) {
                if (!saveProvider(provider)) {
                    statusIsInfo = false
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
        clearStatusNotice()
        screen = "dashboard"
        return true
    }

    fun deleteProvider(provider: GuruProvider) {
        savedKeys[provider.id] = ""
        draftKeys[provider.id] = ""
        if (provider.id == "cloudflare") {
            savedCloudflareAccountId = ""
            draftCloudflareAccountId = ""
        }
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
        val customUrl = when (provider.id) {
            "custom" -> {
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
            }
            "cloudflare" -> {
                val cfCheck = resolveCloudflareWorkersAiUrl(draftCloudflareAccountId)
                if (cfCheck.isFailure) {
                    providerTestResults["cloudflare"] = cfCheck.exceptionOrNull()?.message ?: "Invalid Cloudflare Account ID."
                    return
                }
                draftCloudflareAccountId.trim()
            }
            else -> ""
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
        // Atomic latest-wins serialized write prevents out-of-order disk overwrites
        // when two state mutations (e.g. rename + tag) fire back-to-back.
        pendingPersistChats.set(updated)
        viewModelScope.launch(Dispatchers.IO) {
            persistMutex.withLock {
                val snapshot = pendingPersistChats.getAndSet(null) ?: return@withLock
                AiTutorStorage.saveChats(appCtx, snapshot)
            }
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
            statusIsInfo = false
            statusMessage = "Maximum $MAX_CHAT_ATTACHED_IMAGES images can be attached at once."
            return
        }
        processingImage = true
        clearStatusNotice()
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
                statusIsInfo = false
                statusMessage = "Could not save photo: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun attachGalleryUris(uris: List<Uri>) {
        if (processingImage || uris.isEmpty()) return
        val remaining = MAX_CHAT_ATTACHED_IMAGES - selectedImagePaths.size
        if (remaining <= 0) {
            statusIsInfo = false
            statusMessage = "Maximum $MAX_CHAT_ATTACHED_IMAGES images can be attached at once."
            return
        }
        val toProcess = uris.take(remaining)
        val skippedByCap = (uris.size - toProcess.size).coerceAtLeast(0)
        processingImage = true
        clearStatusNotice()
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
                statusIsInfo = false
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
                statusIsInfo = false
                statusMessage = "Could not load selected photo(s)."
            }
        }
    }

    fun attachGalleryUri(uri: Uri) = attachGalleryUris(listOf(uri))

    fun attachDocumentUri(uri: Uri, mimeType: String) {
        if (readingDocument || loading) return
        readingDocument = true
        clearStatusNotice()
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                var savedFile: File? = null
                try {
                    val docName = getGuruDocumentName(appCtx, uri)
                    val file = saveGuruDocument(appCtx, uri)
                    savedFile = file
                    val isPdf = mimeType.contains("pdf", ignoreCase = true) ||
                        file.extension.equals("pdf", true) ||
                        docName.endsWith(".pdf", ignoreCase = true)
                    val pageCount = if (isPdf) getPdfPageCount(file) else 1
                    val extractedResult = runCatching { extractGuruDocumentText(appCtx, file, mimeType) }
                    val extracted = extractedResult.getOrNull()
                    val isScanned = isPdf && (extracted == null || isLikelyScannedPdfText(extracted, pageCount))
                    if (isScanned) {
                        val maxScan = minOf(4, MAX_CHAT_ATTACHED_IMAGES)
                        val renderedPages = renderPdfPagesToVisionImages(appCtx, file, maxPages = maxScan)
                        if (renderedPages.isNotEmpty()) {
                            Result.success(Triple("$docName ($pageCount p)", null as String?, renderedPages))
                        } else {
                            Result.failure(
                                extractedResult.exceptionOrNull()
                                    ?: Exception("Scanned PDF detected, could not render pages.")
                            )
                        }
                    } else if (extracted != null) {
                        Result.success(Triple(docName, extracted, emptyList<Pair<String, String>>()))
                    } else {
                        Result.failure(extractedResult.exceptionOrNull() ?: Exception("Could not read document."))
                    }
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    runCatching { savedFile?.delete() }
                }
            }
            readingDocument = false
            if (outcome.isSuccess) {
                val (docName, extracted, renderedPages) = outcome.getOrThrow()
                if (renderedPages.isNotEmpty()) {
                    clearPendingImage(deleteIfUnused = true)
                    selectedDocumentName = null
                    selectedDocumentText = null
                    selectedImagePaths = renderedPages.map { it.first }.take(MAX_CHAT_ATTACHED_IMAGES)
                    selectedImageMime = "image/jpeg"
                    setInfoNotice("Scanned/handwritten PDF detected ($docName) — converted first ${renderedPages.size} page(s) to images for Vision AI.")
                } else {
                    clearPendingImage(deleteIfUnused = true)
                    selectedDocumentName = docName
                    selectedDocumentText = extracted
                    clearStatusNotice()
                }
            } else {
                statusIsInfo = false
                statusMessage = outcome.exceptionOrNull()?.message ?: "Could not read document."
            }
        }
    }

    fun createNewChat(keepDocument: Boolean = false, initialInput: String = "") {
        currentChatId = ""
        updateMessageInputClamped(initialInput)
        clearPendingImage(deleteIfUnused = true)
        if (!keepDocument) {
            selectedDocumentName = null
            selectedDocumentText = null
        }
        editingMessageIndex = null
        clearStatusNotice()
        screen = "chat"
    }

    fun openExistingChat(chatId: String) {
        currentChatId = chatId
        editingMessageIndex = null
        messageInput = ""
        clearPendingImage(deleteIfUnused = true)
        selectedDocumentName = null
        selectedDocumentText = null
        clearStatusNotice()
        screen = "chat"
    }

    fun startEditingMessage(index: Int, message: GuruChatMessage) {
        if (loading || readingDocument || processingImage) return
        clearPendingImage(deleteIfUnused = true)
        editingMessageIndex = index
        updateMessageInputClamped(message.text)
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
                AiTutorStorage.deleteAttachmentsForChat(appCtx, removed, remaining)
            }
        }
    }

    fun togglePinChat(chatId: String) {
        val updated = chats.map { c ->
            if (c.id == chatId) c.copy(isPinned = !c.isPinned) else c
        }
        updateAndPersistChats(updated)
    }

    fun renameChat(chatId: String, newTitle: String) {
        val clean = newTitle.trim().take(80)
        if (clean.isEmpty()) return
        val updated = chats.map { c ->
            if (c.id == chatId) c.copy(title = clean) else c
        }
        updateAndPersistChats(updated)
    }

    fun setChatSubjectTag(chatId: String, tag: String) {
        val clean = tag.trim().take(24)
        val updated = chats.map { c ->
            if (c.id == chatId) c.copy(subjectTag = clean) else c
        }
        updateAndPersistChats(updated)
    }

    /** Atomically updates both chat title and subject tag in a single state & disk write. */
    fun renameAndTagChat(chatId: String, newTitle: String, tag: String) {
        val cleanTitle = newTitle.trim().take(80)
        val cleanTag = tag.trim().take(24)
        val updated = chats.map { c ->
            if (c.id == chatId) {
                c.copy(
                    title = cleanTitle.ifBlank { c.title },
                    subjectTag = cleanTag
                )
            } else c
        }
        updateAndPersistChats(updated)
    }

    fun stopGenerating() {
        if (!loading) return
        activeCancelFlag.set(true)
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        val partial = streamingReplyText.trim()
        val chatId = activeGenerationChatId
        if (partial.isNotEmpty() && chatId.isNotEmpty()) {
            val latest = chats.firstOrNull { it.id == chatId }
            if (latest != null) {
                val stoppedMsg = GuruChatMessage(
                    text = "$partial\n\n*(Stopped)*",
                    isUser = false
                )
                val finalChat = latest.copy(
                    updatedAt = System.currentTimeMillis(),
                    messages = latest.messages + stoppedMsg
                )
                updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == chatId })
            }
        }
        streamingReplyText = ""
        activeGenerationChatId = ""
        loading = false
        loadingStage = "Thinking..."
        setInfoNotice(if (partial.isNotEmpty()) "Stopped — partial reply kept." else "Generation stopped.")
    }

    fun cancelWebSearch() {
        webSearchJob?.cancel()
        webSearchJob = null
        webSearching = false
        webError = ""
    }

    fun clearRecentWebSearches() {
        recentWebSearches = emptyList()
        metaPrefs.edit().putString("guru_recent_web_searches", "[]").apply()
    }

    private fun recordRecentWebSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        val next = (listOf(clean) + recentWebSearches.filterNot { it.equals(clean, ignoreCase = true) }).take(8)
        recentWebSearches = next
        val arr = org.json.JSONArray()
        next.forEach { arr.put(it) }
        metaPrefs.edit().putString("guru_recent_web_searches", arr.toString()).apply()
    }

    fun summarizeCurrentWebResultsInChat() {
        val q = webQuery.trim().ifBlank { "latest search results" }
        if (webResults.isEmpty() && webVideos.isEmpty()) return
        // Keep the visible chat bubble short & clean while passing full search snippets silently as hidden context!
        val digest = buildString {
            append("Live Web Search Results gathered by user for \"$q\" — summarize into crisp, exam-ready bullet points with source links:\n\n")
            webResults.take(6).forEachIndexed { idx, s ->
                append("${idx + 1}. ${s.title} (${s.url}): ${s.snippet.take(320)}\n")
            }
            if (webVideos.isNotEmpty()) {
                append("\nStudy Videos found:\n")
                webVideos.take(4).forEach { v ->
                    append("- ${v.title} (${v.platform} · ${v.channelOrHost} · ${v.url})\n")
                }
            }
        }
        pendingHiddenWebContext = digest.take(4500)
        pendingHiddenWebSources = webResults.take(6)
        pendingHiddenWebVideos = webVideos.take(4)
        createNewChat(initialInput = "Summarize web results for: \"$q\"")
        sendMessage()
    }

    fun toggleAutoWebSearch(enabled: Boolean) {
        autoWebSearchEnabled = enabled
        GoogleCloudConnector.setAutoWebSearchEnabled(appCtx, enabled)
    }

    fun toggleAutoWebImages(enabled: Boolean) {
        autoWebImagesEnabled = enabled
        GoogleCloudConnector.setAutoWebImagesEnabled(appCtx, enabled)
    }

    /** Updates chat input while strictly enforcing the 2,000-word maximum limit. Returns true if trimmed. */
    fun updateMessageInputClamped(raw: String): Boolean {
        val (clamped, trimmed) = GuruWordLimit.clampToMaxWords(raw, GuruWordLimit.MAX_USER_PROMPT_WORDS)
        messageInput = clamped
        return trimmed
    }

    /** Sends a 1-tap follow-up prompt inside the active chat (e.g. Videos / Simpler / Deep Dive). */
    fun quickSendFollowUp(prompt: String) {
        if (loading || readingDocument || processingImage) return
        updateMessageInputClamped(prompt)
        sendMessage()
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
        webQuery = trimmed
        recordRecentWebSearch(trimmed)
        webSearching = true
        webError = ""
        webResults = emptyList()
        webImages = emptyList()
        webVideos = emptyList()
        webProviderLabel = ""

        val keyCopy = savedTavilyKey
        webSearchJob?.cancel()
        webSearchJob = viewModelScope.launch {
            val webDeferred = withContext(Dispatchers.IO) {
                val webRes = searchGuruWeb(apiKey = keyCopy, query = trimmed, maxResults = 6, includeImages = true)
                val vids = if (GuruIntentRouter.isStudyVideoRequest(trimmed)) {
                    runCatching { searchStudyVideos(keyCopy, trimmed, maxVideos = 4) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                webRes to vids
            }
            val (result, vids) = webDeferred
            webSearching = false
            webVideos = vids
            if (result.isSuccess) {
                val resp = result.getOrThrow()
                webProviderLabel = resp.providerLabel
                webResults = resp.sources
                webImages = resp.images
                if (resp.sources.isEmpty() && resp.images.isEmpty() && vids.isEmpty()) {
                    webError = if (keyCopy.isBlank()) {
                        "No instant summary found for this topic. Try broader terms, or add an optional free Tavily key in Settings for full web search."
                    } else {
                        "No results found. Try different search keywords."
                    }
                }
            } else if (vids.isEmpty()) {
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
        val (clampedQuestion, _) = GuruWordLimit.clampToMaxWords(messageInput.trim(), GuruWordLimit.MAX_USER_PROMPT_WORDS)
        val question = clampedQuestion.trim()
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

        val provider = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        val routeMode = chatRouteMode
        val lockedPersonaProviderId = if (routeMode == AiChatRouteMode.GOOGLE_DIRECT) {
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
        if (!isWholeChatPdf && !isPrevAnswerPdf && !providerConnected && !canUseDirectGoogle) {
            statusIsInfo = false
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
        val customEndpoint = if (effectiveProvider.id == "cloudflare") savedCloudflareAccountId else savedCustomUrl
        val tavilyKeyCopy = savedTavilyKey
        val hiddenWebCtx = pendingHiddenWebContext
        val hiddenWebSrcs = pendingHiddenWebSources
        val hiddenWebVids = pendingHiddenWebVideos
        pendingHiddenWebContext = ""
        pendingHiddenWebSources = emptyList()
        pendingHiddenWebVideos = emptyList()

        val shouldAutoWeb = hiddenWebCtx.isBlank() && autoWebSearchEnabled && GuruIntentRouter.shouldAutoWebSearch(
            effectiveQuestion,
            hasAttachedDocument = !docText.isNullOrBlank(),
            hasAttachedImage = !imagePath.isNullOrBlank()
        )
        val effectiveDocName = docName ?: if (hiddenWebCtx.isNotBlank()) "Web Search Results" else null
        val effectiveDocText = docText ?: hiddenWebCtx.takeIf { it.isNotBlank() }
        val shouldAttachWebImages = autoWebImagesEnabled
        val wantsPdf = pdfModeActive || GuruIntentRouter.isPdfExportRequest(effectiveQuestion)
        val wantsSlides = GuruIntentRouter.isSlidesExportRequest(effectiveQuestion)
        val wantsVideos = !hasImages && GuruIntentRouter.isStudyVideoRequest(effectiveQuestion)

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
        clearStatusNotice()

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
                    statusIsInfo = false
                    statusMessage = "PDF failed: ${pdfOut.exceptionOrNull()?.message ?: "Unknown error"}"
                }
                loading = false
                loadingStage = "Thinking..."
            }
            return
        }

        // Built-in Free In-App AI route (zero API key, single clean persona, sequential healthy fallback)
        if (useDirectGoogleChat) {
            val (_, activeStageLabel) = resolveActivePersonaAndLabel()
            val stageName = activeStageLabel ?: "Smart Tutor"
            loadingStage = when {
                wantsVideos -> "Finding verified study videos..."
                shouldAutoWeb -> "$stageName · searching web..."
                else -> "$stageName is thinking..."
            }
            val cancelFlag = java.util.concurrent.atomic.AtomicBoolean(false)
            activeCancelFlag = cancelFlag
            activeGenerationChatId = targetChatId
            streamingReplyText = ""
            activeGenerationJob = viewModelScope.launch {
                val directOutcome = executeDirectGoogleTurn(
                    conversation = updatedMessages,
                    userQuestion = effectiveQuestion,
                    tavilyKey = tavilyKeyCopy,
                    titleHint = chatTitleHint,
                    runLiveSearch = shouldAutoWeb,
                    fetchRealImages = shouldAttachWebImages,
                    wantsVideos = wantsVideos,
                    wantsPdf = wantsPdf,
                    wantsSlides = wantsSlides,
                    docName = effectiveDocName,
                    docText = effectiveDocText,
                    cancelFlag = cancelFlag
                )
                if (cancelFlag.get()) return@launch

                val latestChat = chats.firstOrNull { it.id == targetChatId }
                if (directOutcome.isSuccess && latestChat != null) {
                    val baseReply = directOutcome.getOrThrow().first
                    val enrichedReply = if (hiddenWebSrcs.isNotEmpty() || hiddenWebVids.isNotEmpty()) {
                        baseReply.copy(
                            webSources = (baseReply.webSources + hiddenWebSrcs).distinctBy { it.url },
                            webVideos = (baseReply.webVideos + hiddenWebVids).distinctBy { it.url }
                        )
                    } else baseReply
                    val finalChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + enrichedReply
                    )
                    updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                    clearStatusNotice()
                } else {
                    statusIsInfo = false
                    statusMessage = directOutcome.exceptionOrNull()?.message
                        ?: "Could not reach AI right now. Internet check karke retry karein."
                }
                streamingReplyText = ""
                activeGenerationChatId = ""
                activeGenerationJob = null
                loading = false
                loadingStage = "Thinking..."
            }
            return
        }

        loadingStage = when {
            wantsVideos -> "Finding verified study videos..."
            shouldAutoWeb -> "${effectiveProvider.name} · searching web..."
            else -> "${effectiveProvider.name} is thinking..."
        }
        val cancelFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        activeCancelFlag = cancelFlag
        activeGenerationChatId = targetChatId
        streamingReplyText = ""
        activeGenerationJob = viewModelScope.launch {
            try {
                val outcome = executeEnrichedAiTurn(
                    providerId = effectiveProvider.id,
                    apiKey = apiKey,
                    model = model,
                    customEndpoint = customEndpoint,
                    tavilyKey = tavilyKeyCopy,
                    conversation = updatedMessages,
                    userQuestion = effectiveQuestion,
                    titleHint = chatTitleHint,
                    runAutoWeb = shouldAutoWeb,
                    fetchRealImages = shouldAttachWebImages,
                    wantsVideos = wantsVideos,
                    wantsPdf = wantsPdf,
                    wantsSlides = wantsSlides,
                    extraWebContext = hiddenWebCtx,
                    cancelFlag = cancelFlag
                )
                if (cancelFlag.get()) return@launch
                val latestChat = chats.firstOrNull { it.id == targetChatId }
                if (outcome.isSuccess && latestChat != null) {
                    val baseMsg = outcome.getOrThrow()
                    val enriched = if (hiddenWebSrcs.isNotEmpty() || hiddenWebVids.isNotEmpty()) {
                        baseMsg.copy(
                            webSources = (baseMsg.webSources + hiddenWebSrcs).distinctBy { it.url },
                            webVideos = (baseMsg.webVideos + hiddenWebVids).distinctBy { it.url }
                        )
                    } else baseMsg
                    val finalChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + enriched
                    )
                    updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                    clearStatusNotice()
                } else if (outcome.isFailure) {
                    val errMsg = outcome.exceptionOrNull()?.message ?: "Unknown error"
                    val tryAutoBackup = routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK && imagePath.isNullOrBlank()
                    var backedUp = false
                    if (tryAutoBackup) {
                        streamingReplyText = ""
                        loadingStage = "API busy — answering via Built-in Free AI..."
                        val directRes = executeDirectGoogleTurn(
                            conversation = updatedMessages,
                            userQuestion = effectiveQuestion,
                            tavilyKey = tavilyKeyCopy,
                            titleHint = chatTitleHint,
                            runLiveSearch = shouldAutoWeb,
                            fetchRealImages = shouldAttachWebImages,
                            wantsVideos = wantsVideos,
                            wantsPdf = wantsPdf,
                            wantsSlides = wantsSlides,
                            docName = effectiveDocName,
                            docText = effectiveDocText,
                            cancelFlag = cancelFlag
                        )
                        if (cancelFlag.get()) return@launch
                        val fresh = chats.firstOrNull { it.id == targetChatId }
                        if (directRes.isSuccess && fresh != null) {
                            val baseReply = directRes.getOrThrow().first
                            val enrichedReply = if (hiddenWebSrcs.isNotEmpty() || hiddenWebVids.isNotEmpty()) {
                                baseReply.copy(
                                    webSources = (baseReply.webSources + hiddenWebSrcs).distinctBy { it.url },
                                    webVideos = (baseReply.webVideos + hiddenWebVids).distinctBy { it.url }
                                )
                            } else baseReply
                            val finalChat = fresh.copy(
                                updatedAt = System.currentTimeMillis(),
                                messages = fresh.messages + enrichedReply
                            )
                            updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                            backedUp = true
                        }
                    }
                    if (backedUp) {
                        setInfoNotice("API key limit/error — answered seamlessly via Free AI backup.")
                    } else {
                        statusIsInfo = false
                        statusMessage = "Failed to get response: $errMsg"
                    }
                }
            } finally {
                if (!cancelFlag.get()) {
                    streamingReplyText = ""
                    activeGenerationChatId = ""
                    activeGenerationJob = null
                    loading = false
                    loadingStage = "Thinking..."
                }
            }
        }
    }

    fun updateChatRouteMode(mode: AiChatRouteMode) {
        chatRouteMode = mode
        InAppAiPrefs.setChatRouteMode(appCtx, mode)
    }

    /**
     * When the user selects Gemini or ChatGPT style, uses their saved official API provider if
     * connected — otherwise uses the built-in keyless in-app AI engine with that exact personality.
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
            AiChatRouteMode.GOOGLE_DIRECT -> when (selectedPersona) {
                AiPersonaStyle.GEMINI -> AiPersonaStyle.GEMINI to "Gemini Style"
                AiPersonaStyle.CHATGPT -> AiPersonaStyle.CHATGPT to "ChatGPT Style"
                AiPersonaStyle.GOOGLE_DIRECT -> AiPersonaStyle.GOOGLE_DIRECT to "Google Direct"
                AiPersonaStyle.SMART_TUTOR -> AiPersonaStyle.SMART_TUTOR to "Smart Tutor"
            }
            AiChatRouteMode.API_WITH_DIRECT_FALLBACK,
            AiChatRouteMode.API_ONLY -> when (selectedProviderId) {
                "gemini" -> AiPersonaStyle.GEMINI to "Gemini"
                "openai" -> AiPersonaStyle.CHATGPT to "ChatGPT"
                else -> AiPersonaStyle.SMART_TUTOR to "Smart Tutor"
            }
        }
    }

    /** Selects the active in-app AI personality (single clean engine, zero Multi-AI racing). */
    fun selectSinglePersona(persona: AiPersonaStyle) {
        selectedPersona = persona
        InAppAiPrefs.setSelectedPersona(appCtx, persona)
        updateChatRouteMode(AiChatRouteMode.GOOGLE_DIRECT)
    }

    /** Attaches an image shared into Smart Focus AI from another Android app via ACTION_SEND. */
    fun importSharedImageUri(uri: Uri) {
        attachGalleryUris(listOf(uri))
        screen = "chat"
    }

    /** Pre-fills text shared into Smart Focus AI from another Android app via ACTION_SEND (clamped to 2,000 words). */
    fun importSharedText(rawText: String) {
        val clean = rawText.trim()
        if (clean.isBlank()) return
        val combined = if (messageInput.isBlank()) clean else "${messageInput.trim()}\n\n$clean"
        updateMessageInputClamped(combined)
        screen = "chat"
    }

    private suspend fun executeEnrichedAiTurn(
        providerId: String,
        apiKey: String,
        model: String,
        customEndpoint: String,
        tavilyKey: String,
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        titleHint: String,
        runAutoWeb: Boolean,
        fetchRealImages: Boolean,
        wantsVideos: Boolean,
        wantsPdf: Boolean,
        wantsSlides: Boolean,
        extraWebContext: String = "",
        cancelFlag: java.util.concurrent.atomic.AtomicBoolean = java.util.concurrent.atomic.AtomicBoolean(false)
    ): Result<GuruChatMessage> {
        var webContext = extraWebContext
        var webSources = emptyList<GuruWebSource>()
        val initialImages = mutableListOf<GuruWebImage>()
        var fetchedVideos = emptyList<GuruVideoResult>()

        if (wantsVideos) {
            loadingStage = "Searching study videos..."
            val effectiveVideoPrompt = resolveVideoPromptWithHistory(userQuestion, conversation)
            fetchedVideos = withContext(Dispatchers.IO) {
                runCatching { searchStudyVideos(tavilyKey, effectiveVideoPrompt, maxVideos = 5) }
                    .getOrDefault(emptyList())
            }
        }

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
                val relevant = DirectGoogleChatClient.filterRelevantSources(userQuestion, r.sources)
                webSources = relevant
                if (relevant.isNotEmpty()) {
                    webContext = r.contextText
                }
                initialImages.addAll(r.images)
            }
        }

        val videoContext = buildVideoPromptContext(fetchedVideos)
        loadingStage = if (GuruIntentRouter.wantsLongDetailedAnswer(userQuestion)) {
            "Writing detailed explanation..."
        } else {
            "Thinking..."
        }
        val aiRes = withContext(Dispatchers.IO) {
            requestAiProvider(
                providerId = providerId,
                apiKey = apiKey,
                model = model,
                messages = conversation,
                customApiUrl = customEndpoint,
                webSearchContext = webContext,
                videoSearchContext = videoContext,
                onPartialText = { partial ->
                    if (!cancelFlag.get()) {
                        viewModelScope.launch(Dispatchers.Main) {
                            if (!cancelFlag.get() && loading) {
                                streamingReplyText = partial
                            }
                        }
                    }
                },
                isCancelled = { cancelFlag.get() }
            )
        }
        if (aiRes.isFailure) return Result.failure(aiRes.exceptionOrNull()!!)

        val withoutLegacyTag = GuruIntentRouter.stripLegacyGenerateImageTags(aiRes.getOrThrow())
        val (cleanText, imageTagQueries) = GuruIntentRouter.extractWebImageTags(withoutLegacyTag)

        // Fetch REAL educational web diagrams/photos when helpful (zero AI image generation!)
        val finalImages = mutableListOf<GuruWebImage>()
        val seenImgUrls = HashSet<String>()
        val wantsStudyImage = fetchRealImages && (
            GuruIntentRouter.shouldAttachRealWebImages(userQuestion, imageTagQueries) ||
                GuruIntentRouter.isLegacyAiArtPrompt(userQuestion)
            )
        if (wantsStudyImage) {
            loadingStage = "Fetching web study images..."
            val queries = if (imageTagQueries.isNotEmpty()) {
                imageTagQueries
            } else {
                listOf(GuruIntentRouter.expandConceptQueryForImages(userQuestion).ifBlank { userQuestion })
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
                webImages = finalImages,
                webSources = webSources,
                webVideos = fetchedVideos,
                pdfFilePath = pdfPath,
                pdfTitle = pdfTitle,
                slidesFilePath = slidesPath
            )
        )
    }

    /**
     * Resolves follow-up video prompts like `"iska one shot video do"` or `"video link bhejo"`
     * by combining with the previous study topic message in this chat thread.
     */
    private fun resolveVideoPromptWithHistory(
        userQuestion: String,
        conversation: List<GuruChatMessage>
    ): String {
        val core = GuruIntentRouter.extractVideoTopicQuery(userQuestion)
            .replace(Regex("""\b(one\s*shot|lecture|iska|isaka|iski|this|that|topic|same|upar|above)\b""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (core.length >= 4) return userQuestion
        val prevUserTopic = conversation.dropLast(1)
            .lastOrNull { it.isUser && GuruIntentRouter.extractSignificantTopicTokens(it.text).isNotEmpty() }
            ?.text?.take(100)
        return if (!prevUserTopic.isNullOrBlank()) "$prevUserTopic $userQuestion" else userQuestion
    }

    /**
     * 100% in-app Built-in Free AI turn — sequential healthy-first keyless AI endpoints with
     * live Wikipedia/Tavily grounding, verified study videos, real educational web images,
     * and optional inline PDF/Slides (zero API key required, zero Multi-AI racing).
     */
    private suspend fun executeDirectGoogleTurn(
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        tavilyKey: String,
        titleHint: String,
        runLiveSearch: Boolean,
        fetchRealImages: Boolean,
        wantsVideos: Boolean,
        wantsPdf: Boolean,
        wantsSlides: Boolean,
        docName: String? = null,
        docText: String? = null,
        cancelFlag: java.util.concurrent.atomic.AtomicBoolean = java.util.concurrent.atomic.AtomicBoolean(false)
    ): Result<Pair<GuruChatMessage, Boolean>> {
        val (activePersona, activeLabel) = resolveActivePersonaAndLabel()

        val fetchedVideos = if (wantsVideos) {
            loadingStage = "Finding verified study videos..."
            val effectiveVideoPrompt = resolveVideoPromptWithHistory(userQuestion, conversation)
            withContext(Dispatchers.IO) {
                runCatching { searchStudyVideos(tavilyKey, effectiveVideoPrompt, maxVideos = 5) }
                    .getOrDefault(emptyList())
            }
        } else {
            emptyList()
        }

        if (wantsVideos) {
            loadingStage = "${activeLabel ?: "Smart Tutor"} is organizing videos..."
        } else if (GuruIntentRouter.wantsLongDetailedAnswer(userQuestion)) {
            loadingStage = "${activeLabel ?: "Smart Tutor"} is writing detailed notes..."
        }

        val directRes = withContext(Dispatchers.IO) {
            DirectGoogleChatClient.answer(
                conversation = conversation,
                userQuestion = userQuestion,
                tavilyApiKey = tavilyKey,
                runLiveSearch = runLiveSearch,
                wantsPdf = wantsPdf,
                wantsSlides = wantsSlides,
                documentName = docName,
                documentText = docText,
                persona = activePersona,
                customEngineLabel = activeLabel,
                videoResults = fetchedVideos,
                onPartialText = { partial ->
                    if (!cancelFlag.get()) {
                        viewModelScope.launch(Dispatchers.Main) {
                            if (!cancelFlag.get() && loading) {
                                streamingReplyText = partial
                            }
                        }
                    }
                },
                isCancelled = { cancelFlag.get() }
            )
        }
        if (directRes.isFailure) {
            return Result.failure(directRes.exceptionOrNull() ?: Exception("Built-in AI request failed."))
        }
        val payload = directRes.getOrThrow()
        val withoutLegacyTag = GuruIntentRouter.stripLegacyGenerateImageTags(payload.replyText)
        val (cleanText, imageTagQueries) = GuruIntentRouter.extractWebImageTags(withoutLegacyTag)

        // Fetch REAL web educational diagrams/photos when helpful (zero AI image generation!)
        val finalImages = mutableListOf<GuruWebImage>()
        val seenImgUrls = HashSet<String>()
        val wantsStudyImage = fetchRealImages && (
            GuruIntentRouter.shouldAttachRealWebImages(userQuestion, imageTagQueries) ||
                GuruIntentRouter.isLegacyAiArtPrompt(userQuestion)
            )
        if (wantsStudyImage) {
            loadingStage = "Fetching web diagrams..."
            val queries = if (imageTagQueries.isNotEmpty()) {
                imageTagQueries
            } else {
                listOf(GuruIntentRouter.expandConceptQueryForImages(userQuestion).ifBlank { userQuestion })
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
            webVideos = fetchedVideos,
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

        val provider = allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first()
        val routeMode = chatRouteMode
        val lockedPersonaProviderId = if (routeMode == AiChatRouteMode.GOOGLE_DIRECT) {
            resolveMatchingConnectedApiProviderId(selectedPersona)
        } else null
        val effectiveProvider = if (lockedPersonaProviderId != null) {
            allProviders().firstOrNull { it.id == lockedPersonaProviderId } ?: provider
        } else provider
        val providerConnected = isProviderSavedConnected(effectiveProvider.id)
        val wantsPdf = GuruIntentRouter.isPdfExportRequest(lastQuestion)
        val wantsSlides = GuruIntentRouter.isSlidesExportRequest(lastQuestion)
        val wantsVideos = !hasImg && GuruIntentRouter.isStudyVideoRequest(lastQuestion)
        val useDirectGoogleForChat = !hasImg && (
            (routeMode == AiChatRouteMode.GOOGLE_DIRECT && lockedPersonaProviderId == null) ||
                (routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK && !providerConnected)
            )
        if (!providerConnected && !useDirectGoogleForChat) {
            statusIsInfo = false
            statusMessage = "Please add an API key in Settings (or switch mode to Built-in Free AI)."
            return
        }

        val apiKey = savedKeys[effectiveProvider.id].orEmpty()
        val model = savedModels[effectiveProvider.id].orEmpty().ifBlank { effectiveProvider.defaultModel }
        val customEndpoint = if (effectiveProvider.id == "cloudflare") savedCloudflareAccountId else savedCustomUrl
        val tavilyKeyCopy = savedTavilyKey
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
            wantsVideos -> "Finding verified study videos..."
            useDirectGoogleForChat -> "Regenerating reply..."
            shouldAutoWeb -> "Searching the web..."
            else -> "Thinking..."
        }
        clearStatusNotice()
        val targetId = targetChat.id
        val cancelFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        activeCancelFlag = cancelFlag
        activeGenerationChatId = targetId
        streamingReplyText = ""

        activeGenerationJob = viewModelScope.launch {
            try {
                if (useDirectGoogleForChat) {
                    val lastUserMsg = targetChat.messages[lastUserIdx]
                    val directRes = executeDirectGoogleTurn(
                        conversation = conversation,
                        userQuestion = lastQuestion,
                        tavilyKey = tavilyKeyCopy,
                        titleHint = targetChat.title,
                        runLiveSearch = shouldAutoWeb,
                        fetchRealImages = shouldAttachWebImages,
                        wantsVideos = wantsVideos,
                        wantsPdf = wantsPdf,
                        wantsSlides = wantsSlides,
                        docName = lastUserMsg.documentName,
                        docText = lastUserMsg.documentText,
                        cancelFlag = cancelFlag
                    )
                    if (cancelFlag.get()) return@launch
                    val latest = chats.firstOrNull { it.id == targetId }
                    if (directRes.isSuccess && latest != null) {
                        val finalChat = latest.copy(
                            updatedAt = System.currentTimeMillis(),
                            messages = latest.messages + directRes.getOrThrow().first
                        )
                        updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetId })
                        clearStatusNotice()
                        return@launch
                    }
                    if (!providerConnected) {
                        statusIsInfo = false
                        statusMessage = directRes.exceptionOrNull()?.message ?: "Could not refresh reply right now."
                        return@launch
                    }
                }
                val outcome = executeEnrichedAiTurn(
                    providerId = effectiveProvider.id,
                    apiKey = apiKey,
                    model = model,
                    customEndpoint = customEndpoint,
                    tavilyKey = tavilyKeyCopy,
                    conversation = conversation,
                    userQuestion = lastQuestion,
                    titleHint = targetChat.title,
                    runAutoWeb = shouldAutoWeb,
                    fetchRealImages = shouldAttachWebImages,
                    wantsVideos = wantsVideos,
                    wantsPdf = wantsPdf,
                    wantsSlides = wantsSlides,
                    cancelFlag = cancelFlag
                )
                if (cancelFlag.get()) return@launch
                val latestChat = chats.firstOrNull { it.id == targetId }
                if (outcome.isSuccess && latestChat != null) {
                    val updated = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + outcome.getOrThrow()
                    )
                    updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetId })
                    clearStatusNotice()
                } else if (outcome.isFailure) {
                    val errMsg = outcome.exceptionOrNull()?.message ?: "Unknown error"
                    var backedUp = false
                    if (!hasImg && routeMode == AiChatRouteMode.API_WITH_DIRECT_FALLBACK) {
                        streamingReplyText = ""
                        loadingStage = "API busy — retrying via Built-in Free AI..."
                        val lastUserMsg = targetChat.messages[lastUserIdx]
                        val directRes = executeDirectGoogleTurn(
                            conversation = conversation,
                            userQuestion = lastQuestion,
                            tavilyKey = tavilyKeyCopy,
                            titleHint = targetChat.title,
                            runLiveSearch = shouldAutoWeb,
                            fetchRealImages = shouldAttachWebImages,
                            wantsVideos = wantsVideos,
                            wantsPdf = wantsPdf,
                            wantsSlides = wantsSlides,
                            docName = lastUserMsg.documentName,
                            docText = lastUserMsg.documentText,
                            cancelFlag = cancelFlag
                        )
                        if (cancelFlag.get()) return@launch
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
                    if (backedUp) {
                        setInfoNotice("API key error — answered seamlessly via Free AI backup.")
                    } else {
                        statusIsInfo = false
                        statusMessage = "Regenerate failed: $errMsg"
                    }
                }
            } finally {
                if (!cancelFlag.get()) {
                    streamingReplyText = ""
                    activeGenerationChatId = ""
                    activeGenerationJob = null
                    loading = false
                    loadingStage = "Thinking..."
                }
            }
        }
    }
}

