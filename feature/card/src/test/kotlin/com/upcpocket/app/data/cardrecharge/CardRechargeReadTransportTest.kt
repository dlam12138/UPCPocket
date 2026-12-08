package com.upcpocket.app.data.cardrecharge

import org.junit.Assert.*
import org.junit.Test

class CardRechargeReadTransportTest {
    @Test fun closedPreparationPolicyRejectsAllRequests() {
        val request = okhttp3.Request.Builder().url("https://example.invalid").build()
        assertFalse(CardRechargePreparationReadPolicy.allows(request))
    }
}
