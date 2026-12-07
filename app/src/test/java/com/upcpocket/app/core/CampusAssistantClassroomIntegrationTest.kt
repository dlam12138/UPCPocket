package com.upcpocket.app.core

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.account.api.*
import com.upcpocket.app.classroom.ClassroomCapabilities
import com.upcpocket.app.data.classroom.*
import com.upcpocket.app.mcp.*
import com.upcpocket.app.plugin.api.*
import com.upcpocket.app.plugin.runtime.PluginRuntime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class CampusAssistantClassroomIntegrationTest {
    @Test fun publicQueryFiltersWingDespiteAccountStateChange() = runTest {
        val account = object : SchoolAccountReferenceReader {
            override val state = MutableStateFlow(SchoolAccountState(status = SchoolAccountStatus.LOADING))
            override val accountReference = MutableStateFlow<SchoolAccountReference?>(null)
        }
        val started = CompletableDeferred<FreeClassroomQuery>()
        val finish = CompletableDeferred<Unit>()
        fun room(name: String) = FreeClassroomRoom(name, name, "卓越教学楼", "古镇口", 60, true)
        val reader = FreeClassroomRepository { query ->
            started.complete(query)
            finish.await()
            FreeClassroomResult(query, listOf("卓越教学楼"), listOf(room("卓越A101"), room("卓越B328")), Instant.parse("2026-12-07T00:00:00Z"))
        }
        val runtime = PluginRuntime()
        val descriptor = PluginDescriptor(PluginId.parse("classroom"), "1.0.0", capabilities = setOf(ClassroomCapabilities.free.id))
        runtime.register(descriptor) {
            object : Plugin {
                override val descriptor = descriptor
                override fun capabilities() = listOf(PluginCapability(ClassroomCapabilities.free, reader))
            }
        }
        val active = runtime.start().plugins
        val assembly = CampusAssistantAssembly(ApplicationProvider.getApplicationContext<Application>(), account) { active }
        val tomorrow = LocalDate.now(ZoneId.of("Asia/Shanghai")).plusDays(1)
        val call = ToolCall("classroom.free", buildJsonObject {
            put("campus", "GZK"); put("date", tomorrow.toString()); put("building", "卓越b")
            put("periods", buildJsonArray { (1..4).forEach { add(it) } })
        })
        val pending = async { assembly.scheduler.execute(listOf(call)).single() }
        runCurrent()
        val query = started.await()
        assertEquals(FreeClassroomCampus.GUZHENKOU, query.campus)
        assertEquals(tomorrow, query.date)
        assertEquals(setOf(1, 2, 3, 4), query.periods)
        account.state.value = SchoolAccountState(status = SchoolAccountStatus.SAVED_UNVERIFIED, generation = AccountGeneration(1))
        account.accountReference.value = SchoolAccountReference(SchoolAccountId("test-account"), AccountGeneration(1))
        finish.complete(Unit)
        val result = pending.await()
        assertTrue("public query should complete despite account emission", result is ToolResult.Value<*>)
        val data = (result as ToolResult.Value<*>).data.toString()
        assertTrue(data.contains("卓越B328"))
        assertFalse(data.contains("卓越A101"))
    }
}
