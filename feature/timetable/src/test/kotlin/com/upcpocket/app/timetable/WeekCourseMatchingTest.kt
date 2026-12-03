package com.upcpocket.app.timetable

import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WeekCourseMatchingTest {
    private fun placement(day: Int, start: Int) = WeekCoursePlacement(
        series = listOf("course", "teacher"),
        meeting = TimetableMeeting(
            courseName = "course", weekday = day, startPeriod = start, endPeriod = start + 1,
            periods = listOf(start, start + 1), sourcePeriods = listOf(start, start + 1),
            weeks = listOf(1), weekLabel = "1", sectionsSource = "test",
            date = LocalDate.parse("2026-10-26").plusDays((day - 1).toLong()),
        ),
        index = 0, x = 0.dp, y = 0.dp, width = 1.dp, height = 1.dp,
    )

    @Test fun exactSlotSurvivesTwoToOneAndRemainingPairCanMove() {
        val old = matchWeekPlacements(emptyList(), listOf(placement(1, 1), placement(2, 3)))
        val reduced = matchWeekPlacements(old, listOf(placement(2, 3)))
        assertEquals(old[1].id, reduced.single().id)
        val moved = matchWeekPlacements(reduced, listOf(placement(3, 5)))
        assertEquals(reduced.single().id, moved.single().id)
    }

    @Test fun duplicateSlotsDoNotReuseAmbiguousIds() {
        val old = matchWeekPlacements(emptyList(), listOf(placement(1, 1), placement(1, 1)))
        val next = matchWeekPlacements(old, listOf(placement(1, 1)))
        assertNotEquals(old[0].id, next.single().id)
        assertNotEquals(old[1].id, next.single().id)
    }
}
