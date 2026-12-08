package com.upcpocket.app.data.chaoxing

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
class ChaoxingLiveReadTest {
    @Test fun closedRepositoryNeverCallsInjectedTransport() = runBlocking {
        var calls = 0
        val repository = ChaoxingRepository(ChaoxingTransport { calls++; error("transport must not be invoked") })
        val failure = runCatching { repository.identity("synthetic") }.exceptionOrNull()
        assertTrue(failure is ChaoxingException)
        assertEquals("interface_closed_source", (failure as ChaoxingException).code)
        assertEquals(0, calls)
    }
}
