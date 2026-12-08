package com.upcpocket.app.upcauth

import org.junit.Assert.assertEquals
import org.junit.Test

class UpcShiguangWebLoginPolicyTest {
    @Test
    fun policyBlocksNavigationAndUsesClosedSourceEntry() {
        assertEquals("https://closed-source.invalid", UpcShiguangWebLoginPolicy.entryUrl)
        assertEquals(
            UpcShiguangWebNavigation.Block,
            UpcShiguangWebLoginPolicy.inspect("https://example.test", "GET", true, ShiguangWebRequestKind.NAVIGATION),
        )
    }
}
