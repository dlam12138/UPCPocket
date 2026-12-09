package com.upcpocket.app.widget

import com.upcpocket.app.core.AppGraph
import com.upcpocket.app.timetable.TimetableAgendaSchedule
import com.upcpocket.app.timetable.TimetableAgendaStatus
import com.upcpocket.app.timetable.TimetableAgendaTask
import com.upcpocket.app.timetable.TimetableWidgetAgenda
import com.upcpocket.app.timetable.projectTimetableAgenda
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Reads the final active capabilities on IO; a failure is not an empty agenda. */
internal object TimetableWidgetAgendaReader {
    suspend fun read(start: LocalDate, endExclusive: LocalDate): TimetableWidgetAgenda = withContext(Dispatchers.IO) {
        val schedules = AppGraph.personalScheduleStoreOrNull
        val todos = AppGraph.todoStoreOrNull
        if (schedules == null || todos == null) return@withContext TimetableWidgetAgenda(TimetableAgendaStatus.UNAVAILABLE)
        val zone = ZoneId.of("Asia/Shanghai")
        try {
            val from = start.atStartOfDay(zone).toInstant().toEpochMilli()
            val until = endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()
            val scheduleRows = schedules.observeWindow(from, until).first().map { TimetableAgendaSchedule(it.title, it.startAt, it.endAt) }
            val taskRows = todos.readAgendaWindow(from, until).map { TimetableAgendaTask(it.title, it.completed, it.dueAt, it.reminderAt) }
            projectTimetableAgenda(start, endExclusive, scheduleRows, taskRows)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            TimetableWidgetAgenda(TimetableAgendaStatus.FAILED)
        }
    }
}
