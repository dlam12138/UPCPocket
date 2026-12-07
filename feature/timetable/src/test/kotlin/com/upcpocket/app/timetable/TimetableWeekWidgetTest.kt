package com.upcpocket.app.timetable

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 本周课表模型、周偏移与尺寸分层的纯 JVM 约束。 */
class TimetableWeekWidgetTest {

    @Test
    fun `week starts on sunday and saturday stays in the current week`() {
        assertEquals(
            LocalDate.parse("2026-10-25"),
            TimetableWeekWidgetSnapshot.weekStartOf(LocalDate.parse("2026-10-25")),
        )
        assertEquals(
            LocalDate.parse("2026-10-25"),
            TimetableWeekWidgetSnapshot.weekStartOf(LocalDate.parse("2026-10-31")),
        )
        assertEquals(
            LocalDate.parse("2026-11-01"),
            TimetableWeekWidgetSnapshot.weekStartOf(LocalDate.parse("2026-11-01")),
        )
    }

    @Test
    fun `snapshot rejects non sunday start, mismatched offset, and non continuous days`() {
        assertThrows(IllegalArgumentException::class.java) {
            TimetableWeekWidgetSnapshot(
                status = TimetableWeekWidgetStatus.OK,
                weekStart = LocalDate.parse("2026-10-26"),
                today = LocalDate.parse("2026-10-27"),
            )
        }
        val weekStart = LocalDate.parse("2026-10-25")
        assertThrows(IllegalArgumentException::class.java) {
            TimetableWeekWidgetSnapshot(
                status = TimetableWeekWidgetStatus.OK,
                weekStart = weekStart,
                today = weekStart,
                weekOffset = 1,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            TimetableWeekWidgetSnapshot(
                status = TimetableWeekWidgetStatus.OK,
                weekStart = weekStart,
                today = weekStart,
                days = (0..5).map {
                    TimetableWeekWidgetDay(
                        weekStart.plusDays(it.toLong()),
                        TimetableWeekWidgetDayState.EMPTY,
                    )
                },
            )
        }
    }

    @Test
    fun `snapshot accepts valid positive and negative week offsets`() {
        val today = LocalDate.parse("2026-10-28")
        val nextWeek = TimetableWeekWidgetSnapshot(
            status = TimetableWeekWidgetStatus.NEEDS_SYNC,
            weekStart = LocalDate.parse("2026-11-01"),
            today = today,
            weekOffset = 1,
        )
        val prevWeek = TimetableWeekWidgetSnapshot(
            status = TimetableWeekWidgetStatus.NEEDS_SYNC,
            weekStart = LocalDate.parse("2026-10-18"),
            today = today,
            weekOffset = -1,
        )
        assertEquals(1, nextWeek.weekOffset)
        assertEquals(-1, prevWeek.weekOffset)
    }

    @Test
    fun `layout tiers adapt to the actual 4x4 height and font scale`() {
        val fourByFour = TimetableWeekWidgetLayout.forSize(280, 280, 1f)
        assertTrue(fourByFour.showHeader)
        assertTrue(fourByFour.showSubtitle)
        assertTrue(fourByFour.showLocation)
        assertTrue(fourByFour.showFooter)
        assertFalse(fourByFour.compact)
        assertFalse(fourByFour.dense)
        assertEquals(2, fourByFour.maxNameLines)
        assertEquals(1f, fourByFour.textScale, 0.001f)

        val narrow = TimetableWeekWidgetLayout.forSize(200, 250, 1f)
        assertTrue(narrow.compact)
        assertFalse(narrow.showLocation)

        val hugeFont = TimetableWeekWidgetLayout.forSize(220, 180, 1.5f)
        assertTrue(hugeFont.dense)
        assertFalse(hugeFont.showHeader)
        assertFalse(hugeFont.showLocation)
        assertEquals(1, hugeFont.maxNameLines)
        assertTrue(hugeFont.textScale < 1f)
    }
}
