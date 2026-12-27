package com.upcpocket.app.ui.todo

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.upcpocket.app.todo.data.TodoFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 宿主向待办模块提供的本机作业窄视图。
 *
 * 待办模块不依赖学习平台模块，也不直接读写作业存储文件；加载、编辑、删除与打开原平台
 * 均由宿主通过已激活的插件能力适配。
 */
data class TodoHomeworkEntry(
    val id: String,
    val platformLabel: String,
    val title: String,
    val course: String,
    val dueAt: Long? = null,
    val completed: Boolean = false,
    val hasSourceUrl: Boolean = false,
)

sealed interface TodoHomeworkState {
    data object Loading : TodoHomeworkState
    data object Failed : TodoHomeworkState
    data class Ready(val items: List<TodoHomeworkEntry>) : TodoHomeworkState
}

interface TodoHomeworkBridge {
    @Composable
    fun state(): TodoHomeworkState

    fun reload()
    fun openCreate(date: LocalDate?, zone: ZoneId)
    fun openEdit(id: String)
    suspend fun setCompleted(id: String, completed: Boolean): Boolean
    fun openSourceOrPlatform(context: Context, id: String): Boolean
}

val LocalTodoHomeworkBridge = compositionLocalOf<TodoHomeworkBridge?> { null }

internal object TodoHomeworkSchedule {

    fun itemsForDate(
        items: List<TodoHomeworkEntry>,
        date: LocalDate,
        today: LocalDate,
        zone: ZoneId,
    ): List<TodoHomeworkEntry> = items
        .filter { item ->
            val dueDate = item.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            dueDate == date || (!item.completed && date == today && (dueDate == null || dueDate.isBefore(today)))
        }
        .sortedWith(
            compareBy<TodoHomeworkEntry>(
                { it.completed },
                { it.dueAt ?: Long.MAX_VALUE },
                { it.title },
                { it.id },
            ),
        )

    fun sortedOpen(items: List<TodoHomeworkEntry>): List<TodoHomeworkEntry> = items
        .filterNot { it.completed }
        .sortedWith(
            compareBy<TodoHomeworkEntry>(
                { it.dueAt ?: Long.MAX_VALUE },
                { it.title },
                { it.id },
            ),
        )

    fun sortedCompleted(items: List<TodoHomeworkEntry>): List<TodoHomeworkEntry> = items
        .filter { it.completed }
        .sortedWith(
            compareBy<TodoHomeworkEntry>(
                { it.dueAt ?: Long.MAX_VALUE },
                { it.title },
                { it.id },
            ),
        )

    fun metaLabel(item: TodoHomeworkEntry): String = "${item.platformLabel} · ${item.course}"

    fun deadlineLabel(dueAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "截止 ${TodoFormat.shortTime(dueAt, now, zone)}"
}
