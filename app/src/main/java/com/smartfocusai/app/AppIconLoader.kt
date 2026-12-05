package com.smartfocusai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private const val MAX_ICON_PX = 96

private object AppIconCache {
    // Bounded memory cache of small 96x96 launcher icons (~36 KB each, max ~3.5 MB).
    private val cache = LruCache<String, ImageBitmap>(100)

    fun get(packageName: String): ImageBitmap? = cache.get(packageName)

    fun loadOrNull(context: Context, packageName: String): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val rawW = drawable.intrinsicWidth.takeIf { it > 0 } ?: MAX_ICON_PX
            val rawH = drawable.intrinsicHeight.takeIf { it > 0 } ?: MAX_ICON_PX
            val scale = minOf(1f, MAX_ICON_PX.toFloat() / maxOf(rawW, rawH).toFloat())
            val w = (rawW * scale).toInt().coerceIn(24, MAX_ICON_PX)
            val h = (rawH * scale).toInt().coerceIn(24, MAX_ICON_PX)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            val imageBitmap = bitmap.asImageBitmap()
            cache.put(packageName, imageBitmap)
            imageBitmap
        } catch (_: Exception) {
            null
        }
    }
}

@Composable
internal fun AppIconBadge(
    packageName: String,
    appName: String,
    size: Dp = 36.dp,
    cornerRadius: Dp = 10.dp,
    iconAlpha: Float = 1f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var icon by remember(packageName) { mutableStateOf(AppIconCache.get(packageName)) }
    LaunchedEffect(packageName) {
        if (icon == null && packageName.isNotBlank()) {
            icon = withContext(Dispatchers.IO) {
                AppIconCache.loadOrNull(context.applicationContext, packageName)
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val currentIcon = icon
    if (currentIcon != null) {
        Image(
            bitmap = currentIcon,
            contentDescription = appName,
            modifier = modifier
                .size(size)
                .clip(shape)
                .alpha(iconAlpha)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(FocusPalette.CardSoft)
                .alpha(iconAlpha),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = appName.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" },
                color = Color.White,
                fontSize = (size.value * 0.38f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
