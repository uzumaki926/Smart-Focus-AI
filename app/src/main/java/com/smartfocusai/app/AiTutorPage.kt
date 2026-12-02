package com.smartfocusai.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext

private data class GuruChatMessage(
    val text: String,
    val isUser: Boolean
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

private val GuruBlack = Color(0xFF080A0F)
private val GuruSurface = Color(0xFF151922)
private val GuruCard = Color(0xFF1B2230)
private val GuruText = Color(0xFFF4F5F7)
private val GuruMuted = Color(0xFF9AA4B2)
private val GuruSuccess = Color(0xFF75D69A)
private val GuruError = Color(0xFFFF9999)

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
            if (providerKeys.values.none { it.isNotBlank() }) "settings"
            else if (userName.isBlank()) "name"
            else "chat"
        )
    }

    var nameInput by remember { mutableStateOf("") }
    var messageInput by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }

    // Hamburger menu और उसके अंदर chat list.
    var showMenu by remember { mutableStateOf(false) }
    var showChatList by remember { mutableStateOf(true) }

    var showProviderMenu by remember { mutableStateOf(false) }
    var showApiKeys by remember { mutableStateOf(false) }
    var editingMessageIndex by remember { mutableStateOf<Int?>(null) }

    // API Add दबाने पर provider setup cards खोलने के लिए।
    var expandAllProviders by remember { mutableStateOf(false) }

    val providerTestResults = remember {
        mutableStateMapOf<String, String>()
    }

    val providerTesting = remember {
        mutableStateMapOf<String, Boolean>()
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

    LaunchedEffect(
        currentChatId,
        currentChat?.messages?.size,
        loading,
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

    fun createNewChat() {
        currentChatId = ""
        messageInput = ""
        editingMessageIndex = null
        statusMessage = ""
        showMenu = false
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

        val url = if (provider.id == "custom") {
            customUrl.trim()
        } else {
            ""
        }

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

    fun sendMessage(editingIndex: Int? = null) {
        val question = messageInput.trim()
        if (question.isEmpty() || loading) return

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
            val cleanTitle = question
                .replace("\n", " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(32)
                .ifBlank { "Untitled" }

            chat = GuruChat(
                id = System.currentTimeMillis().toString(),
                title = cleanTitle,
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

        val updatedMessages = baseMessages + GuruChatMessage(
            text = question,
            isUser = true
        )

        val updatedChat = chat.copy(
            title = if (editingIndex == 0 || chat.messages.isEmpty()) {
                question
                    .replace("\n", " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(32)
                    .ifBlank { "Untitled" }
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

        // ऊपर का compact header.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(GuruSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (screen == "settings") {
                IconButton(
                    onClick = {
                        screen = if (userName.isBlank()) "name" else "chat"
                        showMenu = false
                        statusMessage = ""
                    }
                ) {
                    Icon(
                        Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = GuruText
                    )
                }
            } else if (screen == "chat" && userName.isNotBlank()) {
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
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (screen) {
                        "settings" -> "AI Settings"
                        "name" -> "स्वागत है"
                        else -> "AI Guru Ji"
                    },
                    color = GuruText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    if (userName.isNotBlank()) {
                        "आपसे बात कर रहे हैं, $userName"
                    } else {
                        "आपका AI साथी"
                    },
                    color = GuruMuted,
                    fontSize = 11.sp
                )
            }

            if (screen == "chat" && userName.isNotBlank()) {
                IconButton(onClick = { createNewChat() }) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "New Chat",
                        tint = accent
                    )
                }
            }
        }

        when {
            screen == "settings" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(
                            "Connect Your AI",
                            color = GuruText,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(5.dp))

                        Text(
                            "Google, OpenAI, Groq और OpenRouter में से कोई भी जोड़ें। अपना Custom API भी जोड़ सकते हैं।",
                            color = GuruMuted,
                            fontSize = 13.sp
                        )
                    }

                    items(allProviders, key = { it.id }) { provider ->
                        var expanded by remember(
                            provider.id,
                            expandAllProviders
                        ) {
                            mutableStateOf(
                                expandAllProviders ||
                                    providerKeys[provider.id].isNullOrBlank()
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    GuruSurface,
                                    RoundedCornerShape(15.dp)
                                )
                                .padding(13.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            val testResult =
                                providerTestResults[provider.id]

                            if (!testResult.isNullOrBlank()) {
                                Text(
                                    testResult,
                                    color = when {
                                        testResult.contains("Successful") ||
                                            testResult.contains("सेव") ->
                                            GuruSuccess

                                        testResult.contains("टेस्ट हो रहा") ->
                                            accent

                                        else -> GuruError
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        provider.name,
                                        color = GuruText,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Text(
                                        if (providerKeys[provider.id].isNullOrBlank()) {
                                            "अभी कनेक्ट नहीं है"
                                        } else {
                                            "API Key सेव है"
                                        },
                                        color = if (
                                            providerKeys[provider.id].isNullOrBlank()
                                        ) GuruMuted else GuruSuccess,
                                        fontSize = 11.sp
                                    )
                                }

                                TextButton(
                                    onClick = {
                                        expanded = !expanded
                                    }
                                ) {
                                    Text(
                                        if (expanded) "बंद करें" else "सेटअप",
                                        color = accent
                                    )
                                }
                            }

                            if (!providerKeys[provider.id].isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected =
                                            selectedProviderId == provider.id,
                                        onClick = {
                                            selectedProviderId = provider.id
                                            saveAllProviderConfigs()
                                        },
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = accent
                                        )
                                    )

                                    Text(
                                        "इस AI को इस्तेमाल करें",
                                        color = GuruText,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            if (expanded) {
                                if (provider.id == "custom") {
                                    OutlinedTextField(
                                        value = customName,
                                        onValueChange = {
                                            customName = it
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = {
                                            Text("Custom Provider Name")
                                        },
                                        singleLine = true,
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
                                    placeholder = {
                                        Text("अपनी API Key डालें")
                                    },
                                    singleLine = true,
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
                                    placeholder = {
                                        Text("Model ID डालें")
                                    },
                                    singleLine = true,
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
                                            Text(
                                                "https://example.com/v1/chat/completions"
                                            )
                                        },
                                        singleLine = true,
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
                                        "API Key बनाने के लिए यहाँ टैप करें",
                                        color = accent,
                                        fontSize = 12.sp,
                                        modifier = Modifier.clickable {
                                            openProviderWebsite(provider)
                                        }
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            saveProvider(provider)
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent
                                        )
                                    ) {
                                        Text("Save")
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            testProvider(provider)
                                        },
                                        modifier = Modifier.weight(1f),
                                        enabled =
                                            providerTesting[provider.id] != true
                                    ) {
                                        Text(
                                            if (providerTesting[provider.id] == true) {
                                                "Testing..."
                                            } else {
                                                "Test"
                                            }
                                        )
                                    }
                                }

                                if (!providerKeys[provider.id].isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            deleteProvider(provider)
                                            expanded = false
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor =
                                                Color(0xFFFF7777)
                                        )
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = null
                                        )

                                        Spacer(Modifier.width(5.dp))
                                        Text("इस API को हटाएँ")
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

                                val firstAvailable =
                                    allProviders.firstOrNull {
                                        !providerKeys[it.id].isNullOrBlank()
                                    }

                                if (firstAvailable == null) {
                                    statusMessage =
                                        "कम से कम एक API Key जोड़ें और Save करें।"
                                } else {
                                    if (
                                        providerKeys[selectedProviderId].isNullOrBlank()
                                    ) {
                                        selectedProviderId =
                                            firstAvailable.id
                                        saveAllProviderConfigs()
                                    }

                                    expandAllProviders = false
                                    screen =
                                        if (userName.isBlank()) "name" else "chat"
                                    statusMessage = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent
                            )
                        ) {
                            Text("Continue to AI Guru Ji")
                        }

                        Spacer(Modifier.height(12.dp))

                        Text(
                            "API Key आपके फोन की ऐप सेटिंग्स में सेव होती है। इसे किसी के साथ साझा न करें। API इस्तेमाल करने पर संबंधित Provider के नियम और शुल्क लागू हो सकते हैं।",
                            color = GuruMuted,
                            fontSize = 11.sp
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
                                screen = "chat"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent
                        )
                    ) {
                        Text("बात शुरू करें")
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {

                    // Hamburger खोलने पर तीन विकल्प और chats दिखेंगी।
                    if (showMenu) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GuruSurface)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.spacedBy(6.dp)
                            ) {
                                MenuAction(
                                    text = "History",
                                    selected = showChatList,
                                    accent = accent,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    showChatList = !showChatList
                                }

                                MenuAction(
                                    text = "API जोड़ें",
                                    selected = false,
                                    accent = accent,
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
                                    accent = accent,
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
                                        verticalArrangement =
                                            Arrangement.spacedBy(5.dp)
                                    ) {
                                        items(
                                            chats,
                                            key = { it.id }
                                        ) { chat ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(
                                                        if (currentChatId == chat.id) {
                                                            GuruCard
                                                        } else {
                                                            GuruBlack
                                                        },
                                                        RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable {
                                                        currentChatId = chat.id
                                                        editingMessageIndex = null
                                                        messageInput = ""
                                                        showMenu = false
                                                        screen = "chat"
                                                        statusMessage = ""
                                                    }
                                                    .padding(
                                                        start = 11.dp,
                                                        top = 7.dp,
                                                        bottom = 7.dp,
                                                        end = 4.dp
                                                    ),
                                                verticalAlignment =
                                                    Alignment.CenterVertically
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text(
                                                        chat.title.ifBlank {
                                                            "Untitled"
                                                        },
                                                        color = GuruText,
                                                        fontSize = 13.sp,
                                                        maxLines = 1,
                                                        fontWeight =
                                                            FontWeight.Medium
                                                    )

                                                    Text(
                                                        "${chat.messages.size} संदेश",
                                                        color = GuruMuted,
                                                        fontSize = 10.sp
                                                    )
                                                }

                                                IconButton(
                                                    onClick = {
                                                        deleteChat(chat.id)
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Delete,
                                                        contentDescription =
                                                            "Delete Chat",
                                                        tint =
                                                            Color(0xFFFF7777),
                                                        modifier =
                                                            Modifier.size(17.dp)
                                                    )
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
                                .padding(
                                    horizontal = 12.dp,
                                    vertical = 7.dp
                                )
                        ) {
                            Surface(
                                color = GuruCard,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.clickable {
                                    showProviderMenu = true
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = 14.dp,
                                        vertical = 8.dp
                                    ),
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Text(
                                        "AI: ${activeProvider.name}",
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    Text(
                                        "  ▼",
                                        color = GuruMuted,
                                        fontSize = 10.sp
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showProviderMenu,
                                onDismissRequest = {
                                    showProviderMenu = false
                                }
                            ) {
                                availableProviders.forEach { provider ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(provider.name)
                                        },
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
                        verticalArrangement =
                            Arrangement.spacedBy(14.dp),
                        contentPadding =
                            PaddingValues(vertical = 16.dp)
                    ) {
                        if (currentChat == null ||
                            currentChat.messages.isEmpty()
                        ) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(22.dp),
                                    horizontalAlignment =
                                        Alignment.CenterHorizontally
                                ) {
                                    Spacer(Modifier.height(70.dp))

                                    Text(
                                        "🙏",
                                        fontSize = 42.sp
                                    )

                                    Spacer(Modifier.height(12.dp))

                                    Text(
                                        "नमस्ते $userName!",
                                        color = GuruText,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Text(
                                        "मैं AI Guru Ji हूँ। आज मैं आपकी क्या मदद कर सकता हूँ?",
                                        color = GuruMuted,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                currentChat.messages,
                                key = { index, _ ->
                                    "${currentChat.id}_$index"
                                }
                            ) { index, message ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement =
                                        if (message.isUser) {
                                            Arrangement.End
                                        } else {
                                            Arrangement.Start
                                        },
                                    verticalAlignment =
                                        Alignment.Top
                                ) {
                                    if (!message.isUser) {
                                        Surface(
                                            modifier = Modifier.size(34.dp),
                                            shape = CircleShape,
                                            color = GuruCard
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
                                        horizontalAlignment =
                                            if (message.isUser) {
                                                Alignment.End
                                            } else {
                                                Alignment.Start
                                            }
                                    ) {
                                        Surface(
                                            color = if (message.isUser) {
                                                accent.copy(alpha = 0.22f)
                                            } else {
                                                GuruSurface
                                            },
                                            shape =
                                                RoundedCornerShape(16.dp),
                                            modifier = Modifier.widthIn(
                                                max = 290.dp
                                            )
                                        ) {
                                            Text(
                                                text = message.text,
                                                color = GuruText,
                                                fontSize = 14.sp,
                                                modifier = Modifier.padding(13.dp)
                                            )
                                        }

                                        if (message.isUser) {
                                            TextButton(
                                                onClick = {
                                                    if (!loading) {
                                                        editingMessageIndex = index
                                                        messageInput = message.text
                                                    }
                                                },
                                                enabled = !loading
                                            ) {
                                                Icon(
                                                    Icons.Default.Edit,
                                                    contentDescription = null,
                                                    tint = accent,
                                                    modifier =
                                                        Modifier.size(14.dp)
                                                )

                                                Spacer(Modifier.width(4.dp))

                                                Text(
                                                    "Edit",
                                                    color = accent,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (loading) {
                            item {
                                Text(
                                    "AI Guru Ji जवाब तैयार कर रहे हैं...",
                                    color = GuruMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    if (statusMessage.isNotBlank()) {
                        Text(
                            statusMessage,
                            color = GuruError,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(
                                horizontal = 14.dp,
                                vertical = 5.dp
                            )
                        )
                    }

                    if (editingMessageIndex != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GuruCard)
                                .padding(
                                    horizontal = 12.dp,
                                    vertical = 4.dp
                                ),
                            verticalAlignment =
                                Alignment.CenterVertically
                        ) {
                            Text(
                                "मैसेज Edit कर रहे हैं",
                                color = accent,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )

                            TextButton(
                                onClick = {
                                    editingMessageIndex = null
                                    messageInput = ""
                                }
                            ) {
                                Text(
                                    "Cancel",
                                    color = GuruMuted
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GuruSurface)
                            .padding(10.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        OutlinedTextField(
                            value = messageInput,
                            onValueChange = {
                                messageInput = it
                            },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text("अपना सवाल लिखें...")
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    sendMessage(editingMessageIndex)
                                }
                            ),
                            colors = guruTextFieldColors()
                        )

                        Spacer(Modifier.width(8.dp))

                        IconButton(
                            onClick = {
                                sendMessage(editingMessageIndex)
                            },
                            enabled =
                                !loading && messageInput.isNotBlank(),
                            modifier = Modifier
                                .size(48.dp)
                                .background(accent, CircleShape)
                        ) {
                            Icon(
                                Icons.Default.Send,
                                contentDescription = "Send",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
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
        color = if (selected) {
            accent.copy(alpha = 0.18f)
        } else {
            GuruCard
        },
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
            val messageArray =
                obj.optJSONArray("messages") ?: JSONArray()

            val messages = mutableListOf<GuruChatMessage>()

            for (j in 0 until messageArray.length()) {
                val msg = messageArray.getJSONObject(j)

                messages.add(
                    GuruChatMessage(
                        text = msg.optString("text"),
                        isUser = msg.optBoolean("isUser")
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

        if (cleanKey.isBlank()) {
            throw Exception("API Key खाली है।")
        }

        if (model.isBlank()) {
            throw Exception("Model ID खाली है।")
        }

        val isGemini = providerId == "gemini"

        val requestUrl = when (providerId) {
            "gemini" -> {
                val encodedKey =
                    URLEncoder.encode(cleanKey, "UTF-8")
                val encodedModel =
                    URLEncoder.encode(model, "UTF-8")

                "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent?key=$encodedKey"
            }

            "openai" ->
                "https://api.openai.com/v1/chat/completions"

            "groq" ->
                "https://api.groq.com/openai/v1/chat/completions"

            "openrouter" ->
                "https://openrouter.ai/api/v1/chat/completions"

            "custom" -> {
                if (customApiUrl.isBlank()) {
                    throw Exception("Custom API URL खाली है।")
                }
                customApiUrl.trim()
            }

            else -> throw Exception(
                "यह AI Provider उपलब्ध नहीं है।"
            )
        }

        connection =
            URL(requestUrl).openConnection() as HttpURLConnection

        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 60000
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

                connection.setRequestProperty(
                    "X-Title",
                    "Smart Focus AI"
                )
            }
        }

        val systemPrompt =
            "तुम AI Guru Ji हो। उपयोगकर्ता का नाम $userName है। " +
            "उसे सरल, स्पष्ट और उपयोगी हिंदी या उसकी भाषा में जवाब दो। " +
            "जवाब को साफ और पढ़ने में आसान रखो। " +
            "बिना जरूरत special characters, सजावटी चिन्ह, emojis या बार-बार के symbols का इस्तेमाल मत करो। " +
            "Heading की जरूरत हो तो सामान्य शब्दों के साथ colon (:) लगाकर लिखो। " +
            "सूची जरूरी हो तो साधारण dash (-) या सामान्य numbering का इस्तेमाल करो। " +
            "बिना जरूरत **, ###, अजीब brackets या कई तरह के चिन्ह एक साथ मत लगाओ। " +
            "जहाँ गणित, code या वैज्ञानिक notation जरूरी हो, वहाँ सही notation बनाए रखो। " +
            "छोटे और स्पष्ट paragraphs में जवाब दो। " +
            "बातचीत के पिछले संदेशों का ध्यान रखो।"

        val request = if (isGemini) {
            val contents = JSONArray()

            messages.takeLast(24).forEach { message ->
                contents.put(
                    JSONObject()
                        .put(
                            "role",
                            if (message.isUser) "user" else "model"
                        )
                        .put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put("text", message.text)
                            )
                        )
                )
            }

            JSONObject()
                .put("contents", contents)
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put(
                                "text",
                                systemPrompt
                            )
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

            messages.takeLast(24).forEach { message ->
                apiMessages.put(
                    JSONObject()
                        .put(
                            "role",
                            if (message.isUser) "user" else "assistant"
                        )
                        .put("content", message.text)
                )
            }

            JSONObject()
                .put("model", model)
                .put("messages", apiMessages)
                .put("temperature", 0.7)
        }

        connection.outputStream.use {
            it.write(
                request.toString().toByteArray(Charsets.UTF_8)
            )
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

            throw Exception(
                "HTTP $responseCode: $errorMessage"
            )
        }

        val response = JSONObject(responseText)

        val answer = if (isGemini) {
            val candidates =
                response.optJSONArray("candidates")
                    ?: throw Exception(
                        "Gemini से कोई जवाब नहीं मिला।"
                    )

            if (candidates.length() == 0) {
                throw Exception("Gemini ने खाली जवाब दिया।")
            }

            val parts = candidates
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")

            buildString {
                for (i in 0 until parts.length()) {
                    append(
                        parts.getJSONObject(i).optString("text", "")
                    )
                }
            }.trim()
        } else {
            val choices =
                response.optJSONArray("choices")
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
                            append(
                                part?.optString("text", "").orEmpty()
                            )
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
