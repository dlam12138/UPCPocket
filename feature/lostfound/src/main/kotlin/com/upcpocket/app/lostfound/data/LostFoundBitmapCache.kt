package com.upcpocket.app.lostfound.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 有界内存位图缓存，避免瀑布流和详情轮播重复从磁盘解码。
 */
object LostFoundBitmapCache {
    private const val MAX_CACHE_KB = 24 * 1024

    private val cache = object : LruCache<String, ImageBitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            val bytes = value.width.toLong() * value.height.toLong() * 4L
            return (bytes / 1024L).toInt().coerceAtLeast(1)
        }
    }

    fun get(file: File, maxEdgePx: Int): ImageBitmap? =
        cache.get(cacheKey(file, maxEdgePx))

    suspend fun load(file: File, maxEdgePx: Int): ImageBitmap? {
        val key = cacheKey(file, maxEdgePx)
        cache.get(key)?.let { return it }
        val decoded = withContext(Dispatchers.IO) {
            decodeFileBounded(file, maxEdgePx)?.asImageBitmap()
        } ?: return null
        cache.put(key, decoded)
        return decoded
    }

    private fun cacheKey(file: File, maxEdgePx: Int): String = "${file.absolutePath}#$maxEdgePx"

    private fun decodeFileBounded(file: File, maxEdgePx: Int): Bitmap? {
        if (!file.isFile) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = LostFoundImageStore.computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
            val (targetW, targetH) = LostFoundImageStore.computeTargetSize(decoded.width, decoded.height, maxEdgePx)
            if (targetW > 0 && targetH > 0 && (targetW != decoded.width || targetH != decoded.height)) {
                val scaled = decoded.scale(targetW, targetH)
                decoded.recycle()
                scaled
            } else {
                decoded
            }
        } catch (_: Throwable) {
            null
        }
    }
}

@Composable
fun rememberLostFoundImage(
    file: File?,
    maxEdgePx: Int = 720,
): ImageBitmap? {
    val cached = if (file != null) LostFoundBitmapCache.get(file, maxEdgePx) else null
    val image by produceState<ImageBitmap?>(initialValue = cached, file, maxEdgePx) {
        value = if (file == null) {
            null
        } else {
            LostFoundBitmapCache.get(file, maxEdgePx) ?: LostFoundBitmapCache.load(file, maxEdgePx)
        }
    }
    return image
}
