package com.upcpocket.app.grades

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GradesProtocolTest {
    @Test fun schoolResponsesAreNotParsedByPublicSource() {
        assertEquals(GradesRemoteFailure.ACCESS_DENIED,
            assertThrows(GradesProtocolException::class.java) { GradesProtocol.parseIndex("{}") }.failure)
        assertEquals(GradesRemoteFailure.ACCESS_DENIED,
            assertThrows(GradesProtocolException::class.java) { GradesProtocol.parseTerm("{}", GradesTerm("2026", "1")) }.failure)
    }
}
