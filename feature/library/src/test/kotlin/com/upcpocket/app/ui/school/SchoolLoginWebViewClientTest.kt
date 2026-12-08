package com.upcpocket.app.ui.school

import org.junit.Assert.*
import org.junit.Test

class SchoolLoginWebViewClientTest {
    @Test fun closedClientHasNoAuthenticationInjectionScript() {
        assertEquals("", CAS_VIEWPORT_REPAIR)
    }
}
