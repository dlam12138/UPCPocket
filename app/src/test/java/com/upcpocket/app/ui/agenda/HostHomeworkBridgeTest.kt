package com.upcpocket.app.ui.agenda

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.learning.LearningAssignment
import com.upcpocket.app.learning.LearningAssignmentAccess
import com.upcpocket.app.learning.LearningAssignmentDetails
import com.upcpocket.app.learning.LearningAssignmentPlatform
import com.upcpocket.app.learning.LearningAssignmentRead
import com.upcpocket.app.timetable.TimetableHomeworkState
import com.upcpocket.app.ui.todo.TodoHomeworkState
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class HostHomeworkBridgeTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun createEditAndDeleteHomeworkThroughHostEditorAndAdapters() {
        val access = FakeLearningAssignmentAccess()
        var request by mutableStateOf<HomeworkEditorRequest?>(null)
        var adapters: HostHomeworkAdapters? = null
        var todoState: TodoHomeworkState? = null
        var timetableState: TimetableHomeworkState? = null

        rule.setContent {
            MaterialTheme {
                adapters = rememberHostHomeworkAdapters(access) { request = it }
                adapters?.let {
                    todoState = it.todo.state()
                    timetableState = it.timetable.state()
                }
                HomeworkEditorHost(
                    access = access,
                    request = request,
                    onDismiss = { request = null },
                )
            }
        }
        rule.waitForIdle()
        assertTrue(todoState is TodoHomeworkState.Ready)
        assertTrue(timetableState is TimetableHomeworkState.Ready)

        // Open create from todo bridge with selected date.
        val zone = ZoneId.of("Asia/Shanghai")
        rule.runOnIdle {
            adapters!!.todo.openCreate(LocalDate.parse("2026-12-27"), zone)
        }
        rule.waitForIdle()
        rule.onNodeWithText("新增作业").assertIsDisplayed()
        rule.onNodeWithTag("assignment_title_input").performTextInput("微积分作业")
        rule.onNodeWithTag("assignment_course_input").performTextInput("高等数学")
        rule.onNodeWithTag("assignment_confirm_button").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("预览作业").assertIsDisplayed()
        rule.onNodeWithTag("assignment_confirm_button").performClick()
        rule.waitForIdle()

        assertNull(request)
        val saved = (access.records.value as LearningAssignmentRead.Ready).assignments.single()
        assertEquals("微积分作业", saved.details.title)
        assertEquals(1, (todoState as TodoHomeworkState.Ready).items.size)
        assertEquals(1, (timetableState as TimetableHomeworkState.Ready).entries.size)

        // Open edit from timetable feed and delete with confirmation.
        rule.runOnIdle {
            adapters!!.timetable.openEdit(saved.id)
        }
        rule.waitForIdle()
        rule.onNodeWithText("编辑作业").assertIsDisplayed()
        rule.onNodeWithTag("assignment_delete_button")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(300)
        rule.waitForIdle()
        rule.onNodeWithText("删除这条作业？").assertIsDisplayed()
        rule.onNodeWithText("删除").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        assertNull(request)
        assertTrue((access.records.value as LearningAssignmentRead.Ready).assignments.isEmpty())
    }

    @Test
    fun failedStorageReadShowsRetryAndDoesNotOpenEditor() {
        val access = FakeLearningAssignmentAccess(failReads = true)
        var request by mutableStateOf<HomeworkEditorRequest?>(HomeworkEditorRequest.Add(null))

        rule.setContent {
            MaterialTheme {
                HomeworkEditorHost(
                    access = access,
                    request = request,
                    onDismiss = { request = null },
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("读取本机作业失败，已保留原文件避免覆盖。").assertIsDisplayed()
        rule.onNodeWithText("重试").performClick()
        rule.waitForIdle()
        assertEquals(1, access.reloadCalls)
        assertEquals(0, access.saveCalls)
    }

    private class FakeLearningAssignmentAccess(
        private val failReads: Boolean = false,
    ) : LearningAssignmentAccess {
        private val flow = MutableStateFlow<LearningAssignmentRead>(LearningAssignmentRead.Loading)
        override val records: StateFlow<LearningAssignmentRead> = flow.asStateFlow()
        var reloadCalls = 0
        var saveCalls = 0

        override suspend fun ensureLoaded() {
            if (flow.value is LearningAssignmentRead.Loading) {
                flow.value = if (failReads) LearningAssignmentRead.Failed else LearningAssignmentRead.Ready(emptyList())
            }
        }

        override suspend fun reload() {
            reloadCalls++
            flow.value = if (failReads) LearningAssignmentRead.Failed else LearningAssignmentRead.Ready(emptyList())
        }

        override suspend fun save(id: String?, details: LearningAssignmentDetails): Boolean {
            saveCalls++
            val current = (flow.value as? LearningAssignmentRead.Ready)?.assignments ?: return false
            val updated = if (id == null) {
                current + LearningAssignment("hw-${current.size + 1}", details)
            } else {
                current.map { if (it.id == id) it.copy(details = details) else it }
            }
            flow.value = LearningAssignmentRead.Ready(updated)
            return true
        }

        override suspend fun setCompleted(id: String, completed: Boolean): Boolean {
            val current = (flow.value as? LearningAssignmentRead.Ready)?.assignments ?: return false
            if (current.none { it.id == id }) return false
            flow.value = LearningAssignmentRead.Ready(
                current.map { if (it.id == id) it.copy(details = it.details.copy(completed = completed)) else it },
            )
            return true
        }

        override suspend fun remove(id: String): Boolean {
            val current = (flow.value as? LearningAssignmentRead.Ready)?.assignments ?: return false
            flow.value = LearningAssignmentRead.Ready(current.filterNot { it.id == id })
            return true
        }

        override fun openSourceOrPlatform(context: Context, details: LearningAssignmentDetails): Boolean = true
        override fun openPlatform(context: Context, platform: LearningAssignmentPlatform): Boolean = true
    }
}
