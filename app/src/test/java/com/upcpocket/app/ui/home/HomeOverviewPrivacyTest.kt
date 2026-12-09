package com.upcpocket.app.ui.home

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.card.CardCacheRead
import com.upcpocket.app.card.CardMonthlySummary
import com.upcpocket.app.data.ecard.CardBalanceBinding
import com.upcpocket.app.data.ecard.CardBindingAvailability
import com.upcpocket.app.data.ecard.CardBindingStatus
import com.upcpocket.app.data.ecard.DirectCardSnapshot
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.data.power.PowerSnapshotCacheRead
import com.upcpocket.app.todo.data.TodoTask
import com.upcpocket.app.ui.components.CampusBackFocus
import com.upcpocket.app.ui.theme.UpcPocketTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp", application = Application::class)
class HomeOverviewPrivacyTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun powerEmptyStateDistinguishesMissingTargetAndConfiguredTarget() {
        var configured by mutableStateOf(false)
        rule.setContent {
            UpcPocketTheme {
                HomeCampusOverview(
                    state = HomeOverviewState(hasPower = true, powerCacheReadState = HomePowerCacheReadState.NO_FILE, powerHasTarget = configured),
                    today = LocalDate.of(2026, 1, 1), preferredCampus = PreferredCampus.ALL, masked = false,
                    onMaskToggle = {}, onOpenBalance = {}, onOpenPower = {}, onOpenGuzhenkouPower = {}, onOpenTodo = {},
                )
            }
        }
        rule.onNodeWithText("去设置寝室").assertExists()
        rule.runOnIdle { configured = true }
        rule.onNodeWithText("暂无电量缓存").assertExists()
    }

    @Test
    fun maskedValuesAreAbsentFromAccessibilityUntilTheEyeIsOpened() {
        val owner = binding(generation = 2)
        val state = HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, owner),
            balanceSnapshot = snapshot(owner, balanceCents = 100, transitionCents = 23),
            balanceLoaded = true,
            monthlySummary = HomeMonthlySummary(expenseFen = 456, fetchedAt = FIXED_FETCH_TIME),
            monthlyBinding = owner,
            monthlyLoaded = true,
        )
        var masked by mutableStateOf(true)

        rule.setContent {
            UpcPocketTheme {
                HomeCampusOverview(
                    state = state,
                    today = LocalDate.of(2026, 11, 30),
                    preferredCampus = PreferredCampus.ALL,
                    masked = masked,
                    onMaskToggle = { masked = it },
                    onOpenBalance = {},
                    onOpenPower = {},
                    onOpenGuzhenkouPower = {},
                    onOpenTodo = {},
                )
            }
        }

        rule.onAllNodesWithContentDescription("数值已隐藏", useUnmergedTree = true)
            .assertCountEquals(2)
        rule.onNodeWithText("¥ 1.23", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("¥ 4.56", useUnmergedTree = true).assertDoesNotExist()

        rule.onNodeWithTag("home_overview_mask_toggle").performClick()

        rule.onNodeWithText("¥ 1.23", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("¥ 4.56", useUnmergedTree = true).assertExists()
    }

    @Test
    fun returnFocusRestoresTheSpecificBalanceEntryThatOpenedThePage() {
        val owner = binding(generation = 2)
        val state = HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, owner),
            balanceSnapshot = snapshot(owner, balanceCents = 100, transitionCents = 23),
            balanceLoaded = true,
            monthlySummary = HomeMonthlySummary(expenseFen = 456, fetchedAt = FIXED_FETCH_TIME),
            monthlyBinding = owner,
            monthlyLoaded = true,
        )
        val returnFocus = CampusBackFocus()
        var source: String? = null
        var navigations = 0

        rule.setContent {
            UpcPocketTheme {
                HomeCampusOverview(
                    state = state,
                    today = LocalDate.of(2026, 11, 30),
                    preferredCampus = PreferredCampus.ALL,
                    masked = false,
                    onMaskToggle = {},
                    onOpenBalance = { navigations++ },
                    onOpenPower = {},
                    onOpenGuzhenkouPower = {},
                    onOpenTodo = {},
                    returnFocus = returnFocus,
                    onNavigateFrom = { key, go -> source = key; go() },
                )
            }
        }

        rule.onNodeWithTag("home_overview_balance").performClick()
        rule.runOnIdle {
            assertEquals("home:metric:balance", source)
            returnFocus.request(checkNotNull(source))
        }
        rule.onNodeWithTag("home_overview_balance").assertIsFocused()
        rule.onNodeWithTag("home_overview_monthly_expense").assertIsNotFocused()

        rule.onNodeWithTag("home_overview_monthly_expense").performClick()
        rule.runOnIdle {
            assertEquals("home:metric:monthly_expense", source)
            returnFocus.request(checkNotNull(source))
        }
        rule.onNodeWithTag("home_overview_monthly_expense").assertIsFocused()
        rule.onNodeWithTag("home_overview_balance").assertIsNotFocused()
        rule.runOnIdle { assertEquals(2, navigations) }
    }

    @Test
    fun aDifferentAccountDoesNotRenderThePreviousOwnersSavedBalance() {
        val current = binding(generation = 2).copy(
            accountId = SchoolAccountId("next-account"),
            studentId = "2026000001",
        )
        val previous = binding(generation = 1)
        val state = HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, current),
            balanceSnapshot = snapshot(previous, balanceCents = 9_999, transitionCents = 0),
            balanceLoaded = true,
            monthlySummary = HomeMonthlySummary(expenseFen = 8_888, fetchedAt = FIXED_FETCH_TIME),
            monthlyBinding = previous,
            monthlyLoaded = true,
        )

        rule.setContent {
            UpcPocketTheme {
                HomeCampusOverview(
                    state = state,
                    today = LocalDate.of(2026, 11, 30),
                    preferredCampus = PreferredCampus.ALL,
                    masked = false,
                    onMaskToggle = {},
                    onOpenBalance = {},
                    onOpenPower = {},
                    onOpenGuzhenkouPower = {},
                    onOpenTodo = {},
                )
            }
        }

        rule.onNodeWithText("¥ 99.99", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("¥ 88.88", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("无缓存 · 点击查询", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("本月未同步 · 点击查看", useUnmergedTree = true).assertExists()
    }

    @Test
    fun savedBalanceFromTheSameOwnerRemainsVisibleAfterPasswordGenerationChanges() {
        val current = binding(generation = 2)
        val saved = binding(generation = 1)
        val state = HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, current),
            balanceSnapshot = snapshot(saved, balanceCents = 9_999, transitionCents = 0),
            balanceLoaded = true,
        )

        rule.setContent {
            UpcPocketTheme {
                HomeCampusOverview(
                    state = state,
                    today = LocalDate.of(2026, 11, 30),
                    preferredCampus = PreferredCampus.ALL,
                    masked = false,
                    onMaskToggle = {},
                    onOpenBalance = {},
                    onOpenPower = {},
                    onOpenGuzhenkouPower = {},
                    onOpenTodo = {},
                )
            }
        }

        rule.onNodeWithText("¥ 99.99", useUnmergedTree = true).assertExists()
    }

    @Test
    fun retainedOverviewClearsBalanceAndMonthWhenTheBindingChangesWhileInactive() {
        val previous = binding(generation = 1)
        val current = binding(generation = 2).copy(
            accountId = SchoolAccountId("next-account"),
            studentId = "2026000001",
        )
        val oldState = HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, previous),
            balanceSnapshot = snapshot(previous, balanceCents = 999, transitionCents = 0),
            balanceLoaded = true,
            monthlySummary = HomeMonthlySummary(expenseFen = 888, fetchedAt = FIXED_FETCH_TIME),
            monthlyBinding = previous,
            monthlyLoaded = true,
        )

        val resumed = oldState.forCurrentBinding(CardBindingStatus(CardBindingAvailability.READY, current))

        assertEquals(CardBindingStatus(CardBindingAvailability.READY, current), resumed.bindingStatus)
        assertEquals(null, resumed.balanceSnapshot)
        assertEquals(false, resumed.balanceLoaded)
        assertEquals(null, resumed.monthlySummary)
        assertEquals(null, resumed.monthlyBinding)
        assertEquals(false, resumed.monthlyLoaded)
    }

    @Test
    fun retainedOverviewKeepsBalanceAndMonthWhenSameReadyBindingResumes() {
        val owner = binding(generation = 2)
        val status = CardBindingStatus(CardBindingAvailability.READY, owner)
        val savedBalance = snapshot(owner, balanceCents = 1234, transitionCents = 56)
        val savedMonth = HomeMonthlySummary(expenseFen = 789, fetchedAt = FIXED_FETCH_TIME)
        val loaded = HomeOverviewState(
            hasBalance = true,
            bindingStatus = status,
            balanceSnapshot = savedBalance,
            balanceLoaded = true,
            monthlySummary = savedMonth,
            monthlyBinding = owner,
            monthlyLoaded = true,
        )

        val resumed = loaded.forCurrentBinding(status)

        assertEquals(loaded, resumed)
    }

    @Test
    fun cachedReadOnlyChangesBalanceReadStateAndKeepsTheFlowValue() {
        val owner = binding(generation = 2)
        val refreshed = snapshot(owner, balanceCents = 500, transitionCents = 10)
        val initial = HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, owner),
            balanceSnapshot = refreshed,
        )

        val afterSuccess = initial.afterBalanceCacheRead(owner, failed = false)
        assertEquals(refreshed, afterSuccess.balanceSnapshot)
        assertEquals(true, afterSuccess.balanceLoaded)
        assertEquals(false, afterSuccess.balanceReadFailed)

        val savedFromEarlierGeneration = snapshot(binding(generation = 1), 250, 20)
        val afterPasswordChange = initial.copy(balanceSnapshot = savedFromEarlierGeneration)
            .afterBalanceCacheRead(owner, failed = false)
        assertEquals(savedFromEarlierGeneration, afterPasswordChange.balanceSnapshot)

        val afterFailure = initial.afterBalanceCacheRead(owner, failed = true)
        assertEquals(refreshed, afterFailure.balanceSnapshot)
        assertEquals(false, afterFailure.balanceReadFailed)

        val missing = initial.copy(balanceSnapshot = null)
            .afterBalanceCacheRead(owner, failed = true)
        assertEquals(null, missing.balanceSnapshot)
        assertEquals(true, missing.balanceLoaded)
        assertEquals(true, missing.balanceReadFailed)
    }

    @Test
    fun powerCacheReadChangesOnlyTheReadStateAndKeepsTheFlowValue() {
        val cachedFlowValue = com.upcpocket.app.data.power.PowerSnapshot(
            kwh = "12.5",
            building = "学生公寓",
            room = "101",
            fetchedAt = FIXED_FETCH_TIME,
        )
        val initial = HomeOverviewState(hasPower = true, powerSnapshot = cachedFlowValue)

        val result = initial.afterPowerCacheRead(PowerSnapshotCacheRead.ReadError)

        assertEquals(cachedFlowValue, result.powerSnapshot)
        assertEquals(HomePowerCacheReadState.READ_ERROR, result.powerCacheReadState)
        val ready = initial.afterPowerCacheRead(PowerSnapshotCacheRead.Ready(cachedFlowValue))
        assertEquals(cachedFlowValue, ready.powerSnapshot)
        assertEquals(HomePowerCacheReadState.READY, ready.powerCacheReadState)
        val missing = initial.afterPowerCacheRead(PowerSnapshotCacheRead.NoFile)
        assertEquals(cachedFlowValue, missing.powerSnapshot)
        assertEquals(HomePowerCacheReadState.NO_FILE, missing.powerCacheReadState)
    }

    @Test
    fun guzhankouOfficialFallbackWaitsForACompletedSuccessfulEmptyCacheRead() {
        assertEquals(
            false,
            shouldOpenGuzhenkouPowerPage(
                preferredCampus = PreferredCampus.GUZHENKOU,
                cacheReadState = HomePowerCacheReadState.READING,
                tangdaowanSnapshot = null,
            ),
        )
        assertEquals(
            false,
            shouldOpenGuzhenkouPowerPage(
                preferredCampus = PreferredCampus.GUZHENKOU,
                cacheReadState = HomePowerCacheReadState.READ_ERROR,
                tangdaowanSnapshot = null,
            ),
        )
        assertEquals(
            false,
            shouldOpenGuzhenkouPowerPage(
                preferredCampus = PreferredCampus.GUZHENKOU,
                cacheReadState = HomePowerCacheReadState.READY,
                tangdaowanSnapshot = com.upcpocket.app.data.power.PowerSnapshot(
                    kwh = "12.5",
                    building = "学生公寓",
                    room = "101",
                    fetchedAt = FIXED_FETCH_TIME,
                ),
            ),
        )
        assertEquals(
            false,
            shouldOpenGuzhenkouPowerPage(
                preferredCampus = PreferredCampus.GUZHENKOU,
                cacheReadState = HomePowerCacheReadState.READY,
                tangdaowanSnapshot = null,
            ),
        )
        assertEquals(
            true,
            shouldOpenGuzhenkouPowerPage(
                preferredCampus = PreferredCampus.GUZHENKOU,
                cacheReadState = HomePowerCacheReadState.NO_FILE,
                tangdaowanSnapshot = null,
            ),
        )
    }

    @Test
    fun monthlyCacheOutcomesKeepNoBindingClearingErrorAndUnsyncedSeparate() {
        val owner = binding(generation = 2)
        val initial = HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, owner),
        )

        val noBinding = initial.applyMonthlyRead(owner, CardCacheRead.NoBinding)
        assertEquals(true, noBinding.monthlyNoBinding)
        assertEquals(false, noBinding.monthlyClearPending)
        assertEquals(false, noBinding.monthlyReadFailed)

        val clearing = initial.applyMonthlyRead(owner, CardCacheRead.ClearPending)
        assertEquals(true, clearing.monthlyClearPending)
        assertEquals(false, clearing.monthlyNoBinding)
        assertEquals(false, clearing.monthlyReadFailed)

        val error = initial.applyMonthlyRead(owner, CardCacheRead.ReadError)
        assertEquals(true, error.monthlyReadFailed)
        assertEquals(false, error.monthlyClearPending)
        assertEquals(false, error.monthlyNoBinding)

        val unsynced = initial.applyMonthlyRead(owner, CardCacheRead.Ready(null))
        assertEquals(true, unsynced.monthlyLoaded)
        assertEquals(null, unsynced.monthlySummary)
        assertEquals(false, unsynced.monthlyReadFailed)
        assertEquals(false, unsynced.monthlyClearPending)
        assertEquals(false, unsynced.monthlyNoBinding)

        val fetchedAt = FIXED_FETCH_TIME
        val summary = initial.applyMonthlyRead(
            owner,
            CardCacheRead.Ready(
                CardMonthlySummary(
                    expenseFen = 456,
                    fetchedAt = fetchedAt,
                    incomeFen = 0,
                    transactionCount = null,
                ),
            ),
        )
        assertEquals(HomeMonthlySummary(expenseFen = 456, fetchedAt = fetchedAt), summary.monthlySummary)
        assertEquals(owner, summary.monthlyBinding)
    }

    @Test
    fun cachedTimesShowTheDateAcrossCampusDaysAndForMonthlySync() {
        val fetchedAt = Instant.parse("2026-11-29T16:30:00Z").toEpochMilli()

        assertEquals(
            "缓存于 00:30",
            homeCachedTimeText("缓存于", fetchedAt, LocalDate.of(2026, 11, 30)),
        )
        assertEquals(
            "缓存于 11月30日 00:30",
            homeCachedTimeText("缓存于", fetchedAt, LocalDate.of(2026, 11, 29)),
        )
        assertEquals(
            "同步于 11月30日 00:30",
            homeCachedTimeText(
                "同步于",
                fetchedAt,
                LocalDate.of(2026, 11, 30),
                alwaysShowDate = true,
            ),
        )
    }

    @Test
    fun largeLegalBalanceFieldsUseThePublishedTotalWithoutLongOverflow() {
        val owner = binding(generation = 2)
        val snapshot = snapshot(owner, balanceCents = Long.MAX_VALUE, transitionCents = Long.MAX_VALUE)
        val state = HomeOverviewState(
            hasBalance = true,
            bindingStatus = CardBindingStatus(CardBindingAvailability.READY, owner),
            balanceSnapshot = snapshot,
            balanceLoaded = true,
        )

        rule.setContent {
            UpcPocketTheme {
                HomeCampusOverview(
                    state = state,
                    today = LocalDate.of(2026, 11, 30),
                    preferredCampus = PreferredCampus.ALL,
                    masked = false,
                    onMaskToggle = {},
                    onOpenBalance = {},
                    onOpenPower = {},
                    onOpenGuzhenkouPower = {},
                    onOpenTodo = {},
                )
            }
        }

        rule.onNodeWithText("¥ ${snapshot.totalBalanceText}", useUnmergedTree = true).assertExists()
    }

    @Test
    fun eyeControlIsNotMountedUntilTheMaskPreferenceHasLoaded() {
        rule.setContent {
            UpcPocketTheme {
                HomeCampusOverview(
                    state = HomeOverviewState(
                        hasBalance = true,
                        bindingStatus = CardBindingStatus(CardBindingAvailability.LOADING),
                    ),
                    today = LocalDate.of(2026, 11, 30),
                    preferredCampus = PreferredCampus.ALL,
                    masked = true,
                    maskControlEnabled = false,
                    onMaskToggle = {},
                    onOpenBalance = {},
                    onOpenPower = {},
                    onOpenGuzhenkouPower = {},
                    onOpenTodo = {},
                )
            }
        }

        rule.onNodeWithTag("home_overview_mask_toggle").assertDoesNotExist()
    }

    @Test
    fun dueTodayUsesTheTodoDeviceZoneAndExcludesCompletedTasks() {
        val zone = ZoneId.of("America/Los_Angeles")
        val today = LocalDate.of(2026, 1, 1)
        val todayDeadline = LocalDateTime.of(today, java.time.LocalTime.of(23, 59))
            .atZone(zone).toInstant().toEpochMilli()
        val tomorrowDeadline = LocalDateTime.of(today.plusDays(1), java.time.LocalTime.MIDNIGHT)
            .atZone(zone).toInstant().toEpochMilli()

        val counts = todoOverviewCounts(
            tasks = listOf(
                todoTask("due-today", todayDeadline),
                todoTask("due-tomorrow", tomorrowDeadline),
                todoTask("done-today", todayDeadline, completed = true),
            ),
            today = today,
            zone = zone,
        )

        assertEquals(TodoOverviewCounts(incomplete = 2, dueToday = 1), counts)
    }

    private fun binding(generation: Long) = CardBalanceBinding(
        accountId = SchoolAccountId("test-account"),
        studentId = "2026000000",
        credentialGeneration = AccountGeneration(generation),
    )

    private fun snapshot(
        binding: CardBalanceBinding,
        balanceCents: Long,
        transitionCents: Long,
    ) = DirectCardSnapshot(
        accountId = binding.accountId.value,
        studentId = binding.studentId,
        credentialGeneration = binding.credentialGeneration.value,
        balanceCents = balanceCents,
        transitionCents = transitionCents,
        fetchedAt = FIXED_FETCH_TIME,
    )

    private fun todoTask(id: String, dueAt: Long, completed: Boolean = false) = TodoTask(
        id = id,
        title = "本机待办",
        completed = completed,
        createdAt = 1L,
        updatedAt = 1L,
        completedAt = null,
        reminderAt = null,
        reminderFiredAt = null,
        revision = 1,
        dueAt = dueAt,
    )

    private companion object {
        const val FIXED_FETCH_TIME = 1_800_000_000_000L
    }
}
