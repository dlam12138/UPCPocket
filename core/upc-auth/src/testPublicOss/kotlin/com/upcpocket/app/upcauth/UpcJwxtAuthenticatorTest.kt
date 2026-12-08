package com.upcpocket.app.upcauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UpcJwxtAuthenticatorTest {
    @Test
    fun jwxtAuthFailsClosedAndCookieRedactsSecretValue() = runTest {
        assertEquals("https://closed-source.invalid", UpcJwxtAuthEndpoints.SSO_URL)
        val cookie = UpcJwxtCookie(name = "JSESSIONID", value = "synthetic-jwxt-secret")
        assertFalse(cookie.toString().contains("synthetic-jwxt-secret"))

        val credentials = RecordingCredentialAccess()
        val authenticator = UpcJwxtAuthenticator(credentials)
        authenticator.clearSession()
        val result = authenticator.authenticate(RecordingCredentialAccess.ACCOUNT_ID, 1L)
        assertEquals(UpcJwxtAuthFailure.ACCESS_DENIED, (result as UpcJwxtAuthResult.Failure).reason)
        assertEquals(0, credentials.calls)
    }
}
