package com.upcpocket.app.data.power

import org.junit.Assert.*
import org.junit.Test

class PowerCampusEntriesTest {
    @Test fun closedPaymentHandoffCannotSendStudentIdentifier() {
        assertNull(PowerCampusEntries.guzhenkouUrl("2099000001"))
    }
}
