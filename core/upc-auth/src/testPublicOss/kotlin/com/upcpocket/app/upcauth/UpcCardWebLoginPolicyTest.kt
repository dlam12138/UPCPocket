package com.upcpocket.app.upcauth

import org.junit.Assert.assertEquals
import org.junit.Test

class UpcCardWebLoginPolicyTest {
    @Test
    fun policyBlocksNavigationAndUsesClosedSourceEntry() {
        assertEquals("https://closed-source.invalid", UpcCardWebLoginPolicy.entryUrl)
        assertEquals(
            UpcCardWebNavigation.Block,
            UpcCardWebLoginPolicy.inspect("https://example.test/login", "GET", isMainFrame = true),
        )
    }
}
