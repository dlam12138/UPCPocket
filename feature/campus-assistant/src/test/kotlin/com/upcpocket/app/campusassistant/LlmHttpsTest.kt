package com.upcpocket.app.campusassistant

import com.upcpocket.app.mcp.*
import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.EventListener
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
class LlmHttpsTest {
    @get:Rule val temp = TemporaryFolder()
    private val crypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        override fun decrypt(stored: ByteArray) = encrypt(stored)
    }
    @Test fun privateResultNeverReturnsToModelAndRedirectIsNotFollowed() = runBlocking {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").addSubjectAlternativeName("127.0.0.1").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.start()
            val endpoint = server.url("/chat/completions").toString()
            val store = CampusAssistantConfigStore(File(temp.root, "llm.enc"), crypto, allowPrivateForTests = true)
            store.save(endpoint, "test-model", "test-key", "custom_openai_compatible")
            var transportFailure: String? = null
            val builder = OkHttpClient.Builder().sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
                .eventListener(object : EventListener() {
                    override fun callFailed(call: Call, ioe: java.io.IOException) { transportFailure = "${ioe.javaClass.simpleName}: ${ioe.message}" }
                })
            val planner = OpenAiPlanner(store, builder, allowPrivateForTests = true)
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"tool_calls":[{"function":{"name":"plan_queries","arguments":"{\"intents\":[{\"toolId\":\"card.balance\",\"arguments\":{}}]}"}}]}}]}"""))
            val tool = object : ReadOnlyTool {
                override val definition = ToolDefinition("card.balance", buildJsonObject { put("type", "object"); put("properties", buildJsonObject {}); put("additionalProperties", false) }, ToolAccess.CURRENT_ACCOUNT, ToolNetworkScope.OFFLINE_LOCAL, 1000)
                override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> = ToolResult.Value(buildJsonObject { put("balance", "个人结果标记") }, ToolSource("test", null, "test", Instant.now(), null, null, null, CacheState.LIVE))
            }
            val guard = object : AccessGuard {
                override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
                override suspend fun isCurrent(proof: Any) = true
            }
            val request = PlannerRequest("查询余额", listOf(PlannerTool(tool.definition.id, "本人余额", tool.definition.inputSchema)), ZonedDateTime.now(ZoneId.of("Asia/Shanghai")))
            val outcome = planner.plan(request)
            assertTrue("Local TLS request failed: $transportFailure; outcome=$outcome; received=${server.requestCount}", outcome is PlanOutcome.Success)
            val plan = outcome as PlanOutcome.Success
            val result = ToolScheduler(ToolRegistry(listOf(tool)), guard).execute(plan.intents.map { ToolCall(it.toolId, it.arguments) })
            assertTrue(result.single().toString().contains("个人结果标记"))
            val captured = server.takeRequest()
            assertEquals("Bearer test-key", captured.getHeader("Authorization"))
            assertFalse(captured.body.readUtf8().contains("个人结果标记"))
            assertEquals(1, server.requestCount)
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", server.url("/redirected")))
            assertEquals(PlanOutcome.Unavailable, planner.plan(request))
            assertEquals(2, server.requestCount)
            server.enqueue(MockResponse().setResponseCode(401))
            assertEquals(PlanOutcome.AuthenticationFailed, planner.plan(request))
            server.enqueue(MockResponse().setResponseCode(403))
            assertEquals(PlanOutcome.AuthenticationFailed, planner.plan(request))
            server.enqueue(MockResponse().setResponseCode(429))
            assertEquals(PlanOutcome.RateLimited, planner.plan(request))
            assertEquals(5, server.requestCount)
        }
    }
}
