package com.upcpocket.app.ui.agenda

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.timetable.TimetableAgendaState
import com.upcpocket.app.timetable.TimetableAgendaWindow
import com.upcpocket.app.todo.PersonalSchedule
import com.upcpocket.app.todo.PersonalScheduleStore
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class HostTimetablePersonalAgendaTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun returningAfterHostDisposalKeepsReadyWindowStateWithoutLoadingFlash() {
        val window = TimetableAgendaWindow(fromInclusive = 1_000L, untilExclusive = 2_000L)
        val schedulesFlow = MutableSharedFlow<List<PersonalSchedule>>(
            replay = 0,
            extraBufferCapacity = 1,
        )
        val store = object : PersonalScheduleStore {
            override fun observeWindow(
                fromInclusive: Long,
                untilExclusive: Long,
            ): Flow<List<PersonalSchedule>> = schedulesFlow

            override suspend fun byId(id: String): PersonalSchedule? = null
            override suspend fun add(
                title: String,
                startAt: Long,
                endAt: Long,
                location: String?,
                note: String?,
            ): PersonalSchedule = error("unused")

            override suspend fun update(
                id: String,
                expectedRevision: Int,
                title: String,
                startAt: Long,
                endAt: Long,
                location: String?,
                note: String?,
            ): PersonalSchedule? = null

            override suspend fun delete(id: String, expectedRevision: Int): PersonalSchedule? = null
        }

        val item = PersonalSchedule(
            id = "agenda-1",
            title = "实验准备",
            startAt = 1_200L,
            endAt = 1_500L,
            location = "逸夫楼",
            note = null,
            revision = 1,
        )

        var showConsumer by mutableStateOf(true)
        var observed: TimetableAgendaState? = null
        var cachedBeforeReturn: TimetableAgendaState? = null

        rule.setContent {
            val agenda = rememberTimetablePersonalAgenda(
                store = store,
                openCreate = {},
                openEdit = {},
            )!!
            cachedBeforeReturn = agenda.cachedWindowState(window)
            if (showConsumer) {
                observed = agenda.windowState(window)
            }
        }

        rule.waitForIdle()
        assertNull(cachedBeforeReturn)
        assertEquals(TimetableAgendaState.Loading, observed)

        rule.runOnIdle {
            assertTrue(schedulesFlow.tryEmit(listOf(item)))
        }
        rule.waitForIdle()
        val firstReady = observed as TimetableAgendaState.Ready
        assertEquals(listOf("实验准备"), firstReady.entries.map { it.title })

        // Simulate navigating to Settings (disposing the consumer inside NavHost), then returning.
        rule.runOnIdle {
            showConsumer = false
            observed = null
        }
        rule.waitForIdle()

        rule.runOnIdle {
            showConsumer = true
        }
        rule.waitForIdle()

        // Even before schedulesFlow emits again, the re-entered consumer gets Ready immediately.
        assertEquals(firstReady, observed)
        assertEquals(firstReady, cachedBeforeReturn)
    }

    @Test
    fun unifiedCreateCallbacksForwardScheduleTodoAndHomework() {
        val store = object : PersonalScheduleStore {
            override fun observeWindow(fromInclusive: Long, untilExclusive: Long): Flow<List<PersonalSchedule>> =
                MutableSharedFlow()
            override suspend fun byId(id: String): PersonalSchedule? = null
            override suspend fun add(title: String, startAt: Long, endAt: Long, location: String?, note: String?): PersonalSchedule =
                error("unused")
            override suspend fun update(id: String, expectedRevision: Int, title: String, startAt: Long, endAt: Long, location: String?, note: String?): PersonalSchedule? =
                null
            override suspend fun delete(id: String, expectedRevision: Int): PersonalSchedule? = null
        }
        val day = LocalDate.parse("2026-12-30")
        val calls = mutableListOf<Pair<String, LocalDate>>()
        var fallbackOnly: com.upcpocket.app.timetable.TimetablePersonalAgenda? = null
        var full: com.upcpocket.app.timetable.TimetablePersonalAgenda? = null

        rule.setContent {
            fallbackOnly = rememberTimetablePersonalAgenda(
                store = store,
                openCreate = { calls += "fallback" to it },
                openEdit = {},
            )
            full = rememberTimetablePersonalAgenda(
                store = store,
                openCreate = { calls += "fallback" to it },
                openEdit = {},
                openCreateWithOrigin = { date, _ -> calls += "fallback" to date },
                openEditWithOrigin = { _, _ -> },
                openCreateScheduleWithOrigin = { date, _ -> calls += "schedule" to date },
                openCreateTodoWithOrigin = { date, _ -> calls += "todo" to date },
                openCreateHomeworkWithOrigin = { date, _ -> calls += "homework" to date },
            )
        }
        rule.waitForIdle()
        assertFalse(fallbackOnly!!.supportsUnifiedCreate)
        assertFalse(fallbackOnly!!.supportsHomeworkCreate)
        assertTrue(full!!.supportsUnifiedCreate)
        assertTrue(full!!.supportsHomeworkCreate)

        full!!.openCreateSchedule(day)
        full!!.openCreateTodo(day)
        full!!.openCreateHomework(day)
        assertEquals(listOf("schedule" to day, "todo" to day, "homework" to day), calls)
    }
}
