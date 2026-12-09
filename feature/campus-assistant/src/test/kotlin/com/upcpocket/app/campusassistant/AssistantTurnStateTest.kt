package com.upcpocket.app.campusassistant

import com.upcpocket.app.mcp.InputField
import com.upcpocket.app.mcp.ToolCall
import com.upcpocket.app.mcp.ToolResult
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantTurnStateTest {
    @Test fun failedAssistantNeverReappearsInLaterSnapshotsOrHistory() {
        val question = ConversationTurn("user", "问题")
        // Text received during a run does not become committed merely because it exists.
        val failed = ConversationTurn("assistant").also {
            it.text = "未完成内容"
            it.reasoning = "未完成推理"
        }
        val turns = listOf(question, failed, ConversationTurn("user", "下一问"))
        repeat(2) {
            assertEquals(listOf("问题", "下一问"), toStoredMessages(turns).map { message -> message.content })
            assertEquals(listOf("问题", "下一问"), toModelHistory(turns, localOnly = false).map { message -> message.content })
        }
    }

    @Test fun localOnlyHistoryExcludesPersonalButStoredHistoryKeepsCommittedContent() {
        val turns = listOf(
            ConversationTurn("user", "公开问题"),
            ConversationTurn("assistant", "个人结果", personal = true),
            ConversationTurn("user", "后续问题"),
            ConversationTurn("assistant"),
        )
        assertEquals(listOf("公开问题", "后续问题"), toModelHistory(turns, localOnly = true).map { it.content })
        assertEquals(listOf("公开问题", "个人结果", "后续问题"), toModelHistory(turns, localOnly = false).map { it.content })
        assertEquals(listOf("公开问题", "个人结果", "后续问题"), toStoredMessages(turns).map { it.content })
    }

    @Test fun pendingToolIsNotStoredAndCompletedInputRequestIsPreserved() {
        val call = ToolCall("power.dorm", JsonObject(emptyMap()))
        val answer = ConversationTurn("assistant", "已查询").also {
            it.results = mapOf(0 to (call to null), 1 to (call to ToolResult.NeedInput(setOf(InputField.METER))))
        }
        val stored = toStoredMessages(listOf(answer)).single()
        assertEquals(listOf(1), stored.cards.map { it.index })
        assertEquals("need_input", stored.cards.single().kind)
        assertEquals(listOf("已查询"), toModelHistory(listOf(answer), localOnly = false).map { it.content })
        assertTrue(toStoredMessages(listOf(ConversationTurn("assistant"))).isEmpty())
    }
}
