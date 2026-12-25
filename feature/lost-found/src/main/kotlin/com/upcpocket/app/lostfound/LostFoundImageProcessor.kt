package com.upcpocket.app.lostfound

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

/**
 * Compressed image payload ready for atomic multipart upload.
 * Keeping previewBytes avoids retaining raw bitmaps across recompositions.
 */
data class CompressedUploadImage(
    val id: String,
    val bytes: ByteArray,
    val mimeType: String,
    val fileName: String,
    val width: Int,
    val height: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CompressedUploadImage) return false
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

sealed interface ImageCompressResult {
    data class Success(val image: CompressedUploadImage) : ImageCompressResult
    data class Failure(val message: String) : ImageCompressResult
}

/**
 * Zero-permission image downsampler & adaptive compressor using API 31+ ImageDecoder
 * and built-in WEBP_LOSSY (with JPEG fallback). Handles 10–25 MB camera originals
 * without decoding the full resolution into RAM.
 */
class LostFoundImageProcessor(
    private val contentResolver: ContentResolver,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(context: Context) : this(context.applicationContext.contentResolver)

    suspend fun compressFromUri(uri: Uri, index: Int): ImageCompressResult = withContext(ioDispatcher) {
        val decoded = decodeBounded(uri, PRIMARY_MAX_EDGE_PX)
            ?: return@withContext ImageCompressResult.Failure("无法读取所选图片，请换一张重试")
        try {
            val firstPass = compressAdaptive(decoded, PRIMARY_MAX_EDGE_PX, index)
            if (firstPass != null && firstPass.bytes.size <= HARD_MAX_BYTES) {
                return@withContext ImageCompressResult.Success(firstPass)
            }
            val smaller = downscaleIfNeeded(decoded, FALLBACK_MAX_EDGE_PX)
            try {
                val secondPass = compressAdaptive(smaller, FALLBACK_MAX_EDGE_PX, index)
                if (secondPass != null && secondPass.bytes.size <= HARD_MAX_BYTES) {
                    ImageCompressResult.Success(secondPass)
                } else {
                    ImageCompressResult.Failure("图片压缩后仍超出体积限制，请更换图片")
                }
            } finally {
                if (smaller !== decoded) smaller.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    private fun compressAdaptive(bitmap: Bitmap, edgeHint: Int, index: Int): CompressedUploadImage? {
        val bounded = downscaleIfNeeded(bitmap, edgeHint)
        try {
            val qualities = intArrayOf(82, 74, 66, 58)
            var bestBytes: ByteArray? = null
            var bestMime = "image/webp"
            var bestExt = "webp"

            for (q in qualities) {
                val buf = ByteArrayOutputStream()
                val ok = bounded.compress(Bitmap.CompressFormat.WEBP_LOSSY, q, buf)
                if (!ok) {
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
            return CompressedUploadImage(
                id = "${System.nanoTime()}_$index",
                bytes = finalBytes,
                mimeType = bestMime,
                fileName = "item_${index + 1}.$bestExt",
                width = bounded.width,
                height = bounded.height,
            )
        } finally {
            if (bounded !== bitmap) bounded.recycle()
        }
    }

    private fun decodeBounded(uri: Uri, maxEdgePx: Int): Bitmap? {
        return try {
            val source = ImageDecoder.createSource(contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                val srcW = info.size.width
                val srcH = info.size.height
                val (targetW, targetH) = computeTargetSize(srcW, srcH, maxEdgePx)
                if (targetW > 0 && targetH > 0 && (targetW != srcW || targetH != srcH)) {
                    decoder.setTargetSize(targetW, targetH)
                }
            }
        } catch (_: Throwable) {
            decodeWithBitmapFactory(uri, maxEdgePx)
        }
    }

    private fun decodeWithBitmapFactory(uri: Uri, maxEdgePx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val stream = contentResolver.openInputStream(uri) ?: return null
            stream.use { BitmapFactory.decodeStream(it, null, bounds) }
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
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
        val (targetW, targetH) = computeTargetSize(bitmap.width, bitmap.height, maxEdgePx)
        if (targetW <= 0 || targetH <= 0 || (targetW == bitmap.width && targetH == bitmap.height)) {
            return bitmap
        }
        return bitmap.scale(targetW, targetH)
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
