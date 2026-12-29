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
        val activeRes = store.saveNew(rec1, now)
        assertTrue(activeRes is LostFoundStoreSaveResult.Saved)
        val active = (activeRes as LostFoundStoreSaveResult.Saved).items
        assertEquals(1, active.size)
        assertEquals(rec1.id, active.first().id)

        // Raw file bytes must NOT contain the plaintext manageToken.
        val rawText = String(file.readBytes(), Charsets.ISO_8859_1)
        assertFalse(rawText.contains("secret-manage-token-abc"))

        val syncedRes = store.syncStatuses(
            listOf(LostFoundMyPostStatusItem(rec1.id, LostFoundPostStatus.FOLDED_BY_REPORTS, rec1.expiresAt, 3)),
            now,
        )
        assertTrue(syncedRes is LostFoundStoreSaveResult.Saved)
        val synced = (syncedRes as LostFoundStoreSaveResult.Saved).items
        assertEquals(LostFoundPostStatus.FOLDED_BY_REPORTS, synced.first().status)
        assertEquals(3, synced.first().reportCount)

        val resolvedRes = store.markResolved(rec1.id, now)
        assertTrue(resolvedRes is LostFoundStoreSaveResult.Saved)
        assertEquals(LostFoundPostStatus.RESOLVED, (resolvedRes as LostFoundStoreSaveResult.Saved).items.first().status)

        val afterDeleteRes = store.remove(rec1.id, now)
        assertTrue(afterDeleteRes is LostFoundStoreSaveResult.Saved)
        assertTrue((afterDeleteRes as LostFoundStoreSaveResult.Saved).items.isEmpty())
        assertFalse(file.exists())

        // Pruning all expired records also removes the encrypted file.
        assertTrue(store.saveNew(rec1, now) is LostFoundStoreSaveResult.Saved)
        assertTrue(file.isFile)
        val pruned = store.loadActive(rec1.expiresAt + 1L)
        assertTrue(pruned is LostFoundStoreReadResult.Loaded && pruned.items.isEmpty())
        assertFalse(file.exists())

        // Temporary decrypt outage or corrupt ciphertext MUST NOT delete or overwrite the file.
        assertTrue(store.saveNew(rec1, now) is LostFoundStoreSaveResult.Saved)
        var decryptDown = true
        val flakyCrypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray): ByteArray = xorCrypto().encrypt(plain)
            override fun decrypt(stored: ByteArray): ByteArray {
                if (decryptDown) throw IllegalStateException("keystore temporarily unavailable")
                return xorCrypto().decrypt(stored)
            }
        }
        val flakyStore = LostFoundLocalStore(file = file, crypto = flakyCrypto)
        assertTrue(flakyStore.loadActive(now) is LostFoundStoreReadResult.Unreadable)
        assertTrue("encrypted file must be preserved when decrypt fails", file.isFile)

        // Saving a new record while existing file is unreadable must fail without overwriting.
        val rec2 = rec1.copy(id = "00000000-0000-4000-8000-000000000003", manageToken = "tok-3")
        assertTrue(flakyStore.saveNew(rec2, now) is LostFoundStoreSaveResult.Failed)
        assertTrue(file.isFile)

        // Recovering decrypt restores original record intact.
        decryptDown = false
        val recovered = flakyStore.loadActive(now)
        assertTrue(recovered is LostFoundStoreReadResult.Loaded)
        assertEquals(listOf(rec1.id), (recovered as LostFoundStoreReadResult.Loaded).items.map { it.id })

        // Truly corrupt file stays until explicit clearUnreadableStorage().
        file.writeBytes(byteArrayOf(0x01, 0x02, 0x03))
        assertTrue(store.loadActive(now) is LostFoundStoreReadResult.Unreadable)
        assertTrue("corrupt file must be kept until explicit reset", file.isFile)
        assertTrue(store.clearUnreadableStorage())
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

        var failEncrypt = true
        val failingCrypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray): ByteArray {
                if (failEncrypt) throw IllegalStateException("keystore unavailable")
                return xorCrypto().encrypt(plain)
            }
            override fun decrypt(stored: ByteArray): ByteArray = xorCrypto().decrypt(stored)
        }
        val failingStore = LostFoundLocalStore(file = primary, crypto = failingCrypto, legacyPlainFile = legacy)
        val loadedOnFail = failingStore.loadActive(now)
        assertTrue(loadedOnFail is LostFoundStoreReadResult.Loaded)
        assertEquals(1, (loadedOnFail as LostFoundStoreReadResult.Loaded).items.size)
        assertTrue("legacy file must remain when encryption fails", legacy.isFile)
        assertFalse("primary file must not be created with plaintext", primary.exists())

        val okStore = LostFoundLocalStore(file = primary, crypto = xorCrypto(), legacyPlainFile = legacy)
        val migrated = okStore.loadActive(now)
        assertTrue(migrated is LostFoundStoreReadResult.Loaded)
        val items = (migrated as LostFoundStoreReadResult.Loaded).items
        assertEquals(1, items.size)
        assertEquals("legacy-secret-xyz", items.first().manageToken)
        assertTrue(primary.isFile)
        assertFalse(legacy.exists())
        assertFalse(String(primary.readBytes(), Charsets.ISO_8859_1).contains("legacy-secret-xyz"))

        // persistRecords returns Failed when encryption fails, then succeeds once recovered.
        val recNew = items.first().copy(id = "00000000-0000-4000-8000-000000000011", manageToken = "new-secret")
        assertTrue(failingStore.saveNew(recNew, now) is LostFoundStoreSaveResult.Failed)
        failEncrypt = false
        val persisted = failingStore.persistRecords(listOf(recNew), now)
        assertTrue(persisted is LostFoundStoreSaveResult.Saved)
        assertEquals(2, (persisted as LostFoundStoreSaveResult.Saved).items.size)
    }
}
