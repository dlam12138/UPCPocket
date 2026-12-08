package com.upcpocket.app.library

import org.junit.Assert.*
import org.junit.Test

class SchoolWebCookiesTest {
    @Test fun cookieNamesDoNotExposeValues() {
        assertEquals(setOf("SESSION", "other"), SchoolWebCookies.cookieNames("SESSION=synthetic; other=value"))
    }
}
