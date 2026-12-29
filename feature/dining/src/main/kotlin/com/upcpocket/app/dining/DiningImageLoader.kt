package com.upcpocket.app.dining

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

internal fun isCatalogPhotoPath(relativePath: String): Boolean =
    relativePath.startsWith("/api/v1/catalog/photos/")

/** Pure-Kotlin bounded LRU cache with optional per-entry TTL (no Android framework deps). */
internal class DiningMemoryImageCache<T>(
    private val maxBytes: Int,
    private val sizeOf: (T) -> Int,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private class Entry<T>(val value: T, val bytes: Int, val expiresAtMs: Long?)

    private val map = LinkedHashMap<String, Entry<T>>(16, 0.75f, true)
    private var totalBytes = 0
    private var generation = 0L

    @Synchronized
    fun currentGeneration(): Long = generation

    @Synchronized
    fun get(key: String): T? {
        val entry = map[key] ?: return null
        val exp = entry.expiresAtMs
        if (exp != null && nowMs() >= exp) {
            map.remove(key)
            totalBytes -= entry.bytes
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: String, value: T, ttlMs: Long? = null) {
        putLocked(key, value, ttlMs)
    }

    @Synchronized
    fun putIfUnchanged(key: String, value: T, expectedGeneration: Long, ttlMs: Long? = null): Boolean {
        if (generation != expectedGeneration) return false
        putLocked(key, value, ttlMs)
        return true
    }

    private fun putLocked(key: String, value: T, ttlMs: Long?) {
        val size = sizeOf(value).coerceAtLeast(1)
        if (size > maxBytes) {
            map.remove(key)?.let { totalBytes -= it.bytes }
            return
        }
        map.remove(key)?.let { totalBytes -= it.bytes }
        val exp = ttlMs?.let { nowMs() + it }
        map[key] = Entry(value, size, exp)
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

/** Disk cache exclusively for public catalog cover photos; cleans legacy flat root files once. */
internal class DiningCatalogDiskCache(
    private val rootDir: File,
    private val maxDiskBytes: Long = MAX_DISK_BYTES,
    private val maxAgeMs: Long = MAX_CATALOG_AGE_MS,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val catalogDir = File(rootDir, CATALOG_SUBDIR)
    private val legacyCleaned = AtomicBoolean(false)
    private val mutex = Mutex()

    suspend fun ensureLegacyPurged() {
        if (legacyCleaned.get()) return
        mutex.withLock {
            purgeLegacyRootFilesLocked()
        }
    }

    suspend fun readIfFresh(fileKey: String): ByteArray? = mutex.withLock {
        purgeLegacyRootFilesLocked()
        val file = File(catalogDir, fileKey)
        if (!file.isFile) return@withLock null
        if (nowMs() - file.lastModified() > maxAgeMs) {
            file.delete()
            return@withLock null
        }
        runCatching {
            file.setLastModified(nowMs())
            file.readBytes()
        }.getOrNull()
    }

    suspend fun write(fileKey: String, bytes: ByteArray) = mutex.withLock {
        purgeLegacyRootFilesLocked()
        runCatching {
            if (!catalogDir.exists()) catalogDir.mkdirs()
            val targetFile = File(catalogDir, fileKey)
            val tmp = File(catalogDir, "$fileKey.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(targetFile)) {
                targetFile.writeBytes(bytes)
                tmp.delete()
            }
            pruneLocked()
        }
    }

    private fun purgeLegacyRootFilesLocked() {
        if (!legacyCleaned.compareAndSet(false, true)) return
        val entries = rootDir.listFiles() ?: return
        for (entry in entries) {
            if (entry.name == CATALOG_SUBDIR) continue
            runCatching { entry.deleteRecursively() }
        }
    }

    private fun pruneLocked() {
        val files = catalogDir.listFiles()?.filter { it.isFile } ?: return
        val now = nowMs()
        val valid = mutableListOf<File>()
        var total = 0L
        for (f in files) {
            if (f.name.endsWith(".tmp") || now - f.lastModified() > maxAgeMs) {
                f.delete()
            } else {
                valid += f
                total += f.length()
            }
        }
        if (total <= maxDiskBytes) return
        for (old in valid.sortedBy { it.lastModified() }) {
            val len = old.length()
            if (old.delete()) {
                total -= len
                if (total <= maxDiskBytes) break
            }
        }
    }

    companion object {
        const val CATALOG_SUBDIR = "catalog"
        const val MAX_DISK_BYTES = 32L * 1024L * 1024L
        const val MAX_CATALOG_AGE_MS = 14L * 24L * 3600L * 1000L
    }
}

/**
 * Bounded OkHttp image loader for dining cover photos and review images.
 * - Catalog cover photos (/api/v1/catalog/photos/...) use a 32 MiB private disk cache under
 *   cacheDir/dining-images/catalog/ plus the shared 16 MiB memory LRU.
 * - User-uploaded review images (/api/v1/review-images/...) are strictly memory-only with a
 *   short 5-minute TTL and are evicted immediately on edit/delete/fold/refresh/session change.
 */
class DiningImageLoader(
    diskDir: File,
    private val apiClient: DiningApiClient,
) {
    constructor(context: Context, apiClient: DiningApiClient) : this(
        diskDir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME),
        apiClient = apiClient,
    )

    private val client: OkHttpClient = apiClient.client
    private val catalogDisk = DiningCatalogDiskCache(diskDir)
    private val memoryCache = DiningMemoryImageCache<Bitmap>(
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
        cache: DiningMemoryImageCache<T>,
        relativePath: String,
        maxEdgePx: Int,
        isRecycled: (T) -> Boolean,
        decode: (ByteArray, Int) -> T?,
    ): T? = withContext(Dispatchers.IO) {
        val fullUrl = apiClient.resolveMediaUrl(relativePath) ?: return@withContext null
        val isCatalog = isCatalogPhotoPath(relativePath)
        val urlHash = sha256Hex(fullUrl)
        val memKey = if (isCatalog) "$CATALOG_MEM_PREFIX${urlHash}_$maxEdgePx" else "$UGC_MEM_PREFIX${urlHash}_$maxEdgePx"

        cache.get(memKey)?.takeIf { !isRecycled(it) }?.let { return@withContext it }
        catalogDisk.ensureLegacyPurged()

        val startGen = cache.currentGeneration()
        val bytes = if (isCatalog) {
            catalogDisk.readIfFresh(urlHash) ?: fetchBytes(fullUrl, urlHash)?.also {
                catalogDisk.write(urlHash, it)
            }
        } else {
            fetchBytes(fullUrl, urlHash)
        } ?: return@withContext null

        val decoded = decode(bytes, maxEdgePx) ?: return@withContext null
        if (isCatalog) {
            cache.put(memKey, decoded, ttlMs = null)
        } else if (!cache.putIfUnchanged(memKey, decoded, expectedGeneration = startGen, ttlMs = UGC_MEMORY_TTL_MS)) {
            return@withContext null
        }
        decoded
    }

    fun evict(relativePaths: Collection<String>) {
        if (relativePaths.isEmpty()) return
        val hashes = relativePaths.mapNotNull { rel ->
            apiClient.resolveMediaUrl(rel)?.let(::sha256Hex)
        }.toSet()
        if (hashes.isEmpty()) return
        memoryCache.evictMatching { key ->
            val hashPart = key.substringAfter(':').substringBefore('_')
            hashPart in hashes
        }
    }

    fun clearReviewImages() {
        memoryCache.evictMatching { it.startsWith(UGC_MEM_PREFIX) }
    }

    private fun fetchBytes(url: String, urlHash: String): ByteArray? = runCatching {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 404 || resp.code == 410) {
                memoryCache.evictMatching { key ->
                    key.substringAfter(':').substringBefore('_') == urlHash
                }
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
        internal const val CATALOG_MEM_PREFIX = "catalog:"
        internal const val UGC_MEM_PREFIX = "ugc:"
        internal const val UGC_MEMORY_TTL_MS = 5L * 60L * 1000L
        private const val MAX_MEMORY_BYTES = 16 * 1024 * 1024
        private const val MAX_SINGLE_DOWNLOAD_BYTES = 4 * 1024 * 1024
    }
}
