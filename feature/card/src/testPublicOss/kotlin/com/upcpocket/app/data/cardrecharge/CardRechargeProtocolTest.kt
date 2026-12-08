package com.upcpocket.app.data.cardrecharge

import org.junit.Assert.*
import org.junit.Test

class CardRechargeProtocolTest {
    @Test fun localAmountValidationStillPreservesYuan() {
        assertEquals("1.25", CardRechargeProtocol.amount("1.25"))
        assertEquals("20", CardRechargeProtocol.amount("20.00"))
        assertThrows(RechargeFailure::class.java) { CardRechargeProtocol.amount("0") }
    }
    @Test fun closedSigningAndSchoolRedirectsCannotProceed() {
        assertEquals("CLOSED_SOURCE", assertThrows(RechargeFailure::class.java) { CardRechargeProtocol.signer("synthetic") }.stage)
        assertEquals("CLOSED_SOURCE", assertThrows(RechargeFailure::class.java) { CardRechargeProtocol.schoolUrl("https://example.invalid") }.stage)
    }
}
