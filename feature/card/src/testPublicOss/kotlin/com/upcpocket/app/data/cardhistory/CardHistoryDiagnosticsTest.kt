package com.upcpocket.app.data.cardhistory

import org.junit.Assert.*
import org.junit.Test

class CardHistoryDiagnosticsTest {
    @Test fun closedFailureDoesNotExposeBusinessContent() {
        val failure = CardHistoryException(CardHistoryFailure.ACCESS_DENIED)
        assertEquals("ACCESS_DENIED", failure.message)
    }
}
