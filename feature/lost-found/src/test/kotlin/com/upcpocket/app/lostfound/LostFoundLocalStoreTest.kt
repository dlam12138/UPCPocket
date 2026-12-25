package com.upcpocket.app.lostfound

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LostFoundLocalStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `persists syncs resolves deletes prunes expired and recovers corrupt file`() = runTest {
        val file = tempFolder.newFile("my-posts-v1.json")
        val now = 1_700_000_000L
        val store = LostFoundLocalStore(file)

        val rec1 = LostFoundMyPostRecord(
            id = "00000000-0000-4000-8000-000000000001",
            manageToken = "tok1",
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
            manageToken = "tok2",
            expiresAt = now - 10L,
        )
        store.saveNew(expired, now - 100L)
        val active = store.saveNew(rec1, now)
        assertEquals(1, active.size)
        assertEquals(rec1.id, active.first().id)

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

        file.writeText("{not-valid-json")
        assertTrue(store.loadActive(now).isEmpty())
    }
}
