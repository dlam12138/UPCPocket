package com.upcpocket.app.campusassistant

import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Only the current question, menu and time are accepted; tool results have no path back to the provider. */
data class PlannerRequest(val question: String, val tools: List<PlannerTool>, val shanghaiTime: ZonedDateTime)
data class PlannerTool(val id: String, val description: String, val inputSchema: JsonObject)
data class PlannedIntent(val toolId: String, val arguments: JsonObject)
sealed interface PlanOutcome {
    data class Success(val intents: List<PlannedIntent>, val clarification: String?) : PlanOutcome
    data object Unavailable : PlanOutcome
    data object InvalidResponse : PlanOutcome
    data object AuthenticationFailed : PlanOutcome
    data object RateLimited : PlanOutcome
    data object TimedOut : PlanOutcome
    data object NetworkUnavailable : PlanOutcome
}
fun interface LlmProvider { suspend fun plan(request: PlannerRequest): PlanOutcome }

class OpenAiPlanner internal constructor(
    private val store: CampusAssistantConfigStore,
    builder: OkHttpClient.Builder,
    private val allowPrivateForTests: Boolean = false,
) : LlmProvider {
    constructor(store: CampusAssistantConfigStore) : this(store, OkHttpClient.Builder())
    private val client = builder
        .apply { if (!allowPrivateForTests) dns(PublicOnlyDns) }
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()

    override suspend fun plan(request: PlannerRequest): PlanOutcome {
        val config = try { store.load() } catch (_: Exception) { null } ?: return PlanOutcome.Unavailable
        val url = try { httpsUrl(config.endpoint, allowPrivateForTests) } catch (_: IllegalArgumentException) { return PlanOutcome.Unavailable }
        if (url.origin() != config.boundOrigin || request.question.isBlank()) return PlanOutcome.Unavailable
        val menu = buildJsonArray { request.tools.forEach { tool -> add(buildJsonObject {
            put("id", tool.id); put("description", tool.description); put("input_schema", tool.inputSchema)
        }) } }
        val schema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("intents", buildJsonObject { put("type", "array"); put("maxItems", 4); put("items", buildJsonObject {
                    put("type", "object"); put("properties", buildJsonObject {
                        put("toolId", buildJsonObject { put("type", "string") })
                        put("arguments", buildJsonObject { put("type", "object") })
                    }); put("required", JsonArray(listOf(JsonPrimitive("toolId"), JsonPrimitive("arguments"))))
                }) })
                put("clarification", buildJsonObject { put("type", "string") })
            })
            put("required", JsonArray(listOf(JsonPrimitive("intents"))))
        }
        val body = buildJsonObject {
            put("model", config.model); put("stream", false)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", "只拆解校园查询意图，不回答或猜测个人数据。上海时间：${request.shanghaiTime}。可用工具：$menu") })
                add(buildJsonObject { put("role", "user"); put("content", request.question) })
            })
            put("tools", buildJsonArray { add(buildJsonObject { put("type", "function"); put("function", buildJsonObject {
                put("name", "plan_queries"); put("description", "规划只读查询"); put("parameters", schema)
            }) }) })
            put("tool_choice", buildJsonObject { put("type", "function"); put("function", buildJsonObject { put("name", "plan_queries") }) })
        }
        val httpRequest = Request.Builder().url(url).header("Authorization", "Bearer ${config.apiKey}")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(httpRequest)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resume(networkOutcome(e))
                }
                override fun onResponse(call: Call, response: Response) {
                    val outcome = response.use {
                        if (it.code == 401 || it.code == 403) PlanOutcome.AuthenticationFailed
                        else if (it.code == 429) PlanOutcome.RateLimited
                        else if (!it.isSuccessful) PlanOutcome.Unavailable
                        else if (it.body == null || (it.body?.contentLength() ?: -1) > 262144) PlanOutcome.InvalidResponse
                        else try {
                            val source = it.body!!.source(); source.request(262145)
                            if (source.buffer.size > 262144) PlanOutcome.InvalidResponse
                            else parsePlan(source.readUtf8(), request.tools.map { tool -> tool.id }.toSet())
                        } catch (e: IOException) { networkOutcome(e) }
                        catch (_: Exception) { PlanOutcome.InvalidResponse }
                    }
                    if (continuation.isActive) continuation.resume(outcome)
                }
            })
        }
    }
}

private fun networkOutcome(error: IOException): PlanOutcome =
    if (error is SocketTimeoutException || error is InterruptedIOException) PlanOutcome.TimedOut
    else PlanOutcome.NetworkUnavailable

internal fun parsePlan(response: String, allowed: Set<String>): PlanOutcome = try {
    val root = Json.parseToJsonElement(response).jsonObject
    val message = root.getValue("choices").jsonArray.first().jsonObject.getValue("message").jsonObject
    val calls = message["tool_calls"]?.jsonArray
    val raw = if (calls != null) {
        require(calls.size == 1)
        val function = calls.first().jsonObject.getValue("function").jsonObject
        require(function.getValue("name").jsonPrimitive.content == "plan_queries")
        function.getValue("arguments").jsonPrimitive.content
    } else message.getValue("content").jsonPrimitive.content
    // Only accept a complete, single JSON fence: no surrounding prose or arbitrary extraction.
    val trimmed = raw.trim()
    val jsonText = if (trimmed.startsWith("```")) {
        val match = Regex("(?s)^```(?:json)?[ \\t]*\\r?\\n(.*?)\\r?\\n```$")
            .matchEntire(trimmed) ?: error("Invalid JSON fence")
        match.groupValues[1]
    } else trimmed
    val plan = Json.parseToJsonElement(jsonText).jsonObject
    require(plan.keys.all { it in setOf("intents", "clarification") })
    val items = plan.getValue("intents").jsonArray
    require(items.size <= 4)
    val intents = items.map { item ->
        val obj = item.jsonObject
        require(obj.keys == setOf("toolId", "arguments"))
        val id = obj.getValue("toolId").jsonPrimitive.content
        require(id in allowed)
        PlannedIntent(id, obj.getValue("arguments").jsonObject)
    }
    PlanOutcome.Success(intents.distinct(), plan["clarification"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content })
} catch (_: Exception) { PlanOutcome.InvalidResponse }
