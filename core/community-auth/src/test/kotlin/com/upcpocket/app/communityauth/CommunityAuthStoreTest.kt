package com.upcpocket.app.communityauth

import com.upcpocket.app.platform.crypto.ByteCrypto
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CommunityAuthStoreTest {

    private fun prefixCrypto(prefix: String): ByteCrypto = object : ByteCrypto {
        private val bytes = prefix.toByteArray(Charsets.UTF_8)
        override fun encrypt(plain: ByteArray): ByteArray = bytes + plain
        override fun decrypt(stored: ByteArray): ByteArray {
            require(stored.size >= bytes.size && stored.copyOfRange(0, bytes.size).contentEquals(bytes)) {
                "bad key prefix"
            }
            return stored.copyOfRange(bytes.size, stored.size)
        }
    }

    @Test
    fun saveLoadAndClearPrimarySession() = runTest {
        val dir = Files.createTempDirectory("community-store-test").toFile()
        try {
            val primary = File(dir, "community/session-v1.enc")
            val store = CommunityAuthStore(
                primaryFile = primary,
                primaryCrypto = prefixCrypto("COMM:"),
            )
            assertNull(store.load())

            val session = CommunitySavedSession(
                token = "tok-123",
                expiresAt = 9999L,
                user = CommunityUser(
                    id = "u-1",
                    nickname = "石油同学",
                    accountKind = CommunityAccountKind.STUDENT,
                ),
            )
            store.save(session)
            val loaded = store.load()
            assertEquals(session, loaded)

            assertTrue(store.clear())
            assertNull(store.load())
            assertFalse(primary.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun clearReturnsFalseWhenFileCannotBeDeleted() = runTest {
        val dir = Files.createTempDirectory("community-clear-fail").toFile()
        try {
            // A non-empty directory cannot be deleted by File.delete(), simulating a failed delete on all OSes.
            val blocked = File(dir, "community/session-v1.enc")
            blocked.mkdirs()
            File(blocked, "nested").writeText("keep")
            val store = CommunityAuthStore(
                primaryFile = blocked,
                primaryCrypto = prefixCrypto("COMM:"),
            )
            assertFalse(store.clear())
            assertTrue(blocked.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun migratesLegacyDiningV1SessionWithoutAccountKind() = runTest {
        val dir = Files.createTempDirectory("community-migrate-test").toFile()
        try {
            val primary = File(dir, "community/session-v1.enc")
            val legacy = File(dir, "dining/session-v1.enc")
            val primaryCrypto = prefixCrypto("COMM:")
            val legacyCrypto = prefixCrypto("DINING:")

            legacy.parentFile?.mkdirs()
            // Exact legacy v1 dining JSON shape without accountKind.
            val legacyJson = """{"token":"old-tok","expiresAt":123456,"user":{"id":"u-old","nickname":"老食堂用户","status":"ACTIVE","muteUntil":0,"createdAt":100}}"""
            legacy.writeBytes(legacyCrypto.encrypt(legacyJson.toByteArray(Charsets.UTF_8)))

            val store = CommunityAuthStore(
                primaryFile = primary,
                primaryCrypto = primaryCrypto,
                legacyFile = legacy,
                legacyCrypto = legacyCrypto,
            )

            val loaded = store.load()
            assertNotNull(loaded)
            assertEquals("old-tok", loaded?.token)
            assertEquals("u-old", loaded?.user?.id)
            assertEquals("老食堂用户", loaded?.user?.nickname)
            assertEquals(CommunityAccountKind.UNKNOWN, loaded?.user?.accountKind)
            assertTrue("Primary encrypted file should be created", primary.isFile)
            assertFalse("Legacy dining file should be removed after migration", legacy.exists())

            // Re-reading primary file uses the new key.
            val decrypted = String(primaryCrypto.decrypt(primary.readBytes()), Charsets.UTF_8)
            val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(CommunitySavedSession.serializer(), decrypted)
            assertEquals("old-tok", decoded.token)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun corruptPrimaryFileIsDeletedAndReturnsNull() = runTest {
        val dir = Files.createTempDirectory("community-corrupt-test").toFile()
        try {
            val primary = File(dir, "community/session-v1.enc")
            primary.parentFile?.mkdirs()
            primary.writeBytes(byteArrayOf(1, 2, 3, 4))
            val store = CommunityAuthStore(
                primaryFile = primary,
                primaryCrypto = prefixCrypto("COMM:"),
            )
            assertNull(store.load())
            assertFalse(primary.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
