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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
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

private const val GURU_PREFS = "smart_focus_ai_tutor"
private const val GURU_CHATS_KEY = "saved_chats"
private const val GURU_NAME_KEY = "user_name"
private const val GURU_API_KEY = "gemini_api_key"

private const val GEMINI_API_URL =
    "https://aistudio.google.com/app/apikey"

private val GuruBlack = Color(0xFF080A0F)
private val GuruSurface = Color(0xFF151922)
private val GuruCard = Color(0xFF1B2230)
private val GuruText = Color(0xFFF4F5F7)
private val GuruMuted = Color(0xFF9AA4B2)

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

    var apiKey by remember {
        mutableStateOf(prefs.getString(GURU_API_KEY, "").orEmpty())
    }

    var chats by remember {
        mutableStateOf(
            loadGuruChats(prefs.getString(GURU_CHATS_KEY, "[]"))
        )
    }

    var currentChatId by remember {
        mutableStateOf(chats.firstOrNull()?.id ?: "")
    }

    // पहली बार API Key नहीं है तो सबसे पहले API Setup खुलेगा।
    var screen by remember {
        mutableStateOf(
            if (apiKey.isBlank()) "api_setup" else "chat"
        )
    }

    var nameInput by remember { mutableStateOf("") }
    var messageInput by remember { mutableStateOf("") }
    var apiInput by remember { mutableStateOf(apiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var testingApi by remember { mutableStateOf(false) }
    var apiTestSuccessful by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }

    val currentChat = chats.firstOrNull {
        it.id == currentChatId
    }

    fun saveChats(updated: List<GuruChat>) {
        chats = updated
        prefs.edit()
            .putString(GURU_CHATS_KEY, saveGuruChats(updated))
            .apply()
    }

    fun createNewChat() {
        val newChat = GuruChat(
            id = System.currentTimeMillis().toString(),
            title = "नई चैट",
            updatedAt = System.currentTimeMillis(),
            messages = emptyList()
        )

        saveChats(listOf(newChat) + chats)
        currentChatId = newChat.id
        messageInput = ""
        statusMessage = ""
        screen = "chat"
    }

    fun deleteChat(chatId: String) {
        val updated = chats.filterNot {
            it.id == chatId
        }

        saveChats(updated)

        if (currentChatId == chatId) {
            currentChatId = updated.firstOrNull()?.id ?: ""
        }
    }

    fun saveApiAndContinue() {
        val key = apiInput.trim()

        if (key.isEmpty()) {
            statusMessage = "पहले API Key डालें।"
            return
        }

        if (!apiTestSuccessful) {
            statusMessage = "पहले API Connection Test सफल करें।"
            return
        }

        apiKey = key

        prefs.edit()
            .putString(GURU_API_KEY, key)
            .apply()

        statusMessage = ""

        screen = if (userName.isBlank()) {
            "name"
        } else {
            "chat"
        }
    }

    fun testApiConnection() {
        val key = apiInput.trim()

        if (key.isEmpty()) {
            statusMessage = "पहले API Key डालें।"
            return
        }

        testingApi = true
        apiTestSuccessful = false
        statusMessage = "कनेक्शन टेस्ट हो रहा है..."

        thread {
            val result = requestGemini(
                apiKey = key,
                userName = userName.ifBlank { "User" },
                messages = listOf(
                    GuruChatMessage(
                        text = "Reply only with: Connection successful",
                        isUser = true
                    )
                ),
                useGoogleSearch = false
            )

            Handler(Looper.getMainLooper()).post {
                testingApi = false

                if (result.isSuccess) {
                    apiTestSuccessful = true
                    statusMessage = "कनेक्शन सफल! अब Save & Continue दबाएँ।"
                } else {
                    apiTestSuccessful = false
                    statusMessage =
                        "कनेक्शन असफल: ${result.exceptionOrNull()?.message}"
                }
            }
        }
    }

    fun sendMessage() {
        val question = messageInput.trim()

        if (question.isEmpty() || loading) return

        if (apiKey.isBlank()) {
            statusMessage = "पहले API Key जोड़ें।"
            screen = "api_setup"
            return
        }

        var chat = chats.firstOrNull {
            it.id == currentChatId
        }

        if (chat == null) {
            chat = GuruChat(
                id = System.currentTimeMillis().toString(),
                title = question.take(32),
                updatedAt = System.currentTimeMillis(),
                messages = emptyList()
            )
            currentChatId = chat.id
        }

        val updatedMessages = chat.messages + GuruChatMessage(
            text = question,
            isUser = true
        )

        val updatedChat = chat.copy(
            title = if (chat.messages.isEmpty()) {
                question.take(32)
            } else {
                chat.title
            },
            updatedAt = System.currentTimeMillis(),
            messages = updatedMessages
        )

        val updatedChats = listOf(updatedChat) +
            chats.filterNot {
                it.id == updatedChat.id
            }

        saveChats(updatedChats)

        val selectedChatId = updatedChat.id
        val keyForRequest = apiKey
        val conversation = updatedMessages

        messageInput = ""
        loading = true
        statusMessage = ""

        thread {
            val result = requestGemini(
                apiKey = keyForRequest,
                userName = userName,
                messages = conversation,
                useGoogleSearch = true
            )

            Handler(Looper.getMainLooper()).post {
                val latestChat = chats.firstOrNull {
                    it.id == selectedChatId
                }

                if (latestChat != null) {
                    val answer = result.getOrElse {
                        "माफ़ कीजिए, जवाब प्राप्त नहीं हो पाया।\n\nकारण: ${it.message}"
                    }

                    val finalChat = latestChat.copy(
                        updatedAt = System.currentTimeMillis(),
                        messages = latestChat.messages + GuruChatMessage(
                            text = answer,
                            isUser = false
                        )
                    )

                    saveChats(
                        listOf(finalChat) +
                            chats.filterNot {
                                it.id == selectedChatId
                            }
                    )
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(GuruSurface)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (screen == "settings" || screen == "history") {
                IconButton(
                    onClick = {
                        screen = "chat"
                        statusMessage = ""
                    }
                ) {
                    Icon(
                        Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = GuruText
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = when (screen) {
                        "history" -> "पुरानी चैट"
                        "settings" -> "AI Settings"
                        "name" -> "स्वागत है"
                        "api_setup" -> "Connect Your AI"
                        else -> "AI Guru Ji"
                    },
                    color = GuruText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = if (userName.isNotBlank()) {
                        "आपसे बात कर रहे हैं, $userName"
                    } else {
                        "आपका AI साथी"
                    },
                    color = GuruMuted,
                    fontSize = 11.sp
                )
            }

            if (screen == "chat" && userName.isNotBlank()) {
                IconButton(
                    onClick = {
                        screen = "history"
                    }
                ) {
                    Icon(
                        Icons.Default.History,
                        contentDescription = "Chat History",
                        tint = GuruText
                    )
                }

                IconButton(
                    onClick = {
                        apiInput = apiKey
                        apiTestSuccessful = false
                        statusMessage = ""
                        screen = "settings"
                    }
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = GuruText
                    )
                }

                IconButton(
                    onClick = {
                        createNewChat()
                    }
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "New Chat",
                        tint = accent
                    )
                }
            }
        }

        when {
            // पहली बार API Key जोड़ने वाली स्क्रीन
            screen == "api_setup" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    item {
                        Spacer(Modifier.height(20.dp))

                        Icon(
                            Icons.Default.Key,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(52.dp)
                        )

                        Spacer(Modifier.height(14.dp))

                        Text(
                            "Connect Your AI",
                            color = GuruText,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(8.dp))

                        Text(
                            "AI Guru Ji शुरू करने के लिए पहले अपनी Gemini API Key बनाएँ।",
                            color = GuruMuted,
                            fontSize = 14.sp
                        )
                    }

                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(GEMINI_API_URL)
                                        )
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        statusMessage =
                                            "वेबसाइट नहीं खुल पाई। Chrome में Google AI Studio खोलें।"
                                    }
                                },
                            color = GuruCard,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(17.dp)
                            ) {
                                Text(
                                    "Create your API",
                                    color = accent,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                Spacer(Modifier.height(6.dp))

                                Text(
                                    "यहाँ टैप करके Google AI Studio खोलें और अपनी API Key बनाएँ।",
                                    color = GuruMuted,
                                    fontSize = 13.sp
                                )

                                Spacer(Modifier.height(8.dp))

                                Text(
                                    "Google AI Studio  ↗",
                                    color = accent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = apiInput,
                            onValueChange = {
                                apiInput = it
                                apiTestSuccessful = false
                                statusMessage = ""
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text("Gemini API Key")
                            },
                            placeholder = {
                                Text("अपनी API Key यहाँ पेस्ट करें")
                            },
                            singleLine = true,
                            visualTransformation = if (showApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        showApiKey = !showApiKey
                                    }
                                ) {
                                    Icon(
                                        if (showApiKey) {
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
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                testApiConnection()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !testingApi
                        ) {
                            Text(
                                if (testingApi) {
                                    "Testing Connection..."
                                } else {
                                    "Test API Connection"
                                }
                            )
                        }
                    }

                    item {
                        Button(
                            onClick = {
                                saveApiAndContinue()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = apiTestSuccessful && apiInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent
                            )
                        ) {
                            Text("Save & Continue")
                        }
                    }

                    if (statusMessage.isNotBlank()) {
                        item {
                            Text(
                                statusMessage,
                                color = if (apiTestSuccessful) {
                                    Color(0xFF65D69A)
                                } else {
                                    Color(0xFFFF9A9A)
                                },
                                fontSize = 13.sp
                            )
                        }
                    }

                    item {
                        Text(
                            "Never share your API key anywhere or with anyone.",
                            color = GuruMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            userName.isBlank() -> {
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
                        onValueChange = {
                            nameInput = it
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text("आपका नाम")
                        },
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

            screen == "settings" -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Text(
                            "Gemini API",
                            color = GuruText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            "अपनी API Key यहाँ जोड़ें या बदलें।",
                            color = GuruMuted,
                            fontSize = 13.sp
                        )
                    }

                    item {
                        Text(
                            "Create your API",
                            color = accent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                try {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(GEMINI_API_URL)
                                        )
                                    )
                                } catch (_: Exception) {
                                    statusMessage =
                                        "ब्राउज़र में Google AI Studio खोलें।"
                                }
                            }
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = apiInput,
                            onValueChange = {
                                apiInput = it
                                apiTestSuccessful = false
                                statusMessage = ""
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text("Gemini API Key")
                            },
                            placeholder = {
                                Text("अपनी API Key डालें")
                            },
                            singleLine = true,
                            visualTransformation = if (showApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        showApiKey = !showApiKey
                                    }
                                ) {
                                    Icon(
                                        if (showApiKey) {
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
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                testApiConnection()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !testingApi
                        ) {
                            Text(
                                if (testingApi) {
                                    "टेस्ट हो रहा है..."
                                } else {
                                    "Test API Connection"
                                }
                            )
                        }
                    }

                    item {
                        Button(
                            onClick = {
                                saveApiAndContinue()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = apiTestSuccessful && apiInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent
                            )
                        ) {
                            Text("API Key सेव / बदलें")
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                apiKey = ""
                                apiInput = ""
                                apiTestSuccessful = false

                                prefs.edit()
                                    .remove(GURU_API_KEY)
                                    .apply()

                                statusMessage = ""
                                screen = "api_setup"
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Color(0xFFFF7777)
                            )
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("API Key हटाएँ")
                        }
                    }

                    if (statusMessage.isNotBlank()) {
                        item {
                            Text(
                                statusMessage,
                                color = if (
                                    statusMessage.contains("सफल") ||
                                    statusMessage.contains("सुरक्षित")
                                ) {
                                    Color(0xFF65D69A)
                                } else {
                                    Color(0xFFFF9A9A)
                                },
                                fontSize = 13.sp
                            )
                        }
                    }

                    item {
                        Spacer(Modifier.height(8.dp))

                        Text(
                            "Never share your API key anywhere or with anyone.",
                            color = GuruMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            screen == "history" -> {
                if (chats.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "अभी कोई पुरानी चैट नहीं है।",
                            color = GuruMuted
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        items(
                            chats,
                            key = { it.id }
                        ) { chat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        GuruSurface,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        currentChatId = chat.id
                                        screen = "chat"
                                        statusMessage = ""
                                    }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        chat.title,
                                        color = GuruText,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )

                                    Text(
                                        "${chat.messages.size} संदेश",
                                        color = GuruMuted,
                                        fontSize = 11.sp
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        deleteChat(chat.id)
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete Chat",
                                        tint = Color(0xFFFF7777)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (
                        currentChat == null ||
                        currentChat.messages.isEmpty()
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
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
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(vertical = 16.dp)
                        ) {
                            items(currentChat.messages) { message ->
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

                                    Surface(
                                        color = if (message.isUser) {
                                            accent.copy(alpha = 0.22f)
                                        } else {
                                            GuruSurface
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.widthIn(max = 290.dp)
                                    ) {
                                        Text(
                                            text = message.text,
                                            color = GuruText,
                                            fontSize = 14.sp,
                                            modifier = Modifier.padding(13.dp)
                                        )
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
                    }

                    if (statusMessage.isNotBlank()) {
                        Text(
                            statusMessage,
                            color = Color(0xFFFF9999),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(
                                horizontal = 14.dp,
                                vertical = 4.dp
                            )
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GuruSurface)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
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
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    sendMessage()
                                }
                            ),
                            colors = guruTextFieldColors()
                        )

                        Spacer(Modifier.width(8.dp))

                        IconButton(
                            onClick = {
                                sendMessage()
                            },
                            enabled = !loading && messageInput.isNotBlank(),
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    accent,
                                    CircleShape
                                )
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
                    title = obj.optString("title", "नई चैट"),
                    updatedAt = obj.optLong("updatedAt"),
                    messages = messages
                )
            )
        }

        result.sortedByDescending {
            it.updatedAt
        }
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

private fun requestGemini(
    apiKey: String,
    userName: String,
    messages: List<GuruChatMessage>,
    useGoogleSearch: Boolean
): Result<String> {
    return try {
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")

        val url = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=$encodedKey"
        )

        val connection = url.openConnection() as HttpURLConnection

        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 60000
        connection.doOutput = true

        connection.setRequestProperty(
            "Content-Type",
            "application/json; charset=UTF-8"
        )

        val contents = JSONArray()

        messages.takeLast(24).forEach { message ->
            val parts = JSONArray().put(
                JSONObject().put("text", message.text)
            )

            contents.put(
                JSONObject()
                    .put(
                        "role",
                        if (message.isUser) "user" else "model"
                    )
                    .put("parts", parts)
            )
        }

        val request = JSONObject()
            .put("contents", contents)
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "text",
                            "तुम AI Guru Ji हो। उपयोगकर्ता का नाम $userName है। " +
                                "उसे सरल, स्पष्ट और उपयोगी हिंदी या उसकी भाषा में जवाब दो। " +
                                "बातचीत के पिछले संदेशों का ध्यान रखो। " +
                                "जहाँ ज़रूरी हो, सही और ताज़ा जानकारी देने की कोशिश करो।"
                        )
                    )
                )
            )

        if (useGoogleSearch) {
            request.put(
                "tools",
                JSONArray().put(
                    JSONObject().put(
                        "google_search",
                        JSONObject()
                    )
                )
            )
        }

        connection.outputStream.use {
            it.write(
                request.toString().toByteArray(Charsets.UTF_8)
            )
        }

        val responseCode = connection.responseCode

        val responseText = if (responseCode in 200..299) {
            connection.inputStream.bufferedReader().use {
                it.readText()
            }
        } else {
            connection.errorStream
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: "HTTP Error $responseCode"
        }

        connection.disconnect()

        if (responseCode !in 200..299) {
            val errorMessage = try {
                JSONObject(responseText)
                    .optJSONObject("error")
                    ?.optString("message")
                    ?: responseText
            } catch (_: Exception) {
                responseText
            }

            throw Exception(
                "HTTP $responseCode: $errorMessage"
            )
        }

        val response = JSONObject(responseText)

        val candidates = response.optJSONArray("candidates")
            ?: throw Exception("AI से कोई जवाब नहीं मिला।")

        if (candidates.length() == 0) {
            throw Exception("AI ने खाली जवाब दिया।")
        }

        val parts = candidates
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")

        val answer = buildString {
            for (i in 0 until parts.length()) {
                append(
                    parts.getJSONObject(i).optString("text", "")
                )
            }
        }.trim()

        if (answer.isBlank()) {
            throw Exception("AI का जवाब खाली है।")
        }

        Result.success(answer)

    } catch (e: Exception) {
        Result.failure(e)
    }
}
