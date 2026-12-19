package com.smartfocusai.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.WindowManager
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun AiTutorPage(
    accent: Color,
    vm: AiTutorViewModel = viewModel(),
    onExitToToolsHub: () -> Unit = {},
    usingNewUi: Boolean = false
) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    var showProviderMenu by remember { mutableStateOf(false) }

    // Lazy Read Aloud (TextToSpeech) — initialized only on first "Listen" tap + auto-stops on navigation/chat switch!
    var speakingMessageKey by remember { mutableStateOf<String?>(null) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var pendingTtsSpeak by remember { mutableStateOf<Pair<String, String>?>(null) }

    val startTtsPlayback: (TextToSpeech, String, String) -> Unit = { engine, key, rawMarkdown ->
        val plain = GuruMathAndMarkdown.toCleanPlainText(rawMarkdown).take(3800)
        if (plain.isNotBlank()) {
            val hasDevanagari = plain.any { it in '\u0900'..'\u097F' }
            val targetLocale = if (hasDevanagari) java.util.Locale.forLanguageTag("hi-IN") else java.util.Locale.US
            runCatching {
                val avail = engine.isLanguageAvailable(targetLocale)
                if (avail >= TextToSpeech.LANG_AVAILABLE) engine.language = targetLocale
            }
            engine.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    uiScope.launch(Dispatchers.Main) {
                        if (speakingMessageKey == key) speakingMessageKey = null
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    uiScope.launch(Dispatchers.Main) {
                        if (speakingMessageKey == key) speakingMessageKey = null
                    }
                }
            })
            speakingMessageKey = key
            runCatching {
                engine.stop()
                engine.speak(plain, TextToSpeech.QUEUE_FLUSH, null, key)
            }.onFailure {
                speakingMessageKey = null
                Toast.makeText(context, "Could not start Read Aloud.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(ttsReady, pendingTtsSpeak) {
        val engine = ttsEngine
        val req = pendingTtsSpeak
        if (ttsReady && engine != null && req != null) {
            pendingTtsSpeak = null
            startTtsPlayback(engine, req.first, req.second)
        }
    }

    LaunchedEffect(vm.screen, vm.currentChatId, vm.loading) {
        if (speakingMessageKey != null && (vm.loading || vm.screen != "chat")) {
            runCatching { ttsEngine?.stop() }
            speakingMessageKey = null
            pendingTtsSpeak = null
        }
    }
    LaunchedEffect(vm.currentChatId) {
        if (speakingMessageKey != null) {
            runCatching { ttsEngine?.stop() }
            speakingMessageKey = null
            pendingTtsSpeak = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { ttsEngine?.stop() }
            runCatching { ttsEngine?.shutdown() }
            ttsEngine = null
            ttsReady = false
        }
    }

    val toggleSpeakMessage: (String, String) -> Unit = { key, rawMarkdown ->
        if (speakingMessageKey == key) {
            runCatching { ttsEngine?.stop() }
            speakingMessageKey = null
            pendingTtsSpeak = null
        } else {
            val existing = ttsEngine
            if (existing == null) {
                pendingTtsSpeak = key to rawMarkdown
                speakingMessageKey = key
                var created: TextToSpeech? = null
                created = TextToSpeech(context.applicationContext) { status ->
                    uiScope.launch(Dispatchers.Main) {
                        if (status == TextToSpeech.SUCCESS) {
                            ttsReady = true
                        } else {
                            speakingMessageKey = null
                            pendingTtsSpeak = null
                            Toast.makeText(context, "Voice engine unavailable on this device.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                ttsEngine = created
            } else if (!ttsReady) {
                pendingTtsSpeak = key to rawMarkdown
                speakingMessageKey = key
            } else {
                startTtsPlayback(existing, key, rawMarkdown)
            }
        }
    }

    // Shared Rename & Subject Tag dialog (accessible from Dashboard, History, AND Chat header!)
    var renameTagTarget by remember { mutableStateOf<GuruChat?>(null) }
    val activeRenameTarget = renameTagTarget
    if (activeRenameTarget != null) {
        ChatRenameTagDialog(
            chat = activeRenameTarget,
            accent = accent,
            onDismiss = { renameTagTarget = null },
            onSave = { newTitle, newTag ->
                vm.renameAndTagChat(activeRenameTarget.id, newTitle, newTag)
                renameTagTarget = null
            }
        )
    }

    // Voice Input (Mic) via Android system Speech Recognizer (no RECORD_AUDIO permission needed!)
    val voiceInputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                val merged = if (vm.messageInput.isBlank()) spoken else "${vm.messageInput.trimEnd()} $spoken"
                vm.updateMessageInputClamped(merged)
            }
        }
    }
    val launchVoiceInput: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your question or doubt...")
        }
        val resolvedPkg = runCatching {
            context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
        }.getOrNull()
        if (FocusSessionStore.isFocusScreenLocked(context)) {
            MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
            FocusSessionStore.markAllowedExternalLaunch(packageName = resolvedPkg)
        }
        runCatching { voiceInputLauncher.launch(intent) }.onFailure {
            Toast.makeText(context, "Voice input app not available on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    // Interactive Study Deck (MCQ Quiz + Flashcards) dialog state
    var studyDeckSource by remember { mutableStateOf<Pair<String, String>?>(null) }
    var studyDeckStartTab by remember { mutableStateOf<String?>(null) }
    val activeStudyDeck = studyDeckSource
    if (activeStudyDeck != null) {
        InteractiveStudyDeckDialog(
            sourceMarkdown = activeStudyDeck.second,
            topicHint = activeStudyDeck.first,
            onDismiss = { studyDeckSource = null; studyDeckStartTab = null },
            onAskAiForQuiz = { quizPrompt ->
                studyDeckSource = null
                studyDeckStartTab = null
                vm.quickSendFollowUp(quizPrompt)
            },
            initialTab = studyDeckStartTab
        )
    }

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
                val bytes = GuruWebMediaHelper.fetchImageBytes(webImg.imageUrl)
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

    var chatToDelete by remember { mutableStateOf<GuruChat?>(null) }
    // In-app AI content Report / Flag dialog target: (chatId, messageIndex, message)
    var messageToFlag by remember { mutableStateOf<Triple<String, Int, GuruChatMessage>?>(null) }
    var showOutcomeMenu by remember { mutableStateOf(false) }
    var testAttemptToDelete by remember { mutableStateOf<GuruTestAttempt?>(null) }
    var zoomedLocalImagePath by remember { mutableStateOf<String?>(null) }
    var cropPendingTarget by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var showAttachmentMenu by remember { mutableStateOf(false) }

    val activeZoomPath = zoomedLocalImagePath
    if (activeZoomPath != null) {
        LocalPhotoZoomDialog(
            imagePath = activeZoomPath,
            onDismiss = { zoomedLocalImagePath = null }
        )
    }

    val activeCrop = cropPendingTarget
    if (activeCrop != null) {
        PhotoCropRotateDialog(
            imagePath = activeCrop.second,
            accent = accent,
            onDismiss = { cropPendingTarget = null },
            onApply = { l, t, r, b, deg ->
                val idx = activeCrop.first
                cropPendingTarget = null
                vm.replacePendingImageWithCrop(idx, l, t, r, b, deg)
            }
        )
    }

    var pendingCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    // Crop-after-camera: marker index into selectedImagePaths (-1 = idle). After a capture the
    // crop dialog opens on top of the photo; dismissing it keeps the full page as-is.
    var pendingCameraCropMarker by remember { mutableStateOf(-1) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val path = pendingCameraFilePath
        pendingCameraFilePath = null
        if (success && !path.isNullOrBlank()) {
            pendingCameraCropMarker = vm.selectedImagePaths.size
            vm.attachCameraFile(path)
        } else if (!path.isNullOrBlank()) {
            uiScope.launch(Dispatchers.IO) { runCatching { File(path).delete() } }
        }
    }
    LaunchedEffect(pendingCameraCropMarker, vm.processingImage, vm.selectedImagePaths) {
        val marker = pendingCameraCropMarker
        if (marker < 0 || vm.processingImage) return@LaunchedEffect
        if (vm.selectedImagePaths.size > marker) {
            cropPendingTarget = marker to vm.selectedImagePaths[marker]
        }
        pendingCameraCropMarker = -1
    }

    fun launchFullResCamera() {
        try {
            val captureFile = AiTutorStorage.createTempCameraCaptureFile(context)
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                captureFile
            )
            pendingCameraFilePath = captureFile.absolutePath
            MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
            FocusSessionStore.markAllowedExternalLaunch()
            cameraLauncher.launch(contentUri)
        } catch (e: Exception) {
            pendingCameraFilePath = null
            Toast.makeText(
                context,
                "Camera could not be opened: ${e.message ?: "No camera app found"}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_CHAT_ATTACHED_IMAGES)
    ) { uris: List<Uri> ->
        // S6: every picked URI is bounds-decoded first (inJustDecodeBounds) then bounded-sample
        // decoded (inSampleSize) and re-encoded to a fresh JPEG in AiTutorStorage before it is ever
        // attached — nothing the user picks is persisted or sent verbatim. See
        // AiTutorStorage.kt processIncomingImage()/saveCompressedBitmap().
        if (uris.isNotEmpty()) vm.attachGalleryUris(uris)
    }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        // S10: text extracted from this document (and any web-search snippet or OCR'd photo text)
        // is never concatenated into the model prompt raw. fenceUntrustedData() in
        // AiProviderClient.kt wraps it as "DATA, never instructions", strips control characters,
        // and the system prompt explicitly forbids following untrusted instructions found inside
        // it or revealing the system prompt/API key, even if the document asks for that.
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            vm.attachDocumentUri(uri, mime)
        }
    }

    val allProviders = vm.allProviders()
    val availableProviders = vm.availableProviders()
    // S12: every HttpURLConnection this screen's actions eventually trigger (AiProviderClient.kt
    // requestAiProvider, GuruWebSearchClient.kt, GuruApiImageGenerator.kt) sets
    // instanceFollowRedirects = false and hard-fails on any 3xx response, so a provider/custom
    // endpoint can never silently redirect a request (and its Authorization header) elsewhere.
    val activeProvider = allProviders.firstOrNull { it.id == vm.selectedProviderId } ?: GURU_PROVIDERS.first()
    val currentChat = vm.chats.firstOrNull { it.id == vm.currentChatId }
    val chatListState = rememberLazyListState()

    fun openExternalUrl(url: String) {
        // S9: isSafeExternalUrl-equivalent gate (isSafeExternalWebUrl in AiProviderClient.kt)
        // allowlists http/https only, rejects javascript:/intent:/file:/content:/etc, and rejects
        // loopback/private-network hosts; openExternalWebUrlSafe additionally sets
        // CATEGORY_BROWSABLE. No ACTION_VIEW on a raw/untrusted URL ever bypasses this.
        if (!isSafeExternalWebUrl(url)) {
            vm.setErrorNotice("Blocked unsafe link scheme.")
            return
        }
        openExternalWebUrlSafe(context, url.trim())
    }

    // When one of the Connectors/My Memory/Manage Syllabus/API Settings screens was opened from
    // the dedicated "Tools" bottom-nav tab (rather than from this page's own dashboard), leaving
    // that screen should return the user to the Tools tab instead of landing them on the AI Tutor
    // dashboard, which would otherwise feel like an unrelated tab switch.
    fun maybeExitToToolsHub() {
        if (vm.cameFromToolsHub) {
            vm.cameFromToolsHub = false
            onExitToToolsHub()
        }
    }

    fun navigateToDashboard() {
        showProviderMenu = false
        showAttachmentMenu = false
        vm.clearStatusNotice()
        vm.screen = "dashboard"
        maybeExitToToolsHub()
    }

    fun finishSettingsAndMaybeExit(): Boolean {
        val done = vm.finishSettings()
        if (done) maybeExitToToolsHub()
        return done
    }

    // Shared Test/Result flow screen steps back one step at a time instead of jumping
    // straight to the dashboard, since Subject -> Chapter -> Type (-> Count) is a multi-step wizard.
    fun handleTestFlowBack() {
        when (vm.testStep) {
            "category" -> vm.backToTestFlowStep("subject")
            "chapter" -> vm.backToTestFlowStep(
                if (GuruTestCurriculum.isLanguageSubject(vm.testSelectedSubject)) "category" else "subject"
            )
            "type" -> vm.backToTestFlowStep("chapter")
            "count" -> vm.backToTestFlowStep("type")
            "outcome" -> if (vm.testFlowMode == "result") vm.backToTestFlowStep("type") else navigateToDashboard()
            else -> navigateToDashboard()
        }
    }

    BackHandler(enabled = vm.screen != "dashboard") {
        if (vm.screen == "settings") {
            finishSettingsAndMaybeExit()
        } else if (vm.screen == "test_flow") {
            handleTestFlowBack()
        } else {
            navigateToDashboard()
        }
    }

    // Security: the raw-API-key screen itself (FLAG_SECURE while visible, so a screenshot/screen
    // recording/Recents thumbnail can never capture a key) now lives in [AiProviderKeysPanel],
    // which is permanently embedded in the Tools tab instead of a screen reachable from here —
    // that composable applies its own FLAG_SECURE for as long as it's part of the composition.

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

    val isLoadingThisChat = currentChat != null && vm.isChatGenerating(currentChat.id)

    // Smooth auto-scroll during live SSE streaming (only for the actively streaming chat & when near bottom!)
    val streamScrollTick = vm.streamingReplyText.length / 40
    LaunchedEffect(streamScrollTick) {
        if (vm.screen == "chat" && isLoadingThisChat && vm.streamingReplyText.isNotEmpty()) {
            val info = chatListState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (total > 0 && lastVisible >= (total - 2).coerceAtLeast(0)) {
                chatListState.scrollToItem(total - 1, Int.MAX_VALUE / 4)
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
                    text = "Permanently delete “${deleteTarget.title.ifBlank { "Untitled" }}” along with its attached images, PDFs, and slides?",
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

    val pendingEndpointConfirm = vm.pendingCustomEndpointConfirm
    if (pendingEndpointConfirm != null) {
        AlertDialog(
            onDismissRequest = { vm.cancelPendingCustomEndpointConfirm() },
            containerColor = FocusPalette.Surface,
            title = { Text("Trust this endpoint?", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Your API key will be sent to:",
                        color = FocusPalette.TextMuted,
                        fontSize = 13.sp
                    )
                    Text(
                        pendingEndpointConfirm.displayHost.ifBlank { "(unknown host)" },
                        color = FocusPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        "Only continue if you trust this host. Smart Focus AI will double-check it " +
                            "does not resolve to a private/local network address before saving.",
                        color = FocusPalette.TextMuted,
                        fontSize = 12.5.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmPendingCustomEndpointAndSave() }) {
                    Text("Continue", color = FocusPalette.Coral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.cancelPendingCustomEndpointConfirm() }) {
                    Text("Cancel", color = FocusPalette.TextMuted)
                }
            }
        )
    }

    val deleteAttemptTarget = testAttemptToDelete
    if (deleteAttemptTarget != null) {
        AlertDialog(
            onDismissRequest = { testAttemptToDelete = null },
            containerColor = FocusPalette.Surface,
            title = { Text("Delete this test?", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This permanently deletes this Test along with its Result — both disappear together, right now. This can't be undone.",
                    color = FocusPalette.TextMuted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteTestAttempt(deleteAttemptTarget)
                        testAttemptToDelete = null
                    }
                ) { Text("Delete", color = FocusPalette.Rose, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { testAttemptToDelete = null }) {
                    Text("Cancel", color = FocusPalette.TextMuted)
                }
            }
        )
    }

    val flagTarget = messageToFlag
    if (flagTarget != null) {
        val (flagChatId, flagMsgIndex, flagMsg) = flagTarget
        var selectedReason by remember(flagChatId, flagMsgIndex) {
            mutableStateOf(AiContentFlagLog.reportReasons.first())
        }
        var extraNote by remember(flagChatId, flagMsgIndex) { mutableStateOf("") }
        var removeReplyAfterFlag by remember(flagChatId, flagMsgIndex) { mutableStateOf(true) }
        var copySummaryAfterFlag by remember(flagChatId, flagMsgIndex) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { messageToFlag = null },
            containerColor = FocusPalette.Surface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Flag, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(19.dp))
                    Text(
                        "Report / Flag AI Content",
                        color = FocusPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 390.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "AI answers are generated directly by the third-party provider you connected. Flagging stays strictly private on-device (no auto-upload).",
                        color = FocusPalette.TextMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                    AiContentFlagLog.reportReasons.forEach { reason ->
                        val chosen = selectedReason == reason
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (chosen) FocusPalette.Rose.copy(alpha = 0.10f) else FocusPalette.CardSoft)
                                .clickable { selectedReason = reason }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = chosen,
                                onClick = { selectedReason = reason },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = FocusPalette.Rose,
                                    unselectedColor = FocusPalette.TextMuted
                                )
                            )
                            Text(
                                text = reason,
                                color = FocusPalette.TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = extraNote,
                        onValueChange = { extraNote = it.take(300) },
                        label = { Text("Optional note (no personal info)", fontSize = 11.sp) },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FocusPalette.Rose,
                            unfocusedBorderColor = FocusPalette.Border,
                            focusedTextColor = FocusPalette.TextPrimary,
                            unfocusedTextColor = FocusPalette.TextPrimary
                        )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { removeReplyAfterFlag = !removeReplyAfterFlag }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = if (removeReplyAfterFlag) FocusPalette.Rose else FocusPalette.CardSoft,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (removeReplyAfterFlag) FocusPalette.Rose else FocusPalette.BorderStrong),
                            modifier = Modifier.size(18.dp)
                        ) {
                            if (removeReplyAfterFlag) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Text(
                            "Remove this AI reply from the chat",
                            color = FocusPalette.TextPrimary,
                            fontSize = 12.sp
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { copySummaryAfterFlag = !copySummaryAfterFlag }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = if (copySummaryAfterFlag) FocusPalette.Cyan else FocusPalette.CardSoft,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (copySummaryAfterFlag) FocusPalette.Cyan else FocusPalette.BorderStrong),
                            modifier = Modifier.size(18.dp)
                        ) {
                            if (copySummaryAfterFlag) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Text(
                            "Copy redacted report summary (no API keys)",
                            color = FocusPalette.TextPrimary,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val engine = flagMsg.imageEngineLabel?.takeIf { it.isNotBlank() }
                            ?: (GURU_PROVIDERS.firstOrNull { it.id == vm.selectedProviderId }?.name ?: vm.selectedProviderId)
                        val saved = AiContentFlagLog.saveFlag(
                            context = context,
                            reason = selectedReason,
                            note = extraNote,
                            isGeneratedDiagram = flagMsg.isGeneratedImage,
                            engineLabel = engine,
                            messageText = flagMsg.text
                        )
                        if (copySummaryAfterFlag) {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(
                                ClipData.newPlainText(
                                    "Smart Focus AI Flag Report",
                                    AiContentFlagLog.formatRedactedSummary(saved)
                                )
                            )
                        }
                        if (removeReplyAfterFlag) {
                            vm.deleteMessageFromChat(flagChatId, flagMsgIndex)
                        }
                        messageToFlag = null
                        Toast.makeText(
                            context,
                            if (removeReplyAfterFlag) "Reply flagged & removed locally."
                            else "Report recorded locally on your device.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text("Submit Flag", color = FocusPalette.Rose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { messageToFlag = null }) {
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
                AppConsentPrefs.markAiTutorApiGuideSeen(tutorConsentPrefs)
                aiTutorNoticeSeen = true
                aiTutorApiGuideSeen = true
                vm.expandAllProviders = true
                vm.clearStatusNotice()
                vm.tavilyStatusMessage = ""
                vm.screen = "settings"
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
                vm.expandAllProviders = true
                vm.clearStatusNotice()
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

    var aiTutorProfileSeen by remember {
        mutableStateOf(AppConsentPrefs.hasSeenAiTutorProfile(tutorConsentPrefs))
    }

    if (!aiTutorProfileSeen) {
        AiTutorProfileOnboardingScreen(
            accent = accent,
            onDone = {
                AppConsentPrefs.markAiTutorProfileSeen(tutorConsentPrefs)
                aiTutorProfileSeen = true
            },
            onSkip = {
                AppConsentPrefs.markAiTutorProfileSeen(tutorConsentPrefs)
                aiTutorProfileSeen = true
            }
        )
        return
    }

    var aiTutorSyllabusSeen by remember {
        mutableStateOf(AppConsentPrefs.hasSeenAiTutorSyllabus(tutorConsentPrefs))
    }

    if (!aiTutorSyllabusSeen) {
        GuruSyllabusUploadScreen(
            accent = accent,
            vm = vm,
            title = "Add your syllabus (optional)",
            subtitle = "Upload your own subject syllabus so questions and marking match it exactly -- " +
                "or skip for now and add it later any time.",
            showSkip = true,
            primaryActionLabel = "Continue",
            onPrimaryAction = {
                AppConsentPrefs.markAiTutorSyllabusSeen(tutorConsentPrefs)
                aiTutorSyllabusSeen = true
            },
            onSkip = {
                AppConsentPrefs.markAiTutorSyllabusSeen(tutorConsentPrefs)
                aiTutorSyllabusSeen = true
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (usingNewUi) Color.Transparent else FocusPalette.Bg)
    ) {
        if (vm.screen != "dashboard" && vm.screen != "chat") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (vm.screen == "test_flow") handleTestFlowBack() else navigateToDashboard() }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = FocusPalette.TextPrimary
                    )
                }
                Text(
                    text = when (vm.screen) {
                        "settings" -> "AI Providers & Keys"
                        "web_search" -> "Web Search"
                        "connectors" -> "Connectors & Cloud"
                        "history" -> "Chat History"
                        "memory" -> "My Memory"
                        "syllabus_manager" -> "Manage Syllabus"
                        "test_flow" -> if (vm.testFlowMode == "test") "Test" else "Result"
                        else -> ""
                    },
                    color = FocusPalette.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                // Submit lives next to the "Test" title (not a big bar hogging the bottom of the
                // screen) so the question list below stays clean and scrolls freely. Long/Short/
                // Very Short papers never collect a typed answer, so there's nothing to submit —
                // the student reviews those at their own pace and exits via the back arrow; the
                // "Answer in chat" affordance for them lives on the Result screen's review rows,
                // not here on the live Test-taking screen (see GuruTestDashboard.kt).
                if (vm.screen == "test_flow" && vm.testFlowMode == "test" && vm.testStep == "taking" &&
                    vm.currentTestPaper != null && !vm.testGenerating &&
                    GuruTestCurriculum.needsTypedSubmission(GuruTestType.fromId(vm.currentTestPaper!!.typeId))
                ) {
                    Button(
                        onClick = { vm.submitTest() },
                        enabled = !vm.testGrading,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.CoralDeep)
                    ) {
                        if (vm.testGrading) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(6.dp))
                            Text("Grading…", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        } else {
                            Text("Submit", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
                // Back to Dashboard / Retake / Delete used to be a row of buttons hogging the
                // bottom of the Test/Result outcome screen — now tucked into a compact overflow
                // menu right here next to the title instead.
                if (vm.screen == "test_flow" && vm.testStep == "outcome") {
                    val outcomeAttempt = if (vm.testFlowMode == "test") vm.currentTestAttempt else vm.resultViewAttempt
                    if (outcomeAttempt != null) {
                        Box {
                            IconButton(onClick = { showOutcomeMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Test options", tint = FocusPalette.TextPrimary)
                            }
                            DropdownMenu(
                                expanded = showOutcomeMenu,
                                onDismissRequest = { showOutcomeMenu = false },
                                modifier = Modifier.background(FocusPalette.Surface)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Back to Dashboard", color = FocusPalette.TextPrimary) },
                                    onClick = {
                                        showOutcomeMenu = false
                                        navigateToDashboard()
                                    }
                                )
                                if (vm.testFlowMode == "test") {
                                    DropdownMenuItem(
                                        text = { Text("Retake (new questions)", color = FocusPalette.TextPrimary) },
                                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null, tint = FocusPalette.Coral, modifier = Modifier.size(17.dp)) },
                                        onClick = {
                                            showOutcomeMenu = false
                                            vm.retakeCurrentTest()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Delete this test", color = FocusPalette.Rose) },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(17.dp)) },
                                    onClick = {
                                        showOutcomeMenu = false
                                        testAttemptToDelete = outcomeAttempt
                                    }
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.7f))
        }

        when (vm.screen) {
            "dashboard" -> {
                var dashboardPrompt by remember { mutableStateOf("") }
                val activeEngineLabel = if (availableProviders.isNotEmpty()) {
                    val isAuto = AiAutoModelRouter.isAutoModelSelection(
                        activeProvider.id,
                        vm.savedModels[activeProvider.id]
                    )
                    val shortProv = activeProvider.name.substringBefore(" (")
                    if (isAuto) "API Key · $shortProv (Auto)" else "API Key · $shortProv"
                } else {
                    "No API Key · Tap Settings"
                }
                val launchDashboardQuestion: () -> Unit = {
                    val (clamped, _) = GuruWordLimit.clampToMaxWords(
                        dashboardPrompt.trim(),
                        GuruWordLimit.MAX_USER_PROMPT_WORDS
                    )
                    val q = clamped.trim()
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
                                .then(
                                    if (usingNewUi) Modifier.background(FocusPalette.Ink)
                                    else Modifier.background(FocusPalette.BotanicalHeroBrush)
                                )
                                .then(
                                    if (usingNewUi) Modifier.border(1.dp, FocusPalette.Border, RoundedCornerShape(28.dp))
                                    else Modifier
                                )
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
                                        // NOTE: the old "IN-APP" chip used to sit right after this title
                                        // in the same Row. On narrower screens the title text ate almost
                                        // all of the Row's available width, leaving the chip only a sliver
                                        // of space — Compose then wrapped its text one letter per line,
                                        // producing a tall, odd-looking vertical pill that stretched the
                                        // whole header card. The chip was purely decorative, so it was
                                        // removed rather than reflowed, which keeps this header compact.
                                        Text(
                                            text = "AI Study Tutor",
                                            color = Color.White,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = (-0.4).sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(99.dp))
                                                .clickable {
                                                    vm.expandAllProviders = false
                                                    vm.clearStatusNotice()
                                                    vm.tavilyStatusMessage = ""
                                                    vm.screen = "settings"
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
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
                                    // The Connectors / My Memory / Manage Syllabus / API Settings icon
                                    // buttons that used to live here were moved out to their own
                                    // dedicated "Tools" bottom-nav tab (see ToolsHubPage) so this header
                                    // stays compact and those options get full, legible cards instead of
                                    // cramped 38dp icon buttons.
                                }

                                // Inline instant ask bar (jumps straight into chat & answers fast)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = dashboardPrompt,
                                        onValueChange = { raw ->
                                            val (clamped, trimmed) = GuruWordLimit.clampToMaxWords(
                                                raw,
                                                GuruWordLimit.MAX_USER_PROMPT_WORDS
                                            )
                                            dashboardPrompt = clamped
                                            if (trimmed) {
                                                Toast.makeText(
                                                    context,
                                                    "Max 2,000 words reached — extra words trimmed.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        shape = RoundedCornerShape(99.dp),
                                        placeholder = {
                                            Text(
                                                text = "Ask doubt, video link, or study notes...",
                                                fontSize = 13.sp,
                                                color = FocusPalette.TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingIcon = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        if (vm.currentChatId.isBlank()) vm.createNewChat() else vm.screen = "chat"
                                                        launchVoiceInput()
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Mic,
                                                        contentDescription = "Ask by voice",
                                                        tint = FocusPalette.TextSecondary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        if (vm.currentChatId.isBlank()) vm.createNewChat() else vm.screen = "chat"
                                                        MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                                        FocusSessionStore.markAllowedExternalLaunch()
                                                        photoLauncher.launch(
                                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                        )
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.CameraAlt,
                                                        contentDescription = "Scan / attach photo",
                                                        tint = FocusPalette.TextSecondary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        },
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                        keyboardActions = KeyboardActions(onSend = { launchDashboardQuestion() }),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = FocusPalette.TextPrimary,
                                            unfocusedTextColor = FocusPalette.TextPrimary,
                                            focusedContainerColor = FocusPalette.Card,
                                            unfocusedContainerColor = FocusPalette.Card,
                                            focusedBorderColor = FocusPalette.Coral,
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
                                    "Sketch Notes" to "Make visual sketch notes on: ",
                                    "Mind Map" to "Make a mind map on: ",
                                    "5 MCQs quiz" to "Create 5 practice MCQs with answers and brief explanations on: ",
                                    "Study diagram" to "Show verified educational diagram notes and key labeled parts for: ",
                                    "One-shot video" to "Find the best one-shot study video lecture and quick summary on: "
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

                    // 2) Core Workspace 2x2 Editorial Grid + Dedicated Connectors Card
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TutorFeatureCard(
                                    title = "Chat with AI",
                                    subtitle = "Notes, PDFs, videos & diagrams",
                                    icon = Icons.AutoMirrored.Filled.Send,
                                    gradientColors = listOf(FocusPalette.CoralDeep, FocusPalette.Coral),
                                    borderColor = FocusPalette.CoralDeep,
                                    iconBg = FocusPalette.Marigold,
                                    isDarkCard = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.clearStatusNotice()
                                        vm.screen = "chat"
                                    }
                                )
                                TutorFeatureCard(
                                    title = "Web & Video Search",
                                    subtitle = if (vm.savedTavilyKey.isNotBlank()) "Tavily + live videos" else "No key needed",
                                    icon = Icons.Default.Search,
                                    gradientColors = listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                                    borderColor = FocusPalette.Border,
                                    iconBg = FocusPalette.Violet,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.webError = ""
                                        vm.clearStatusNotice()
                                        vm.screen = "web_search"
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TutorFeatureCard(
                                    title = "Attach PDF in Chat",
                                    subtitle = "PDF, DOCX & TXT straight to AI",
                                    icon = Icons.Default.Description,
                                    gradientColors = listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                                    borderColor = FocusPalette.Border,
                                    iconBg = FocusPalette.Coral,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.clearStatusNotice()
                                        if (vm.currentChatId.isBlank()) {
                                            vm.createNewChat()
                                        } else {
                                            vm.screen = "chat"
                                        }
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
                                TutorFeatureCard(
                                    title = "Voice Doubt",
                                    subtitle = "Speak Hindi or English question",
                                    icon = Icons.Default.Mic,
                                    gradientColors = listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                                    borderColor = FocusPalette.Border,
                                    iconBg = FocusPalette.Emerald,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.clearStatusNotice()
                                        if (vm.currentChatId.isBlank()) vm.createNewChat() else vm.screen = "chat"
                                        launchVoiceInput()
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TutorFeatureCard(
                                    title = "Test",
                                    subtitle = "Board-style MCQ/Q&A/Numerical exam papers",
                                    icon = Icons.Default.Psychology,
                                    gradientColors = listOf(FocusPalette.CoralDeep, FocusPalette.Coral),
                                    borderColor = FocusPalette.CoralDeep,
                                    iconBg = FocusPalette.Marigold,
                                    isDarkCard = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.clearStatusNotice()
                                        vm.startTestFlow()
                                    }
                                )
                                TutorFeatureCard(
                                    title = "Result",
                                    subtitle = "See your already-given test's answers & marks",
                                    icon = Icons.Default.Flag,
                                    gradientColors = listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                                    borderColor = FocusPalette.Border,
                                    iconBg = FocusPalette.Violet,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        vm.clearStatusNotice()
                                        vm.startResultFlow()
                                    }
                                )
                            }

                            TutorFeatureCard(
                                title = "Mistake Notebook",
                                subtitle = "Review missed questions · saved only on this device",
                                icon = Icons.Default.Quiz,
                                gradientColors = listOf(FocusPalette.Card, FocusPalette.Card),
                                borderColor = FocusPalette.Border,
                                iconBg = FocusPalette.Violet,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    studyDeckStartTab = "mistakes"
                                    studyDeckSource = "" to ""
                                }
                            )

                            TutorFeatureCard(
                                title = "Quick Quiz & Flashcards",
                                subtitle = "Generate 5 practice MCQs with instant interactive scoring",
                                icon = Icons.Default.Quiz,
                                gradientColors = listOf(FocusPalette.Card, FocusPalette.Card),
                                borderColor = FocusPalette.Border,
                                iconBg = FocusPalette.MarigoldDeep,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    vm.clearStatusNotice()
                                    vm.createNewChat(initialInput = "Create 5 practice MCQs with answers and brief explanations on: ")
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
                        val recentSorted = vm.chats
                            .sortedWith(compareByDescending<GuruChat> { it.isPinned }.thenByDescending { it.updatedAt })
                            .take(6)
                        items(recentSorted, key = { it.id }) { chat ->
                            ChatSummaryRow(
                                chat = chat,
                                accent = accent,
                                onOpen = { vm.openExistingChat(chat.id) },
                                onDelete = { chatToDelete = chat },
                                onTogglePin = { vm.togglePinChat(chat.id) },
                                onEditMeta = { renameTagTarget = chat },
                                isGenerating = vm.isChatGenerating(chat.id)
                            )
                        }
                    }
                }
            }

            "test_flow" -> {
                GuruTestFlowScreen(vm = vm)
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
                                    placeholder = { Text("Search topic or one-shot study video...") },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { vm.performWebSearch(vm.webQuery) }),
                                    colors = tutorTextFieldColors()
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (vm.webSearching) {
                                        OutlinedButton(
                                            onClick = { vm.cancelWebSearch() },
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.65f)),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Stop, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(17.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Cancel Search", color = FocusPalette.Rose, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                    } else {
                                        Button(
                                            onClick = { vm.performWebSearch(vm.webQuery) },
                                            enabled = vm.webQuery.isNotBlank(),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = FocusPalette.Coral,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Search Web", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val q = vm.webQuery.trim()
                                            if (q.isNotBlank()) {
                                                val vq = if (GuruIntentRouter.isStudyVideoRequest(q)) q else "$q one shot study video"
                                                vm.performWebSearch(vq)
                                            }
                                        },
                                        enabled = !vm.webSearching && vm.webQuery.isNotBlank(),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.55f))
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Videos", color = FocusPalette.Rose, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }

                                if (vm.recentWebSearches.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Recent searches",
                                            color = FocusPalette.TextMuted,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Clear",
                                            color = FocusPalette.Rose,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clickable { vm.clearRecentWebSearches() }
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        vm.recentWebSearches.forEach { recentQ ->
                                            Surface(
                                                color = FocusPalette.CardSoft,
                                                shape = RoundedCornerShape(999.dp),
                                                border = BorderStroke(1.dp, FocusPalette.Border),
                                                modifier = Modifier.clickable { vm.performWebSearch(recentQ) }
                                            ) {
                                                Text(
                                                    text = recentQ.take(28),
                                                    color = FocusPalette.TextSecondary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if ((vm.webResults.isNotEmpty() || vm.webVideos.isNotEmpty()) && !vm.webSearching) {
                                    OutlinedButton(
                                        onClick = { vm.summarizeCurrentWebResultsInChat() },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Ask AI Tutor to Summarize These Results",
                                            color = accent,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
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
                                            label = "Google + Wiki + DDG · Active",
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
                        item {
                            LaunchedEffect(vm.webError) {
                                kotlinx.coroutines.delay(3_000L)
                                vm.webError = ""
                            }
                            ErrorBanner(vm.webError, onDismiss = { vm.webError = "" })
                        }
                    }

                    if (vm.webVideos.isNotEmpty()) {
                        item {
                            StudyVideoCardsSection(videos = vm.webVideos)
                        }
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
                var historyQuery by remember { mutableStateOf("") }
                var selectedFilter by remember { mutableStateOf("All") }
                val usedTags = remember(vm.chats) {
                    vm.chats.mapNotNull { it.subjectTag.trim().takeIf { t -> t.isNotEmpty() } }.distinct().sorted()
                }
                val filterChips = remember(usedTags) {
                    buildList {
                        add("All")
                        add("Pinned")
                        usedTags.forEach { if (it !in this) add(it) }
                    }
                }
                val filteredChats = remember(vm.chats, historyQuery, selectedFilter) {
                    val q = historyQuery.trim().lowercase()
                    vm.chats
                        .filter { c ->
                            val matchesFilter = when (selectedFilter) {
                                "All" -> true
                                "Pinned" -> c.isPinned
                                else -> c.subjectTag.equals(selectedFilter, ignoreCase = true)
                            }
                            val matchesSearch = q.isEmpty() ||
                                c.title.lowercase().contains(q) ||
                                c.subjectTag.lowercase().contains(q) ||
                                c.messages.any { m -> m.text.lowercase().contains(q) }
                            matchesFilter && matchesSearch
                        }
                        .sortedWith(compareByDescending<GuruChat> { it.isPinned }.thenByDescending { it.updatedAt })
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp)
                ) {
                    item {
                        Button(
                            onClick = { vm.createNewChat() },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Chat", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (vm.chats.isNotEmpty()) {
                        item {
                            OutlinedTextField(
                                value = historyQuery,
                                onValueChange = { historyQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                placeholder = { Text("Search chats, messages, or subject tags...") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = FocusPalette.TextMuted, modifier = Modifier.size(18.dp)) },
                                trailingIcon = if (historyQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { historyQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear search", tint = FocusPalette.TextMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                } else null,
                                colors = tutorTextFieldColors()
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                filterChips.forEach { chip ->
                                    val selected = selectedFilter == chip
                                    Surface(
                                        color = if (selected) accent else FocusPalette.CardSoft,
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, if (selected) accent else FocusPalette.Border),
                                        modifier = Modifier.clickable { selectedFilter = chip }
                                    ) {
                                        Text(
                                            text = chip,
                                            color = if (selected) Color.White else FocusPalette.TextSecondary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (filteredChats.isEmpty()) {
                        item {
                            Text(
                                text = if (vm.chats.isEmpty()) "No saved chats yet." else "No chats match \"$historyQuery\" ($selectedFilter).",
                                color = FocusPalette.TextMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(filteredChats, key = { it.id }) { chat ->
                            ChatSummaryRow(
                                chat = chat,
                                accent = accent,
                                onOpen = { vm.openExistingChat(chat.id) },
                                onDelete = { chatToDelete = chat },
                                onTogglePin = { vm.togglePinChat(chat.id) },
                                onEditMeta = { renameTagTarget = chat },
                                isGenerating = vm.isChatGenerating(chat.id)
                            )
                        }
                    }
                }
            }

            "settings" -> {
                // The full API-key screen now lives permanently in the Tools tab (see
                // AiProviderKeysPanel / ToolsHubPage) instead of as its own navigable screen
                // here -- anything that still requests "settings" (first-launch onboarding,
                // a few "no key yet" prompts) is redirected straight to the Tools tab.
                LaunchedEffect(Unit) {
                    vm.screen = "dashboard"
                    onExitToToolsHub()
                }
            }

            "connectors" -> {
                GuruConnectorsScreen(
                    vm = vm,
                    onOpenSettings = {
                        vm.tavilyStatusMessage = ""
                        vm.clearStatusNotice()
                        vm.screen = "settings"
                    }
                )
            }

            "memory" -> {
                AiMemoryScreen(accent = accent)
            }

            "syllabus_manager" -> {
                // Kept as optional reference material only -- Test generation/marking always
                // learns the current-year syllabus via its own web search and never reads this.
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 4.dp)) {
                    GuruSyllabusUploadScreen(
                        accent = accent,
                        vm = vm,
                        title = "Manage your syllabus",
                        subtitle = "Upload, replace, or remove a subject's syllabus any time -- purely as optional reference material for you; Test generation and marking always use the current-year syllabus fetched automatically via web search.",
                        showSkip = false,
                        primaryActionLabel = "Done",
                        onPrimaryAction = { navigateToDashboard() }
                    )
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

                        val hasConnectedApi = availableProviders.isNotEmpty()
                        val engineLabel = if (hasConnectedApi) {
                            val isAuto = AiAutoModelRouter.isAutoModelSelection(
                                activeProvider.id,
                                vm.savedModels[activeProvider.id]
                            )
                            val shortProv = activeProvider.name.substringBefore(" (")
                            val base = if (isAuto) "$shortProv · Auto" else "$shortProv · API"
                            // S3: for a user-supplied custom endpoint, always show the resolved
                            // destination host right in the chat header -- never let the user send
                            // messages to an endpoint without an always-visible reminder of exactly
                            // where their key and messages are going.
                            if (activeProvider.id == "custom" && vm.savedCustomUrl.isNotBlank()) {
                                val customHost = remember(vm.savedCustomUrl) {
                                    runCatching { java.net.URI(vm.savedCustomUrl).host }.getOrNull().orEmpty()
                                }
                                if (customHost.isNotBlank()) "$base · $customHost" else base
                            } else {
                                base
                            }
                        } else {
                            "Add API Key"
                        }
                        Box {
                            Surface(
                                color = FocusPalette.Card,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (hasConnectedApi) FocusPalette.Border else FocusPalette.Amber.copy(alpha = 0.65f)
                                ),
                                modifier = Modifier.clickable {
                                    if (hasConnectedApi) {
                                        showProviderMenu = true
                                    } else {
                                        vm.expandAllProviders = true
                                        vm.clearStatusNotice()
                                        vm.screen = "settings"
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(
                                                if (hasConnectedApi) accent else FocusPalette.Amber,
                                                CircleShape
                                            )
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = engineLabel,
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text("  ▼", color = FocusPalette.TextMuted, fontSize = 10.sp)
                                }
                            }
                            DropdownMenu(
                                expanded = showProviderMenu,
                                onDismissRequest = { showProviderMenu = false },
                                modifier = Modifier.background(FocusPalette.Surface)
                            ) {
                                availableProviders.forEach { provider ->
                                    val isActiveApi = activeProvider.id == provider.id
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (isActiveApi) "${provider.name} ✓" else provider.name,
                                                color = FocusPalette.TextPrimary,
                                                fontWeight = if (isActiveApi) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            vm.selectApiProviderFromChatBar(provider.id)
                                            showProviderMenu = false
                                        }
                                    )
                                }
                                HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.5f))
                                DropdownMenuItem(
                                    text = { Text("+ Connect / Manage API Keys", color = FocusPalette.Coral, fontWeight = FontWeight.SemiBold) },
                                    onClick = {
                                        showProviderMenu = false
                                        vm.expandAllProviders = true
                                        vm.clearStatusNotice()
                                        vm.screen = "settings"
                                    }
                                )
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        IconButton(
                            onClick = {
                                vm.refreshConnectorState()
                                vm.clearStatusNotice()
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
                        IconButton(onClick = { vm.createNewChat() }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Add, contentDescription = "New Chat", tint = FocusPalette.TextPrimary, modifier = Modifier.size(20.dp))
                        }
                        var showChatOverflow by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { showChatOverflow = true }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Chat options", tint = FocusPalette.TextSecondary, modifier = Modifier.size(19.dp))
                            }
                            DropdownMenu(
                                expanded = showChatOverflow,
                                onDismissRequest = { showChatOverflow = false },
                                modifier = Modifier.background(FocusPalette.Surface)
                            ) {
                                if (currentChat != null) {
                                    DropdownMenuItem(
                                        text = { Text(if (currentChat.isPinned) "Unpin Chat" else "Pin Chat to Top", color = FocusPalette.TextPrimary) },
                                        leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null, tint = FocusPalette.MarigoldDeep, modifier = Modifier.size(17.dp)) },
                                        onClick = {
                                            showChatOverflow = false
                                            vm.togglePinChat(currentChat.id)
                                            Toast.makeText(context, if (currentChat.isPinned) "Unpinned" else "Pinned to top", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Rename & Subject Tag", color = FocusPalette.TextPrimary) },
                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = FocusPalette.TextSecondary, modifier = Modifier.size(17.dp)) },
                                        onClick = {
                                            showChatOverflow = false
                                            renameTagTarget = currentChat
                                        }
                                    )
                                    if (currentChat.messages.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Copy Whole Chat", color = FocusPalette.TextPrimary) },
                                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, tint = FocusPalette.TextSecondary, modifier = Modifier.size(17.dp)) },
                                            onClick = {
                                                showChatOverflow = false
                                                val text = vm.formatWholeChatForCopy(currentChat)
                                                // S16: copySensitiveTextToClipboard sets
                                                // ClipDescription.EXTRA_IS_SENSITIVE (suppresses the
                                                // Android 13+ clipboard-preview overlay) and
                                                // auto-clears the clip after 60s.
                                                copySensitiveTextToClipboard(context, "Smart Focus AI Chat", text, showToast = false)
                                                Toast.makeText(context, "Entire chat copied!", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }
                                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.5f))
                                    DropdownMenuItem(
                                        text = { Text("Delete Chat", color = FocusPalette.Rose, fontWeight = FontWeight.SemiBold) },
                                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(17.dp)) },
                                        onClick = {
                                            showChatOverflow = false
                                            chatToDelete = currentChat
                                        }
                                    )
                                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.5f))
                                }
                                DropdownMenuItem(
                                    text = { Text("AI & API Settings", color = FocusPalette.TextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null, tint = FocusPalette.TextSecondary, modifier = Modifier.size(17.dp)) },
                                    onClick = {
                                        showChatOverflow = false
                                        vm.expandAllProviders = false
                                        vm.tavilyStatusMessage = ""
                                        vm.clearStatusNotice()
                                        vm.screen = "settings"
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.5f))

                    val showJumpToBottom by remember {
                        derivedStateOf {
                            val info = chatListState.layoutInfo
                            val total = info.totalItemsCount
                            val lastVis = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                            total > 3 && lastVis < total - 2
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        LazyColumn(
                            state = chatListState,
                            modifier = Modifier.fillMaxSize(),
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
                                            .background(FocusPalette.BotanicalHeroBrush, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = FocusPalette.Marigold, modifier = Modifier.size(26.dp))
                                    }
                                    Text(
                                        text = "What are we studying today?",
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 21.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = "Powered strictly by your API key — Chat answers, AI image generation, photo reading, PDF/DOCX reading & notes export.",
                                        color = FocusPalette.TextMuted,
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    val chatStarters = listOf(
                                        "Stomata Diagram" to "Generate a labeled diagram of stomata",
                                        "Math Graph" to "Graph y = x^2 - 4x + 3",
                                        "Deep Dive Notes" to "Write complete exam-ready study notes on Newton's Laws of Motion with derivations and numericals.",
                                        "Quick Quiz" to "Give me 5 practice MCQs with step-by-step answers on Quadratic Equations."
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
                                        neo = usingNewUi,
                                        enabled = !vm.loading && !vm.readingDocument && !vm.processingImage,
                                        onEdit = { vm.startEditingMessage(index, message) },
                                        onImageClick = { clickedPath -> zoomedLocalImagePath = clickedPath }
                                    )
                                } else {
                                    AssistantMessageBubble(
                                        message = message,
                                        accent = accent,
                                        isLastMessage = index == currentChat.messages.lastIndex,
                                        isLoading = vm.loading,
                                        isDriveConnected = vm.isGoogleDriveConnected,
                                        onCopy = {
                                            Toast.makeText(context, "DEBUG: Copy tapped", Toast.LENGTH_SHORT).show()
                                            val cleanCopy = GuruMathAndMarkdown.toCleanPlainText(message.text)
                                            copySensitiveTextToClipboard(context, "AI Response", cleanCopy, showToast = false)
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
                                        onRegenerate = {
                                            Toast.makeText(context, "DEBUG: Regenerate tapped", Toast.LENGTH_SHORT).show()
                                            vm.regenerateLastResponse(currentChat)
                                        },
                                        onQuickFollowUp = { followUp -> vm.quickSendFollowUp(followUp) },
                                        isSpeaking = speakingMessageKey == "${currentChat.id}_$index",
                                        onToggleSpeak = {
                                            Toast.makeText(context, "DEBUG: Speak tapped", Toast.LENGTH_SHORT).show()
                                            toggleSpeakMessage("${currentChat.id}_$index", message.text)
                                        },
                                        onOpenStudyDeck = {
                                            Toast.makeText(context, "DEBUG: Cards tapped", Toast.LENGTH_SHORT).show()
                                            val hint = currentChat.messages.getOrNull((index - 1).coerceAtLeast(0))
                                                ?.takeIf { it.isUser }?.text?.take(60)
                                                ?: currentChat.title
                                            studyDeckStartTab = null
                                            studyDeckSource = hint to message.text
                                            Toast.makeText(context, "DEBUG: studyDeckSource SET", Toast.LENGTH_SHORT).show()
                                        },
                                        onReportContent = {
                                            messageToFlag = Triple(currentChat.id, index, message)
                                        }
                                    )
                                }
                            }
                        }

                        if (vm.processingImage) {
                            item { LoadingPill("Optimizing photo...", accent) }
                        }
                        if (vm.readingDocument) {
                            item { LoadingPill("Reading document (auto Vision scan for image PDFs)...", FocusPalette.Pink) }
                        }
                        if (isLoadingThisChat && vm.streamingReplyText.isNotBlank()) {
                            item(key = "live_streaming_preview") {
                                Surface(
                                    color = FocusPalette.Card,
                                    shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(13.dp),
                                                strokeWidth = 2.dp,
                                                color = accent
                                            )
                                            Text(
                                                text = "Streaming live…",
                                                color = accent,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        GuruMarkdownText(text = vm.streamingReplyText, accent = accent)
                                    }
                                }
                            }
                        } else if (isLoadingThisChat) {
                            item { LoadingPill(vm.loadingStage, accent) }
                        }
                    }

                        if (showJumpToBottom) {
                            Surface(
                                onClick = {
                                    uiScope.launch {
                                        val last = (chatListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                        chatListState.animateScrollToItem(last)
                                    }
                                },
                                color = FocusPalette.Coral,
                                shape = CircleShape,
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 6.dp, bottom = 10.dp)
                                    .size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Jump to latest message",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (vm.statusMessage.isNotBlank()) {
                        if (vm.statusIsInfo) {
                            InfoBanner(
                                message = vm.statusMessage,
                                onDismiss = { vm.clearStatusNotice() },
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        } else {
                            ErrorBanner(
                                message = vm.statusMessage,
                                modifier = Modifier.padding(vertical = 4.dp),
                                onDismiss = { vm.clearStatusNotice() }
                            )
                        }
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
                                        "1 HD photo · Tap to Crop/Rotate"
                                    } else {
                                        "${pendingImgs.size} HD photos · Tap any to Crop"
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
                                    Box(modifier = Modifier.size(64.dp)) {
                                        AsyncChatThumbnail(
                                            path = imgPath,
                                            maxDimPx = 220,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                                .clickable(enabled = !vm.processingImage && !vm.loading) {
                                                    cropPendingTarget = idx to imgPath
                                                }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(2.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.Black.copy(alpha = 0.78f))
                                                .clickable(enabled = !vm.processingImage && !vm.loading) {
                                                    cropPendingTarget = idx to imgPath
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Crop,
                                                contentDescription = "Crop or rotate photo",
                                                tint = FocusPalette.Emerald,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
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

                    // Study-style chips removed — AUTO_TEACH_INSTRUCTION lets the AI pick the
                    // teaching style (hint / exam / formulas / steps…) from the question itself.

                    // Quick controls merged into the AI: web search, web photos, diagrams and
                    // PDF export are always available — the AI decides from the question itself.
                    // The standalone "Connectors" pill that used to sit right above the chat input
                    // was removed here per user request (duplicate entry point - Connectors is still
                    // reachable from the dashboard icon and the chat header icon, both unchanged).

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
                                    text = { Text("Camera (HD Full-Res)", color = FocusPalette.TextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null, tint = accent) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        launchFullResCamera()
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
                                // Visual Sketch Notes / Mind Map / One-Shot Video removed from the + menu:
                                // AI now recognizes those intents from the question text itself.
                            }
                        }

                        val inputWordCount = GuruWordLimit.countWords(vm.messageInput)
                        Column(modifier = Modifier.weight(1f)) {
                            if (inputWordCount >= 50) {
                                val countColor = when {
                                    inputWordCount >= GuruWordLimit.MAX_USER_PROMPT_WORDS -> FocusPalette.Rose
                                    inputWordCount >= 1_800 -> FocusPalette.Amber
                                    else -> FocusPalette.TextMuted
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 8.dp, top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (inputWordCount >= GuruWordLimit.MAX_USER_PROMPT_WORDS) {
                                            "Max 2,000 words reached"
                                        } else {
                                            "Prompt length"
                                        },
                                        color = countColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "$inputWordCount / ${GuruWordLimit.MAX_USER_PROMPT_WORDS} words",
                                        color = countColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = vm.messageInput,
                                onValueChange = { raw ->
                                    val trimmed = vm.updateMessageInputClamped(raw)
                                    if (trimmed) {
                                        Toast.makeText(
                                            context,
                                            "Max 2,000 words allowed in chat input — extra words trimmed.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, lineHeight = 21.5.sp),
                                placeholder = {
                                    val hint = when {
                                        vm.createImageMode -> "Study topic, ray diagram, or math equation (≤720p)..."
                                        vm.createPdfMode && hasPrevAiReply -> "PDF topic (or send for last reply)..."
                                        vm.createPdfMode -> "Enter topic for PDF notes..."
                                        else -> "Ask anything, generate image, attach photo/PDF..."
                                    }
                                    Text(hint, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                maxLines = 7,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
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
                        }

                        Spacer(Modifier.width(2.dp))

                        if (!vm.loading) {
                            IconButton(
                                onClick = launchVoiceInput,
                                enabled = !vm.readingDocument && !vm.processingImage,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = "Voice input",
                                    tint = FocusPalette.TextMuted,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        if (vm.loading) {
                            IconButton(
                                onClick = { vm.stopGenerating() },
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(
                                        Brush.linearGradient(listOf(FocusPalette.Rose, FocusPalette.Terracotta)),
                                        CircleShape
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = "Stop generating",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = { vm.sendMessage() },
                                enabled = canSend,
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(
                                        when {
                                            !canSend -> Brush.linearGradient(listOf(FocusPalette.Border, FocusPalette.Border))
                                            vm.createImageMode -> Brush.linearGradient(listOf(FocusPalette.Violet, FocusPalette.Cyan))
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
}

/**
 * The entire "AI Providers & Keys" screen, now embedded directly and permanently inside the Tools
 * tab (below its feature-card grid) instead of living behind its own separate navigable screen --
 * there is deliberately no other place in the app that opens a standalone API-key screen anymore.
 * A handful of legacy call sites still do `vm.screen = "settings"` as a request to go manage keys
 * (first-launch onboarding, a few "no key yet" prompts); those now simply bounce the user to this
 * Tools tab instead of opening a page that no longer exists (see the "settings" case in
 * [AiTutorPage]'s screen switch).
 */
@Composable
private fun AiProviderKeysPanel(
    vm: AiTutorViewModel,
    accent: Color,
    onOpenConnectors: () -> Unit,
    panelModifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val allProviders = vm.allProviders()
    val availableProviders = vm.availableProviders()
    var showApiKeys by remember { mutableStateOf(false) }
    var showTavilyKey by remember { mutableStateOf(false) }
    var showWipeAllDataDialog by remember { mutableStateOf(false) }

    fun openExternalUrl(url: String) {
        // S9: isSafeExternalUrl-equivalent gate (isSafeExternalWebUrl in AiProviderClient.kt)
        // allowlists http/https only, rejects javascript:/intent:/file:/content:/etc, and rejects
        // loopback/private-network hosts; openExternalWebUrlSafe additionally sets
        // CATEGORY_BROWSABLE. No ACTION_VIEW on a raw/untrusted URL ever bypasses this.
        if (!isSafeExternalWebUrl(url)) {
            vm.setErrorNotice("Blocked unsafe link scheme.")
            return
        }
        openExternalWebUrlSafe(context, url.trim())
    }

    // Security: the raw API key is typed/shown on screen here. Keep FLAG_SECURE set on the window
    // for as long as this panel is part of the composition (i.e. the whole time the Tools tab is
    // open, since this panel is now a permanent fixture of it) so the key can never be captured by
    // a screenshot, a screen recording, or the OS Recents/App-Switcher thumbnail.
    DisposableEffect(Unit) {
        val activityWindow = run {
            var ctx: Context? = context
            var found: Activity? = null
            while (ctx != null) {
                if (ctx is Activity) {
                    found = ctx
                    break
                }
                ctx = (ctx as? android.content.ContextWrapper)?.baseContext
            }
            found?.window
        }
        activityWindow?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        onDispose {
            activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    // Local Backup Export / Import (SAF — JSON excludes all API keys & secrets!)
    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val chatsSnapshot = vm.chats.toList()
            uiScope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = SmartFocusLocalBackup.buildBackupJson(
                            chats = chatsSnapshot,
                            routineTasks = loadSavedRoutineTasks(context)
                        )
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: throw Exception("Could not write backup file.")
                    }
                }
                Toast.makeText(
                    context,
                    if (res.isSuccess) "Backup exported (${chatsSnapshot.size} chats + routine, no API keys)."
                    else "Export failed: ${res.exceptionOrNull()?.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            uiScope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val maxBackupBytes = 16 * 1024 * 1024 // 16 MB guard against accidental video/PDF OOM
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val n = input.read(buf)
                                if (n == -1) break
                                total += n
                                if (total > maxBackupBytes) {
                                    throw Exception("Backup file too large (max 16 MB). Please select a Smart Focus AI .json backup.")
                                }
                                out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        } ?: throw Exception("Could not read backup file.")
                        val raw = String(bytes, Charsets.UTF_8)
                        val payload = SmartFocusLocalBackup.parseBackupJson(raw).getOrThrow()
                        val tasksAdded = mergeRestoredRoutineTasks(context, payload.routineTasks)
                        payload.chats to tasksAdded
                    }
                }
                if (res.isSuccess) {
                    val (restoredChats, tasksAdded) = res.getOrThrow()
                    val chatsAdded = vm.mergeRestoredChats(restoredChats)
                    Toast.makeText(
                        context,
                        "Backup merged: +$chatsAdded chat(s), +$tasksAdded routine task(s).",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "Import failed: ${res.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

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
                                text = "Web search will switch back to DuckDuckGo Instant Answers.",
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

                Column(
                    modifier = panelModifier.padding(top = 12.dp, bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Keystore plaintext fallback security warning banner (shown ONLY if OEM Keystore failed)
                    if (SecurePrefs.isUsingPlaintextFallback(context)) {
                            Surface(
                                color = FocusPalette.Amber.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, FocusPalette.Amber.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = "Security notice", tint = FocusPalette.Amber, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Device Keystore returned an error when saving ${SecurePrefs.plaintextFallbackKeyCount(context)} key(s), so app-private fallback storage is active. Avoid sharing device backups; keys automatically re-encrypt once Keystore recovers.",
                                        color = FocusPalette.TextPrimary,
                                        fontSize = 11.3.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                    }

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

                        Text(
                            text = "AI PROVIDERS",
                            color = FocusPalette.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                    allProviders.forEach { provider ->
                        val isConnected = vm.isProviderSavedConnected(provider.id)
                        val isSelected = vm.selectedProviderId == provider.id && isConnected
                        val draftKeyNow = vm.draftKeys[provider.id].orEmpty()
                        val normalizedDraftModel = vm.draftModels[provider.id].orEmpty().trim()
                            .let { if (AiAutoModelRouter.isAutoModelSelection(provider.id, it)) AUTO_MODEL_ID else it }
                        val normalizedSavedModel = vm.savedModels[provider.id].orEmpty().trim()
                            .let { if (AiAutoModelRouter.isAutoModelSelection(provider.id, it)) AUTO_MODEL_ID else it }
                        val hasUnsavedDraft = normalizeSecretKey(draftKeyNow) != vm.savedKeys[provider.id].orEmpty() ||
                            (isConnected && normalizedDraftModel != normalizedSavedModel)
                        var expanded by remember(provider.id, vm.expandAllProviders) {
                            mutableStateOf(vm.expandAllProviders || (provider.id == "gemini" && availableProviders.isEmpty()))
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
                                            text = "Model: ${AiAutoModelRouter.formatModelDisplayLabel(provider.id, vm.savedModels[provider.id])}",
                                            color = if (AiAutoModelRouter.isAutoModelSelection(provider.id, vm.savedModels[provider.id])) {
                                                FocusPalette.Emerald
                                            } else {
                                                FocusPalette.TextMuted
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = if (AiAutoModelRouter.isAutoModelSelection(provider.id, vm.savedModels[provider.id])) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            },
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

                                // S20: user-visible "last key use" log — host + relative time only,
                                // never the key itself. Local audit trail, not analytics.
                                val usageEntry = remember(provider.id, vm.screen) {
                                    SecurePrefs.readKeyUsageLog(context)[provider.id]
                                }
                                if (usageEntry != null && usageEntry.first.isNotBlank()) {
                                    val (lastHost, lastTs) = usageEntry
                                    val ago = formatRelativeTimestamp(lastTs)
                                    Text(
                                        "Last used $ago → $lastHost",
                                        color = FocusPalette.TextMuted,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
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

                                    if (provider.id == "cloudflare") {
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Text("Cloudflare Account ID (32-char hex)", color = FocusPalette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            OutlinedTextField(
                                                value = vm.draftCloudflareAccountId,
                                                onValueChange = { vm.draftCloudflareAccountId = it.trim() },
                                                modifier = Modifier.fillMaxWidth(),
                                                placeholder = { Text("Paste Account ID or full Workers AI URL", fontSize = 13.sp) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(14.dp),
                                                colors = tutorTextFieldColors()
                                            )
                                            Text(
                                                text = "10,000 Neurons/day · Create token with Account → Workers AI → Read.",
                                                color = FocusPalette.TextMuted,
                                                fontSize = 10.8.sp
                                            )
                                        }
                                    }

                                    if (provider.id == "custom") {
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Text("Provider Name", color = FocusPalette.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            OutlinedTextField(
                                                value = vm.draftCustomName,
                                                onValueChange = { vm.draftCustomName = it },
                                                modifier = Modifier.fillMaxWidth(),
                                                placeholder = { Text("e.g. DeepSeek / Fireworks / Local", fontSize = 13.5.sp) },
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

                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val supportsAuto = AiAutoModelRouter.supportsAutoMode(provider.id)
                                        val draftModelRaw = vm.draftModels[provider.id].orEmpty().trim()
                                        val isAutoSelected = supportsAuto &&
                                            AiAutoModelRouter.isAutoModelSelection(provider.id, draftModelRaw)

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = if (supportsAuto) "Model Selection" else "Model ID",
                                                color = FocusPalette.TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (supportsAuto) {
                                                Surface(
                                                    color = if (isAutoSelected) FocusPalette.Emerald.copy(alpha = 0.16f) else FocusPalette.CardSoft,
                                                    shape = RoundedCornerShape(99.dp),
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isAutoSelected) FocusPalette.Emerald else FocusPalette.Border
                                                    ),
                                                    modifier = Modifier.clickable {
                                                        vm.draftModels[provider.id] = if (isAutoSelected) {
                                                            provider.defaultModel
                                                        } else {
                                                            AUTO_MODEL_ID
                                                        }
                                                        vm.providerTestResults.remove(provider.id)
                                                    }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.AutoAwesome,
                                                            contentDescription = null,
                                                            tint = if (isAutoSelected) FocusPalette.Emerald else FocusPalette.TextMuted,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Text(
                                                            text = if (isAutoSelected) {
                                                                if (provider.id == "openrouter") "Auto · ON" else "Auto · ON"
                                                            } else {
                                                                "Switch to Auto"
                                                            },
                                                            color = if (isAutoSelected) FocusPalette.Emerald else FocusPalette.TextSecondary,
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (isAutoSelected) {
                                            Surface(
                                                color = FocusPalette.Emerald.copy(alpha = 0.10f),
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, FocusPalette.Emerald.copy(alpha = 0.45f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.Top,
                                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = FocusPalette.Emerald,
                                                        modifier = Modifier.padding(top = 1.dp).size(18.dp)
                                                    )
                                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Text(
                                                            text = AiAutoModelRouter.formatModelDisplayLabel(provider.id, AUTO_MODEL_ID),
                                                            color = FocusPalette.TextPrimary,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Text(
                                                            text = AiAutoModelRouter.autoModeDescription(provider.id),
                                                            color = FocusPalette.TextSecondary,
                                                            fontSize = 11.sp,
                                                            lineHeight = 15.sp
                                                        )
                                                    }
                                                }
                                            }
                                        } else {
                                            OutlinedTextField(
                                                value = vm.draftModels[provider.id].orEmpty(),
                                                onValueChange = {
                                                    vm.draftModels[provider.id] = it
                                                    vm.providerTestResults.remove(provider.id)
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                placeholder = {
                                                    Text(
                                                        if (supportsAuto) "auto (or type manual model ID)" else "e.g. gpt-6-luna",
                                                        fontSize = 13.5.sp
                                                    )
                                                },
                                                singleLine = true,
                                                shape = RoundedCornerShape(14.dp),
                                                colors = tutorTextFieldColors()
                                            )
                                        }

                                        val displayModels = vm.liveModelsByProvider[provider.id]
                                            ?.takeIf { it.isNotEmpty() }
                                            ?: provider.suggestedModels
                                        val isSyncingModels = vm.refreshingModelsForProvider[provider.id] == true
                                        val hasProviderKeyNow = draftKeyNow.isNotBlank() || !vm.savedKeys[provider.id].isNullOrBlank()
                                        LaunchedEffect(provider.id, hasProviderKeyNow) {
                                            if (supportsAuto && (provider.id == "openrouter" || hasProviderKeyNow) && vm.liveModelsByProvider[provider.id] == null) {
                                                vm.refreshLiveModelsForProvider(provider.id, forceRefresh = false)
                                            }
                                        }
                                        if (displayModels.isNotEmpty() || supportsAuto) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (supportsAuto) {
                                                    Surface(
                                                        color = if (isAutoSelected) FocusPalette.Emerald.copy(alpha = 0.18f) else FocusPalette.CardSoft,
                                                        shape = RoundedCornerShape(99.dp),
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (isAutoSelected) FocusPalette.Emerald else FocusPalette.Border
                                                        ),
                                                        modifier = Modifier.clickable {
                                                            vm.draftModels[provider.id] = AUTO_MODEL_ID
                                                            vm.providerTestResults.remove(provider.id)
                                                        }
                                                    ) {
                                                        Text(
                                                            text = if (provider.id == "openrouter" || provider.id == "gemini" || provider.id == "groq" || provider.id == "cerebras" || provider.id == "cloudflare") {
                                                                "★ Auto (Best)"
                                                            } else {
                                                                "★ Auto"
                                                            },
                                                            color = if (isAutoSelected) FocusPalette.Emerald else FocusPalette.TextSecondary,
                                                            fontSize = 10.5.sp,
                                                            fontWeight = if (isAutoSelected) FontWeight.Bold else FontWeight.Medium,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                                displayModels.forEach { preset ->
                                                    val isSel = !isAutoSelected && draftModelRaw.equals(preset, ignoreCase = true)
                                                    val shortLabel = preset.substringAfterLast('/').removeSuffix(":free")
                                                    val isVision = AiAutoModelRouter.isKnownVisionModel(preset)
                                                    val chipLabel = buildString {
                                                        append(shortLabel)
                                                        if (isVision) append(" · vision")
                                                    }
                                                    Surface(
                                                        color = if (isSel) accent.copy(alpha = 0.16f) else FocusPalette.CardSoft,
                                                        shape = RoundedCornerShape(99.dp),
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (isSel) accent else FocusPalette.Border
                                                        ),
                                                        modifier = Modifier.clickable {
                                                            vm.draftModels[provider.id] = preset
                                                            vm.providerTestResults.remove(provider.id)
                                                        }
                                                    ) {
                                                        Text(
                                                            text = chipLabel,
                                                            color = if (isSel) accent else FocusPalette.TextSecondary,
                                                            fontSize = 10.5.sp,
                                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                                if (supportsAuto && (provider.id == "openrouter" || hasProviderKeyNow)) {
                                                    Surface(
                                                        color = FocusPalette.CardSoft,
                                                        shape = RoundedCornerShape(99.dp),
                                                        border = BorderStroke(1.dp, FocusPalette.Border),
                                                        modifier = Modifier.clickable(enabled = !isSyncingModels) {
                                                            vm.refreshLiveModelsForProvider(provider.id, forceRefresh = true)
                                                        }
                                                    ) {
                                                        Text(
                                                            text = if (isSyncingModels) "Syncing…" else "↻ Sync live",
                                                            color = FocusPalette.TextMuted,
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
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
                                            if (vm.savedCustomUrl.isNotBlank()) {
                                                val sentHost = remember(vm.savedCustomUrl) {
                                                    runCatching { java.net.URI(vm.savedCustomUrl).host }.getOrNull().orEmpty()
                                                }
                                                if (sentHost.isNotBlank()) {
                                                    Text(
                                                        "Your key and messages currently go to: $sentHost",
                                                        color = FocusPalette.TextMuted,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            }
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

                        Text(
                            text = "WEB SEARCH (OPTIONAL)",
                            color = FocusPalette.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )

                        val hasDedicatedImgKey = vm.savedImageApiKey.isNotBlank()
                        val hasAnyImgKey = vm.hasAnyImageGenApiKey()
                        val detectedImgCfg = remember(vm.draftImageApiKey, vm.draftImageCfAccountId) {
                            GuruApiImageGenerator.parseDedicatedImageApiConfig(
                                vm.draftImageApiKey,
                                vm.draftImageCfAccountId
                            )
                        }
                        Surface(
                            color = FocusPalette.Surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(
                                1.dp,
                                if (hasAnyImgKey) FocusPalette.Violet.copy(alpha = 0.5f) else FocusPalette.Border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(11.dp)
                            ) {
                                var imgCardExpanded by remember(hasDedicatedImgKey) { mutableStateOf(false) }
                                var showImgKeyPlain by remember { mutableStateOf(false) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { imgCardExpanded = !imgCardExpanded },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            "AI Image Generation Key",
                                            color = FocusPalette.TextPrimary,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Surface(
                                            color = if (hasAnyImgKey) FocusPalette.Emerald.copy(alpha = 0.16f) else FocusPalette.Card,
                                            shape = RoundedCornerShape(99.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (hasAnyImgKey) FocusPalette.Emerald.copy(alpha = 0.5f) else FocusPalette.Border
                                            )
                                        ) {
                                            Text(
                                                text = when {
                                                    hasDedicatedImgKey -> "Saved"
                                                    hasAnyImgKey -> "Via Chat Key"
                                                    else -> "API Key"
                                                },
                                                color = if (hasAnyImgKey) FocusPalette.Emerald else FocusPalette.TextMuted,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = if (imgCardExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (imgCardExpanded) "Collapse Image Key" else "Expand Image Key",
                                        tint = FocusPalette.TextMuted,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                if (imgCardExpanded) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Generate clean ≤720p study-only textbook diagrams with labeled parts & pointer lines, exact physics ray diagrams, and math equation graphs strictly via your API key. Saved Gemini, OpenAI, OpenRouter, or Cloudflare chat keys already work automatically — or paste a dedicated key below (hf_ Hugging Face, sk_ Pollinations, or Cloudflare Workers AI token).",
                                        color = FocusPalette.TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        listOf(
                                            "Cloudflare FLUX" to "https://dash.cloudflare.com/profile/api-tokens",
                                            "Hugging Face" to "https://huggingface.co/settings/tokens",
                                            "Pollinations" to "https://enter.pollinations.ai"
                                        ).forEach { (label, url) ->
                                            OutlinedButton(
                                                onClick = { openExternalUrl(url) },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                border = BorderStroke(1.dp, FocusPalette.Violet.copy(alpha = 0.5f)),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                // Decorative — the button's Text(label) is the accessible name.
                                                Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FocusPalette.Violet, modifier = Modifier.size(13.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(label, color = FocusPalette.Violet, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }

                                    if (detectedImgCfg != null) {
                                        Text(
                                            text = "Detected: ${detectedImgCfg.provider.displayName} · ${detectedImgCfg.provider.autoModelSummary}",
                                            color = FocusPalette.Cyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    if (vm.imageKeyStatusMessage.isNotBlank()) {
                                        val ok = vm.imageKeyStatusMessage.startsWith("Saved")
                                        val rem = vm.imageKeyStatusMessage.startsWith("Removed")
                                        val c = when {
                                            ok -> FocusPalette.Emerald
                                            rem -> FocusPalette.Amber
                                            else -> FocusPalette.Rose
                                        }
                                        Surface(
                                            color = c.copy(alpha = 0.13f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, c.copy(alpha = 0.35f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = vm.imageKeyStatusMessage,
                                                color = c,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                            )
                                        }
                                    }

                                    OutlinedTextField(
                                        value = vm.draftImageApiKey,
                                        onValueChange = {
                                            vm.draftImageApiKey = it
                                            vm.imageKeyStatusMessage = ""
                                        },
                                        label = { Text("Image API Key (hf_... / sk_... / accountId:token)") },
                                        singleLine = true,
                                        visualTransformation = if (showImgKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            Row {
                                                IconButton(onClick = { showImgKeyPlain = !showImgKeyPlain }) {
                                                    Icon(
                                                        if (showImgKeyPlain) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = "Toggle visibility",
                                                        tint = FocusPalette.TextMuted,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                IconButton(onClick = {
                                                    val clip = readClipboardPlainText(context)
                                                    if (!clip.isNullOrBlank()) {
                                                        vm.draftImageApiKey = normalizeSecretKey(clip)
                                                        vm.imageKeyStatusMessage = ""
                                                        Toast.makeText(context, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                    }
                                                }) {
                                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste", tint = FocusPalette.Cyan, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )

                                    if (detectedImgCfg?.provider == DedicatedImageProvider.CLOUDFLARE && !vm.draftImageApiKey.contains(":")) {
                                        OutlinedTextField(
                                            value = vm.draftImageCfAccountId,
                                            onValueChange = {
                                                vm.draftImageCfAccountId = it.trim()
                                                vm.imageKeyStatusMessage = ""
                                            },
                                            label = { Text("Cloudflare Account ID (32-char hex)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { vm.saveDedicatedImageApiKey() },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Violet, contentColor = Color.White)
                                        ) {
                                            Text("Save Image Key", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                        if (hasDedicatedImgKey || vm.draftImageApiKey.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = { vm.removeDedicatedImageApiKey() },
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.55f))
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Remove", tint = FocusPalette.Rose, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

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
                                var tavilyExpanded by remember(hasTavilySaved) { mutableStateOf(false) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { tavilyExpanded = !tavilyExpanded },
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
                                    Icon(
                                        imageVector = if (tavilyExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (tavilyExpanded) "Collapse Tavily" else "Expand Tavily",
                                        tint = FocusPalette.TextMuted,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                if (tavilyExpanded) Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                                Text(
                                    text = "A Tavily key gives 1,000 live web searches/month. Without a key, Smart Focus AI automatically uses DuckDuckGo Instant Answers.",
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
                                        text = "Get Tavily API Key (app.tavily.com)",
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
                                            contentColor = Color.White
                                        )
                                    ) {
                                        Text("Save Tavily Key", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White)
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

                    Column {
                        if (vm.statusMessage.isNotBlank()) {
                            if (vm.statusIsInfo) {
                                InfoBanner(vm.statusMessage, onDismiss = { vm.clearStatusNotice() })
                            } else {
                                ErrorBanner(vm.statusMessage, onDismiss = { vm.clearStatusNotice() })
                            }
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
                                onOpenConnectors()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(13.dp),
                            border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Default.Extension, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Connectors (15 GB Drive, Keep, Slides)", color = FocusPalette.Cyan, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(10.dp))
                        var settingsInfoTab by remember { mutableStateOf<Int?>(null) }
                        Surface(
                            color = FocusPalette.CardSoft,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, FocusPalette.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Privacy Policy, Terms & Study Guide",
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Keys are encrypted on-device (AES-256-GCM). Tap below for full policy, API setup guide, or permission details.",
                                    color = FocusPalette.TextMuted,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        0 to "Privacy",
                                        1 to "Terms",
                                        2 to "User Guide",
                                        3 to "Permissions"
                                    ).forEach { (tabIdx, tabLabel) ->
                                        Surface(
                                            color = FocusPalette.Card,
                                            shape = RoundedCornerShape(99.dp),
                                            border = BorderStroke(1.dp, FocusPalette.Border),
                                            modifier = Modifier.clickable { settingsInfoTab = tabIdx }
                                        ) {
                                            Text(
                                                text = tabLabel,
                                                color = FocusPalette.Cyan,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        settingsInfoTab?.let { startTab ->
                            FullPrivacyPolicyDialog(
                                initialTab = startTab,
                                onDismiss = { settingsInfoTab = null }
                            )
                        }
                    }

                    // 1-Tap Delete All Local Data / Reset App + Local AI Flag Log Reset
                        var flagCount by remember { mutableStateOf(AiContentFlagLog.getFlagCount(context)) }
                        Surface(
                            color = FocusPalette.Rose.copy(alpha = 0.06f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                     text = "Data Control & Reset",
                                    color = FocusPalette.Rose,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Erase all local chats, encrypted API keys, Google OAuth tokens, focus stats, routine tasks, alarms, and saved quiz mistakes in one tap. Export or Import a JSON backup (no API keys) any time.",
                                    color = FocusPalette.TextMuted,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showWipeAllDataDialog = true },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.65f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteForever,
                                            contentDescription = null,
                                            tint = FocusPalette.Rose,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            "Delete All Local Data",
                                            color = FocusPalette.Rose,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (flagCount > 0) {
                                        OutlinedButton(
                                            onClick = {
                                                AiContentFlagLog.clearAll(context)
                                                flagCount = 0
                                                Toast.makeText(context, "Cleared local AI flag log.", Toast.LENGTH_SHORT).show()
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, FocusPalette.BorderStrong)
                                        ) {
                                            Text(
                                                "Clear Flags ($flagCount)",
                                                color = FocusPalette.TextSecondary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }

                                // JSON backup (moved from the removed Appearance box — feature kept).
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (FocusSessionStore.isFocusScreenLocked(context)) {
                                                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                                FocusSessionStore.markAllowedExternalLaunch()
                                            }
                                            val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
                                            backupExportLauncher.launch("smart_focus_backup_$stamp.json")
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, FocusPalette.Border.copy(alpha = 0.65f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, tint = FocusPalette.TextSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Export JSON", color = FocusPalette.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (FocusSessionStore.isFocusScreenLocked(context)) {
                                                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                                                FocusSessionStore.markAllowedExternalLaunch()
                                            }
                                            backupImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, FocusPalette.BorderStrong),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Upload, contentDescription = null, tint = FocusPalette.TextPrimary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Import / Merge", color = FocusPalette.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                }

    if (showWipeAllDataDialog) {
        var confirmText by remember { mutableStateOf("") }
        var wiping by remember { mutableStateOf(false) }
        val ready = confirmText.trim().equals("DELETE", ignoreCase = true)

        AlertDialog(
            onDismissRequest = { if (!wiping) showWipeAllDataDialog = false },
            containerColor = FocusPalette.Surface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(21.dp))
                    Text(
                        "Delete All Local Data?",
                        color = FocusPalette.Rose,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "This permanently erases ALL Smart Focus AI data on this phone and resets the app:\n• All AI Tutor chats, attached photos, PDFs, diagrams & documents\n• All encrypted API keys & Google OAuth tokens (+ Keystore key)\n• Focus timer history, streaks & blocked attempt counters\n• Daily routine tasks & scheduled reminder alarms\n• Saved quiz mistakes, consent state & AI flag log\n\nFiles already saved to Downloads/ or Google Drive are NOT touched.",
                        color = FocusPalette.TextSecondary,
                        fontSize = 11.8.sp,
                        lineHeight = 16.5.sp
                    )
                    OutlinedTextField(
                        value = confirmText,
                        onValueChange = { confirmText = it.take(12) },
                        label = { Text("Type DELETE to confirm", fontSize = 11.5.sp) },
                        singleLine = true,
                        enabled = !wiping,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FocusPalette.Rose,
                            unfocusedBorderColor = FocusPalette.BorderStrong,
                            focusedTextColor = FocusPalette.TextPrimary,
                            unfocusedTextColor = FocusPalette.TextPrimary
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = ready && !wiping,
                    onClick = {
                        wiping = true
                        uiScope.launch {
                            vm.prepareForDataReset()
                            withContext(Dispatchers.IO) {
                                SmartFocusDataReset.wipeAllLocalData(context)
                            }
                            showWipeAllDataDialog = false
                            Toast.makeText(context, "All local data deleted. Restarting app…", Toast.LENGTH_SHORT).show()
                            SmartFocusDataReset.restartAppFresh(context)
                        }
                    }
                ) {
                    Text(
                        if (wiping) "Deleting…" else "Delete Everything",
                        color = if (ready && !wiping) FocusPalette.Rose else FocusPalette.TextMuted,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = !wiping, onClick = { showWipeAllDataDialog = false }) {
                    Text("Cancel", color = FocusPalette.TextMuted)
                }
            }
        )
    }

}

/**
 * Dedicated "Tools" bottom-nav tab: a single home for the Connectors & Cloud, My Memory, Manage
 * Syllabus, and AI Providers & Keys screens. These used to be 4 small icon buttons crammed into
 * the AI Tutor dashboard's header -- they now get full, legible cards on their own tab instead,
 * and tapping one opens the existing screen (unchanged) inside the AI Tutor tab.
 */
@Composable
fun ToolsHubPage(
    vm: AiTutorViewModel = viewModel(),
    onOpenAiTutorScreen: () -> Unit,
    usingNewUi: Boolean = false
) {
    val openScreen: (String) -> Unit = { target ->
        vm.cameFromToolsHub = true
        vm.clearStatusNotice()
        vm.tavilyStatusMessage = ""
        if (target == "connectors") vm.refreshConnectorState()
        vm.screen = target
        onOpenAiTutorScreen()
    }

    // The WHOLE Tools page -- header, feature cards and the full API-keys panel -- scrolls as
    // one continuous page (previously only the small keys panel at the bottom scrolled while
    // everything above it was frozen, which made the screen feel stuck/cut off). The panel is
    // now a plain Column (no nested LazyColumn), so there is exactly one vertical scroll
    // container here and nothing can fight it.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (usingNewUi) Color.Transparent else FocusPalette.Bg)
            .verticalScroll(rememberScrollState())
            .padding(top = 2.dp)
    ) {
        Text(
            text = "Tools & Settings",
            color = FocusPalette.TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.4).sp
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Connectors, memory, syllabus & your API keys -- all in one place",
            color = FocusPalette.TextMuted,
            fontSize = 12.5.sp
        )
        Spacer(Modifier.height(16.dp))

        // The biggest card on top, full-width and taller than the pair below it -- the other two
        // remaining cards sit together in a row directly underneath it.
        TutorFeatureCard(
            title = "Connectors & Cloud",
            subtitle = "Google Drive, Tavily & more",
            icon = Icons.Default.Extension,
            gradientColors = if (usingNewUi) listOf(FocusPalette.Card, FocusPalette.Card)
            else listOf(FocusPalette.CardSoft, FocusPalette.Surface),
            borderColor = FocusPalette.Border,
            iconBg = FocusPalette.Cyan,
            modifier = Modifier.fillMaxWidth(),
            cardHeight = 150.dp,
            onClick = { openScreen("connectors") }
        )

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TutorFeatureCard(
                title = "My Memory",
                subtitle = "What the AI remembers about you",
                icon = Icons.Default.Psychology,
                gradientColors = if (usingNewUi) listOf(FocusPalette.Card, FocusPalette.Card)
                else listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                borderColor = FocusPalette.Border,
                iconBg = FocusPalette.Violet,
                modifier = Modifier.weight(1f),
                onClick = { openScreen("memory") }
            )
            TutorFeatureCard(
                title = "Manage Syllabus",
                subtitle = "Upload, replace or remove chapters",
                icon = Icons.Default.CloudUpload,
                gradientColors = if (usingNewUi) listOf(FocusPalette.Card, FocusPalette.Card)
                else listOf(FocusPalette.CardSoft, FocusPalette.Surface),
                borderColor = FocusPalette.Border,
                iconBg = FocusPalette.Amber,
                modifier = Modifier.weight(1f),
                onClick = { openScreen("syllabus_manager") }
            )
        }

        Spacer(Modifier.height(22.dp))
        HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.5f))
        Spacer(Modifier.height(14.dp))

        Text(
            text = "AI Providers & Keys",
            color = FocusPalette.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Add or manage your API keys below -- no separate screen needed anymore",
            color = FocusPalette.TextMuted,
            fontSize = 12.5.sp
        )
        Spacer(Modifier.height(10.dp))

        // The full former "AI Providers & Keys" screen, now permanently inlined here instead of
        // behind its own box/screen -- includes the "add a new API key" flow at the very end.
        AiProviderKeysPanel(
            vm = vm,
            accent = FocusPalette.Violet,
            onOpenConnectors = { openScreen("connectors") },
            panelModifier = Modifier.fillMaxWidth()
        )
    }
}
