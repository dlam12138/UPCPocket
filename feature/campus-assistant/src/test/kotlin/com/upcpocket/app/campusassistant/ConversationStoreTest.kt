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

    private fun store(file: File, codec: ByteCrypto = crypto): ConversationStore {
        // Mimic Android's atomic replacement on Windows, where File.renameTo cannot replace.
        fun replaceAtomic(path: File) = object : AtomicFile(path) {
            override fun finishWrite(stream: FileOutputStream?) {
                requireNotNull(stream).apply { fd.sync(); close() }
                Files.move(File(path.path + ".new").toPath(), path.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        return ConversationStore(file, codec, replaceAtomic(file), replaceAtomic(File(file.parentFile, "runtime-v1.enc")))
    }

    @Test fun academicCardsKeepPublicSourceAndClearPersonalGradesOnAccountChange() {
        val source = ToolSource("合成资料", URI("https://test.upc.edu.cn/fixture.pdf#page=3"), "合成范围",
            Instant.EPOCH, null, null, null, CacheState.VERSIONED_ASSET)
        val planArguments = buildJsonObject { put("majorId", "2025-demo-12345678"); put("semester", "3") }
        val plan = requireNotNull(encodeCard(0, ToolCall("curriculum.plan", planArguments),
            ToolResult.Value(buildJsonObject { put("majorName", "合成专业") }, source)))
        val restoredPlan = requireNotNull(decodeCard(plan)).second
        assertEquals(planArguments, restoredPlan.first.arguments)
        assertEquals(source, (restoredPlan.second as ToolResult.Value).source)
        assertNull(approvedToolSourceLink("curriculum.plan", URI("https://test.upc.edu.cn.example/fixture.pdf")))
        assertNull(approvedToolSourceLink("grades.read", source.officialLink))

        val gradeCard = requireNotNull(encodeCard(0, ToolCall("grades.read", buildJsonObject {}),
            ToolResult.Value(buildJsonObject { put("总GPA", "3.25"); put("accountId", "synthetic-owner") },
                source.copy(officialLink = null, cacheState = CacheState.CACHED))))
        assertEquals(setOf("总GPA"), gradeCard.data?.keys)
        val file = File(temp.root, "academic/conversations.enc")
        val first = store(file)
        assertTrue(first.save(ChatConversation("plan", "合成方案",
            listOf(ChatMessage("assistant", "合成说明", cards = listOf(plan)))), first.revision()))
        assertTrue(first.save(ChatConversation("grades", "合成成绩",
            listOf(ChatMessage("assistant", "合成说明", cards = listOf(gradeCard)))), first.revision()))
        val reopened = store(file)
        assertTrue(reopened.load().single { it.id == "grades" }.containsPersonal)
        reopened.clearPersonal()
        assertEquals(listOf("plan"), reopened.load().map { it.id })
    }

    @Test fun oldEncryptedV1AndPerConversationRuntimePreferencesSurviveReopenAndDelete() {
        val aes = object : ByteCrypto {
            private val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
            override fun encrypt(plain: ByteArray): ByteArray {
                val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
                return cipher.iv + cipher.doFinal(plain)
            }
            override fun decrypt(stored: ByteArray): ByteArray {
                val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, stored.copyOfRange(0, 12)))
                return cipher.doFinal(stored.copyOfRange(12, stored.size))
            }
        }
        val file = File(temp.root, "legacy/conversations.enc")
        file.parentFile.mkdirs()
        val legacy = """{"version":1,"conversations":[{"id":"a","title":"A","messages":[{"role":"user","content":"hello"}]}]}"""
        file.writeBytes(aes.encrypt(legacy.toByteArray()))
        val original = file.readBytes()
        val first = store(file, aes)
        assertNull(first.load().single().modelOrigin)
        assertTrue(first.saveRuntimePreferences(AssistantRuntimePreferences(localOnly = true, activeId = "a",
            choices = mapOf("a" to AssistantRuntimeChoice("model-a", "LOW"))), first.revision()))
        assertArrayEquals(original, file.readBytes())
        assertTrue(first.save(ChatConversation("b", "B", listOf(ChatMessage("user", "hello"))), first.revision()))
        val prefs = AssistantRuntimePreferences(localOnly = true, activeId = "a", choices = mapOf(
            "a" to AssistantRuntimeChoice("model-a", "LOW"),
            "b" to AssistantRuntimeChoice("model-b", "HIGH", "https://example.test")))
        val ticket = first.revision()
        assertTrue(first.saveRuntimePreferences(prefs, ticket))
        val reopened = store(file, aes)
        assertEquals(prefs, reopened.runtimePreferences())
        reopened.delete("a")
        assertFalse(first.saveRuntimePreferences(prefs, ticket))
        assertTrue(reopened.runtimePreferences().localOnly)
        assertFalse(reopened.runtimePreferences().choices.containsKey("a"))
    }

    @Test fun longTurnPersistsNewestCompletedCardsAndStaysPersonal() {
        val source = ToolSource("合成资料", null, "合成范围", Instant.EPOCH,
            null, null, null, CacheState.VERSIONED_ASSET)
        val result = ToolResult.Empty(source)
        val turn = ConversationTurn("assistant", "合成回复", personal = true)
        turn.results = buildMap {
            put(0, ToolCall("grades.read", buildJsonObject {}) to result)
            for (index in 1..102) {
                put(index, ToolCall("calendar.query", buildJsonObject { put("keyword", "示例 $index") }) to result)
            }
            put(103, ToolCall("calendar.query", buildJsonObject {}) to null)
        }
        val file = File(temp.root, "long-turn/conversations.enc")
        val first = store(file)
        val conversation = ChatConversation("long-turn", "合成会话", toStoredMessages(listOf(turn)),
            containsPersonal = turn.personal)
        assertTrue(first.save(conversation, first.revision()))

        val reopened = store(file)
        val restored = reopened.load().single()
        assertTrue(restored.containsPersonal)
        val cards = restored.messages.single().cards.map { requireNotNull(decodeCard(it)) }
        assertEquals((0..99).toList(), cards.map { it.first })
        assertEquals((3..102).map { "示例 $it" }, cards.map { it.second.first.arguments.getValue("keyword").jsonPrimitive.content })
        assertEquals(104, turn.results.size)
        reopened.clearPersonal()
        assertTrue(reopened.load().isEmpty())
    }

    @Test fun runtimePrivacyRecoversLegacyBackupAndFailsClosedForInterruptedWrite() {
        val file = File(temp.root, "recovery/conversations.enc")
        val first = store(file)
        assertTrue(first.saveRuntimePreferences(AssistantRuntimePreferences(localOnly = true), first.revision()))
        val runtime = File(file.parentFile, "runtime-v1.enc")
        Files.move(runtime.toPath(), File(runtime.path + ".bak").toPath())
        assertTrue(store(file).runtimePreferences().localOnly)
        assertTrue(first.saveRuntimePreferences(AssistantRuntimePreferences(localOnly = false), first.revision()))
        File(runtime.path + ".new").writeBytes(byteArrayOf(1))
        assertThrows(IllegalStateException::class.java) { store(file).runtimePreferences() }
    }

    @Test fun pendingPrivacySurvivesInterruptionAndStaleDeleteWithoutRestoringConversation() {
        val file = File(temp.root, "pending/conversations.enc")
        val first = store(file)
        assertTrue(first.save(ChatConversation("deleted", "会话", listOf(ChatMessage("user", "合成"))), first.revision()))
        val old = AssistantRuntimePreferences(activeId = "deleted", choices = mapOf("deleted" to AssistantRuntimeChoice("model", "OFF")))
        assertTrue(first.saveRuntimePreferences(old, first.revision()))
        first.markPrivacyPending()
        assertTrue(store(file).runtimePreferences().localOnly)
        val stale = first.revision()
        store(file).delete("deleted")
        assertFalse(first.saveRuntimePreferences(old.copy(localOnly = true), stale))
        first.persistPrivacyEnabled()
        val restored = store(file).runtimePreferences()
        assertTrue(restored.localOnly)
        assertNull(restored.activeId)
        assertFalse(restored.choices.containsKey("deleted"))
    }

    @Test fun personalCleanupRecoversConversationBackupAndKeepsPendingGateOnFailure() {
        val file = File(temp.root, "cleanup/conversations.enc")
        val failure = java.util.concurrent.atomic.AtomicBoolean(false)
        val codec = object : ByteCrypto {
            override fun encrypt(plain: ByteArray) = crypto.encrypt(plain)
            override fun decrypt(stored: ByteArray): ByteArray {
                check(!failure.get()) { "synthetic decrypt failure" }
                return crypto.decrypt(stored)
            }
        }
        val first = store(file, codec)
        assertTrue(first.save(ChatConversation("private", "合成", listOf(ChatMessage("user", "合成")), true), first.revision()))
        Files.move(file.toPath(), File(file.path + ".bak").toPath())
        failure.set(true)
        assertThrows(IllegalStateException::class.java) { first.clearPersonal() }
        failure.set(false)
        val reopened = store(file, codec)
        assertThrows(IllegalStateException::class.java) { reopened.load() }
        assertThrows(IllegalStateException::class.java) { reopened.runtimePreferences() }
        reopened.clearPersonal()
        assertTrue(reopened.load().isEmpty())
    }

    @Test fun interruptedConversationWriteCannotBeTreatedAsEmptyDuringCleanup() {
        val file = File(temp.root, "interrupted/conversations.enc")
        file.parentFile.mkdirs()
        File(file.path + ".new").writeBytes(byteArrayOf(1))
        val conversations = store(file)
        assertThrows(IllegalStateException::class.java) { conversations.clearPersonal() }
        assertThrows(IllegalStateException::class.java) { conversations.load() }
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
