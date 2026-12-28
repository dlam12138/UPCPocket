package com.upcpocket.app.lostfound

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
