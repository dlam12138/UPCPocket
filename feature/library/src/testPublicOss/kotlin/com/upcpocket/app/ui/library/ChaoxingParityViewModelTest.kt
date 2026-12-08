package com.upcpocket.app.ui.library

import org.junit.Assert.*
import org.junit.Test

class ChaoxingParityViewModelTest {
    @Test fun bothClosedSeatApplicationsFailWithoutTransport() = kotlinx.coroutines.runBlocking {
        var requests = 0
        val repository = com.upcpocket.app.data.chaoxing.ChaoxingRepository(com.upcpocket.app.data.chaoxing.ChaoxingTransport { requests++; error("must not send") })
        for (kind in com.upcpocket.app.data.chaoxing.ChaoxingSeatKind.entries) {
            val failure = runCatching { repository.seatRooms(kind, "synthetic", "2026-12-08") }.exceptionOrNull()
            assertTrue(failure is com.upcpocket.app.data.chaoxing.ChaoxingException)
        }
        assertEquals(0, requests)
    }
}
