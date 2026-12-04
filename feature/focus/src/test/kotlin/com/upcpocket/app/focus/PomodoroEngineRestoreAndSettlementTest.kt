package com.upcpocket.app.focus

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.data.db.AppDatabase
import com.upcpocket.app.data.prefs.FocusPrefsStore
import com.upcpocket.app.data.repo.FocusRepository
import com.upcpocket.app.domain.Phase
import com.upcpocket.app.domain.TimerSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class PomodoroEngineRestoreAndSettlementTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun pendingIntent(context: Application): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(),
            PendingIntent.FLAG_IMMUTABLE,
        )

    @Test
    fun `restore invalidates residual snapshot when session is already settled in database`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FocusRepository(db)
            val prefs = FocusPrefsStore(context, json)
            val notifications = PomodoroNotifications(context) { pendingIntent(context) }

            val startedAt = 1_700_000_000_000L
            val sessionId = repo.startSession(
                phase = Phase.FOCUS,
                tagId = null,
                tagName = "自习",
                plannedSeconds = 1500,
                startedAt = startedAt,
            )
            assertTrue(repo.finishSession(
                id = sessionId,
                endedAt = startedAt + 1_500_000L,
                actualSeconds = 1500,
                completed = true,
            ))

            prefs.saveSnapshot(
                TimerSnapshot(
                    phase = Phase.FOCUS,
                    running = true,
                    startedAt = startedAt,
                    plannedSeconds = 1500,
                    tagName = "自习",
                    sessionId = sessionId,
                    focusRound = 0,
                ),
            )

            val engine = PomodoroEngine(
                context = context,
                prefs = prefs,
                repo = repo,
                notifier = notifications,
                now = { startedAt + 2_000_000L },
                scopeDispatcher = Dispatchers.Unconfined,
            )
            engine.restore()

            assertTrue(engine.state.value.idle)
            assertTrue(prefs.snapshot().idle)
            engine.shutdown()
        } finally {
            db.close()
        }
    }

    @Test
    fun `duplicate settlement preserves first recorded duration and completion state`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FocusRepository(db)
            val prefs = FocusPrefsStore(context, json)
            val notifications = PomodoroNotifications(context) { pendingIntent(context) }

            val startedAt = 1_700_000_000_000L
            val sessionId = repo.startSession(
                phase = Phase.FOCUS,
                tagId = null,
                tagName = "写代码",
                plannedSeconds = 1500,
                startedAt = startedAt,
            )

            // First settlement: completed after 1500s
            repo.finishSession(
                id = sessionId,
                endedAt = startedAt + 1_500_000L,
                actualSeconds = 1500,
                completed = true,
            )
            // Duplicate settlement must preserve the result and concurrent fields such as notes.
            repo.updateNote(sessionId, "课堂笔记")
            assertFalse(repo.finishSession(
                id = sessionId,
                endedAt = startedAt + 2_500_000L,
                actualSeconds = 200,
                completed = false,
            ))

            val stored = repo.sessionById(sessionId)
            assertNotNull(stored)
            assertEquals(startedAt + 1_500_000L, stored!!.endedAt)
            assertEquals(1500, stored.actualSeconds)
            assertTrue(stored.completed)
            assertEquals("课堂笔记", stored.note)

            // Also verify repeated stop() calls on PomodoroEngine do not overwrite a session started and settled
            var currentNow = startedAt + 3_000_000L
            val engine = PomodoroEngine(
                context = context,
                prefs = prefs,
                repo = repo,
                notifier = notifications,
                now = { currentNow },
                scopeDispatcher = Dispatchers.Unconfined,
            )
            engine.start(phase = Phase.FOCUS, tagName = "听课")
            assertTrue(repo.unfinished().isEmpty())
            engine.restore()
            val startedUi = withTimeout(5_000L) { engine.state.first { !it.idle } }
            val activeId = startedUi.snapshot.sessionId
            assertTrue(activeId > 0L)
            currentNow += 420_000L
            engine.stop()
            currentNow += 300_000L
            engine.stop()
            withTimeout(5_000L) { engine.state.first { it.idle } }

            val stoppedRow = repo.sessionById(activeId)!!
            assertEquals(420, stoppedRow.actualSeconds)
            assertFalse(stoppedRow.completed)
            assertTrue(engine.state.value.idle)
            engine.shutdown()
        } finally {
            db.close()
        }
    }

    @Test
    fun `restore keeps normal in-progress timer running with accurate remaining time`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FocusRepository(db)
            val prefs = FocusPrefsStore(context, json)
            val notifications = PomodoroNotifications(context) { pendingIntent(context) }

            val startedAt = 1_700_000_000_000L
            val sessionId = repo.startSession(
                phase = Phase.FOCUS,
                tagId = null,
                tagName = "背单词",
                plannedSeconds = 1500,
                startedAt = startedAt,
            )
            prefs.saveSnapshot(
                TimerSnapshot(
                    phase = Phase.FOCUS,
                    running = true,
                    startedAt = startedAt,
                    plannedSeconds = 1500,
                    tagName = "背单词",
                    sessionId = sessionId,
                    focusRound = 1,
                ),
            )

            // Simulate process restart 300s later while session is still unsettled (endedAt == 0)
            val engine = PomodoroEngine(
                context = context,
                prefs = prefs,
                repo = repo,
                notifier = notifications,
                now = { startedAt + 300_000L },
                scopeDispatcher = Dispatchers.Unconfined,
            )
            engine.restore()

            val ui = engine.state.value
            assertFalse(ui.idle)
            assertTrue(ui.running)
            assertEquals(sessionId, ui.snapshot.sessionId)
            assertEquals(1200, ui.remainingSeconds)
            assertEquals(0L, repo.sessionById(sessionId)?.endedAt)
            engine.shutdown()
        } finally {
            db.close()
        }
    }

    @Test
    fun `two starts before the first snapshot is saved create only one session`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val prefs = FocusPrefsStore(context, json)
        val repo = FocusRepository(db)
        val engine = PomodoroEngine(
            context, prefs, repo, PomodoroNotifications(context) { pendingIntent(context) },
            now = { 1_700_000_000_000L },
            scopeDispatcher = Dispatchers.Unconfined,
        )
        try {
            engine.restore()
            db.withTransaction {
                engine.start()
                engine.start()
            }
            val active = withTimeout(5_000L) { engine.state.first { it.running } }
            engine.pause()
            val paused = withTimeout(5_000L) { engine.state.first { it.paused } }

            assertEquals(active.snapshot.sessionId, paused.snapshot.sessionId)
            assertEquals(paused.snapshot.sessionId, repo.unfinished().single().id)
            assertEquals(paused.snapshot, prefs.snapshot())
        } finally {
            engine.shutdown()
            db.close()
        }
    }

    @Test
    fun `commands queued for the skipped phase do not change the next snapshot`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val prefs = FocusPrefsStore(context, json)
        val repo = FocusRepository(db)
        val engine = PomodoroEngine(
            context, prefs, repo, PomodoroNotifications(context) { pendingIntent(context) },
            now = { 1_700_000_000_000L },
            scopeDispatcher = Dispatchers.Unconfined,
        )
        try {
            engine.restore()
            engine.start()
            val focus = withTimeout(5_000L) { engine.state.first { it.running } }
            db.withTransaction {
                engine.skip()
                engine.pause()
                engine.extend(5)
                engine.stop()
            }
            val next = withTimeout(5_000L) {
                engine.state.first { it.phase == Phase.SHORT_BREAK && it.running }
            }
            engine.pause()
            val paused = withTimeout(5_000L) {
                engine.state.first { it.snapshot.sessionId == next.snapshot.sessionId && it.paused }
            }

            assertEquals(300, paused.snapshot.plannedSeconds)
            assertEquals(paused.snapshot, prefs.snapshot())
            assertEquals(paused.snapshot.sessionId, repo.unfinished().single().id)
            assertFalse(repo.sessionById(focus.snapshot.sessionId)!!.completed)
        } finally {
            engine.shutdown()
            db.close()
        }
    }

    @Test
    fun `stop after deleting the live record still clears the snapshot and advances`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val prefs = FocusPrefsStore(context, json)
        val repo = FocusRepository(db)
        val engine = PomodoroEngine(
            context, prefs, repo, PomodoroNotifications(context) { pendingIntent(context) },
            now = { 1_700_000_000_000L },
            scopeDispatcher = Dispatchers.Unconfined,
        )
        try {
            engine.restore()
            engine.start()
            val active = withTimeout(5_000L) { engine.state.first { it.running } }
            repo.deleteSession(active.snapshot.sessionId)
            engine.stop()
            val stopped = withTimeout(5_000L) { engine.state.first { it.idle } }

            assertEquals(Phase.SHORT_BREAK, stopped.phase)
            assertTrue(prefs.snapshot().idle)
            assertTrue(repo.records().isEmpty())
        } finally {
            engine.shutdown()
            db.close()
        }
    }
}
