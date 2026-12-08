package com.upcpocket.app.campusassistant

import android.content.Context
import com.upcpocket.app.mcp.*
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.*

class AcademicCalendarReader(context: Context) : ReadOnlyTool {
    private val appContext = context.applicationContext
    override val definition = ToolDefinition("calendar.query", buildJsonObject {
        put("type", "object"); put("properties", buildJsonObject { put("date", buildJsonObject { put("type", "string") }) }); put("additionalProperties", false)
    }, ToolAccess.PUBLIC, ToolNetworkScope.OFFLINE_LOCAL, 1000)
    override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> {
        val source = ToolSource("教务处 2026–2027 学年校历", URI("https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm"),
            "本科生、研究生；具体安排以原文为准", Instant.now(), null, SourceTime.On(LocalDate.of(2026, 5, 8)), null, CacheState.VERSIONED_ASSET)
        val date = arguments["date"]?.jsonPrimitive?.content?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT) }
        if (date != null && (date < LocalDate.of(2026, 9, 5) || date > LocalDate.of(2027, 8, 28)))
            return ToolResult.Unavailable(ToolError.OUT_OF_COVERAGE, source, RecoveryAction.OPEN_OFFICIAL_SOURCE)
        val asset = appContext.assets.open("academic-calendar-2026-2027.json").bufferedReader().use { it.readText() }
        val root = Json.parseToJsonElement(asset).jsonObject
        if (date == null) return ToolResult.Value(root, source)
        val events = root.getValue("events").jsonArray.filter { event ->
            val obj = event.jsonObject
            date >= LocalDate.parse(obj.getValue("start").jsonPrimitive.content) && date <= LocalDate.parse(obj.getValue("end").jsonPrimitive.content)
        }
        val term = root.getValue("terms").jsonArray.firstOrNull {
            val item = it.jsonObject
            date >= LocalDate.parse(item.getValue("start").jsonPrimitive.content) &&
                date <= LocalDate.parse(item.getValue("end").jsonPrimitive.content)
        }
        return ToolResult.Value(buildJsonObject {
            listOf("version", "academicYear", "publishedAt", "officialUrl", "audience").forEach { key ->
                root[key]?.let { put(key, it) }
            }
            put("date", date.toString())
            put("events", JsonArray(events))
            if (term != null) {
                put("term", term)
                val start = LocalDate.parse(term.jsonObject.getValue("start").jsonPrimitive.content)
                put("week", (ChronoUnit.DAYS.between(start, date) / 7 + 1).toInt())
            }
        }, source)
    }
}

class LaundryGuideReader : ReadOnlyTool {
    override val definition = ToolDefinition("laundry.status", buildJsonObject {
        put("type", "object"); put("properties", buildJsonObject { }); put("additionalProperties", false)
    }, ToolAccess.PUBLIC, ToolNetworkScope.OFFLINE_LOCAL, 1000)
    override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> = ToolResult.Unavailable(
        ToolError.NOT_INTEGRATED,
        ToolSource("校园地图静态点位", null, "唐岛湾 2、10、12、14、17、18 号公寓及研究生 2 号公寓；位置按楼栋标注，现场情况可能变化", Instant.now(),
            null, SourceTime.On(LocalDate.of(2026, 11, 20)), null, CacheState.VERSIONED_ASSET),
    )
}
