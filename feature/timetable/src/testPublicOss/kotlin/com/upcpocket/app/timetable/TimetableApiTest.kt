package com.upcpocket.app.timetable

import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class TimetableApiTest {
    @Test fun indexAndWeekAreDeniedBeforeTransport() = runTest {
        var calls = 0
        val api = TimetableApi(object : TimetableHttpTransport {
            override suspend fun execute(request: TimetableHttpRequest): TimetableHttpResponse {
                calls++
                error("Public build must not reach transport")
            }
        })
        try { api.getIndex(emptyList()); fail("must deny index") }
        catch (failure: TimetableApiException) { assertEquals(TimetableErrorCode.ACCESS_DENIED, failure.code) }
        val term = TimetableTerm("2026", "1", LocalDate.of(2026, 9, 6), 19, label = "合成学期")
        try { api.getWeek(emptyList(), term, 1); fail("must deny week") }
        catch (failure: TimetableApiException) { assertEquals(TimetableErrorCode.ACCESS_DENIED, failure.code) }
        assertEquals(0, calls)
    }
}
