package com.frameboost.app.ui.components

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.frameboost.app.util.MemoryPressureRegistry
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frameboost.app.ui.theme.ElectricCyan
import com.frameboost.app.ui.theme.ObsidianElevated
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object AppIconMemoryCache {
    private const val REGULAR_MAX_ENTRIES = 40
    private const val LOW_RAM_MAX_ENTRIES = 16

    private val maxEntries: Int
        get() = if (MemoryPressureRegistry.isLowRamProfile) LOW_RAM_MAX_ENTRIES else REGULAR_MAX_ENTRIES

    private val cache = LruCache<String, ImageBitmap>(maxEntries)

    init {
        MemoryPressureRegistry.registerTrimListener { level ->
            @Suppress("DEPRECATION")
            when {
                MemoryPressureRegistry.shouldEvictAll(level) -> cache.evictAll()
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> cache.trimToSize(maxEntries / 2)
            }
        }
    }

    fun get(packageName: String): ImageBitmap? = cache.get(packageName)

    fun put(packageName: String, bitmap: ImageBitmap) {
        cache.put(packageName, bitmap)
    }
}

/**
 * Loads an installed application icon asynchronously on [Dispatchers.IO] into a bounded
 * 96x96 memory cache, falling back gracefully when unavailable (e.g., Compose previews or tests).
 */
@Composable
fun AppIconThumbnail(
    packageName: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = AppIconMemoryCache.get(packageName),
        key1 = packageName,
    ) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            loadScaledIconBitmap(context, packageName)?.also { loaded ->
                AppIconMemoryCache.put(packageName, loaded)
            }
        }
    }

    val shape = RoundedCornerShape(12.dp)
    if (bitmap != null) {
        Image(
            bitmap = requireNotNull(bitmap),
            contentDescription = contentDescription,
            modifier = modifier
                .size(size)
                .clip(shape),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(ObsidianElevated)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.SportsEsports,
                contentDescription = contentDescription,
                tint = ElectricCyan,
            )
        }
    }
}

private fun loadScaledIconBitmap(
    context: Context,
    packageName: String,
): ImageBitmap? = try {
    val drawable = context.packageManager.getApplicationIcon(packageName)
    val targetPx = if (MemoryPressureRegistry.isLowRamProfile) 72 else 96
    drawableToBitmap(drawable, targetPx = targetPx).asImageBitmap()
} catch (_: PackageManager.NameNotFoundException) {
    null
} catch (_: Throwable) {
    null
}

private fun drawableToBitmap(drawable: Drawable, targetPx: Int): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        val src = drawable.bitmap
        if (src.width <= targetPx && src.height <= targetPx) {
            return src
        }
        return Bitmap.createScaledBitmap(src, targetPx, targetPx, true)
    }
    val bitmap = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}
