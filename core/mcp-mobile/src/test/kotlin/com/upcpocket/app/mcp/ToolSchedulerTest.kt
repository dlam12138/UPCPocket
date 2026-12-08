package com.upcpocket.app.mcp

import java.io.IOException
import java.net.UnknownHostException
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ToolSchedulerTest {
    private val emptySchema = buildJsonObject { put("type", "object"); putJsonObject("properties") {} }
    private val source = ToolSource("test", null, "test", Instant.EPOCH, Instant.EPOCH, null, null, CacheState.CACHED)
    private class Guard : AccessGuard {
        var current = true
        var blocked = false
        override suspend fun capture(definition: ToolDefinition, arguments: JsonObject): AccessDecision =
            if (blocked && definition.access == ToolAccess.CURRENT_ACCOUNT) AccessDecision.Denied(ToolResult.Unavailable(ToolError.AUTH_REQUIRED))
            else AccessDecision.Allowed(Unit)
        override suspend fun isCurrent(proof: Any) = current
    }
    private fun tool(id: String, scope: ToolNetworkScope = ToolNetworkScope.OFFLINE_LOCAL, timeout: Long = 1000, action: suspend () -> ToolResult<JsonObject>): ReadOnlyTool =
        object : ReadOnlyTool {
            override val definition = ToolDefinition(id, emptySchema, ToolAccess.PUBLIC, scope, timeout)
            override suspend fun execute(arguments: JsonObject) = action()
        }

    @Test fun parallelTimeoutAndCampusFailureDoNotBlockOthers() = runTest {
        val slow = tool("slow", ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE, 100) { delay(200); ToolResult.Empty(source) }
        val fast = tool("fast") { delay(10); ToolResult.Empty(source) }
        val completed = mutableListOf<Int>()
        val results = ToolScheduler(ToolRegistry(listOf(slow, fast)), Guard()).execute(listOf(ToolCall("slow", JsonObject(emptyMap())), ToolCall("fast", JsonObject(emptyMap())))) { i, _ -> completed += i }
        assertEquals(listOf(1, 0), completed)
        assertEquals(ToolError.CAMPUS_NETWORK_REQUIRED, (results[0] as ToolResult.Unavailable).error)
        assertTrue(results[1] is ToolResult.Empty)
    }

    @Test fun unknownIdentityAndMissingInputAreDistinct() = runTest {
        val schema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { putJsonObject("meter") { put("type", "string") } }
            putJsonArray("required") { add("meter") }
        }
        val t = object : ReadOnlyTool {
            override val definition = ToolDefinition("meter", schema, ToolAccess.CONFIRMED_METER, ToolNetworkScope.OFFLINE_LOCAL, 100, mapOf("meter" to InputField.METER))
            override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> = ToolResult.Empty(source)
        }
        val scheduler = ToolScheduler(ToolRegistry(listOf(t)), Guard())
        assertEquals(ToolResult.NeedInput(setOf(InputField.METER)), scheduler.execute(listOf(ToolCall("meter", JsonObject(emptyMap()))))[0])
        val bad = scheduler.execute(listOf(ToolCall("meter", buildJsonObject { put("studentId", "123") })))[0]
        assertEquals(ToolError.INVALID_ARGUMENT, (bad as ToolResult.Unavailable).error)
    }

    @Test fun changedContextSuppressesLatePersonalResult() = runTest {
        val guard = Guard()
        val personal = object : ReadOnlyTool {
            override val definition = ToolDefinition("card", emptySchema, ToolAccess.CURRENT_ACCOUNT, ToolNetworkScope.OFFLINE_LOCAL, 1000)
            override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> { delay(100); return ToolResult.Empty(source) }
        }
        val scheduler = ToolScheduler(ToolRegistry(listOf(personal)), guard)
        guard.blocked = true
        assertEquals(ToolError.AUTH_REQUIRED, (scheduler.execute(listOf(ToolCall("card", JsonObject(emptyMap()))))[0] as ToolResult.Unavailable).error)
        guard.blocked = false
        val pending = async { scheduler.execute(listOf(ToolCall("card", JsonObject(emptyMap())))) }
        runCurrent()
        guard.current = false
        assertEquals(ToolError.CONTEXT_CHANGED, (pending.await()[0] as ToolResult.Unavailable).error)
    }

    @Test fun concurrencyIsBoundedAndCancellationReachesRunningTool() = runTest {
        var active = 0
        var peak = 0
        var cancelled = false
        val tools = (0..2).map { n ->
            tool("t$n") {
                active++
                peak = maxOf(peak, active)
                try { delay(100); ToolResult.Empty(source) } finally { active--; cancelled = true }
            }
        }
        val scheduler = ToolScheduler(ToolRegistry(tools), Guard(), concurrency = 2)
        val pending = async { scheduler.execute(tools.map { ToolCall(it.definition.id, JsonObject(emptyMap())) }) }
        runCurrent()
        assertEquals(2, peak)
        pending.cancelAndJoin()
        assertTrue(cancelled)
        assertEquals(0, active)
    }

    @Test fun campusTimeoutUsesValidatedCache() = runTest {
        val t = object : ReadOnlyTool {
            override val definition = ToolDefinition("power", emptySchema, ToolAccess.PUBLIC, ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE, 10)
            override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> { delay(100); return ToolResult.Empty(source) }
            override suspend fun cachedRead(arguments: JsonObject) = ToolResult.Value(JsonObject(emptyMap()), source)
        }
        val result = ToolScheduler(ToolRegistry(listOf(t)), Guard()).execute(listOf(ToolCall("power", JsonObject(emptyMap()))))[0] as ToolResult.Value
        assertEquals(CacheState.STALE, result.source.cacheState)
        assertEquals(ToolError.CAMPUS_NETWORK_REQUIRED, result.degradedBy)
    }

    @Test fun requestProofIsBoundToBothExecutionAndFallback() = runTest {
        val capturedProof = Any()
        val guard = object : AccessGuard {
            override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(capturedProof)
            override suspend fun isCurrent(proof: Any) = proof === capturedProof
        }
        var executionProof: Any? = null
        var fallbackProof: Any? = null
        val t = object : ReadOnlyTool {
            override val definition = ToolDefinition("power", emptySchema, ToolAccess.CONFIRMED_METER, ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE, 100)
            override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> = error("proof-aware method expected")
            override suspend fun executeWithProof(arguments: JsonObject, proof: Any): ToolResult<JsonObject> {
                executionProof = proof
                throw UnknownHostException()
            }
            override suspend fun cachedReadWithProof(arguments: JsonObject, proof: Any): ToolResult.Value<JsonObject> {
                fallbackProof = proof
                return ToolResult.Value(JsonObject(emptyMap()), source)
            }
        }
        val result = ToolScheduler(ToolRegistry(listOf(t)), guard).execute(listOf(ToolCall("power", JsonObject(emptyMap())))).single()
        assertSame(capturedProof, executionProof)
        assertSame(capturedProof, fallbackProof)
        assertEquals(ToolError.CAMPUS_NETWORK_REQUIRED, (result as ToolResult.Value).degradedBy)
    }

    @Test fun campusIoFailureIsNotAssumedToBeNetworkFailure() = runTest {
        val invalid = tool("invalid", ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE) { throw IOException("invalid response") }
        val dns = tool("dns", ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE) { throw UnknownHostException() }
        val results = ToolScheduler(ToolRegistry(listOf(invalid, dns)), Guard()).execute(
            listOf(ToolCall("invalid", JsonObject(emptyMap())), ToolCall("dns", JsonObject(emptyMap())))
        )
        assertEquals(ToolError.UPSTREAM_UNAVAILABLE, (results[0] as ToolResult.Unavailable).error)
        assertEquals(ToolError.CAMPUS_NETWORK_REQUIRED, (results[1] as ToolResult.Unavailable).error)
    }
}
