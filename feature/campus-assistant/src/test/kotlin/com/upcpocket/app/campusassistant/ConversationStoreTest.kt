package com.upcpocket.app.campusassistant

import android.util.AtomicFile
import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import com.upcpocket.app.mcp.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConversationStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val crypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        override fun decrypt(stored: ByteArray) = encrypt(stored)
    }

    private fun store(file: File): ConversationStore {
        // Mimic Android's atomic replacement on Windows, where File.renameTo cannot replace.
        val atomic = object : AtomicFile(file) {
            override fun finishWrite(stream: FileOutputStream?) {
                requireNotNull(stream).apply { fd.sync(); close() }
                Files.move(File(file.path + ".new").toPath(), file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        return ConversationStore(file, crypto, atomic)
    }

    @Test fun cleanupKeepsPublicAndRejectsLatePersonalSaveAcrossInstances() {
        val file = File(temp.root, "assistant/conversations.enc")
        val writer = store(file)
        val cleaner = store(file)
        val public = ChatConversation("public", "校园", listOf(ChatMessage("user", "课表在哪里")))
        val personal = ChatConversation("personal", "个人", listOf(ChatMessage("assistant", "个人结果")), true)
        assertTrue(writer.save(public, writer.revision()))
        assertTrue(writer.save(personal, writer.revision()))
        assertFalse(file.readText().contains("个人结果"))
        val stale = writer.revision()
        cleaner.clearPersonal()
        assertFalse(writer.save(personal, stale))
        assertEquals(listOf(public), writer.load())
    }

    @Test fun personalFlagCannotBeDowngradedAndDeleteInvalidatesTicket() {
        val store = store(File(temp.root, "assistant/state.enc"))
        val initial = ChatConversation("id", "会话", listOf(ChatMessage("user", "问题")), true)
        assertTrue(store.save(initial, store.revision()))
        assertTrue(store.save(initial.copy(containsPersonal = false), store.revision()))
        assertTrue(store.load().single().containsPersonal)
        val stale = store.revision()
        store.delete(initial.id)
        assertFalse(store.save(initial, stale))
        assertTrue(store.load().isEmpty())
    }

    @Test fun usageAndThinkingTimeRoundTripWithoutBreakingOldMessages() {
        val store = store(File(temp.root, "assistant/usage.enc"))
        val message = ChatMessage("assistant", "答复", "过程", usage = TokenUsage(820, 410, 1230, 100, 50),
            lastPrompt = 700, lastCompletion = 300, reasoningSeconds = 4, usageModel = "deepseek_official:deepseek-flash")
        val conversation = ChatConversation("usage", "会话", listOf(ChatMessage("user", "问题"), message))
        assertTrue(store.save(conversation, store.revision()))
        assertEquals(conversation, store.load().single())
        assertNull(store.load().single().messages.first().usage)
    }

    @Test fun storedConversationsKeepTheirOriginIncludingUnattributedHistory() {
        val store = store(File(temp.root, "assistant/origins.enc"))
        val history = ChatConversation("legacy", "历史", listOf(ChatMessage("user", "旧对话")))
        val newer = history.copy(id = "new", modelOrigin = "https://model.example")
        assertTrue(store.save(history, store.revision()))
        assertTrue(store.save(newer, store.revision()))
        assertFalse(store.save(history.copy(modelOrigin = newer.modelOrigin), store.revision()))
        assertFalse(store.save(newer.copy(modelOrigin = "https://other.example"), store.revision()))
        assertEquals(listOf(newer, history), store.load())
    }

    @Test fun cardsRoundTripWithTrustedSourceAndRejectHiddenArguments() {
        val file = File(temp.root, "assistant/cards.enc")
        val store = store(file)
        val source = ToolSource("校园卡", URI("https://www.upc.edu.cn/"), "本人", Instant.parse("2026-12-07T00:00:00Z"),
            Instant.parse("2026-12-07T00:00:00Z"), SourceTime.On(LocalDate.parse("2026-12-07")), null, CacheState.CACHED)
        val call = ToolCall("card.balance", JsonObject(emptyMap()))
        val result = ToolResult.Value(buildJsonObject { put("余额", "12.30 元"); put("accountId", "hidden") }, source)
        val card = requireNotNull(encodeCard(0, call, result))
        assertFalse(card.data!!.containsKey("accountId"))
        val conversation = ChatConversation("card", "余额", listOf(ChatMessage("assistant", "查询", cards = listOf(card))))
        assertTrue(store.save(conversation, store.revision()))
        val restored = store.load().single()
        assertTrue(restored.containsPersonal)
        val decoded = requireNotNull(decodeCard(restored.messages.single().cards.single())).second.second as ToolResult.Value<JsonObject>
        assertEquals("12.30 元", decoded.data.getValue("余额").jsonPrimitive.content)
        assertEquals(source, decoded.source)
        val hidden = ToolCall("card.balance", buildJsonObject { put("studentId", "hidden") })
        assertNull(encodeCard(0, hidden, result))
        assertNull(encodeCard(0, call, null))
        store.clearPersonal()
        assertTrue(store.load().isEmpty())
    }
}
