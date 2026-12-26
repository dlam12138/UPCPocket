package com.upcpocket.app.dining

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

/**
 * Bounded OkHttp image loader for dining cover photos and review images.
 * Uses a 16 MiB memory LruCache and a 32 MiB private disk cache under cacheDir/dining-images/.
 */
class DiningImageLoader(
    private val diskDir: File,
    private val apiClient: DiningApiClient,
) {
    constructor(context: Context, apiClient: DiningApiClient) : this(
        diskDir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME),
        apiClient = apiClient,
    )

    private val diskMutex = Mutex()
    private val client: OkHttpClient = apiClient.client

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun load(relativePath: String, maxEdgePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val fullUrl = apiClient.resolveMediaUrl(relativePath) ?: return@withContext null
        val memKey = "${sha256Hex(fullUrl)}_$maxEdgePx"
        memoryCache.get(memKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val fileKey = sha256Hex(fullUrl)
        val cachedFile = File(diskDir, fileKey)
        val bytes = readDiskIfFresh(cachedFile) ?: fetchAndCache(fullUrl, cachedFile) ?: return@withContext null
        val decoded = decodeDownsampled(bytes, maxEdgePx) ?: return@withContext null
        memoryCache.put(memKey, decoded)
        decoded
    }

    private suspend fun readDiskIfFresh(file: File): ByteArray? = diskMutex.withLock {
        if (!file.isFile) return@withLock null
        if (System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS) {
            file.delete()
            return@withLock null
        }
        runCatching {
            file.setLastModified(System.currentTimeMillis())
            file.readBytes()
        }.getOrNull()
    }

    private suspend fun fetchAndCache(url: String, targetFile: File): ByteArray? {
        val downloaded = runCatching {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                if (bytes.size > MAX_SINGLE_DOWNLOAD_BYTES) null else bytes
            }
        }.getOrNull() ?: return null

        diskMutex.withLock {
            runCatching {
                if (!diskDir.exists()) diskDir.mkdirs()
                val tmp = File(diskDir, "${targetFile.name}.tmp")
                tmp.writeBytes(downloaded)
                tmp.renameTo(targetFile)
                pruneDiskLocked()
            }
        }
        return downloaded
    }

    private fun pruneDiskLocked() {
        val files = diskDir.listFiles()?.filter { it.isFile } ?: return
        val now = System.currentTimeMillis()
        val valid = mutableListOf<File>()
        var total = 0L
        for (f in files) {
            if (f.name.endsWith(".tmp") || now - f.lastModified() > MAX_AGE_MS) {
                f.delete()
            } else {
                valid += f
                total += f.length()
            }
        }
        if (total <= MAX_DISK_BYTES) return
        for (old in valid.sortedBy { it.lastModified() }) {
            val len = old.length()
            if (old.delete()) {
                total -= len
                if (total <= MAX_DISK_BYTES) break
            }
        }
    }

    private fun decodeDownsampled(bytes: ByteArray, maxEdgePx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()

    private fun computeSampleSize(width: Int, height: Int, maxEdgePx: Int): Int {
        var sample = 1
        val largest = max(width, height)
        while (largest / (sample * 2) >= maxEdgePx && sample < 32) sample *= 2
        return min(sample, 32)
    }

    private fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) append("%02x".format(b))
        }
    }

    companion object {
        private const val CACHE_DIR_NAME = "dining-images"
        private const val MAX_MEMORY_BYTES = 16 * 1024 * 1024
        private const val MAX_DISK_BYTES = 32L * 1024L * 1024L
        private const val MAX_SINGLE_DOWNLOAD_BYTES = 4 * 1024 * 1024
        private const val MAX_AGE_MS = 14L * 24L * 3600L * 1000L
    }
}
