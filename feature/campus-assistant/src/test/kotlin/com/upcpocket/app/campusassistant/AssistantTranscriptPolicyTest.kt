package com.upcpocket.app.campusassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.upcpocket.app.mcp.ToolCall
import kotlinx.serialization.json.JsonObject

class AssistantTranscriptPolicyTest {
    @Test fun onlyCurrentToolSlotsAreRunning() {
        // A stopped old slot remains idle while a later batch starts another slot.
        val activeTools = setOf(1, 3)
        assertFalse(assistantToolIsRunning(activeTools, 0))
        assertTrue(assistantToolIsRunning(activeTools, 1))
        assertFalse(assistantToolIsRunning(activeTools, 2))
        assertTrue(assistantToolIsRunning(activeTools, 3))
        assertFalse(assistantToolIsRunning(emptySet(), 3))
    }

    @Test fun toolGroupListsOnlyTheActiveSlots() {
        val old = ToolCall("old", JsonObject(emptyMap()))
        val current = ToolCall("current", JsonObject(emptyMap()))
        val slots = mapOf(0 to (old to null), 1 to (current to null))
        assertEquals(listOf("current"), assistantRunningToolIds(slots, setOf(1)))
    }

    @Test fun codeCopyKeepsOriginalLineEndingsAndUnclosedBody() {
        val source = "说明\r\n```kotlin\r\nval x = 1\r\nval y = 2\r\n```\r\n结束"
        val range = requireNotNull(prepareAssistantMarkdown(source).blocks.find { it.block is MarkdownBlock.Code }).range
        assertEquals("val x = 1\r\nval y = 2\r\n", assistantOriginalCode(source, range))
        val unfinished = "```text\none\r\ntwo"
        val unfinishedRange = prepareAssistantMarkdown(unfinished).blocks.single().range
        assertEquals("one\r\ntwo", assistantOriginalCode(unfinished, unfinishedRange))
    }

    @Test fun reverseListConsumedScrollTracksDistanceWithoutGoingNegative() {
        assertEquals(30f, assistantDistanceAfterDrag(0f, 30f), 0.001f)
        assertEquals(90f, assistantDistanceAfterDrag(30f, 60f), 0.001f)
        assertEquals(20f, assistantDistanceAfterDrag(90f, -70f), 0.001f)
        assertEquals(0f, assistantDistanceAfterDrag(20f, -40f), 0.001f)
    }

    @Test fun jumpButtonRespectsThresholdAndNewReplies() {
        val reading = AssistantFollowState.ReadingHistory
        val following = AssistantFollowState.Following
        assertFalse(assistantShouldShowJump(following, newValidated = true, distancePx = 100f, thresholdPx = 80f))
        assertFalse(assistantShouldShowJump(reading, newValidated = false, distancePx = 80f, thresholdPx = 80f))
        assertTrue(assistantShouldShowJump(reading, newValidated = false, distancePx = 80.1f, thresholdPx = 80f))
        assertTrue(assistantShouldShowJump(reading, newValidated = true, distancePx = 0f, thresholdPx = 80f))
    }
}
