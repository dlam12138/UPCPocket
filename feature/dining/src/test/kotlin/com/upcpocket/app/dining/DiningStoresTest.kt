package com.upcpocket.app.dining

import com.upcpocket.app.platform.crypto.ByteCrypto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DiningStoresTest {

    private val fakeCrypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray): ByteArray = plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun decrypt(stored: ByteArray): ByteArray = stored.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }

    @Test
    fun sessionStoreEncryptsClearsAndHandlesCorruption() = runTest {
        val dir = Files.createTempDirectory("dining-store-test").toFile()
        try {
            val file = File(dir, "session-v1.enc")
            val store = DiningSessionStore(file, fakeCrypto)
            val saved = DiningSavedSession("tok-secret", 9999999999L, DiningUser("u1", "珠山小甲"))
            store.save(saved)
            assertTrue(file.isFile)
            assertTrue(!file.readText(Charsets.ISO_8859_1).contains("tok-secret"))
            assertEquals(saved, store.load())

            file.writeText("not-valid-cipher")
            assertNull(store.load())
            assertTrue(!file.exists())

            store.save(saved)
            store.clear()
            assertNull(store.load())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun favoritesAndCatalogCacheRoundTrip() = runTest {
        val dir = Files.createTempDirectory("dining-cache-test").toFile()
        try {
            val favStore = DiningFavoritesStore(File(dir, "favs.json"))
            favStore.save(setOf("zhushan-2-1", "zhushan-3-1"))
            assertEquals(setOf("zhushan-2-1", "zhushan-3-1"), favStore.load())

            val cacheStore = DiningCatalogCacheStore(File(dir, "catalog.json"))
            val snap = DiningCatalogSnapshot(version = "v2", stalls = listOf(DiningStall(id = "zhushan-2-1", floorId = "zhushan-2f", shortName = "小碗菜")))
            cacheStore.save(DiningCatalogCacheEntry(etag = "\"v2\"", snapshot = snap, cachedAtMs = 123L))
            val loaded = cacheStore.load()
            assertNotNull(loaded)
            assertEquals("\"v2\"", loaded!!.etag)
            assertEquals(1, loaded.snapshot.stalls.size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
