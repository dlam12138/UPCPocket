package com.upcpocket.app.ui.home

import com.upcpocket.app.ui.components.CampusReducedCrossfade
import com.upcpocket.app.BuildConfig
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.upcpocket.app.card.CardOverviewReader
import com.upcpocket.app.card.CardCacheRead
import com.upcpocket.app.card.CardMonthlySummary
import com.upcpocket.app.data.ecard.CardBalanceBinding
import com.upcpocket.app.data.ecard.CardBindingAvailability
import com.upcpocket.app.data.ecard.CardBindingStatus
import com.upcpocket.app.data.ecard.DirectCardSnapshot
import com.upcpocket.app.data.prefs.PreferredCampus
import com.upcpocket.app.data.power.PowerSnapshotCacheRead
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.CampusBackFocus
import com.upcpocket.app.ui.components.campusBackFocus
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.power.PowerHomeReader
import com.upcpocket.app.todo.TodoTaskReader
import com.upcpocket.app.todo.data.TodoTask
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.CampusNumericText
import com.upcpocket.app.ui.components.IconBadge
import com.upcpocket.app.ui.theme.LocalUiStyle
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** 月度汇总的宿主展示投影；不跨模块复制流水或账号字段。 */
internal data class HomeMonthlySummary(
    val expenseFen: Long,
    val fetchedAt: Long,
)

internal enum class HomePowerCacheReadState {
    READING,
    NO_FILE,
    READY,
    READ_ERROR,
}

/**
 * 首页从最终激活能力读取到的本机快照。
 * null 与 loaded 标记分开，避免把还没读取完误画成无缓存或有效零值。
 */
internal data class HomeOverviewState(
    val hasBalance: Boolean = false,
    val bindingStatus: CardBindingStatus? = null,
    val balanceSnapshot: DirectCardSnapshot? = null,
    val balanceLoaded: Boolean = false,
    val balanceReadFailed: Boolean = false,
    val balanceClearPending: Boolean = false,
    val monthlySummary: HomeMonthlySummary? = null,
    val monthlyBinding: CardBalanceBinding? = null,
    val monthlyLoaded: Boolean = false,
    val monthlyNoBinding: Boolean = false,
    val monthlyClearPending: Boolean = false,
    val monthlyReadFailed: Boolean = false,
    val hasPower: Boolean = false,
    val powerSnapshot: PowerSnapshot? = null,
    val powerCacheReadState: HomePowerCacheReadState = HomePowerCacheReadState.READING,
    val powerHasTarget: Boolean? = null,
    val hasTodo: Boolean = false,
    val todoTasks: List<TodoTask>? = null,
    val todoReadFailed: Boolean = false,
) {
    val hasAnyCapability: Boolean
        get() = hasBalance || hasPower || hasTodo
}

/**
 * The retained pager composition may still hold a prior account's cache when it becomes active.
 * Replace that branch atomically before rendering against the service's current binding.
 */
internal fun HomeOverviewState.forCurrentBinding(status: CardBindingStatus?): HomeOverviewState {
    val valuesAlreadyCleared = balanceSnapshot == null && !balanceLoaded && !balanceReadFailed && !balanceClearPending &&
        monthlySummary == null && monthlyBinding == null && !monthlyLoaded && !monthlyNoBinding &&
        !monthlyClearPending && !monthlyReadFailed
    if (bindingStatus == status &&
        (status?.availability == CardBindingAvailability.READY || valuesAlreadyCleared)
    ) {
        return this
    }
    return copy(
        bindingStatus = status,
        balanceSnapshot = null,
        balanceLoaded = false,
        balanceReadFailed = false,
        balanceClearPending = false,
        monthlySummary = null,
        monthlyBinding = null,
        monthlyLoaded = false,
        monthlyNoBinding = false,
        monthlyClearPending = false,
        monthlyReadFailed = false,
    )
}

/** A cache read may report readiness, but only the snapshot Flow supplies a displayed value. */
internal fun HomeOverviewState.afterBalanceCacheRead(
    binding: CardBalanceBinding,
    failed: Boolean,
): HomeOverviewState {
    val currentStatus = bindingStatus
    if (currentStatus == null || currentStatus.availability != CardBindingAvailability.READY ||
        currentStatus.binding != binding
    ) return this

    // The repository deliberately retains a persisted same-owner snapshot across password
    // generations. This only preserves an already published display value; the live binding
    // status check above still requires the exact current generation.
    val currentSnapshot = balanceSnapshot?.takeIf { it.sameOwnerAs(binding) }
    return copy(
        balanceSnapshot = currentSnapshot,
        balanceLoaded = true,
        balanceReadFailed = failed && currentSnapshot == null,
    )
}

