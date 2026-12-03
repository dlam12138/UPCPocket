package com.upcpocket.app.focus

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.room.Room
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
            repo.finishSession(
                id = sessionId,
                endedAt = startedAt + 1_500_000L,
                actualSeconds = 1500,
                completed = true,
            )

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
            // Duplicate settlement attempt with different duration and completed=false must be ignored
            repo.finishSession(
                id = sessionId,
                endedAt = startedAt + 2_500_000L,
                actualSeconds = 200,
                completed = false,
            )

            val stored = repo.sessionById(sessionId)
            assertNotNull(stored)
            assertEquals(startedAt + 1_500_000L, stored!!.endedAt)
            assertEquals(1500, stored.actualSeconds)
            assertTrue(stored.completed)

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
}
