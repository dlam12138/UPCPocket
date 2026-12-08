package com.upcpocket.app.campusassistant

import com.upcpocket.app.mcp.*
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantInteractionTest {
    @Test fun `successful and pending cards do not force expansion`() {
        val source = ToolSource("test", null, "test", Instant.EPOCH, null, null, null, CacheState.LIVE)
        assertFalse(assistantNeedsInteraction(null))
        assertFalse(assistantNeedsInteraction(ToolResult.Value(JsonObject(emptyMap()), source)))
        assertTrue(assistantNeedsInteraction(ToolResult.Value(JsonObject(emptyMap()), source, ToolError.CAMPUS_NETWORK_REQUIRED)))
        assertFalse(assistantNeedsInteraction(ToolResult.Empty(source)))
        assertFalse(assistantNeedsInteraction(ToolResult.Unavailable(ToolError.TIMEOUT)))
    }

    @Test fun `required user recovery remains accessible while group is collapsed`() {
        assertTrue(assistantNeedsInteraction(ToolResult.NeedInput(setOf(InputField.METER))))
        for (error in listOf(ToolError.AUTH_REQUIRED, ToolError.INTERACTION_REQUIRED, ToolError.CAMPUS_NETWORK_REQUIRED)) {
            assertTrue(assistantNeedsInteraction(ToolResult.Unavailable(error)))
        }
    }
}
