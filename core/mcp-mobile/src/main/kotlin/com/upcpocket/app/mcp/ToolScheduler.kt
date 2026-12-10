package com.upcpocket.app.mcp

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

/** Bounded per-turn scheduler. Results retain call order; completion can also be observed immediately. */
class ToolScheduler(
    private val registry: ToolRegistry,
    private val guard: AccessGuard,
    concurrency: Int = 3,
    private val totalTimeoutMs: Long = 15_000,
    private val maxCalls: Int = 8,
) {
    private val semaphore = Semaphore(concurrency)
    init { require(concurrency > 0 && totalTimeoutMs > 0 && maxCalls > 0) }

    suspend fun execute(
        calls: List<ToolCall>,
        onResult: suspend (Int, ToolResult<JsonObject>) -> Unit = { _, _ -> },
    ): List<ToolResult<JsonObject>> = supervisorScope {
        require(calls.size <= maxCalls) { "Too many tool calls" }
        calls.mapIndexed { index, call ->
            async {
                val result = try {
                    withTimeoutOrNull(totalTimeoutMs) {
                        semaphore.withPermit { executeOne(call) }
                    } ?: ToolResult.Unavailable(ToolError.TIMEOUT)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ToolResult.Unavailable(ToolError.UPSTREAM_UNAVAILABLE)
                }
                try { onResult(index, result) } catch (e: CancellationException) { throw e } catch (_: Exception) { /* Observer failure does not cancel other queries. */ }
                result
            }
        }.awaitAll()
    }

    private suspend fun executeOne(call: ToolCall): ToolResult<JsonObject> {
        val tool = registry[call.id] ?: return ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
        val definition = tool.definition
        SchemaValidation.validate(definition, call.arguments)?.let { return it }
        val decision = guard.capture(definition, call.arguments)
        if (decision is AccessDecision.Denied) return decision.result
        val proof = (decision as AccessDecision.Allowed).proof
        if (!guard.isCurrent(proof)) return ToolResult.Unavailable(ToolError.CONTEXT_CHANGED)
        val result = try {
            withTimeoutOrNull(definition.timeoutMs) { tool.executeWithProof(call.arguments, proof) }
                ?: networkFailure(tool, call.arguments, proof, ToolError.TIMEOUT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (e is ConnectException || e is NoRouteToHostException || e is UnknownHostException || e is SocketTimeoutException) {
                networkFailure(tool, call.arguments, proof, ToolError.OFFLINE)
            } else {
                ToolResult.Unavailable(ToolError.UPSTREAM_UNAVAILABLE)
            }
        } catch (_: Exception) {
            ToolResult.Unavailable(ToolError.UPSTREAM_UNAVAILABLE)
        }
        return if (guard.isCurrent(proof)) result else ToolResult.Unavailable(ToolError.CONTEXT_CHANGED)
    }

    private suspend fun networkFailure(tool: ReadOnlyTool, args: JsonObject, proof: Any, error: ToolError): ToolResult<JsonObject> {
        if (tool.definition.networkScope != ToolNetworkScope.CAMPUS_NETWORK_SENSITIVE) return ToolResult.Unavailable(error)
        val cached = try { tool.cachedReadWithProof(args, proof) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        return cached?.copy(source = cached.source.copy(cacheState = CacheState.STALE), degradedBy = ToolError.CAMPUS_NETWORK_REQUIRED)
            ?: ToolResult.Unavailable(ToolError.CAMPUS_NETWORK_REQUIRED, recovery = RecoveryAction.OPEN_CAMPUS_VPN_HELP)
    }
}
