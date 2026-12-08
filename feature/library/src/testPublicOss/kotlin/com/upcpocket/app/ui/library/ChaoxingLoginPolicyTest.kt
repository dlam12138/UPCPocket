package com.upcpocket.app.ui.library

import org.junit.Assert.*
import org.junit.Test

class ChaoxingLoginPolicyTest {
    @Test fun closedWebLoginRejectsEveryDestination() {
        assertFalse(isAllowedChaoxingLoginUrl("https://example.invalid"))
        assertFalse(shouldReloadSeatAfterSso("https://example.invalid"))
        assertTrue(chaoxingLoginHosts.isEmpty())
    }
}
