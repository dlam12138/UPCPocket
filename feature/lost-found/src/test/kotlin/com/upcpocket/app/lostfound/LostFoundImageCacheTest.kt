package com.upcpocket.app.lostfound

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LostFoundImageCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun memoryCacheEnforcesTtlEvictAndClear() {
        var now = 2_000L
        val cache = LostFoundMemoryImageCache<ByteArray>(
            maxBytes = 16,
            sizeOf = { it.size },
            nowMs = { now },
        )
        cache.put("hashA_480", byteArrayOf(1, 2, 3), ttlMs = 5_000L)
        cache.put("hashA_1440", byteArrayOf(4, 5, 6), ttlMs = 5_000L)
        cache.put("hashB_480", byteArrayOf(7, 8, 9), ttlMs = 5_000L)

        cache.evictMatching { it.substringBefore('_') == "hashA" }
        assertNull(cache.get("hashA_480"))
        assertNull(cache.get("hashA_1440"))
        assertNotNull(cache.get("hashB_480"))

        now = 7_000L
        assertNull(cache.get("hashB_480"))

        cache.put("hashC_480", byteArrayOf(1, 2), ttlMs = 5_000L)
        cache.clear()
        assertNull(cache.get("hashC_480"))

        // Generation guard rejects stale write after evict (even when 0 entries match) or clear.
        val g0 = cache.currentGeneration()
        cache.evictMatching { it.startsWith("nonexistent") }
        assertFalse(cache.putIfUnchanged("hashD_480", byteArrayOf(1), expectedGeneration = g0, ttlMs = 5_000L))
        assertNull(cache.get("hashD_480"))

        val g1 = cache.currentGeneration()
        cache.clear()
        assertFalse(cache.putIfUnchanged("hashE_480", byteArrayOf(1), expectedGeneration = g1, ttlMs = 5_000L))
        assertNull(cache.get("hashE_480"))

        val g2 = cache.currentGeneration()
        assertTrue(cache.putIfUnchanged("hashF_480", byteArrayOf(1, 2), expectedGeneration = g2, ttlMs = 5_000L))
        assertNotNull(cache.get("hashF_480"))
    }

    @Test
    fun inFlightLoadDiscardedWhenCacheEvictedOrClearedMidRequest() = runTest {
        val cache = LostFoundMemoryImageCache<ByteArray>(maxBytes = 1024, sizeOf = { it.size })
        var onMidRequest: () -> Unit = {}
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    onMidRequest()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(byteArrayOf(1, 2, 3, 4).toResponseBody("image/jpeg".toMediaType()))
                        .build()
                },
            )
            .build()
        val loader = LostFoundImageLoader(
            legacyCacheRoot = tempFolder.newFolder("lf-race"),
            apiClient = LostFoundApiClient(client = client),
        )

        onMidRequest = { cache.evictMatching { true } }
        val evictedRes = loader.loadCachedValue(
            cache = cache,
            relativePath = "/api/v1/images/img-1",
            maxEdgePx = 480,
            isRecycled = { false },
            decode = { bytes, _ -> bytes },
        )
        assertNull(evictedRes)

        onMidRequest = { cache.clear() }
        val clearedRes = loader.loadCachedValue(
            cache = cache,
            relativePath = "/api/v1/images/img-2",
            maxEdgePx = 480,
            isRecycled = { false },
            decode = { bytes, _ -> bytes },
        )
        assertNull(clearedRes)

        // Normal load without concurrent eviction succeeds and populates cache.
        onMidRequest = {}
        val okRes = loader.loadCachedValue(
            cache = cache,
            relativePath = "/api/v1/images/img-3",
            maxEdgePx = 480,
            isRecycled = { false },
            decode = { bytes, _ -> bytes },
        )
        assertNotNull(okRes)
    }

    @Test
    fun purgeLegacyDiskCacheRemovesOldFilesRecursively() {
        val dir = tempFolder.newFolder("lost-found-images")
        val nested = dir.resolve("sub")
        nested.mkdirs()
        dir.resolve("old-img").writeBytes(byteArrayOf(1, 2, 3))
        nested.resolve("old-thumb").writeBytes(byteArrayOf(4, 5))

        assertTrue(dir.exists())
        purgeLegacyLostFoundDiskCache(dir)
        assertFalse(dir.exists())
    }
}
