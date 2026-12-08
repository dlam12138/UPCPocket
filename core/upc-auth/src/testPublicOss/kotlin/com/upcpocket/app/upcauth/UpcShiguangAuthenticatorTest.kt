package com.upcpocket.app.upcauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UpcShiguangAuthenticatorTest {
    @Test
    fun shiguangAuthAndWebCompleteFailClosedWithoutReadingCredentials() = runTest {
        val cookie = UpcShiguangCookie(name = "JSESSIONID", value = "synthetic-shiguang-secret")
        assertFalse(cookie.toString().contains("synthetic-shiguang-secret"))

        val credentials = RecordingCredentialAccess()
        val authenticator = UpcShiguangAuthenticator(credentials)
        assertEquals(
            UpcShiguangAuthFailure.ACCESS_DENIED,
            (authenticator.authenticate(RecordingCredentialAccess.ACCOUNT_ID, 1L) as UpcShiguangAuthResult.Failure).reason,
        )
        assertEquals(
            UpcShiguangAuthFailure.ACCESS_DENIED,
            (authenticator.completeWebLoginResult(
                RecordingCredentialAccess.ACCOUNT_ID,
                1L,
                "https://closed-source.invalid/cb",
            ) as UpcShiguangAuthResult.Failure).reason,
        )
        assertEquals(
            UpcShiguangWebNavigation.Block,
            authenticator.inspectWebNavigation("https://example.test", "GET", true, ShiguangWebRequestKind.NAVIGATION),
        )
        assertEquals(0, credentials.calls)
    }
}
