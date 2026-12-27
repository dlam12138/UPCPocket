package com.upcpocket.app.ui.agenda

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.learning.LearningAssignment
import com.upcpocket.app.learning.LearningAssignmentAccess
import com.upcpocket.app.learning.LearningAssignmentEditor
import com.upcpocket.app.learning.LearningAssignmentRead
import com.upcpocket.app.timetable.TimetableHomeworkEntry
import com.upcpocket.app.timetable.TimetableHomeworkFeed
import com.upcpocket.app.timetable.TimetableHomeworkState
import com.upcpocket.app.ui.components.GlassAlertDialog
import com.upcpocket.app.ui.components.GlassTextButton
import com.upcpocket.app.ui.todo.TodoHomeworkBridge
import com.upcpocket.app.ui.todo.TodoHomeworkEntry
import com.upcpocket.app.ui.todo.TodoHomeworkState
import java.io.Serializable
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

sealed interface HomeworkEditorRequest : Serializable {
    data class Add(val initialDueAt: Long?) : HomeworkEditorRequest
    data class Edit(val id: String) : HomeworkEditorRequest
}

data class HostHomeworkAdapters(
    val todo: TodoHomeworkBridge,
    val timetable: TimetableHomeworkFeed,
)

/**
 * 把学习平台插件的作业存储能力适配为待办模块与首页时间轴的窄接口。
 *
 * 两个 feature 模块均不直接依赖 `:feature:learning-platforms`；若插件未激活，返回 null。
 */
@Composable
fun rememberHostHomeworkAdapters(
    access: LearningAssignmentAccess?,
    onOpenEditor: (HomeworkEditorRequest) -> Unit,
): HostHomeworkAdapters? {
    if (access == null) return null
    val scope = rememberCoroutineScope()
    val latestOpenEditor by rememberUpdatedState(onOpenEditor)
    return remember(access, scope) {
        val todoBridge = object : TodoHomeworkBridge {
            @Composable
            override fun state(): TodoHomeworkState {
                LaunchedEffect(access) { access.ensureLoaded() }
                val read by access.records.collectAsStateWithLifecycle()
                return remember(read) { read.toTodoHomeworkState() }
            }

            override fun reload() {
                scope.launch { access.reload() }
            }

            override fun openCreate(date: LocalDate?, zone: ZoneId) {
                val initialDueAt = date?.atTime(23, 59)?.atZone(zone)?.toInstant()?.toEpochMilli()
                latestOpenEditor(HomeworkEditorRequest.Add(initialDueAt))
            }

            override fun openEdit(id: String) {
                latestOpenEditor(HomeworkEditorRequest.Edit(id))
            }

            override suspend fun setCompleted(id: String, completed: Boolean): Boolean =
                access.setCompleted(id, completed)

            override fun openSourceOrPlatform(context: Context, id: String): Boolean {
                val item = (access.records.value as? LearningAssignmentRead.Ready)
                    ?.assignments
                    ?.firstOrNull { it.id == id }
                    ?: return false
                return access.openSourceOrPlatform(context, item.details)
            }
        }
        val timetableFeed = object : TimetableHomeworkFeed {
            @Composable
            override fun state(): TimetableHomeworkState {
                LaunchedEffect(access) { access.ensureLoaded() }
                val read by access.records.collectAsStateWithLifecycle()
                return remember(read) { read.toTimetableHomeworkState() }
            }

            override fun openEdit(id: String) {
                latestOpenEditor(HomeworkEditorRequest.Edit(id))
            }
        }
        HostHomeworkAdapters(todo = todoBridge, timetable = timetableFeed)
    }
}

