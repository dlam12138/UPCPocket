package com.upcpocket.app.ui.ecard

import org.junit.Assert.*
import org.junit.Test

class CardHistoryScreenTest {
    @Test fun closingLoginRejectsLateCallbacks() {
        val gate = CardHistoryLoginCallbackGate()
        assertTrue(gate.isActive())
        assertTrue(gate.finish())
        assertFalse(gate.finish())
        val disposed = CardHistoryLoginCallbackGate()
        disposed.invalidate()
        assertFalse(disposed.finish())
    }
}
