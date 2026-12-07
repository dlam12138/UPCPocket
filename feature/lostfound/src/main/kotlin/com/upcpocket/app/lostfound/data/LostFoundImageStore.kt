package com.upcpocket.app.lostfound.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.graphics.scale
import com.upcpocket.app.lostfound.LostFoundImage
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 失物招领图片本机存储：通过系统照片选择器读取后下采样保存至
 * `noBackupFilesDir/lostfound/images/`，不申请存储权限、不上传、不随学校账号清理。
 */
class LostFoundImageStore internal constructor(
    private val directory: File,
    private val contentResolver: ContentResolver?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxEdgePx: Int = MAX_EDGE_PX,
) {
    constructor(context: Context) : this(
        directory = File(context.applicationContext.noBackupFilesDir, DIRECTORY_PATH),
        contentResolver = context.applicationContext.contentResolver,
    )

    suspend fun importFromUri(uri: Uri): LostFoundImage? = withContext(ioDispatcher) {
        val resolver = contentResolver ?: return@withContext null
        val bitmap = decodeUriBounded(resolver, uri) ?: return@withContext null
        try {
            saveBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    internal suspend fun importFromBitmap(bitmap: Bitmap): LostFoundImage? = withContext(ioDispatcher) {
        val bounded = downscaleIfNeeded(bitmap, maxEdgePx)
        try {
            saveBitmap(bounded)
        } finally {
            if (bounded !== bitmap) bounded.recycle()
        }
    }

    fun resolveFile(fileName: String): File? {
        if (!isSafeFileName(fileName)) return null
        return File(directory, fileName)
    }

    suspend fun deleteFiles(fileNames: List<String>) = withContext(ioDispatcher) {
        fileNames.forEach { fileName ->
            val target = resolveFile(fileName) ?: return@forEach
            runCatching {
                if (target.exists()) target.delete()
            }
        }
    }

    private fun saveBitmap(bitmap: Bitmap): LostFoundImage? {
        if (!directory.exists() && !directory.mkdirs()) return null
        val fileName = "${UUID.randomUUID()}.jpg"
        val tmp = File(directory, "$fileName.tmp")
        val target = File(directory, fileName)
        val saved = try {
            FileOutputStream(tmp).use { out ->
                val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                if (!compressed) throw IOException("JPEG compression failed")
                out.flush()
                out.fd.sync()
            }
            val tmpReady = tmp.isFile && tmp.length() > 0L
            if (tmpReady) {
                try {
                    Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: IOException) {
                    Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            } else {
                tmp.delete()
            }
            tmpReady && target.isFile && target.length() > 0L
        } catch (_: Throwable) {
            tmp.delete()
            false
        }
        return if (saved) {
            LostFoundImage(
                fileName = fileName,
                width = bitmap.width,
                height = bitmap.height,
            )
        } else {
            null
        }
    }

    private fun decodeUriBounded(resolver: ContentResolver, uri: Uri): Bitmap? {
        return try {
            val source = ImageDecoder.createSource(resolver, uri)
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
            decodeUriWithBitmapFactory(resolver, uri)
        }
    }

    private fun decodeUriWithBitmapFactory(resolver: ContentResolver, uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = resolver.openInputStream(uri) ?: return null
            boundsStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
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
        private const val DIRECTORY_PATH = "lostfound/images"
        private const val MAX_EDGE_PX = 1440
        private const val JPEG_QUALITY = 88

        internal fun isSafeFileName(fileName: String): Boolean {
            if (fileName.isBlank()) return false
            if (fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) return false
            return true
        }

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