@Composable
fun HomeworkEditorHost(
    access: LearningAssignmentAccess,
    request: HomeworkEditorRequest?,
    onDismiss: () -> Unit,
) {
    if (request == null) return
    val generation = rememberSaveable(HomeworkRequestIdentity(request)) { UUID.randomUUID().toString() }
    val currentRequest by rememberUpdatedState(request)
    val currentGeneration by rememberUpdatedState(generation)
    val currentDismiss by rememberUpdatedState(onDismiss)
    val read by access.records.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(access, request) {
        access.ensureLoaded()
    }

    val dismissActive = {
        if (currentRequest === request && currentGeneration == generation) currentDismiss()
    }

    key(generation) {
        var saving by remember { mutableStateOf(false) }
        var operationError by remember { mutableStateOf<String?>(null) }

        when (val current = read) {
            LearningAssignmentRead.Loading -> HomeworkNoticeDialog(
                message = "正在读取本机作业…",
                onDismiss = dismissActive,
            )

            LearningAssignmentRead.Failed -> HomeworkNoticeDialog(
                message = "读取本机作业失败，已保留原文件避免覆盖。",
                onRetry = { scope.launch { access.reload() } },
                onDismiss = dismissActive,
            )

            is LearningAssignmentRead.Ready -> {
                val original: LearningAssignment? = when (request) {
                    is HomeworkEditorRequest.Add -> null
                    is HomeworkEditorRequest.Edit -> current.assignments.firstOrNull { it.id == request.id }
                }
                if (request is HomeworkEditorRequest.Edit && original == null) {
                    HomeworkNoticeDialog(
                        message = "作业已不存在。",
                        onDismiss = dismissActive,
                    )
                } else {
                    LearningAssignmentEditor(
                        original = original?.details,
                        saving = saving,
                        saveError = operationError,
                        initialDueAt = (request as? HomeworkEditorRequest.Add)?.initialDueAt,
                        onDismiss = { if (!saving) dismissActive() },
                        onSave = { details ->
                            if (!saving) {
                                saving = true
                                operationError = null
                                scope.launch {
                                    try {
                                        if (access.save(original?.id, details)) {
                                            dismissActive()
                                        } else {
                                            operationError = "保存失败，请重试"
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        operationError = "保存失败，请重试"
                                    } finally {
                                        saving = false
                                    }
                                }
                            }
                        },
                        onDelete = original?.let { target ->
                            {
                                if (!saving) {
                                    saving = true
                                    operationError = null
                                    scope.launch {
                                        try {
                                            if (access.remove(target.id)) {
                                                dismissActive()
                                            } else {
                                                operationError = "删除失败，请重试"
                                            }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            operationError = "删除失败，请重试"
                                        } finally {
                                            saving = false
                                        }
                                    }
                                }
                            }
                        },
                        onOpenSource = original?.let { target ->
                            {
                                if (!access.openSourceOrPlatform(context, target.details)) {
                                    operationError = "暂时无法打开原平台或链接，请重试"
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeworkNoticeDialog(
    message: String,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)? = null,
) {
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("作业") },
        text = {
            Column {
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            GlassTextButton(onClick = onRetry ?: onDismiss) {
                Text(if (onRetry != null) "重试" else "关闭")
            }
        },
        dismissButton = if (onRetry != null) {
            {
                GlassTextButton(onClick = onDismiss) { Text("关闭") }
            }
        } else {
            null
        },
    )
}

private class HomeworkRequestIdentity(private val request: HomeworkEditorRequest?) {
    override fun equals(other: Any?): Boolean = other is HomeworkRequestIdentity && request === other.request
    override fun hashCode(): Int = System.identityHashCode(request)
}

private fun LearningAssignmentRead.toTodoHomeworkState(): TodoHomeworkState = when (this) {
    LearningAssignmentRead.Loading -> TodoHomeworkState.Loading
    LearningAssignmentRead.Failed -> TodoHomeworkState.Failed
    is LearningAssignmentRead.Ready -> TodoHomeworkState.Ready(
        assignments.map { assignment ->
            TodoHomeworkEntry(
                id = assignment.id,
                platformLabel = assignment.details.platform.label,
                title = assignment.details.title,
                course = assignment.details.course,
                dueAt = assignment.details.dueAt,
                completed = assignment.details.completed,
                hasSourceUrl = assignment.details.sourceUrl != null,
            )
        },
    )
}

private fun LearningAssignmentRead.toTimetableHomeworkState(): TimetableHomeworkState = when (this) {
    LearningAssignmentRead.Loading -> TimetableHomeworkState.Loading
    LearningAssignmentRead.Failed -> TimetableHomeworkState.Failed
    is LearningAssignmentRead.Ready -> TimetableHomeworkState.Ready(
        assignments.mapNotNull { assignment ->
            val dueAt = assignment.details.dueAt ?: return@mapNotNull null
            TimetableHomeworkEntry(
                id = assignment.id,
                platformLabel = assignment.details.platform.label,
                title = assignment.details.title,
                course = assignment.details.course,
                dueAt = dueAt,
                completed = assignment.details.completed,
                hasSourceUrl = assignment.details.sourceUrl != null,
            )
        },
    )
}
