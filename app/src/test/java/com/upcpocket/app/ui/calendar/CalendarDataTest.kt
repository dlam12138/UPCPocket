package com.upcpocket.app.ui.calendar

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarDataTest {
    private fun term(id: String, start: String, end: String, weeks: Int) = CalendarTerm(id, id, id,
        LocalDate.parse(start), LocalDate.parse(end), weeks, "semester")

    @Test fun `official Sunday based terms produce the expected week numbers`() {
        val first = term("first", "2026-09-06", "2027-01-16", 19)
        assertEquals(1, first.week(LocalDate.parse("2026-09-06")))
        assertEquals(14, first.week(LocalDate.parse("2026-12-08")))
        assertEquals("考19", calendarWeekLabel(first, LocalDate.parse("2027-01-10"), exam = true))
        assertNull(first.week(LocalDate.parse("2027-01-17")))
        assertEquals("寒1", calendarWeekLabel(term("winter", "2027-01-17", "2027-02-20", 5), LocalDate.parse("2027-01-17")))
        assertEquals(1, term("second", "2027-02-21", "2027-06-26", 18).week(LocalDate.parse("2027-02-21")))
        assertEquals("小1", calendarWeekLabel(term("summer_term", "2027-06-27", "2027-07-17", 3), LocalDate.parse("2027-06-27")))
        assertEquals("暑1", calendarWeekLabel(term("summer", "2027-07-18", "2027-08-28", 6), LocalDate.parse("2027-07-18")))
    }

    @Test fun `events include both ends and milestones filter by term`() {
        val sports = CalendarEvent("运动会", LocalDate.parse("2027-05-14"), LocalDate.parse("2027-05-15"), "全校", "运动会", "sports", true, "second", true)
        val first = CalendarEvent("开课", LocalDate.parse("2026-09-07"), LocalDate.parse("2026-09-07"), "全校", "开课", "classes", false, "first", true)
        val data = CalendarData("2026-2027", "2026-05-08", "", "", emptyList(), listOf(sports, first), emptyList(), emptyList())
        assertEquals(listOf(sports), data.events(LocalDate.parse("2027-05-14")))
        assertEquals(listOf(sports), data.events(LocalDate.parse("2027-05-15")))
        assertEquals(listOf(sports), data.milestones("second"))
        assertEquals(listOf(first, sports), data.milestones("all"))
    }
}
