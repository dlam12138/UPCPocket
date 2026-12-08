package com.upcpocket.app.data.chaoxing

import org.junit.Assert.*
import org.junit.Test

class ChaoxingProtocolTest {
    @Test fun closedResponsesAreExplicitFailures() {
        val failure = assertThrows(ChaoxingException::class.java) { ChaoxingProtocol.parseUsedSeatNums("{}") }
        assertEquals("interface_closed_source", failure.code)
    }
}
