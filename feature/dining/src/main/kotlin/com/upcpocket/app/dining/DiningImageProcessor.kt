package com.upcpocket.app.dining

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.graphics.scale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DiningUploadImage(
    val id: String,
    val bytes: ByteArray,
    val mimeType: String,
    val fileName: String,
    val width: Int,
    val height: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiningUploadImage) return false
        return id == other.id && bytes.contentEquals(other.bytes) &&
            mimeType == other.mimeType && fileName == other.fileName &&
            width == other.width && height == other.height
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + fileName.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        return result
    }
}

sealed interface DiningImageCompressResult {
    data class Success(val image: DiningUploadImage) : DiningImageCompressResult
    data class Failure(val message: String) : DiningImageCompressResult
}

/**
 * Zero-permission image downsampler & adaptive compressor using API 31+ ImageDecoder
 * and WEBP_LOSSY (JPEG fallback). Compresses large camera originals to <= 600 KiB target.
 */
class DiningImageProcessor(
    private val contentResolver: ContentResolver,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(context: Context) : this(context.applicationContext.contentResolver)

    suspend fun compressFromUri(uri: Uri, index: Int): DiningImageCompressResult = withContext(ioDispatcher) {
        val decoded = decodeBounded(uri, PRIMARY_MAX_EDGE_PX)
            ?: return@withContext DiningImageCompressResult.Failure("无法读取所选图片，请换一张重试")
        try {
            val firstPass = compressAdaptive(decoded, PRIMARY_MAX_EDGE_PX, index)
            if (firstPass != null && firstPass.bytes.size <= HARD_MAX_BYTES) {
                return@withContext DiningImageCompressResult.Success(firstPass)
            }
            val smaller = downscaleIfNeeded(decoded, FALLBACK_MAX_EDGE_PX)
            try {
                val secondPass = compressAdaptive(smaller, FALLBACK_MAX_EDGE_PX, index)
                if (secondPass != null && secondPass.bytes.size <= HARD_MAX_BYTES) {
                    DiningImageCompressResult.Success(secondPass)
                } else {
                    DiningImageCompressResult.Failure("图片压缩后仍超出体积限制，请更换图片")
                }
            } finally {
                if (smaller !== decoded) smaller.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    private fun compressAdaptive(bitmap: Bitmap, edgeHint: Int, index: Int): DiningUploadImage? {
        val bounded = downscaleIfNeeded(bitmap, edgeHint)
        try {
            val qualities = intArrayOf(82, 74, 66, 58)
            var bestBytes: ByteArray? = null
            var bestMime = "image/webp"
            var bestExt = "webp"

            for (q in qualities) {
                val buf = ByteArrayOutputStream()
                if (!bounded.compress(Bitmap.CompressFormat.WEBP_LOSSY, q, buf)) {
                    bestBytes = null
                    break
                }
                val candidate = buf.toByteArray()
                bestBytes = candidate
                if (candidate.size <= TARGET_MAX_BYTES) break
            }

            if (bestBytes == null) {
                bestMime = "image/jpeg"
                bestExt = "jpg"
                for (q in qualities) {
                    val buf = ByteArrayOutputStream()
                    if (!bounded.compress(Bitmap.CompressFormat.JPEG, q, buf)) return null
                    val candidate = buf.toByteArray()
                    bestBytes = candidate
                    if (candidate.size <= TARGET_MAX_BYTES) break
                }
            }

            val finalBytes = bestBytes ?: return null
            return DiningUploadImage(
                id = "${System.nanoTime()}_$index",
                bytes = finalBytes,
                mimeType = bestMime,
                fileName = "review_${index + 1}.$bestExt",
                width = bounded.width,
                height = bounded.height,
            )
        } finally {
            if (bounded !== bitmap) bounded.recycle()
        }
    }

    private fun decodeBounded(uri: Uri, maxEdgePx: Int): Bitmap? = try {
        val source = ImageDecoder.createSource(contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val (tw, th) = computeTargetSize(info.size.width, info.size.height, maxEdgePx)
            if (tw > 0 && th > 0 && (tw != info.size.width || th != info.size.height)) {
                decoder.setTargetSize(tw, th)
            }
        }
    } catch (_: Throwable) {
        decodeWithBitmapFactory(uri, maxEdgePx)
    }

    private fun decodeWithBitmapFactory(uri: Uri, maxEdgePx: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        val bounded = downscaleIfNeeded(decoded, maxEdgePx)
        if (bounded !== decoded) decoded.recycle()
        bounded
    } catch (_: Throwable) {
        null
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
        val (tw, th) = computeTargetSize(bitmap.width, bitmap.height, maxEdgePx)
        if (tw <= 0 || th <= 0 || (tw == bitmap.width && th == bitmap.height)) return bitmap
        return bitmap.scale(tw, th)
    }

    companion object {
        const val PRIMARY_MAX_EDGE_PX = 1440
        const val FALLBACK_MAX_EDGE_PX = 1080
        const val TARGET_MAX_BYTES = 600 * 1024
        const val HARD_MAX_BYTES = 1536 * 1024

        internal fun computeTargetSize(width: Int, height: Int, maxEdgePx: Int): Pair<Int, Int> {
            if (width <= 0 || height <= 0 || maxEdgePx <= 0) return 0 to 0
            val largest = max(width, height)
            if (largest <= maxEdgePx) return width to height
            val scale = maxEdgePx.toFloat() / largest.toFloat()
            return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
        }

        internal fun computeSampleSize(width: Int, height: Int, maxEdgePx: Int): Int {
            var sample = 1
            val largest = max(width, height)
            while (largest / (sample * 2) >= maxEdgePx && sample < 64) {
                sample *= 2
            }
            return min(sample, 64)
        }
    }
}
