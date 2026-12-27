package com.upcpocket.app.timetable

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import java.time.Instant
import java.time.LocalDate

/**
 * 宿主向首页七日时间轴提供的本机作业窄视图。
 *
 * 课表模块不依赖学习平台或待办模块；作业读取与打开编辑由宿主适配。
 */
data class TimetableHomeworkEntry(
    val id: String,
    val platformLabel: String,
    val title: String,
    val course: String,
    val dueAt: Long,
    val completed: Boolean = false,
    val hasSourceUrl: Boolean = false,
)

sealed interface TimetableHomeworkState {
    data object Loading : TimetableHomeworkState
    data object Failed : TimetableHomeworkState
    data class Ready(val entries: List<TimetableHomeworkEntry>) : TimetableHomeworkState
}

interface TimetableHomeworkFeed {
    @Composable
    fun state(): TimetableHomeworkState

    fun openEdit(id: String)
}

val LocalTimetableHomework = compositionLocalOf<TimetableHomeworkFeed?> { null }

internal fun timetableHomeworkDueOnDate(entry: TimetableHomeworkEntry, date: LocalDate): Boolean =
    Instant.ofEpochMilli(entry.dueAt).atZone(TIMETABLE_ZONE).toLocalDate() == date

internal fun timetableHomeworkMinute(entry: TimetableHomeworkEntry): Int {
    val time = Instant.ofEpochMilli(entry.dueAt).atZone(TIMETABLE_ZONE).toLocalTime()
    return time.hour * 60 + time.minute
}
