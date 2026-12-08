package com.upcpocket.app.upcauth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UpcLibraryAuthenticatorTest {
    @Test
    fun libraryAuthAndSigningFailClosedWithoutReadingCredentials() = runTest {
        assertEquals("https://closed-source.invalid", UpcLibraryAuthEndpoints.ENTRY_URL)
        assertThrows(IllegalStateException::class.java) { UpcLibrarySigning.configKey() }
        assertThrows(IllegalStateException::class.java) { UpcLibrarySigning.signedHeaders("tok", "GET") }
        assertThrows(IllegalStateException::class.java) { UpcLibrarySigning.sign("GET", "uuid", 1L) }

        val credentials = RecordingCredentialAccess()
        val result = UpcLibraryAuthenticator(credentials).authenticate(RecordingCredentialAccess.ACCOUNT_ID, 1L)
        assertEquals(UpcLibraryAuthFailure.ACCESS_DENIED, (result as UpcLibraryAuthResult.Failure).reason)
        assertEquals(0, credentials.calls)
    }
}
