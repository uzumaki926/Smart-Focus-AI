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

private fun getGuruReply(question: String, userName: String): String {
    val q = question.lowercase().trim()

    return when {
        q.contains("namaste") || q == "hello" ||
                q == "hi" || q == "hey" ->
            "Namaste $userName! ❤️ Kaise ho? Aaj main tumhari kya madad karun?"

        q.contains("kaise ho") || q.contains("how are you") ->
            "Main bilkul taiyar hoon tumhari madad karne ke liye! 😊 Tum kaise ho?"

        q.contains("tumhara naam") || q.contains("aapka naam") ||
                q.contains("who are you") ->
            "Mera naam AI Guru Ji hai! 🙏 Main tumhara AI learning assistant hoon."

        q.contains("tum kaun ho") || q.contains("aap kaun ho") ->
            "Main AI Guru Ji hoon, $userName! Main tumhe padhai aur naye topics samajhne mein madad kar sakta hoon."

        q.contains("mera naam") || q.contains("what is my name") ->
            "Tumhara naam $userName hai! 😊"

        q.contains("thank") || q.contains("dhanyavaad") ||
                q.contains("shukriya") ->
            "Arey $userName, ismein thanks ki kya baat! ❤️"

        q.contains("bye") || q.contains("good night") ||
                q.contains("alvida") ->
            "Theek hai $userName! Apna khayal rakhna. Phir milenge! ❤️"

        q.contains("padhai") || q.contains("study") ||
                q.contains("kaise padhu") ->
            "Padhai ke liye ek chhota plan banao:\n\n1. Ek topic chuno.\n2. Use dhyan se samjho.\n3. Apne shabdon mein notes banao.\n4. Aakhir mein revision karo.\n\nRoz thoda-thoda padhna achhi aadat hai! 📚"

        q.contains("math") || q.contains("ganit") ||
                q.contains("mathematics") ->
            "Maths ko samajhne ke liye pehle formula ka matlab samjho, phir ek solved example dekho aur uske baad khud practice karo. Koi question bhejo, main samjhane ki koshish karunga! ✏️"

        q.contains("science") || q.contains("vigyan") ->
            "Science hamare aas-paas ki duniya ko samajhne ka subject hai! Kisi bhi topic ko examples aur chhote experiments ke concept se samajhna aasaan hota hai. 🔬"

        q.contains("computer") || q.contains("coding") ||
                q.contains("programming") ->
            "Coding seekhne ke liye basics se shuru karo. Kotlin, Python aur Java popular programming languages hain. Roz ek chhota program samajhne ki practice karo! 💻"

        q.contains("motivate") || q.contains("motivation") ||
                q.contains("himmat") ->
            "$userName, har nayi cheez seekhne mein waqt lagta hai. Galti hona bhi seekhne ka hissa hai. Chhote steps lo aur koshish jaari rakho! ❤️"

        q.contains("joke") || q.contains("chutkula") ->
            "Teacher: Batao, sabse zyada patience kahan chahiye?\nStudent: Internet ke loading hone par! 😂"

        q.contains("help") || q.contains("madad") ->
            "Bilkul $userName! ❤️ Batao kis cheez mein madad chahiye? Padhai, maths, science ya coding?"

        q.contains("time") || q.contains("samay") ->
            "Main abhi tumhare phone ka live time check nahi kar sakta. Phone ki status bar mein time dekh sakte ho. 😊"

        else ->
            "Achha sawal hai, $userName! 😊 Abhi mujhe iska jawab nahi pata. Filhaal main bina internet ke kuch basic sawalon ke jawab de sakta hoon. Google Search aur real AI connection hum baad mein jodenge."
    }
}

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

    var hasConfirmedWellbeing by remember {
        mutableStateOf(
            prefs.getBoolean("wellbeing_confirmed", false)
        )
    }

    var inputText by remember {
        mutableStateOf("")
    }

    val messages = remember {
        mutableStateListOf<GuruMessage>().apply {
            if (userName.isNotBlank()) {
                add(
                    GuruMessage(
                        "Namaste $userName! ❤️\n\nMain AI Guru Ji hoon. Tumhara swagat hai!",
                        false
                    )
                )
            } else if (hasConfirmedWellbeing) {
                add(
                    GuruMessage(
                        "का नाम बा तोहार?\nWhat should I call you?",
                        false
                    )
                )
            } else {
                add(
                    GuruMessage(
                        "का हाल बा,करेजा?\nHow are you?",
                        false
                    )
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF080A0F))
            .padding(horizontal = 10.dp)
    ) {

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
                                if (item.isUser) accent
                                else Color(0xFF202633),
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

        if (userName.isBlank() && !hasConfirmedWellbeing) {

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Color(0xFF151922),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                Checkbox(
                    checked = false,
                    onCheckedChange = { checked ->

                        if (checked && !hasConfirmedWellbeing) {

                            hasConfirmedWellbeing = true

                            prefs.edit()
                                .putBoolean("wellbeing_confirmed", true)
                                .apply()

                            messages.add(
                                GuruMessage(
                                    "का नाम बा तोहार?\nWhat should I call you?",
                                    false
                                )
                            )
                        }
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = accent,
                        uncheckedColor = Color.LightGray,
                        checkmarkColor = Color.Black
                    )
                )

                Text(
                    "मैं बढ़िया हूँ",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

        } else {

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            if (userName.isBlank()) {
                                "Apna naam likho..."
                            } else {
                                "AI Guru Ji se kuch poochho..."
                            }
                        )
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

                        val text = inputText.trim()

                        if (text.isNotBlank()) {

                            if (userName.isBlank()) {

                                userName = text

                                prefs.edit()
                                    .putString("user_name", text)
                                    .apply()

                                messages.add(
                                    GuruMessage(text, true)
                                )

                                messages.add(
                                    GuruMessage(
                                        "स्वागत बा, $text! ❤️\n\nअब बताव, आज का सीखल चाहत बाड़ऽ?",
                                        false
                                    )
                                )

                            } else {

                                messages.add(
                                    GuruMessage(text, true)
                                )

                                val reply = getGuruReply(
                                    text,
                                    userName
                                )

                                messages.add(
                                    GuruMessage(reply, false)
                                )
                            }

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
                .padding(bottom = 2.dp),
            color = Color.Gray,
            fontSize = 10.sp
        )

        Text(
            "एहिजा बेईमानी ना चली बाबु!",
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 5.dp),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
