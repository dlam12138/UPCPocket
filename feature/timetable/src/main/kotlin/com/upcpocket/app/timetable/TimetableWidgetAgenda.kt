package com.upcpocket.app.timetable

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Narrow, account-independent local data exposed to a timetable widget. */
enum class TimetableAgendaKind { SCHEDULE, DEADLINE, REMINDER }
enum class TimetableAgendaStatus { READY, READING, UNAVAILABLE, FAILED }
data class TimetableWidgetAgendaEntry(val date: LocalDate, val kind: TimetableAgendaKind, val time: String, val title: String)
data class TimetableWidgetAgenda(val status: TimetableAgendaStatus, val entries: List<TimetableWidgetAgendaEntry> = emptyList()) {
    fun on(date: LocalDate): List<TimetableWidgetAgendaEntry> = entries.filter { it.date == date }
}

data class TimetableAgendaSchedule(val title: String, val startAt: Long, val endAt: Long)
data class TimetableAgendaTask(val title: String, val completed: Boolean, val dueAt: Long?, val reminderAt: Long?)

/** Splits half-open intervals by Shanghai day and never duplicates a task on the same day. */
fun projectTimetableAgenda(start: LocalDate, endExclusive: LocalDate, schedules: List<TimetableAgendaSchedule>, tasks: List<TimetableAgendaTask>): TimetableWidgetAgenda {
    require(start < endExclusive)
    val zone = ZoneId.of("Asia/Shanghai")
    val clock = DateTimeFormatter.ofPattern("HH:mm")
    val entries = mutableListOf<TimetableWidgetAgendaEntry>()
    fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone)
    schedules.forEach { schedule ->
        if (schedule.endAt > schedule.startAt) {
            var day = start
            while (day < endExclusive) {
                val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val until = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                if (schedule.startAt < until && schedule.endAt > from) {
                    entries += TimetableWidgetAgendaEntry(day, TimetableAgendaKind.SCHEDULE, clock.format(at(maxOf(schedule.startAt, from))), schedule.title)
                }
                day = day.plusDays(1)
            }
        }
    }
    tasks.filterNot { it.completed }.forEach { task ->
        val seen = mutableSetOf<LocalDate>()
        listOf(task.dueAt to TimetableAgendaKind.DEADLINE, task.reminderAt to TimetableAgendaKind.REMINDER).forEach { (value, kind) ->
            if (value != null) {
                val time = at(value)
                val date = time.toLocalDate()
                if (date >= start && date < endExclusive && seen.add(date)) {
                    entries += TimetableWidgetAgendaEntry(date, kind, clock.format(time), task.title)
                }
            }
        }
    }
    return TimetableWidgetAgenda(TimetableAgendaStatus.READY, entries.sortedWith(compareBy({ it.date }, { it.time }, { it.kind.ordinal }, { it.title })))
}

/** A compact independent state line; unknown data is never described as empty. */
fun TimetableWidgetAgenda.label(date: LocalDate): String? = when (status) {
    TimetableAgendaStatus.READING -> "日程读取中"
    TimetableAgendaStatus.UNAVAILABLE -> "日程不可用"
    TimetableAgendaStatus.FAILED -> "日程读取失败"
    TimetableAgendaStatus.READY -> on(date).let { entries ->
        if (entries.isEmpty()) null else {
            val first = entries.first()
            val kind = when (first.kind) {
                TimetableAgendaKind.SCHEDULE -> ""
                TimetableAgendaKind.DEADLINE -> "截止 "
                TimetableAgendaKind.REMINDER -> "提醒 "
            }
            "日程 ${entries.size} · ${first.time} $kind${first.title}" +
                if (entries.size > 1) " +${entries.size - 1}" else ""
        }
    }
}
