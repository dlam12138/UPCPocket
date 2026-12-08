package com.upcpocket.app.upcauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UpcServicePortalAuthenticatorTest {
    @Test
    fun servicePortalAuthFailsClosedAndCookieRedactsSecretValue() = runTest {
        assertEquals("https://closed-source.invalid", UpcServicePortalAuthEndpoints.REDIRECT_URL)
        val cookie = UpcServicePortalCookie(name = "SESSION", value = "synthetic-portal-secret")
        assertFalse(cookie.toString().contains("synthetic-portal-secret"))

        val credentials = RecordingCredentialAccess()
        val authenticator = UpcServicePortalAuthenticator(credentials)
        authenticator.clearSession()
        val result = authenticator.authenticate(RecordingCredentialAccess.ACCOUNT_ID, 1L)
        assertEquals(
            UpcServicePortalAuthFailure.ACCESS_DENIED,
            (result as UpcServicePortalAuthResult.Failure).reason,
        )
        assertEquals(0, credentials.calls)
    }
}
