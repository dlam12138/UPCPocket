package com.upcpocket.app.data.chaoxing

import org.junit.Assert.*
import org.junit.Test

class ChaoxingWebCookiesTest {
    @Test fun closedBuildCannotAdoptAWebSession() {
        assertFalse(ChaoxingWebCookies.hasSessionCookie("synthetic=value"))
    }
}
