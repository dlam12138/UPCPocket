package com.upcpocket.app.campusassistant

import com.upcpocket.app.mcp.*
import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import android.util.AtomicFile
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
    private fun configStore(): CampusAssistantConfigStore {
        val file = File(temp.newFolder(), "llm.enc")
        // Android's atomic rename replaces the destination; Windows Robolectric needs this equivalent.
        val atomic = object : AtomicFile(file) {
            override fun finishWrite(stream: FileOutputStream?) {
                requireNotNull(stream).apply { fd.sync(); close() }
                Files.move(File(file.path + ".new").toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        return CampusAssistantConfigStore(file, crypto, atomic, allowPrivateForTests = true)
    }
    private fun harness(localOnly: Boolean, missingFirstUsage: Boolean = false) = runBlocking {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").addSubjectAlternativeName("127.0.0.1").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false); server.start()
            val store = configStore()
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
            val agent = OpenAiAgent(store, registry, ToolScheduler(registry, guard), builder, allowPrivateForTests = true)
            val first = """data: {"choices":[{"delta":{"content":"<thi"}}]}

data: {"choices":[{"delta":{"content":"nk>隐藏过程</think>先查一下","reasoning":"思考","tool_calls":[{"index":0,"id":"call-1","function":{"name":"card_balance","arguments":"{}"}}]}}]}

data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}

data: [DONE]

"""
            val second = """data: {"choices":[{"delta":{"content":"余额"}}]}

data: {"choices":[{"delta":{"content":"已查询"}}]}

data: {"choices":[],"usage":{"prompt_tokens":20,"completion_tokens":7,"total_tokens":27,"completion_tokens_details":{"reasoning_tokens":2}}}

data: [DONE]

"""
            val firstResponse = if (missingFirstUsage) first.replace("data: {\"choices\":[],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}", "") else first
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(firstResponse))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(second))
            val events = mutableListOf<AgentEvent>()
            val outcome = agent.run(listOf(AgentMessage("user", "之前的问题"), AgentMessage("assistant", "之前的答复"), AgentMessage("user", "余额多少")),
                localOnly, ThinkingLevel.OFF, historyOrigin = server.url("/").origin()) { events += it }
            assertEquals("TLS failure type=$failureType; received=${server.requestCount}", AgentOutcome.Complete, outcome)
            val replies = events.filterIsInstance<AgentEvent.ValidatedReply>()
            val firstStep = events.dropWhile { it != AgentEvent.WaitingForReply }.drop(1).takeWhile { it !is AgentEvent.ValidatedReply }
            assertEquals(listOf(ReceivingStage.THINKING, ReceivingStage.BODY), firstStep.filterIsInstance<AgentEvent.Receiving>().map { it.stage })
            val toolReply = replies.first { !it.finalAnswer }
            assertEquals("先查一下", toolReply.text)
            assertEquals("隐藏过程思考", toolReply.reasoning)
            assertEquals("余额已查询", replies.single { it.finalAnswer }.text)
            val usages = events.filterIsInstance<AgentEvent.Usage>()
            if (missingFirstUsage) assertTrue(usages.isEmpty()) else {
                val accumulated = usages.single()
                assertEquals(30L, accumulated.total.prompt); assertEquals(12L, accumulated.total.completion)
                assertEquals(42L, accumulated.total.total); assertEquals(20L, accumulated.lastPrompt)
            }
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
            server.takeRequest()
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"content":"你好"}}]}"""))
            val fallback = mutableListOf<AgentEvent>()
            assertEquals(AgentOutcome.Complete, agent.run(listOf(AgentMessage("user", "你好")), true, false) { fallback += it })
            assertEquals("你好", fallback.filterIsInstance<AgentEvent.ValidatedReply>().single().text)
            server.takeRequest()
            val echo = """{"tool_calls": [{"function":{"name":"card_balance","arguments":"{}"}}]}"""
            val echoedJson = buildJsonObject { put("choices", buildJsonArray { add(buildJsonObject {
                put("message", buildJsonObject { put("content", echo) })
            }) }) }.toString()
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(echoedJson))
            val rejected = mutableListOf<AgentEvent>()
            assertEquals(AgentOutcome.InvalidResponse, agent.run(listOf(AgentMessage("user", "你好")), true, false) { rejected += it })
            assertTrue(rejected.none { it is AgentEvent.ValidatedReply })
            server.takeRequest()
            val streamDelta = buildJsonObject { put("choices", buildJsonArray { add(buildJsonObject {
                put("delta", buildJsonObject { put("content", echo) })
            }) }) }.toString()
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: $streamDelta\n\ndata: [DONE]\n\n"))
            rejected.clear()
            assertEquals(AgentOutcome.InvalidResponse, agent.run(listOf(AgentMessage("user", "你好")), true, false) { rejected += it })
            assertTrue(rejected.none { it is AgentEvent.ValidatedReply })
            server.takeRequest()
            val safeJson = """{"temperature":20}"""
            val safeResponse = buildJsonObject { put("choices", buildJsonArray { add(buildJsonObject {
                put("message", buildJsonObject { put("content", safeJson) })
            }) }) }.toString()
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(safeResponse))
            rejected.clear()
            assertEquals(AgentOutcome.Complete, agent.run(listOf(AgentMessage("user", "你好")), true, false) { rejected += it })
            assertEquals(safeJson, rejected.filterIsInstance<AgentEvent.ValidatedReply>().single().text)
            server.takeRequest()
            server.enqueue(MockResponse().setResponseCode(400))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"content":"完成"}}]}"""))
            assertEquals(AgentOutcome.Complete, agent.run(listOf(AgentMessage("user", "你好")), true, ThinkingLevel.LOW, modelOverride = "alternate-model") {})
            val withOptions = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            val withoutOptions = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertEquals("low", withOptions["reasoning_effort"]?.jsonPrimitive?.content)
            assertEquals("alternate-model", withOptions["model"]?.jsonPrimitive?.content)
            assertTrue("stream_options" in withOptions)
            assertFalse("stream_options" in withoutOptions); assertEquals("low", withoutOptions["reasoning_effort"]?.jsonPrimitive?.content)
            server.enqueue(MockResponse().setResponseCode(400))
            server.enqueue(MockResponse().setResponseCode(400))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"content":"完成"}}]}"""))
            assertEquals(AgentOutcome.Complete, agent.run(listOf(AgentMessage("user", "你好")), true, ThinkingLevel.HIGH) {})
            server.takeRequest(); server.takeRequest()
            val withoutExtensions = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertFalse("reasoning_effort" in withoutExtensions)
        }
    }
    @Test fun publicCloudReceivesOnlyWhitelistedPersonalSummary() = harness(false)
    @Test fun privateModeNeverSendsPersonalResult() = harness(true)
    @Test fun missingIntermediateUsageDoesNotReportPartialTotal() = harness(true, missingFirstUsage = true)

    @Test fun sixToolStepsCompleteWithEightCallsInFirstStep() = runBlocking {
        withToolServer { server, agent ->
            server.enqueueToolStep(0, callCount = 8)
            for (step in 1..5) server.enqueueToolStep(step)
            server.enqueueFinalAnswer()

            val events = mutableListOf<AgentEvent>()
            val outcome = agent.run(listOf(AgentMessage("user", "查询学年安排")), true, false) { events += it }

            assertEquals(AgentOutcome.Complete, outcome)
            assertEquals(7, server.requestCount)
            assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7, 0, 0, 0, 0, 0),
                events.filterIsInstance<AgentEvent.ToolStarted>().map { it.index })
            assertEquals(13, events.filterIsInstance<AgentEvent.ToolFinished>().count { it.result is ToolResult.Empty })
            assertEquals("查询完成", events.filterIsInstance<AgentEvent.ValidatedReply>().single { it.finalAnswer }.text)

            repeat(6) { server.takeRequest() }
            val lastRequest = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            val toolMessages = lastRequest.getValue("messages").jsonArray.map { it.jsonObject }
                .filter { it.getValue("role").jsonPrimitive.content == "tool" }
            assertEquals(13, toolMessages.size)
            assertEquals("call-0-7", toolMessages[7].getValue("tool_call_id").jsonPrimitive.content)
        }
    }

    @Test fun fiftyToolStepsStopBeforeExecutingAnotherBatch() = runBlocking {
        withToolServer { server, agent ->
            for (step in 0..MAX_TOOL_STEPS) server.enqueueToolStep(step)
            server.enqueueFinalAnswer()

            val events = mutableListOf<AgentEvent>()
            val outcome = agent.run(listOf(AgentMessage("user", "查询学年安排")), true, false) { events += it }

            assertEquals(AgentOutcome.StepLimit, outcome)
            assertEquals(MAX_TOOL_STEPS + 1, server.requestCount)
            assertEquals(MAX_TOOL_STEPS, events.count { it is AgentEvent.ToolStarted })
            assertEquals(MAX_TOOL_STEPS, events.count { it is AgentEvent.ToolFinished })
            val replies = events.filterIsInstance<AgentEvent.ValidatedReply>()
            assertEquals(MAX_TOOL_STEPS, replies.size)
            assertFalse(replies.any { it.finalAnswer })
        }
    }

    @Test fun identicalToolCallLoopBreaksEarly() = runBlocking {
        withToolServer { server, agent ->
            for (step in 0..2) server.enqueueToolStep(step, identicalArgs = true)
            server.enqueueFinalAnswer()

            val events = mutableListOf<AgentEvent>()
            val outcome = agent.run(listOf(AgentMessage("user", "查询学年安排")), true, false) { events += it }

            assertEquals(AgentOutcome.StepLimit, outcome)
            assertEquals(3, server.requestCount)
            assertEquals(MAX_IDENTICAL_TOOL_CALLS, events.count { it is AgentEvent.ToolStarted })
            assertEquals(MAX_IDENTICAL_TOOL_CALLS, events.count { it is AgentEvent.ToolFinished })
        }
    }

    private suspend fun withToolServer(test: suspend (MockWebServer, OpenAiAgent) -> Unit) {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.start()
            val store = configStore()
            store.save(server.url("/chat/completions").toString(), "model", "fixture-key", LlmPresets.CUSTOM.id)
            val tool = object : ReadOnlyTool {
                override val definition = ToolDefinition(
                    "calendar.query", buildJsonObject {
                        put("type", "object")
                        put("properties", buildJsonObject {
                            put("q", buildJsonObject { put("type", "string") })
                        })
                        put("additionalProperties", false)
                    }, ToolAccess.PUBLIC, ToolNetworkScope.OFFLINE_LOCAL, 1000,
                )
                override suspend fun execute(arguments: JsonObject) = ToolResult.Empty(source)
            }
            val registry = ToolRegistry(listOf(tool))
            val guard = object : AccessGuard {
                override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
                override suspend fun isCurrent(proof: Any) = true
            }
            val builder = OkHttpClient.Builder().sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            test(server, OpenAiAgent(store, registry, ToolScheduler(registry, guard), builder, allowPrivateForTests = true))
        }
    }

    private fun MockWebServer.enqueueToolStep(step: Int, callCount: Int = 1, identicalArgs: Boolean = false) {
        val calls = buildJsonArray {
            repeat(callCount) { index ->
                add(buildJsonObject {
                    put("index", index)
                    put("id", "call-$step-$index")
                    put("function", buildJsonObject {
                        put("name", "calendar_query")
                        put("arguments", if (identicalArgs) "{}" else """{"q":"s$step-$index"}""")
                    })
                })
            }
        }
        val delta = """{"choices":[{"delta":{"tool_calls":$calls}}]}"""
        enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
            .setBody("data: $delta\n\ndata: [DONE]\n\n"))
    }

    private fun MockWebServer.enqueueFinalAnswer() {
        enqueue(MockResponse().setHeader("Content-Type", "application/json")
            .setBody("""{"choices":[{"message":{"content":"查询完成"}}]}"""))
    }

    @Test fun providerThinkingLevelsUseSupportedRequestShapes() = runBlocking {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").addSubjectAlternativeName("127.0.0.1").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false); server.start()
            val store = configStore()
            val registry = ToolRegistry(emptyList())
            val guard = object : AccessGuard {
                override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
                override suspend fun isCurrent(proof: Any) = true
            }
            // Keep production origin validation intact; route only the test transport to localhost.
            val builder = OkHttpClient.Builder().sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
                .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().url(server.url("/chat/completions")).build()) }
            val agent = OpenAiAgent(store, registry, ToolScheduler(registry, guard), builder, allowPrivateForTests = true)
            suspend fun request(provider: String, endpoint: String, model: String, level: ThinkingLevel): JsonObject {
                store.save(endpoint, model, "synthetic-key", provider)
                assertEquals("保存后读取的模型应与所选模型一致", model, store.load()?.model)
                server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"content":"完成"}}]}"""))
                assertEquals(AgentOutcome.Complete, agent.run(listOf(AgentMessage("user", "你好")), true, level) {})
                return Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            }
            val off = request(LlmPresets.DEEPSEEK.id, LlmPresets.DEEPSEEK.endpoint, "deepseek-chat", ThinkingLevel.OFF)
            assertEquals("deepseek-chat", off.getValue("model").jsonPrimitive.content)
            val oldThinking = request(LlmPresets.DEEPSEEK.id, LlmPresets.DEEPSEEK.endpoint, "deepseek-chat", ThinkingLevel.HIGH)
            assertEquals("deepseek-reasoner", oldThinking.getValue("model").jsonPrimitive.content)
            val modern = request(LlmPresets.DEEPSEEK.id, LlmPresets.DEEPSEEK.endpoint, "deepseek-flash", ThinkingLevel.MEDIUM)
            assertEquals("deepseek-flash", modern.getValue("model").jsonPrimitive.content)
            assertEquals("high", modern.getValue("reasoning_effort").jsonPrimitive.content)
            assertEquals("enabled", modern.getValue("thinking").jsonObject.getValue("type").jsonPrimitive.content)
            val aliOff = request(LlmPresets.ALIYUN.id, LlmPresets.ALIYUN.endpoint, "qwen-plus", ThinkingLevel.OFF)
            assertEquals(false, aliOff.getValue("enable_thinking").jsonPrimitive.boolean)
            val budgets = listOf(ThinkingLevel.LOW, ThinkingLevel.MEDIUM, ThinkingLevel.HIGH).map { level ->
                request(LlmPresets.ALIYUN.id, LlmPresets.ALIYUN.endpoint, "qwen-plus", level).getValue("thinking_budget").jsonPrimitive.int
            }
            assertEquals(listOf(1024, 4096, 8192), budgets)
            store.save(LlmPresets.ALIYUN.endpoint, "qwen-plus", "synthetic-key", LlmPresets.ALIYUN.id)
            server.enqueue(MockResponse().setResponseCode(400)); server.enqueue(MockResponse().setResponseCode(400))
            val before = server.requestCount
            assertEquals(AgentOutcome.UnsupportedOptions, agent.run(listOf(AgentMessage("user", "你好")), true, ThinkingLevel.OFF) {})
            assertEquals(2, server.requestCount - before)
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"code":"model_not_found"}}"""))
            val beforeMissing = server.requestCount
            assertEquals(AgentOutcome.ModelUnavailable, agent.run(listOf(AgentMessage("user", "你好")), true, ThinkingLevel.OFF) {})
            assertEquals(1, server.requestCount - beforeMissing)
        }
    }
    @Test fun sensitiveInputIsBlocked() {
        assertTrue(sensitiveText("密码：synthetic-secret", "different-key"))
        assertTrue(sensitiveText("key-123", "key-123"))
        assertFalse(sensitiveText("查询明天的课表", "key-123"))
    }
    @Test fun reservedToolProtocolIsNotDisplayedAsContent() {
        val names = setOf("calendar_query")
        assertTrue(containsReservedToolProtocol("""{"tool_calls": [{"id":"1"}]}""", names))
        assertTrue(containsReservedToolProtocol("""{"response":{"function":{"name":"calendar_query","arguments":{}}}}""", names))
        assertTrue(containsReservedToolProtocol("""```json
{"function_call": {"name":"calendar_query"}}
```""", names))
        assertTrue(containsReservedToolProtocol("""{"name":"calendar_query","arguments": """, names))
        assertTrue(containsReservedToolProtocol("""{"tool_calls": [""", names))
        assertTrue(containsReservedToolProtocol("{\"tool_calls\"", names))
        assertTrue(containsReservedToolProtocol("```json\n{\"function_call\"", names))
        assertFalse(containsReservedToolProtocol("""{"label":"tool_calls"}""", names))
        assertFalse(containsReservedToolProtocol("""{"name":"calendar_query","value":1}""", names))
        assertFalse(containsReservedToolProtocol("""{"name":"other","arguments":{}}""", names))
        assertFalse(containsReservedToolProtocol("示例：`{\"tool_calls\": []}`", names))
        assertFalse(containsReservedToolProtocol("""```json
{"temperature": 20}
```""", names))
    }
    @Test fun onlyApprovedInputAndCompleteValidatedRepliesReachConsumers() = runBlocking {
        val store = configStore()
        store.save("https://model.example/chat/completions", "model", " synthetic-key ", LlmPresets.CUSTOM.id)
        val registry = ToolRegistry(emptyList())
        val guard = object : AccessGuard {
            override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
            override suspend fun isCurrent(proof: Any) = true
        }
        val bodies = ArrayDeque(listOf(
            """data: {"choices":[{"delta":{"content":"synthetic-"}}]}
data: {"choices":[{"delta":{"content":"key"}}]}
data: [DONE]
""",
            """data: {"choices":[{"delta":{"reasoning":"synthetic-"}}]}
data: {"choices":[{"delta":{"reasoning":"key"}}]}
data: [DONE]
""",
            """data: {"choices":[{"delta":{"content":"不完整答复"}}]}
""",
        ))
        val agent = OpenAiAgent(store, registry, ToolScheduler(registry, guard),
            OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                assertEquals("Bearer synthetic-key", request.header("Authorization"))
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .header("Content-Type", "text/event-stream")
                    .body(bodies.removeFirst().toResponseBody("text/event-stream".toMediaType())).build()
            })
        val events = mutableListOf<AgentEvent>()
        val question = AgentMessage("user", "你好")
        val history = listOf(AgentMessage("user", "仅在旧对话中"), question)
        for (origin in listOf(null, "https://other.example")) {
            assertEquals(AgentOutcome.ConversationOriginChanged,
                agent.run(history, true, ThinkingLevel.OFF, historyOrigin = origin) { events += it })
        }
        assertEquals(AgentOutcome.SensitiveInput,
            agent.run(listOf(AgentMessage("user", "synthetic-key")), true, false) { events += it })
        assertTrue(events.isEmpty())
        assertEquals(3, bodies.size)

        repeat(3) {
            events.clear()
            assertEquals(AgentOutcome.InvalidResponse, agent.run(listOf(question), true, false) { events += it })
            assertEquals("https://model.example", events.filterIsInstance<AgentEvent.InputAccepted>().single().origin)
            assertTrue(events.none { it is AgentEvent.ValidatedReply })
        }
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

    @Test fun gradesStayPersonalAndOnlyExportReviewedScalarFields() {
        val result = ToolResult.Value(buildJsonObject {
            put("总GPA", "3.25")
            put("学期", "unexpected-at-root")
            put("accountId", "fixture-owner")
            put("课程列表", buildJsonArray {
                add(buildJsonObject {
                    put("课程名称", "合成课程")
                    put("成绩", "合格")
                    put("备注", "fixture-notes")
                    put("学期", "学号：123456789")
                    put("课程类别", buildJsonObject { put("学期", "fixture-nested") })
                    put("学分", 123456789)
                    put("考核类别", "fixture\\\"key")
                })
            })
        }, source)
        assertTrue(personalTool("grades.read"))
        assertEquals("个人结果仅在本机显示", safeToolResult("grades.read", result, true))
        val payload = Json.parseToJsonElement(safeToolResult("grades.read", result, false, "fixture\\\"key")).jsonObject
        assertEquals(setOf("总GPA", "课程列表"), payload.keys)
        assertEquals("3.25", payload.getValue("总GPA").jsonPrimitive.content)
        val row = payload.getValue("课程列表").jsonArray.single().jsonObject
        assertEquals(setOf("课程名称", "成绩", "学期", "考核类别"), row.keys)
        assertEquals("合格", row.getValue("成绩").jsonPrimitive.content)
        assertEquals("[已隐藏敏感信息]", row.getValue("学期").jsonPrimitive.content)
        assertEquals("[已隐藏敏感信息]", row.getValue("考核类别").jsonPrimitive.content)
    }

    @Test fun offlinePublicPlansAndCalendarRemainAvailableInLocalOnlyMode() {
        val plan = ToolResult.Value(buildJsonObject {
            put("majorName", "合成专业")
            put("courses", buildJsonArray {
                add(buildJsonObject { put("courseName", "合成课程"); put("semesterRaw", "大二上") })
            })
        }, source)
        assertFalse(personalTool("curriculum.search"))
        assertFalse(personalTool("curriculum.plan"))
        val planPayload = Json.parseToJsonElement(safeToolResult("curriculum.plan", plan, true)).jsonObject
        assertEquals("大二上", planPayload.getValue("courses").jsonArray.single().jsonObject.getValue("semesterRaw").jsonPrimitive.content)
        val calendar = ToolResult.Value(buildJsonObject {
            put("terms", buildJsonArray { add(buildJsonObject { put("weeks", 19) }) })
            put("notes", buildJsonArray { add(buildJsonObject { put("text", "示例备注") }) })
            put("classSchedule", buildJsonArray {
                add(buildJsonObject { put("period", 1); put("start", "08:00"); put("session", "上午") })
            })
        }, source)
        val calendarPayload = Json.parseToJsonElement(safeToolResult("calendar.query", calendar, true))
        assertEquals(calendar.data, calendarPayload)
    }

    @Test fun numericPublicCatalogIdsDoNotLookLikePersonalIdentifiersToPlanTool() {
        val majorId = "2025-demo-12345678"
        val arguments = buildJsonObject { put("majorId", majorId) }
        val schema = buildJsonObject {
            put("properties", buildJsonObject {
                put("majorId", buildJsonObject { put("type", "string") })
            })
        }
        val definition = ToolDefinition("curriculum.plan", schema, ToolAccess.PUBLIC, ToolNetworkScope.OFFLINE_LOCAL, 1000)
        assertFalse(unsafeToolArguments(arguments, definition, "synthetic-key"))
        assertTrue(unsafeToolArguments(arguments, definition, "12345678"))
        assertTrue(unsafeToolArguments(arguments, definition.copy(id = "grades.read"), "synthetic-key"))
        assertTrue(unsafeToolArguments(buildJsonObject { put("majorId", "12345678") }, definition, "synthetic-key"))
        val result = ToolResult.Value(arguments, source)
        assertEquals(arguments, Json.parseToJsonElement(safeToolResult("curriculum.plan", result, true)))
    }
}
