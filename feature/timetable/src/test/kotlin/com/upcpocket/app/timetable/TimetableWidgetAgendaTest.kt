package com.upcpocket.app.timetable

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class TimetableWidgetAgendaTest {
    @Test fun `half open schedules and dated incomplete tasks are projected by Shanghai day`() {
        val day = LocalDate.of(2026, 1, 5)
        val zone = ZoneId.of("Asia/Shanghai")
        fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val data = projectTimetableAgenda(day, day.plusDays(2), listOf(
            TimetableAgendaSchedule("样例日程", at(day, 23), at(day.plusDays(1), 0)),
            TimetableAgendaSchedule("跨日样例", at(day, 23), at(day.plusDays(1), 1)),
        ), listOf(
            TimetableAgendaTask("样例待办", false, at(day, 12), at(day, 10)),
            TimetableAgendaTask("已完成", true, at(day, 12), null),
            TimetableAgendaTask("无日期", false, null, null),
        ))
        assertEquals(TimetableAgendaStatus.READY, data.status)
        assertEquals(3, data.on(day).size)
        assertEquals(1, data.on(day.plusDays(1)).size)
        assertEquals(TimetableAgendaKind.DEADLINE, data.on(day).first { it.title == "样例待办" }.kind)
    }
}
