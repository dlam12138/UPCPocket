package com.upcpocket.app.data.library

import org.junit.Assert.*
import org.junit.Test

class LibraryReserveSessionContextTest {
    @Test fun closedReservationNeverRunsPreflightOrPost() = kotlinx.coroutines.runBlocking {
        var reads = 0
        var posts = 0
        val transport = object : ReserveTransport {
            override suspend fun captchaEnabled(token: String): Boolean { reads++; return false }
            override suspend fun postReservation(token: String, date: String, seatId: String, startId: String, endId: String, user: LibraryUser): String { posts++; return "" }
        }
        val repository = LibrarySeatRepository(transport)
        assertTrue(runCatching { repository.reserve("2026-12-08", "seat", "start", "end") }.exceptionOrNull() is LibrarySeatException)
        assertEquals(0, reads)
        assertEquals(0, posts)
    }
}
