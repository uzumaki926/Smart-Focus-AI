package com.smartfocusai.app

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

/**
 * Full-screen pinch-to-zoom & pan viewer for user-attached local photos inside chat bubbles.
 */
@Composable
internal fun LocalPhotoZoomDialog(
    imagePath: String,
    onDismiss: () -> Unit
) {
    var bitmap by remember(imagePath) { mutableStateOf<Bitmap?>(null) }
    var loaded by remember(imagePath) { mutableStateOf(false) }
    var scale by remember(imagePath) { mutableFloatStateOf(1f) }
    var offsetX by remember(imagePath) { mutableFloatStateOf(0f) }
    var offsetY by remember(imagePath) { mutableFloatStateOf(0f) }

    LaunchedEffect(imagePath) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { AiTutorStorage.decodeThumbnail(imagePath, maxDimPx = 2200) }.getOrNull()
        }
        loaded = true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF5060911))
                .pointerInput(imagePath) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        if (nextScale > 1.02f) {
                            val maxX = size.width * (nextScale - 1f) * 0.55f
                            val maxY = size.height * (nextScale - 1f) * 0.55f
                            offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
                .pointerInput(imagePath) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Full screen photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                            translationY = offsetY
                        }
                )
            } else if (loaded) {
                Text(
                    text = "Photo file is no longer available on device.",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                CircularProgressIndicator(
                    color = FocusPalette.Emerald,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (scale > 1.05f) "Zoom ${(scale * 100).toInt()}% · Double-tap to reset"
                    else "Pinch or double-tap to zoom",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .background(Color.White.copy(alpha = 0.14f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close viewer", tint = Color.White)
                }
            }
        }
    }
}

private enum class CropDragHandle {
    NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE
}

/**
 * Lightweight, zero-dependency Compose photo Crop & Rotate dialog so students can zoom-crop
 * directly onto specific questions (e.g. Q3(i) or Q1(iii)) for up to 4× sharper Vision AI OCR.
 */
