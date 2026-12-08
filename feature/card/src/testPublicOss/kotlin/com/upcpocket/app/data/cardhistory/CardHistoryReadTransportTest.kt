package com.upcpocket.app.data.cardhistory

import org.junit.Assert.*
import org.junit.Test

class CardHistoryReadTransportTest {
    @Test fun closedReadPolicyCannotAcceptInjectedDestinations() {
        val request = okhttp3.Request.Builder().url("https://example.invalid").build()
        assertFalse(CardHistoryReadPolicy.allows(request))
    }
}
