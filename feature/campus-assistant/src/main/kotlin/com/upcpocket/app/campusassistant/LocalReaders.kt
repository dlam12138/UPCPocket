package com.upcpocket.app.campusassistant

import android.content.Context
import com.upcpocket.app.mcp.*
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

class AcademicCalendarReader(context: Context) : ReadOnlyTool {
    private val appContext = context.applicationContext
    private val calendar by lazy {
        appContext.assets.open("academic-calendar-2026-2027.json").bufferedReader().use {
            Json.parseToJsonElement(it.readText()).jsonObject
        }
    }
    override val definition = ToolDefinition("calendar.query", buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("date", buildJsonObject {
                put("type", "string")
                put("format", "date")
                put("description", "上海日期 YYYY-MM-DD，用于查询所在学期、周次与当日事件")
            })
            put("termId", buildJsonObject {
                put("type", "string")
                put("enum", buildJsonArray { TERM_IDS.forEach { add(it) } })
                put("description", "first 第一学期、winter 寒假、second 第二学期、summer_term 夏季小学期、summer 暑假")
            })
            put("keyword", buildJsonObject {
                put("type", "string")
                put("minLength", 1)
                put("maxLength", 80)
                put("description", "事件或备注关键词，如考试周、报到、运动会")
            })
        })
        put("additionalProperties", false)
    }, ToolAccess.PUBLIC, ToolNetworkScope.OFFLINE_LOCAL, 3000)

    override suspend fun execute(arguments: JsonObject): ToolResult<JsonObject> {
        val source = ToolSource("教务处 2026–2027 学年校历", URI("https://jwc.upc.edu.cn/2026/0508/c603a490075/page.htm"),
            "$COVERAGE_START 至 $COVERAGE_END · 本科生、研究生；具体安排以原文为准",
            Instant.now(), null, SourceTime.On(LocalDate.of(2026, 5, 8)), null, CacheState.VERSIONED_ASSET)
        val date = arguments["date"]?.jsonPrimitive?.content?.let {
            runCatching { LocalDate.parse(it) }.getOrNull() ?: return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
        }
        val termId = arguments["termId"]?.jsonPrimitive?.content
        val keyword = arguments["keyword"]?.jsonPrimitive?.content?.trim()
        if ((termId != null && termId !in TERM_IDS) || keyword == "") return ToolResult.Unavailable(ToolError.INVALID_ARGUMENT)
        if (date != null && date !in COVERAGE_START..COVERAGE_END) {
            return ToolResult.Unavailable(ToolError.OUT_OF_COVERAGE, source, RecoveryAction.OPEN_OFFICIAL_SOURCE)
        }
        val root = withContext(Dispatchers.IO) { calendar }
        val terms = root.getValue("terms").jsonArray.map { it.jsonObject }
        val matchingTerms = terms.filter { termId == null || it.string("id") == termId }
        val dateTerm = date?.let { day -> terms.firstOrNull { it.includes(day) } }
        val notesTermId = termId ?: dateTerm?.string("id")
        val events = root.getValue("events").jsonArray.map { it.jsonObject }.filter { event ->
            (termId == null || event.string("termId") == termId) &&
                (date == null || event.includes(date)) &&
                (keyword == null || listOf("title", "shortLabel", "audience", "category").any {
                    event.string(it)?.contains(keyword, ignoreCase = true) == true
                })
        }
        val notes = root.getValue("notes").jsonArray.map { it.jsonObject }.filter { note ->
            (notesTermId == null || note.string("termId") == notesTermId) &&
                (keyword == null || note.string("text")?.contains(keyword, ignoreCase = true) == true)
        }
        return ToolResult.Value(buildJsonObject {
            listOf("version", "academicYear", "publishedAt", "officialUrl", "officialListUrl", "audience", "classSchedule").forEach { key ->
                root[key]?.let { put(key, it) }
            }
            put("coverageStart", COVERAGE_START.toString())
            put("coverageEnd", COVERAGE_END.toString())
            termId?.let { put("termId", it) }
            date?.let { put("date", it.toString()) }
            put("terms", JsonArray(matchingTerms))
            put("events", JsonArray(events))
            put("notes", JsonArray(notes))
            if (dateTerm != null && date != null) {
                put("term", dateTerm)
                val start = LocalDate.parse(dateTerm.getValue("start").jsonPrimitive.content)
                put("week", (ChronoUnit.DAYS.between(start, date) / 7 + 1).toInt())
            }
        }, source)
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.includes(date: LocalDate): Boolean =
        date in LocalDate.parse(getValue("start").jsonPrimitive.content)..LocalDate.parse(getValue("end").jsonPrimitive.content)

    private companion object {
        val TERM_IDS = listOf("first", "winter", "second", "summer_term", "summer")
        val COVERAGE_START: LocalDate = LocalDate.of(2026, 9, 5)
        val COVERAGE_END: LocalDate = LocalDate.of(2027, 8, 28)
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
