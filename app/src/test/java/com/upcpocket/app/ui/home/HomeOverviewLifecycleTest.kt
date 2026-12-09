package com.upcpocket.app.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.card.CardCacheRead
import com.upcpocket.app.card.CardMonthlySummary
import com.upcpocket.app.card.CardOverviewReader
import com.upcpocket.app.data.ecard.CardBalanceBinding
import com.upcpocket.app.data.ecard.CardBindingAvailability
import com.upcpocket.app.data.ecard.CardBindingStatus
import com.upcpocket.app.data.ecard.DirectCardSnapshot
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.power.PowerSnapshotCacheRead
import com.upcpocket.app.power.PowerHomeReader
import com.upcpocket.app.todo.TodoTaskReader
import com.upcpocket.app.todo.data.TodoTask
import java.time.YearMonth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class HomeOverviewLifecycleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun refreshRequiresPrivateEditionAndStaleKnownSnapshot() {
        val now = 4_000_000L
        assertFalse(shouldRefreshHomeSnapshot(1, now, false))
        assertFalse(shouldRefreshHomeSnapshot(0, now, true))
        assertFalse(shouldRefreshHomeSnapshot(now - 1_800_000L, now, true))
        assertTrue(shouldRefreshHomeSnapshot(now - 1_800_001L, now, true))
    }

    @Test fun activityMemoryRetainsOtherBranchesWhenMonthChanges() {
        val memory = HomeOverviewMemory()
        val card = Any()
        val power = Any()
        val month = YearMonth.of(2026, 1)
        val holder = memory.obtain(card, power, null, month, HomeOverviewState(hasPower = true))
        val snapshot = PowerSnapshot("test-building", "test-room", "3", 1)
        holder.state = holder.state.copy(powerSnapshot = snapshot, monthlySummary = HomeMonthlySummary(1, 1), monthlyLoaded = true)
        val restored = memory.obtain(card, power, null, month.plusMonths(1), HomeOverviewState())
        assertEquals(snapshot, restored.state.powerSnapshot)
        assertEquals(null, restored.state.monthlySummary)
        assertFalse(restored.state.monthlyLoaded)
    }

    @Test fun suspendedPowerReadDoesNotEraseConcurrentAccountUpdates() {
        val owner = CardBalanceBinding(SchoolAccountId("test-account"), "2026000000", AccountGeneration(1))
        val status = CardBindingStatus(CardBindingAvailability.READY, owner)
        val balance = DirectCardSnapshot(owner.accountId.value, owner.studentId, 1, 100, 0, 1)
        val monthly = CardMonthlySummary(200, 1, 0, 0)
        val power = PowerSnapshot("test-building", "test-room", "3", 1)
        val gate = CompletableDeferred<PowerSnapshotCacheRead>()
        val powerFlow = MutableStateFlow<PowerSnapshot?>(null)
        val card = object : CardOverviewReader {
            override val bindingStatus = MutableStateFlow(status)
            override val snapshot = MutableStateFlow<DirectCardSnapshot?>(null)
            override fun bindingStatus() = status
            override fun observeMonthlySummaryRead(month: YearMonth) = MutableStateFlow<CardCacheRead<CardMonthlySummary?>>(CardCacheRead.Ready(monthly))
            override suspend fun cached(): DirectCardSnapshot? = null
        }
        val powerReader = object : PowerHomeReader {
            override val snapshot = powerFlow
            override suspend fun cachedRead() = gate.await()
        }
        val todoFlow = MutableStateFlow<List<TodoTask>>(emptyList())
        val todoReader = object : TodoTaskReader { override val tasks = todoFlow }
        val todo = TodoTask("example", "合成待办", false, 1, 1, null, null, null, 1)
        lateinit var observed: HomeOverviewState
        rule.setContent { observed = rememberHomeOverviewState(card, powerReader, todoReader, YearMonth.of(2026, 1)) }
        rule.runOnIdle { card.snapshot.value = balance; powerFlow.value = power; todoFlow.value = listOf(todo) }
        rule.waitUntil(5000) { observed.balanceSnapshot == balance && observed.powerSnapshot == power && observed.monthlySummary != null && observed.todoTasks == listOf(todo) }
        rule.runOnIdle { gate.complete(PowerSnapshotCacheRead.Ready(power)) }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(balance, observed.balanceSnapshot)
            assertEquals(200L, observed.monthlySummary?.expenseFen)
            assertEquals(power, observed.powerSnapshot)
            assertEquals(listOf(todo), observed.todoTasks)
        }
    }
}
