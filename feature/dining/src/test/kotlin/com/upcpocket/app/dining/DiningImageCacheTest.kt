package com.upcpocket.app.dining

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiningImageCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun pathClassificationSeparatesCatalogFromReviewImages() {
        assertTrue(isCatalogPhotoPath("/api/v1/catalog/photos/abc"))
        assertFalse(isCatalogPhotoPath("/api/v1/review-images/abc"))
        assertFalse(isCatalogPhotoPath("/api/v1/review-images/abc?size=thumb"))
    }

    @Test
    fun memoryCacheSupportsTtlEvictionPrefixClearAndLru() {
        var now = 1_000L
        val cache = DiningMemoryImageCache<ByteArray>(
            maxBytes = 10,
            sizeOf = { it.size },
            nowMs = { now },
        )
        cache.put("catalog:aaa_320", byteArrayOf(1, 2, 3), ttlMs = null)
        cache.put("ugc:bbb_420", byteArrayOf(4, 5, 6), ttlMs = 5_000L)
        cache.put("ugc:ccc_1440", byteArrayOf(7, 8, 9), ttlMs = 5_000L)

        // Evict one UGC entry by hash without touching catalog.
        cache.evictMatching { it.substringAfter(':').substringBefore('_') == "bbb" }
        assertNull(cache.get("ugc:bbb_420"))
        assertNotNull(cache.get("catalog:aaa_320"))
        assertNotNull(cache.get("ugc:ccc_1440"))

        // Clear all UGC entries while keeping catalog cover photo.
        cache.clear()
        cache.put("catalog:aaa_320", byteArrayOf(1, 2, 3), ttlMs = null)
        cache.put("ugc:ddd_420", byteArrayOf(4, 5, 6), ttlMs = 5_000L)
        cache.evictMatching { it.startsWith("ugc:") }
        assertNotNull(cache.get("catalog:aaa_320"))
        assertNull(cache.get("ugc:ddd_420"))

        // TTL expiry removes UGC entry after deadline.
        cache.put("ugc:eee_420", byteArrayOf(1, 2), ttlMs = 5_000L)
        now = 5_999L
        assertNotNull(cache.get("ugc:eee_420"))
        now = 6_000L
        assertNull(cache.get("ugc:eee_420"))

        // Generation guard blocks stale UGC putIfUnchanged after evictMatching (even with 0 matches) or clear.
        val g0 = cache.currentGeneration()
        cache.evictMatching { it.startsWith("ugc:missing") }
        assertFalse(cache.putIfUnchanged("ugc:stale_420", byteArrayOf(1), expectedGeneration = g0, ttlMs = 5_000L))
        assertNull(cache.get("ugc:stale_420"))

        val g1 = cache.currentGeneration()
        cache.clear()
        assertFalse(cache.putIfUnchanged("ugc:stale2_420", byteArrayOf(1), expectedGeneration = g1, ttlMs = 5_000L))
        assertNull(cache.get("ugc:stale2_420"))
    }

    @Test
    fun inFlightUgcImageDiscardedOnClearWhileCatalogPhotoStillCaches() = runTest {
        val cache = DiningMemoryImageCache<ByteArray>(maxBytes = 1024, sizeOf = { it.size })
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
                        .body(byteArrayOf(5, 6, 7, 8).toResponseBody("image/jpeg".toMediaType()))
                        .build()
                },
            )
            .build()
        val loader = DiningImageLoader(
            diskDir = tempFolder.newFolder("dining-race"),
            apiClient = DiningApiClient(client = client),
        )

        onMidRequest = { cache.evictMatching { it.startsWith(DiningImageLoader.UGC_MEM_PREFIX) } }
        val ugcRes = loader.loadCachedValue(
            cache = cache,
            relativePath = "/api/v1/review-images/rev-1",
            maxEdgePx = 420,
            isRecycled = { false },
            decode = { bytes, _ -> bytes },
        )
        assertNull(ugcRes)

        val catalogRes = loader.loadCachedValue(
            cache = cache,
            relativePath = "/api/v1/catalog/photos/cat-1",
            maxEdgePx = 320,
            isRecycled = { false },
            decode = { bytes, _ -> bytes },
        )
        assertNotNull(catalogRes)
    }

    @Test
    fun catalogDiskCacheUsesSubdirAndPurgesLegacyFlatFiles() = runTest {
        val root = tempFolder.newFolder("dining-images")
        val legacyReviewFile = root.resolve("legacy-review-hash")
        legacyReviewFile.writeBytes(byteArrayOf(9, 9, 9))

        val disk = DiningCatalogDiskCache(root)
        disk.write("cover-hash", byteArrayOf(1, 2, 3, 4))

        assertFalse("legacy root files must be purged", legacyReviewFile.exists())
        val catalogFile = root.resolve("catalog").resolve("cover-hash")
        assertTrue(catalogFile.isFile)
        assertEquals(4, disk.readIfFresh("cover-hash")?.size)
    }
}
