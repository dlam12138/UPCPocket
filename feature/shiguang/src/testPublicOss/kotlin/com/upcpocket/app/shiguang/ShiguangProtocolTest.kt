package com.upcpocket.app.shiguang

import org.junit.Assert.*
import org.junit.Test

class ShiguangProtocolTest {
    @Test fun closedResponsesDoNotReturnEmptySuccess() {
        val error = assertThrows(ShiguangException::class.java) { ShiguangProtocol.list("", 1) }
        assertEquals(ShiguangFailure.ACCESS_DENIED, error.reason)
    }
}
