package com.upcpocket.app.upcauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class UpcTimetableAuthenticatorTest {
    @Test
    fun timetableAuthFailsClosedWithoutReadingCredentials() = runTest {
        assertEquals("https://closed-source.invalid", UpcTimetableAuthEndpoints.LOGIN_URL)
        val credentials = RecordingCredentialAccess()
        val result = UpcTimetableAuthenticator(credentials).authenticate(RecordingCredentialAccess.ACCOUNT_ID, 1L)
        assertEquals(UpcAuthFailure.ACCESS_DENIED, (result as UpcAuthResult.Failure).reason)
        assertEquals(0, credentials.calls)
    }
}
