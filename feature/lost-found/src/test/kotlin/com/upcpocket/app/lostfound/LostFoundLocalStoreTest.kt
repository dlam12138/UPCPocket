package com.upcpocket.app.lostfound

import com.upcpocket.app.platform.crypto.ByteCrypto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LostFoundLocalStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun xorCrypto(key: Byte = 0x5A): ByteCrypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray): ByteArray =
            ByteArray(plain.size) { i -> (plain[i].toInt() xor key.toInt()).toByte() }

        override fun decrypt(stored: ByteArray): ByteArray =
            ByteArray(stored.size) { i -> (stored[i].toInt() xor key.toInt()).toByte() }
    }

    @Test
    fun `persists encrypted syncs resolves deletes prunes expired and removes empty file`() = runTest {
        val dir = tempFolder.newFolder("lf-enc")
        val file = dir.resolve("my-posts-v2.enc")
        val now = 1_700_000_000L
        val store = LostFoundLocalStore(file = file, crypto = xorCrypto())

        val rec1 = LostFoundMyPostRecord(
            id = "00000000-0000-4000-8000-000000000001",
            manageToken = "secret-manage-token-abc",
            type = LostFoundPostType.LOST,
            campus = LostFoundCampus.TANGDAOWAN,
            category = LostFoundCategory.CAMPUS_CARD,
            title = "校园卡",
            status = LostFoundPostStatus.PUBLISHED,
            createdAt = now,
            expiresAt = now + 7 * 86400L,
        )
        val expired = rec1.copy(
            id = "00000000-0000-4000-8000-000000000002",
            manageToken = "expired-tok-2",
            expiresAt = now - 10L,
        )
        store.saveNew(expired, now - 100L)
        val active = store.saveNew(rec1, now)
        assertEquals(1, active.size)
        assertEquals(rec1.id, active.first().id)

        // Raw file bytes must NOT contain the plaintext manageToken.
        val rawText = String(file.readBytes(), Charsets.ISO_8859_1)
        assertFalse(rawText.contains("secret-manage-token-abc"))

        val synced = store.syncStatuses(
            listOf(LostFoundMyPostStatusItem(rec1.id, LostFoundPostStatus.FOLDED_BY_REPORTS, rec1.expiresAt, 3)),
            now,
        )
        assertEquals(LostFoundPostStatus.FOLDED_BY_REPORTS, synced.first().status)
        assertEquals(3, synced.first().reportCount)

        val resolved = store.markResolved(rec1.id, now)
        assertEquals(LostFoundPostStatus.RESOLVED, resolved.first().status)

        val afterDelete = store.remove(rec1.id, now)
        assertTrue(afterDelete.isEmpty())
        assertFalse(file.exists())

        // Pruning all expired records also removes the encrypted file.
        store.saveNew(rec1, now)
        assertTrue(file.isFile)
        assertTrue(store.loadActive(rec1.expiresAt + 1L).isEmpty())
        assertFalse(file.exists())

        // Corrupt ciphertext is deleted and returns empty list.
        file.writeBytes(byteArrayOf(0x01, 0x02, 0x03))
        assertTrue(store.loadActive(now).isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun `migrates legacy plaintext v1 and keeps v1 if encryption fails`() = runTest {
        val dir = tempFolder.newFolder("lf-migrate")
        val primary = dir.resolve("my-posts-v2.enc")
        val legacy = dir.resolve("my-posts-v1.json")
        val now = 1_700_000_000L
        legacy.writeText(
            """{"version":1,"items":[{"id":"00000000-0000-4000-8000-000000000010","manageToken":"legacy-secret-xyz","type":"LOST","campus":"TANGDAOWAN","category":"KEYS","title":"钥匙","status":"PUBLISHED","createdAt":$now,"expiresAt":${now + 86400}}]}""",
        )

        val failingCrypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray): ByteArray = throw IllegalStateException("keystore unavailable")
            override fun decrypt(stored: ByteArray): ByteArray = throw IllegalStateException("keystore unavailable")
        }
        val failingStore = LostFoundLocalStore(file = primary, crypto = failingCrypto, legacyPlainFile = legacy)
        val loadedOnFail = failingStore.loadActive(now)
        assertEquals(1, loadedOnFail.size)
        assertTrue("legacy file must remain when encryption fails", legacy.isFile)
        assertFalse("primary file must not be created with plaintext", primary.exists())

        val okStore = LostFoundLocalStore(file = primary, crypto = xorCrypto(), legacyPlainFile = legacy)
        val migrated = okStore.loadActive(now)
        assertEquals(1, migrated.size)
        assertEquals("legacy-secret-xyz", migrated.first().manageToken)
        assertTrue(primary.isFile)
        assertFalse(legacy.exists())
        assertFalse(String(primary.readBytes(), Charsets.ISO_8859_1).contains("legacy-secret-xyz"))
    }
}
