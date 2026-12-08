package com.upcpocket.app.data.school

import org.junit.Assert.*
import org.junit.Test

class SchoolLoginRedirectsTest {
    @Test fun closedLoginDoesNotFetchPages() {
        var requests = 0
        val resolver = SchoolLoginRedirects({ true }, { true }) { requests++; error("must not fetch") }
        assertThrows(LoginPageException::class.java) { resolver.resolve("https://example.invalid") }
        assertEquals(0, requests)
        assertFalse(isCasLoginPage("https://example.invalid"))
    }
}
