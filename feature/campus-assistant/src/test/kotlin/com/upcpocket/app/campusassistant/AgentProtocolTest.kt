package com.upcpocket.app.campusassistant

import com.upcpocket.app.mcp.*
import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AgentProtocolTest {
    @get:Rule val temp = TemporaryFolder()
    private val crypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        override fun decrypt(stored: ByteArray) = encrypt(stored)
    }
    private val source = ToolSource("test", null, "test", Instant.now(), null, null, null, CacheState.LIVE)
    private fun harness(localOnly: Boolean) = runBlocking {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").addSubjectAlternativeName("127.0.0.1").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false); server.start()
            val store = CampusAssistantConfigStore(File(temp.newFolder(), "llm.enc"), crypto)
            store.save(server.url("/chat/completions").toString(), "model", "key-123", "custom_openai_compatible")
            val tool = object : ReadOnlyTool {
                override val definition = ToolDefinition("card.balance", buildJsonObject { put("type", "object"); put("properties", buildJsonObject {}); put("additionalProperties", false) }, ToolAccess.CURRENT_ACCOUNT, ToolNetworkScope.OFFLINE_LOCAL, 1000)
                override suspend fun execute(arguments: JsonObject) = ToolResult.Value(buildJsonObject { put("余额", "12.34 元"); put("accountId", "private-id") }, source)
            }
            val registry = ToolRegistry(listOf(tool))
            val guard = object : AccessGuard {
                override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
                override suspend fun isCurrent(proof: Any) = true
            }
            var failureType: String? = null
            val builder = OkHttpClient.Builder().sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
                .eventListener(object : okhttp3.EventListener() {
                    override fun callFailed(call: okhttp3.Call, ioe: java.io.IOException) { failureType = ioe.javaClass.simpleName }
                })
            val agent = OpenAiAgent(store, registry, ToolScheduler(registry, guard), builder)
            val first = """data: {"choices":[{"delta":{"reasoning_content":"思考","tool_calls":[{"index":0,"id":"call-1","function":{"name":"card_balance","arguments":"{}"}}]}}]}

data: [DONE]

"""
            val second = """data: {"choices":[{"delta":{"content":"余额"}}]}

data: {"choices":[{"delta":{"content":"已查询"}}]}

data: [DONE]

"""
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(first))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(second))
            val events = mutableListOf<AgentEvent>()
            val outcome = agent.run(listOf(AgentMessage("user", "之前的问题"), AgentMessage("assistant", "之前的答复"), AgentMessage("user", "余额多少")), localOnly, false) { events += it }
            assertEquals("TLS failure type=$failureType; received=${server.requestCount}", AgentOutcome.Complete, outcome)
            assertTrue(events.any { it is AgentEvent.ReasoningDelta && it.text == "思考" })
            assertTrue(events.any { it is AgentEvent.TextDelta && it.text == "已查询" })
            assertTrue(events.any { it is AgentEvent.ToolFinished && it.personal })
            val request1 = server.takeRequest().body.readUtf8()
            val request2 = server.takeRequest().body.readUtf8()
            assertTrue(request1.contains("之前的问题")); assertTrue(request1.contains("之前的答复"))
            assertFalse(request2.contains("private-id")); assertFalse(request2.contains("key-123"))
            if (localOnly) { assertFalse(request2.contains("12.34")); assertTrue(request2.contains("个人结果仅在本机显示")) }
            else assertTrue(request2.contains("12.34"))
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", server.url("/redirect")))
            assertEquals(AgentOutcome.NetworkError, agent.run(listOf(AgentMessage("user", "你好")), true, false) {})
            assertEquals(3, server.requestCount)
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"content":"你好"}}]}"""))
            val fallback = mutableListOf<AgentEvent>()
            assertEquals(AgentOutcome.Complete, agent.run(listOf(AgentMessage("user", "你好")), true, false) { fallback += it })
            assertTrue(fallback.any { it is AgentEvent.TextDelta && it.text == "你好" })
        }
    }
    @Test fun publicCloudReceivesOnlyWhitelistedPersonalSummary() = harness(false)
    @Test fun privateModeNeverSendsPersonalResult() = harness(true)
    @Test fun sensitiveInputIsBlocked() {
        assertTrue(sensitiveText("密码：synthetic-secret", "different-key"))
        assertTrue(sensitiveText("key-123", "key-123"))
        assertFalse(sensitiveText("查询明天的课表", "key-123"))
    }
    @Test fun privateFieldsAreNotPassedThrough() {
        val result = ToolResult.Value(buildJsonObject { put("余额", "3 元"); put("studentId", "not-a-real-id"); put("token", "synthetic") }, source)
        val summary = safeToolResult("card.balance", result, false)
        assertTrue(summary.contains("3 元"))
        assertFalse(summary.contains("not-a-real-id"))
        assertFalse(summary.contains("synthetic"))
        assertFalse(safeToolResult("card.balance", result, true).contains("3 元"))
    }
    @Test fun publicPayloadUsesExplicitFields() {
        val result = ToolResult.Value(buildJsonObject {
            put("楼栋", buildJsonArray { add(buildJsonObject {
                put("名称", "卓越B"); put("token", "not-a-real-token"); put("教室", buildJsonArray { add("B101") })
            }) })
        }, source)
        val summary = safeToolResult("classroom.free", result, false)
        assertTrue(summary.contains("卓越B")); assertFalse(summary.contains("not-a-real-token"))
    }
}
