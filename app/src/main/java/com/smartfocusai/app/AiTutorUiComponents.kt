package com.smartfocusai.app

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun AsyncChatThumbnail(
    path: String,
    maxDimPx: Int,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(path, maxDimPx) { mutableStateOf<Bitmap?>(null) }
    var isLoaded by remember(path, maxDimPx) { mutableStateOf(false) }
    LaunchedEffect(path, maxDimPx) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { AiTutorStorage.decodeThumbnail(path, maxDimPx) }.getOrNull()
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
internal fun UserMessageBubble(
    message: GuruChatMessage,
    accent: Color,
    enabled: Boolean,
    onEdit: () -> Unit,
    onImageClick: ((String) -> Unit)? = null,
    neo: Boolean = false
) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
        Box(
            modifier = Modifier
                .widthIn(max = 312.dp)
                .clip(shape)
                .then(
                    if (neo) Modifier.background(FocusPalette.Coral)
                    else Modifier.background(FocusPalette.BotanicalHeroBrush)
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val allImgs = message.allImagePaths
                if (allImgs.size == 1) {
                    val imgPath = allImgs.first()
                    AsyncChatThumbnail(
                        path = imgPath,
                        maxDimPx = 640,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 220.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (onImageClick != null) Modifier.clickable { onImageClick(imgPath) }
                                else Modifier
                            )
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
                                            .then(
                                                if (onImageClick != null) Modifier.clickable { onImageClick(path) }
                                                else Modifier
                                            )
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
internal fun AssistantMessageBubble(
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
    onRegenerate: () -> Unit,
    onQuickFollowUp: (String) -> Unit = {},
    isSpeaking: Boolean = false,
    onToggleSpeak: () -> Unit = {},
    onOpenStudyDeck: () -> Unit = {},
    onReportContent: () -> Unit = {}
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
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                    )
                }
            }
            if (message.webVideos.isNotEmpty()) {
                Surface(
                    color = FocusPalette.Rose.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${message.webVideos.size} Videos",
                        color = FocusPalette.Rose,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                    )
                }
            }
            val answerWordCount = remember(message.text) { GuruWordLimit.countWords(message.text) }
            if (answerWordCount >= 300) {
                val mins = GuruWordLimit.estimateReadingMinutes(answerWordCount)
                Surface(
                    color = FocusPalette.CoralWash,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "$answerWordCount words · ${mins}m read",
                        color = FocusPalette.Coral,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                    )
                }
            }
        }

        // 1. Real web educational diagrams/photos (fetched via Tavily / Wikipedia / Wikimedia / Openverse)
        if (message.webImages.isNotEmpty()) {
            WebImageCarousel(
                images = message.webImages,
                isDriveConnected = isDriveConnected,
                onUploadRemoteToDrive = onUploadRemoteImageToDrive
            )
        }

        // Graphs, visual notes and mind maps may span several saved pages.
        if (message.isGeneratedImage) {
            message.allImagePaths.filter { File(it).exists() }.forEachIndexed { index, path ->
                GeneratedLocalImageCard(
                    localPath = path,
                    engineLabel = message.imageEngineLabel.orEmpty() +
                        if (message.allImagePaths.size > 1) " · ${index + 1}/${message.allImagePaths.size}" else "",
                    caption = message.text.take(80),
                    isDriveConnected = isDriveConnected,
                    onUploadFileToDrive = onUploadFileToDrive
                )
            }
        }

        // 3. Rich Markdown + Unicode Math / Formula Cards + Clickable Links
        if (message.text.isNotBlank()) {
            GuruMarkdownText(
                text = message.text,
                accent = accent,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp)
            )
        }

        // 3b. Verified Study & One-Shot Video Cards (explicitly showing where each video is hosted!)
        if (message.webVideos.isNotEmpty()) {
            StudyVideoCardsSection(videos = message.webVideos)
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

        // 7. Clean editorial footer: Copy · Listen (TTS) · Quiz/Cards · Regenerate · discreet ⋮ menu
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 2.dp)
        ) {
            MiniActionChip(icon = Icons.Default.ContentCopy, label = "Copy", tint = FocusPalette.TextSecondary, onClick = onCopy)
            MiniActionChip(
                icon = if (isSpeaking) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                label = if (isSpeaking) "Stop" else "Listen",
                tint = if (isSpeaking) FocusPalette.Rose else FocusPalette.TextSecondary,
                onClick = onToggleSpeak
            )
            if (message.text.length >= 120) {
                val deckLabel = remember(message.text) {
                    val quizCount = GuruStudyDeckParser.parseMcqs(message.text).size
                    val cardCount = GuruStudyDeckParser.parseFlashcards(message.text).size
                    when {
                        quizCount > 0 -> "Quiz ($quizCount)"
                        cardCount > 0 -> "Cards ($cardCount)"
                        else -> "Make Quiz"
                    }
                }
                MiniActionChip(
                    icon = Icons.Default.Quiz,
                    label = deckLabel,
                    tint = FocusPalette.Coral,
                    onClick = onOpenStudyDeck
                )
            }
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
                    DropdownMenuItem(
                        text = { Text("Report / Flag AI reply", color = FocusPalette.Rose, fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(17.dp)) },
                        onClick = {
                            showMoreMenu = false
                            onReportContent()
                        }
                    )
                }
            }
        }

        // 8. Smart 1-tap study follow-up chips on the latest substantial assistant reply
        val replyWords = remember(message.text) { GuruWordLimit.countWords(message.text) }
        if (isLastMessage && !isLoading && replyWords >= 35) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (message.webVideos.isEmpty()) {
                    Surface(
                        color = FocusPalette.Rose.copy(alpha = 0.09f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.28f)),
                        modifier = Modifier.clickable {
                                    onQuickFollowUp("Find the best one-shot study video link for this and tell me which platform it is on.")
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            // Decorative — "Find Videos" text below is the accessible name.
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = FocusPalette.Rose, modifier = Modifier.size(12.dp))
                            Text("Find Videos", color = FocusPalette.Rose, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Surface(
                    color = FocusPalette.Violet.copy(alpha = 0.09f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, FocusPalette.Violet.copy(alpha = 0.28f)),
                    modifier = Modifier.clickable {
                        onQuickFollowUp("Turn the previous answer into visual sketch notes with short headings and key points.")
                    }
                ) {
                    Text("Sketch Notes", color = FocusPalette.Violet, fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
                Surface(
                    color = FocusPalette.CoralWash,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, FocusPalette.Coral.copy(alpha = 0.28f)),
                    modifier = Modifier.clickable {
                        onQuickFollowUp("Explain this topic in a deep dive with more detail and examples.")
                    }
                ) {
                    Text(
                        text = "Deep Dive",
                        color = FocusPalette.Coral,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = FocusPalette.Surface,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border),
                    modifier = Modifier.clickable {
                        onQuickFollowUp("Explain this in very simple language with short bullet points.")
                    }
                ) {
                    Text(
                        text = "Simpler",
                        color = FocusPalette.TextSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun ChatSummaryRow(
    chat: GuruChat,
    accent: Color,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onTogglePin: (() -> Unit)? = null,
    onEditMeta: (() -> Unit)? = null,
    isGenerating: Boolean = false
) {
    Surface(
        color = FocusPalette.Card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (chat.isPinned) FocusPalette.Marigold.copy(alpha = 0.65f) else FocusPalette.Border
        ),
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
                    .background(
                        (if (chat.isPinned) FocusPalette.Marigold else accent).copy(alpha = 0.16f),
                        RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (chat.isPinned) Icons.Default.PushPin else Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    tint = if (chat.isPinned) FocusPalette.MarigoldDeep else accent,
                    modifier = Modifier.size(15.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = chat.title.ifBlank { "Untitled" },
                        color = FocusPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = if (chat.isPinned) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (chat.subjectTag.isNotBlank()) {
                        Surface(
                            color = accent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = chat.subjectTag,
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${chat.messages.size} messages · ${formatRelativeTimestamp(chat.updatedAt)}",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.sp
                )
            }
            if (isGenerating) {
                CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
            }
            if (onTogglePin != null) {
                IconButton(onClick = onTogglePin, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = if (chat.isPinned) "Unpin chat" else "Pin chat",
                        tint = if (chat.isPinned) FocusPalette.MarigoldDeep else FocusPalette.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (onEditMeta != null) {
                IconButton(onClick = onEditMeta, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Rename or tag chat",
                        tint = FocusPalette.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Chat", tint = FocusPalette.Rose, modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
internal fun TutorFeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    gradientColors: List<Color>,
    borderColor: Color,
    iconBg: Color,
    modifier: Modifier = Modifier,
    isDarkCard: Boolean = false,
    cardHeight: Dp = 114.dp,
    onClick: () -> Unit
) {
    val titleCol = if (isDarkCard) Color.White else FocusPalette.TextPrimary
    val subCol = if (isDarkCard) Color(0xFFD6CEC6) else FocusPalette.TextMuted
    Box(
        modifier = modifier
            .height(cardHeight)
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
                            if (isDarkCard) Color.White.copy(alpha = 0.25f) else FocusPalette.TextPrimary.copy(alpha = 0.22f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    EditorialDiagonalArrowUpRight(
                        size = 14.dp,
                        color = if (isDarkCard) Color.White else FocusPalette.TextPrimary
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
internal fun LoadingPill(label: String, color: Color) {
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
internal fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null
) {
    Surface(
        color = FocusPalette.Rose.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, FocusPalette.Rose.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = message,
                color = FocusPalette.Rose,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null) {
                Text(
                    text = "✕",
                    color = FocusPalette.Rose.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onDismiss() }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
internal fun InfoBanner(
    message: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null
) {
    Surface(
        color = FocusPalette.Emerald.copy(alpha = 0.13f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, FocusPalette.Emerald.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = message,
                color = FocusPalette.TextPrimary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null) {
                Text(
                    text = "✕",
                    color = FocusPalette.TextMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onDismiss() }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
internal fun ChatRenameTagDialog(
    chat: GuruChat,
    accent: Color,
    onDismiss: () -> Unit,
    onSave: (title: String, tag: String) -> Unit
) {
    var titleDraft by remember(chat.id) { mutableStateOf(chat.title) }
    var tagDraft by remember(chat.id) { mutableStateOf(chat.subjectTag) }
    val presetTags = listOf("Physics", "Chemistry", "Maths", "Biology", "CS", "English", "History", "Exam Prep")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FocusPalette.Surface,
        title = {
            Text("Rename & Subject Tag", color = FocusPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text("Chat Title") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = tutorTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tagDraft,
                    onValueChange = { tagDraft = it.take(24) },
                    label = { Text("Subject Tag (optional)") },
                    placeholder = { Text("e.g. Physics, NEET, Maths") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = tutorTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetTags.forEach { preset ->
                        val picked = tagDraft.equals(preset, ignoreCase = true)
                        Surface(
                            color = if (picked) accent.copy(alpha = 0.16f) else FocusPalette.CardSoft,
                            shape = RoundedCornerShape(99.dp),
                            border = BorderStroke(1.dp, if (picked) accent else FocusPalette.Border),
                            modifier = Modifier.clickable { tagDraft = if (picked) "" else preset }
                        ) {
                            Text(
                                text = preset,
                                color = if (picked) accent else FocusPalette.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(titleDraft.trim().ifBlank { chat.title }, tagDraft.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Coral, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = FocusPalette.TextSecondary)
            }
        }
    )
}

internal fun readClipboardPlainText(context: Context): String? {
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
internal fun tutorTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = FocusPalette.TextPrimary,
    unfocusedTextColor = FocusPalette.TextPrimary,
    disabledTextColor = FocusPalette.TextMuted,
    focusedContainerColor = FocusPalette.Card,
    unfocusedContainerColor = FocusPalette.BgElevated,
    focusedBorderColor = FocusPalette.Coral,
    unfocusedBorderColor = FocusPalette.BorderStrong,
    focusedLabelColor = FocusPalette.Coral,
    unfocusedLabelColor = FocusPalette.TextSecondary,
    cursorColor = FocusPalette.Coral,
    focusedPlaceholderColor = FocusPalette.TextMuted,
    unfocusedPlaceholderColor = FocusPalette.TextMuted.copy(alpha = 0.85f)
)
