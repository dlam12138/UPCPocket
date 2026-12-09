package com.upcpocket.app.campusassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantMarkdownTest {
    @Test fun `unfinished fenced code remains a code block`() {
        assertEquals(listOf(MarkdownBlock.Code("kotlin", "val x = 1")), parseAssistantMarkdown("```kotlin\nval x = 1"))
    }

    @Test fun `table lists and quote retain their structure`() {
        val blocks = parseAssistantMarkdown("# 标题\n- 第一项\n2. 第二项\n> 来源\n| 教室 | 状态 |\n| --- | --- |\n| B101 | 空闲 |")
        assertEquals(MarkdownBlock.Heading(1, "标题"), blocks[0])
        assertEquals(MarkdownBlock.ListItem("-", "第一项"), blocks[1])
        assertEquals(MarkdownBlock.ListItem("2.", "第二项"), blocks[2])
        assertEquals(MarkdownBlock.Quote("来源"), blocks[3])
        assertEquals(MarkdownBlock.Table(listOf(listOf("教室", "状态"), listOf("B101", "空闲"))), blocks[4])
    }

    @Test fun `unfinished inline style renders without flashing marker`() {
        val result = assistantInlineMarkdown("现在 **空闲")
        assertEquals("现在 空闲", result.text)
        assertTrue(result.spanStyles.isNotEmpty())
    }
    @Test fun `ordinary underscores and multiplication signs remain visible`() {
        listOf("room_id", "2 * 3", "file_name_test", "a_b_c").forEach {
            assertEquals(it, assistantInlineMarkdown(it).text)
        }
    }

    @Test fun `closed emphasis still renders`() {
        assertEquals("bold italic", assistantInlineMarkdown("**bold** *italic*").text)
    }

    @Test fun `prepared blocks preserve CRLF source ranges and inline styles`() {
        val source = "# 标题\r\n**正文**\r\n```kotlin\r\nval x = 1"
        val prepared = prepareAssistantMarkdown(source)
        assertEquals(parseAssistantMarkdown(source), prepared.blocks.map { it.block })
        assertEquals("# 标题", source.substring(prepared.blocks[0].range.start, prepared.blocks[0].range.end))
        assertEquals("**正文**", source.substring(prepared.blocks[1].range.start, prepared.blocks[1].range.end))
        assertEquals("正文", prepared.blocks[1].inline.single().text)
        assertTrue(prepared.blocks[1].inline.single().spanStyles.isNotEmpty())
        assertEquals(MarkdownBlock.Code("kotlin", "val x = 1"), prepared.blocks[2].block)
    }

}
