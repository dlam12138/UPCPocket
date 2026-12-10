package com.upcpocket.app.core

import android.content.Context
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.campusassistant.*
import com.upcpocket.app.directory.DirectoryCapabilities
import com.upcpocket.app.mcp.*
import com.upcpocket.app.plugin.runtime.ActivePlugins
import java.net.URI
import java.time.Instant
import kotlinx.serialization.json.*

/** Public builds expose local references; school interfaces have been closed-sourced. */
@Suppress("UNUSED_PARAMETER")
internal class CampusAssistantAssembly(
    context: Context,
    account: SchoolAccountReferenceReader,
    private val active: () -> ActivePlugins,
) {
    val meterDirectory: CampusMeterDirectory? = null
    val libraryDirectory: CampusLibraryDirectory? = null
    fun confirmMeter(selection: CampusMeterSelection) = Unit
    fun clearMeter() = Unit
    fun resetMeter() = Unit

    private fun schema() = buildJsonObject {
        put("type", "object"); put("properties", buildJsonObject {}); put("additionalProperties", false)
    }
    private fun closed(id: String) = object : ReadOnlyTool {
        // No identity, meter, authentication or network capability is resolved for a closed tool.
        override val definition = ToolDefinition(id, schema(), ToolAccess.PUBLIC, ToolNetworkScope.OFFLINE_LOCAL, 1000)
        override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> =
            ToolResult.Unavailable(ToolError.ACCESS_DENIED)
    }
    val registry = ToolRegistry(listOf(
        AcademicCalendarReader(context), LaundryGuideReader(),
        object : ReadOnlyTool {
            override val definition = ToolDefinition("directory.search", buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject { put("office", buildJsonObject {
                    put("type", "string"); put("minLength", 1); put("maxLength", 100)
                }) })
                put("required", buildJsonArray { add("office") }); put("additionalProperties", false)
            }, ToolAccess.PUBLIC, ToolNetworkScope.OFFLINE_LOCAL, 8000, mapOf("office" to InputField.OFFICE))
            override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> {
                val reader = active().capability(DirectoryCapabilities.publicReader)
                    ?: return ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE)
                val rows = reader.search(arguments.getValue("office").jsonPrimitive.content, null)
                val source = ToolSource("学校公开通讯录", URI("https://www.upc.edu.cn/"), "公开办公信息",
                    Instant.now(), null, null, null, CacheState.VERSIONED_ASSET)
                if (rows.isEmpty()) return ToolResult.Empty(source)
                return ToolResult.Value(buildJsonObject { put("办公信息", buildJsonArray {
                    rows.forEach { row -> add(buildJsonObject {
                        put("单位", row.unit); put("办公室", row.office.orEmpty())
                        put("电话", JsonArray(row.phones.map(::JsonPrimitive))); put("地址", row.address)
                    }) }
                }) }, source)
            }
        },
        closed("classroom.free"), closed("timetable.day"), closed("card.balance"), closed("power.dorm"),
        closed("library.availability"), closed("library.my_reservations"), closed("grades.read"),
    ) + curriculumTools(active))
    val scheduler = ToolScheduler(registry, object : AccessGuard {
        override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
        override suspend fun isCurrent(proof: Any) = true
    }, totalTimeoutMs = 25_000)
}
