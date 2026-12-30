package com.upcpocket.app.ui.todo

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.todo.PersonalSchedule
import com.upcpocket.app.todo.PersonalScheduleStore
import com.upcpocket.app.todo.TodoStore
import com.upcpocket.app.todo.data.TodoDeletedTask
import com.upcpocket.app.todo.data.TodoImportance
import com.upcpocket.app.todo.data.TodoMoveDirection
import com.upcpocket.app.todo.data.TodoSnapshot
import com.upcpocket.app.todo.data.TodoSortMode
import com.upcpocket.app.todo.data.TodoTask
import com.upcpocket.app.todo.reminder.TodoReminderAccess
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TodoHomeworkIntegrationTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun agendaTypeChooserOffersHomeworkAndDispatchesSelectedDate() {
        val zone = ZoneId.of("Asia/Shanghai")
        val date = LocalDate.parse("2026-12-27")
        var request by mutableStateOf<AgendaEditorRequest?>(AgendaEditorRequest.Add(date, zone))
        var created: Pair<LocalDate?, ZoneId>? = null
        val bridge = FakeHomeworkBridge(TodoHomeworkState.Ready(emptyList())) { d, z -> created = d to z }

        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalTodoHomeworkBridge provides bridge) {
                    AgendaEditorHost(
                        todoStore = EmptyTodoStore(),
                        personalScheduleStore = EmptyPersonalScheduleStore(),
                        request = request,
                        onDismiss = { request = null },
                    )
                }
            }
        }
        rule.onNodeWithText("新建").assertIsDisplayed()
        rule.onNodeWithText("作业").assertIsDisplayed()
        rule.onNodeWithTag("agenda_type_homework").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        assertEquals(date to zone, created)
        assertEquals(null, request)
    }

    @Test
    fun directAddTodoAndAddScheduleSkipTypeChooser() {
        val zone = ZoneId.of("Asia/Shanghai")
        val date = LocalDate.parse("2026-12-27")
        var request by mutableStateOf<AgendaEditorRequest?>(AgendaEditorRequest.AddTodo(date, zone))

        rule.setContent {
            MaterialTheme {
                AgendaEditorHost(
                    todoStore = EmptyTodoStore(),
                    personalScheduleStore = EmptyPersonalScheduleStore(),
                    request = request,
                    onDismiss = { request = null },
                )
            }
        }
        rule.onNodeWithText("新增待办").assertIsDisplayed()
        rule.onNodeWithTag("agenda_type_todo").assertDoesNotExist()

        rule.runOnIdle { request = AgendaEditorRequest.AddSchedule(date, zone) }
        rule.waitForIdle()
        rule.onNodeWithText("新增日程").assertIsDisplayed()
        rule.onNodeWithTag("agenda_type_schedule").assertDoesNotExist()
    }

    @Test
    fun scheduleSectionShowsDayHomeworkHandlesToggleAndRetry() {
        val zone = ZoneId.of("Asia/Shanghai")
        val now = LocalDate.parse("2026-12-27").atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val dueToday = LocalDate.parse("2026-12-27").atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val dueOtherDay = LocalDate.parse("2026-12-29").atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val bridge = FakeHomeworkBridge(
            TodoHomeworkState.Failed,
        )

        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalTodoHomeworkBridge provides bridge) {
                    TodoScheduleSection(
                        store = EmptyTodoStore(),
                        onOpenAll = {},
                        zone = zone,
                        clock = { now },
                        personalScheduleStore = EmptyPersonalScheduleStore(),
                    )
                }
            }
        }
        rule.onNodeWithText("作业读取失败。").assertIsDisplayed()
        rule.onNodeWithTag("todo_schedule_homework_retry").performClick()
        rule.waitForIdle()
        assertEquals(1, bridge.reloadCalls)

        rule.runOnIdle {
            bridge.stateValue = TodoHomeworkState.Ready(
                listOf(
                    TodoHomeworkEntry("hw-1", "课堂派", "实验报告", "大学物理", dueToday, completed = false),
                    TodoHomeworkEntry("hw-2", "学习通", "预习测验", "高数", dueOtherDay, completed = false),
                ),
            )
        }
        rule.waitForIdle()

        rule.onNodeWithTag("todo_schedule_homework_hw-1").assertIsDisplayed()
        rule.onNodeWithText("实验报告").assertIsDisplayed()
        rule.onNodeWithText("预习测验").assertDoesNotExist()

        rule.onNodeWithContentDescription("标记完成：实验报告").performClick()
        rule.waitForIdle()
        assertEquals("hw-1" to true, bridge.lastToggle)

        rule.onNodeWithTag("todo_schedule_homework_open_hw-1").performClick()
        assertEquals("hw-1", bridge.lastOpenedSource)
    }

    @Test
    fun todoScreenDisplaysHomeworkSectionAndCreateAction() {
        val bridge = FakeHomeworkBridge(
            TodoHomeworkState.Ready(
                listOf(
                    TodoHomeworkEntry("hw-open", "标准雨课堂", "第 3 章练习", "线性代数", completed = false),
                    TodoHomeworkEntry("hw-done", "课堂派", "已完成练习", "大学英语", completed = true),
                ),
            ),
        )
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalTodoHomeworkBridge provides bridge) {
                    TodoScreen(store = EmptyTodoStore())
                }
            }
        }
        rule.onNodeWithText("作业 1").assertIsDisplayed()
        rule.onNodeWithText("第 3 章练习").assertIsDisplayed()
        rule.onNodeWithText("已完成作业 1").assertIsDisplayed()
        rule.onNodeWithTag("todo_homework_add").performClick()
        assertTrue(bridge.createCalled)
    }

    private class FakeHomeworkBridge(
        initial: TodoHomeworkState,
        private val onCreate: ((LocalDate?, ZoneId) -> Unit)? = null,
    ) : TodoHomeworkBridge {
        var stateValue by mutableStateOf(initial)
        var reloadCalls = 0
        var createCalled = false
        var lastToggle: Pair<String, Boolean>? = null
        var lastOpenedSource: String? = null

        @Composable
        override fun state(): TodoHomeworkState = stateValue

        override fun reload() {
            reloadCalls++
        }

        override fun openCreate(date: LocalDate?, zone: ZoneId) {
            createCalled = true
            onCreate?.invoke(date, zone)
        }

        override fun openEdit(id: String) = Unit

        override suspend fun setCompleted(id: String, completed: Boolean): Boolean {
            lastToggle = id to completed
            return true
        }

        override fun openSourceOrPlatform(context: Context, id: String): Boolean {
            lastOpenedSource = id
            return true
        }
    }

    private class EmptyTodoStore : TodoStore {
        private val snapshotFlow = MutableStateFlow(TodoSnapshot(emptyList()))
        override val tasks: Flow<List<TodoTask>> = flowOf(emptyList())
        override val snapshot: Flow<TodoSnapshot> = snapshotFlow
        override val supportsOrdering: Boolean = true
        override val pendingOpenTask = MutableStateFlow<String?>(null)
        override val pendingCreateRequest = MutableStateFlow<String?>(null)
        override suspend fun add(title: String, reminderAt: Long?): TodoTask = error("unused")
        override suspend fun add(title: String, reminderAt: Long?, dueAt: Long?): TodoTask = error("unused")
        override suspend fun add(title: String, reminderAt: Long?, dueAt: Long?, importance: TodoImportance): TodoTask = error("unused")
        override suspend fun edit(id: String, title: String, reminderAt: Long?): Boolean = false
        override suspend fun edit(id: String, title: String, reminderAt: Long?, dueAt: Long?): Boolean = false
        override suspend fun edit(id: String, title: String, reminderAt: Long?, dueAt: Long?, importance: TodoImportance): Boolean = false
        override suspend fun setImportance(id: String, importance: TodoImportance): Boolean = false
        override suspend fun setSortMode(mode: TodoSortMode): Boolean = true
        override suspend fun moveTask(id: String, direction: TodoMoveDirection, expectedNeighborId: String): Boolean = false
        override suspend fun setCompleted(id: String, completed: Boolean): Boolean = false
        override suspend fun delete(id: String): TodoTask? = null
        override suspend fun restore(task: TodoTask): Boolean = false
        override suspend fun deleteWithOrder(id: String): TodoDeletedTask? = null
        override suspend fun restoreWithOrder(deleted: TodoDeletedTask): Boolean = false
        override suspend fun setCompletedIfRevision(id: String, revision: Int, completed: Boolean): TodoTask? = null
        override suspend fun reconcileAll() = Unit
        override fun reminderAccess(): TodoReminderAccess = TodoReminderAccess(true, true)
        override fun openTask(taskId: String) = Unit
        override fun consumeOpenTask() = Unit
        override fun consumeCreateRequest() = Unit
        override fun ensureNotificationChannel() = Unit
    }

    private class EmptyPersonalScheduleStore : PersonalScheduleStore {
        override fun observeWindow(fromInclusive: Long, untilExclusive: Long): Flow<List<PersonalSchedule>> =
            flowOf(emptyList())
        override suspend fun byId(id: String): PersonalSchedule? = null
        override suspend fun add(title: String, startAt: Long, endAt: Long, location: String?, note: String?): PersonalSchedule = error("unused")
        override suspend fun update(id: String, expectedRevision: Int, title: String, startAt: Long, endAt: Long, location: String?, note: String?): PersonalSchedule? = null
        override suspend fun delete(id: String, expectedRevision: Int): PersonalSchedule? = null
    }
}