@Composable
internal fun PhotoCropRotateDialog(
    imagePath: String,
    accent: Color,
    onDismiss: () -> Unit,
    onApply: (leftFrac: Float, topFrac: Float, rightFrac: Float, bottomFrac: Float, rotateDegrees: Int) -> Unit
) {
    var baseBitmap by remember(imagePath) { mutableStateOf<Bitmap?>(null) }
    var rotatedBitmap by remember(imagePath) { mutableStateOf<Bitmap?>(null) }
    var rotateDeg by remember(imagePath) { mutableIntStateOf(0) }
    var leftF by remember(imagePath) { mutableFloatStateOf(0f) }
    var topF by remember(imagePath) { mutableFloatStateOf(0f) }
    var rightF by remember(imagePath) { mutableFloatStateOf(1f) }
    var bottomF by remember(imagePath) { mutableFloatStateOf(1f) }

    LaunchedEffect(imagePath) {
        val loaded = withContext(Dispatchers.IO) {
            AiTutorStorage.decodeThumbnail(imagePath, maxDimPx = 1440)
        }
        val prevBase = baseBitmap
        val prevRot = rotatedBitmap
        rotatedBitmap = null
        baseBitmap = loaded
        if (prevRot != null && prevRot !== prevBase && !prevRot.isRecycled) {
            runCatching { prevRot.recycle() }
        }
        if (prevBase != null && prevBase !== loaded && !prevBase.isRecycled) {
            runCatching { prevBase.recycle() }
        }
    }

    LaunchedEffect(baseBitmap, rotateDeg) {
        val src = baseBitmap ?: return@LaunchedEffect
        val norm = ((rotateDeg % 360) + 360) % 360
        val nextRot = if (norm == 0) {
            null
        } else {
            withContext(Dispatchers.Default) {
                if (src.isRecycled) null
                else runCatching {
                    val m = Matrix().apply { postRotate(norm.toFloat()) }
                    Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
                }.getOrNull()
            }
        }
        val prevRot = rotatedBitmap
        rotatedBitmap = nextRot
        if (prevRot != null && prevRot !== src && prevRot !== nextRot && !prevRot.isRecycled) {
            runCatching { prevRot.recycle() }
        }
    }

    DisposableEffect(imagePath) {
        onDispose {
            val rot = rotatedBitmap
            val base = baseBitmap
            rotatedBitmap = null
            baseBitmap = null
            if (rot != null && rot !== base && !rot.isRecycled) {
                runCatching { rot.recycle() }
            }
            if (base != null && !base.isRecycled) {
                runCatching { base.recycle() }
            }
        }
    }

    val displayBitmap = (rotatedBitmap ?: baseBitmap)?.takeUnless { it.isRecycled }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF8090D14))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Crop, contentDescription = null, tint = FocusPalette.Emerald, modifier = Modifier.size(20.dp))
                    Column {
                        Text("Crop & Rotate Photo", color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Crop to only the question you need — the AI gets a 4× sharper image",
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel", tint = Color.White)
                }
            }

            // Interactive crop canvas centered with exact bitmap aspect ratio
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val bmp = displayBitmap
                if (bmp == null) {
                    CircularProgressIndicator(color = FocusPalette.Emerald)
                } else {
                    val density = LocalDensity.current
                    val availW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val availH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                    val bmpAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                    val (fitW, fitH) = if (availW / availH > bmpAspect) {
                        (availH * bmpAspect) to availH
                    } else {
                        availW to (availW / bmpAspect)
                    }
                    val fitWDp = with(density) { fitW.toDp() }
                    val fitHDp = with(density) { fitH.toDp() }
                    val minFrac = 0.12f

                    var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }

                    Box(
                        modifier = Modifier
                            .size(fitWDp, fitHDp)
                            .pointerInput(rotateDeg, fitW, fitH) {
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        val lx = leftF * fitW
                                        val rx = rightF * fitW
                                        val ty = topF * fitH
                                        val by = bottomF * fitH
                                        val touchR = with(density) { 42.dp.toPx() }
                                        val dTL = hypot(pos.x - lx, pos.y - ty)
                                        val dTR = hypot(pos.x - rx, pos.y - ty)
                                        val dBL = hypot(pos.x - lx, pos.y - by)
                                        val dBR = hypot(pos.x - rx, pos.y - by)
                                        val best = minOf(dTL, dTR, dBL, dBR)
                                        activeHandle = when {
                                            best <= touchR && best == dTL -> CropDragHandle.TOP_LEFT
                                            best <= touchR && best == dTR -> CropDragHandle.TOP_RIGHT
                                            best <= touchR && best == dBL -> CropDragHandle.BOTTOM_LEFT
                                            best <= touchR && best == dBR -> CropDragHandle.BOTTOM_RIGHT
                                            pos.x in lx..rx && pos.y in ty..by -> CropDragHandle.MOVE
                                            else -> CropDragHandle.NONE
                                        }
                                    },
                                    onDragEnd = { activeHandle = CropDragHandle.NONE },
                                    onDragCancel = { activeHandle = CropDragHandle.NONE },
                                    onDrag = { change, drag ->
                                        change.consume()
                                        val dx = drag.x / fitW
                                        val dy = drag.y / fitH
                                        when (activeHandle) {
                                            CropDragHandle.TOP_LEFT -> {
                                                leftF = (leftF + dx).coerceIn(0f, rightF - minFrac)
                                                topF = (topF + dy).coerceIn(0f, bottomF - minFrac)
                                            }
                                            CropDragHandle.TOP_RIGHT -> {
                                                rightF = (rightF + dx).coerceIn(leftF + minFrac, 1f)
                                                topF = (topF + dy).coerceIn(0f, bottomF - minFrac)
                                            }
                                            CropDragHandle.BOTTOM_LEFT -> {
                                                leftF = (leftF + dx).coerceIn(0f, rightF - minFrac)
                                                bottomF = (bottomF + dy).coerceIn(topF + minFrac, 1f)
                                            }
                                            CropDragHandle.BOTTOM_RIGHT -> {
                                                rightF = (rightF + dx).coerceIn(leftF + minFrac, 1f)
                                                bottomF = (bottomF + dy).coerceIn(topF + minFrac, 1f)
                                            }
                                            CropDragHandle.MOVE -> {
                                                val w = rightF - leftF
                                                val h = bottomF - topF
                                                val nl = (leftF + dx).coerceIn(0f, 1f - w)
                                                val nt = (topF + dy).coerceIn(0f, 1f - h)
                                                leftF = nl
                                                rightF = nl + w
                                                topF = nt
                                                bottomF = nt + h
                                            }
                                            CropDragHandle.NONE -> Unit
                                        }
                                    }
                                )
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Crop preview",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val lx = leftF * size.width
                            val rx = rightF * size.width
                            val ty = topF * size.height
                            val by = bottomF * size.height
                            val mask = Color.Black.copy(alpha = 0.60f)

                            // Dark scrim outside selection box
                            drawRect(mask, Offset.Zero, Size(size.width, ty))
                            drawRect(mask, Offset(0f, by), Size(size.width, size.height - by))
                            drawRect(mask, Offset(0f, ty), Size(lx, by - ty))
                            drawRect(mask, Offset(rx, ty), Size(size.width - rx, by - ty))

                            // Selection border + subtle rule-of-thirds guides
                            val boxW = rx - lx
                            val boxH = by - ty
                            drawRect(
                                color = Color.White,
                                topLeft = Offset(lx, ty),
                                size = Size(boxW, boxH),
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                            val guideColor = Color.White.copy(alpha = 0.28f)
                            for (i in 1..2) {
                                val gx = lx + boxW * (i / 3f)
                                val gy = ty + boxH * (i / 3f)
                                drawLine(guideColor, Offset(gx, ty), Offset(gx, by), strokeWidth = 1.dp.toPx())
                                drawLine(guideColor, Offset(lx, gy), Offset(rx, gy), strokeWidth = 1.dp.toPx())
                            }

                            // 4 bright draggable corner handles
                            val r = 9.dp.toPx()
                            listOf(
                                Offset(lx, ty),
                                Offset(rx, ty),
                                Offset(lx, by),
                                Offset(rx, by)
                            ).forEach { corner ->
                                drawCircle(color = FocusPalette.Emerald, radius = r, center = corner)
                                drawCircle(color = Color.White, radius = r, center = corner, style = Stroke(2.dp.toPx()))
                            }
                        }
                    }
                }
            }

            // Quick rotate & half-page preset strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(99.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier.clickable {
                        rotateDeg = (rotateDeg + 90) % 360
                        leftF = 0f; topF = 0f; rightF = 1f; bottomF = 1f
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.RotateRight, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Text("Rotate 90°", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                val presets = listOf(
                    "Full" to floatArrayOf(0f, 0f, 1f, 1f),
                    "Top ½" to floatArrayOf(0f, 0f, 1f, 0.55f),
                    "Middle" to floatArrayOf(0f, 0.22f, 1f, 0.78f),
                    "Bottom ½" to floatArrayOf(0f, 0.45f, 1f, 1f)
                )
                presets.forEach { (label, rect) ->
                    Surface(
                        color = Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(99.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier.clickable {
                            leftF = rect[0]; topF = rect[1]; rightF = rect[2]; bottomF = rect[3]
                        }
                    ) {
                        Text(
                            text = label,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.30f))
                ) {
                    Text("Cancel", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { onApply(leftF, topF, rightF, bottomF, rotateDeg) },
                    enabled = displayBitmap != null,
                    modifier = Modifier.weight(1.4f).height(46.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Apply HD Crop", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
