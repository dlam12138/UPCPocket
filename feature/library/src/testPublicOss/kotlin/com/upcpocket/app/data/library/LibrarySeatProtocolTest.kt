package com.upcpocket.app.data.library

import org.junit.Assert.*
import org.junit.Test

class LibrarySeatProtocolTest {
    @Test fun closedResponsesCannotBecomeSuccessfulEmptyData() {
        val failure = assertThrows(LibrarySeatException::class.java) { LibrarySeatProtocol.parseFilters("{}") }
        assertTrue(failure.message.orEmpty().contains("闭源"))
        assertThrows(LibrarySeatException::class.java) { LibrarySeatProtocol.configKey() }
    }
}
