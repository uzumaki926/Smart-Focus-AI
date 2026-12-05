package com.smartfocusai.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bounded in-memory LRU cache for real web study diagram bitmaps. */
internal object WebImageBitmapCache {
    private val cache = object : LruCache<String, Bitmap>(20 * 1024) { // ~20 MB in KB
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun get(url: String): Bitmap? = synchronized(cache) {
        val b = cache.get(url)
        if (b != null && !b.isRecycled) b else null
    }

    fun put(url: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            synchronized(cache) { cache.put(url, bitmap) }
        }
    }
}

internal fun openExternalWebUrlSafe(context: Context, rawUrl: String) {
    if (!isSafeExternalWebUrl(rawUrl)) return
    runCatching {
        if (FocusSessionStore.isFocusScreenLocked(context)) {
            MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
            FocusSessionStore.markAllowedExternalLaunch()
        }
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show()
    }
}

private fun pasteClipboardText(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = cm.primaryClip ?: return ""
    if (clip.itemCount <= 0) return ""
    return clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

/**
 * Horizontal carousel of REAL educational web images/diagrams fetched from Tavily / Wikipedia /
 * Wikimedia Commons (NOT AI-generated). Supports tap-to-zoom, 1-tap Gallery Download, source link,
 * and Google Drive save.
 */
@Composable
internal fun WebImageCarousel(
    images: List<GuruWebImage>,
    isDriveConnected: Boolean,
    onUploadRemoteToDrive: (GuruWebImage) -> Unit,
    modifier: Modifier = Modifier
) {
    if (images.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zoomedImage by remember { mutableStateOf<GuruWebImage?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = FocusPalette.Cyan,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "Real Web Images (${images.size})",
                color = FocusPalette.Cyan,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "· Tap to zoom or download",
                color = FocusPalette.TextMuted,
                fontSize = 10.5.sp
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            images.forEach { webImg ->
                WebImageCardItem(
                    webImg = webImg,
                    isDriveConnected = isDriveConnected,
                    onZoom = { zoomedImage = webImg },
                    onDownload = {
                        scope.launch {
                            Toast.makeText(context, "Downloading image...", Toast.LENGTH_SHORT).show()
                            val res = withContext(Dispatchers.IO) {
                                GuruImageGenerator.saveRemoteImageToGallery(
                                    context,
                                    webImg.imageUrl,
                                    webImg.title.ifBlank { "WebDiagram" }
                                )
                            }
                            Toast.makeText(
                                context,
                                if (res.isSuccess) "Saved to Gallery (Pictures/SmartFocusAI)"
                                else "Download failed: ${res.exceptionOrNull()?.message}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onDriveUpload = { onUploadRemoteToDrive(webImg) }
                )
            }
        }
    }

    zoomedImage?.let { active ->
        WebImageZoomDialog(
            webImg = active,
            isDriveConnected = isDriveConnected,
            onDismiss = { zoomedImage = null },
            onDownload = {
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        GuruImageGenerator.saveRemoteImageToGallery(context, active.imageUrl, active.title)
                    }
                    Toast.makeText(
                        context,
                        if (res.isSuccess) "Saved to Gallery (Pictures/SmartFocusAI)"
                        else "Download failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDriveUpload = { onUploadRemoteToDrive(active) }
        )
    }
}

@Composable
private fun WebImageCardItem(
    webImg: GuruWebImage,
    isDriveConnected: Boolean,
    onZoom: () -> Unit,
    onDownload: () -> Unit,
    onDriveUpload: () -> Unit
) {
    val context = LocalContext.current
    var loadState by remember(webImg.imageUrl) {
        val cached = WebImageBitmapCache.get(webImg.imageUrl)
        mutableStateOf(if (cached != null) (false to cached) else (true to null))
    }
    LaunchedEffect(webImg.imageUrl) {
        val cached = WebImageBitmapCache.get(webImg.imageUrl)
        if (cached != null) {
            loadState = false to cached
            return@LaunchedEffect
        }
        val bmp = withContext(Dispatchers.IO) {
            val bytes = GuruImageGenerator.fetchImageBytes(webImg.imageUrl, readTimeoutMs = 12_000)
            bytes?.let { GuruImageGenerator.decodeBoundedBitmap(it, 820) }
        }
        if (bmp != null) WebImageBitmapCache.put(webImg.imageUrl, bmp)
        loadState = false to bmp
    }

    val (loading, bitmap) = loadState
    if (!loading && bitmap == null) return // Hide broken external hotlinks gracefully

    Surface(
        color = FocusPalette.Card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier
            .width(210.dp)
            .clickable(enabled = bitmap != null, onClick = onZoom)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .background(Color(0xFF0E1729)),
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        color = FocusPalette.Cyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp)
                    )
                } else if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = webImg.title.ifBlank { "Web study image" },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (webImg.sourceName.isNotBlank()) {
                    Surface(
                        color = Color(0xCC060911),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = webImg.sourceName,
                            color = FocusPalette.Cyan,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (webImg.title.isNotBlank()) {
                    Text(
                        text = webImg.title,
                        color = FocusPalette.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniActionChip(
                        icon = Icons.Default.Download,
                        label = "Save",
                        tint = FocusPalette.Emerald,
                        onClick = onDownload
                    )
                    if (isSafeExternalWebUrl(webImg.sourceUrl)) {
                        MiniActionChip(
                            icon = Icons.Default.OpenInNew,
                            label = "Source",
                            tint = FocusPalette.TextSecondary,
                            onClick = { openExternalWebUrlSafe(context, webImg.sourceUrl) }
                        )
                    }
                    if (isDriveConnected) {
                        MiniActionChip(
                            icon = Icons.Default.CloudUpload,
                            label = "Drive",
                            tint = FocusPalette.Cyan,
                            onClick = onDriveUpload
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebImageZoomDialog(
    webImg: GuruWebImage,
    isDriveConnected: Boolean,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onDriveUpload: () -> Unit
) {
    val context = LocalContext.current
    var bmp by remember(webImg.imageUrl) { mutableStateOf(WebImageBitmapCache.get(webImg.imageUrl)) }
    LaunchedEffect(webImg.imageUrl) {
        if (bmp == null) {
            bmp = withContext(Dispatchers.IO) {
                GuruImageGenerator.fetchImageBytes(webImg.imageUrl)?.let {
                    GuruImageGenerator.decodeBoundedBitmap(it, 1400)
                }
            }
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xF2060911),
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = webImg.title.ifBlank { "Web Reference Image" },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (webImg.sourceName.isNotBlank()) {
                            Text(webImg.sourceName, color = FocusPalette.Cyan, fontSize = 11.5.sp)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val b = bmp
                    if (b != null && !b.isRecycled) {
                        Image(
                            bitmap = b.asImageBitmap(),
                            contentDescription = webImg.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                        )
                    } else {
                        CircularProgressIndicator(color = FocusPalette.Cyan)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onDownload,
                        colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Emerald),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    if (isDriveConnected) {
                        OutlinedButton(
                            onClick = onDriveUpload,
                            border = BorderStroke(1.dp, FocusPalette.Cyan),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Drive", color = FocusPalette.Cyan, fontSize = 12.5.sp)
                        }
                    }
                    if (isSafeExternalWebUrl(webImg.sourceUrl)) {
                        OutlinedButton(
                            onClick = { openExternalWebUrlSafe(context, webImg.sourceUrl) },
                            border = BorderStroke(1.dp, FocusPalette.BorderStrong),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Inline card for an AI-generated image (with Download to Gallery, Share, Drive upload, zoom). */
@Composable
internal fun GeneratedLocalImageCard(
    localPath: String,
    engineLabel: String,
    caption: String,
    isDriveConnected: Boolean,
    onUploadFileToDrive: (File, String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zoomed by remember { mutableStateOf(false) }

    var bmp by remember(localPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(localPath) {
        bmp = withContext(Dispatchers.IO) { AiTutorStorage.decodeThumbnail(localPath, 1080) }
    }

    Surface(
        color = FocusPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, FocusPalette.Violet.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = FocusPalette.Violet, modifier = Modifier.size(14.dp))
                Text(
                    text = "AI Generated · ${engineLabel.ifBlank { "AI Tutor" }}",
                    color = FocusPalette.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            val b = bmp
            if (b != null && !b.isRecycled) {
                Image(
                    bitmap = b.asImageBitmap(),
                    contentDescription = caption.ifBlank { "Generated image" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 310.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(FocusPalette.BgElevated)
                        .clickable { zoomed = true }
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(FocusPalette.BgElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Image unavailable", color = FocusPalette.TextMuted, fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniActionChip(
                    icon = Icons.Default.Download,
                    label = "Download to Gallery",
                    tint = FocusPalette.Emerald,
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                GuruImageGenerator.saveLocalImageToGallery(context, localPath, caption.ifBlank { "AI_Image" })
                            }
                            Toast.makeText(
                                context,
                                if (res.isSuccess) "Saved to Gallery (Pictures/SmartFocusAI)"
                                else "Save failed: ${res.exceptionOrNull()?.message}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
                MiniActionChip(
                    icon = Icons.Default.Share,
                    label = "Share",
                    tint = FocusPalette.TextSecondary,
                    onClick = {
                        GuruPdfGenerator.shareFileExternally(context, File(localPath), "image/jpeg", "AI Image")
                    }
                )
                MiniActionChip(
                    icon = Icons.Default.CloudUpload,
                    label = if (isDriveConnected) "Save to Drive" else "Share to Drive",
                    tint = FocusPalette.Cyan,
                    onClick = {
                        val file = File(localPath)
                        if (isDriveConnected) {
                            onUploadFileToDrive(file, "image/jpeg", file.name)
                        } else {
                            GuruPdfGenerator.shareFileExternally(
                                context, file, "image/jpeg", "AI Image",
                                targetPackage = GoogleCloudConnector.PKG_GOOGLE_DRIVE
                            )
                        }
                    }
                )
            }
        }
    }

    val zoomBmp = bmp
    if (zoomed && zoomBmp != null && !zoomBmp.isRecycled) {
        Dialog(onDismissRequest = { zoomed = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF5060911))
                    .clickable { zoomed = false }
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = zoomBmp.asImageBitmap(),
                    contentDescription = caption,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = { zoomed = false },
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}

/** Compact horizontal row of clickable web citation chips returned by Auto Web Search. */
@Composable
internal fun WebSourcesChipRow(sources: List<GuruWebSource>) {
    if (sources.isEmpty()) return
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sources.take(5).forEachIndexed { idx, src ->
            val host = runCatching { Uri.parse(src.url).host?.removePrefix("www.") }.getOrNull().orEmpty()
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, FocusPalette.Blue.copy(alpha = 0.4f)),
                modifier = Modifier.clickable { openExternalWebUrlSafe(context, src.url) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "[${idx + 1}]",
                        color = FocusPalette.Cyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = host.ifBlank { src.title }.take(26),
                        color = FocusPalette.TextSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        Icons.Default.OpenInNew,
                        contentDescription = null,
                        tint = FocusPalette.TextMuted,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
    }
}

/** Inline attachment card for an exported PDF or Google Slides (.pptx) file inside chat. */
@Composable
internal fun ExportedFileAttachmentCard(
    filePath: String,
    title: String,
    isSlides: Boolean,
    isDriveConnected: Boolean,
    onUploadFileToDrive: (File, String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = remember(filePath) { File(filePath) }
    val mimeType = if (isSlides) {
        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    } else {
        "application/pdf"
    }
    val tint = if (isSlides) FocusPalette.Amber else FocusPalette.Rose
    val icon = if (isSlides) Icons.Default.Slideshow else Icons.Default.PictureAsPdf
    val sizeKb = if (file.exists()) (file.length() / 1024L).coerceAtLeast(1L) else 0L

    Surface(
        color = FocusPalette.Card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(tint.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { file.name },
                        color = FocusPalette.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(if (isSlides) "PowerPoint / Google Slides (.pptx)" else "PDF Study Document (.pdf)")
                            if (sizeKb > 0L) append(" · $sizeKb KB")
                        },
                        color = FocusPalette.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                MiniActionChip(
                    icon = Icons.Default.Download,
                    label = "Download",
                    tint = FocusPalette.Emerald,
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                GuruPdfGenerator.saveFileToDownloads(context, file, mimeType)
                            }
                            Toast.makeText(
                                context,
                                if (res.isSuccess) "Saved to ${res.getOrThrow()}"
                                else "Download failed: ${res.exceptionOrNull()?.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
                MiniActionChip(
                    icon = Icons.Default.OpenInNew,
                    label = if (isSlides) "Open in Slides" else "Open PDF",
                    tint = tint,
                    onClick = {
                        GuruPdfGenerator.openFileExternally(
                            context,
                            file,
                            mimeType,
                            targetPackage = if (isSlides && GoogleCloudConnector.isPackageInstalled(context, GoogleCloudConnector.PKG_GOOGLE_SLIDES)) {
                                GoogleCloudConnector.PKG_GOOGLE_SLIDES
                            } else null
                        )
                    }
                )
                MiniActionChip(
                    icon = Icons.Default.Share,
                    label = "Share",
                    tint = FocusPalette.TextSecondary,
                    onClick = {
                        GuruPdfGenerator.shareFileExternally(context, file, mimeType, title.ifBlank { file.name })
                    }
                )
                MiniActionChip(
                    icon = Icons.Default.CloudUpload,
                    label = if (isDriveConnected) "Upload Drive" else "Send to Drive",
                    tint = FocusPalette.Cyan,
                    onClick = {
                        if (isDriveConnected) {
                            onUploadFileToDrive(file, mimeType, file.name)
                        } else {
                            GuruPdfGenerator.shareFileExternally(
                                context, file, mimeType, title.ifBlank { file.name },
                                targetPackage = GoogleCloudConnector.PKG_GOOGLE_DRIVE
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun MiniActionChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, FocusPalette.Border.copy(alpha = 0.85f)),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.5.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(13.dp))
            Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/**
 * Dedicated **Connectors** screen:
 * - Google Account (Email) OAuth 2.0 + PKCE login & live 15 GB Google Drive Cloud quota + Backup/Restore
 * - Auto Web Search & Real Web Images connector
 * - Google Keep Notes connector
 * - Google Slides connector
 * - AI Image Engine preference (used directly inside AI Chat)
 */
@Composable
internal fun GuruConnectorsScreen(
    vm: AiTutorViewModel,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var account by remember { mutableStateOf(GoogleCloudConnector.getState(context)) }
    var emailDraft by remember(account.email) { mutableStateOf(account.email) }
    var nameDraft by remember(account.displayName) { mutableStateOf(account.displayName) }
    var clientIdDraft by remember(account.clientId) { mutableStateOf(account.clientId) }
    var manualTokenDraft by remember { mutableStateOf("") }
    var showAdvancedOAuth by remember { mutableStateOf(false) }
    var showSetupGuide by remember { mutableStateOf(false) }
    var busyLabel by remember { mutableStateOf("") }
    var bannerMsg by remember { mutableStateOf("") }
    var bannerIsError by remember { mutableStateOf(false) }

    val keepInstalled = remember { GoogleCloudConnector.isPackageInstalled(context, GoogleCloudConnector.PKG_GOOGLE_KEEP) }
    val slidesInstalled = remember { GoogleCloudConnector.isPackageInstalled(context, GoogleCloudConnector.PKG_GOOGLE_SLIDES) }
    val driveInstalled = remember { GoogleCloudConnector.isPackageInstalled(context, GoogleCloudConnector.PKG_GOOGLE_DRIVE) }

    // Automatically process any returning Google OAuth PKCE callback URI
    val oauthNonce = MainActivity.oauthCallbackNonce
    LaunchedEffect(oauthNonce) {
        val pending = GoogleCloudConnector.pendingOAuthCallbackUri
        if (pending != null) {
            GoogleCloudConnector.pendingOAuthCallbackUri = null
            busyLabel = "Completing Google Sign-In..."
            val res = withContext(Dispatchers.IO) {
                GoogleCloudConnector.handleOAuthRedirect(context, pending)
            }
            busyLabel = ""
            if (res.isSuccess) {
                account = res.getOrThrow()
                vm.refreshConnectorState()
                bannerIsError = false
                bannerMsg = "Connected Google Cloud: ${account.email.ifBlank { "Signed in" }}"
            } else {
                bannerIsError = true
                bannerMsg = res.exceptionOrNull()?.message ?: "Google Sign-In failed."
            }
        } else {
            account = GoogleCloudConnector.getState(context)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp)
    ) {
        // Banner status
        if (busyLabel.isNotBlank()) {
            item {
                Surface(
                    color = FocusPalette.Card,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = FocusPalette.Cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text(busyLabel, color = FocusPalette.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        if (bannerMsg.isNotBlank()) {
            item {
                val c = if (bannerIsError) FocusPalette.Rose else FocusPalette.Emerald
                Surface(
                    color = c.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, c.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(bannerMsg, color = c, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { bannerMsg = "" }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = c, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }

        // 1. GOOGLE ACCOUNT (EMAIL) + 15 GB GOOGLE DRIVE CLOUD
        item {
            Surface(
                color = FocusPalette.Surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    1.dp,
                    if (account.isOAuthConnected) FocusPalette.Emerald.copy(alpha = 0.55f)
                    else FocusPalette.Cyan.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    (if (account.isOAuthConnected) FocusPalette.Emerald else FocusPalette.Cyan).copy(alpha = 0.14f),
                                    FocusPalette.Surface
                                )
                            )
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(
                                    (if (account.isOAuthConnected) FocusPalette.Emerald else FocusPalette.Cyan).copy(alpha = 0.2f),
                                    RoundedCornerShape(12.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (account.isOAuthConnected) Icons.Default.CloudDone else Icons.Default.Cloud,
                                contentDescription = null,
                                tint = if (account.isOAuthConnected) FocusPalette.Emerald else FocusPalette.Cyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Google Cloud · 15 GB Drive",
                                color = Color.White,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    account.isOAuthConnected && account.email.isNotBlank() ->
                                        "Connected: ${account.email}"
                                    account.isOAuthConnected -> "Connected to Google Drive"
                                    account.email.isNotBlank() -> "Email saved: ${account.email} · Tap below for live sync"
                                    else -> "Save PDFs, Images, Slides & backups to your 15 GB cloud"
                                },
                                color = if (account.isOAuthConnected) FocusPalette.Emerald else FocusPalette.TextMuted,
                                fontSize = 11.5.sp
                            )
                        }
                        Surface(
                            color = (if (account.isOAuthConnected) FocusPalette.Emerald else FocusPalette.Amber).copy(alpha = 0.18f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = if (account.isOAuthConnected) "LIVE" else if (driveInstalled) "APP READY" else "SETUP",
                                color = if (account.isOAuthConnected) FocusPalette.Emerald else FocusPalette.Amber,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    // 15 GB Storage Quota Meter
                    val limitBytes = if (account.driveLimitBytes > 0L) account.driveLimitBytes else 15L * 1024L * 1024L * 1024L
                    val usedBytes = account.driveUsedBytes.coerceAtLeast(0L)
                    val progress = if (account.isOAuthConnected && account.driveUsedBytes >= 0L) {
                        (usedBytes.toFloat() / limitBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    Surface(
                        color = FocusPalette.Card,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, FocusPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (account.isOAuthConnected && account.driveUsedBytes >= 0L) {
                                        "${GoogleCloudConnector.formatStorageGb(usedBytes)} used of ${GoogleCloudConnector.formatStorageGb(limitBytes)}"
                                    } else {
                                        "15.00 GB Free Google Drive Cloud Storage"
                                    },
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (account.isOAuthConnected) {
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                busyLabel = "Refreshing Drive quota..."
                                                val r = withContext(Dispatchers.IO) { GoogleCloudConnector.refreshQuota(context) }
                                                busyLabel = ""
                                                if (r.isSuccess) {
                                                    account = r.getOrThrow()
                                                    bannerIsError = false
                                                    bannerMsg = "Storage quota updated."
                                                } else {
                                                    bannerIsError = true
                                                    bannerMsg = r.exceptionOrNull()?.message ?: "Refresh failed."
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Refresh quota", tint = FocusPalette.Cyan, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                color = if (progress > 0.85f) FocusPalette.Rose else FocusPalette.Cyan,
                                trackColor = FocusPalette.Border,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                            if (account.lastBackupAtMs > 0L) {
                                val formatted = remember(account.lastBackupAtMs) {
                                    SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(account.lastBackupAtMs))
                                }
                                Text("Last cloud backup: $formatted · Folder: Smart Focus AI", color = FocusPalette.TextMuted, fontSize = 10.5.sp)
                            } else {
                                Text("Auto-uploads saved inside Drive → “Smart Focus AI” folder", color = FocusPalette.TextMuted, fontSize = 10.5.sp)
                            }
                        }
                    }

                    if (account.isOAuthConnected) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        busyLabel = "Backing up chats & stats to Google Drive..."
                                        val r = withContext(Dispatchers.IO) {
                                            GoogleCloudConnector.backupAllToDrive(context, vm.chats)
                                        }
                                        busyLabel = ""
                                        if (r.isSuccess) {
                                            account = GoogleCloudConnector.getState(context)
                                            bannerIsError = false
                                            bannerMsg = "Backed up ${vm.chats.size} chat(s) to Drive → Smart Focus AI"
                                        } else {
                                            bannerIsError = true
                                            bannerMsg = r.exceptionOrNull()?.message ?: "Backup failed."
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Emerald),
                                shape = RoundedCornerShape(11.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Backup Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        busyLabel = "Restoring latest backup from Drive..."
                                        val r = withContext(Dispatchers.IO) {
                                            GoogleCloudConnector.restoreLatestChatsFromDrive(context)
                                        }
                                        busyLabel = ""
                                        if (r.isSuccess) {
                                            val merged = vm.mergeRestoredChats(r.getOrThrow())
                                            bannerIsError = false
                                            bannerMsg = "Restored & merged $merged chat(s) from Google Drive."
                                        } else {
                                            bannerIsError = true
                                            bannerMsg = r.exceptionOrNull()?.message ?: "Restore failed."
                                        }
                                    }
                                },
                                border = BorderStroke(1.dp, FocusPalette.Cyan),
                                shape = RoundedCornerShape(11.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Restore", color = FocusPalette.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MiniActionChip(
                                icon = Icons.Default.Download,
                                label = "Offline Backup (JSON)",
                                tint = FocusPalette.TextSecondary,
                                onClick = {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            val f = GoogleCloudConnector.exportLocalBackupFile(context, vm.chats).getOrThrow()
                                            GuruPdfGenerator.saveFileToDownloads(context, f, "application/json")
                                        }
                                        Toast.makeText(
                                            context,
                                            if (res.isSuccess) "Saved to ${res.getOrThrow()}" else "Export failed",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            )
                            TextButton(
                                onClick = {
                                    GoogleCloudConnector.signOut(context)
                                    account = GoogleCloudConnector.getState(context)
                                    vm.refreshConnectorState()
                                    bannerIsError = false
                                    bannerMsg = "Signed out of Google Cloud."
                                }
                            ) {
                                Text("Sign Out Google Account", color = FocusPalette.Rose, fontSize = 12.sp)
                            }
                        }
                    } else {
                        // Email Profile input (pre-fills login_hint for Google Sign-In)
                        OutlinedTextField(
                            value = emailDraft,
                            onValueChange = { emailDraft = it },
                            label = { Text("Your Google Email (Gmail)", fontSize = 12.sp) },
                            placeholder = { Text("example@gmail.com", fontSize = 12.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.AccountCircle, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(19.dp))
                            },
                            singleLine = true,
                            colors = connectorTextFieldColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = clientIdDraft,
                            onValueChange = { clientIdDraft = it },
                            label = { Text("Google OAuth Client ID (for 15 GB Auto-Sync)", fontSize = 11.5.sp) },
                            placeholder = { Text("xxxx.apps.googleusercontent.com", fontSize = 11.5.sp) },
                            trailingIcon = {
                                IconButton(onClick = {
                                    val pasted = pasteClipboardText(context)
                                    if (pasted.isNotBlank()) clientIdDraft = pasted
                                }) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste", tint = FocusPalette.Cyan, modifier = Modifier.size(17.dp))
                                }
                            },
                            singleLine = true,
                            colors = connectorTextFieldColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (emailDraft.contains("@")) {
                                        GoogleCloudConnector.saveEmailProfile(context, emailDraft, nameDraft)
                                        account = GoogleCloudConnector.getState(context)
                                    }
                                    if (clientIdDraft.isBlank()) {
                                        showSetupGuide = true
                                        bannerIsError = false
                                        bannerMsg = if (emailDraft.contains("@")) {
                                            "Email saved! Paste a free Google OAuth Client ID below for direct 15 GB auto-upload, OR use instant Share-to-Drive app backup right now."
                                        } else {
                                            "Paste a free Google OAuth Client ID to sign in, or tap Share Backup to Drive app."
                                        }
                                    } else {
                                        val res = GoogleCloudConnector.launchGoogleOAuthSignIn(context, clientIdDraft, emailDraft)
                                        if (res.isFailure) {
                                            bannerIsError = true
                                            bannerMsg = res.exceptionOrNull()?.message ?: "Sign-In failed."
                                        } else {
                                            bannerIsError = false
                                            bannerMsg = "Complete Google Sign-In in your browser — you’ll return automatically."
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.CyanDeep),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sign in with Google", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Zero-setup Google Drive App Backup (works immediately with ZERO Client ID!)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val fileRes = withContext(Dispatchers.IO) {
                                            GoogleCloudConnector.exportLocalBackupFile(context, vm.chats)
                                        }
                                        if (fileRes.isSuccess) {
                                            val f = fileRes.getOrThrow()
                                            GuruPdfGenerator.shareFileExternally(
                                                context, f, "application/json", "Smart Focus AI Backup",
                                                targetPackage = if (driveInstalled) GoogleCloudConnector.PKG_GOOGLE_DRIVE else null
                                            )
                                        }
                                    }
                                },
                                border = BorderStroke(1.dp, FocusPalette.BorderStrong),
                                shape = RoundedCornerShape(11.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, tint = FocusPalette.TextPrimary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Send Backup to Drive App", color = FocusPalette.TextPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = { showSetupGuide = !showSetupGuide }) {
                                Text(if (showSetupGuide) "Hide Guide" else "Setup Guide", color = FocusPalette.Cyan, fontSize = 11.5.sp)
                            }
                        }

                        if (showSetupGuide) {
                            Surface(
                                color = FocusPalette.BgElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, FocusPalette.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text("2-Minute Free Google Cloud Client ID Setup", color = FocusPalette.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        "1. Open Google Cloud Console → Create Project → Enable “Google Drive API”.\n" +
                                            "2. OAuth Consent Screen → External → Add your Gmail as Test User.\n" +
                                            "3. Credentials → Create OAuth Client ID → choose Android (package: com.smartfocusai.app) or iOS/Desktop.\n" +
                                            "4. Redirect URI: ${GoogleCloudConnector.OAUTH_REDIRECT_URI}\n" +
                                            "5. Paste the Client ID above & tap Sign in with Google.",
                                        color = FocusPalette.TextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        MiniActionChip(
                                            icon = Icons.Default.OpenInNew,
                                            label = "Open Cloud Console",
                                            tint = FocusPalette.Cyan,
                                            onClick = { openExternalWebUrlSafe(context, GoogleCloudConnector.GOOGLE_CLOUD_CONSOLE_URL) }
                                        )
                                        MiniActionChip(
                                            icon = Icons.Default.ContentCopy,
                                            label = "Copy Redirect URI",
                                            tint = FocusPalette.TextSecondary,
                                            onClick = { copyToClipboard(context, "Redirect URI", GoogleCloudConnector.OAUTH_REDIRECT_URI) }
                                        )
                                    }
                                    TextButton(onClick = { showAdvancedOAuth = !showAdvancedOAuth }, contentPadding = PaddingValues(0.dp)) {
                                        Text(
                                            if (showAdvancedOAuth) "Hide Manual Token Option" else "Or paste OAuth Access Token directly ›",
                                            color = FocusPalette.TextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                    if (showAdvancedOAuth) {
                                        OutlinedTextField(
                                            value = manualTokenDraft,
                                            onValueChange = { manualTokenDraft = it },
                                            label = { Text("OAuth Access Token (ya29...)", fontSize = 11.sp) },
                                            singleLine = true,
                                            colors = connectorTextFieldColors(),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    busyLabel = "Verifying Google token..."
                                                    val r = withContext(Dispatchers.IO) {
                                                        GoogleCloudConnector.connectWithManualToken(context, manualTokenDraft)
                                                    }
                                                    busyLabel = ""
                                                    if (r.isSuccess) {
                                                        account = r.getOrThrow()
                                                        manualTokenDraft = ""
                                                        vm.refreshConnectorState()
                                                        bannerIsError = false
                                                        bannerMsg = "Connected ${account.email.ifBlank { "Google Drive" }}!"
                                                    } else {
                                                        bannerIsError = true
                                                        bannerMsg = r.exceptionOrNull()?.message ?: "Invalid token."
                                                    }
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Emerald),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Verify & Connect", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. AUTO WEB SEARCH & REAL WEB IMAGES CONNECTOR
        item {
            ConnectorSectionCard(
                title = "Web Search & Real Study Images",
                subtitle = if (vm.savedTavilyKey.isNotBlank()) {
                    "Tavily API Connected · + Wikipedia & Wikimedia Diagrams"
                } else {
                    "Free Wikipedia + DuckDuckGo Active · Add Tavily key for richer web"
                },
                icon = Icons.Default.Language,
                tint = FocusPalette.Blue,
                badgeText = "ACTIVE",
                badgeColor = FocusPalette.Emerald
            ) {
                ConnectorToggleRow(
                    title = "Auto Web Search in AI Chat",
                    subtitle = "AI automatically searches web facts before answering",
                    checked = vm.autoWebSearchEnabled,
                    onCheckedChange = { vm.toggleAutoWebSearch(it) },
                    accent = FocusPalette.Blue
                )
                HorizontalDivider(color = FocusPalette.Border.copy(alpha = 0.6f))
                ConnectorToggleRow(
                    title = "Real Web Photos for Explanations",
                    subtitle = "Shows real diagrams (never AI-generated unless you ask)",
                    checked = vm.autoWebImagesEnabled,
                    onCheckedChange = { vm.toggleAutoWebImages(it) },
                    accent = FocusPalette.Cyan
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniActionChip(
                        icon = Icons.Default.OpenInNew,
                        label = if (vm.savedTavilyKey.isNotBlank()) "Manage Tavily Key" else "Add Tavily API Key",
                        tint = FocusPalette.Blue,
                        onClick = onOpenSettings
                    )
                }
            }
        }

        // 3. GOOGLE KEEP NOTES CONNECTOR
        item {
            ConnectorSectionCard(
                title = "Google Keep (Notes)",
                subtitle = if (keepInstalled) {
                    "Google Keep app detected · Available in ⋮ menu on every AI answer"
                } else {
                    "Uses Share Sheet to save notes · Install Google Keep for 1-tap direct add"
                },
                icon = Icons.Default.NoteAdd,
                tint = FocusPalette.Amber,
                badgeText = if (keepInstalled) "CONNECTED" else "READY",
                badgeColor = if (keepInstalled) FocusPalette.Emerald else FocusPalette.Amber
            ) {
                Text(
                    text = "Tap ⋮ under any AI reply → Send to Google Keep to add clean formatted notes directly into Google Keep. When Google Cloud is signed in, you can also save as a Google Doc in your 15 GB Drive.",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniActionChip(
                        icon = Icons.Default.NoteAdd,
                        label = "Test Send to Google Keep",
                        tint = FocusPalette.Amber,
                        onClick = {
                            GoogleCloudConnector.sendNoteToGoogleKeep(
                                context,
                                "Smart Focus AI Note",
                                "Connected successfully! You can now send any AI study answer directly to Google Keep."
                            )
                        }
                    )
                }
            }
        }

        // 4. GOOGLE SLIDES CONNECTOR
        item {
            ConnectorSectionCard(
                title = "Google Slides (.pptx & Cloud)",
                subtitle = when {
                    account.isOAuthConnected -> "Direct Cloud Google Slides + Offline .pptx export active"
                    slidesInstalled -> "Google Slides app detected · Opens auto-split 16:9 decks directly"
                    else -> "Generates 16:9 .pptx presentations saved to Downloads/SmartFocusAI"
                },
                icon = Icons.Default.Slideshow,
                tint = Color(0xFFFBBF24),
                badgeText = if (account.isOAuthConnected || slidesInstalled) "CONNECTED" else "READY",
                badgeColor = FocusPalette.Emerald
            ) {
                Text(
                    text = "Tap ⋮ under any AI answer → Create Google Slides — or write “iska Google Slides bana do” in chat — to auto-split headings into crisp widescreen slides.",
                    color = FocusPalette.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }
        }

        // 4b. DIRECT GOOGLE CHAT & CONNECTED AI APPS (NO-OPEN MODE)
        item {
            var chatAppsTick by remember { mutableIntStateOf(0) }
            val chatAiApps = remember(chatAppsTick) {
                InstalledAiAppBridge.discoverInstalledAiApps(context, taskType = DelegationTaskType.CHAT)
            }
            val accReady = AccessibilityHelper.isEnabled(context)
            val overlayReady = AccessibilityHelper.hasOverlayPermission(context)
            val mediaReady = InstalledAiAppBridge.hasMediaImagesPermission(context)
            val seamlessReady = vm.seamlessCoverEnabled && accReady && overlayReady
            val isDirectGoogle = vm.chatRouteMode == AiChatRouteMode.GOOGLE_DIRECT

            ConnectorSectionCard(
                title = "Direct Google & Connected AI Apps",
                subtitle = "Answers & generates images directly inside AI Tutor chat — no external app screen opens & zero API key limit",
                icon = Icons.Default.PhoneAndroid,
                tint = if (isDirectGoogle) FocusPalette.Emerald else FocusPalette.Cyan,
                badgeText = when {
                    isDirectGoogle -> "GOOGLE · NO-OPEN"
                    seamlessReady -> "SILENT ON"
                    else -> "IN-APP SAFE"
                },
                badgeColor = FocusPalette.Emerald
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiChatRouteMode.entries.forEach { mode ->
                        val selected = vm.chatRouteMode == mode
                        val modeTint = if (mode == AiChatRouteMode.GOOGLE_DIRECT) FocusPalette.Emerald else FocusPalette.Cyan
                        Surface(
                            color = if (selected) modeTint.copy(alpha = 0.14f) else FocusPalette.BgElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) modeTint else FocusPalette.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.updateChatRouteMode(mode) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mode.label, color = FocusPalette.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(mode.subtitle, color = FocusPalette.TextMuted, fontSize = 10.5.sp)
                                }
                                if (selected) {
                                    Icon(Icons.Default.Check, contentDescription = "Selected", tint = modeTint, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = FocusPalette.Border.copy(alpha = 0.5f),
                        modifier = Modifier.padding(vertical = 3.dp)
                    )

                    ConnectorToggleRow(
                        title = "Silent Background Sync (Never Show App)",
                        subtitle = if (accReady && overlayReady) {
                            if (mediaReady) {
                                "Ready — Gemini / ChatGPT / Google run behind AI Tutor's screen & deliver replies/images straight into chat"
                            } else {
                                "Active for Chat & PDF · Allow Photos access to auto-import images from Gemini/ChatGPT silently"
                            }
                        } else {
                            "Off — AI Tutor stays 100% inside chat via direct keyless cloud (zero app opens). Turn on Accessibility + Overlay to also link installed Gemini/ChatGPT silently."
                        },
                        checked = vm.seamlessCoverEnabled,
                        onCheckedChange = { vm.updateSeamlessCoverEnabled(it) },
                        accent = FocusPalette.Emerald
                    )

                    if (vm.seamlessCoverEnabled && (!accReady || !overlayReady)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!accReady) {
                                MiniActionChip(
                                    icon = Icons.Default.OpenInNew,
                                    label = "Enable Accessibility",
                                    tint = FocusPalette.Amber
                                ) {
                                    AccessibilityHelper.openSettings(context)
                                }
                            }
                            if (!overlayReady) {
                                MiniActionChip(
                                    icon = Icons.Default.OpenInNew,
                                    label = "Enable Overlay",
                                    tint = FocusPalette.Cyan
                                ) {
                                    AccessibilityHelper.openOverlaySettings(context)
                                }
                            }
                        }
                    }

                    if (chatAiApps.isNotEmpty()) {
                        Text(
                            text = "Preferred Chat / PDF AI (tap to set #1 · ChatGPT default):",
                            color = FocusPalette.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            chatAiApps.forEachIndexed { idx, app ->
                                val isPrimary = idx == 0 && !app.isLimited
                                Surface(
                                    color = when {
                                        app.isLimited -> FocusPalette.Rose.copy(alpha = 0.12f)
                                        isPrimary -> FocusPalette.Emerald.copy(alpha = 0.18f)
                                        else -> FocusPalette.BgElevated
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            app.isLimited -> FocusPalette.Rose.copy(alpha = 0.5f)
                                            isPrimary -> FocusPalette.Emerald
                                            else -> FocusPalette.Border
                                        }
                                    ),
                                    modifier = Modifier.clickable {
                                        if (app.isLimited) {
                                            InstalledAiAppBridge.clearAppLimit(context, app.packageName)
                                            Toast.makeText(context, "${app.displayName} limit cleared", Toast.LENGTH_SHORT).show()
                                        } else {
                                            InstalledAiAppBridge.setPreferredChatAiApp(context, app.packageName)
                                            vm.refreshDetectedChatAiName()
                                            Toast.makeText(context, "${app.displayName} set as #1 Chat AI", Toast.LENGTH_SHORT).show()
                                        }
                                        chatAppsTick++
                                    }
                                ) {
                                    Text(
                                        text = when {
                                            app.isLimited -> "${app.displayName} (Limit)"
                                            isPrimary -> "★ ${app.displayName}"
                                            else -> app.displayName
                                        },
                                        color = when {
                                            app.isLimited -> FocusPalette.Rose
                                            isPrimary -> FocusPalette.Emerald
                                            else -> FocusPalette.TextSecondary
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "No chat AI apps detected yet. Install ChatGPT or Google Gemini to chat & build PDFs without an API key.",
                            color = FocusPalette.TextMuted,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
        }

        // 5. AI IMAGE ENGINE (MERGED INTO AI CHAT — DELEGATES TO INSTALLED PHONE AI APPS)
        item {
            var aiAppsRefreshTick by remember { mutableIntStateOf(0) }
            val installedAiApps = remember(aiAppsRefreshTick) {
                InstalledAiAppBridge.discoverInstalledAiApps(context)
            }
            val anyLimited = installedAiApps.any { it.isLimited }

            ConnectorSectionCard(
                title = "AI Image Engine (In-Chat)",
                subtitle = "Auto in AI Chat (no toggle needed) — hands off to installed AI apps & switches on limit",
                icon = Icons.Default.Image,
                tint = FocusPalette.Violet,
                badgeText = if (vm.imageGenEngine == ImageGenEngine.PHONE_AI_APPS) {
                    "${installedAiApps.size} AI APPS"
                } else {
                    "BUILT-IN"
                },
                badgeColor = FocusPalette.Violet
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ImageGenEngine.entries.forEach { engine ->
                        val selected = vm.imageGenEngine == engine
                        Surface(
                            color = if (selected) FocusPalette.Violet.copy(alpha = 0.16f) else FocusPalette.BgElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) FocusPalette.Violet else FocusPalette.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.updateImageGenEngine(engine) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(engine.label, color = FocusPalette.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(engine.subtitle, color = FocusPalette.TextMuted, fontSize = 10.5.sp)
                                }
                                if (selected) {
                                    Icon(Icons.Default.Check, contentDescription = "Selected", tint = FocusPalette.Violet, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = FocusPalette.Border.copy(alpha = 0.5f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Detected AI Apps on Phone (${installedAiApps.size})",
                            color = FocusPalette.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (anyLimited) {
                                MiniActionChip(
                                    icon = Icons.Default.Refresh,
                                    label = "Reset Limits",
                                    tint = FocusPalette.Amber
                                ) {
                                    InstalledAiAppBridge.clearAllLimits(context)
                                    aiAppsRefreshTick++
                                    Toast.makeText(context, "Cleared AI app limit cooldowns", Toast.LENGTH_SHORT).show()
                                }
                            }
                            MiniActionChip(
                                icon = Icons.Default.Refresh,
                                label = "Scan",
                                tint = FocusPalette.Cyan
                            ) {
                                aiAppsRefreshTick++
                            }
                        }
                    }

                    if (installedAiApps.isEmpty()) {
                        Text(
                            text = "No supported AI apps detected on this phone yet (Gemini, ChatGPT, Copilot, Grok, Meta AI, Canva, etc.). AI Tutor will automatically use the built-in image generator.",
                            color = FocusPalette.TextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp
                        )
                    } else {
                        Text(
                            text = "Tap any app to make it #1 primary. If an app hits its daily limit, AI Tutor automatically switches to the next app in this list.",
                            color = FocusPalette.TextMuted,
                            fontSize = 10.5.sp,
                            lineHeight = 14.5.sp
                        )
                        installedAiApps.forEachIndexed { idx, app ->
                            val isPrimary = idx == 0 && !app.isLimited
                            Surface(
                                color = if (app.isLimited) FocusPalette.Rose.copy(alpha = 0.08f) else FocusPalette.BgElevated,
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        app.isLimited -> FocusPalette.Rose.copy(alpha = 0.45f)
                                        isPrimary -> FocusPalette.Emerald.copy(alpha = 0.55f)
                                        else -> FocusPalette.Border
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (app.isLimited) {
                                            InstalledAiAppBridge.clearAppLimit(context, app.packageName)
                                            Toast.makeText(context, "${app.displayName} limit cleared", Toast.LENGTH_SHORT).show()
                                        } else {
                                            InstalledAiAppBridge.setPreferredAiApp(context, app.packageName)
                                            Toast.makeText(context, "${app.displayName} set as primary AI app", Toast.LENGTH_SHORT).show()
                                        }
                                        aiAppsRefreshTick++
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        color = if (isPrimary) FocusPalette.Emerald else FocusPalette.TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(24.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.displayName + if (app.isPreinstalled) " · Preinstalled" else "",
                                            color = FocusPalette.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (app.isLimited) {
                                                "Limit reached · ${InstalledAiAppBridge.formatCooldownRemaining(app.limitExpiresAtMs)} (tap to reset)"
                                            } else if (isPrimary) {
                                                "Primary image generator"
                                            } else {
                                                "Auto-backup on limit"
                                            },
                                            color = if (app.isLimited) FocusPalette.Rose else FocusPalette.TextMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Surface(
                                        color = if (app.isLimited) FocusPalette.Rose.copy(alpha = 0.2f) else FocusPalette.Emerald.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = if (app.isLimited) "LIMIT" else if (isPrimary) "ACTIVE" else "READY",
                                            color = if (app.isLimited) FocusPalette.Rose else FocusPalette.Emerald,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectorSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    badgeText: String,
    badgeColor: Color,
    content: @Composable () -> Unit
) {
    Surface(
        color = FocusPalette.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, FocusPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(tint.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = FocusPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(subtitle, color = FocusPalette.TextMuted, fontSize = 11.sp, lineHeight = 14.5.sp)
                }
                Surface(
                    color = badgeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun ConnectorToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = FocusPalette.TextPrimary, fontSize = 12.8.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = FocusPalette.TextMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent,
                uncheckedThumbColor = FocusPalette.TextMuted,
                uncheckedTrackColor = FocusPalette.Card
            )
        )
    }
}

@Composable
private fun connectorTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = FocusPalette.TextPrimary,
    unfocusedTextColor = FocusPalette.TextPrimary,
    focusedBorderColor = FocusPalette.Cyan,
    unfocusedBorderColor = FocusPalette.Border,
    focusedLabelColor = FocusPalette.Cyan,
    unfocusedLabelColor = FocusPalette.TextMuted,
    focusedPlaceholderColor = FocusPalette.TextMuted,
    unfocusedPlaceholderColor = FocusPalette.TextMuted,
    cursorColor = FocusPalette.Cyan,
    focusedContainerColor = FocusPalette.BgElevated,
    unfocusedContainerColor = FocusPalette.BgElevated
)

/**
 * Full-screen Device Load Warning Flash Screen displayed before AI Tutor hands off image
 * generation to an installed AI app on the phone (e.g. Gemini, ChatGPT, Copilot, Grok).
 * Shows real-time RAM usage, clear Hinglish/English load notice, installed AI app backup queue,
 * and an automatic launch countdown (plus 1-tap Switch App / Use Light Built-in AI / Cancel).
 */
@Composable
internal fun AiDelegationFlashOverlay(
    pending: PendingFlashDelegation,
    onLaunchApp: (InstalledAiAppInfo) -> Unit,
    onUseBuiltInLightAi: () -> Unit,
    onCancel: () -> Unit
) {
    var selectedApp by remember(pending) { mutableStateOf(pending.targetApp) }
    var autoLaunchPaused by remember(pending) { mutableStateOf(false) }
    val totalCountdownMs = if (pending.loadInfo.level == DeviceLoadLevel.HIGH) 4_200L else 2_400L
    var progress by remember(pending) { mutableFloatStateOf(0f) }

    LaunchedEffect(pending, selectedApp, autoLaunchPaused) {
        if (autoLaunchPaused) return@LaunchedEffect
        val steps = 30
        val stepDelay = totalCountdownMs / steps
        for (i in 1..steps) {
            delay(stepDelay)
            progress = i.toFloat() / steps.toFloat()
        }
        onLaunchApp(selectedApp)
    }

    val loadTint = when (pending.loadInfo.level) {
        DeviceLoadLevel.HIGH -> FocusPalette.Rose
        DeviceLoadLevel.MODERATE -> FocusPalette.Amber
        DeviceLoadLevel.LOW -> FocusPalette.Emerald
    }
    val nextAlternative = pending.allInstalledApps.firstOrNull {
        !it.isLimited && it.packageName != selectedApp.packageName
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xF5070B14),
                            Color(0xF80D1528),
                            Color(0xFA060A12)
                        )
                    )
                )
                .padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .background(FocusPalette.Surface, RoundedCornerShape(26.dp))
                    .border(1.5.dp, loadTint.copy(alpha = 0.65f), RoundedCornerShape(26.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Warning Flash Pill
                Surface(
                    color = loadTint.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, loadTint.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (pending.loadInfo.level == DeviceLoadLevel.HIGH) Icons.Default.Warning else Icons.Default.Bolt,
                            contentDescription = null,
                            tint = loadTint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "DEVICE LOAD NOTICE · ${pending.loadInfo.level.label.uppercase()}",
                            color = loadTint,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                    }
                }

                // Glowing icon badge
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    FocusPalette.Violet.copy(alpha = 0.35f),
                                    loadTint.copy(alpha = 0.28f)
                                )
                            ),
                            RoundedCornerShape(20.dp)
                        )
                        .border(1.5.dp, FocusPalette.Violet.copy(alpha = 0.7f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Headline (no "Opening / Redirecting" wording)
                Text(
                    text = when {
                        pending.taskType == DelegationTaskType.CHAT -> "AI Tutor · Syncing ${selectedApp.displayName}"
                        pending.taskType == DelegationTaskType.PDF -> "AI Tutor · Building PDF"
                        pending.isRefinement -> "AI Tutor · Upgrading Image"
                        else -> "AI Tutor · Creating Image"
                    },
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )

                // Bilingual phone load warning explanation
                Text(
                    text = when (pending.taskType) {
                        DelegationTaskType.CHAT ->
                            "Aapke phone par thoda extra load (RAM, CPU & battery) aa sakta hai kyunki AI Tutor installed ${selectedApp.displayName} se bina API key jawab la raha hai."
                        DelegationTaskType.PDF ->
                            "Aapke phone par thoda extra load (RAM, CPU & battery) aa sakta hai — ${selectedApp.displayName} se notes lekar seedha A4 PDF banaya jayega."
                        DelegationTaskType.IMAGE ->
                            "Aapke phone par thoda extra load (RAM, CPU & battery) aa sakta hai kyunki AI Tutor installed AI app (${selectedApp.displayName}) ko run karke image generate karwa raha hai."
                    },
                    color = FocusPalette.TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.5.sp,
                    textAlign = TextAlign.Center
                )

                if (pending.reasonBanner.isNotBlank()) {
                    Surface(
                        color = FocusPalette.Cyan.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = pending.reasonBanner,
                            color = FocusPalette.Cyan,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Live Phone RAM & Load card
                Surface(
                    color = FocusPalette.BgElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border),
                    modifier = Modifier.fillMaxWidth()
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Memory, contentDescription = null, tint = loadTint, modifier = Modifier.size(15.dp))
                                Text(
                                    text = "Live Phone RAM",
                                    color = FocusPalette.TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = if (pending.loadInfo.totalBytes > 0L) {
                                    "${pending.loadInfo.freeGbText} free / ${pending.loadInfo.totalGbText}"
                                } else {
                                    pending.loadInfo.level.label
                                },
                                color = loadTint,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (pending.loadInfo.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { (pending.loadInfo.usedPercent / 100f).coerceIn(0f, 1f) },
                                color = loadTint,
                                trackColor = FocusPalette.Card,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                        Text(
                            text = when (pending.loadInfo.level) {
                                DeviceLoadLevel.HIGH -> "High memory usage detected — heavy lag ho to neeche “Light Built-in AI” choose karein."
                                DeviceLoadLevel.MODERATE -> "Moderate load — background apps thode slow ho sakte hain jab image ban rahi ho."
                                DeviceLoadLevel.LOW -> "Plenty of free RAM available — smooth image handoff ready."
                            },
                            color = FocusPalette.TextMuted,
                            fontSize = 10.5.sp,
                            lineHeight = 14.5.sp
                        )
                    }
                }

                // Prompt preview
                Surface(
                    color = FocusPalette.Card,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, FocusPalette.Border.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = when {
                                pending.taskType == DelegationTaskType.CHAT -> "CHAT PROMPT (AUTO-COPIED)"
                                pending.taskType == DelegationTaskType.PDF -> "PDF NOTES PROMPT (AUTO-COPIED)"
                                pending.attemptNumber > 1 -> "IMPROVED PROMPT · ATTEMPT #${pending.attemptNumber}"
                                else -> "IMAGE PROMPT (AUTO-COPIED)"
                            },
                            color = FocusPalette.Violet,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = pending.fullImagePrompt,
                            color = FocusPalette.TextPrimary,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 16.sp
                        )
                    }
                }

                // Installed AI apps queue selector (tap any app to switch)
                if (pending.allInstalledApps.size > 1) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Installed AI Queue (auto-switches on limit):",
                            color = FocusPalette.TextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pending.allInstalledApps.forEach { app ->
                                val isChosen = app.packageName == selectedApp.packageName
                                Surface(
                                    color = when {
                                        app.isLimited -> FocusPalette.Rose.copy(alpha = 0.1f)
                                        isChosen -> FocusPalette.Violet.copy(alpha = 0.25f)
                                        else -> FocusPalette.BgElevated
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            app.isLimited -> FocusPalette.Rose.copy(alpha = 0.4f)
                                            isChosen -> FocusPalette.Violet
                                            else -> FocusPalette.Border
                                        }
                                    ),
                                    modifier = Modifier.clickable {
                                        autoLaunchPaused = true
                                        selectedApp = app
                                    }
                                ) {
                                    Text(
                                        text = if (app.isLimited) "${app.displayName} (Limit)" else app.displayName,
                                        color = when {
                                            app.isLimited -> FocusPalette.Rose
                                            isChosen -> Color.White
                                            else -> FocusPalette.TextSecondary
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Smooth auto-launch countdown bar
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { if (autoLaunchPaused) 0f else progress },
                        color = FocusPalette.Violet,
                        trackColor = FocusPalette.BgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                    Text(
                        text = if (autoLaunchPaused) {
                            "Auto-launch paused — tap below when ready."
                        } else if (pending.taskType == DelegationTaskType.IMAGE) {
                            "Auto-starting ${selectedApp.displayName}… (Image banne par Save ya Share → Smart Focus AI karein)"
                        } else {
                            "Auto-starting ${selectedApp.displayName}… (Seamless No-Open mode ke liye Connectors mein Accessibility + Overlay ON karein)"
                        },
                        color = FocusPalette.TextMuted,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Primary launch button
                Button(
                    onClick = { onLaunchApp(selectedApp) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FocusPalette.Violet)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (pending.taskType == DelegationTaskType.IMAGE) {
                            "Generate via ${selectedApp.displayName}"
                        } else {
                            "Sync with ${selectedApp.displayName}"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                }

                // Secondary controls row: Switch Next AI + Light Built-in AI (for Image)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (nextAlternative != null) {
                        OutlinedButton(
                            onClick = {
                                autoLaunchPaused = true
                                selectedApp = nextAlternative
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            border = BorderStroke(1.dp, FocusPalette.Cyan.copy(alpha = 0.55f))
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = FocusPalette.Cyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = nextAlternative.displayName,
                                color = FocusPalette.Cyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pending.taskType == DelegationTaskType.IMAGE) {
                        OutlinedButton(
                            onClick = onUseBuiltInLightAi,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            border = BorderStroke(1.dp, FocusPalette.Emerald.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "Light Built-in AI",
                                color = FocusPalette.Emerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                ) {
                    Text("Cancel", color = FocusPalette.TextMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

/**
 * Compact inline banner inside AI Tutor chat while waiting for an image created in an installed AI app.
 * Lets the user auto-import / pick the generated image, re-open the AI app, mark its limit reached
 * to instantly auto-switch to the next installed AI app, or fall back to lightweight built-in AI.
 */
@Composable
internal fun ActiveAiDelegationBannerCard(
    session: ActiveAiDelegationSession,
    onImportImage: () -> Unit,
    onPasteTextReply: () -> Unit = {},
    onReopenApp: () -> Unit,
    onMarkLimitSwitchNext: () -> Unit,
    onUseBuiltInFallback: () -> Unit,
    canTryApiKey: Boolean = false,
    onTryApiKey: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val isImage = session.taskType == DelegationTaskType.IMAGE
    val isPdf = session.taskType == DelegationTaskType.PDF
    Surface(
        color = FocusPalette.Card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isImage) FocusPalette.Violet.copy(alpha = 0.6f) else FocusPalette.Cyan.copy(alpha = 0.65f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when (session.taskType) {
                        DelegationTaskType.IMAGE -> Icons.Default.AutoAwesome
                        DelegationTaskType.PDF -> Icons.Default.PictureAsPdf
                        DelegationTaskType.CHAT -> Icons.Default.PhoneAndroid
                    },
                    contentDescription = null,
                    tint = if (isImage) FocusPalette.Violet else FocusPalette.Cyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (session.taskType) {
                            DelegationTaskType.IMAGE -> "Image via ${session.targetAppName}" + if (session.attemptNumber > 1) " (#${session.attemptNumber})" else ""
                            DelegationTaskType.PDF -> "PDF via ${session.targetAppName}"
                            DelegationTaskType.CHAT -> "Chat via ${session.targetAppName}"
                        },
                        color = FocusPalette.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = session.lastStatusNote.ifBlank {
                            if (isImage) {
                                "Download/Save image or tap Share → Smart Focus AI to show it in chat."
                            } else if (isPdf) {
                                "Copy reply & tap Paste → Build PDF, or Share → Smart Focus AI."
                            } else {
                                "Copy reply & tap Paste Reply, or Share → Smart Focus AI."
                            }
                        },
                        color = FocusPalette.TextMuted,
                        fontSize = 10.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = FocusPalette.TextMuted, modifier = Modifier.size(15.dp))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isImage) {
                    MiniActionChip(
                        icon = Icons.Default.PhotoLibrary,
                        label = "Show Image",
                        tint = FocusPalette.Emerald,
                        onClick = onImportImage
                    )
                } else {
                    MiniActionChip(
                        icon = Icons.Default.ContentPaste,
                        label = if (isPdf) "Paste → Build PDF" else "Paste Reply",
                        tint = FocusPalette.Emerald,
                        onClick = onPasteTextReply
                    )
                }
                MiniActionChip(
                    icon = Icons.Default.OpenInNew,
                    label = "Re-open ${session.targetAppName}",
                    tint = FocusPalette.Violet,
                    onClick = onReopenApp
                )
                MiniActionChip(
                    icon = Icons.Default.SwapHoriz,
                    label = "Limit → Next AI",
                    tint = FocusPalette.Amber,
                    onClick = onMarkLimitSwitchNext
                )
                if (isImage) {
                    MiniActionChip(
                        icon = Icons.Default.Bolt,
                        label = "Built-in AI",
                        tint = FocusPalette.Cyan,
                        onClick = onUseBuiltInFallback
                    )
                } else if (canTryApiKey) {
                    MiniActionChip(
                        icon = Icons.Default.Bolt,
                        label = "Use API Key",
                        tint = FocusPalette.Cyan,
                        onClick = onTryApiKey
                    )
                }
            }
        }
    }
}
