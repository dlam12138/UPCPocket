package com.upcpocket.app.upcauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UpcGradesAuthenticatorTest {
    @Test
    fun gradesAuthFailsClosedAndCookieRedactsSecretValue() = runTest {
        assertEquals("https://closed-source.invalid", UpcGradesAuthEndpoints.LOGIN_URL)
        val cookie = UpcAuthCookie(name = "SESSION", value = "synthetic-secret-cookie")
        assertFalse(cookie.toString().contains("synthetic-secret-cookie"))

        val credentials = RecordingCredentialAccess()
        val result = UpcGradesAuthenticator(credentials).authenticate(RecordingCredentialAccess.ACCOUNT_ID, 1L)
        assertEquals(UpcAuthFailure.ACCESS_DENIED, (result as UpcAuthResult.Failure).reason)
        assertEquals(0, credentials.calls)
    }
}
