package com.upcpocket.app.jwxt

import com.upcpocket.app.jwxt.data.JwxtException
import com.upcpocket.app.jwxt.data.JwxtFailure
import com.upcpocket.app.jwxt.data.JwxtProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class JwxtProtocolTest {
    @Test fun schoolPagesCannotBeParsedIntoBusinessSuccess() {
        assertEquals(JwxtFailure.ACCESS_DENIED,
            assertThrows(JwxtException::class.java) { JwxtProtocol.parseStudentProfile("<html/>") }.failure)
        assertEquals(JwxtFailure.ACCESS_DENIED,
            assertThrows(JwxtException::class.java) { JwxtProtocol.parseTermTimetable("<html/>") }.failure)
    }
}
