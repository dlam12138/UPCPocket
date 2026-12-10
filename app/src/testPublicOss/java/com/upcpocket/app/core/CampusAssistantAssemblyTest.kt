package com.upcpocket.app.core

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.account.api.*
import com.upcpocket.app.curriculum.*
import com.upcpocket.app.mcp.*
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.runtime.PluginRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class CampusAssistantAssemblyTest {
    private val unreadAccount = object : SchoolAccountReferenceReader {
        override val state: MutableStateFlow<SchoolAccountState> get() = error("Public tools must not read the account")
        override val accountReference: MutableStateFlow<SchoolAccountReference?> get() = error("Public tools must not read identity")
    }

    @Test fun closedToolsNeverResolveAccountOrBusinessCapabilities() = runTest {
        val assembly = CampusAssistantAssembly(ApplicationProvider.getApplicationContext<Application>(), unreadAccount) {
            error("Closed tools must not resolve business plugins")
        }
        val ids = listOf("classroom.free", "timetable.day", "card.balance", "power.dorm", "library.availability", "library.my_reservations", "grades.read")
        ids.forEach { id ->
            assertEquals(ToolResult.Unavailable(ToolError.ACCESS_DENIED),
                assembly.scheduler.execute(listOf(ToolCall(id, JsonObject(emptyMap())))).single())
        }
    }

    @Test fun curriculumToolsResolveOnlyPublicCapabilityAndReturnCompleteBoundedRows() = runTest {
        val major = CurriculumPublicMajor(
            "2024", "demo", "示例学院", "2024-demo-abcdef12", "示例专业", "TEST1", "本科",
            "120", "verified", "complete", 100,
        )
        val reader = object : CurriculumPublicReader {
            override suspend fun search(query: String, cohort: String?): CurriculumPublicSearch {
                assertEquals("示例", query)
                assertEquals("2024", cohort)
                return CurriculumPublicSearch(listOf(major), 1, "2026-01-01")
            }

            override suspend fun plan(majorId: String, filter: CurriculumPlanFilter): CurriculumPublicPlan {
                assertEquals(major.majorId, majorId)
                assertEquals(CurriculumPlanFilter(semester = "大二上", requiredOnly = true), filter)
                val overview = CurriculumPublicOverview(
                    major.cohort, major.collegeName, major.majorId, major.majorName, major.graduationMinCredits,
                    "130", major.verificationStatus, null, "complete", "示例说明", emptyList(), emptyList(),
                    emptyList(), emptyList(), "示例来源", null, "2026-01-01",
                )
                val courses = List(100) { number ->
                    CurriculumPublicCourse(
                        "TEST$number", "示例课程$number", "2", listOf("3"), null, true, false, false,
                        "示例课程组", "示例类别", emptyList(), "示例课程说明".repeat(40), false,
                    )
                }
                return CurriculumPublicPlan(overview, courses, courses.size)
            }
        }
        val pluginDescriptor = PluginDescriptor(
            PluginId.parse("curriculum"), "1.0.0", capabilities = setOf(CurriculumCapabilities.query.id),
        )
        val runtime = PluginRuntime().register(pluginDescriptor) {
            object : Plugin {
                override val descriptor = pluginDescriptor
                override fun capabilities() = listOf(PluginCapability(CurriculumCapabilities.query, reader))
            }
        }.start()
        val assembly = CampusAssistantAssembly(ApplicationProvider.getApplicationContext<Application>(), unreadAccount) { runtime.plugins }
        val definitions = assembly.registry.definitions.filter { it.id.startsWith("curriculum.") }
        assertEquals(2, definitions.size)
        assertTrue(definitions.all { it.access == ToolAccess.PUBLIC && it.networkScope == ToolNetworkScope.OFFLINE_LOCAL })
        val calls = listOf(
            ToolCall("curriculum.search", buildJsonObject { put("query", "示例"); put("cohort", "2024") }),
            ToolCall("curriculum.plan", buildJsonObject {
                put("majorId", major.majorId); put("semester", "大二上"); put("requiredOnly", true)
            }),
            ToolCall("curriculum.plan", buildJsonObject { put("majorId", major.majorId); put("extra", "unexpected") }),
        )
        val (search, plan, invalid) = assembly.scheduler.execute(calls)
        val match = (search as ToolResult.Value<JsonObject>).data.getValue("matches").jsonArray.single().jsonObject
        assertEquals(major.majorId, match.getValue("majorId").jsonPrimitive.content)
        val data = (plan as ToolResult.Value<JsonObject>).data
        val rows = data.getValue("courses").jsonArray
        assertEquals(100, data.getValue("totalMatched").jsonPrimitive.int)
        assertEquals(rows.size, data.getValue("returnedCount").jsonPrimitive.int)
        assertTrue(rows.size in 1..<100)
        assertTrue(data.getValue("truncated").jsonPrimitive.boolean)
        assertTrue(data.toString().toByteArray().size <= 16_000)
        assertEquals("TEST0", rows.first().jsonObject.getValue("courseCode").jsonPrimitive.content)
        assertEquals(ToolResult.Unavailable(ToolError.INVALID_ARGUMENT), invalid)
    }

    @Test fun calendarIsPublicAndWorksWithoutPluginOrAccountLookup() = runBlocking {
        val assembly = CampusAssistantAssembly(ApplicationProvider.getApplicationContext<Application>(), unreadAccount) {
            error("Calendar must not resolve business plugins")
        }
        val result = assembly.scheduler.execute(listOf(ToolCall("calendar.query", buildJsonObject {
            put("termId", "second")
            put("keyword", "运动会")
        }))).single() as ToolResult.Value<JsonObject>
        assertEquals(1, result.data.getValue("terms").jsonArray.size)
        assertEquals(1, result.data.getValue("events").jsonArray.size)
        assertEquals(12, result.data.getValue("classSchedule").jsonArray.size)
    }
}
