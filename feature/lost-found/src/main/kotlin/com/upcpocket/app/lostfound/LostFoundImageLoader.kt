package com.upcpocket.app.lostfound

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

/** Pure-Kotlin bounded LRU cache with short TTL for UGC images (no Android framework deps). */
internal class LostFoundMemoryImageCache<T>(
    private val maxBytes: Int,
    private val sizeOf: (T) -> Int,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private class Entry<T>(val value: T, val bytes: Int, val expiresAtMs: Long)

    private val map = LinkedHashMap<String, Entry<T>>(16, 0.75f, true)
    private var totalBytes = 0
    private var generation = 0L

    @Synchronized
    fun currentGeneration(): Long = generation

    @Synchronized
    fun get(key: String): T? {
        val entry = map[key] ?: return null
        if (nowMs() >= entry.expiresAtMs) {
            map.remove(key)
            totalBytes -= entry.bytes
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: String, value: T, ttlMs: Long) {
        putLocked(key, value, ttlMs)
    }

    @Synchronized
    fun putIfUnchanged(key: String, value: T, expectedGeneration: Long, ttlMs: Long): Boolean {
        if (generation != expectedGeneration) return false
        putLocked(key, value, ttlMs)
        return true
    }

    private fun putLocked(key: String, value: T, ttlMs: Long) {
        val size = sizeOf(value).coerceAtLeast(1)
        if (size > maxBytes) {
            map.remove(key)?.let { totalBytes -= it.bytes }
            return
        }
        map.remove(key)?.let { totalBytes -= it.bytes }
        map[key] = Entry(value, size, nowMs() + ttlMs)
        totalBytes += size
        trimLocked()
    }

    @Synchronized
    fun evictMatching(predicate: (String) -> Boolean) {
        generation++
        val iter = map.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (predicate(e.key)) {
                totalBytes -= e.value.bytes
                iter.remove()
            }
        }
    }

    @Synchronized
    fun clear() {
        generation++
        map.clear()
        totalBytes = 0
    }

    private fun trimLocked() {
        val iter = map.entries.iterator()
        while (totalBytes > maxBytes && iter.hasNext()) {
            val e = iter.next()
            totalBytes -= e.value.bytes
            iter.remove()
        }
    }
}

internal fun purgeLegacyLostFoundDiskCache(cacheRoot: File) {
    if (!cacheRoot.exists()) return
    runCatching { cacheRoot.deleteRecursively() }
}

/**
 * Lightweight memory-only image loader backed by OkHttp and a bounded 16 MiB LRU cache
 * with a short 5-minute TTL. Never persists user-uploaded lost-found images to disk, and
 * removes any legacy cacheDir/lost-found-images/ directory left by earlier preview builds.
 */
class LostFoundImageLoader(
    private val legacyCacheRoot: File,
    private val apiClient: LostFoundApiClient,
) {
    constructor(context: Context, apiClient: LostFoundApiClient) : this(
        legacyCacheRoot = File(context.applicationContext.cacheDir, LEGACY_CACHE_DIR_NAME),
        apiClient = apiClient,
    )

    private val client: OkHttpClient = apiClient.client
    private val legacyCleaned = AtomicBoolean(false)
    private val memoryCache = LostFoundMemoryImageCache<Bitmap>(
        maxBytes = MAX_MEMORY_BYTES,
        sizeOf = { it.byteCount },
    )

    suspend fun load(relativePath: String, maxEdgePx: Int): Bitmap? = loadCachedValue(
        cache = memoryCache,
        relativePath = relativePath,
        maxEdgePx = maxEdgePx,
        isRecycled = { it.isRecycled },
        decode = ::decodeDownsampled,
    )

    internal suspend fun <T> loadCachedValue(
        cache: LostFoundMemoryImageCache<T>,
        relativePath: String,
        maxEdgePx: Int,
        isRecycled: (T) -> Boolean,
        decode: (ByteArray, Int) -> T?,
    ): T? = withContext(Dispatchers.IO) {
        if (legacyCleaned.compareAndSet(false, true)) {
            purgeLegacyLostFoundDiskCache(legacyCacheRoot)
        }
        val fullUrl = apiClient.resolveImageUrl(relativePath) ?: return@withContext null
        val urlHash = sha256Hex(fullUrl)
        val cacheKey = "${urlHash}_$maxEdgePx"
        cache.get(cacheKey)?.takeIf { !isRecycled(it) }?.let { return@withContext it }

        val startGen = cache.currentGeneration()
        val bytes = fetchBytes(fullUrl, urlHash) ?: return@withContext null
        val decoded = decode(bytes, maxEdgePx) ?: return@withContext null
        if (!cache.putIfUnchanged(cacheKey, decoded, expectedGeneration = startGen, ttlMs = UGC_MEMORY_TTL_MS)) {
            return@withContext null
        }
        decoded
    }

    fun evict(relativePaths: Collection<String>) {
        if (relativePaths.isEmpty()) return
        val hashes = relativePaths.mapNotNull { rel ->
            apiClient.resolveImageUrl(rel)?.let(::sha256Hex)
        }.toSet()
        if (hashes.isEmpty()) return
        memoryCache.evictMatching { key -> key.substringBefore('_') in hashes }
    }

    fun clearMemory() {
        memoryCache.clear()
    }

    private fun fetchBytes(url: String, urlHash: String): ByteArray? = runCatching {
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { resp ->
            if (resp.code == 404 || resp.code == 410) {
                memoryCache.evictMatching { key -> key.substringBefore('_') == urlHash }
                return@use null
            }
            if (!resp.isSuccessful) return@use null
            val bytes = resp.body?.bytes() ?: return@use null
            if (bytes.size > MAX_SINGLE_DOWNLOAD_BYTES) null else bytes
        }
    }.getOrNull()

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
        while (largest / (sample * 2) >= maxEdgePx && sample < 32) {
            sample *= 2
        }
        return min(sample, 32)
    }

    private fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) append("%02x".format(b))
        }
    }

    companion object {
        private const val LEGACY_CACHE_DIR_NAME = "lost-found-images"
        internal const val UGC_MEMORY_TTL_MS = 5L * 60L * 1000L
        private const val MAX_MEMORY_BYTES = 16 * 1024 * 1024
        private const val MAX_SINGLE_DOWNLOAD_BYTES = 4 * 1024 * 1024
    }
}
