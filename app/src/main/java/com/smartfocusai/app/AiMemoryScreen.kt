package com.smartfocusai.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

/**
 * "My Memory" screen — everything Smart Focus AI has learned about the student:
 * a live capacity meter (limit = 7% of the phone's storage), the full fact list
 * with per-item delete, a manual add box, and the phone-folder mirror path.
 */
@Composable
internal fun AiMemoryScreen(accent: Color) {
    val context = LocalContext.current
    var facts by remember { mutableStateOf(SmartFocusMemory.facts(context)) }
    var info by remember { mutableStateOf(SmartFocusMemory.storageInfo(context)) }
    // Saveable so the user's half-typed fact survives rotation/process recreation.
    var draft by rememberSaveable { mutableStateOf("") }

    fun refresh() {
        facts = SmartFocusMemory.facts(context)
        info = SmartFocusMemory.storageInfo(context)
    }

    // Background syllabus/marking-scheme/paper-structure cache facts power test generation behind
    // the scenes — they aren't something the student typed or recognises as "about them", so keep
    // this list to facts that actually read like personal memories.
    val visibleFacts = remember(facts) { facts.filterNot { GuruSyllabusMemory.isInternalFact(it) } }

    // Android 8–9 only: the public Documents folder needs WRITE_EXTERNAL_STORAGE once.
    // Android 10+ writes through MediaStore with no permission at all.
    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        SmartFocusMemory.scheduleFolderSync(context)
    }
    LaunchedEffect(Unit) {
        // Make sure the phone-files mirror exists as soon as the screen opens.
        SmartFocusMemory.scheduleFolderSync(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                legacyPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    val fraction = if (info.capBytes > 0L) {
        (info.usedBytes.toFloat() / info.capBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---------------- Capacity card (7% of phone storage) ----------------
        Surface(
            color = FocusPalette.Card,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, FocusPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = "Memory capacity",
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp
                )
                Text(
                    text = "Phone storage: ${SmartFocusMemory.formatBytes(info.totalBytes)}",
                    color = FocusPalette.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "AI is using ${SmartFocusMemory.formatBytes(info.usedBytes)} of this storage",
                    color = FocusPalette.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(FocusPalette.Border)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceAtLeast(0.02f))
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(accent)
                    )
                }
                Text(
                    text = "${SmartFocusMemory.formatBytes(info.usedBytes)} used of ${SmartFocusMemory.formatBytes(info.capBytes)} allowed",
                    color = FocusPalette.TextMuted,
                    fontSize = 10.8.sp
                )
            }
        }

        // ---------------- Manual add ----------------
        Surface(
            color = FocusPalette.Card,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, FocusPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    text = "Add to memory",
                    color = FocusPalette.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Write something useful about you (class, exam, goals, preferences) so answers fit you better.",
                    color = FocusPalette.TextMuted,
                    fontSize = 10.8.sp,
                    lineHeight = 15.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { if (it.length <= 500) draft = it },
                        placeholder = { Text("e.g. Target exam: JEE2027", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontSize = 12.5.sp,
                            color = FocusPalette.TextPrimary
                        )
                    )
                    Button(
                        onClick = {
                            when (SmartFocusMemory.addManualFact(context, draft)) {
                                SmartFocusMemory.AddResult.OK -> {
                                    draft = ""
                                    android.widget.Toast.makeText(context, "Saved to memory", android.widget.Toast.LENGTH_SHORT).show()
                                }
                                SmartFocusMemory.AddResult.DUPLICATE ->
                                    android.widget.Toast.makeText(context, "Already in memory", android.widget.Toast.LENGTH_SHORT).show()
                                SmartFocusMemory.AddResult.FULL ->
                                    android.widget.Toast.makeText(context, "Memory limit reached — delete something first", android.widget.Toast.LENGTH_LONG).show()
                                SmartFocusMemory.AddResult.EMPTY -> Unit
                            }
                            refresh()
                        },
                        shape = RoundedCornerShape(10.dp),
                        enabled = draft.isNotBlank()
                    ) {
                        Text("Add", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // ---------------- Stored facts ----------------
        Text(
            text = "What I know about you",
            color = FocusPalette.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold
        )

        if (visibleFacts.isEmpty()) {
            Surface(
                color = FocusPalette.Card,
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, FocusPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Nothing remembered yet. Chat naturally — the tutor quietly notes useful facts " +
                        "(name, class, target exam…) — or add your own above.",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            visibleFacts.forEach { fact ->
                Surface(
                    color = FocusPalette.Card,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, FocusPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(start = 13.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = fact,
                            color = FocusPalette.TextPrimary,
                            fontSize = 12.3.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                SmartFocusMemory.deleteFact(context, fact)
                                refresh()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Forget: $fact",
                                tint = FocusPalette.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "Only study-relevant facts are stored — never your typed chats, passwords, or messages. " +
                "Say \"forget memory\" in chat to wipe everything.",
            color = FocusPalette.TextMuted,
            fontSize = 10.3.sp,
            lineHeight = 14.sp
        )
        Spacer(Modifier.height(8.dp))
    }
}
