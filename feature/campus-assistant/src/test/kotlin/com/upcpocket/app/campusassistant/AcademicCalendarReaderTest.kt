package com.upcpocket.app.campusassistant

import com.upcpocket.app.mcp.ToolError
import com.upcpocket.app.mcp.ToolResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class AcademicCalendarReaderTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val reader get() = AcademicCalendarReader(context)
    private fun args(date: String) = buildJsonObject { put("date", date) }

    @Test fun `dates map to official sunday based phase and week`() = runTest {
        val examples = listOf(
            Triple("2026-09-06", "first", 1), Triple("2026-12-08", "first", 14),
            Triple("2027-01-10", "first", 19), Triple("2027-01-17", "winter", 1),
            Triple("2027-02-21", "second", 1), Triple("2027-05-14", "second", 12),
            Triple("2027-06-27", "summer_term", 1), Triple("2027-07-18", "summer", 1),
        )
        for ((date, term, week) in examples) {
            val result = reader.execute(args(date)) as ToolResult.Value<JsonObject>
            assertEquals(term, result.data.getValue("term").jsonObject.getValue("id").jsonPrimitive.content)
            assertEquals(week, result.data.getValue("week").jsonPrimitive.int)
        }
        val registration = reader.execute(args("2026-09-05")) as ToolResult.Value<JsonObject>
        assertTrue(registration.data.getValue("events").jsonArray.any { it.jsonObject.getValue("category").jsonPrimitive.content == "registration" })
        assertFalse(registration.data.containsKey("week"))
        val outside = reader.execute(args("2026-09-04")) as ToolResult.Unavailable
        assertEquals(ToolError.OUT_OF_COVERAGE, outside.error)
    }

    @Test fun `asset contains official phases events notes and all twelve periods`() = runTest {
        val root = (reader.execute(buildJsonObject { }) as ToolResult.Value<JsonObject>).data
        assertEquals("2026-05-08", root.getValue("publishedAt").jsonPrimitive.content)
        assertEquals("2026-09-05", root.getValue("coverageStart").jsonPrimitive.content)
        assertEquals("2027-08-28", root.getValue("coverageEnd").jsonPrimitive.content)
        assertEquals("https://jwc.upc.edu.cn/603/list.htm", root.getValue("officialListUrl").jsonPrimitive.content)
        val terms = root.getValue("terms").jsonArray
        assertEquals(listOf(19, 5, 18, 3, 6), terms.map { it.jsonObject.getValue("weeks").jsonPrimitive.int })
        val events = root.getValue("events").jsonArray.map { it.jsonObject }
        assertTrue(events.any { it.getValue("start").jsonPrimitive.content == "2027-05-14" && it.getValue("suspendClasses").jsonPrimitive.boolean })
        assertTrue(events.any { it.getValue("start").jsonPrimitive.content == "2027-01-10" && it.getValue("category").jsonPrimitive.content == "exam" })
        assertEquals(12, root.getValue("classSchedule").jsonArray.size)
        assertEquals(8, root.getValue("notes").jsonArray.size)
        assertTrue(events.filter { it.getValue("category").jsonPrimitive.content == "holiday" }.all { it.getValue("start") == it.getValue("end") })
    }

    @Test fun `term and keyword filter events and notes while preserving schedule`() = runTest {
        val result = reader.execute(buildJsonObject {
            put("termId", "second")
            put("keyword", " 考试 ")
        }) as ToolResult.Value<JsonObject>
        val data = result.data
        assertEquals("second", data.getValue("terms").jsonArray.single().jsonObject.getValue("id").jsonPrimitive.content)
        assertEquals("第二学期考试周", data.getValue("events").jsonArray.single().jsonObject.getValue("title").jsonPrimitive.content)
        assertTrue(data.getValue("notes").jsonArray.single().jsonObject.getValue("text").jsonPrimitive.content.contains("第18周"))
        assertEquals(12, data.getValue("classSchedule").jsonArray.size)
        val invalid = reader.execute(buildJsonObject { put("termId", "unknown") }) as ToolResult.Unavailable
        assertEquals(ToolError.INVALID_ARGUMENT, invalid.error)
    }
}
