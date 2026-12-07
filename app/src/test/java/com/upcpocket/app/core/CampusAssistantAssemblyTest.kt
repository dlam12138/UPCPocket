package com.upcpocket.app.core

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.account.api.SchoolAccountReference
import com.upcpocket.app.account.api.SchoolAccountReferenceReader
import com.upcpocket.app.account.api.SchoolAccountState
import com.upcpocket.app.account.api.SchoolAccountStatus
import com.upcpocket.app.campusassistant.CampusMeterSelection
import com.upcpocket.app.card.CardCapabilities
import com.upcpocket.app.card.CurrentCardBalanceReader
import com.upcpocket.app.card.CurrentCardBalanceResult
import com.upcpocket.app.power.DormMeter
import com.upcpocket.app.power.DormMeterReader
import com.upcpocket.app.power.DormMeterResult
import com.upcpocket.app.power.PowerCapabilities
import com.upcpocket.app.data.power.*
import com.upcpocket.app.mcp.InputField
import com.upcpocket.app.mcp.RecoveryAction
import com.upcpocket.app.mcp.ToolCall
import com.upcpocket.app.mcp.ToolError
import com.upcpocket.app.mcp.ToolResult
import com.upcpocket.app.plugin.api.Plugin
import com.upcpocket.app.plugin.api.PluginCapability
import com.upcpocket.app.plugin.api.PluginDescriptor
import com.upcpocket.app.plugin.api.PluginId
import com.upcpocket.app.plugin.runtime.PluginRuntime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class CampusAssistantAssemblyTest {
    @Test fun classroomBuildingAliasesIncludeOnlyMatchingWing() {
        fun room(name: String, building: String) = com.upcpocket.app.data.classroom.FreeClassroomRoom(
            name, name, building, "GZK", null, true,
        )
        val b = room("卓越 B328", "卓越教学楼")
        val a = room("卓越 A101", "卓越教学楼")
        assertEquals(true, classroomBuildingMatches(b, "卓越ｂ"))
        assertEquals(false, classroomBuildingMatches(a, "卓越B"))
        assertEquals(true, classroomBuildingMatches(a, "卓越楼"))
        assertEquals(true, classroomBuildingMatches(room("南教101", "南教学楼"), "南教"))
    }
    private class Account : SchoolAccountReferenceReader {
        override val state = MutableStateFlow(SchoolAccountState(
            status = SchoolAccountStatus.SAVED_UNVERIFIED, generation = AccountGeneration(1),
        ))
        override val accountReference = MutableStateFlow<SchoolAccountReference?>(
            SchoolAccountReference(SchoolAccountId("fixture-account"), AccountGeneration(1)),
        )
    }

    private fun assembly(account: Account, reader: CurrentCardBalanceReader? = null, meterReader: DormMeterReader? = null): CampusAssistantAssembly {
        val runtime = PluginRuntime()
        if (reader != null) {
            val pluginDescriptor = PluginDescriptor(PluginId.parse("card"), "1.0.0", capabilities = setOf(CardCapabilities.currentBalanceReader.id))
            runtime.register(pluginDescriptor) {
                object : Plugin {
                    override val descriptor = pluginDescriptor
                    override fun capabilities() = listOf(PluginCapability(CardCapabilities.currentBalanceReader, reader))
                }
            }
        }
        if (meterReader != null) {
            val powerDescriptor = PluginDescriptor(PluginId.parse("power"), "1.0.0", capabilities = setOf(PowerCapabilities.dormMeter.id))
            runtime.register(powerDescriptor) {
                object : Plugin {
                    override val descriptor = powerDescriptor
                    override fun capabilities() = listOf(PluginCapability(PowerCapabilities.dormMeter, meterReader))
                }
            }
        }
        val active = runtime.start().plugins
        return CampusAssistantAssembly(ApplicationProvider.getApplicationContext<Application>(), account) { active }
    }

    private val empty = JsonObject(emptyMap())
    private val card = ToolCall("card.balance", empty)

    @Test
    fun `blocked account and missing plugin return distinct failures`() = runTest {
        val account = Account()
        val subject = assembly(account)
        assertEquals(ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE), subject.scheduler.execute(listOf(card)).single())
        account.state.value = account.state.value.copy(cleanupRequired = true)
        assertEquals(ToolResult.Unavailable(ToolError.AUTH_REQUIRED, recovery = RecoveryAction.OPEN_SCHOOL_ACCOUNT),
            subject.scheduler.execute(listOf(card)).single())
        val otherIdentity = ToolCall("card.balance", JsonObject(mapOf("studentId" to JsonPrimitive("synthetic"))))
        assertEquals(ToolResult.Unavailable(ToolError.INVALID_ARGUMENT), subject.scheduler.execute(listOf(otherIdentity)).single())
    }

    @Test
    fun `account change while reading rejects delayed result`() = runTest {
        val account = Account()
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val subject = assembly(account, CurrentCardBalanceReader {
            started.complete(Unit)
            finish.await()
            CurrentCardBalanceResult.Balance(1234, 0, 1)
        })
        val result = async { subject.scheduler.execute(listOf(card)).single() }
        runCurrent()
        started.await()
        account.state.value = account.state.value.copy(cleanupRequired = true)
        finish.complete(Unit)
        assertEquals(ToolResult.Unavailable(ToolError.CONTEXT_CHANGED), result.await())
    }

    @Test
    fun `meter must be confirmed and model cannot supply a target`() = runTest {
        val subject = assembly(Account())
        val call = ToolCall("power.dorm", empty)
        assertEquals(ToolResult.NeedInput(setOf(InputField.METER)), subject.scheduler.execute(listOf(call)).single())
        val supplied = ToolCall("power.dorm", JsonObject(mapOf("room" to JsonPrimitive("synthetic"))))
        assertEquals(ToolResult.Unavailable(ToolError.INVALID_ARGUMENT), subject.scheduler.execute(listOf(supplied)).single())
        subject.confirmMeter(CampusMeterSelection("TDW", "synthetic building", "synthetic room", ""))
        assertEquals(ToolResult.Unavailable(ToolError.PLUGIN_UNAVAILABLE), subject.scheduler.execute(listOf(call)).single())
    }
    @Test
    fun `clearing and reselecting a meter rejects an earlier in flight reading`() = runTest {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val reader = object : DormMeterReader {
            override suspend fun read(meter: DormMeter): DormMeterResult {
                started.complete(Unit); finish.await()
                return DormMeterResult.Reading(PowerSnapshot("08号楼", "101", "8", 100))
            }
            override suspend fun cachedRead(meter: DormMeter): PowerSnapshot? = null
            override suspend fun tangdaowanBuildings(kind: TangdaowanMeterKind) = emptyList<String>()
            override suspend fun guzhenkouBuildings() = emptyList<GuzhenkouElectricityProtocol.Building>()
            override suspend fun guzhenkouFloors(buildingId: String) = emptyList<GuzhenkouElectricityProtocol.Floor>()
            override suspend fun guzhenkouRooms(buildingId: String, floor: String) = emptyList<GuzhenkouElectricityProtocol.Room>()
        }
        val subject = assembly(Account(), meterReader = reader)
        val chosen = CampusMeterSelection("TDW", "08号楼", "101", "")
        subject.confirmMeter(chosen)
        val result = async { subject.scheduler.execute(listOf(ToolCall("power.dorm", empty))).single() }
        runCurrent(); started.await()
        subject.clearMeter()
        subject.confirmMeter(chosen)
        finish.complete(Unit)
        assertEquals(ToolResult.Unavailable(ToolError.CONTEXT_CHANGED), result.await())
    }

}
