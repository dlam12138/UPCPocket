package com.upcpocket.app.campusassistant

import com.upcpocket.app.mcp.ToolCall
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class AssistantIdentityTest {
    @Test fun identityChangeIgnoresEquivalentStateButDetectsSecurityTransitions() {
        val a = AssistantIdentity("a", 4, false)
        assertFalse(personalContextChanged(a, a.copy()))
        assertTrue(personalContextChanged(a, a.copy(accountId = "b")))
        assertTrue(personalContextChanged(a, a.copy(generation = 5)))
        assertTrue(personalContextChanged(a, a.copy(blocked = true)))
        assertFalse(personalContextChanged(a.copy(blocked = true), a))
    }
    @Test fun personalCleanupRetainsPublicCards() {
        val values = mapOf(0 to (ToolCall("classroom.free", JsonObject(emptyMap())) to null),
            1 to (ToolCall("card.balance", JsonObject(emptyMap())) to null))
        assertEquals(setOf(0), publicResults(values).keys)
    }
}
