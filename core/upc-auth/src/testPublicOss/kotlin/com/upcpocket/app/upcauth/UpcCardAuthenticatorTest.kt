package com.upcpocket.app.upcauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class UpcCardAuthenticatorTest {
    @Test
    fun authenticateAndWebCompleteFailClosedWithoutReadingCredentials() = runTest {
        val credentials = RecordingCredentialAccess()
        val authenticator = UpcCardAuthenticator(credentials)

        val direct = authenticator.authenticate(RecordingCredentialAccess.ACCOUNT_ID, 1L)
        assertEquals(UpcCardAuthFailure.ACCESS_DENIED, (direct as UpcCardAuthResult.Failure).reason)

        val web = authenticator.completeWebLoginResult(
            RecordingCredentialAccess.ACCOUNT_ID,
            1L,
            "https://closed-source.invalid/callback",
        )
        assertEquals(UpcCardAuthFailure.ACCESS_DENIED, (web as UpcCardAuthResult.Failure).reason)
        assertEquals(0, credentials.calls)
    }
}