internal fun shouldRefreshHomeSnapshot(fetchedAt: Long, now: Long, privateEdition: Boolean): Boolean =
    privateEdition && fetchedAt > 0 && now >= fetchedAt && now - fetchedAt > 30 * 60 * 1000L

private suspend fun PowerHomeReader.hasCurrentTarget(snapshot: PowerSnapshot): Boolean = try {
    isHomeTargetCurrent(snapshot)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}

private fun Context.overviewActivity(): ComponentActivity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is ComponentActivity) return current
        val next = current.baseContext
        if (next === current) break
        current = next
    }
    return current as? ComponentActivity
}

/** The cache result controls fallback messaging; the Flow remains the displayed value source. */
internal fun HomeOverviewState.afterPowerCacheRead(
    read: PowerSnapshotCacheRead,
): HomeOverviewState = copy(
    powerSnapshot = (read as? PowerSnapshotCacheRead.Ready)?.snapshot ?: powerSnapshot,
    powerCacheReadState = when (read) {
        PowerSnapshotCacheRead.NoFile -> HomePowerCacheReadState.NO_FILE
        PowerSnapshotCacheRead.ReadError -> HomePowerCacheReadState.READ_ERROR
        is PowerSnapshotCacheRead.Ready -> HomePowerCacheReadState.READY
    },
)

internal fun HomeOverviewState.applyMonthlyRead(
    binding: CardBalanceBinding,
    read: CardCacheRead<CardMonthlySummary?>,
): HomeOverviewState {
    val currentStatus = bindingStatus
    if (currentStatus == null || currentStatus.availability != CardBindingAvailability.READY ||
        currentStatus.binding != binding
    ) return this

    return when (read) {
        CardCacheRead.NoBinding -> copy(
            monthlySummary = null,
            monthlyBinding = null,
            monthlyLoaded = true,
            monthlyNoBinding = true,
            monthlyClearPending = false,
            monthlyReadFailed = false,
        )
        CardCacheRead.ClearPending -> copy(
            monthlySummary = null,
            monthlyBinding = binding,
            monthlyLoaded = true,
            monthlyNoBinding = false,
            monthlyClearPending = true,
            monthlyReadFailed = false,
        )
        CardCacheRead.ReadError -> copy(
            monthlySummary = monthlySummary.takeIf { monthlyBinding == binding },
            monthlyBinding = binding,
            monthlyLoaded = true,
            monthlyNoBinding = false,
            monthlyClearPending = false,
            monthlyReadFailed = true,
        )
        is CardCacheRead.Ready -> copy(
            monthlySummary = read.value?.let {
                HomeMonthlySummary(expenseFen = it.expenseFen, fetchedAt = it.fetchedAt)
            },
            monthlyBinding = binding,
            monthlyLoaded = true,
            monthlyNoBinding = false,
            monthlyClearPending = false,
            monthlyReadFailed = false,
        )
    }
}

internal fun shouldOpenGuzhenkouPowerPage(
    preferredCampus: PreferredCampus?,
    cacheReadState: HomePowerCacheReadState,
    tangdaowanSnapshot: PowerSnapshot?,
): Boolean = tangdaowanSnapshot?.campus == com.upcpocket.app.data.power.PowerCampus.GUZHENKOU ||
    (preferredCampus == PreferredCampus.GUZHENKOU &&
        cacheReadState == HomePowerCacheReadState.NO_FILE && tangdaowanSnapshot == null)

