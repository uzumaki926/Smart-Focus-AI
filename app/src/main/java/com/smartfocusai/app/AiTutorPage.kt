package com.smartfocusai.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class GuruMessage(
    val message: String,
    val isUser: Boolean
)

@Composable
fun AiTutorPage(accent: Color) {

    val context = LocalContext.current

    val prefs = remember {
        context.getSharedPreferences(
            "ai_guru_preferences",
            Context.MODE_PRIVATE
        )
    }

    var userName by remember {
        mutableStateOf(
            prefs.getString("user_name", null) ?: ""
        )
    }

    var inputText by remember {
        mutableStateOf("")
    }

    val messages = remember {
        mutableStateListOf<GuruMessage>()
    }

    LaunchedEffect(userName) {
        messages.clear()

        if (userName.isBlank()) {
            messages.add(
                GuruMessage(
                    "Namaste bachhe! Main AI Guru Ji hoon. ❤️\n\nBachhe, tera kya naam hai?",
                    false
                )
            )
        } else {
            messages.add(
                GuruMessage(
                    "Namaste $userName! ❤️\n\nMain AI Guru Ji hoon. Tumhara swagat hai!",
                    false
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF080A0F))
    ) {

        // Header

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Color(0xFF151922),
                    RoundedCornerShape(18.dp)
                )
                .padding(16.dp)
        ) {
            Text(
                "AI GURU JI",
                color = accent,
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                "Tumhara personal AI assistant",
                color = Color.LightGray,
                fontSize = 12.sp
            )

            if (userName.isNotBlank()) {
                Text(
                    "Namaste, $userName! 🙏",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Chat messages

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(messages) { item ->

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (item.isUser) {
                        Arrangement.End
                    } else {
                        Arrangement.Start
                    }
                ) {

                    Column(
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .background(
                                if (item.isUser) {
                                    accent
                                } else {
                                    Color(0xFF202633)
                                },
                                RoundedCornerShape(17.dp)
                            )
                            .padding(13.dp)
                    ) {

                        Text(
                            if (item.isUser) {
                                userName.ifBlank { "You" }
                            } else {
                                "AI Guru Ji 🙏"
                            },
                            color = if (item.isUser) {
                                Color.Black
                            } else {
                                accent
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(5.dp))

                        Text(
                            item.message,
                            color = if (item.isUser) {
                                Color.Black
                            } else {
                                Color.White
                            },
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        // Name input for first-time users

        if (userName.isBlank()) {

            Text(
                "Apna naam yahan likho:",
                color = Color.LightGray,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(5.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text("Tumhara naam...")
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Done
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = Color.Gray,
                        cursorColor = accent
                    )
                )

                Spacer(Modifier.width(7.dp))

                Button(
                    onClick = {
                        val name = inputText.trim()

                        if (name.isNotBlank()) {
                            userName = name

                            prefs.edit()
                                .putString("user_name", name)
                                .apply()

                            inputText = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color.Black
                    )
                ) {
                    Text("OK")
                }
            }

        } else {

            // Chat input - real AI connection will be added later

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text("AI Guru Ji se kuch poochho...")
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Send
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = Color.Gray,
                        cursorColor = accent
                    )
                )

                Spacer(Modifier.width(7.dp))

                Button(
                    onClick = {
                        if (inputText.isNotBlank()) {
                            messages.add(
                                GuruMessage(
                                    inputText.trim(),
                                    true
                                )
                            )

                            messages.add(
                                GuruMessage(
                                    "Tumhara message mil gaya, $userName! AI connection agle step mein jodega. Abhi main internet se jawab nahi de sakta.",
                                    false
                                )
                            )

                            inputText = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color.Black
                    )
                ) {
                    Text("SEND")
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            "❤️ made with love by Siddharth ❤️",
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 5.dp),
            color = Color.Gray,
            fontSize = 10.sp
        )
    }
}
