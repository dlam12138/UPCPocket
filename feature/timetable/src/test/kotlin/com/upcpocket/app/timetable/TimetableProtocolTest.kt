package com.upcpocket.app.timetable

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TimetableProtocolTest {
    @Test fun schoolResponsesAreNotParsedByPublicSource() {
        assertEquals(TimetableErrorCode.ACCESS_DENIED,
            assertThrows(TimetableParseException::class.java) { TimetableProtocol.parseIndex("{}") }.code)
        val term = TimetableTerm("2026", "1", LocalDate.of(2026, 9, 6), 19, label = "合成学期")
        assertEquals(TimetableErrorCode.ACCESS_DENIED,
            assertThrows(TimetableParseException::class.java) { TimetableProtocol.parseWeek("{}", term, 1) }.code)
    }
}
