package com.upcpocket.app.upcauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class UpcChaoxingAuthenticatorTest {
    @Test
    fun chaoxingAuthFailsClosedAndEndpointsArePlaceholderOnly() = runTest {
        assertEquals("closed-source.invalid", UpcChaoxingAuthEndpoints.CAS_HOST)
        assertEquals("https://closed-source.invalid", UpcChaoxingAuthEndpoints.SEAT_ENTRY)
        val credentials = RecordingCredentialAccess()
        val result = UpcChaoxingAuthenticator(credentials).authenticate(RecordingCredentialAccess.ACCOUNT_ID, 1L)
        assertEquals(UpcChaoxingAuthFailure.ACCESS_DENIED, (result as UpcChaoxingAuthResult.Failure).reason)
        assertEquals(0, credentials.calls)
    }
}
