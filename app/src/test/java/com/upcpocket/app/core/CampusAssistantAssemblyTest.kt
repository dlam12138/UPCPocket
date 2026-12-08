package com.upcpocket.app.core

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.account.api.*
import com.upcpocket.app.mcp.*
import com.upcpocket.app.plugin.runtime.PluginRuntime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class CampusAssistantAssemblyTest {
    @Test fun closedToolsNeverResolveAccountOrBusinessCapabilities() = runTest {
        val account = object : SchoolAccountReferenceReader {
            override val state: MutableStateFlow<SchoolAccountState> get() = error("Closed tools must not read the account")
            override val accountReference: MutableStateFlow<SchoolAccountReference?> get() = error("Closed tools must not read identity")
        }
        val assembly = CampusAssistantAssembly(ApplicationProvider.getApplicationContext<Application>(), account) {
            error("Closed tools must not resolve business plugins")
        }
        val ids = listOf("classroom.free", "timetable.day", "card.balance", "power.dorm", "library.availability", "library.my_reservations")
        ids.forEach { id ->
            assertEquals(ToolResult.Unavailable(ToolError.ACCESS_DENIED),
                assembly.scheduler.execute(listOf(ToolCall(id, JsonObject(emptyMap())))).single())
        }
    }
}
