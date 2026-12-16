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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.util.UUID

private const val GURU_PREFS = "smart_focus_ai_tutor"
private const val GURU_LEGACY_GEMINI_KEY = "gemini_api_key"
private const val GURU_TAVILY_KEY = "tavily_search_api_key"
private const val GURU_PROVIDERS_KEY = "multi_ai_providers"
private const val GURU_SELECTED_KEY = "selected_ai_provider"
private const val GURU_AUTO_MODEL_MIGRATED_KEY = "auto_model_migrated_v1"
private const val GURU_IMAGE_API_KEY = "dedicated_image_api_key"
private const val GURU_IMAGE_CF_ACCOUNT_KEY = "dedicated_image_cf_account_id"
internal const val MAX_CHAT_ATTACHED_IMAGES = 6
// 2.8: chat history previously had no upper bound at all - a years-long user (or a bug looping
// createNewChat) could grow chats.json without limit. Generous enough to never trim an ordinary
// user's real history; only guards against unbounded growth.
private const val MAX_STORED_CHATS = 300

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
    var savedImageCfAccountId by mutableStateOf("")
        private set

    // Editable draft values in Settings UI
    val draftKeys = mutableStateMapOf<String, String>()
    val draftModels = mutableStateMapOf<String, String>()
    var draftCustomName by mutableStateOf("Custom AI")
    var draftCustomUrl by mutableStateOf("")
    var draftTavilyKey by mutableStateOf("")
    var draftImageApiKey by mutableStateOf("")
    var draftImageCfAccountId by mutableStateOf("")

    var selectedProviderId by mutableStateOf(
        metaPrefs.getString(GURU_SELECTED_KEY, "gemini") ?: "gemini"
    )

    /** S3: holds a validated-but-not-yet-persisted custom/Cloudflare endpoint awaiting the user's
     *  explicit "I trust this host" confirmation (shown with the resolved host) before its key is
     *  ever written to disk. */
    data class PendingCustomEndpointConfirm(
        val providerId: String,
        val url: String,
        val displayHost: String,
        val model: String,
        val key: String
    )
    var pendingCustomEndpointConfirm by mutableStateOf<PendingCustomEndpointConfirm?>(null)
        private set

    var chats by mutableStateOf<List<GuruChat>>(emptyList())
        private set
    var currentChatId by mutableStateOf("")
    var screen by mutableStateOf("dashboard")

    // True while the user is inside "settings" / "connectors" / "memory" / "syllabus_manager"
    // because they tapped a card on the dedicated Tools bottom-nav tab (rather than reaching that
    // screen from this page's own dashboard). Leaving the screen then returns to the Tools tab
    // instead of this page's dashboard -- see AiTutorPage's maybeExitToToolsHub().
    var cameFromToolsHub by mutableStateOf(false)

    // True right after an onboarding/dropdown "connect your API key" action requests every
    // provider card in AiProviderKeysPanel (now permanently embedded in the Tools tab) start
    // expanded, instead of only the first one -- shared ViewModel state since the panel now lives
    // in a different composable (ToolsHubPage) than the places that set this flag.
    var expandAllProviders by mutableStateOf(false)

    // ---------------- Test Dashboard & Result Dashboard state ----------------
    // Shared Subject -> Chapter -> Paper Type selection flow used by BOTH "Test" (generates &
    // takes a brand-new paper) and "Result" (jumps straight to the already-submitted answers).
    var testFlowMode by mutableStateOf("") // "test" | "result"
    var testStep by mutableStateOf("subject") // subject -> chapter -> type -> count(test only) -> taking/outcome
    var testSelectedSubject by mutableStateOf("")
    // Only meaningful for language subjects (English/Hindi): "" | "literature" | "grammar".
    var testSelectedCategory by mutableStateOf("")
    var testSelectedChapter by mutableStateOf("")
    internal var testSelectedType by mutableStateOf<GuruTestType?>(null)
    var testSelectedCount by mutableStateOf(20)
    var testChapterOptions by mutableStateOf<List<String>>(emptyList())
    var testChapterLoading by mutableStateOf(false)
    var testChapterError by mutableStateOf("")
    var testManualChapterInput by mutableStateOf("")
    var testGenerating by mutableStateOf(false)
    // How many questions have been generated so far in the current (possibly multi-chunk,
    // multi-provider) generation run — lets the loading screen show real progress instead of a
    // silent spinner for large papers (50-100 questions).
    var testGenerationDone by mutableStateOf(0)
    var testGenerationTarget by mutableStateOf(0)
    var testGenerationError by mutableStateOf("")
    internal var currentTestPaper by mutableStateOf<GuruTestPaper?>(null)
    val testUserAnswers = mutableStateMapOf<String, String>() // questionId -> option index (MCQ) or free text
    var testGrading by mutableStateOf(false)
    var testGradingError by mutableStateOf("")
    internal var currentTestAttempt by mutableStateOf<GuruTestAttempt?>(null)
    internal var resultViewAttempt by mutableStateOf<GuruTestAttempt?>(null)
    var resultLookedUp by mutableStateOf(false)
    // In-memory cache of chapter lists already fetched this app session, keyed by board+class+
    // subject — so re-entering Test/Result for a subject you've already opened opens the chapter
    // list instantly instead of re-querying the AI every single time.
    private val chapterCache = HashMap<String, List<String>>()

    var messageInput by mutableStateOf("")
    // Each chat owns its generation, stream and cancellation token. Switching chats never
    // transfers a stream to a different conversation or blocks a new request there.
    private data class ChatGenerationState(
        val cancelFlag: java.util.concurrent.atomic.AtomicBoolean,
        val stage: String,
        val partial: String = ""
    )
    private val activeChatGenerations = mutableStateMapOf<String, ChatGenerationState>()
    private val generationJobs = mutableMapOf<String, kotlinx.coroutines.Job>()
    // Persist until the private-data wipe/restart completes; no new work may recreate data.
    private var dataResetInProgress = false
    private val deferredChatErrors = mutableMapOf<String, String>()
    fun isChatGenerating(chatId: String): Boolean = activeChatGenerations.containsKey(chatId)
    val loading: Boolean get() = isChatGenerating(currentChatId)
    val loadingStage: String get() = activeChatGenerations[currentChatId]?.stage ?: "Thinking..."
    val streamingReplyText: String get() = activeChatGenerations[currentChatId]?.partial.orEmpty()

    private fun beginGeneration(chatId: String, stage: String): java.util.concurrent.atomic.AtomicBoolean {
        check(!isChatGenerating(chatId))
        deferredChatErrors.remove(chatId)
        return java.util.concurrent.atomic.AtomicBoolean(false).also {
            activeChatGenerations[chatId] = ChatGenerationState(it, stage)
        }
    }

    private fun updateGenerationStage(chatId: String, flag: java.util.concurrent.atomic.AtomicBoolean, stage: String) {
        val current = activeChatGenerations[chatId]
        if (current != null && current.cancelFlag === flag && !flag.get()) {
            activeChatGenerations[chatId] = current.copy(stage = stage)
        }
    }

    private fun updateGenerationPartial(chatId: String, flag: java.util.concurrent.atomic.AtomicBoolean, partial: String) {
        val current = activeChatGenerations[chatId]
        if (current != null && current.cancelFlag === flag && !flag.get()) {
            activeChatGenerations[chatId] = current.copy(partial = partial)
        }
    }

    private fun finishGeneration(chatId: String, flag: java.util.concurrent.atomic.AtomicBoolean) {
        if (activeChatGenerations[chatId]?.cancelFlag === flag) {
            activeChatGenerations.remove(chatId)
            generationJobs.remove(chatId)
        }
    }

    private fun cancelGeneration(chatId: String): String {
        val state = activeChatGenerations.remove(chatId) ?: return ""
        state.cancelFlag.set(true)
        generationJobs.remove(chatId)?.cancel()
        return state.partial.trim()
    }

    private fun reportChatGenerationError(chatId: String, message: String) {
        if (chats.none { it.id == chatId }) return
        if (currentChatId == chatId && screen == "chat") setErrorNotice(message)
        else deferredChatErrors[chatId] = message
    }

    private fun launchGeneration(
        chatId: String,
        block: suspend kotlinx.coroutines.CoroutineScope.(TutorGenerationArtifacts) -> Unit
    ) {
        val artifacts = TutorGenerationArtifacts()
        // LAZY registration prevents a synchronous completion from leaving a stale job behind.
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                block(this, artifacts)
            } catch (t: Throwable) {
                // Last-resort net: even Errors (OOM / StackOverflow / NoClassDefFound) must show up
                // as an in-chat error instead of crashing and closing the whole app.
                if (t is kotlinx.coroutines.CancellationException) throw t
                reportChatGenerationError(chatId, "AI stopped: ${t.message ?: t::class.java.simpleName} — please try again.")
            } finally {
                // A canceled dispatcher may discard its result after the file was written.
                // Track inside the dispatcher, then remove only this job's unclaimed files.
                val referenced = chats.flatMap { chat ->
                    chat.messages.flatMap { msg ->
                        msg.allImagePaths + listOfNotNull(msg.pdfFilePath, msg.slidesFilePath)
                    }
                }.toSet()
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    artifacts.deleteUnreferenced(referenced)
                }
            }
        }
        generationJobs[chatId] = job
        job.start()
    }

    var savedCloudflareAccountId by mutableStateOf("")
        private set
    var draftCloudflareAccountId by mutableStateOf("")

    /** Live-discovered active model IDs per provider for the manual model chip row in Settings. */
    val liveModelsByProvider = mutableStateMapOf<String, List<String>>()
    val refreshingModelsForProvider = mutableStateMapOf<String, Boolean>()

    fun refreshLiveModelsForProvider(providerId: String, forceRefresh: Boolean = true) {
        if (!AiAutoModelRouter.supportsAutoMode(providerId)) return
        if (refreshingModelsForProvider[providerId] == true) return
        val key = draftKeys[providerId]?.trim().orEmpty().ifEmpty { savedKeys[providerId]?.trim().orEmpty() }
        val cfAcc = draftCloudflareAccountId.trim().ifEmpty { savedCloudflareAccountId.trim() }
        if (providerId != "openrouter" && key.isBlank()) {
            if (forceRefresh) setInfoNotice("Paste this provider's API key first, then live active models will sync.")
            return
        }
        if (providerId == "cloudflare" && cfAcc.isBlank()) {
            if (forceRefresh) setInfoNotice("Enter the Cloudflare Account ID too to sync live models.")
            return
        }
        refreshingModelsForProvider[providerId] = true
        viewModelScope.launch {
            try {
                val models = withContext(Dispatchers.IO) {
                    AiAutoModelRouter.fetchAllActiveModelsForUi(
                        providerId = providerId,
                        apiKey = key,
                        cloudflareAccountId = cfAcc,
                        forceRefresh = forceRefresh
                    )
                }
                if (models.isNotEmpty()) {
                    liveModelsByProvider[providerId] = models
                    if (forceRefresh) {
                        setInfoNotice("${models.size} active models synced for ${providerId.replaceFirstChar { it.uppercase() }}.")
                    }
                }
            } finally {
                refreshingModelsForProvider[providerId] = false
            }
        }
    }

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
    // Changes when navigation replaces the composer, preventing a pending import from
    // silently attaching its result to a different conversation.
    private var composerRevision = 0L
    var statusMessage by mutableStateOf("")
    var statusIsInfo by mutableStateOf(false)

    fun setInfoNotice(msg: String) {
        statusIsInfo = true
        statusMessage = msg
        scheduleStatusAutoClear()
    }

    fun setErrorNotice(msg: String) {
        statusIsInfo = false
        statusMessage = msg
        scheduleStatusAutoClear()
    }

    fun clearStatusNotice() {
        statusClearJob?.cancel()
        statusClearJob = null
        statusIsInfo = false
        statusMessage = ""
    }

    private var statusClearJob: kotlinx.coroutines.Job? = null

    /** Info/error notices dismiss themselves after 3s so nothing ever needs manual cutting. */
    private fun scheduleStatusAutoClear() {
        statusClearJob?.cancel()
        statusClearJob = viewModelScope.launch {
            kotlinx.coroutines.delay(3_000L)
            statusIsInfo = false
            statusMessage = ""
        }
    }

    private val persistMutex = Mutex()
    private val pendingPersistChats = java.util.concurrent.atomic.AtomicReference<List<GuruChat>?>(null)

    /** Stop and join outstanding app work before deleting private files or credentials. */
    suspend fun prepareForDataReset() {
        dataResetInProgress = true
        activeChatGenerations.values.forEach { it.cancelFlag.set(true) }
        pendingPersistChats.set(null)
        // Cancel the scope itself, not just a snapshot of its children: this also prevents
        // new persistence, import or generation tasks from starting during the reset.
        val rootJob = viewModelScope.coroutineContext[kotlinx.coroutines.Job]
        val children = rootJob?.children?.toList().orEmpty()
        rootJob?.cancel()
        children.forEach { it.cancel() }
        children.forEach { it.join() }
        activeChatGenerations.clear()
        generationJobs.clear()
        deferredChatErrors.clear()
        webSearchJob = null
    }

    override fun onCleared() {
        activeChatGenerations.values.forEach { it.cancelFlag.set(true) }
        generationJobs.values.forEach { it.cancel() }
        activeChatGenerations.clear()
        generationJobs.clear()
        webSearchJob?.cancel()
        super.onCleared()
    }

    // Web grounding + web photos are ALWAYS available now — merged into the AI itself.
    // The intent routers (shouldAutoWebSearch / shouldAttachRealWebImages) decide per
    // prompt whether to actually use them; there is no user-facing off switch anymore.
    var autoWebSearchEnabled by mutableStateOf(true)
        private set
    var autoWebImagesEnabled by mutableStateOf(true)
        private set
    var createPdfMode by mutableStateOf(false)
    var createImageMode by mutableStateOf(false)
    internal var studyMode by mutableStateOf(GuruStudyMode.NORMAL)
    var chatRouteMode by mutableStateOf(AiChatRouteMode.API_ONLY)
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
    var imageKeyStatusMessage by mutableStateOf("")

    init {
        // Crash fix: opening the AI Tutor must never take down the app if a
        // single pref/Keystore/JSON read misbehaves on this device.
        runCatching { loadSavedProviderConfigs() }
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = runCatching { AiTutorStorage.loadChats(appCtx) }.getOrDefault(emptyList())
            val savedRecent = runCatching {
                val arr = org.json.JSONArray(metaPrefs.getString("guru_recent_web_searches", "[]"))
                (0 until arr.length()).mapNotNull { i -> arr.optString(i).trim().takeIf { it.isNotEmpty() } }
            }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                chats = loaded
                recentWebSearches = savedRecent.take(8)
            }
            // S15: sweep orphaned attachment files once per cold start, off the main thread.
            runCatching { AiTutorStorage.pruneOrphanedFiles(appCtx, loaded) }
        }
    }

    private fun loadSavedProviderConfigs() {
        GURU_PROVIDERS.forEach {
            savedKeys[it.id] = ""
            savedModels[it.id] = AUTO_MODEL_ID
            draftKeys[it.id] = ""
            draftModels[it.id] = AUTO_MODEL_ID
        }
        savedKeys["custom"] = ""
        savedModels["custom"] = ""
        draftKeys["custom"] = ""
        draftModels["custom"] = ""

        val needsAutoMigration = !metaPrefs.getBoolean(GURU_AUTO_MODEL_MIGRATED_KEY, false)
        var migratedAny = false

        val providerJson = SecurePrefs.getString(appCtx, GURU_PROVIDERS_KEY)
        if (providerJson.isNotBlank()) {
            try {
                val root = JSONObject(providerJson)
                GURU_PROVIDERS.forEach { provider ->
                    val obj = root.optJSONObject(provider.id)
                    val key = normalizeSecretKey(obj?.optString("key", "").orEmpty())
                    val rawModel = obj?.optString("model", "").orEmpty().trim()
                    val isRetiredModel = AiAutoModelRouter.isRetiredOrUnavailableModel(provider.id, rawModel)
                    val model = when {
                        rawModel.isBlank() || rawModel.equals(AUTO_MODEL_ID, ignoreCase = true) -> AUTO_MODEL_ID
                        isRetiredModel -> {
                            migratedAny = true
                            AUTO_MODEL_ID
                        }
                        needsAutoMigration && AiAutoModelRouter.isLegacyUntouchedDefault(provider.id, rawModel) -> {
                            migratedAny = true
                            AUTO_MODEL_ID
                        }
                        else -> rawModel
                    }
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

        if (needsAutoMigration || migratedAny) {
            metaPrefs.edit().putBoolean(GURU_AUTO_MODEL_MIGRATED_KEY, true).apply()
            if (migratedAny) {
                persistEncryptedConfigs()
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
            GURU_IMAGE_CF_ACCOUNT_KEY
        )

        val tavily = normalizeSecretKey(SecurePrefs.getString(appCtx, GURU_TAVILY_KEY))
        savedTavilyKey = tavily
        draftTavilyKey = tavily

        val imgKey = normalizeSecretKey(SecurePrefs.getString(appCtx, GURU_IMAGE_API_KEY))
        val imgCfAcc = SecurePrefs.getString(appCtx, GURU_IMAGE_CF_ACCOUNT_KEY).trim()
        savedImageApiKey = imgKey
        draftImageApiKey = imgKey
        savedImageCfAccountId = imgCfAcc
        draftImageCfAccountId = imgCfAcc

        // Always enforce API Key Only routing (built-in keyless AI engines removed)
        chatRouteMode = AiChatRouteMode.API_ONLY
        InAppAiPrefs.setChatRouteMode(appCtx, AiChatRouteMode.API_ONLY)
    }

    private fun persistEncryptedConfigs() {
        val json = JSONObject()
        GURU_PROVIDERS.forEach { provider ->
            val cleanModel = savedModels[provider.id].orEmpty().trim()
                .ifBlank { AUTO_MODEL_ID }
                .let { if (it.equals(AUTO_MODEL_ID, ignoreCase = true)) AUTO_MODEL_ID else it }
            val pObj = JSONObject()
                .put("key", savedKeys[provider.id].orEmpty())
                .put("model", cleanModel)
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
        SecurePrefs.putString(appCtx, GURU_IMAGE_API_KEY, savedImageApiKey)
        SecurePrefs.putString(appCtx, GURU_IMAGE_CF_ACCOUNT_KEY, savedImageCfAccountId.trim())
        metaPrefs.edit().putString(GURU_SELECTED_KEY, selectedProviderId).apply()
    }

    fun hasAnyImageGenApiKey(): Boolean =
        GuruApiImageGenerator.hasAnyImageCapableApiKey(
            dedicatedImageKey = savedImageApiKey,
            dedicatedCfAccountId = savedImageCfAccountId,
            savedKeys = savedKeys.toMap(),
            savedChatCfAccountId = savedCloudflareAccountId
        )

    fun saveDedicatedImageApiKey(): Boolean {
        val cleanKey = normalizeSecretKey(draftImageApiKey)
        val cleanAcc = draftImageCfAccountId.trim()
        if (cleanKey.isBlank()) {
            if (savedImageApiKey.isNotBlank()) {
                savedImageApiKey = ""
                savedImageCfAccountId = ""
                persistEncryptedConfigs()
                imageKeyStatusMessage = "Removed dedicated Image API key."
            }
            return true
        }
        val parsed = GuruApiImageGenerator.parseDedicatedImageApiConfig(cleanKey, cleanAcc)
        if (parsed == null) {
            imageKeyStatusMessage = "Please enter a valid Image API key."
            return false
        }
        if (parsed.needsAccountId) {
            imageKeyStatusMessage = "Cloudflare Workers AI token needs your Account ID (or paste accountId:token)."
            return false
        }
        savedImageApiKey = cleanKey
        savedImageCfAccountId = parsed.accountId
        draftImageApiKey = cleanKey
        draftImageCfAccountId = parsed.accountId
        persistEncryptedConfigs()
        imageKeyStatusMessage = "Saved ${parsed.provider.displayName} key (${parsed.provider.autoModelSummary})."
        return true
    }

    fun removeDedicatedImageApiKey() {
        savedImageApiKey = ""
        savedImageCfAccountId = ""
        draftImageApiKey = ""
        draftImageCfAccountId = ""
        persistEncryptedConfigs()
        imageKeyStatusMessage = "Removed dedicated Image API key."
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

    /** Switches active API key provider from the in-chat top bar dropdown. */
    fun selectApiProviderFromChatBar(providerId: String) {
        if (!isProviderSavedConnected(providerId)) return
        selectedProviderId = providerId
        metaPrefs.edit().putString(GURU_SELECTED_KEY, providerId).apply()
        val pName = allProviders().firstOrNull { it.id == providerId }?.name ?: providerId
        setInfoNotice("Switched to $pName (API Key).")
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
        val rawDraftModel = draftModels[provider.id].orEmpty().trim()
        val model = if (provider.id == "custom") {
            rawDraftModel
        } else {
            if (rawDraftModel.isBlank() || rawDraftModel.equals(AUTO_MODEL_ID, ignoreCase = true)) {
                AUTO_MODEL_ID
            } else {
                rawDraftModel
            }
        }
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
            // S3: never persist a user-supplied endpoint key until the user has explicitly
            // confirmed the exact host it will be sent to. validatedUrl is format-safe but has
            // NOT been DNS-resolved yet (that needs a background thread) — confirmCustomEndpoint()
            // does the real resolved-address safety check right before saving.
            val validatedUrl = urlValidation.getOrThrow()
            val displayHost = runCatching { URI(validatedUrl).host }.getOrNull().orEmpty()
            pendingCustomEndpointConfirm = PendingCustomEndpointConfirm(
                providerId = provider.id,
                url = validatedUrl,
                displayHost = displayHost,
                model = model,
                key = key
            )
            providerTestResults["custom"] = "Confirm the endpoint below to finish saving your key."
            return false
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

        persistProviderKeyAndModel(provider.id, key, model)
        providerTestResults[provider.id] = "Saved securely on device."
        return true
    }

    private fun persistProviderKeyAndModel(providerId: String, key: String, model: String) {
        savedKeys[providerId] = key
        savedModels[providerId] = model
        draftKeys[providerId] = key
        draftModels[providerId] = model

        if (!isProviderSavedConnected(selectedProviderId)) {
            selectedProviderId = providerId
        }
        chatRouteMode = AiChatRouteMode.API_ONLY
        InAppAiPrefs.setChatRouteMode(appCtx, AiChatRouteMode.API_ONLY)
        persistEncryptedConfigs()
    }

    /** User tapped "Cancel" on the custom-endpoint confirmation dialog: discard, save nothing. */
    fun cancelPendingCustomEndpointConfirm() {
        pendingCustomEndpointConfirm = null
        providerTestResults["custom"] = "Not saved — endpoint was not confirmed."
    }

    /**
     * User tapped "Continue" on the custom-endpoint confirmation dialog (S3). Performs the real
     * DNS-resolution safety check on a background thread and only persists the key if the
     * resolved address is safe; otherwise nothing is ever written to disk.
     */
    fun confirmPendingCustomEndpointAndSave() {
        val pending = pendingCustomEndpointConfirm ?: return
        providerTestResults["custom"] = "Checking host safety…"
        viewModelScope.launch {
            val hostCheck = withContext(Dispatchers.IO) {
                resolveAndValidateCustomHost(pending.displayHost)
            }
            if (hostCheck.isFailure) {
                providerTestResults["custom"] = redactForDisplay(
                    hostCheck.exceptionOrNull()?.message ?: "Could not verify this host.",
                    pending.key
                )
                pendingCustomEndpointConfirm = null
                return@launch
            }
            savedCustomName = draftCustomName.trim().ifBlank { "Custom AI" }
            savedCustomUrl = pending.url
            draftCustomName = savedCustomName
            draftCustomUrl = savedCustomUrl
            persistProviderKeyAndModel(pending.providerId, pending.key, pending.model)
            providerTestResults["custom"] = "Saved securely on device."
            pendingCustomEndpointConfirm = null
        }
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
        val cleanImgDraft = normalizeSecretKey(draftImageApiKey)
        val imgDraftChanged = cleanImgDraft != savedImageApiKey ||
            draftImageCfAccountId.trim() != savedImageCfAccountId
        if (imgDraftChanged) {
            if (cleanImgDraft.isNotBlank()) {
                if (!saveDedicatedImageApiKey()) {
                    setErrorNotice(imageKeyStatusMessage)
                    return false
                }
            } else if (savedImageApiKey.isNotBlank()) {
                removeDedicatedImageApiKey()
            }
        }
        // Validate and persist any provider where the user entered, changed, or cleared a draft key
        allProviders().forEach { provider ->
            val draft = normalizeSecretKey(draftKeys[provider.id].orEmpty())
            val existing = savedKeys[provider.id].orEmpty()
            val draftChanged = draft != existing ||
                draftModels[provider.id].orEmpty().trim() != savedModels[provider.id].orEmpty() ||
                (provider.id == "cloudflare" && draftCloudflareAccountId.trim() != savedCloudflareAccountId) ||
                (provider.id == "custom" && (draftCustomUrl.trim() != savedCustomUrl || draftCustomName.trim() != savedCustomName))
            if (draft.isNotBlank() && draftChanged) {
                if (!saveProvider(provider)) {
                    setErrorNotice(providerTestResults[provider.id].orEmpty())
                    return false
                }
            } else if (draft.isBlank() && existing.isNotBlank()) {
                deleteProvider(provider)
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
        val rawDraftModel = draftModels[provider.id].orEmpty().trim()
        val model = if (provider.id == "custom") {
            rawDraftModel
        } else {
            if (rawDraftModel.isBlank() || rawDraftModel.equals(AUTO_MODEL_ID, ignoreCase = true)) {
                AUTO_MODEL_ID
            } else {
                rawDraftModel
            }
        }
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

        val isAuto = AiAutoModelRouter.isAutoModelSelection(provider.id, model)
        providerTesting[provider.id] = true
        providerTestResults[provider.id] = if (isAuto) {
            "Finding best model & testing..."
        } else {
            "Testing connection..."
        }

        viewModelScope.launch {
            val (ok, usedModel, errMsg) = withContext(Dispatchers.IO) {
                val resolved = AiAutoModelRouter.resolveCandidates(
                    providerId = provider.id,
                    configuredModel = model,
                    apiKey = key,
                    taskKind = AiTaskKind.CHAT,
                    allowLiveDiscovery = true,
                    maxCandidates = if (isAuto) 4 else 1,
                    cloudflareAccountId = if (provider.id == "cloudflare") customUrl else ""
                )
                val candidates = resolved.candidates.ifEmpty { listOf(provider.defaultModel).filter { it.isNotBlank() } }
                var lastErr = "No available model found."
                for (candidate in candidates) {
                    val res = requestAiProvider(
                        providerId = provider.id,
                        apiKey = key,
                        model = candidate,
                        messages = listOf(GuruChatMessage("Reply with OK to confirm connection.", true)),
                        customApiUrl = customUrl,
                        includeImages = false
                    )
                    if (res.isSuccess) {
                        runCatching {
                            SecurePrefs.recordKeyUsage(appCtx, provider.id, displayHostForProvider(provider.id, customUrl))
                        }
                        return@withContext Triple(true, candidate, "")
                    }
                    lastErr = res.exceptionOrNull()?.message ?: "Unknown error"
                    if (AiAutoModelRouter.isAuthOrKeyError(lastErr)) break
                }
                Triple(false, "", lastErr)
            }
            providerTesting[provider.id] = false
            providerTestResults[provider.id] = if (ok) {
                if (isAuto) {
                    "Connection successful · Auto picked ${AiAutoModelRouter.shortModelName(usedModel)}"
                } else {
                    "Connection successful"
                }
            } else {
                "Connection failed: $errMsg"
            }
        }
    }

    /**
     * Enforces [MAX_STORED_CHATS] so chat history cannot grow without bound. Pinned chats are
     * never dropped; among unpinned chats the oldest-by-[GuruChat.updatedAt] are dropped first.
     * Relative order of surviving chats is preserved (no resort), so this never changes which
     * chat the UI shows first for a user who stays under the cap - the overwhelming majority.
     */
    private fun applyChatRetentionCap(updated: List<GuruChat>): List<GuruChat> {
        if (updated.size <= MAX_STORED_CHATS) return updated
        val pinnedIds = updated.filter { it.isPinned }.map { it.id }.toSet()
        val unpinnedKeepCount = (MAX_STORED_CHATS - pinnedIds.size).coerceAtLeast(0)
        val keepUnpinnedIds = updated
            .filterNot { it.isPinned }
            .sortedByDescending { it.updatedAt }
            .take(unpinnedKeepCount)
            .map { it.id }
            .toSet()
        val keepIds = pinnedIds + keepUnpinnedIds
        val kept = updated.filter { it.id in keepIds }
        val dropped = updated.filterNot { it.id in keepIds }
        if (dropped.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                dropped.forEach { chat ->
                    runCatching { AiTutorStorage.deleteAttachmentsForChat(appCtx, chat, kept) }
                }
            }
        }
        return kept
    }

    private fun updateAndPersistChats(updatedRaw: List<GuruChat>, flushSynchronously: Boolean = false) {
        if (dataResetInProgress) return
        val updated = applyChatRetentionCap(updatedRaw)
        chats = updated
        if (flushSynchronously) {
            // Prompt durability: land the user's message on disk BEFORE generation starts, so an
            // abrupt process death can never lose what was just sent (few-ms synchronized write).
            runCatching { AiTutorStorage.saveChats(appCtx, updated) }
        }
        // Atomic latest-wins serialized write prevents out-of-order disk overwrites
        // when two state mutations (e.g. rename + tag) fire back-to-back.
        pendingPersistChats.set(updated)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                persistMutex.withLock {
                    val snapshot = pendingPersistChats.getAndSet(null) ?: return@withLock
                    AiTutorStorage.saveChats(appCtx, snapshot)
                }
            }
        }
    }

    private fun deleteUnclaimedImports(paths: List<String>) {
        if (paths.isEmpty()) return
        val currentChats = chats
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                paths.distinct().forEach { AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, it, currentChats) }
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
                runCatching {
                    oldPaths.distinct().forEach { oldPath ->
                        AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, oldPath, currentChats)
                    }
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
                runCatching { AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, removed, currentChats) }
            }
        }
    }

    /**
     * Imports a full-resolution camera photo from a temporary [FileProvider] capture path,
     * applying EXIF upright auto-rotation and crisp 2048px JPEG compression, then deletes the temp file.
     */
    fun attachCameraFile(tempFilePath: String) {
        if (tempFilePath.isBlank()) return
        val tempFile = File(tempFilePath)
        if (processingImage) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { tempFile.delete() } }
            return
        }
        if (selectedImagePaths.size >= MAX_CHAT_ATTACHED_IMAGES) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { tempFile.delete() } }
            setErrorNotice("Maximum $MAX_CHAT_ATTACHED_IMAGES images can be attached at once.")
            return
        }
        val revision = composerRevision
        processingImage = true
        clearStatusNotice()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    if (!tempFile.exists() || tempFile.length() <= 0L) {
                        throw Exception("Captured photo was empty. Please try again.")
                    }
                    runCatching { AiTutorStorage.saveCompressedImageFromUri(appCtx, Uri.fromFile(tempFile)) }
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    runCatching { tempFile.delete() }
                }
            }
            processingImage = false
            if (revision != composerRevision) {
                result.getOrNull()?.first?.let { deleteUnclaimedImports(listOf(it)) }
                return@launch
            }
            if (result.isSuccess) {
                val (savedPath, mime) = result.getOrThrow()
                selectedImagePaths = (selectedImagePaths + savedPath).distinct().take(MAX_CHAT_ATTACHED_IMAGES)
                selectedImageMime = mime
                selectedDocumentName = null
                selectedDocumentText = null
            } else {
                setErrorNotice("Could not save camera photo: ${result.exceptionOrNull()?.message ?: "Unknown error"}")
            }
        }
    }

    fun attachCameraBitmap(bitmap: Bitmap) {
        if (processingImage) return
        if (selectedImagePaths.size >= MAX_CHAT_ATTACHED_IMAGES) {
            setErrorNotice("Maximum $MAX_CHAT_ATTACHED_IMAGES images can be attached at once.")
            return
        }
        val revision = composerRevision
        processingImage = true
        clearStatusNotice()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { AiTutorStorage.saveCompressedBitmap(appCtx, bitmap) }
            }
            processingImage = false
            if (revision != composerRevision) {
                result.getOrNull()?.let { deleteUnclaimedImports(listOf(it)) }
                return@launch
            }
            if (result.isSuccess) {
                selectedImagePaths = (selectedImagePaths + result.getOrThrow()).take(MAX_CHAT_ATTACHED_IMAGES)
                selectedImageMime = "image/jpeg"
                selectedDocumentName = null
                selectedDocumentText = null
            } else {
                setErrorNotice("Could not save photo: ${result.exceptionOrNull()?.message}")
            }
        }
    }

    fun attachGalleryUris(uris: List<Uri>) {
        if (processingImage || uris.isEmpty()) return
        val remaining = MAX_CHAT_ATTACHED_IMAGES - selectedImagePaths.size
        if (remaining <= 0) {
            setErrorNotice("Maximum $MAX_CHAT_ATTACHED_IMAGES images can be attached at once.")
            return
        }
        val toProcess = uris.take(remaining)
        val skippedByCap = (uris.size - toProcess.size).coerceAtLeast(0)
        val revision = composerRevision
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
            if (revision != composerRevision) {
                deleteUnclaimedImports(savedPaths)
                return@launch
            }
            if (savedPaths.isNotEmpty()) {
                selectedImagePaths = (selectedImagePaths + savedPaths).distinct().take(MAX_CHAT_ATTACHED_IMAGES)
                selectedImageMime = firstMime ?: selectedImageMime ?: "image/jpeg"
                selectedDocumentName = null
                selectedDocumentText = null
                when {
                    skippedByCap > 0 && failedCount > 0 ->
                        setErrorNotice("Attached ${savedPaths.size} image(s). Max $MAX_CHAT_ATTACHED_IMAGES allowed; $failedCount could not be loaded.")
                    failedCount > 0 ->
                        setErrorNotice("Attached ${savedPaths.size} image(s); $failedCount photo(s) could not be loaded.")
                    skippedByCap > 0 ->
                        setInfoNotice("Attached ${savedPaths.size} image(s) (max $MAX_CHAT_ATTACHED_IMAGES images per message).")
                    else -> clearStatusNotice()
                }
            } else {
                setErrorNotice("Could not load selected photo(s).")
            }
        }
    }

    /** Replaces one pending attached photo with a crisp cropped / rotated version and deletes old unused copy. */
    fun replacePendingImageWithCrop(
        index: Int,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float,
        rotateDegrees: Int
    ) {
        if (processingImage || index !in selectedImagePaths.indices) return
        val oldPath = selectedImagePaths[index]
        val revision = composerRevision
        processingImage = true
        clearStatusNotice()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    AiTutorStorage.saveCroppedOrRotatedImage(
                        context = appCtx,
                        sourcePath = oldPath,
                        leftFrac = leftFrac,
                        topFrac = topFrac,
                        rightFrac = rightFrac,
                        bottomFrac = bottomFrac,
                        rotateDegrees = rotateDegrees
                    )
                }
            }
            processingImage = false
            if (revision != composerRevision) {
                res.getOrNull()?.let { deleteUnclaimedImports(listOf(it)) }
                return@launch
            }
            if (res.isSuccess && index in selectedImagePaths.indices && selectedImagePaths[index] == oldPath) {
                val newPath = res.getOrThrow()
                val updated = selectedImagePaths.toMutableList()
                updated[index] = newPath
                selectedImagePaths = updated
                setInfoNotice("Photo cropped & sharpened for HD AI reading.")
                val currentChats = chats
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { AiTutorStorage.deleteImageFileIfUnreferenced(appCtx, oldPath, currentChats) }
                }
            } else if (res.isFailure) {
                setErrorNotice("Could not crop photo: ${res.exceptionOrNull()?.message ?: "Unknown error"}")
            } else {
                res.getOrNull()?.let { deleteUnclaimedImports(listOf(it)) }
            }
        }
    }

    fun attachGalleryUri(uri: Uri) = attachGalleryUris(listOf(uri))

    fun attachDocumentUri(uri: Uri, mimeType: String) {
        if (readingDocument || loading) return
        val revision = composerRevision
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
            if (revision != composerRevision) {
                outcome.getOrNull()?.third?.map { it.first }?.let { deleteUnclaimedImports(it) }
                return@launch
            }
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
                setErrorNotice(outcome.exceptionOrNull()?.message ?: "Could not read document.")
            }
        }
    }

    fun createNewChat(keepDocument: Boolean = false, initialInput: String = "") {
        composerRevision++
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
        composerRevision++
        currentChatId = chatId
        editingMessageIndex = null
        messageInput = ""
        clearPendingImage(deleteIfUnused = true)
        selectedDocumentName = null
        selectedDocumentText = null
        clearStatusNotice()
        screen = "chat"
        deferredChatErrors.remove(chatId)?.let { setErrorNotice(it) }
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
        cancelGeneration(chatId)
        deferredChatErrors.remove(chatId)
        val removed = chats.firstOrNull { it.id == chatId }
        val remaining = chats.filterNot { it.id == chatId }
        updateAndPersistChats(remaining)
        if (currentChatId == chatId) {
            currentChatId = ""
        }
        if (removed != null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { AiTutorStorage.deleteAttachmentsForChat(appCtx, removed, remaining) }
            }
        }
    }

    fun deleteMessageFromChat(chatId: String, messageIndex: Int) {
        if (isChatGenerating(chatId)) return
        val target = chats.firstOrNull { it.id == chatId } ?: return
        if (messageIndex !in target.messages.indices) return
        val removedMsg = target.messages[messageIndex]
        val updatedMsgs = target.messages.toMutableList().apply { removeAt(messageIndex) }
        val updatedChats = chats.map { c ->
            if (c.id == chatId) c.copy(messages = updatedMsgs, updatedAt = System.currentTimeMillis()) else c
        }
        updateAndPersistChats(updatedChats)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { AiTutorStorage.deleteAttachmentsForMessages(appCtx, listOf(removedMsg), updatedChats) }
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

    fun stopGenerating(chatId: String = currentChatId) {
        if (!isChatGenerating(chatId)) return
        val partial = cancelGeneration(chatId)
        if (partial.isNotEmpty()) {
            val latest = chats.firstOrNull { it.id == chatId }
            if (latest != null) {
                val stoppedMsg = GuruChatMessage(
                    text = "${GuruMathAndMarkdown.fixDoubleEscapedNewlines(partial)}\n\n*(Stopped)*",
                    isUser = false
                )
                val finalChat = latest.copy(updatedAt = System.currentTimeMillis(), messages = latest.messages + stoppedMsg)
                updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == chatId })
            }
        }
        if (chatId == currentChatId) {
            setInfoNotice(if (partial.isNotEmpty()) "Stopped — partial reply kept." else "Generation stopped.")
        }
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
                        "No instant summary found for this topic. Try broader terms, or add an optional Tavily key in Settings for full web search."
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

    /** Appends the free on-device memory block (known user facts) to the study instruction. */
    private fun withAiMemory(instruction: String): String {
        val mem = SmartFocusMemory.recall(appCtx)
        return if (mem.isEmpty()) instruction
        else instruction + "\n\nKNOWN ABOUT THE USER (use naturally in your answer, never recite as a list). Follow the Language fact for the language you reply in, and the Explanation level fact for how deep/simple to make explanations:\n" + mem
    }

    fun sendMessage() {
        // Double-tap / re-entry guard: beginGeneration's check() would otherwise throw on the
        // main thread and kill the whole app mid-send.
        if (loading || readingDocument || processingImage) return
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
        val imageModeActive = createImageMode
        val studyModeSnapshot = studyMode
        val emptyQuickPdf = question.isEmpty() && !hasAttachment && pdfModeActive && lastAssistantMsg != null

        if (question.isEmpty() && !hasAttachment && !emptyQuickPdf) return
        if (loading || readingDocument || processingImage) return

        val effectiveQuestion = if (emptyQuickPdf) "Make a PDF of the previous answer" else question
        // Free on-device memory: learn the user's name/class/exam/etc. from what they type.
        SmartFocusMemory.ingest(appCtx, effectiveQuestion)

        // Requirement #5: if the student is asking about syllabus/marking scheme/exam pattern in
        // normal chat, learn it via web search in the background too (not just from the Test
        // dashboard) — purely a side effect, never blocks or changes this message's own answer.
        if (GuruIntentRouter.isSyllabusOrExamPatternRequest(effectiveQuestion)) {
            val mentionedSubject = testSubjectOptions().firstOrNull {
                effectiveQuestion.contains(it, ignoreCase = true)
            }
            if (mentionedSubject != null) {
                viewModelScope.launch { ensureSyllabusKnowledge(mentionedSubject) }
            }
        }

        // Instant in-chat PDF export for whole chat or follow-up ("iska pdf bana do" / "is chat ka pdf bana do")
        val isWholeChatPdf = !hasAttachment &&
            baseMessagesPreview.isNotEmpty() && GuruIntentRouter.isWholeChatPdfRequest(effectiveQuestion)
        val isPrevAnswerPdf = !hasAttachment && !isWholeChatPdf &&
            lastAssistantMsg != null && (emptyQuickPdf || GuruIntentRouter.isPreviousAnswerPdfRequest(effectiveQuestion))

        val wantsGraph = !hasAttachment && !isWholeChatPdf && !isPrevAnswerPdf &&
            GuruIntentRouter.isGraphDrawRequest(effectiveQuestion)
        val graphOnly = wantsGraph && !graphRequestNeedsExplanation(effectiveQuestion)
        val wantsSketchNotes = !wantsGraph &&
            (studyModeSnapshot == GuruStudyMode.SKETCH_NOTES || GuruIntentRouter.isSketchNotesRequest(effectiveQuestion))
        val wantsMindMap = wantsSketchNotes && Regex("""(?i)mind\s*map|माइंड\s*मैप""").containsMatchIn(effectiveQuestion)

        // Graphs are drawn locally from actual equations, never fetched as stock photos.
        var wantsImageGen = !wantsGraph && !wantsSketchNotes && !hasAttachment && !isWholeChatPdf && !isPrevAnswerPdf && !pdfModeActive &&
            effectiveQuestion.isNotBlank() &&
            (imageModeActive || GuruIntentRouter.isExplicitImageGenerationRequest(effectiveQuestion))

        if (wantsImageGen) {
            val previewPrompt = GuruIntentRouter.extractImageGenerationPrompt(effectiveQuestion)
            val preCheck = runCatching { GuruStudyImagePolicy.evaluateStudyPrompt(previewPrompt) }.getOrNull()
            if (preCheck != null && !preCheck.allowed && !preCheck.needsLlmCheck) {
                // Clearly non-study prompt: inform politely right away instead of sending the user to Settings
                setErrorNotice(
                    preCheck.rejectionReason.ifBlank {
                        "Only educational study diagrams, ray diagrams, flowcharts, timelines and math graphs (≤720p) are allowed."
                    }
                )
                return
            }
        }

        val canRunImageReq = hasAnyImageGenApiKey() ||
            (availableProviders().isNotEmpty() && GuruApiImageGenerator.isStructuredVectorStudyPrompt(effectiveQuestion))
        if (wantsImageGen && !canRunImageReq) {
            if (GuruIntentRouter.isPencilSketchRequest(effectiveQuestion)) {
                // No image engine connected: answer in chat rather than redirecting to Settings
                // or — worse — falling back to a fetched colourful stock photo.
                wantsImageGen = false
            } else {
                setErrorNotice(
                    "Add an API key in Settings to create study diagrams — a Dedicated Image API Key (Cloudflare FLUX / Hugging Face / Pollinations) or a Gemini / OpenAI / OpenRouter key."
                )
                screen = "settings"
                return
            }
        }

        val savedProv = allProviders().firstOrNull { it.id == selectedProviderId && isProviderSavedConnected(it.id) }
            ?: availableProviders().firstOrNull()
        val effectiveProvider = savedProv
            ?: (allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first())
        if (savedProv != null && selectedProviderId != savedProv.id) {
            selectedProviderId = savedProv.id
        }
        val recentHistoryImages = collectRecentActiveImagePaths(baseMessagesPreview, windowSize = 5)
        val providerConnected = isProviderSavedConnected(effectiveProvider.id)
        if (!graphOnly && !isWholeChatPdf && !isPrevAnswerPdf && !wantsImageGen && !providerConnected) {
            setErrorNotice(
                when {
                    hasImages -> "Add your API key in Settings for photo reading (OpenRouter, Gemini, Groq, Cloudflare or OpenAI)."
                    !docText.isNullOrBlank() -> "Add your API key in Settings for document reading."
                    else -> "API key required — connect your key in Settings (OpenRouter, Gemini, Groq, Cloudflare or OpenAI)."
                }
            )
            screen = "settings"
            return
        }

        val apiKey = savedKeys[effectiveProvider.id].orEmpty()
        val model = savedModels[effectiveProvider.id].orEmpty().trim()
            .ifBlank { if (effectiveProvider.id == "custom") "" else AUTO_MODEL_ID }
        val customEndpoint = if (effectiveProvider.id == "cloudflare") savedCloudflareAccountId else savedCustomUrl
        val tavilyKeyCopy = savedTavilyKey
        val hiddenWebCtx = pendingHiddenWebContext
        val hiddenWebSrcs = pendingHiddenWebSources
        val hiddenWebVids = pendingHiddenWebVideos
        pendingHiddenWebContext = ""
        pendingHiddenWebSources = emptyList()
        pendingHiddenWebVideos = emptyList()

        val isPhotoFollowUp = !hasImages && recentHistoryImages.isNotEmpty() &&
            GuruIntentRouter.looksLikePhotoFollowUp(effectiveQuestion)
        val shouldAutoWeb = !wantsSketchNotes && hiddenWebCtx.isBlank() && autoWebSearchEnabled && GuruIntentRouter.shouldAutoWebSearch(
            effectiveQuestion,
            hasAttachedDocument = !docText.isNullOrBlank(),
            hasAttachedImage = hasImages || isPhotoFollowUp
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
        updateAndPersistChats(newChatList, flushSynchronously = true)

        // Clean up any images, generated diagrams, PDFs, and PPTX slides from truncated/replaced messages
        if (discardedMessages.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { AiTutorStorage.deleteAttachmentsForMessages(appCtx, discardedMessages, newChatList) }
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
        createImageMode = false
        clearStatusNotice()
        val initialStage = when {
            graphOnly -> "Drawing graph..."
            wantsImageGen -> "Preparing study diagram (≤720p)..."
            isWholeChatPdf || isPrevAnswerPdf -> "Creating PDF..."
            hasImages -> "${effectiveProvider.name} · reading photo..."
            wantsVideos -> "Finding verified study videos..."
            shouldAutoWeb -> "${effectiveProvider.name} · searching web..."
            else -> "${effectiveProvider.name} is thinking..."
        }
        val cancelFlag = beginGeneration(targetChatId, initialStage)

        if (graphOnly) {
            launchGeneration(targetChatId) { artifacts ->
                try {
                    var reply = buildLocalGraphReply(effectiveQuestion, baseMessages, artifacts) { cancelFlag.get() }
                    if ((pdfModeActive || GuruIntentRouter.isPdfExportRequest(effectiveQuestion)) && reply.imagePath != null) {
                        reply = attachGraphPdf(reply, chatTitleHint, artifacts, cancelFlag)
                    }
                    if (cancelFlag.get()) return@launchGeneration
                    val latest = chats.firstOrNull { it.id == targetChatId } ?: return@launchGeneration
                    val updated = latest.copy(updatedAt = System.currentTimeMillis(), messages = latest.messages + reply)
                    updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetChatId })
                } catch (e: Throwable) {
                    if (!cancelFlag.get() && e !is kotlinx.coroutines.CancellationException) {
                        reportChatGenerationError(targetChatId, "Graph could not be drawn: ${e.message ?: "Unknown error"}")
                    }
                } finally {
                    finishGeneration(targetChatId, cancelFlag)
                }
            }
            return
        }

        if (wantsImageGen) {
            val cleanImgPrompt = GuruIntentRouter.extractImageGenerationPrompt(effectiveQuestion)
            val prefProvId = selectedProviderId
            val dedKey = savedImageApiKey
            val dedCfAcc = savedImageCfAccountId
            val keysSnapshot = savedKeys.toMap()
            val chatCfAcc = savedCloudflareAccountId
            launchGeneration(targetChatId) { artifacts ->
                try {
                    val imgRes = withContext(Dispatchers.IO) {
                        GuruApiImageGenerator.generate(
                            context = appCtx,
                            prompt = cleanImgPrompt,
                            preferredProviderId = prefProvId,
                            dedicatedImageKey = dedKey,
                            dedicatedCfAccountId = dedCfAcc,
                            savedKeys = keysSnapshot,
                            savedChatCfAccountId = chatCfAcc,
                            onStageUpdate = { stage ->
                                viewModelScope.launch {
                                    updateGenerationStage(targetChatId, cancelFlag, stage)
                                }
                            },
                            isCancelled = { cancelFlag.get() }
                        ).also { result -> result.getOrNull()?.localPath?.let(artifacts::track) }
                    }
                    if (cancelFlag.get()) return@launchGeneration
                    val latestChat = chats.firstOrNull { it.id == targetChatId }
                    if (imgRes.isSuccess && latestChat != null) {
                        val gen = imgRes.getOrThrow()
                        val caption = gen.revisedPrompt.takeIf { it.isNotBlank() }
                            ?: "Study diagram for: **${cleanImgPrompt.take(180)}**"
                        val mime = if (gen.localPath.endsWith(".png", ignoreCase = true)) "image/png" else "image/jpeg"
                        val finalChat = latestChat.copy(
                            updatedAt = System.currentTimeMillis(),
                            messages = latestChat.messages + GuruChatMessage(
                                text = caption,
                                isUser = false,
                                imagePath = gen.localPath,
                                imageMimeType = mime,
                                isGeneratedImage = true,
                                imageEngineLabel = gen.engineLabel,
                                imagePromptUsed = cleanImgPrompt
                            )
                        )
                        updateAndPersistChats(listOf(finalChat) + chats.filterNot { it.id == targetChatId })
                        if (currentChatId == targetChatId && screen == "chat") setInfoNotice("Created via ${gen.engineLabel}.")
                    } else {
                        val err = imgRes.exceptionOrNull()
                        if (err is StudyImagePolicyBlockedException && latestChat != null) {
                            val blockedChat = latestChat.copy(
                                updatedAt = System.currentTimeMillis(),
                                messages = latestChat.messages + GuruChatMessage(
                                    text = err.message.orEmpty(),
                                    isUser = false
                                )
                            )
                            updateAndPersistChats(listOf(blockedChat) + chats.filterNot { it.id == targetChatId })
                            if (currentChatId == targetChatId && screen == "chat") setInfoNotice("Only educational / study diagrams & graphs are allowed.")
                        } else {
                            reportChatGenerationError(targetChatId,
                                "Diagram generation failed: ${err?.message ?: "Unknown error"}"
                            )
                        }
                    }
                } catch (e: Throwable) {
                    if (!cancelFlag.get() && e !is kotlinx.coroutines.CancellationException) {
                        reportChatGenerationError(targetChatId, "Diagram generation failed: ${e.message ?: "Unknown error"}")
                    }
                } finally {
                    finishGeneration(targetChatId, cancelFlag)
                }
            }
            return
        }

        if (isWholeChatPdf || isPrevAnswerPdf) {
            val snapshotForChat = chat.copy(messages = baseMessages)
            val prevMsg = lastAssistantMsg
            launchGeneration(targetChatId) { artifacts ->
                try {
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
                        artifacts.track(file.absolutePath)
                        if (cancelFlag.get()) return@withContext Result.failure<Pair<File, String>>(Exception("Generation stopped."))
                        val savedWhere = GuruPdfGenerator.saveFileToDownloads(appCtx, file, "application/pdf")
                            .getOrDefault("Downloads/SmartFocusAI/${file.name}")
                        Result.success(file to savedWhere)
                    }
                    if (cancelFlag.get()) return@launchGeneration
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
                        reportChatGenerationError(targetChatId, "PDF failed: ${pdfOut.exceptionOrNull()?.message ?: "Unknown error"}")
                    }
                } catch (e: Throwable) {
                    if (!cancelFlag.get() && e !is kotlinx.coroutines.CancellationException) {
                        reportChatGenerationError(targetChatId, "PDF failed: ${e.message ?: "Unknown error"}")
                    }
                } finally {
                    finishGeneration(targetChatId, cancelFlag)
                }
            }
            return
        }

        val activeImagePaths = when {
            hasImages -> imagePaths
            isPhotoFollowUp -> recentHistoryImages
            else -> emptyList()
        }

        launchGeneration(targetChatId) { artifacts ->
            try {
                val outcome = executeEnrichedAiTurn(
                    chatId = targetChatId,
                    providerId = effectiveProvider.id,
                    apiKey = apiKey,
                    model = model,
                    customEndpoint = customEndpoint,
                    tavilyKey = tavilyKeyCopy,
                    conversation = updatedMessages,
                    userQuestion = effectiveQuestion,
                    titleHint = chatTitleHint,
                    runAutoWeb = shouldAutoWeb,
                    fetchRealImages = shouldAttachWebImages && !hasImages && !isPhotoFollowUp && !wantsSketchNotes,
                    studyModeInstruction = withAiMemory(
                        if (wantsSketchNotes) GuruStudyMode.SKETCH_NOTES.instruction
                            else if (studyModeSnapshot == GuruStudyMode.NORMAL) AUTO_TEACH_INSTRUCTION
                            else studyModeSnapshot.instruction
                    ),
                    wantsSketchNotes = wantsSketchNotes,
                    wantsMindMap = wantsMindMap,
                    wantsVideos = wantsVideos,
                    wantsPdf = wantsPdf,
                    wantsSlides = wantsSlides,
                    extraWebContext = hiddenWebCtx,
                    activeImagePaths = activeImagePaths,
                    currentTurnHasImages = hasImages,
                    artifacts = artifacts,
                    cancelFlag = cancelFlag
                )
                if (cancelFlag.get()) return@launchGeneration
                val latestChat = chats.firstOrNull { it.id == targetChatId }
                if (outcome.isSuccess && latestChat != null) {
                    val (baseMsg, routingNotice) = outcome.getOrThrow()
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
                    if (!routingNotice.isNullOrBlank()) {
                        if (currentChatId == targetChatId && screen == "chat") setInfoNotice(routingNotice)
                    } else {
                        if (currentChatId == targetChatId && screen == "chat") clearStatusNotice()
                    }
                } else if (outcome.isFailure) {
                    val errMsg = outcome.exceptionOrNull()?.message ?: "Unknown error"
                    reportChatGenerationError(targetChatId, "Failed to get response: $errMsg")
                }
            } catch (e: Throwable) {
                if (!cancelFlag.get() && e !is kotlinx.coroutines.CancellationException) {
                    reportChatGenerationError(targetChatId, "Failed to get response: ${e.message ?: "Unknown error"}")
                }
            } finally {
                finishGeneration(targetChatId, cancelFlag)
            }
        }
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

    private fun collectRecentActiveImagePaths(
        messages: List<GuruChatMessage>,
        windowSize: Int = 6
    ): List<String> {
        return messages.takeLast(windowSize)
            .filter { it.isUser && it.allImagePaths.isNotEmpty() }
            .takeLast(2)
            .flatMap { it.allImagePaths }
            .distinct()
            .filter { path ->
                runCatching {
                    val f = File(path)
                    f.exists() && f.isFile && f.length() > 0L
                }.getOrDefault(false)
            }
    }

    private fun findBestConnectedVisionProvider(
        preferredId: String? = null,
        excludeId: String? = null
    ): GuruProvider? {
        val orderedIds = buildList {
            if (!preferredId.isNullOrBlank() &&
                preferredId != excludeId &&
                AiAutoModelRouter.isProviderVisionCapable(preferredId)
            ) {
                add(preferredId)
            }
            AiAutoModelRouter.VISION_PROVIDER_FALLBACK_ORDER.forEach { id ->
                if (id != excludeId && id !in this) add(id)
            }
        }
        val providers = allProviders().associateBy { it.id }
        for (id in orderedIds) {
            if (isProviderSavedConnected(id)) {
                return providers[id]
            }
        }
        return null
    }

    /**
     * Executes an API request with:
     * 1. Automatic task-aware model selection (`AUTO_MODEL_ID` / live OpenRouter `:free` + Groq discovery)
     * 2. Vision safety-net replacement if a manual text-only model is given an image
     * 3. Multi-candidate sequential retry on 429/404/400/503 (stops immediately on 401/403 auth errors)
     * 4. Backup connected vision provider routing (e.g. Cerebras → saved Gemini/OpenRouter/Mistral)
     * 5. Offline on-device ML Kit OCR + fast text model fallback when no vision model is available
     * 6. Poisoned-history guard (`includeImages = false` whenever calling a text-only model)
     */
    private suspend fun executeSmartApiRequest(
        chatId: String,
        primaryProviderId: String,
        primaryApiKey: String,
        configuredModel: String,
        primaryCustomEndpoint: String,
        conversation: List<GuruChatMessage>,
        userQuestion: String,
        webContext: String,
        videoContext: String,
        studyModeInstruction: String,
        activeImagePaths: List<String>,
        currentTurnHasImages: Boolean,
        cancelFlag: java.util.concurrent.atomic.AtomicBoolean,
        triedProviderIds: Set<String> = emptySet()
    ): Result<Pair<String, String?>> {
        val providerMap = allProviders().associateBy { it.id }
        val primaryName = providerMap[primaryProviderId]?.name ?: primaryProviderId
        val hasVisionInput = activeImagePaths.isNotEmpty()
        val taskKind = AiAutoModelRouter.detectTaskKind(conversation, userQuestion, hasVisionInput)

        val isAutoPrimary = AiAutoModelRouter.isAutoModelSelection(primaryProviderId, configuredModel)
        if (isAutoPrimary && (primaryProviderId == "openrouter" || primaryProviderId == "groq")) {
            updateGenerationStage(chatId, cancelFlag, when (taskKind) {
                AiTaskKind.VISION -> "$primaryName · finding best vision model..."
                AiTaskKind.DOCUMENT -> "$primaryName · finding best doc reader..."
                else -> "$primaryName · selecting best model..."
            })
        }

        val resolution = withContext(Dispatchers.IO) {
            AiAutoModelRouter.resolveCandidates(
                providerId = primaryProviderId,
                configuredModel = configuredModel,
                apiKey = primaryApiKey,
                taskKind = taskKind,
                allowLiveDiscovery = true,
                maxCandidates = 5,
                cloudflareAccountId = if (primaryProviderId == "cloudflare") savedCloudflareAccountId else ""
            )
        }
        if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))

        var lastError = ""
        var primaryHadAuthError = false
        var cachedOcrResult: OcrExtractionResult? = null
        var hybridVisionOcrHint = ""
        var fallbackLowResReply: Pair<String, String?>? = null

        // Never wait for OCR on the normal vision path. Attachment import warms it in the
        // background; text-only models or an unreadable-photo retry can explicitly wait for it.
        if (hasVisionInput && !cancelFlag.get()) {
            cachedOcrResult = GuruImageOcr.getCachedTextOnly(activeImagePaths)
            if (cachedOcrResult?.hasReadableText == true) {
                hybridVisionOcrHint = GuruImageOcr.formatHybridVisionOcrHint(cachedOcrResult!!)
            }
        }

        suspend fun loadOcrForFallback(): OcrExtractionResult {
            val result = withContext(Dispatchers.IO) {
                GuruImageOcr.extractTextFromImages(
                    context = appCtx,
                    imagePaths = activeImagePaths,
                    isCancelled = { cancelFlag.get() }
                )
            }
            cachedOcrResult = result
            if (result.hasReadableText) hybridVisionOcrHint = GuruImageOcr.formatHybridVisionOcrHint(result)
            return result
        }

        suspend fun runCandidateCall(
            pId: String,
            pKey: String,
            pEndpoint: String,
            candidateModel: String,
            includeImgs: Boolean,
            ocrCtx: String = "",
            highRes: Boolean = false,
            isBackup: Boolean = false
        ): Result<String> {
            updateGenerationPartial(chatId, cancelFlag, "")
            val result = withContext(Dispatchers.IO) {
                requestAiProvider(
                    providerId = pId,
                    apiKey = pKey,
                    model = candidateModel,
                    messages = conversation,
                    customApiUrl = pEndpoint,
                    webSearchContext = webContext,
                    videoSearchContext = videoContext,
                    ocrPhotoContext = ocrCtx,
                    includeImages = includeImgs,
                    highResVision = highRes,
                    studyModeInstruction = studyModeInstruction,
                    connectTimeoutMs = 12_000,
                    readTimeoutMs = if (isBackup) 55_000 else 110_000,
                    onPartialText = { partial ->
                        if (!cancelFlag.get()) {
                            viewModelScope.launch(Dispatchers.Main) {
                                updateGenerationPartial(chatId, cancelFlag, partial)
                            }
                        }
                    },
                    isCancelled = { cancelFlag.get() },
                    onlyImagePaths = activeImagePaths.toSet()
                )
            }
            if (result.isSuccess) {
                // S20: user-visible "Where your key was sent" audit trail — host + timestamp only.
                runCatching { SecurePrefs.recordKeyUsage(appCtx, pId, displayHostForProvider(pId, pEndpoint)) }
            }
            return result
        }

        // Tier 1: Try resolved candidate models on the primary selected provider
        for ((idx, candidateModel) in resolution.candidates.withIndex()) {
            if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
            val shortName = AiAutoModelRouter.shortModelName(candidateModel)
            updateGenerationStage(chatId, cancelFlag, when {
                fallbackLowResReply != null -> "$primaryName · retrying sharper model ($shortName)..."
                idx > 0 -> "$primaryName · trying backup ($shortName)..."
                taskKind == AiTaskKind.VISION -> "$primaryName · reading photo ($shortName)..."
                taskKind == AiTaskKind.DOCUMENT -> "$primaryName · reading doc ($shortName)..."
                isAutoPrimary -> "$primaryName · $shortName..."
                GuruIntentRouter.wantsLongDetailedAnswer(userQuestion) -> "Writing detailed explanation..."
                else -> "$primaryName is thinking..."
            })
            val allowBinaryImages = hasVisionInput &&
                !AiAutoModelRouter.isKnownTextOnlyModel(primaryProviderId, candidateModel)
            if (hasVisionInput && !allowBinaryImages) {
                updateGenerationStage(chatId, cancelFlag, "Reading photo text offline (OCR)...")
                val ocr = loadOcrForFallback()
                if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
                // Never ask a text-only model to solve a new photo it cannot see and OCR could not read.
                if ((currentTurnHasImages || GuruIntentRouter.looksLikePhotoFollowUp(userQuestion)) && !ocr.hasReadableText) {
                    lastError = "Photo text was not readable offline. Try a clearer close-up or a vision-capable provider."
                    continue
                }
            }
            val tier1OcrCtx = when {
                allowBinaryImages -> hybridVisionOcrHint
                hasVisionInput && cachedOcrResult?.hasReadableText == true ->
                    GuruImageOcr.formatOcrContextForPrompt(cachedOcrResult!!)
                else -> ""
            }

            val res = runCandidateCall(
                pId = primaryProviderId,
                pKey = primaryApiKey,
                pEndpoint = primaryCustomEndpoint,
                candidateModel = candidateModel,
                includeImgs = allowBinaryImages,
                ocrCtx = tier1OcrCtx,
                isBackup = idx > 0
            )
            if (res.isSuccess) {
                var replyText = res.getOrThrow()
                // If the fast upload was not legible, retry this same model once with a sharper
                // image and OCR before switching models. This also works with a single candidate.
                if (hasVisionInput && allowBinaryImages && AiAutoModelRouter.isLowResolutionRefusalReply(replyText)) {
                    fallbackLowResReply = replyText to "Tip: Use the Crop icon on the photo to zoom and send only the question you need."
                    updateGenerationStage(chatId, cancelFlag, "$primaryName · retrying clearer photo...")
                    val ocr = loadOcrForFallback()
                    if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
                    val retry = runCandidateCall(
                        pId = primaryProviderId,
                        pKey = primaryApiKey,
                        pEndpoint = primaryCustomEndpoint,
                        candidateModel = candidateModel,
                        includeImgs = true,
                        ocrCtx = if (ocr.hasReadableText) GuruImageOcr.formatHybridVisionOcrHint(ocr) else "",
                        highRes = true,
                        isBackup = true
                    )
                    if (retry.isSuccess && !AiAutoModelRouter.isLowResolutionRefusalReply(retry.getOrThrow())) {
                        replyText = retry.getOrThrow()
                    } else {
                        lastError = retry.exceptionOrNull()?.message ?: "Photo unclear for $shortName."
                        continue
                    }
                }
                val usedHybridTag = if (allowBinaryImages && hybridVisionOcrHint.isNotEmpty()) " + HD OCR" else ""
                val notice = when {
                    fallbackLowResReply != null ->
                        "Solved with a sharper vision model: $shortName$usedHybridTag."
                    resolution.replacedTextOnlyManualModel ->
                        "Photo read via Auto Vision: $shortName$usedHybridTag ($primaryName)."
                    idx > 0 && taskKind == AiTaskKind.VISION ->
                        "Auto Vision fallback: $shortName$usedHybridTag."
                    idx > 0 ->
                        "Primary model busy — switched to $shortName."
                    resolution.isAuto && currentTurnHasImages ->
                        "Auto Vision: $shortName$usedHybridTag"
                    resolution.isAuto && taskKind == AiTaskKind.DOCUMENT ->
                        "Auto Doc Reader: $shortName"
                    else -> null
                }
                return Result.success(replyText to notice)
            }

            val err = res.exceptionOrNull()?.message ?: "Request failed."
            lastError = err
            if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
            if (AiAutoModelRouter.isAuthOrKeyError(err)) {
                primaryHadAuthError = true
                break
            }
            if (!AiAutoModelRouter.isRetryableModelError(err) && !resolution.isAuto && taskKind != AiTaskKind.VISION) {
                break
            }
        }

        // Tier 2 (Vision only): Try any other connected vision-capable API provider automatically
        if (hasVisionInput && !cancelFlag.get()) {
            val backupIds = AiAutoModelRouter.VISION_PROVIDER_FALLBACK_ORDER
                .filter { it != primaryProviderId && isProviderSavedConnected(it) }
            for (backupId in backupIds) {
                if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
                val bKey = savedKeys[backupId].orEmpty()
                val bEndpoint = if (backupId == "cloudflare") savedCloudflareAccountId else savedCustomUrl
                val bName = providerMap[backupId]?.name ?: backupId
                val bRes = withContext(Dispatchers.IO) {
                    AiAutoModelRouter.resolveCandidates(
                        providerId = backupId,
                        configuredModel = AUTO_MODEL_ID,
                        apiKey = bKey,
                        taskKind = AiTaskKind.VISION,
                        allowLiveDiscovery = true,
                        maxCandidates = 2,
                        cloudflareAccountId = if (backupId == "cloudflare") savedCloudflareAccountId else ""
                    )
                }
                for (bModel in bRes.candidates) {
                    if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
                    val bShort = AiAutoModelRouter.shortModelName(bModel)
                    updateGenerationStage(chatId, cancelFlag, "Reading photo via $bName ($bShort)...")
                    val attempt = runCandidateCall(
                        pId = backupId,
                        pKey = bKey,
                        pEndpoint = bEndpoint,
                        candidateModel = bModel,
                        includeImgs = true,
                        ocrCtx = hybridVisionOcrHint,
                        highRes = fallbackLowResReply != null,
                        isBackup = true
                    )
                    if (attempt.isSuccess) {
                        val bReply = attempt.getOrThrow()
                        if (AiAutoModelRouter.isLowResolutionRefusalReply(bReply)) {
                            if (fallbackLowResReply == null) {
                                fallbackLowResReply = bReply to "Tip: Crop the photo to only the question you need so the AI gets a sharp image."
                            }
                            continue
                        }
                        val notice = "$primaryName vision unavailable/low-res — photo read via $bName ($bShort)."
                        return Result.success(bReply to notice)
                    }
                    val bErr = attempt.exceptionOrNull()?.message.orEmpty()
                    if (AiAutoModelRouter.isAuthOrKeyError(bErr)) break
                }
            }
        }

        // Tier 3 (Vision fallback on text-only / busy / low-res-refusing vision providers): Offline ML Kit OCR + fast text model
        if (hasVisionInput && !primaryHadAuthError && !cancelFlag.get()) {
            updateGenerationStage(chatId, cancelFlag, "Reading photo text offline (OCR)...")
            val ocr = loadOcrForFallback()
            if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
            if (ocr.hasReadableText) {
                val ocrPrompt = GuruImageOcr.formatOcrContextForPrompt(ocr)
                val textPool = withContext(Dispatchers.IO) {
                    AiAutoModelRouter.resolveCandidates(
                        providerId = primaryProviderId,
                        configuredModel = configuredModel,
                        apiKey = primaryApiKey,
                        taskKind = AiTaskKind.CHAT,
                        allowLiveDiscovery = true,
                        maxCandidates = 3,
                        cloudflareAccountId = if (primaryProviderId == "cloudflare") savedCloudflareAccountId else ""
                    )
                }
                for (tModel in textPool.candidates) {
                    if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
                    val tShort = AiAutoModelRouter.shortModelName(tModel)
                    updateGenerationStage(chatId, cancelFlag, "$primaryName · solving from photo ($tShort)...")
                    val attempt = runCandidateCall(
                        pId = primaryProviderId,
                        pKey = primaryApiKey,
                        pEndpoint = primaryCustomEndpoint,
                        candidateModel = tModel,
                        includeImgs = false,
                        ocrCtx = ocrPrompt
                    )
                    if (attempt.isSuccess) {
                        val reason = if (!AiAutoModelRouter.isProviderVisionCapable(primaryProviderId)) {
                            "$primaryName text-only hai"
                        } else {
                            "vision model was busy"
                        }
                        val notice = "Photo read via offline OCR and solved with $tShort ($reason)."
                        return Result.success(attempt.getOrThrow() to notice)
                    }
                    val tErr = attempt.exceptionOrNull()?.message.orEmpty()
                    if (AiAutoModelRouter.isAuthOrKeyError(tErr)) break
                }
            } else if (!currentTurnHasImages && !GuruIntentRouter.looksLikePhotoFollowUp(userQuestion)) {
                // Only independent text turns may continue without OCR; a photo-related follow-up
                // must not pretend it can see an image when every vision/OCR attempt failed.
                val textPool = withContext(Dispatchers.IO) {
                    AiAutoModelRouter.resolveCandidates(
                        providerId = primaryProviderId,
                        configuredModel = configuredModel,
                        apiKey = primaryApiKey,
                        taskKind = AiTaskKind.CHAT,
                        allowLiveDiscovery = true,
                        maxCandidates = 3,
                        cloudflareAccountId = if (primaryProviderId == "cloudflare") savedCloudflareAccountId else ""
                    )
                }
                for (tModel in textPool.candidates) {
                    if (cancelFlag.get()) return Result.failure(Exception("Generation stopped."))
                    val tShort = AiAutoModelRouter.shortModelName(tModel)
                    updateGenerationStage(chatId, cancelFlag, "$primaryName · $tShort...")
                    val attempt = runCandidateCall(
                        pId = primaryProviderId,
                        pKey = primaryApiKey,
                        pEndpoint = primaryCustomEndpoint,
                        candidateModel = tModel,
                        includeImgs = false
                    )
                    if (attempt.isSuccess) {
                        return Result.success(attempt.getOrThrow() to null)
                    }
                    val tErr = attempt.exceptionOrNull()?.message.orEmpty()
                    if (AiAutoModelRouter.isAuthOrKeyError(tErr)) break
                }
            } else if (lastError.isBlank()) {
                lastError = "No live vision model is available for this provider and clear text was not detected in the photo. " +
                    "Send a sharp close-up photo, or connect an OpenRouter / Gemini key (Auto mode)."
            }
        }

        // If every alternate vision model & OCR retry couldn't beat a low-res reply, return the
        // saved vision reply gracefully with the Crop tip instead of showing a raw red error!
        if (fallbackLowResReply != null) {
            return Result.success(fallbackLowResReply)
        }

        // Auto API-key failover: this key hit its rate limit / quota → automatically move to the
        // next connected AI provider and answer from there (recursion is bounded by triedProviderIds).
        if (!primaryHadAuthError && lastError.isNotBlank() && isApiLimitError(lastError) && !cancelFlag.get()) {
            val alreadyTried = triedProviderIds + primaryProviderId
            val nextProvider = allProviders().firstOrNull {
                it.id !in alreadyTried && it.id != "custom" && !savedKeys[it.id].isNullOrBlank()
            }
            val nextKey = nextProvider?.let { savedKeys[it.id].orEmpty() }.orEmpty()
            if (nextProvider != null && nextKey.isNotBlank()) {
                val switchNote = "$primaryName API key limit reached — switching to ${nextProvider.name} automatically."
                updateGenerationStage(chatId, cancelFlag, switchNote)
                if (currentChatId == chatId && screen == "chat") setInfoNotice(switchNote)
                val retry = executeSmartApiRequest(
                    chatId = chatId,
                    primaryProviderId = nextProvider.id,
                    primaryApiKey = nextKey,
                    configuredModel = savedModels[nextProvider.id].orEmpty(),
                    primaryCustomEndpoint = if (nextProvider.id == "cloudflare") savedCloudflareAccountId else savedCustomUrl,
                    conversation = conversation,
                    userQuestion = userQuestion,
                    webContext = webContext,
                    videoContext = videoContext,
                    studyModeInstruction = studyModeInstruction,
                    activeImagePaths = activeImagePaths,
                    currentTurnHasImages = currentTurnHasImages,
                    cancelFlag = cancelFlag,
                    triedProviderIds = alreadyTried
                )
                if (retry.isSuccess) {
                    val (reply, notice) = retry.getOrThrow()
                    val combined = if (notice.isNullOrBlank()) "Got a reply from ${nextProvider.name} (limit failover)."
                        else "$notice · Got a reply from ${nextProvider.name} (limit failover)."
                    return Result.success(reply to combined)
                }
                // The deeper call already attempted further providers — surface its result as-is.
                return retry
            }
        }

        val finalMsg = when {
            primaryHadAuthError -> "$lastError (Verify your $primaryName API key in Settings.)"
            lastError.isNotBlank() -> lastError
            else -> "Could not get a response from $primaryName."
        }
        return Result.failure(Exception(finalMsg))
    }

    /** True when an AI error means the key's rate limit / quota is exhausted (not an auth problem). */
    private fun isApiLimitError(message: String): Boolean = Regex(
        """(?i)\b429\b|rate.?limit|quota|too many requests|usage limit|limit exceeded|capacity exceeded|free tier|resource has been exhausted|daily limit|monthly limit|out of credits?|credit balance"""
    ).containsMatchIn(message)

    /** Drops programming-code fences from AI text when a local graph was already drawn instead. */
    private fun stripPlottingCodeBlocks(text: String): String {
        if (!Regex("""(?i)plt\.|matplotlib|import numpy|seaborn|```mermaid""").containsMatchIn(text)) return text
        return text.replace(Regex("""(?s)```.*?```"""), "").trim()
    }

    private fun graphRequestNeedsExplanation(prompt: String): Boolean = Regex(
        """(?i)\b(solve|explain|derive|calculate|simplify|solution|samjhao|samjha|hal\s+karo|explanation)\b|हल\s*करो|समझाओ"""
    ).containsMatchIn(prompt)

    private suspend fun buildLocalGraphReply(
        question: String,
        history: List<GuruChatMessage>,
        artifacts: TutorGenerationArtifacts,
        isCancelled: () -> Boolean = { false }
    ): GuruChatMessage {
        val equations = MathExprParser.extractEquationsWithHistory(question, history)
        if (equations.isEmpty()) {
            return GuruChatMessage(
                text = "Send the equation for the graph, for example `y = x^2` and `y = 2x + 1`. " +
                    "If you want a graph of the previous question, please also share its equation.",
                isUser = false
            )
        }
        val sketch = Regex("""(?i)\b(sketch|hand\s*drawn)\b|स्केच""").containsMatchIn(question)
        val graph = withContext(Dispatchers.Default) {
            val rendered = GuruStudyDiagramRenderer.renderMathGraph(appCtx, equations, "Coordinate graph", sketchStyle = sketch)
            rendered?.path?.let(artifacts::track)
            if (isCancelled()) {
                rendered?.path?.let { runCatching { File(it).delete() } }
                null
            } else rendered
        } ?: return GuruChatMessage(text = "A graph could not be created for these equations. Please check the equations and send them again.", isUser = false)
        return GuruChatMessage(
            text = "**Graph**\n\n${graph.summaryMarkdown}\n\n" +
                "Each equation has a different color. Boundaries of strict inequalities are drawn dashed.",
            isUser = false,
            imagePath = graph.path,
            imageMimeType = "image/png",
            isGeneratedImage = true,
            imageEngineLabel = "On-device math graph",
            imagePromptUsed = question
        )
    }

    private suspend fun attachGraphPdf(
        reply: GuruChatMessage,
        title: String,
        artifacts: TutorGenerationArtifacts,
        cancelFlag: java.util.concurrent.atomic.AtomicBoolean
    ): GuruChatMessage {
        val result = withContext(Dispatchers.IO) {
            GuruPdfGenerator.createNotesPdf(
                context = appCtx,
                title = title.ifBlank { "Graph" },
                markdownBody = reply.text,
                localImagePaths = reply.allImagePaths
            ).also { it.getOrNull()?.absolutePath?.let(artifacts::track) }
        }
        val file = result.getOrNull() ?: return reply.copy(text = reply.text + "\n\nPDF could not be created.")
        if (!cancelFlag.get()) {
            withContext(Dispatchers.IO) { GuruPdfGenerator.saveFileToDownloads(appCtx, file, "application/pdf") }
        }
        return reply.copy(pdfFilePath = file.absolutePath, pdfTitle = file.name)
    }

    private suspend fun executeEnrichedAiTurn(
        chatId: String,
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
        studyModeInstruction: String,
        wantsSketchNotes: Boolean,
        wantsMindMap: Boolean,
        wantsVideos: Boolean,
        wantsPdf: Boolean,
        wantsSlides: Boolean,
        extraWebContext: String = "",
        activeImagePaths: List<String> = emptyList(),
        currentTurnHasImages: Boolean = false,
        artifacts: TutorGenerationArtifacts,
        cancelFlag: java.util.concurrent.atomic.AtomicBoolean = java.util.concurrent.atomic.AtomicBoolean(false)
    ): Result<Pair<GuruChatMessage, String?>> {
        var webContext = extraWebContext
        var webSources = emptyList<GuruWebSource>()
        val initialImages = mutableListOf<GuruWebImage>()
        var fetchedVideos = emptyList<GuruVideoResult>()

        if (wantsVideos) {
            updateGenerationStage(chatId, cancelFlag, "Searching study videos...")
            val effectiveVideoPrompt = resolveVideoPromptWithHistory(userQuestion, conversation)
            fetchedVideos = withContext(Dispatchers.IO) {
                runCatching { searchStudyVideos(tavilyKey, effectiveVideoPrompt, maxVideos = 5) }
                    .getOrDefault(emptyList())
            }
        }

        if (runAutoWeb) {
            updateGenerationStage(chatId, cancelFlag, "Searching the web...")
            val includeInitialImgs = fetchRealImages && GuruIntentRouter.shouldAttachRealWebImages(userQuestion) &&
                GuruIntentRouter.isExplicitShowRealImageRequest(userQuestion)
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
                initialImages.addAll(r.images.filter { GuruIntentRouter.isRelevantStudyImage(userQuestion, it) })
            }
        }

        val videoContext = buildVideoPromptContext(fetchedVideos)
        val aiRes = executeSmartApiRequest(
            chatId = chatId,
            primaryProviderId = providerId,
            primaryApiKey = apiKey,
            configuredModel = model,
            primaryCustomEndpoint = customEndpoint,
            conversation = conversation,
            userQuestion = userQuestion,
            webContext = webContext,
            videoContext = videoContext,
            studyModeInstruction = studyModeInstruction,
            activeImagePaths = activeImagePaths,
            currentTurnHasImages = currentTurnHasImages,
            cancelFlag = cancelFlag
        )
        if (aiRes.isFailure) return Result.failure(aiRes.exceptionOrNull()!!)

        val (rawReplyTextFromProvider, routingNotice) = aiRes.getOrThrow()
        // Centralized output sanitizer (works the same for every BYOK provider): fixes a narrow
        // glitch some models produce where an intended line break survives as the literal two
        // characters backslash+n instead of a real newline, so replies never show that artifact
        // mid-sentence while real LaTeX commands starting with "n" (\nu, \neq, \nabla, ...) are
        // left untouched for the normal LaTeX-to-Unicode formatting pass below to handle.
        val rawReplyText = GuruMathAndMarkdown.fixDoubleEscapedNewlines(rawReplyTextFromProvider)
        val withoutLegacyTag = GuruIntentRouter.stripLegacyGenerateImageTags(rawReplyText)
        val (cleanText, imageTagQueries) = GuruIntentRouter.extractWebImageTags(withoutLegacyTag)

        // Fetch REAL educational web diagrams/photos when helpful (zero AI image generation!)
        val finalImages = mutableListOf<GuruWebImage>()
        val seenImgUrls = HashSet<String>()
        val wantsStudyImage = fetchRealImages &&
            GuruIntentRouter.shouldAttachRealWebImages(userQuestion, imageTagQueries)
        if (wantsStudyImage) {
            updateGenerationStage(chatId, cancelFlag, "Fetching web study images...")
            val relevantTags = imageTagQueries.filter { GuruIntentRouter.isRelevantStudyImageQuery(userQuestion, it) }
            val queries = if (relevantTags.isNotEmpty()) relevantTags
            else listOf(GuruIntentRouter.expandConceptQueryForImages(userQuestion).ifBlank { userQuestion })
            val fetched = withContext(Dispatchers.IO) {
                queries.flatMap { q -> searchWebStudyImages(tavilyKey, q, maxImages = 3) }
            }
            fetched.forEach {
                if (finalImages.size < 4 && GuruIntentRouter.isRelevantStudyImage(userQuestion, it) &&
                    seenImgUrls.add(it.imageUrl)) finalImages.add(it)
            }
            if (finalImages.isEmpty()) {
                initialImages.forEach {
                    if (finalImages.size < 3 && seenImgUrls.add(it.imageUrl)) finalImages.add(it)
                }
            }
        }

        val graphReply = if (GuruIntentRouter.isGraphDrawRequest(userQuestion)) {
            val candidate = buildLocalGraphReply(userQuestion, conversation.dropLast(1), artifacts) { cancelFlag.get() }
            candidate.takeIf { it.imagePath != null }
        } else null

        val sketchPaths = if (wantsSketchNotes && graphReply == null) {
            updateGenerationStage(chatId, cancelFlag, if (wantsMindMap) "Drawing mind map..." else "Drawing sketch notes...")
            withContext(Dispatchers.Default) {
                runCatching {
                    val doc = GuruSketchnoteParser.parse(cleanText, titleHint)
                    GuruSketchnoteRenderer.render(appCtx, doc, wantsMindMap) { cancelFlag.get() }
                        .also(artifacts::trackAll)
                }.getOrDefault(emptyList())
            }
        } else emptyList()
        val visualPaths = graphReply?.allImagePaths ?: sketchPaths

        var pdfPath: String? = null
        var pdfTitle: String? = null
        if (wantsPdf) {
            updateGenerationStage(chatId, cancelFlag, "Creating PDF...")
            val t = titleHint.ifBlank { "Study Notes" }
            val pdfRes = withContext(Dispatchers.IO) {
                GuruPdfGenerator.createNotesPdf(
                    context = appCtx,
                    title = t,
                    markdownBody = cleanText,
                    localImagePaths = visualPaths,
                    remoteImages = finalImages.take(2),
                    sources = webSources
                ).also { it.getOrNull()?.absolutePath?.let(artifacts::track) }
            }
            if (pdfRes.isSuccess) {
                val f = pdfRes.getOrThrow()
                pdfPath = f.absolutePath
                pdfTitle = "$t.pdf"
                if (!cancelFlag.get()) withContext(Dispatchers.IO) {
                    GuruPdfGenerator.saveFileToDownloads(appCtx, f, "application/pdf")
                }
            }
        }

        var slidesPath: String? = null
        if (wantsSlides) {
            updateGenerationStage(chatId, cancelFlag, "Creating Google Slides deck...")
            val t = titleHint.ifBlank { "Study Slides" }
            val sRes = withContext(Dispatchers.IO) {
                GuruSlidesGenerator.createPptxFile(appCtx, t, cleanText)
                    .also { it.getOrNull()?.absolutePath?.let(artifacts::track) }
            }
            if (sRes.isSuccess) {
                val f = sRes.getOrThrow()
                slidesPath = f.absolutePath
                if (!cancelFlag.get()) withContext(Dispatchers.IO) {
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
                text = if (graphReply != null) "${stripPlottingCodeBlocks(cleanText)}\n\n${graphReply.text}" else cleanText,
                isUser = false,
                imagePath = visualPaths.firstOrNull(),
                imagePaths = if (visualPaths.size > 1) visualPaths else emptyList(),
                imageMimeType = if (visualPaths.isNotEmpty()) "image/png" else null,
                isGeneratedImage = visualPaths.isNotEmpty(),
                imageEngineLabel = graphReply?.imageEngineLabel
                    ?: if (sketchPaths.isNotEmpty()) (if (wantsMindMap) "On-device mind map" else "On-device sketch notes") else null,
                imagePromptUsed = if (visualPaths.isNotEmpty()) userQuestion else null,
                webImages = finalImages,
                webSources = webSources,
                webVideos = fetchedVideos,
                pdfFilePath = pdfPath,
                pdfTitle = pdfTitle,
                slidesFilePath = slidesPath
            ) to routingNotice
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
        if (isChatGenerating(targetChat.id) || readingDocument || processingImage) return
        val lastUserIdx = targetChat.messages.indexOfLast { it.isUser }
        if (lastUserIdx < 0) return

        val lastQuestion = targetChat.messages[lastUserIdx].text
        val hasDoc = !targetChat.messages[lastUserIdx].documentText.isNullOrBlank()
        val hasImg = targetChat.messages[lastUserIdx].allImagePaths.isNotEmpty()
        val previousGenerated = targetChat.messages.drop(lastUserIdx + 1)
            .lastOrNull { !it.isUser && it.isGeneratedImage }
        val prevReplyWasGeneratedImg = previousGenerated != null
        val previousVisualMode = previousGenerated?.imageEngineLabel.orEmpty()
        val studyModeSnapshot = studyMode
        val wantsGraph = !hasDoc && !hasImg && GuruIntentRouter.isGraphDrawRequest(lastQuestion)
        val graphOnly = wantsGraph && !graphRequestNeedsExplanation(lastQuestion)
        val wantsSketchNotes = !wantsGraph &&
            (studyModeSnapshot == GuruStudyMode.SKETCH_NOTES || GuruIntentRouter.isSketchNotesRequest(lastQuestion) ||
                previousVisualMode == "On-device sketch notes" || previousVisualMode == "On-device mind map")
        val wantsMindMap = wantsSketchNotes && (previousVisualMode == "On-device mind map" ||
            Regex("""(?i)mind\s*map|माइंड\s*मैप""").containsMatchIn(lastQuestion))
        val wantsImageGen = !wantsGraph && !wantsSketchNotes && !hasDoc && !hasImg && lastQuestion.isNotBlank() &&
            (prevReplyWasGeneratedImg || GuruIntentRouter.isExplicitImageGenerationRequest(lastQuestion))

        val conversation = targetChat.messages.take(lastUserIdx + 1)
        val recentHistoryImages = collectRecentActiveImagePaths(conversation.dropLast(1), windowSize = 6)
        val isPhotoFollowUp = !hasImg && recentHistoryImages.isNotEmpty() &&
            GuruIntentRouter.looksLikePhotoFollowUp(lastQuestion)
        val activeImagePaths = when {
            hasImg -> conversation[lastUserIdx].allImagePaths
            isPhotoFollowUp -> recentHistoryImages
            else -> emptyList()
        }

        val canRegenImg = hasAnyImageGenApiKey() ||
            (availableProviders().isNotEmpty() && GuruApiImageGenerator.isStructuredVectorStudyPrompt(lastQuestion))
        if (wantsImageGen && !canRegenImg) {
            setErrorNotice("Please add an image-capable API key in Settings first.")
            screen = "settings"
            return
        }

        val savedProv = allProviders().firstOrNull { it.id == selectedProviderId && isProviderSavedConnected(it.id) }
            ?: availableProviders().firstOrNull()
        val effectiveProvider = savedProv
            ?: (allProviders().firstOrNull { it.id == selectedProviderId } ?: GURU_PROVIDERS.first())
        if (savedProv != null && selectedProviderId != savedProv.id) {
            selectedProviderId = savedProv.id
        }
        val providerConnected = isProviderSavedConnected(effectiveProvider.id)
        if (!graphOnly && !wantsImageGen && !providerConnected) {
            setErrorNotice("Please add an API key in Settings to regenerate answers.")
            screen = "settings"
            return
        }

        val wantsPdf = GuruIntentRouter.isPdfExportRequest(lastQuestion)
        val wantsSlides = GuruIntentRouter.isSlidesExportRequest(lastQuestion)
        val wantsVideos = !hasImg && !wantsImageGen && GuruIntentRouter.isStudyVideoRequest(lastQuestion)

        val apiKey = savedKeys[effectiveProvider.id].orEmpty()
        val model = savedModels[effectiveProvider.id].orEmpty().trim()
            .ifBlank { if (effectiveProvider.id == "custom") "" else AUTO_MODEL_ID }
        val customEndpoint = if (effectiveProvider.id == "cloudflare") savedCloudflareAccountId else savedCustomUrl
        val tavilyKeyCopy = savedTavilyKey
        val shouldAutoWeb = !wantsImageGen && !wantsSketchNotes && autoWebSearchEnabled && GuruIntentRouter.shouldAutoWebSearch(
            lastQuestion,
            hasDoc,
            hasImg || isPhotoFollowUp
        )
        val shouldAttachWebImages = autoWebImagesEnabled

        val trimmedChat = targetChat.copy(
            updatedAt = System.currentTimeMillis(),
            messages = conversation
        )
        val discardedReplies = targetChat.messages.drop(lastUserIdx + 1)
        val trimmedChats = listOf(trimmedChat) + chats.filterNot { it.id == targetChat.id }
        updateAndPersistChats(trimmedChats)
        if (discardedReplies.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { AiTutorStorage.deleteAttachmentsForMessages(appCtx, discardedReplies, trimmedChats) }
            }
        }

        val initialStage = when {
            graphOnly -> "Drawing graph..."
            wantsImageGen -> "Regenerating study diagram (≤720p)..."
            hasImg -> "${effectiveProvider.name} · reading photo..."
            wantsVideos -> "Finding verified study videos..."
            shouldAutoWeb -> "Searching the web..."
            else -> "Thinking..."
        }
        clearStatusNotice()
        val targetId = targetChat.id
        val cancelFlag = beginGeneration(targetId, initialStage)

        if (graphOnly) {
            launchGeneration(targetId) { artifacts ->
                try {
                    var reply = buildLocalGraphReply(lastQuestion, conversation.dropLast(1), artifacts) { cancelFlag.get() }
                    if (wantsPdf && reply.imagePath != null) reply = attachGraphPdf(reply, targetChat.title, artifacts, cancelFlag)
                    if (cancelFlag.get()) return@launchGeneration
                    val latest = chats.firstOrNull { it.id == targetId } ?: return@launchGeneration
                    val updated = latest.copy(updatedAt = System.currentTimeMillis(), messages = latest.messages + reply)
                    updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetId })
                } catch (e: Throwable) {
                    if (!cancelFlag.get() && e !is kotlinx.coroutines.CancellationException) {
                        reportChatGenerationError(targetId, "Graph could not be drawn: ${e.message ?: "Unknown error"}")
                    }
                } finally {
                    finishGeneration(targetId, cancelFlag)
                }
            }
            return
        }
        if (wantsImageGen) {
            val cleanImgPrompt = GuruIntentRouter.extractImageGenerationPrompt(lastQuestion)
            val prefProvId = selectedProviderId
            val dedKey = savedImageApiKey
            val dedCfAcc = savedImageCfAccountId
            val keysSnapshot = savedKeys.toMap()
            val chatCfAcc = savedCloudflareAccountId
            launchGeneration(targetId) { artifacts ->
                try {
                    val imgRes = withContext(Dispatchers.IO) {
                        GuruApiImageGenerator.generate(
                            context = appCtx,
                            prompt = cleanImgPrompt,
                            preferredProviderId = prefProvId,
                            dedicatedImageKey = dedKey,
                            dedicatedCfAccountId = dedCfAcc,
                            savedKeys = keysSnapshot,
                            savedChatCfAccountId = chatCfAcc,
                            onStageUpdate = { stage ->
                                viewModelScope.launch {
                                    updateGenerationStage(targetId, cancelFlag, stage)
                                }
                            },
                            isCancelled = { cancelFlag.get() }
                        ).also { result -> result.getOrNull()?.localPath?.let(artifacts::track) }
                    }
                    if (cancelFlag.get()) return@launchGeneration
                    val latest = chats.firstOrNull { it.id == targetId }
                    if (imgRes.isSuccess && latest != null) {
                        val gen = imgRes.getOrThrow()
                        val caption = gen.revisedPrompt.takeIf { it.isNotBlank() }
                            ?: "Study diagram for: **${cleanImgPrompt.take(180)}**"
                        val mime = if (gen.localPath.endsWith(".png", ignoreCase = true)) "image/png" else "image/jpeg"
                        val updated = latest.copy(
                            updatedAt = System.currentTimeMillis(),
                            messages = latest.messages + GuruChatMessage(
                                text = caption,
                                isUser = false,
                                imagePath = gen.localPath,
                                imageMimeType = mime,
                                isGeneratedImage = true,
                                imageEngineLabel = gen.engineLabel,
                                imagePromptUsed = cleanImgPrompt
                            )
                        )
                        updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetId })
                        if (currentChatId == targetId && screen == "chat") setInfoNotice("Regenerated via ${gen.engineLabel}.")
                    } else {
                        val err = imgRes.exceptionOrNull()
                        if (err is StudyImagePolicyBlockedException && latest != null) {
                            val updated = latest.copy(
                                updatedAt = System.currentTimeMillis(),
                                messages = latest.messages + GuruChatMessage(
                                    text = err.message.orEmpty(),
                                    isUser = false
                                )
                            )
                            updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetId })
                            if (currentChatId == targetId && screen == "chat") setInfoNotice("Only educational / study diagrams & graphs are allowed.")
                        } else {
                            reportChatGenerationError(targetId, "Regenerate diagram failed: ${err?.message ?: "Unknown error"}")
                        }
                    }
                } catch (e: Throwable) {
                    if (!cancelFlag.get() && e !is kotlinx.coroutines.CancellationException) {
                        reportChatGenerationError(targetId, "Regenerate diagram failed: ${e.message ?: "Unknown error"}")
                    }
                } finally {
                    finishGeneration(targetId, cancelFlag)
                }
            }
            return
        }

        launchGeneration(targetId) { artifacts ->
            try {
                val outcome = executeEnrichedAiTurn(
                    chatId = targetId,
                    providerId = effectiveProvider.id,
                    apiKey = apiKey,
                    model = model,
                    customEndpoint = customEndpoint,
                    tavilyKey = tavilyKeyCopy,
                    conversation = conversation,
                    userQuestion = lastQuestion,
                    titleHint = targetChat.title,
                    runAutoWeb = shouldAutoWeb,
                    fetchRealImages = shouldAttachWebImages && !hasImg && !isPhotoFollowUp && !wantsSketchNotes,
                    studyModeInstruction = withAiMemory(
                        if (wantsSketchNotes) GuruStudyMode.SKETCH_NOTES.instruction
                            else if (studyModeSnapshot == GuruStudyMode.NORMAL) AUTO_TEACH_INSTRUCTION
                            else studyModeSnapshot.instruction
                    ),
                    wantsSketchNotes = wantsSketchNotes,
                    wantsMindMap = wantsMindMap,
                    wantsVideos = wantsVideos,
                    wantsPdf = wantsPdf,
                    wantsSlides = wantsSlides,
                    activeImagePaths = activeImagePaths,
                    currentTurnHasImages = hasImg,
                    artifacts = artifacts,
                    cancelFlag = cancelFlag
                )
                if (cancelFlag.get()) return@launchGeneration
                val latestChat = chats.firstOrNull { it.id == targetId }
                if (outcome.isSuccess && latestChat != null) {
                    val (replyMsg, routingNotice) = outcome.getOrThrow()
                    val updated = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + replyMsg
                    )
                    updateAndPersistChats(listOf(updated) + chats.filterNot { it.id == targetId })
                    if (currentChatId == targetId && screen == "chat") {
                        if (!routingNotice.isNullOrBlank()) setInfoNotice(routingNotice) else clearStatusNotice()
                    }
                } else if (outcome.isFailure) {
                    val errMsg = outcome.exceptionOrNull()?.message ?: "Unknown error"
                    reportChatGenerationError(targetId, "Regenerate failed: $errMsg")
                }
            } catch (e: Throwable) {
                if (!cancelFlag.get() && e !is kotlinx.coroutines.CancellationException) {
                    reportChatGenerationError(targetId, "Regenerate failed: ${e.message ?: "Unknown error"}")
                }
            } finally {
                finishGeneration(targetId, cancelFlag)
            }
        }
    }

    // =====================================================================================
    // Test Dashboard + Result Dashboard
    // Fresh, standalone system (does not reuse GuruStudyTools.kt's in-chat quiz parser/UI).
    // Subject list comes straight from the stored student profile (Board + Class + Stream) —
    // never re-asked. Chapters/questions/grading are AI-generated through the SAME provider
    // credentials already saved for chat, using a dedicated JSON-only system prompt so the
    // normal tutor persona instructions never leak into a graded exam paper.
    // =====================================================================================

    private fun profileFact(prefix: String): String =
        SmartFocusMemory.facts(appCtx)
            .firstOrNull { it.startsWith(prefix, ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            .orEmpty()

    fun studentClassLevel(): String = profileFact("Class:")
    fun studentBoard(): String = profileFact("Board:").ifBlank { "CBSE" }
    fun studentStream(): String = profileFact("Stream:")
    fun studentMedium(): String = profileFact("Medium:").ifBlank { "English" }

    fun testSubjectOptions(): List<String> =
        GuruTestCurriculum.subjectsFor(studentClassLevel(), studentStream())

    /** Resets all Test/Result flow state and opens the shared selector at the Subject step. */
    private fun resetTestFlow(mode: String) {
        testFlowMode = mode
        testStep = "subject"
        testSelectedSubject = ""
        testSelectedCategory = ""
        testSelectedChapter = ""
        testSelectedType = null
        testSelectedCount = 20
        testChapterOptions = emptyList()
        testChapterLoading = false
        testChapterError = ""
        testManualChapterInput = ""
        testGenerating = false
        testGenerationError = ""
        currentTestPaper = null
        testUserAnswers.clear()
        testGrading = false
        testGradingError = ""
        currentTestAttempt = null
        resultViewAttempt = null
        resultLookedUp = false
    }

    fun startTestFlow() {
        resetTestFlow("test")
        screen = "test_flow"
    }

    fun startResultFlow() {
        resetTestFlow("result")
        screen = "test_flow"
        // The student already picked a subject/board/chapter/type once, to take the Test in the
        // first place — Result should never make them repeat that selection, it should just show
        // the most recently taken test's marks straight away. Only fall back to the manual
        // subject/chapter/type picker (the old behavior) if nothing has ever been attempted yet.
        viewModelScope.launch {
            val latest = withContext(Dispatchers.IO) { GuruTestStorage.attemptedCombos(appCtx).firstOrNull() }
            if (latest != null) {
                testSelectedSubject = latest.subject
                testSelectedChapter = latest.chapter
                testSelectedType = GuruTestType.fromId(latest.typeId)
                testStep = "outcome"
                resultViewAttempt = latest
                resultLookedUp = true
            }
        }
    }

    fun backToTestFlowStep(step: String) {
        testStep = step
        if (step == "subject") {
            testSelectedCategory = ""
            testSelectedChapter = ""
            testSelectedType = null
        } else if (step == "category") {
            testSelectedChapter = ""
            testSelectedType = null
        } else if (step == "chapter") {
            testSelectedType = null
        }
    }

    private val TEST_JSON_SYSTEM_PROMPT =
        "You are an exam-question and grading engine for Indian school boards. " +
            "You NEVER write conversational text, greetings, explanations outside the data, or markdown code fences. " +
            "You ALWAYS reply with exactly one raw JSON array and nothing else — no leading or trailing text."

    /** Runs one JSON-only AI request, trying auto-picked candidate models in order like the Settings
     * connection test — and, crucially, falling through to every other connected provider/API key
     * (not just the currently selected one) the moment one key is rate-limited/out of quota, so a
     * long test-generation run keeps going on a different key instead of failing outright. */
    private suspend fun requestTestJson(prompt: String, taskKind: AiTaskKind): Result<String> {
        val connected = availableProviders()
        if (connected.isEmpty()) return Result.failure(Exception("Connect an API key in Settings first."))
        // Try the student's actively selected provider first (keeps behavior predictable / cheapest
        // model first), then fall through to every other connected provider in turn.
        val ordered = connected.sortedByDescending { it.id == selectedProviderId }
        return withContext(Dispatchers.IO) {
            var lastErr: Throwable = Exception("No available model found.")
            for (provider in ordered) {
                val apiKey = savedKeys[provider.id].orEmpty()
                if (apiKey.isBlank()) continue
                val model = savedModels[provider.id].orEmpty().trim().ifBlank { if (provider.id == "custom") "" else AUTO_MODEL_ID }
                val customEndpoint = if (provider.id == "cloudflare") savedCloudflareAccountId else savedCustomUrl
                val routed = AiAutoModelRouter.resolveCandidates(
                    providerId = provider.id,
                    configuredModel = model,
                    apiKey = apiKey,
                    taskKind = taskKind,
                    allowLiveDiscovery = true,
                    maxCandidates = 4,
                    cloudflareAccountId = if (provider.id == "cloudflare") customEndpoint else ""
                )
                val candidates = routed.candidates.ifEmpty { listOf(provider.defaultModel).filter { it.isNotBlank() } }
                for (candidate in candidates) {
                    val res = requestAiProvider(
                        providerId = provider.id,
                        apiKey = apiKey,
                        model = candidate,
                        messages = listOf(GuruChatMessage(prompt, true)),
                        customApiUrl = customEndpoint,
                        includeImages = false,
                        systemPromptOverride = TEST_JSON_SYSTEM_PROMPT,
                        readTimeoutMs = 120_000
                    )
                    if (res.isSuccess) {
                        runCatching {
                            SecurePrefs.recordKeyUsage(appCtx, provider.id, displayHostForProvider(provider.id, customEndpoint))
                        }
                        return@withContext res
                    }
                    val msg = res.exceptionOrNull()?.message ?: "Unknown error"
                    lastErr = res.exceptionOrNull() ?: Exception(msg)
                    // A dead/invalid key on THIS candidate model won't suddenly work on another model
                    // of the same provider — stop wasting calls on it and move straight to the next
                    // connected provider (the actual "switch to next API key" behavior).
                    if (AiAutoModelRouter.isAuthOrKeyError(msg)) break
                }
            }
            Result.failure(lastErr)
        }
    }

    // Requirement #5: real web-search-backed current-year syllabus / marking scheme / paper
    // structure knowledge, cached per subject per academic year in SmartFocusMemory.
    private val syllabusFetchInFlight = HashSet<String>()
    var syllabusKnowledgeLoading by mutableStateOf(false)

    /** Learns (via web search + AI distillation) and stores the current-year syllabus, marking
     * scheme and paper structure for [subject] — a no-op once already fresh for this academic year. */
    private suspend fun ensureSyllabusKnowledge(subject: String) {
        val clean = subject.trim()
        if (clean.isBlank()) return
        // Test generation always learns the current-year syllabus/marking scheme/paper pattern via
        // web search, refreshed once per academic year — a manually uploaded syllabus document (if
        // any) is kept purely as separate, optional reference material and never overrides this.
        if (GuruSyllabusMemory.hasFreshKnowledge(appCtx, clean)) return
        if (clean in syllabusFetchInFlight) return
        syllabusFetchInFlight.add(clean)
        syllabusKnowledgeLoading = true
        try {
            val board = studentBoard()
            val classLevel = studentClassLevel()
            val year = GuruSyllabusMemory.currentAcademicYear()
            val tavilyKey = savedTavilyKey
            // Thorough, off-main-thread fetch: three complementary Tavily queries (official
            // syllabus, marking/pattern, and a chapter-wise topic breakdown) x6 results each,
            // with one full retry after a short backoff so a transient network/Tavily hiccup
            // can't silently skip the yearly syllabus learn (that was the "sometimes nothing
            // loads" path). The whole block stays on Dispatchers.IO.
            suspend fun fetchSyllabusBlob(): String = withContext(Dispatchers.IO) {
                val q1 = GuruSyllabusMemory.syllabusSearchQuery(board, classLevel, clean, year)
                val q2 = GuruSyllabusMemory.markingAndPatternSearchQuery(board, classLevel, clean, year)
                val q3 = GuruSyllabusMemory.topicWiseSearchQuery(board, classLevel, clean, year)
                val r1 = searchGuruWeb(apiKey = tavilyKey, query = q1, maxResults = 6, includeImages = false).getOrNull()
                val r2 = searchGuruWeb(apiKey = tavilyKey, query = q2, maxResults = 6, includeImages = false).getOrNull()
                val r3 = searchGuruWeb(apiKey = tavilyKey, query = q3, maxResults = 6, includeImages = false).getOrNull()
                buildString {
                    for (r in listOf(r1, r2, r3)) {
                        val text = r?.contextText
                        if (!text.isNullOrBlank()) {
                            if (isNotEmpty()) append("\n\n")
                            append(text.take(3000))
                        }
                    }
                }
            }
            var rawWebText = fetchSyllabusBlob()
            if (rawWebText.isBlank()) {
                delay(800)
                rawWebText = fetchSyllabusBlob()
            }
            if (rawWebText.isBlank()) return
            val distillPrompt = GuruSyllabusMemory.buildDistillPrompt(clean, board, classLevel, year, rawWebText.take(7000))
            val res = requestTestJson(distillPrompt, AiTaskKind.CHAT)
            val parsed = res.getOrNull()?.let { GuruSyllabusMemory.parseDistillResponse(it) }
            if (parsed != null) {
                val (syllabus, markingScheme, paperStructure) = parsed
                withContext(Dispatchers.IO) {
                    GuruSyllabusMemory.saveDistilled(appCtx, clean, syllabus, markingScheme, paperStructure)
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            // Never swallow cancellation — let the background coroutine stop cleanly.
            throw ce
        } catch (_: Exception) {
            // Best-effort background learn: a web-search/provider/parse failure here must never
            // crash the app — these launches (chat path + test-subject select) have no handler.
        } finally {
            // Mark this subject as "checked" for the academic year no matter what happened above —
            // including when the web search found nothing usable to save. Otherwise a subject with
            // a weak/empty search result would show the "learning syllabus" hint and re-fetch every
            // single time it gets reselected, instead of just once.
            withContext(Dispatchers.IO) { GuruSyllabusMemory.markAttempted(appCtx, clean) }
            syllabusFetchInFlight.remove(clean)
            syllabusKnowledgeLoading = false
        }
    }

    /** Fetches the current syllabus chapter list for the selected subject (AI-backed, falls back to manual entry). */
    fun selectTestSubjectAndLoadChapters(subject: String) {
        testSelectedSubject = subject
        testSelectedCategory = ""
        testChapterError = ""
        // Background, best-effort: learns this subject's real current-year syllabus/marking scheme/
        // paper structure via web search so later test generation & grading can use it — never
        // blocks the chapter list UI above.
        viewModelScope.launch { ensureSyllabusKnowledge(subject) }

        if (GuruTestCurriculum.isLanguageSubject(subject)) {
            // English/Hindi are split into Literature (prose/poetry chapters) and Grammar — ask
            // which section before loading either list.
            testStep = "category"
            return
        }
        testStep = "chapter"
        loadChaptersForCurrentSelection()
    }

    /** Picks Literature or Grammar for a language subject (English/Hindi), then loads that
     * section's own topic list — the two are never mixed together. */
    fun selectTestCategory(category: String) {
        testSelectedCategory = category
        testStep = "chapter"
        loadChaptersForCurrentSelection()
    }

    /** Case/whitespace-insensitive key used only to decide whether two chapter names from
     * different AI attempts refer to the same chapter, so the merge step below never shows the
     * same chapter twice just because one attempt phrased/punctuated it slightly differently. */
    private fun chapterDedupeKey(name: String): String =
        name.trim().lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun loadChaptersForCurrentSelection() {
        val subject = testSelectedSubject
        val category = testSelectedCategory
        testChapterError = ""

        val cacheKey = chapterCacheKey(subject, category)
        val sessionCached = chapterCache[cacheKey]
        if (sessionCached != null) {
            // Already fetched this subject/section's list earlier this session — open instantly,
            // no re-fetch, no loading spinner flash.
            testChapterOptions = sessionCached
            testChapterLoading = false
            return
        }
        val diskCached = GuruChapterListMemory.cached(appCtx, cacheKey)
        if (diskCached != null) {
            // A COMPLETE list was already learned and saved on a previous visit (any earlier app
            // session) for this exact board/class/subject/section this academic year — reuse it
            // forever instead of ever re-asking the AI and risking a partial re-fetch.
            chapterCache[cacheKey] = diskCached
            testChapterOptions = diskCached
            testChapterLoading = false
            return
        }

        testChapterOptions = emptyList()
        testChapterLoading = true
        viewModelScope.launch {
            val isGrammar = category == "grammar"
            val knownSyllabus = GuruSyllabusMemory.storedSyllabus(appCtx, subject)

            // A single AI call recalling a full 8-20 chapter textbook table of contents is
            // genuinely non-deterministic — one attempt might fully remember it, the next might
            // only surface 50-80% of it. Instead of trusting any ONE attempt, fetch up to 3 times
            // and keep the UNION of every chapter name any attempt recalled (de-duplicated), only
            // stopping early once an attempt adds nothing new — i.e. the list has converged and is
            // very likely complete. This is the actual fix for "sometimes 50%/75%/80%, never
            // consistently complete on one attempt".
            var lastResult: Result<String>? = null
            var anySuccess = false
            val merged = LinkedHashMap<String, String>() // dedupe key -> original display text
            // Grammar topic lists get the same multi-attempt union treatment as chapter lists:
            // a single AI call is non-deterministic and routinely returned only a handful of
            // topics (the "only a few grammar topics load" bug). Retrying and unioning until
            // an attempt adds nothing new converges on the full set.
            val maxAttempts = 3
            for (attempt in 0 until maxAttempts) {
                // Keep the web-search excerpt only on the very first attempt — later attempts go
                // in "pure knowledge" mode so a short/partial excerpt can't anchor every retry to
                // the same incomplete subset.
                val prompt = if (isGrammar) {
                    GuruTestPrompts.buildGrammarTopicListPrompt(subject, studentBoard(), studentClassLevel())
                } else {
                    val excerpt = if (attempt == 0) knownSyllabus else ""
                    GuruTestPrompts.buildChapterListPrompt(subject, studentBoard(), studentClassLevel(), excerpt)
                }
                val result = requestTestJson(prompt, AiTaskKind.CHAT)
                lastResult = result
                val attemptChapters = if (result.isSuccess) GuruTestJsonParser.parseStringArray(result.getOrDefault("")) else null
                if (attemptChapters.isNullOrEmpty()) {
                    if (anySuccess) break // a later failed/empty call shouldn't discard earlier progress
                    continue
                }
                anySuccess = true
                var newCount = 0
                for (name in attemptChapters) {
                    val key = chapterDedupeKey(name)
                    if (key.isNotEmpty() && merged.putIfAbsent(key, name) == null) newCount++
                }
                // Converged: this attempt confirmed the list but found nothing new — further
                // attempts are very unlikely to help, so stop spending extra AI calls.
                if (newCount == 0 && merged.isNotEmpty()) break
            }
            val chapters = merged.values.toList().ifEmpty { null }

            testChapterLoading = false
            if (chapters != null) {
                testChapterOptions = chapters
                chapterCache[cacheKey] = chapters
                // Save as this subject/section's trusted complete list for the rest of the
                // academic year — "make AI learn and save these chapters when all chapters load".
                // Grammar lists persist too (they used to refetch every visit, which felt slow),
                // but only once the converged union is plausibly complete so a rare bad partial
                // can never be frozen onto disk for the whole year.
                if (!isGrammar || chapters.size >= 8) {
                    withContext(Dispatchers.IO) { GuruChapterListMemory.save(appCtx, cacheKey, chapters) }
                }
            } else if (lastResult?.isSuccess == true) {
                testChapterError = "Couldn't read the list — type the chapter/topic name below instead."
            } else {
                testChapterError = lastResult?.exceptionOrNull()?.message
                    ?: "Couldn't load the list — type the chapter/topic name below instead."
            }
        }
    }

    private fun chapterCacheKey(subject: String, category: String): String =
        "${studentBoard()}|${studentClassLevel()}|${subject.trim().lowercase(java.util.Locale.ROOT)}|$category"

    fun selectTestChapter(chapter: String) {
        if (chapter.isBlank()) return
        testSelectedChapter = chapter.trim()
        testStep = "type"
    }

    internal fun selectTestType(type: GuruTestType) {
        testSelectedType = type
        testStep = if (testFlowMode == "test") "count" else "outcome"
        if (testFlowMode == "result") loadResultOutcome()
    }

    fun selectTestCount(count: Int) {
        testSelectedCount = count
        generateTestPaper()
    }

    /** Generates a brand-new paper; by default avoids literally repeating this chapter's past questions. */
    private fun generateTestPaper() {
        val subject = testSelectedSubject
        val chapter = testSelectedChapter
        val type = testSelectedType ?: return
        val targetCount = testSelectedCount
        testGenerating = true
        testGenerationError = ""
        testGenerationDone = 0
        testGenerationTarget = targetCount
        testStep = "taking"
        viewModelScope.launch {
            // Bug fix: wrap the whole chunked-generation flow so an unexpected exception (disk
            // I/O, a parser edge case) can't crash the app and leave testGenerating stuck true
            // forever with the student staring at an endless "Generating…" spinner.
            try {
            // Make sure the real current-year syllabus/marking scheme/paper structure is known
            // before generating — guarantees exam-accurate questions even on a student's very
            // first test for this subject (later tests reuse the cached memory instantly).
            ensureSyllabusKnowledge(subject)
            val alreadyAsked = withContext(Dispatchers.IO) {
                GuruTestStorage.questionTextsFor(appCtx, subject, chapter, type.id)
            }.toMutableList()
            val board = studentBoard()
            val classLevel = studentClassLevel()
            val medium = studentMedium()
            val syllabusContext = GuruSyllabusMemory.storedSyllabus(appCtx, subject)
            val paperStructureContext = GuruSyllabusMemory.storedPaperStructure(appCtx, subject)

            // Large papers are generated in small chunks instead of one giant request — if the
            // active API key hits its rate limit/quota partway through a 50-100 question paper,
            // requestTestJson already falls through to the next connected provider for THIS chunk,
            // and every question already generated in earlier chunks is kept exactly as is: the
            // run continues from however many questions exist so far, it never restarts from zero.
            val collected = mutableListOf<GuruTestQuestion>()
            val chunkSize = 12
            var consecutiveEmptyChunks = 0
            while (collected.size < targetCount && consecutiveEmptyChunks < 3) {
                val remaining = targetCount - collected.size
                val thisChunk = remaining.coerceAtMost(chunkSize)
                val prompt = GuruTestPrompts.buildGenerationPrompt(
                    subject = subject,
                    chapter = chapter,
                    type = type,
                    count = thisChunk,
                    board = board,
                    classLevel = classLevel,
                    medium = medium,
                    avoidRepeatingQuestions = (alreadyAsked + collected.map { it.text }).takeLast(120),
                    syllabusContext = syllabusContext,
                    paperStructureContext = paperStructureContext
                )
                val result = requestTestJson(prompt, AiTaskKind.DEEP_REASONING)
                val chunkQuestions = result.getOrNull()?.let { GuruTestJsonParser.parseGeneratedQuestions(it, type) }
                if (chunkQuestions.isNullOrEmpty()) {
                    consecutiveEmptyChunks++
                    // Surface the real failure reason only if we have made no progress at all yet —
                    // otherwise keep trying for the remaining questions instead of throwing away a
                    // paper that is already partly built.
                    if (collected.isEmpty()) {
                        testGenerationError = result.exceptionOrNull()?.message
                            ?: "Could not generate valid questions. Try again."
                    }
                } else {
                    consecutiveEmptyChunks = 0
                    collected.addAll(chunkQuestions)
                    testGenerationDone = collected.size
                }
            }

            testGenerating = false
            if (collected.isEmpty()) {
                testGenerationError = testGenerationError.ifBlank { "Could not generate the test. Try again." }
                testStep = "count"
                return@launch
            }
            // A paper with at least some questions is still a usable test even if a few chunks
            // never came through — better than discarding everything already generated.
            val questions = collected.take(targetCount)
            testGenerationError = ""
            val paper = GuruTestPaper(
                id = UUID.randomUUID().toString(),
                subject = subject,
                chapter = chapter,
                typeId = type.id,
                board = board,
                classLevel = classLevel,
                questions = questions
            )
            currentTestPaper = paper
            withContext(Dispatchers.IO) { GuruTestStorage.savePaper(appCtx, paper) }
            } catch (e: Exception) {
                testGenerating = false
                testGenerationError = redactForDisplay(e.message ?: "Could not generate the test. Try again.")
                if (currentTestPaper == null) testStep = "count"
            }
        }
    }

    fun setTestAnswer(questionId: String, answer: String) {
        testUserAnswers[questionId] = answer
    }

    /** Grades the attempt: MCQs are graded instantly & locally; Q&A/Numerical go through one AI grading pass. */
    fun submitTest() {
        val paper = currentTestPaper ?: return
        val type = GuruTestType.fromId(paper.typeId)
        testGrading = true
        testGradingError = ""
        viewModelScope.launch {
            // Bug fix: grading/saving used to run with no top-level error handling, so any
            // unexpected exception (e.g. a disk I/O failure while saving the attempt) crashed the
            // whole app with the student's answers unsaved and the "Grading…" button stuck forever
            // on screen for anyone who didn't crash. Now any failure here degrades gracefully: the
            // student sees an error banner and can retry Submit instead of losing their session.
            try {
            val results = if (type == GuruTestType.MCQ) {
                paper.questions.map { q ->
                    val chosenRaw = testUserAnswers[q.id]
                    val chosen = chosenRaw?.toIntOrNull()
                    val status = when {
                        chosen == null -> "unattempted"
                        chosen == q.correctOptionIndex -> "correct"
                        else -> "wrong"
                    }
                    val marksAwarded = if (status == "correct") q.marks else 0
                    GuruTestQuestionResult(
                        questionId = q.id,
                        questionText = q.text,
                        options = q.options,
                        correctAnswerDisplay = q.options.getOrElse(q.correctOptionIndex) { "" },
                        userAnswer = chosen?.let { q.options.getOrNull(it) }.orEmpty(),
                        marksAwarded = marksAwarded,
                        marksTotal = q.marks,
                        status = status
                    )
                }
            } else {
                val attempted = paper.questions.filter { !testUserAnswers[it.id].isNullOrBlank() }
                val unattempted = paper.questions.filterNot { !testUserAnswers[it.id].isNullOrBlank() }
                val gradedAttempted: List<GuruTestQuestionResult> = if (attempted.isNotEmpty()) {
                    val pairs = attempted.map { it to testUserAnswers[it.id].orEmpty() }
                    val prompt = GuruTestPrompts.buildGradingPrompt(
                        pairs,
                        studentBoard(),
                        studentClassLevel(),
                        markingSchemeContext = GuruSyllabusMemory.storedMarkingScheme(appCtx, paper.subject)
                    )
                    val res = requestTestJson(prompt, AiTaskKind.CHAT)
                    val parsed = res.getOrNull()?.let { GuruTestJsonParser.parseGradingResponse(it, pairs) }
                    parsed ?: pairs.map { (q, ans) ->
                        // AI grading unavailable — fail safe to ungraded/zero rather than block submission.
                        GuruTestQuestionResult(
                            questionId = q.id,
                            questionText = q.text,
                            options = emptyList(),
                            correctAnswerDisplay = q.referenceAnswer,
                            userAnswer = ans,
                            marksAwarded = 0,
                            marksTotal = q.marks,
                            status = "wrong",
                            remark = "Could not auto-grade this answer."
                        )
                    }
                } else emptyList()
                val ungraded = unattempted.map { q ->
                    GuruTestQuestionResult(
                        questionId = q.id,
                        questionText = q.text,
                        options = emptyList(),
                        correctAnswerDisplay = q.referenceAnswer,
                        userAnswer = "",
                        marksAwarded = 0,
                        marksTotal = q.marks,
                        status = "unattempted"
                    )
                }
                // Preserve original paper order in the final result list.
                val byId = (gradedAttempted + ungraded).associateBy { it.questionId }
                paper.questions.mapNotNull { byId[it.id] }
            }

            val attempt = GuruTestAttempt(
                id = UUID.randomUUID().toString(),
                subject = paper.subject,
                chapter = paper.chapter,
                typeId = paper.typeId,
                board = paper.board,
                classLevel = paper.classLevel,
                takenAt = System.currentTimeMillis(),
                totalMarks = results.sumOf { it.marksTotal },
                obtainedMarks = results.sumOf { it.marksAwarded },
                questionResults = results
            )
            withContext(Dispatchers.IO) { GuruTestStorage.saveAttempt(appCtx, attempt) }
            currentTestAttempt = attempt
            testGrading = false
            testStep = "outcome"
            } catch (e: Exception) {
                testGrading = false
                testGradingError = redactForDisplay(e.message ?: "Could not grade this test.")
                setErrorNotice("Couldn't submit your test: $testGradingError. Please try Submit again.")
            }
        }
    }

    /** Result dashboard: jumps straight to the most recent recorded attempt for this Subject/Chapter/Type — never starts a new test. */
    private fun loadResultOutcome() {
        val subject = testSelectedSubject
        val chapter = testSelectedChapter
        val type = testSelectedType ?: return
        resultLookedUp = false
        viewModelScope.launch {
            val attempts = withContext(Dispatchers.IO) {
                GuruTestStorage.attemptsFor(appCtx, subject, chapter, type.id)
            }
            resultViewAttempt = attempts.maxByOrNull { it.takenAt }
            resultLookedUp = true
        }
    }

    fun retakeCurrentTest() {
        testUserAnswers.clear()
        currentTestAttempt = null
        testStep = "count"
    }

    /** Sends a Result-screen question into a fresh AI chat and jumps there, so long/descriptive
     * answers are read in chat instead of cluttering the Result list. */
    fun askTestQuestionInChat(questionText: String) {
        val q = questionText.trim()
        if (q.isBlank() || loading || readingDocument || processingImage) return
        createNewChat(initialInput = q)
        sendMessage()
    }

    /** Permanently deletes a Test and, since a Test and its Result are the exact same stored
     * attempt, its Result disappears automatically at the same time. */
    internal fun deleteTestAttempt(attempt: GuruTestAttempt) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                GuruTestStorage.deleteAttempt(appCtx, attempt.id)
                GuruTestStorage.deletePapersFor(appCtx, attempt.subject, attempt.chapter, attempt.typeId)
            }
            if (currentTestAttempt?.id == attempt.id) currentTestAttempt = null
            if (resultViewAttempt?.id == attempt.id) {
                resultViewAttempt = null
                resultLookedUp = true
            }
            screen = "dashboard"
        }
    }
}

