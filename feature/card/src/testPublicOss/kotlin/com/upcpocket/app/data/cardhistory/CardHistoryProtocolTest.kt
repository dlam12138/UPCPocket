package com.upcpocket.app.data.cardhistory

import org.junit.Assert.*
import org.junit.Test

class CardHistoryProtocolTest {
    @Test fun closedProtocolRejectsNavigationAndResponses() {
        assertFalse(CardHistoryProtocol.allowed("https://example.invalid"))
        assertFalse(CardHistoryProtocol.tokenPage("https://example.invalid"))
        val error = assertThrows(CardHistoryException::class.java) { CardHistoryProtocol.parseRows("{}") }
        assertEquals(CardHistoryFailure.ACCESS_DENIED, error.reason)
    }
}
