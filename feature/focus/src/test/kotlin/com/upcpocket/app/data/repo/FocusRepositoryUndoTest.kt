package com.upcpocket.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.data.db.AppDatabase
import com.upcpocket.app.domain.Phase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class FocusRepositoryUndoTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: FocusRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FocusRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun deleteSessionAndCaptureCanBeRestored() = runBlocking {
        val id = repo.addManualSession(
            startedAt = 1_700_000_000_000L,
            actualSeconds = 1500,
            tagId = null,
            tagName = "自习",
            note = "撤销测试",
        )
        val deleted = repo.deleteSessionAndCapture(id)
        assertNotNull(deleted)
        assertNull(repo.sessionById(id))

        val restoredId = repo.restoreSession(checkNotNull(deleted))
        assertEquals(id, restoredId)
        val restored = repo.sessionById(id)
        assertNotNull(restored)
        assertEquals(Phase.FOCUS, restored?.phase)
        assertEquals("自习", restored?.tagName)
        assertEquals("撤销测试", restored?.note)
        assertEquals(1500, restored?.actualSeconds)
    }
}
