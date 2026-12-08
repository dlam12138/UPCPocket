package com.upcpocket.app.data.chaoxing

import org.junit.Assert.*
import org.junit.Test

class ChaoxingReservationProtocolTest {
    @Test fun closedSubmissionCannotReportSuccess() {
        assertThrows(ChaoxingException::class.java) { ChaoxingReservationProtocol.parseSubmitResponse("{}", "seat", "2026-12-08") }
    }
}
