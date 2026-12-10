package com.upcpocket.app.core

import com.upcpocket.app.curriculum.CurriculumCapabilities
import com.upcpocket.app.curriculum.CurriculumPlanFilter
import com.upcpocket.app.mcp.CacheState
import com.upcpocket.app.mcp.ReadOnlyTool
import com.upcpocket.app.mcp.ToolAccess
import com.upcpocket.app.mcp.ToolDefinition
import com.upcpocket.app.mcp.ToolError
import com.upcpocket.app.mcp.ToolNetworkScope
import com.upcpocket.app.mcp.ToolResult
import com.upcpocket.app.mcp.ToolSource
import com.upcpocket.app.plugin.runtime.ActivePlugins
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.URI
import java.time.Instant

internal fun curriculumTools(active: () -> ActivePlugins): List<ReadOnlyTool> = listOf(
    object : ReadOnlyTool {
        override val definition = curriculumDefinition("curriculum.search", "query") {
            put("query", textProperty(80, "专业名、学院名或专业代码关键词"))
            put("cohort", textProperty(4, "入学年级，如 2023、2024、2025 或 2026", min = 4))
        }

        override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> {
            val query = arguments.text("query")?.takeIf(String::isNotEmpty)
                ?: return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
            val cohort = arguments.text("cohort")
            if (cohort != null && !cohort.matches(COHORT)) return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
            val reader = active().capability(CurriculumCapabilities.query)
                ?: return ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
            val result = try {
                reader.search(query, cohort)
            } catch (_: IOException) {
                return ToolResult.Unavailable(ToolError.RESPONSE_INVALID)
            }
            val source = curriculumSource("学校公开培养方案", null, "随包培养方案目录")
            if (result.matches.isEmpty()) return ToolResult.Empty(source)
            val data = boundedRows(
                metadata = buildJsonObject { put("checkedOn", result.checkedOn) },
                rowKey = "matches",
                rows = result.matches.map { Json.encodeToJsonElement(it) },
                totalMatched = result.totalMatched,
            ) ?: return ToolResult.Unavailable(ToolError.RESPONSE_INVALID, source)
            return ToolResult.Value(data, source)
        }
    },
    object : ReadOnlyTool {
        override val definition = curriculumDefinition("curriculum.plan", "majorId") {
            put("majorId", textProperty(80, "由 curriculum.search 返回的专业标识"))
            put("cohort", textProperty(4, "入学年级，如 2023、2024、2025 或 2026", min = 4))
            put("semester", textProperty(32, "指定学期，如 3、第3学期、大二上；夏季学期可用 S1 等代码"))
            put("requiredOnly", buildJsonObject {
                put("type", "boolean")
                put("description", "为 true 时只查必修，省略或为 false 时查询所有课程性质")
            })
            put("direction", textProperty(80, "专业方向代码或完整名称"))
            put("courseQuery", textProperty(80, "课程名称或课程代码关键词"))
        }

        override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> {
            val majorId = arguments.text("majorId")?.takeIf(String::isNotEmpty)
                ?: return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
            val cohort = arguments.text("cohort")
            val semester = arguments.text("semester")
            val direction = arguments.text("direction")
            val courseQuery = arguments.text("courseQuery")
            if ((cohort != null && !cohort.matches(COHORT)) ||
                (semester != null && !CurriculumPlanFilter.supportsSemester(semester)) ||
                direction == "" || courseQuery == ""
            ) return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
            val reader = active().capability(CurriculumCapabilities.query)
                ?: return ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
            val filter = CurriculumPlanFilter(
                cohort, semester, arguments["requiredOnly"]?.jsonPrimitive?.booleanOrNull == true,
                direction, courseQuery,
            )
            val plan = try {
                reader.plan(majorId, filter)
            } catch (_: IOException) {
                return ToolResult.Unavailable(ToolError.RESPONSE_INVALID)
            } ?: return ToolResult.Empty(curriculumSource("学校公开培养方案", null, "随包培养方案目录"))
            val overview = plan.overview
            val source = curriculumSource(
                overview.sourceTitle ?: "学校公开培养方案", overview.officialUrl, "${overview.cohort} 级学校公开培养方案",
            )
            val data = boundedRows(
                metadata = Json.encodeToJsonElement(overview).jsonObject,
                rowKey = "courses",
                rows = plan.courses.map { Json.encodeToJsonElement(it) },
                totalMatched = plan.totalMatched,
            ) ?: return ToolResult.Unavailable(ToolError.RESPONSE_INVALID, source)
            return ToolResult.Value(data, source)
        }
    },
)

private val COHORT = Regex("[0-9]{4}")
private const val MAX_CURRICULUM_RESULT_BYTES = 16_000

private fun JsonObject.text(field: String): String? = this[field]?.jsonPrimitive?.contentOrNull?.trim()

private fun textProperty(max: Int, description: String, min: Int = 1) = buildJsonObject {
    put("type", "string")
    put("minLength", min)
    put("maxLength", max)
    put("description", description)
}

private fun curriculumDefinition(
    id: String,
    required: String,
    properties: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
) = ToolDefinition(id, buildJsonObject {
    put("type", "object")
    put("properties", buildJsonObject(properties))
    put("required", buildJsonArray { add(required) })
    put("additionalProperties", false)
}, ToolAccess.PUBLIC, ToolNetworkScope.OFFLINE_LOCAL, 8000)

private fun curriculumSource(title: String, link: String?, coverage: String) = ToolSource(
    title, link?.let { runCatching { URI(it) }.getOrNull() }, coverage,
    Instant.now(), null, null, null, CacheState.VERSIONED_ASSET,
)

/** Keep complete rows and reserve enough bytes for the final count and truncation flag. */
private fun boundedRows(
    metadata: JsonObject,
    rowKey: String,
    rows: List<JsonElement>,
    totalMatched: Int,
): JsonObject? {
    fun payload(included: List<JsonElement>, returnedCount: Int, truncated: Boolean) = buildJsonObject {
        metadata.forEach { (name, value) -> put(name, value) }
        put(rowKey, JsonArray(included))
        put("totalMatched", totalMatched)
        put("returnedCount", returnedCount)
        put("truncated", truncated)
    }
    var remaining = MAX_CURRICULUM_RESULT_BYTES -
        payload(emptyList(), totalMatched, false).toString().toByteArray().size
    if (remaining < 0) return null
    val included = mutableListOf<JsonElement>()
    for (row in rows) {
        val bytes = row.toString().toByteArray().size + if (included.isEmpty()) 0 else 1
        if (bytes > remaining) break
        included.add(row)
        remaining -= bytes
    }
    return payload(included, included.size, included.size < totalMatched)
}
