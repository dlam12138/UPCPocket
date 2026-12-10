package com.upcpocket.app.mcp

import java.net.URI
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject

enum class ToolAccess { PUBLIC, CURRENT_ACCOUNT, CONFIRMED_METER }
enum class ToolNetworkScope { OFFLINE_LOCAL, PUBLIC_INTERNET, CAMPUS_NETWORK_SENSITIVE }
enum class CacheState { LIVE, VERSIONED_ASSET, CACHED, STALE }
enum class ToolError {
    INVALID_ARGUMENT, OUT_OF_COVERAGE, NOT_INTEGRATED, PLUGIN_UNAVAILABLE, AUTH_REQUIRED,
    INTERACTION_REQUIRED, ACCESS_DENIED, CONTEXT_CHANGED, NOT_SYNCED, OFFLINE,
    CAMPUS_NETWORK_REQUIRED, TIMEOUT, RATE_LIMITED, UPSTREAM_UNAVAILABLE, RESPONSE_INVALID,
}
enum class InputField { CAMPUS, DATE, PERIOD, OFFICE, LIBRARY, METER }
enum class RecoveryAction {
    RETRY, OPEN_SCHOOL_ACCOUNT, VERIFY_CARD, SIGN_IN_LIBSEAT, SIGN_IN_CHAOXING, PICK_METER,
    OPEN_TIMETABLE, OPEN_OFFICIAL_SOURCE, OPEN_CAMPUS_VPN_HELP, OPEN_GRADES,
}

data class ToolDefinition(
    val id: String,
    val inputSchema: JsonObject,
    val access: ToolAccess,
    val networkScope: ToolNetworkScope,
    val timeoutMs: Long,
    val requiredInputs: Map<String, InputField> = emptyMap(),
)

sealed interface SourceTime {
    data class At(val value: Instant) : SourceTime
    data class On(val value: LocalDate) : SourceTime
}

data class ToolSource(
    val sourceId: String,
    val officialLink: URI?,
    val coverage: String,
    val queriedAt: Instant,
    val fetchedAt: Instant?,
    val publishedAt: SourceTime?,
    val measuredAt: SourceTime?,
    val cacheState: CacheState,
)

sealed interface ToolResult<out T> {
    data class Value<T>(val data: T, val source: ToolSource, val degradedBy: ToolError? = null) : ToolResult<T>
    data class Empty(val source: ToolSource) : ToolResult<Nothing>
    data class NeedInput(val fields: Set<InputField>) : ToolResult<Nothing>
    data class Unavailable(
        val error: ToolError,
        val source: ToolSource? = null,
        val recovery: RecoveryAction? = null,
    ) : ToolResult<Nothing>
}

data class ToolCall(val id: String, val arguments: JsonObject)

/** The host captures a turn/account/meter proof and checks it again before publishing. */
interface AccessGuard {
    suspend fun capture(definition: ToolDefinition, arguments: JsonObject): AccessDecision
    suspend fun isCurrent(proof: Any): Boolean
}

sealed interface AccessDecision {
    data class Allowed(val proof: Any) : AccessDecision
    data class Denied(val result: ToolResult<Nothing>) : AccessDecision
}

/** Implementations may only expose read operations; cachedRead must validate ownership and age. */
interface ReadOnlyTool {
    val definition: ToolDefinition
    suspend fun execute(arguments: JsonObject): ToolResult<JsonObject>
    suspend fun cachedRead(arguments: JsonObject): ToolResult.Value<JsonObject>? = null

    /** The proof is the immutable value captured for this specific request by the host guard. */
    suspend fun executeWithProof(arguments: JsonObject, proof: Any): ToolResult<JsonObject> = execute(arguments)

    /** Cache fallback receives the same proof, so it cannot silently switch to another target. */
    suspend fun cachedReadWithProof(arguments: JsonObject, proof: Any): ToolResult.Value<JsonObject>? = cachedRead(arguments)
}

class ToolRegistry(tools: List<ReadOnlyTool>) {
    private val entries = tools.associateBy { it.definition.id }
    init {
        require(entries.size == tools.size) { "Duplicate tool ID" }
        require(tools.all { it.definition.id.isNotBlank() && it.definition.timeoutMs > 0 })
    }
    val definitions: List<ToolDefinition> = tools.map { it.definition }
    internal operator fun get(id: String): ReadOnlyTool? = entries[id]
}