@Composable
internal fun rememberHomeOverviewState(
    cardService: CardOverviewReader?,
    powerService: PowerHomeReader?,
    todoStore: TodoTaskReader?,
    month: YearMonth,
    enabled: Boolean = true,
    includeTodo: Boolean = true,
): HomeOverviewState {
    val pageActive = LocalPluginPageActive.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val activity = LocalContext.current.overviewActivity()
    val initial = remember(cardService, powerService, todoStore, month, includeTodo) {
        HomeOverviewState(
            hasBalance = cardService != null,
            hasPower = powerService != null,
            hasTodo = includeTodo && todoStore != null,
        )
    }
    val holder: HomeOverviewStateHolder = remember(activity, cardService, powerService, todoStore, month) {
        activity?.let { ViewModelProvider(it)[HomeOverviewMemory::class.java].obtain(cardService, powerService, todoStore, month, initial) }
            ?: HomeOverviewStateHolder(initial)
    }
    var state: HomeOverviewState by holder

    LaunchedEffect(enabled, pageActive, lifecycle, cardService, powerService, month) {
        if (!enabled || !pageActive) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            coroutineScope {
                cardService?.let { service ->
                    launch {
                        service.bindingStatus.collectLatest { status ->
                            val binding = status.binding.takeIf {
                                status.availability == CardBindingAvailability.READY
                            }
                            // Withdraw the prior owner's values when the binding changes, while
                            // retaining an already loaded snapshot for the same READY binding.
                            state = state.forCurrentBinding(status)
                            if (binding == null) return@collectLatest

                            coroutineScope {
                                launch(start = CoroutineStart.UNDISPATCHED) {
                                    service.snapshot.collect { snapshot ->
                                        if (state.bindingStatus == status &&
                                            status.availability == CardBindingAvailability.READY &&
                                            status.binding == binding
                                        ) {
                                            // The Flow carries persisted display snapshots across a
                                            // same-owner password change. Account/status collection
                                            // above remains gated by the exact binding generation.
                                            val validSnapshot = snapshot?.takeIf { it.sameOwnerAs(binding) }
                                            if (snapshot == null || validSnapshot != null) {
                                                val priorSnapshot = state.balanceSnapshot
                                                    ?.takeIf { it.sameOwnerAs(binding) }
                                                state = state.copy(
                                                    balanceSnapshot = validSnapshot,
                                                    balanceLoaded = state.balanceLoaded ||
                                                        validSnapshot != null || priorSnapshot != null,
                                                    balanceReadFailed = if (
                                                        validSnapshot != null || priorSnapshot != null
                                                    ) {
                                                        false
                                                    } else {
                                                        state.balanceReadFailed
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                launch {
                                    try {
                                        // Restore local storage and report read completion; the snapshot
                                        // Flow is the only source of displayed balance values.
                                        val read = service.cachedRead()
                                        if (state.bindingStatus == status &&
                                            status.availability == CardBindingAvailability.READY &&
                                            status.binding == binding
                                        ) {
                                            state = state.afterBalanceCacheRead(binding, failed = read is CardCacheRead.ReadError)
                                                .copy(balanceClearPending = read is CardCacheRead.ClearPending)
                                            val snapshot = (read as? CardCacheRead.Ready)?.value
                                            if (snapshot != null && shouldRefreshHomeSnapshot(snapshot.fetchedAt, System.currentTimeMillis(), BuildConfig.FLAVOR == "privateFull")) {
                                                try { service.refreshHomeIfCurrent(binding, snapshot) }
                                                catch (cancelled: CancellationException) { throw cancelled }
                                                catch (_: Exception) { /* keep the last successful cache */ }
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        if (state.bindingStatus == status &&
                                            status.availability == CardBindingAvailability.READY &&
                                            status.binding == binding
                                        ) {
                                            state = state.afterBalanceCacheRead(binding, failed = true)
                                        }
                                    }
                                }
                                launch {
                                    try {
                                        service.observeMonthlySummaryRead(month).collect { read ->
                                            if (state.bindingStatus == status &&
                                                status.availability == CardBindingAvailability.READY &&
                                                status.binding == binding
                                            ) {
                                                state = state.applyMonthlyRead(binding, read)
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        if (state.bindingStatus == status &&
                                            status.availability == CardBindingAvailability.READY &&
                                            status.binding == binding
                                        ) {
                                            state = state.applyMonthlyRead(
                                                binding,
                                                CardCacheRead.ReadError,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                powerService?.let { service ->
                    var powerRevision = 0L
                    launch {
                        service.snapshot.collectLatest { candidate ->
                            val snapshot = candidate?.takeIf { service.hasCurrentTarget(it) }
                            powerRevision++
                            state = state.copy(
                                powerSnapshot = snapshot,
                                powerCacheReadState = if (snapshot != null) {
                                    HomePowerCacheReadState.READY
                                } else if (state.powerCacheReadState == HomePowerCacheReadState.READY) {
                                    HomePowerCacheReadState.NO_FILE
                                } else {
                                    state.powerCacheReadState
                                },
                            )
                        }
                    }
                    launch {
                        service.homeTargetChanges.collectLatest {
                            val hasTarget = try { service.hasHomeTarget() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
                            state = state.copy(powerHasTarget = hasTarget)
                            val shown = state.powerSnapshot ?: return@collectLatest
                            if (!service.hasCurrentTarget(shown) && state.powerSnapshot == shown) {
                                powerRevision++
                                state = state.copy(powerSnapshot = null, powerCacheReadState = HomePowerCacheReadState.NO_FILE)
                            }
                        }
                    }
                    launch {
                        try {
                            val revision = powerRevision
                            val read = service.cachedRead()
                            val snapshot = (read as? PowerSnapshotCacheRead.Ready)?.snapshot
                            val targetValid = snapshot == null || service.hasCurrentTarget(snapshot)
                            val hasTarget = try { service.hasHomeTarget() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
                            if (revision == powerRevision) {
                                state = state.afterPowerCacheRead(if (targetValid) read else PowerSnapshotCacheRead.NoFile)
                                    .copy(powerHasTarget = hasTarget, powerSnapshot = if (targetValid) state.powerSnapshot ?: snapshot else null)
                            }
                            if (snapshot != null && targetValid && shouldRefreshHomeSnapshot(snapshot.fetchedAt, System.currentTimeMillis(), BuildConfig.FLAVOR == "privateFull")) {
                                try { service.refreshHomeIfCurrent(snapshot) }
                                catch (cancelled: CancellationException) { throw cancelled }
                                catch (_: Exception) { /* keep the last successful cache */ }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            state = state.afterPowerCacheRead(PowerSnapshotCacheRead.ReadError)
                        }
                    }
                }

            }
        }
    }
    LaunchedEffect(enabled, includeTodo, pageActive, lifecycle, todoStore) {
        val store = todoStore
        if (!enabled || !includeTodo || !pageActive || store == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                store.tasks.collect { tasks ->
                    state = state.copy(todoTasks = tasks, todoReadFailed = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state = state.copy(todoTasks = null, todoReadFailed = true)
            }
        }
    }
    fun withVisibleTodo(value: HomeOverviewState): HomeOverviewState = value.copy(
        hasTodo = includeTodo && todoStore != null,
        todoTasks = value.todoTasks.takeIf { includeTodo },
        todoReadFailed = value.todoReadFailed && includeTodo,
    )
    if (!enabled) return initial
    if (!pageActive) {
        // Preloaded hidden pages must not touch cardService before activation; once previously
        // activated, keep non-sensitive values while synchronously clearing any prior account's
        // balance/monthly summary if the binding changed while inactive.
        val inactiveState = if (state.bindingStatus == null) {
            state
        } else {
            state.forCurrentBinding(cardService?.bindingStatus())
        }
        return withVisibleTodo(inactiveState)
    }
    // Revalidate synchronously on activation so a page returning from a secondary route cannot
    // paint the previous account's retained snapshot while its collectors are resuming.
    return withVisibleTodo(state.forCurrentBinding(cardService?.bindingStatus()))
}

internal data class TodoOverviewCounts(
    val incomplete: Int,
    val dueToday: Int,
)

internal fun todoOverviewCounts(
    tasks: List<TodoTask>,
    today: LocalDate,
    zone: ZoneId,
): TodoOverviewCounts {
    val incomplete = tasks.filterNot(TodoTask::completed)
    val dueToday = incomplete.count { task ->
        task.dueAt?.let { dueAt ->
            runCatching { Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate() == today }
                .getOrDefault(false)
        } ?: false
    }
    return TodoOverviewCounts(incomplete = incomplete.size, dueToday = dueToday)
}

private data class HomeOverviewMetric(
    val id: String,
    val title: String,
    val value: String,
    val detail: String,
    val icon: ImageVector,
    val accent: Color,
    val isSensitive: Boolean,
    val valueOwnerKey: String? = null,
    val animateValue: Boolean = false,
    val onClick: () -> Unit,
)

private val HOME_CAMPUS_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
private val HOME_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA).withZone(HOME_CAMPUS_ZONE)
private val HOME_DATE_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA).withZone(HOME_CAMPUS_ZONE)

private fun moneyText(fen: Long): String =
    "¥ ${BigDecimal.valueOf(fen, 2).toPlainString()}"

internal fun homeCachedTimeText(
    label: String,
    fetchedAt: Long,
    campusToday: LocalDate,
    alwaysShowDate: Boolean = false,
): String =
    runCatching {
        val instant = Instant.ofEpochMilli(fetchedAt)
        val fetchedDate = instant.atZone(HOME_CAMPUS_ZONE).toLocalDate()
        val time = if (alwaysShowDate || fetchedDate != campusToday) {
            HOME_DATE_TIME_FORMAT.format(instant)
        } else {
            HOME_TIME_FORMAT.format(instant)
        }
        "$label $time"
    }
        .getOrDefault("$label 已保存")

private fun CardBindingStatus.overviewUnavailableText(): String = when (availability) {
    CardBindingAvailability.LOADING -> "读取中…"
    CardBindingAvailability.CLEANING -> "清理中"
    CardBindingAvailability.NO_ACCOUNT -> "去设置账号"
    CardBindingAvailability.NEEDS_RECONFIGURATION -> "请重新设置账号"
    CardBindingAvailability.STUDENT_ID_UNAVAILABLE -> "当前账号无法查询校园卡"
    CardBindingAvailability.READY -> ""
}

private fun overviewMetrics(
    state: HomeOverviewState,
    masked: Boolean,
    showTodoSummary: Boolean,
    preferredCampus: PreferredCampus?,
    today: LocalDate,
    campusToday: LocalDate,
    onOpenBalance: () -> Unit,
    onOpenPower: () -> Unit,
    onOpenGuzhenkouPower: () -> Unit,
    onOpenTodo: () -> Unit,
): List<HomeOverviewMetric> = buildList {
    if (state.hasBalance) {
        val status = state.bindingStatus
        val binding = status?.binding?.takeIf {
            status.availability == CardBindingAvailability.READY
        }
        val bindingReady = binding != null
        val balance = state.balanceSnapshot?.takeIf { binding != null && it.sameOwnerAs(binding) }
        val balanceValue = when {
            !bindingReady -> "--"
            !state.balanceLoaded -> "--"
            state.balanceReadFailed && balance == null -> "--"
            balance == null -> "--"
            // Keep the card's published total as the display source; raw cent fields and
            // the v2 cache format remain unchanged.
            else -> "¥ ${balance.totalBalanceText}"
        }
        val balanceDetail = when {
            status == null -> "读取中…"
            status.availability != CardBindingAvailability.READY -> status.overviewUnavailableText()
            !state.balanceLoaded -> "读取中…"
            state.balanceClearPending -> "清理中"
            state.balanceReadFailed && balance == null -> "读取失败 · 点击查询"
            balance == null -> "无缓存 · 点击查询"
            else -> homeCachedTimeText("缓存于", balance.fetchedAt, campusToday)
        }
        add(
            HomeOverviewMetric(
                id = "balance",
                title = "校园卡余额",
                value = if (masked && balance != null) "••••" else balanceValue,
                detail = if (masked && balance != null) "已隐藏" else balanceDetail,
                icon = Icons.Outlined.AccountBalanceWallet,
                accent = MaterialThemeFallback.green,
                isSensitive = masked && balance != null,
                valueOwnerKey = balance?.let { "${it.accountId}:${it.studentId}" },
                animateValue = balance != null && !masked,
                onClick = onOpenBalance,
            ),
        )
    }

    if (state.hasPower) {
        val snapshot = state.powerSnapshot
        val useGuzhenkouPage = shouldOpenGuzhenkouPowerPage(
            preferredCampus = preferredCampus,
            cacheReadState = state.powerCacheReadState,
            tangdaowanSnapshot = snapshot,
        )
        val powerValue = when {
            snapshot != null -> "${snapshot.kwh} 度"
            else -> "--"
        }
        val powerDetail = when {
            snapshot != null -> "${snapshot.campus.label} · ${snapshot.building} · ${snapshot.room} · ${homeCachedTimeText("缓存于", snapshot.fetchedAt, campusToday)}"
            state.powerCacheReadState == HomePowerCacheReadState.READING -> "读取中…"
            state.powerCacheReadState == HomePowerCacheReadState.READ_ERROR -> "读取失败 · 点击查看"
            state.powerCacheReadState == HomePowerCacheReadState.READY -> "暂无电量缓存"
            state.powerHasTarget == true -> "暂无电量缓存"
            useGuzhenkouPage -> "古镇口 · 去设置寝室"
            else -> "去设置寝室"
        }
        add(
            HomeOverviewMetric(
                id = "power",
                title = "宿舍剩余电量",
                value = if (masked && snapshot != null) "••••" else powerValue,
                detail = if (masked && snapshot != null) "已隐藏" else powerDetail,
                icon = Icons.Outlined.Bolt,
                accent = MaterialThemeFallback.amber,
                isSensitive = masked && snapshot != null,
                valueOwnerKey = snapshot?.let { "${it.building}:${it.room}" },
                animateValue = snapshot != null && !masked,
                onClick = if (useGuzhenkouPage) onOpenGuzhenkouPower else onOpenPower,
            ),
        )
    }

    if (state.hasBalance) {
        val status = state.bindingStatus
        val binding = status?.binding?.takeIf {
            status.availability == CardBindingAvailability.READY
        }
        val bindingReady = binding != null
        val summary = state.monthlySummary.takeIf {
            bindingReady && state.monthlyBinding == binding
        }
        val expenseValue = when {
            !bindingReady -> "--"
            !state.monthlyLoaded -> "--"
            summary == null -> "--"
            else -> moneyText(summary.expenseFen)
        }
        val expenseDetail = when {
            status == null -> "读取中…"
            status.availability != CardBindingAvailability.READY -> status.overviewUnavailableText()
            !state.monthlyLoaded -> "读取中…"
            state.monthlyNoBinding -> "去设置账号"
            state.monthlyClearPending -> "清理中"
            state.monthlyReadFailed && summary == null -> "读取失败 · 点击查看"
            summary == null -> "本月未同步 · 点击查看"
            else -> homeCachedTimeText("同步于", summary.fetchedAt, campusToday, alwaysShowDate = true)
        }
        add(
            HomeOverviewMetric(
                id = "monthly_expense",
                title = "本月支出",
                value = if (masked && summary != null) "••••" else expenseValue,
                detail = if (masked && summary != null) "已隐藏" else expenseDetail,
                icon = Icons.Outlined.Assessment,
                accent = MaterialThemeFallback.coral,
                isSensitive = masked && summary != null,
                valueOwnerKey = summary?.let {
                    binding?.let { owner -> "${owner.accountId.value}:${owner.studentId}" }
                },
                animateValue = summary != null && !masked,
                onClick = onOpenBalance,
            ),
        )
    }

    if (showTodoSummary && state.hasTodo) {
        val tasks = state.todoTasks
        val counts = tasks?.let {
            todoOverviewCounts(it, today, ZoneId.systemDefault())
        }
        val hasCounts = counts != null
        val todoValue = when {
            tasks == null -> "--"
            else -> "${counts!!.incomplete} 项"
        }
        val todoDetail = when {
            tasks == null && state.todoReadFailed -> "暂时无法读取"
            tasks == null -> "读取中…"
            counts!!.incomplete == 0 -> "全部已完成"
            else -> "今日到期 ${counts.dueToday} 项"
        }
        add(
            HomeOverviewMetric(
                id = "todo",
                title = "待办事项",
                value = if (masked && hasCounts) "••••" else todoValue,
                detail = if (masked && hasCounts) "已隐藏" else todoDetail,
                icon = Icons.Outlined.Checklist,
                accent = MaterialThemeFallback.blue,
                isSensitive = masked && hasCounts,
                valueOwnerKey = if (hasCounts) "todo" else null,
                animateValue = hasCounts && !masked,
                onClick = onOpenTodo,
            ),
        )
    }
}

/**
 * 「校园账户」宿主概览。仅显示本机缓存和本机 Room 摘要，不在点按或切日时联网。
 */
@Composable
internal fun HomeCampusOverview(
    state: HomeOverviewState,
    today: LocalDate,
    campusToday: LocalDate = LocalDate.now(HOME_CAMPUS_ZONE),
    preferredCampus: PreferredCampus?,
    masked: Boolean,
    showTodoSummary: Boolean = true,
    maskControlEnabled: Boolean = true,
    onMaskToggle: (Boolean) -> Unit,
    onOpenBalance: () -> Unit,
    onOpenPower: () -> Unit,
    onOpenGuzhenkouPower: () -> Unit,
    onOpenTodo: () -> Unit,
    returnFocus: CampusBackFocus? = null,
    onNavigateFrom: (String, () -> Unit) -> Unit = { _, go -> go() },
) {
    val pageActive = LocalPluginPageActive.current
    val powerIsExternal = false
    val metrics = overviewMetrics(
        state = state,
        masked = masked,
        showTodoSummary = showTodoSummary,
        preferredCampus = preferredCampus,
        today = today,
        campusToday = campusToday,
        onOpenBalance = onOpenBalance,
        onOpenPower = onOpenPower,
        onOpenGuzhenkouPower = onOpenGuzhenkouPower,
        onOpenTodo = onOpenTodo,
    )
    if (metrics.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "校园账户",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (maskControlEnabled) {
                CampusIconButton(
                    onClick = { onMaskToggle(!masked) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("home_overview_mask_toggle"),
                ) {
                    Icon(
                        imageVector = if (masked) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (masked) "显示校园账户数值" else "隐藏校园账户数值",
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            metrics.chunked(2).forEach { rowMetrics ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowMetrics.forEach { metric ->
                        HomeOverviewMetricCard(
                            metric = metric,
                            modifier = (if (returnFocus != null && !(metric.id == "power" && powerIsExternal)) {
                                Modifier.campusBackFocus(returnFocus, "home:metric:${metric.id}", pageActive)
                            } else Modifier).weight(1f),
                            onClick = {
                                if (metric.id == "power" && powerIsExternal) metric.onClick()
                                else onNavigateFrom("home:metric:${metric.id}", metric.onClick)
                            },
                        )
                    }
                    if (rowMetrics.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HomeOverviewMetricCard(
    metric: HomeOverviewMetric,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = metric.onClick,
) {
    val isUpc = LocalUiStyle.current == UiStyle.UPC
    val accent = if (isUpc) MaterialTheme.colorScheme.primary else metric.accent
    GlassCard(
        modifier = modifier
            .heightIn(min = 112.dp)
            .testTag("home_overview_${metric.id}"),
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 112.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    IconBadge(
                        icon = metric.icon,
                        contentDescription = null,
                        size = 28.dp,
                    )
                    Text(
                        text = metric.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                HomeOverviewMetricValue(metric)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = metric.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "›",
                        style = MaterialTheme.typography.titleMedium,
                        color = accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeOverviewMetricValue(metric: HomeOverviewMetric) {
    val valueText: @Composable (String) -> Unit = { value ->
        CampusNumericText(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            minFontSize = 15.sp,
            modifier = Modifier
                .then(
                    if (metric.isSensitive) {
                        Modifier.clearAndSetSemantics { contentDescription = "数值已隐藏" }
                    } else {
                        Modifier
                    },
                )
                .testTag("home_overview_value_${metric.id}"),
        )
    }

    if (metric.animateValue && !metric.isSensitive && metric.valueOwnerKey != null) {
        // Changing this key disposes the previous owner's content immediately; only ordinary
        // value changes for the same visible owner cross-fade.
        key(metric.valueOwnerKey) {
            if (rememberCampusReducedMotion()) {
                CampusReducedCrossfade(metric.value) { valueText(it) }
            } else AnimatedContent(
                targetState = metric.value,
                transitionSpec = {
                    fadeIn(
                        animationSpec = tween(
                            durationMillis = CampusMotion.MICRO_MS,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                    ) togetherWith fadeOut(
                        animationSpec = tween(
                            durationMillis = CampusMotion.EXIT_MS,
                            easing = CampusMotion.EaseOutStrong,
                        ),
                    )
                },
                label = "home_metric_${metric.id}",
            ) { targetValue -> valueText(targetValue) }
        }
    } else {
        valueText(metric.value)
    }
}

private object MaterialThemeFallback {
    val green = Color(0xFF2E9670)
    val amber = Color(0xFFD38B20)
    val coral = Color(0xFFD66D62)
    val blue = Color(0xFF4B91D4)
}
