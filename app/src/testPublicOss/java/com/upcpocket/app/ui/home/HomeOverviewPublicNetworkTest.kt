package com.upcpocket.app.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.power.PowerHomeReader
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h900dp", application = Application::class)
class HomeOverviewPublicNetworkTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun visiblePublicOverviewReadsStaleLocalCachesWithoutStartingRefresh() {
        val owner = CardBalanceBinding(SchoolAccountId("synthetic-account"), "2026000000", AccountGeneration(1))
        val status = CardBindingStatus(CardBindingAvailability.READY, owner)
        val fetchedAt = System.currentTimeMillis() - 60 * 60 * 1000L
        val balance = DirectCardSnapshot(owner.accountId.value, owner.studentId, 1, 123, 0, fetchedAt)
        val power = PowerSnapshot("synthetic-building", "synthetic-room", "3", fetchedAt)
        val localReads = AtomicInteger()
        val refreshCalls = AtomicInteger()
        val card = object : CardOverviewReader {
            override val bindingStatus = MutableStateFlow(status)
            override val snapshot = MutableStateFlow<DirectCardSnapshot?>(balance)
            override fun bindingStatus() = status
            override fun observeMonthlySummaryRead(month: YearMonth) =
                MutableStateFlow<CardCacheRead<CardMonthlySummary?>>(CardCacheRead.Ready(null))
            override suspend fun cached(): DirectCardSnapshot? = balance
            override suspend fun cachedRead(): CardCacheRead<DirectCardSnapshot?> {
                localReads.incrementAndGet()
                return CardCacheRead.Ready(balance)
            }
            override suspend fun refreshHomeIfCurrent(binding: CardBalanceBinding, snapshot: DirectCardSnapshot) {
                refreshCalls.incrementAndGet()
            }
        }
        val powerReader = object : PowerHomeReader {
            override val snapshot = MutableStateFlow<PowerSnapshot?>(power)
            override suspend fun cachedRead(): PowerSnapshotCacheRead {
                localReads.incrementAndGet()
                return PowerSnapshotCacheRead.Ready(power)
            }
            override suspend fun refreshHomeIfCurrent(snapshot: PowerSnapshot) {
                refreshCalls.incrementAndGet()
            }
        }
        rule.setContent {
            MaterialTheme {
                val state = rememberHomeOverviewState(card, powerReader, null, YearMonth.of(2026, 1))
                HomeCampusOverview(state = state, today = LocalDate.of(2026, 1, 1),
                    preferredCampus = PreferredCampus.ALL, masked = false,
                    onMaskToggle = {}, onOpenBalance = {}, onOpenPower = {}, onOpenGuzhenkouPower = {}, onOpenTodo = {})
            }
        }
        rule.waitUntil(5000) { localReads.get() >= 2 }
        rule.waitForIdle()
        rule.onNodeWithTag("home_overview_value_balance", useUnmergedTree = true).assertTextEquals("¥ 1.23")
        rule.onNodeWithTag("home_overview_value_power", useUnmergedTree = true).assertTextEquals("3 度")
        assertTrue(localReads.get() >= 2)
        assertEquals(0, refreshCalls.get())
    }
}
