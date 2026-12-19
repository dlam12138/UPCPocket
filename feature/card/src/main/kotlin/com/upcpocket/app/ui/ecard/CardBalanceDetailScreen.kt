package com.upcpocket.app.ui.ecard

import com.upcpocket.app.card.CardEditionMessages

import com.upcpocket.app.ui.components.CampusReducedCrossfade
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.CircularProgressIndicator
import com.upcpocket.app.ui.components.GlassDropdownMenu as DropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.upcpocket.app.card.CardCacheRead
import com.upcpocket.app.card.CardBalanceService
import com.upcpocket.app.card.CardMonthlySummary
import com.upcpocket.app.data.cardhistory.CardHistoryClient
import com.upcpocket.app.data.cardhistory.CardHistoryException
import com.upcpocket.app.data.cardhistory.CardHistoryFailure
import com.upcpocket.app.data.cardhistory.CardHistoryInteractiveAttempt
import com.upcpocket.app.data.ecard.CardBalanceBinding
import com.upcpocket.app.data.ecard.CardBindingAvailability
import com.upcpocket.app.data.ecard.DirectCardBalanceSample
import com.upcpocket.app.data.ecard.DirectCardSnapshot
import com.upcpocket.app.designsystem.R as DesignSystemR
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.designsystem.sanitizeCustomBackgroundOpacity
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.platform.RefreshInvalidatedException
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.theme.LocalCustomCardBackground
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UPC_BRAND_BLUE
import com.upcpocket.app.ui.components.campusTitleFocus
import com.upcpocket.app.ui.theme.isDarkTheme
import com.upcpocket.app.ui.components.AreaTrendChart
import com.upcpocket.app.ui.components.AreaTrendChartPoint
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.CampusScrollTitle
import com.upcpocket.app.ui.components.CampusScrollTitleHost
import com.upcpocket.app.ui.components.rememberCampusScrollTitle
import com.upcpocket.app.ui.components.bindScrollOffset
import com.upcpocket.app.ui.components.campusScrollTitleSource
import com.upcpocket.app.ui.components.campusScrollTitleBar
import com.upcpocket.app.ui.components.campusScrollTitleToolbar
import com.upcpocket.app.ui.components.campusScrollRestingBarTitle
import com.upcpocket.app.ui.components.campusScrollSubtitle
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.CampusTabContent
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.GlassAlertDialog
import com.upcpocket.app.ui.components.GlassButton as Button
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.concentricRoundedCornerShape
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import com.upcpocket.app.ui.components.GlassOutlinedButton as OutlinedButton
import com.upcpocket.app.ui.components.GlassTextButton as TextButton
import com.upcpocket.app.ui.components.GlassTopAppBar
import com.upcpocket.app.ui.components.MonthlyGradientBarChart
import com.upcpocket.app.ui.components.MonthlyGradientBarItem
import java.math.BigDecimal
import java.time.Instant
import java.time.Duration
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val CARD_BALANCE_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

private enum class BalanceTrendRange(val label: String, val days: Long?) {
    SEVEN_DAYS("7天", 7),
    THIRTY_DAYS("30天", 30),
    NINETY_DAYS("90天", 90),
    ALL("全部", null),
}

private data class CardBalanceCacheSnapshot(
    val binding: CardBalanceBinding?,
    val businessEpoch: Long?,
    val snapshot: DirectCardSnapshot?,
    val samples: CardCacheRead<List<DirectCardBalanceSample>>,
    val summaries: CardCacheRead<Map<YearMonth, CardMonthlySummary>>,
) {
    companion object {
        val EMPTY = CardBalanceCacheSnapshot(
            binding = null,
            businessEpoch = null,
            snapshot = null,
            samples = CardCacheRead.NoBinding,
            summaries = CardCacheRead.NoBinding,
        )
    }
}

private data class BoundCardHistoryLogin(
    val attempt: CardHistoryInteractiveAttempt,
    val binding: CardBalanceBinding,
    val businessEpoch: Long,
    val months: List<YearMonth>,
)

private data class BalanceAmountState(
    val ownerKey: String?,
    val value: String?,
)

/** Read-only detail screen for the current account's campus card balance. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardBalanceDetailScreen(
    service: CardBalanceService,
    historyClient: CardHistoryClient?,
    hasRecharge: Boolean,
    back: () -> Unit,
    accountSettings: () -> Unit,
    onOpenHistory: (() -> Unit)?,
    onOpenHistoryMonth: ((YearMonth) -> Unit)?,
    onOpenRecharge: (() -> Unit)?,
) {
    val status by service.bindingStatus.collectAsStateWithLifecycle(initialValue = service.bindingStatus())
    val sharedRefreshInProgress by service.refreshInProgress.collectAsStateWithLifecycle(
        initialValue = service.refreshInProgress.value,
    )
    val scope = rememberCoroutineScope()
    val scrollState = rememberLazyListState()

    var trendRangeName by rememberSaveable { mutableStateOf(BalanceTrendRange.THIRTY_DAYS.name) }
    val trendRange = BalanceTrendRange.entries.firstOrNull { it.name == trendRangeName }
        ?: BalanceTrendRange.THIRTY_DAYS
    var monthCount by rememberSaveable { mutableIntStateOf(6) }
    var currentMonth by remember { mutableStateOf(YearMonth.now(CARD_BALANCE_ZONE)) }
    val pageActive = LocalPluginPageActive.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scrollTitle = rememberCampusScrollTitle()
    scrollTitle.bindScrollOffset {
        if (scrollState.firstVisibleItemIndex == 0) scrollState.firstVisibleItemScrollOffset else Int.MAX_VALUE
    }
    var selectedMonthText by rememberSaveable { mutableStateOf(currentMonth.toString()) }
    var followsCurrentMonth by rememberSaveable { mutableStateOf(true) }
    val selectedMonth = runCatching { YearMonth.parse(selectedMonthText) }.getOrDefault(currentMonth)
    var selectedSampleTime by rememberSaveable { mutableStateOf<Long?>(null) }
    var cacheInitializedGeneration by rememberSaveable(service) { mutableStateOf<Long?>(null) }
    var cacheInitializedBusinessEpoch by rememberSaveable(service) { mutableStateOf<Long?>(null) }
    var pendingAutoRefreshGeneration by rememberSaveable(service) { mutableStateOf<Long?>(null) }
    var pendingAutoRefreshBusinessEpoch by rememberSaveable(service) { mutableStateOf<Long?>(null) }
    var attemptedAutoRefreshGeneration by rememberSaveable(service) { mutableStateOf<Long?>(null) }

    var refreshing by remember { mutableStateOf(false) }
    var refreshOperationId by remember { mutableIntStateOf(0) }
    var refreshJob by remember { mutableStateOf<Job?>(null) }
    var balanceMessage by remember { mutableStateOf<String?>(null) }
    var localCacheCleared by remember { mutableStateOf(false) }
    var cacheReadGeneration by remember { mutableIntStateOf(0) }
    var clearingCache by remember { mutableStateOf(false) }
    var showCacheConfirmation by rememberSaveable { mutableStateOf(false) }
    var showDataInfo by rememberSaveable { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    var syncingMonths by remember { mutableStateOf(false) }
    var monthlySyncOperationId by remember { mutableIntStateOf(0) }
    var syncProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var monthlySyncJob by remember { mutableStateOf<Job?>(null) }
    var failedMonths by remember { mutableStateOf<Set<YearMonth>>(emptySet()) }
    var monthlyMessage by remember { mutableStateOf<String?>(null) }
    var loginAttempt by remember { mutableStateOf<BoundCardHistoryLogin?>(null) }
    var cacheConfirmationOwnerKey by remember(service) { mutableStateOf<String?>(null) }
    var cacheConfirmationBusinessEpoch by remember(service) { mutableStateOf<Long?>(null) }

    LaunchedEffect(pageActive, lifecycle) {
        if (!pageActive) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = ZonedDateTime.now(CARD_BALANCE_ZONE)
                currentMonth = YearMonth.from(now)
                val nextMonth = now.toLocalDate().withDayOfMonth(1).plusMonths(1)
                    .atStartOfDay(CARD_BALANCE_ZONE)
                delay(Duration.between(now, nextMonth).toMillis().coerceAtLeast(1L))
            }
        }
    }

    val months = remember(currentMonth, monthCount) { monthlyWindow(currentMonth, monthCount) }
    val liveBindingStatus = service.bindingStatus()
    val bindingIsCurrent = status.availability == CardBindingAvailability.READY &&
        status.binding != null &&
        liveBindingStatus.availability == CardBindingAvailability.READY &&
        liveBindingStatus.binding == status.binding
    val cacheBusinessEpoch = if (bindingIsCurrent) {
        runCatching { service.revisionNow().businessEpoch }.getOrNull()
    } else {
        null
    }
    val currentOwnerKey = status.binding?.let(::cardBindingGenerationKey)
    val cacheInitializationGeneration = status.binding?.credentialGeneration?.value
        ?.takeIf { status.availability == CardBindingAvailability.READY && cacheBusinessEpoch != null }
    val cacheSnapshot = if (bindingIsCurrent && cacheBusinessEpoch != null) {
        key(status.binding, cacheBusinessEpoch, cacheReadGeneration) {
            val cacheBinding = checkNotNull(status.binding)
            val stableEpoch = checkNotNull(cacheBusinessEpoch)
            val snapshotFlow = remember(service, cacheBinding, stableEpoch, cacheReadGeneration) { service.snapshot }
            val historyFlow = remember(service, cacheBinding, stableEpoch, cacheReadGeneration) {
                service.observeBalanceHistoryRead()
            }
            val summariesFlow = remember(service, cacheBinding, stableEpoch, cacheReadGeneration, months) {
                service.observeMonthlySummariesRead(months)
            }
            val observedSnapshot by snapshotFlow.collectAsStateWithLifecycle(initialValue = null)
            val observedSamples by historyFlow.collectAsStateWithLifecycle(
                initialValue = CardCacheRead.NoBinding,
            )
            val observedSummaries by summariesFlow.collectAsStateWithLifecycle(
                initialValue = CardCacheRead.NoBinding,
            )
            CardBalanceCacheSnapshot(
                binding = cacheBinding,
                businessEpoch = stableEpoch,
                snapshot = observedSnapshot,
                samples = observedSamples,
                summaries = observedSummaries,
            )
        }
    } else {
        CardBalanceCacheSnapshot.EMPTY
    }
    val cacheBinding = status.binding
    val currentCacheEpoch = cacheBusinessEpoch
    val cacheSnapshotIsCurrent = bindingIsCurrent &&
        cacheSnapshot.binding == status.binding &&
        cacheSnapshot.businessEpoch == cacheBusinessEpoch &&
        cacheBinding != null && currentCacheEpoch != null &&
        isCurrentCardCacheOperation(service, cacheBinding, currentCacheEpoch)
    val currentBindingReady = bindingIsCurrent && cacheSnapshotIsCurrent
    val cacheConfirmationSecurityValid =
        cacheConfirmationOwnerKey != null &&
            cacheConfirmationOwnerKey == currentOwnerKey &&
            cacheConfirmationBusinessEpoch != null &&
            cacheConfirmationBusinessEpoch == cacheBusinessEpoch &&
            status.availability == CardBindingAvailability.READY &&
            bindingIsCurrent &&
            !clearingCache

    LaunchedEffect(cacheConfirmationSecurityValid) {
        if (!cacheConfirmationSecurityValid) {
            showCacheConfirmation = false
            cacheConfirmationOwnerKey = null
            cacheConfirmationBusinessEpoch = null
        }
    }

    fun rereadLocalCaches() {
        val expectedBinding = status.binding ?: return
        val expectedEpoch = cacheBusinessEpoch ?: return
        if (!currentBindingReady || clearingCache ||
            !isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
        ) return
        cacheReadGeneration++
        monthlyMessage = null
    }

    LaunchedEffect(service, status.availability, status.binding, cacheBusinessEpoch, cacheReadGeneration) {
        val expectedBinding = status.binding
        val expectedEpoch = cacheBusinessEpoch
        if (status.availability != CardBindingAvailability.READY || expectedBinding == null || expectedEpoch == null) {
            cacheInitializedGeneration = null
            cacheInitializedBusinessEpoch = null
            return@LaunchedEffect
        }
        cacheInitializedGeneration = null
        cacheInitializedBusinessEpoch = null
        try {
            service.cached()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch) &&
                !service.isCacheClearPending()
            ) {
                balanceMessage = "本机余额缓存暂不可用，可以手动刷新。"
            }
        } finally {
            if (isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)) {
                cacheInitializedGeneration = expectedBinding.credentialGeneration.value
                cacheInitializedBusinessEpoch = expectedEpoch
            }
        }
    }

    LaunchedEffect(currentMonth, months) {
        when {
            followsCurrentMonth -> selectedMonthText = currentMonth.toString()
            selectedMonth !in months && months.isNotEmpty() -> {
                selectedMonthText = months.last().toString()
                followsCurrentMonth = true
            }
        }
    }

    LaunchedEffect(cacheSnapshot.binding, cacheSnapshot.businessEpoch, cacheSnapshot.samples, trendRangeName) {
        val samples = cacheSnapshot.samples.readyValueOrNull().orEmpty()
        val visible = visibleTrendSamples(samples, trendRange, System.currentTimeMillis())
        if (visible.isNotEmpty() && visible.none { it.fetchedAt == selectedSampleTime }) {
            selectedSampleTime = visible.last().fetchedAt
        }
    }

    var previousBinding by remember { mutableStateOf<CardBalanceBinding?>(status.binding) }
    LaunchedEffect(status.availability, status.binding) {
        val bindingChanged = previousBinding != status.binding
        if (status.availability != CardBindingAvailability.READY || bindingChanged) {
            refreshJob?.cancel()
            refreshJob = null
            refreshing = false
            monthlySyncJob?.cancel()
            monthlySyncJob = null
            syncingMonths = false
            syncProgress = null
            loginAttempt?.let { login -> historyClient?.cancelInteractiveLogin(login.attempt.id) }
            loginAttempt = null
            balanceMessage = null
            monthlyMessage = null
            failedMonths = emptySet()
            refreshOperationId++
            monthlySyncOperationId++
        }
        if (bindingChanged) localCacheCleared = false
        previousBinding = status.binding
    }

    LaunchedEffect(loginAttempt, cacheBusinessEpoch, currentBindingReady) {
        val pending = loginAttempt ?: return@LaunchedEffect
        if (!currentBindingReady || !isCurrentCardCacheOperation(service, pending.binding, pending.businessEpoch)) {
            historyClient?.cancelInteractiveLogin(pending.attempt.id)
            loginAttempt = null
        }
    }

    fun beginInteractiveLogin(
        client: CardHistoryClient,
        expectedBinding: CardBalanceBinding,
        expectedEpoch: Long,
        monthsToSync: List<YearMonth>,
    ) {
        if (!isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)) return
        try {
            loginAttempt = BoundCardHistoryLogin(
                attempt = client.beginInteractiveLogin(),
                binding = expectedBinding,
                businessEpoch = expectedEpoch,
                months = monthsToSync,
            )
            monthlyMessage = "请在学校页面完成验证后继续同步。"
        } catch (failure: CardHistoryException) {
            if (!isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)) return
            if (failure.reason !in setOf(
                    CardHistoryFailure.ACCOUNT_CHANGED,
                    CardHistoryFailure.ACCOUNT_UNAVAILABLE,
                )
            ) {
                failedMonths = failedMonths + monthsToSync
            }
            monthlyMessage = when (failure.reason) {
                CardHistoryFailure.ACCOUNT_CHANGED,
                CardHistoryFailure.ACCOUNT_UNAVAILABLE -> null
                else -> "暂时无法打开学校登录页面，请稍后重试。"
            }
        }
    }

    fun syncVisibleMonths(monthsToSync: List<YearMonth> = months) {
        val client = historyClient ?: return
        val expectedBinding = status.binding ?: return
        val expectedEpoch = cacheBusinessEpoch ?: return
        if (!cacheSnapshotIsCurrent || !isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch) ||
            syncingMonths || clearingCache
        ) return
        val requestedMonths = monthsToSync.distinct().take(12)
        if (requestedMonths.isEmpty()) return
        val requestedMonthSet = requestedMonths.toSet()
        val operationId = monthlySyncOperationId + 1
        monthlySyncOperationId = operationId
        monthlyMessage = null
        failedMonths = failedMonths - requestedMonthSet
        syncingMonths = true
        syncProgress = 0 to requestedMonths.size
        monthlySyncJob = scope.launch {
            try {
                val result = service.syncMonthlySummaries(
                    client = client,
                    months = requestedMonths,
                    expectedBinding = expectedBinding,
                    expectedBusinessEpoch = expectedEpoch,
                    onProgress = { completed, total ->
                        if (monthlySyncOperationId == operationId &&
                            isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                        ) {
                            syncProgress = completed to total
                        }
                    },
                )
                if (monthlySyncOperationId != operationId ||
                    !isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                ) return@launch
                if (result.succeededMonths.isNotEmpty()) localCacheCleared = false
                failedMonths = (failedMonths - requestedMonthSet) + result.failedMonths
                monthlyMessage = when {
                    result.failedMonths.isEmpty() ->
                        "已同步 " + result.succeededMonths.size + " 个月度汇总。"
                    result.succeededMonths.isEmpty() ->
                        "本次同步未取得有效汇总，本机汇总保持不变。"
                    else ->
                        "已同步 " + result.succeededMonths.size + " / " + requestedMonths.size + " 个月，部分月份失败。"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RefreshInvalidatedException) {
                if (monthlySyncOperationId == operationId &&
                    isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                ) {
                    monthlyMessage = "账号状态已变化，请确认当前账号后再同步。"
                }
            } catch (failure: CardHistoryException) {
                if (monthlySyncOperationId != operationId ||
                    !isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                ) return@launch
                if (failure.reason == CardHistoryFailure.INTERACTION_REQUIRED) {
                    if (client.supportsInteractiveLogin) {
                        beginInteractiveLogin(client, expectedBinding, expectedEpoch, requestedMonths)
                    } else {
                        failedMonths = failedMonths + requestedMonthSet
                        monthlyMessage = "校园卡登录未完成，当前未提供网页登录入口，可尝试学校微信企业号 → 校园卡服务大厅。"
                    }
                } else if (failure.reason !in setOf(
                        CardHistoryFailure.ACCOUNT_CHANGED,
                        CardHistoryFailure.ACCOUNT_UNAVAILABLE,
                    )
                ) {
                    failedMonths = failedMonths + requestedMonthSet
                    monthlyMessage = cardHistoryFailureMessage(failure.reason)
                }
            } catch (_: Exception) {
                if (monthlySyncOperationId == operationId &&
                    isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                ) {
                    failedMonths = failedMonths + requestedMonthSet
                    monthlyMessage = "月度消费同步失败，本机汇总保持不变。"
                }
            } finally {
                if (monthlySyncOperationId == operationId) {
                    syncingMonths = false
                    syncProgress = null
                    monthlySyncJob = null
                }
            }
        }
    }

    fun refreshBalance(
        expectedBinding: CardBalanceBinding?,
        expectedEpoch: Long?,
        automatic: Boolean = false,
    ) {
        val binding = expectedBinding ?: return
        val businessEpoch = expectedEpoch ?: return
        val uiRefreshInProgress = !automatic && (refreshing || sharedRefreshInProgress)
        if (status.availability != CardBindingAvailability.READY || status.binding != binding ||
            uiRefreshInProgress || clearingCache || service.isCacheClearPending() ||
            !isCurrentCardCacheOperation(service, binding, businessEpoch)
        ) return
        val operationId = refreshOperationId + 1
        refreshOperationId = operationId
        refreshing = true
        balanceMessage = null
        refreshJob = scope.launch {
            try {
                if (automatic) {
                    service.refreshCurrentIfIdle(binding, businessEpoch) ?: return@launch
                } else {
                    service.refreshCurrent(binding, businessEpoch)
                }
                if (refreshOperationId == operationId &&
                    isCurrentCardCacheOperation(service, binding, businessEpoch)
                ) {
                    localCacheCleared = false
                    balanceMessage = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RefreshInvalidatedException) {
                // The account or cache epoch changed while the request was in flight.
            } catch (_: Exception) {
                if (refreshOperationId == operationId &&
                    isCurrentCardCacheOperation(service, binding, businessEpoch)
                ) {
                    balanceMessage = when {
                        localCacheCleared -> "查询失败，旧余额仍保持隐藏；学校服务暂不可用时请稍后重试。"
                        cacheSnapshot.snapshot?.sameOwnerAs(binding) == true ->
                            "更新失败，仍显示上次余额；学校服务暂不可用时请稍后重试。"
                        else -> "查询余额失败，请稍后重试。"
                    }
                }
            } finally {
                if (refreshOperationId == operationId) {
                    refreshing = false
                    refreshJob = null
                }
            }
        }
    }

    val requestBalanceRefresh by rememberUpdatedState<(CardBalanceBinding, Long, Boolean) -> Unit> { binding, epoch, automatic ->
        refreshBalance(binding, epoch, automatic)
    }

    LaunchedEffect(service, pageActive, lifecycle, status.availability, status.binding, cacheBusinessEpoch) {
        if (!pageActive || status.availability != CardBindingAvailability.READY) return@LaunchedEffect
        val binding = status.binding ?: return@LaunchedEffect
        val bindingGeneration = cacheInitializationGeneration ?: return@LaunchedEffect
        val expectedEpoch = cacheBusinessEpoch ?: return@LaunchedEffect
        if (!isCurrentCardCacheOperation(service, binding, expectedEpoch)) return@LaunchedEffect

        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (attemptedAutoRefreshGeneration == bindingGeneration) return@repeatOnLifecycle
            when {
                pendingAutoRefreshGeneration != bindingGeneration -> {
                    pendingAutoRefreshGeneration = bindingGeneration
                    pendingAutoRefreshBusinessEpoch = expectedEpoch
                }
                pendingAutoRefreshBusinessEpoch != expectedEpoch -> {
                    // A cache clear changed the business epoch while this page entry was waiting.
                    attemptedAutoRefreshGeneration = bindingGeneration
                    pendingAutoRefreshGeneration = null
                    pendingAutoRefreshBusinessEpoch = null
                    return@repeatOnLifecycle
                }
            }

            if (clearingCache || service.isCacheClearPending()) {
                attemptedAutoRefreshGeneration = bindingGeneration
                pendingAutoRefreshGeneration = null
                pendingAutoRefreshBusinessEpoch = null
                return@repeatOnLifecycle
            }

            snapshotFlow {
                cacheInitializedGeneration == bindingGeneration &&
                    cacheInitializedBusinessEpoch == expectedEpoch
            }.first { initialized -> initialized }

            // An existing same-binding request satisfies this entry. Other-owner work may finish
            // first, but the automatic request itself only starts through the non-queuing gate.
            val mayStart = service.awaitRefreshIdleFor(binding, expectedEpoch)
            if (!mayStart) {
                attemptedAutoRefreshGeneration = bindingGeneration
                pendingAutoRefreshGeneration = null
                pendingAutoRefreshBusinessEpoch = null
                return@repeatOnLifecycle
            }

            if (service.bindingStatus().binding != binding) return@repeatOnLifecycle
            if (clearingCache || service.isCacheClearPending() ||
                !isCurrentCardCacheOperation(service, binding, expectedEpoch)
            ) {
                if (service.bindingStatus().binding == binding &&
                    runCatching { service.revisionNow().businessEpoch != expectedEpoch }.getOrDefault(true)
                ) {
                    attemptedAutoRefreshGeneration = bindingGeneration
                    pendingAutoRefreshGeneration = null
                    pendingAutoRefreshBusinessEpoch = null
                }
                return@repeatOnLifecycle
            }

            attemptedAutoRefreshGeneration = bindingGeneration
            pendingAutoRefreshGeneration = null
            pendingAutoRefreshBusinessEpoch = null
            requestBalanceRefresh(binding, expectedEpoch, true)
        }
    }

    fun openCacheClearConfirmation() {
        val binding = status.binding ?: return
        val expectedEpoch = cacheBusinessEpoch ?: return
        if (!currentBindingReady || clearingCache ||
            !isCurrentCardCacheOperation(service, binding, expectedEpoch)
        ) return
        cacheConfirmationOwnerKey = cardBindingGenerationKey(binding)
        cacheConfirmationBusinessEpoch = expectedEpoch
        showCacheConfirmation = true
    }

    fun clearCacheNow() {
        val binding = status.binding ?: return
        val expectedEpoch = cacheConfirmationBusinessEpoch ?: return
        if (!cacheConfirmationSecurityValid ||
            !isCurrentCardCacheOperation(service, binding, expectedEpoch)
        ) return
        localCacheCleared = true
        balanceMessage = null
        monthlyMessage = null
        failedMonths = emptySet()
        refreshOperationId++
        monthlySyncOperationId++
        refreshJob?.cancel()
        refreshJob = null
        refreshing = false
        monthlySyncJob?.cancel()
        monthlySyncJob = null
        syncingMonths = false
        syncProgress = null
        loginAttempt?.let { login -> historyClient?.cancelInteractiveLogin(login.attempt.id) }
        loginAttempt = null
        clearingCache = true
        scope.launch {
            try {
                service.clearCache(binding, expectedEpoch)
                cacheReadGeneration++
                localCacheCleared = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RefreshInvalidatedException) {
                localCacheCleared = false
            } catch (_: Exception) {
                balanceMessage = "缓存清理未完成。旧余额在本次运行中已隐藏，请重试清除。学校账号仍保留。"
            } finally {
                clearingCache = false
            }
        }
    }

    DisposableEffect(service, historyClient) {
        onDispose {
            refreshJob?.cancel()
            monthlySyncJob?.cancel()
            loginAttempt?.let { login -> historyClient?.cancelInteractiveLogin(login.attempt.id) }
        }
    }

    val snapshot = cacheSnapshot.snapshot?.takeIf {
        currentBindingReady && !localCacheCleared && status.binding?.let(it::sameOwnerAs) == true
    }
    val displayOwnerKey = status.binding
        .takeIf { currentBindingReady && !localCacheCleared && !clearingCache }
        ?.let(::cardBindingGenerationKey)
    val snapshotIsHistorical = snapshot != null &&
        status.binding?.credentialGeneration?.value != snapshot.credentialGeneration
    val historyReadMessage = when {
        !currentBindingReady -> null
        clearingCache -> "正在清理缓存，旧曲线已隐藏。"
        localCacheCleared -> "缓存清理未完成，旧曲线已隐藏。"
        else -> when (cacheSnapshot.samples) {
            CardCacheRead.NoBinding -> "正在读取本机曲线缓存。"
            CardCacheRead.ClearPending -> "正在清理缓存，旧曲线已隐藏。"
            CardCacheRead.ReadError ->
                "本机曲线缓存读取失败。先重新读取；若仍失败，可从右上角菜单清除缓存后再刷新余额。"
            is CardCacheRead.Ready -> null
        }
    }
    val allSamples = remember(currentBindingReady, localCacheCleared, cacheSnapshot.samples) {
        if (currentBindingReady && !localCacheCleared) {
            cacheSnapshot.samples.readyValueOrNull().orEmpty().sortedBy { it.fetchedAt }
        } else {
            emptyList()
        }
    }
    val nowMinuteBucket = System.currentTimeMillis() / 60_000L
    val visibleSamples = remember(allSamples, trendRange, nowMinuteBucket) {
        visibleTrendSamples(allSamples, trendRange, System.currentTimeMillis())
    }
    val monthlyReadMessage = when {
        !currentBindingReady -> null
        clearingCache -> "正在清理缓存，旧月度汇总已隐藏。"
        localCacheCleared -> "缓存清理未完成，旧月度汇总已隐藏。"
        else -> when (cacheSnapshot.summaries) {
            CardCacheRead.NoBinding -> "正在读取本机月度汇总。"
            CardCacheRead.ClearPending -> "正在清理缓存，旧月度汇总已隐藏。"
            CardCacheRead.ReadError ->
                "本机月度汇总读取失败。先重新读取；若仍失败，可从右上角菜单清除缓存后再同步。"
            is CardCacheRead.Ready -> null
        }
    }
    val visibleSummaries: Map<YearMonth, CardMonthlySummary> = if (currentBindingReady && !localCacheCleared) {
        cacheSnapshot.summaries.readyValueOrNull().orEmpty()
    } else {
        emptyMap()
    }
    val selectedSummary = visibleSummaries[selectedMonth]
    val latestSummaryTime = visibleSummaries.values.maxOfOrNull { it.fetchedAt }
    val canOpenHistory = onOpenHistory != null && currentBindingReady
    val canOpenSelectedMonthHistory = onOpenHistoryMonth != null && currentBindingReady
    val monthlyReadAllowsSync = cacheSnapshot.summaries is CardCacheRead.Ready
    val canSyncMonths = historyClient != null && currentBindingReady && !localCacheCleared &&
        !clearingCache && monthlyReadAllowsSync
    val lodyGlass = LocalUiStyle.current.usesLodyGlass
    CampusScrollTitleHost(scrollTitle) {
        LodyGlassScaffold(
            containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
            backdropActive = pageActive,
            topBar = {
                GlassTopAppBar(
                    modifier = Modifier.campusScrollTitleToolbar(scrollTitle),
                    title = {
                        Box(Modifier.fillMaxWidth().campusScrollTitleBar(scrollTitle), contentAlignment = Alignment.Center) {
                            Text(
                                text = "校园卡余额",
                                modifier = Modifier
                                    .campusTitleFocus(active = pageActive)
                                    .campusScrollRestingBarTitle(scrollTitle, centerAtStart = true),
                                onTextLayout = scrollTitle::onTargetTextLayout,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = back,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    },
                    actions = {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "更多操作")
                            }
                            DropdownMenu(
                                useGlass = lodyGlass,
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("数据说明") },
                                    leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        showDataInfo = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("清除余额缓存") },
                                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        openCacheClearConfirmation()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("学校账号设置") },
                                    leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        accountSettings()
                                    },
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                )
            },
        ) { innerPadding ->
            LazyColumn(
                state = scrollState,
                modifier = Modifier.fillMaxSize().then(if (lodyGlass) Modifier else Modifier.padding(innerPadding)),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = (if (lodyGlass) innerPadding.calculateTopPadding() else 0.dp) + 12.dp,
                    bottom = (if (lodyGlass) innerPadding.calculateBottomPadding() else 0.dp) + 32.dp,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "balance_detail_content", contentType = "balance_detail") {
                    Column(
                        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        key(displayOwnerKey) {
                            BalanceHeroCard(
                                ownerKey = displayOwnerKey,
                                scrollTitle = scrollTitle,
                                snapshot = snapshot,
                                availability = status.availability,
                                refreshing = refreshing || sharedRefreshInProgress,
                                clearingCache = clearingCache,
                                historical = snapshotIsHistorical,
                                message = balanceMessage,
                                currentMonth = currentMonth,
                                onRefresh = { refreshBalance(status.binding, cacheBusinessEpoch) },
                                onAccountSettings = accountSettings,
                            )
                        }

                        if (hasRecharge || canOpenHistory) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (hasRecharge && onOpenRecharge != null) {
                                    Button(
                                        onClick = onOpenRecharge,
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) {
                                        Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(7.dp))
                                        Text("微信充值")
                                    }
                                }
                                if (canOpenHistory && onOpenHistory != null) {
                                    OutlinedButton(
                                        onClick = {
                                            val expectedBinding = status.binding
                                            val expectedEpoch = cacheBusinessEpoch
                                            if (expectedBinding != null && expectedEpoch != null &&
                                                cacheSnapshotIsCurrent &&
                                                isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                                            ) {
                                                onOpenHistory()
                                            }
                                        },
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.ReceiptLong,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text("交易流水")
                                    }
                                }
                            }
                        }

                        key(displayOwnerKey) {
                            BalanceTrendCard(
                                allSamples = allSamples,
                                selectedSampleTime = selectedSampleTime,
                                emptyMessage = historyReadMessage ?: if (currentBindingReady) {
                                    "点击上方刷新按钮查询余额后，将在此自动记录余额变化"
                                } else {
                                    cardBindingStatusText(status.availability)
                                },
                                range = trendRange,
                                currentMonth = currentMonth,
                                cacheReadFailed = cacheSnapshot.samples == CardCacheRead.ReadError,
                                onRangeChanged = { trendRangeName = it.name },
                                onReReadCache = ::rereadLocalCaches,
                                onSelect = { index ->
                                    val expectedBinding = cacheSnapshot.binding
                                    val expectedEpoch = cacheSnapshot.businessEpoch
                                    if (expectedBinding != null && expectedEpoch != null && cacheSnapshotIsCurrent &&
                                        isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                                    ) {
                                        visibleSamples.getOrNull(index)?.let { selectedSampleTime = it.fetchedAt }
                                    }
                                },
                            )
                        }

                        key(displayOwnerKey) {
                            MonthlySpendingCard(
                                months = months,
                                selectedMonth = selectedMonth,
                                summaries = visibleSummaries,
                                selectedSummary = selectedSummary,
                                latestSummaryTime = latestSummaryTime,
                                canSync = canSyncMonths,
                                canOpenHistory = canOpenSelectedMonthHistory,
                                accountReady = currentBindingReady,
                                syncing = syncingMonths,
                                progress = syncProgress,
                                failedMonths = failedMonths,
                                message = monthlyMessage,
                                cacheReadMessage = monthlyReadMessage,
                                cacheReadFailed = cacheSnapshot.summaries == CardCacheRead.ReadError,
                                onReReadCache = ::rereadLocalCaches,
                                currentMonth = currentMonth,
                                onSelectMonth = { month ->
                                    val expectedBinding = cacheSnapshot.binding
                                    val expectedEpoch = cacheSnapshot.businessEpoch
                                    if (expectedBinding != null && expectedEpoch != null && cacheSnapshotIsCurrent &&
                                        isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                                    ) {
                                        selectedMonthText = month.toString()
                                        followsCurrentMonth = month == currentMonth
                                    }
                                },
                                onChangeRange = { count -> monthCount = count },
                                onSync = { month ->
                                    if (month == null) syncVisibleMonths() else syncVisibleMonths(listOf(month))
                                },
                                onOpenSelectedMonth = {
                                    val expectedBinding = status.binding
                                    val expectedEpoch = cacheBusinessEpoch
                                    if (selectedMonth in months && canOpenSelectedMonthHistory &&
                                        expectedEpoch != null && expectedBinding != null &&
                                        isCurrentCardCacheOperation(service, expectedBinding, expectedEpoch)
                                    ) {
                                        onOpenHistoryMonth?.invoke(selectedMonth)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    GlassAlertDialog(
        visible = showDataInfo,
        onDismissRequest = { showDataInfo = false },
        title = { Text("数据说明") },
        text = {
            Text(
                "总余额包含卡内余额与过渡余额。桌面组件约每 30 分钟自动更新，系统省电时可能延迟。" +
                    "余额来自学校校园卡接口，学号和金额使用 HTTP 明文传输。余额、曲线和月度汇总保存在本机应用私有目录，" +
                    "不参与系统备份，未单独加密。月度数据只保存汇总数字，不保存单笔流水或登录令牌。",
            )
        },
        confirmButton = {
            TextButton(onClick = { showDataInfo = false }) { Text("知道了") }
        },
    )

    if (cacheConfirmationSecurityValid) {
        GlassAlertDialog(
            visible = showCacheConfirmation,
            onDismissRequest = { if (!clearingCache) showCacheConfirmation = false },
            title = { Text("清除余额缓存？") },
            text = { Text("将删除余额快照、采样曲线和月度汇总。学校账号不会删除。") },
            confirmButton = {
                Button(
                    enabled = showCacheConfirmation,
                    onClick = {
                        showCacheConfirmation = false
                        clearCacheNow()
                    },
                ) {
                    Text("清除缓存")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCacheConfirmation = false },
                    enabled = showCacheConfirmation,
                ) {
                    Text("取消")
                }
            },
        )
    }

    loginAttempt?.takeIf { login ->
        currentBindingReady &&
            isCurrentCardCacheOperation(service, login.binding, login.businessEpoch)
    }?.let { login ->
        CardHistoryLoginDialog(
            client = checkNotNull(historyClient),
            attempt = login.attempt,
            onSuccess = {
                if (loginAttempt?.attempt?.id == login.attempt.id && isCurrentCardCacheOperation(service, login.binding, login.businessEpoch)) {
                    loginAttempt = null
                    syncVisibleMonths(login.months)
                }
            },
            onFailure = { reason ->
                if (loginAttempt?.attempt?.id == login.attempt.id && isCurrentCardCacheOperation(service, login.binding, login.businessEpoch)) {
                    loginAttempt = null
                    if (reason !in setOf(
                            CardHistoryFailure.ACCOUNT_CHANGED,
                            CardHistoryFailure.ACCOUNT_UNAVAILABLE,
                        )
                    ) {
                        failedMonths = failedMonths + login.months
                    }
                    monthlyMessage = when (reason) {
                        CardHistoryFailure.ACCOUNT_CHANGED,
                        CardHistoryFailure.ACCOUNT_UNAVAILABLE -> null
                        CardHistoryFailure.NETWORK -> "学校服务暂时无法连接，请稍后重试。"
                        CardHistoryFailure.PROTOCOL -> "学校登录结果未通过校验，请重新开始网页登录。"
                        CardHistoryFailure.IDENTITY_MISMATCH -> "学校返回的学号与当前账号不一致，请核对学校账号。"
                        CardHistoryFailure.INVALID_CREDENTIALS -> "学校未完成登录，请检查学校账号后重试。"
                        CardHistoryFailure.ACCESS_DENIED -> CardEditionMessages.loginDenied
                        CardHistoryFailure.UPSTREAM -> "学校登录服务暂不可用，请稍后重试。"
                        else -> "学校登录没有完成，请重新开始。"
                    }
                }
            },
            onClose = {
                if (loginAttempt?.attempt?.id == login.attempt.id) {
                    loginAttempt = null
                    if (isCurrentCardCacheOperation(service, login.binding, login.businessEpoch)) {
                        failedMonths = failedMonths + login.months
                        monthlyMessage = "已取消学校验证，月度消费未同步。"
                    }
                }
            },
        )
    }
}

@Composable
private fun BalanceHeroCard(
    ownerKey: String?,
    scrollTitle: CampusScrollTitle,
    snapshot: DirectCardSnapshot?,
    availability: CardBindingAvailability,
    refreshing: Boolean,
    clearingCache: Boolean,
    historical: Boolean,
    message: String?,
    currentMonth: YearMonth,
    onRefresh: () -> Unit,
    onAccountSettings: () -> Unit,
) {
    val dark = isDarkTheme()
    val isUpc = LocalUiStyle.current == UiStyle.UPC
    val isCommaGlass = LocalUiStyle.current == UiStyle.COMMA_GLASS
    val customCardBackground = LocalCustomCardBackground.current
    val hasCustomCardBackground = customCardBackground != null
    val shape = MaterialTheme.shapes.large
    val heroBackgroundModifier = when {
        hasCustomCardBackground -> Modifier.background(
            Brush.linearGradient(
                listOf(Color(0xFF0E1D2F), Color(0xFF132433), Color(0xFF14181F)),
            ),
        )
        isCommaGlass -> Modifier
        isUpc -> {
            if (dark) {
                Modifier.background(
                    Brush.linearGradient(
                        listOf(Color(0xFF10304D), Color(0xFF131D29), Color(0xFF14161A)),
                    ),
                )
            } else {
                Modifier.background(
                    Brush.linearGradient(
                        listOf(Color(0xFFF1F6FB), Color(0xFFFAFCFE), Color.White),
                    ),
                )
            }
        }
        else -> {
            val colors = if (dark) {
                listOf(Color(0xFF064A3B), Color(0xFF0A4860))
            } else {
                listOf(Color(0xFF0B6B4A), Color(0xFF0E7474))
            }
            Modifier.background(Brush.linearGradient(colors))
        }
    }
    val primaryTextColor = when {
        hasCustomCardBackground -> Color.White
        isCommaGlass -> MaterialTheme.colorScheme.onSurface
        isUpc && dark -> MaterialTheme.colorScheme.onSurface
        isUpc -> UPC_BRAND_BLUE
        else -> Color.White
    }
    val secondaryTextColor = when {
        hasCustomCardBackground -> Color.White.copy(alpha = 0.90f)
        isCommaGlass -> MaterialTheme.colorScheme.onSurfaceVariant
        isUpc -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> Color.White.copy(alpha = 0.92f)
    }
    val currencySymbolColor = when {
        hasCustomCardBackground -> Color.White.copy(alpha = 0.92f)
        isCommaGlass -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
        isUpc && dark -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
        isUpc -> UPC_BRAND_BLUE.copy(alpha = 0.80f)
        else -> Color.White.copy(alpha = 0.92f)
    }
    val refreshTint = when {
        hasCustomCardBackground -> Color.White
        isCommaGlass -> MaterialTheme.colorScheme.primary
        isUpc -> MaterialTheme.colorScheme.primary
        else -> Color.White
    }
    val watermarkTint = if (dark) MaterialTheme.colorScheme.primary else UPC_BRAND_BLUE
    val badgeBackground = if (dark || hasCustomCardBackground) Color(0xFFE6F0FA) else MaterialTheme.colorScheme.surface
    val badgeBorder = if (dark || hasCustomCardBackground) {
        Modifier.border(0.5.dp, Color.White.copy(alpha = 0.24f), CircleShape)
    } else {
        Modifier.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
    }
    val pillBackground = when {
        hasCustomCardBackground -> Color.Black.copy(alpha = 0.30f)
        isCommaGlass -> MaterialTheme.colorScheme.secondaryContainer
        isUpc && dark -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
        isUpc -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color.White.copy(alpha = 0.16f)
    }
    val pillBorder = when {
        hasCustomCardBackground -> Modifier.border(
            0.5.dp,
            Color.White.copy(alpha = 0.28f),
            RoundedCornerShape(999.dp),
        )
        isUpc && dark -> Modifier.border(
            0.5.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.38f),
            RoundedCornerShape(999.dp),
        )
        isUpc -> Modifier.border(
            0.5.dp,
            UPC_BRAND_BLUE.copy(alpha = 0.16f),
            RoundedCornerShape(999.dp),
        )
        else -> Modifier
    }
    val pillTextColor = when {
        hasCustomCardBackground -> Color.White
        isCommaGlass -> MaterialTheme.colorScheme.onSecondaryContainer
        isUpc && dark -> MaterialTheme.colorScheme.onSecondaryContainer
        isUpc -> UPC_BRAND_BLUE
        else -> Color.White
    }
    val messageColor = if ((isUpc || isCommaGlass) && !hasCustomCardBackground) MaterialTheme.colorScheme.error else Color.White
    val visible = snapshot?.takeIf { availability == CardBindingAvailability.READY }
    val visibleFetchedAt = visible?.let { formatCardTimestamp(it.fetchedAt, currentMonth) }
    val statusText = when {
        clearingCache -> "正在清除缓存"
        refreshing && visible != null && historical -> "正在更新 · 历史缓存采集于 " + visibleFetchedAt
        refreshing && visible != null -> "正在更新 · 保留上次余额"
        message != null && visible != null && historical -> "更新失败 · 历史缓存采集于 " + visibleFetchedAt
        message != null && visible != null -> "更新失败 · 保留上次余额"
        visible != null && historical -> "历史缓存 · 采集于 " + visibleFetchedAt
        visible != null -> "采集于 " + visibleFetchedAt
        refreshing -> "正在查询余额"
        message != null -> "查询未完成"
        availability == CardBindingAvailability.READY -> "尚未查询"
        else -> cardBindingStatusText(availability)
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(heroBackgroundModifier),
        ) {
            if (customCardBackground != null) {
                val clampedOpacity = sanitizeCustomBackgroundOpacity(customCardBackground.opacity)
                Image(
                    bitmap = customCardBackground.image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = clampedOpacity }
                        .testTag("card_balance_custom_background"),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.22f),
                                    Color.Black.copy(alpha = 0.44f),
                                ),
                            ),
                        ),
                )
            } else if (isUpc) {
                Image(
                    painter = painterResource(DesignSystemR.drawable.upc_emblem),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(watermarkTint),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = 28.dp)
                        .size(184.dp)
                        .graphicsLayer { alpha = if (dark) 0.10f else 0.065f }
                        .testTag("card_balance_upc_emblem"),
                )
            } else if (!isCommaGlass) {
                Canvas(Modifier.matchParentSize()) {
                    drawCircle(
                        color = Color.White.copy(alpha = if (dark) 0.10f else 0.13f),
                        radius = size.minDimension * 0.34f,
                        center = Offset(size.width * 0.91f, size.height * 0.24f),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.08f),
                        radius = size.minDimension * 0.24f,
                        center = Offset(size.width * 0.93f, size.height * 0.26f),
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isUpc) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(badgeBackground)
                                .then(badgeBorder)
                                .testTag("card_balance_upc_emblem_badge"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(DesignSystemR.drawable.upc_emblem),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AccountBalanceWallet,
                            contentDescription = null,
                            tint = primaryTextColor,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "校园卡余额",
                        modifier = Modifier.campusScrollTitleSource(scrollTitle),
                        onTextLayout = scrollTitle::onSourceTextLayout,
                        style = MaterialTheme.typography.titleMedium,
                        color = primaryTextColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = onRefresh,
                        enabled = availability == CardBindingAvailability.READY && !refreshing && !clearingCache,
                    ) {
                        if (refreshing) {
                            val transition = rememberInfiniteTransition(label = "Card balance refresh")
                            val rotation by transition.animateFloat(
                                initialValue = 0f,
                                targetValue = 360f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(durationMillis = 900, easing = LinearEasing),
                                ),
                                label = "Card balance refresh rotation",
                            )
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "刷新余额",
                                tint = refreshTint,
                                modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = rotation },
                            )
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = "刷新余额", tint = refreshTint)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "¥",
                        style = MaterialTheme.typography.headlineSmall,
                        color = currencySymbolColor,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                    val amountOffsetPx = with(LocalDensity.current) { 4.dp.roundToPx() }
                    val amountState = BalanceAmountState(ownerKey, visible?.totalBalanceText)
                    val reducedContent: @Composable (BalanceAmountState) -> Unit = { amount ->
                        Text(
                            text = amount.value ?: "--",
                            style = MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp),
                            color = primaryTextColor,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                    }
                    if (rememberCampusReducedMotion()) {
                        key(ownerKey, amountState.value != null) {
                            if (ownerKey == null || amountState.value == null) {
                                reducedContent(amountState)
                            } else {
                                CampusReducedCrossfade(amountState) { reducedContent(it) }
                            }
                        }
                    } else AnimatedContent(
                        targetState = amountState,
                        transitionSpec = {
                            val sameOwner = initialState.ownerKey != null &&
                                initialState.ownerKey == targetState.ownerKey && targetState.value != null
                            if (sameOwner) {
                                balanceBodyTransition(amountOffsetPx)
                            } else {
                                EnterTransition.None togetherWith ExitTransition.None
                            }
                        },
                        label = "Card balance amount",
                    ) { amount -> reducedContent(amount) }
                }

                if (visible?.transitionCents?.let { it != 0L } == true) {
                    Text(
                        text = "卡内 ¥" + visible.balanceText + " · 过渡 ¥" + visible.transitionText,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryTextColor,
                        modifier = Modifier.weight(1f).campusScrollSubtitle(scrollTitle),
                    )
                    if (availability == CardBindingAvailability.READY) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(pillBackground)
                                .then(pillBorder)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "本人校园卡",
                                style = MaterialTheme.typography.labelSmall,
                                color = pillTextColor,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (availability == CardBindingAvailability.NO_ACCOUNT ||
                    availability == CardBindingAvailability.NEEDS_RECONFIGURATION
                ) {
                    Button(
                        onClick = onAccountSettings,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (availability == CardBindingAvailability.NO_ACCOUNT) "设置学校账号" else "重新设置学校账号",
                        )
                    }
                }

                if (message != null) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = messageColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun BalanceTrendCard(
    allSamples: List<DirectCardBalanceSample>,
    selectedSampleTime: Long?,
    emptyMessage: String,
    range: BalanceTrendRange,
    currentMonth: YearMonth,
    cacheReadFailed: Boolean,
    onRangeChanged: (BalanceTrendRange) -> Unit,
    onReReadCache: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val tabInput = rememberCampusTabInput()
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.ShowChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("余额曲线", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }

            CampusSegmentedTabs(
                input = tabInput,
                tabs = BalanceTrendRange.entries.map { it.label },
                selectedIndex = BalanceTrendRange.entries.indexOf(range),
                onSelect = { index -> BalanceTrendRange.entries.getOrNull(index)?.let(onRangeChanged) },
                modifier = Modifier.fillMaxWidth(),
            )

            val trendContent: @Composable (BalanceTrendRange) -> Unit = { contentRange ->
                val samples = remember(allSamples, contentRange) {
                    visibleTrendSamples(allSamples, contentRange, System.currentTimeMillis())
                }
                val selectedIndex = samples.indexOfLast { it.fetchedAt == selectedSampleTime }
                    .takeIf { it >= 0 } ?: samples.lastIndex
                val selectedSample = samples.getOrNull(selectedIndex)
                val selectedTime = selectedSample?.let { selectedSampleTimeLabel(it.fetchedAt, currentMonth) }
                val points = remember(samples) {
                    samples.map { sample ->
                        AreaTrendChartPoint(
                            label = sampleAxisLabel(sample.fetchedAt),
                            value = totalBalanceYuan(sample),
                        )
                    }
                }
                val isCurrentRange = contentRange == range

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedSample != null && selectedTime != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                selectedTime,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "¥" + formatTotalBalance(selectedSample),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                        if (selectedSample.transitionCents != 0L) {
                            Text(
                                text = "含过渡 ¥" + formatFen(selectedSample.transitionCents),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        AreaTrendChart(
                            points = points,
                            selectedIndex = selectedIndex.coerceAtLeast(0),
                            onSelect = onSelect.takeIf { isCurrentRange && samples.isNotEmpty() },
                            lineColor = MaterialTheme.colorScheme.tertiary,
                        )
                        if (samples.isEmpty()) {
                            Text(
                                text = emptyMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .clip(concentricRoundedCornerShape(20.dp, 12.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }

                    if (cacheReadFailed) {
                        OutlinedButton(
                            onClick = onReReadCache,
                            enabled = isCurrentRange,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                        ) {
                            Text("重新读取本机缓存")
                        }
                    }

                    if (samples.isNotEmpty()) {
                        Slider(
                            value = if (samples.size == 1) 1f else selectedIndex.coerceAtLeast(0).toFloat(),
                            onValueChange = { value -> if (isCurrentRange) onSelect(value.roundToInt()) },
                            valueRange = 0f..(samples.size - 1).coerceAtLeast(1).toFloat(),
                            steps = (samples.size - 2).coerceAtLeast(0),
                            enabled = isCurrentRange && samples.size > 1,
                            modifier = Modifier.semantics { contentDescription = "拖动查看各次采集余额" },
                        )
                    }
                }
            }
            CampusTabContent(
                targetState = range,
                index = { BalanceTrendRange.entries.indexOf(it) },
                input = tabInput,
            ) { contentRange -> trendContent(contentRange) }
        }
    }
}

@Composable
private fun MonthlySpendingCard(
    months: List<YearMonth>,
    selectedMonth: YearMonth,
    summaries: Map<YearMonth, CardMonthlySummary>,
    selectedSummary: CardMonthlySummary?,
    latestSummaryTime: Long?,
    canSync: Boolean,
    canOpenHistory: Boolean,
    accountReady: Boolean,
    syncing: Boolean,
    progress: Pair<Int, Int>?,
    failedMonths: Set<YearMonth>,
    message: String?,
    cacheReadMessage: String?,
    cacheReadFailed: Boolean,
    onReReadCache: () -> Unit,
    currentMonth: YearMonth,
    onSelectMonth: (YearMonth) -> Unit,
    onChangeRange: (Int) -> Unit,
    onSync: (YearMonth?) -> Unit,
    onOpenSelectedMonth: () -> Unit,
) {
    val selectedFailed = selectedMonth in failedMonths
    val tabInput = rememberCampusTabInput()

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.BarChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "每月消费",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                CampusSegmentedTabs(
                    input = tabInput,
                    tabs = listOf("半年", "一年"),
                    selectedIndex = if (months.size == 6) 0 else 1,
                    onSelect = { index -> onChangeRange(if (index == 0) 6 else 12) },
                    modifier = Modifier.widthIn(max = 148.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = selectedMonth.year.toString() + "年" + selectedMonth.monthValue + "月",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = selectedSummary?.let { "¥" + formatFen(it.expenseFen) } ?: "--",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedSummary == null) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }

                when {
                    selectedFailed && canSync -> {
                        OutlinedButton(
                            onClick = { onSync(selectedMonth) },
                            enabled = !syncing,
                            modifier = Modifier.height(42.dp),
                        ) {
                            Text(if (syncing) syncProgressLabel(progress) else "重试同步", maxLines = 1)
                        }
                    }
                    selectedSummary != null && canOpenHistory -> {
                        Button(
                            onClick = onOpenSelectedMonth,
                            modifier = Modifier.height(42.dp),
                        ) {
                            Text(
                                selectedSummary.transactionCount?.let { "$it 笔交易" } ?: "查看流水",
                                maxLines = 1,
                            )
                        }
                    }
                    selectedSummary == null && canSync -> {
                        OutlinedButton(
                            onClick = { onSync(selectedMonth) },
                            enabled = !syncing,
                            modifier = Modifier.height(42.dp),
                        ) {
                            Text(if (syncing) syncProgressLabel(progress) else "同步月度消费", maxLines = 1)
                        }
                    }
                    else -> Text(
                        text = monthlyUnavailableHint(selectedSummary, canSync, accountReady),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(max = 116.dp),
                    )
                }
            }

            if (selectedSummary != null) {
                Text(
                    text = if (selectedFailed) {
                        "同步未完成，保留原汇总 · 原同步于 " +
                            formatCardTimestamp(selectedSummary.fetchedAt, currentMonth)
                    } else {
                        "同步于 " + formatCardTimestamp(selectedSummary.fetchedAt, currentMonth)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selectedFailed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (selectedSummary != null && selectedSummary.transactionCount == null && selectedSummary.incomeFen > 0L) {
                Text(
                    text = "收入 ¥" + formatFen(selectedSummary.incomeFen),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (selectedSummary != null && selectedSummary.transactionCount == 0) {
                Text(
                    text = "已同步 · 0 笔交易",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (selectedSummary == null) {
                Text(
                    text = cacheReadMessage ?: if (selectedFailed) "该月同步失败，未取得有效汇总。" else "尚未同步该月消费。",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selectedFailed || cacheReadFailed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (cacheReadFailed) {
                OutlinedButton(
                    onClick = onReReadCache,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                ) {
                    Text("重新读取本机缓存")
                }
            }

            val chartContent: @Composable (Int) -> Unit = { contentMonthCount ->
                val chartMonths = remember(currentMonth, contentMonthCount) {
                    monthlyWindow(currentMonth, contentMonthCount)
                }
                val chartItems = remember(chartMonths, summaries, failedMonths, currentMonth) {
                    monthlyChartItems(chartMonths, summaries, failedMonths, currentMonth)
                }
                val chartSelectedIndex = chartMonths.indexOf(selectedMonth)
                    .takeIf { it >= 0 } ?: chartMonths.lastIndex
                MonthlyGradientBarChart(
                    items = chartItems,
                    selectedIndex = chartSelectedIndex.coerceAtLeast(0),
                    onSelect = { index ->
                        if (contentMonthCount == months.size) {
                            chartMonths.getOrNull(index)?.let(onSelectMonth)
                        }
                    },
                    barColor = MaterialTheme.colorScheme.tertiary,
                )
            }
            CampusTabContent(
                targetState = months.size,
                index = { if (it == 6) 0 else 1 },
                input = tabInput,
            ) { contentMonthCount -> chartContent(contentMonthCount) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary),
                )
                Text(
                    text = buildString {
                        append("月消费 · 元")
                        latestSummaryTime?.let {
                            append(" · 最近同步 " + formatCardTimestamp(it, currentMonth))
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(
                    onClick = { onSync(null) },
                    enabled = canSync && !syncing,
                ) {
                    if (syncing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = "同步月度消费")
                    }
                }
            }

            if (syncing) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        text = "正在同步 " + syncProgressLabel(progress),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (message != null) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (failedMonths.isNotEmpty()) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun monthlyWindow(currentMonth: YearMonth, count: Int): List<YearMonth> =
    (count - 1 downTo 0).map { monthsBack -> currentMonth.minusMonths(monthsBack.toLong()) }

private fun monthlyChartItems(
    months: List<YearMonth>,
    summaries: Map<YearMonth, CardMonthlySummary>,
    failedMonths: Set<YearMonth>,
    currentMonth: YearMonth,
): List<MonthlyGradientBarItem> = months.map { month ->
    val summary = summaries[month]
    MonthlyGradientBarItem(
        label = month.monthValue.toString(),
        value = summary?.let { fenToYuan(it.expenseFen).toFloat() },
        contentDescription = if (summary == null) {
            month.year.toString() + "年" + month.monthValue + "月，尚未获取" +
                if (month in failedMonths) "，本次同步失败" else ""
        } else {
            month.year.toString() + "年" + month.monthValue + "月，支出 " +
                formatFen(summary.expenseFen) + " 元" +
                if (month in failedMonths) {
                    "，同步未完成，保留原汇总；原同步于 " +
                        formatCardTimestamp(summary.fetchedAt, currentMonth)
                } else {
                    ""
                }
        },
    )
}

private fun balanceBodyTransition(offsetPx: Int) =
    (
        fadeIn(tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong)) +
            slideInVertically(
                animationSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                initialOffsetY = { offsetPx },
            )
        ) togetherWith (
        fadeOut(tween(CampusMotion.EXIT_MS, easing = CampusMotion.EaseOutStrong)) +
            slideOutVertically(
                animationSpec = tween(CampusMotion.EXIT_MS, easing = CampusMotion.EaseOutStrong),
                targetOffsetY = { -offsetPx },
            )
        )

private fun visibleTrendSamples(
    samples: List<DirectCardBalanceSample>,
    range: BalanceTrendRange,
    nowMillis: Long,
): List<DirectCardBalanceSample> {
    val cutoff = range.days?.let { nowMillis - it * 24 * 60 * 60 * 1000L }
    return samples
        .asSequence()
        .filter { cutoff == null || it.fetchedAt >= cutoff }
        .sortedBy { it.fetchedAt }
        .toList()
}

private fun totalBalanceYuan(sample: DirectCardBalanceSample): Double =
    BigDecimal.valueOf(sample.balanceCents, 2)
        .add(BigDecimal.valueOf(sample.transitionCents, 2))
        .toDouble()

private fun fenToYuan(fen: Long): Double = BigDecimal.valueOf(fen, 2).toDouble()

private fun formatTotalBalance(sample: DirectCardBalanceSample): String =
    BigDecimal.valueOf(sample.balanceCents, 2)
        .add(BigDecimal.valueOf(sample.transitionCents, 2))
        .setScale(2)
        .toPlainString()

private fun formatFen(value: Long): String = BigDecimal.valueOf(value, 2).setScale(2).toPlainString()

private fun selectedSampleTimeLabel(epochMillis: Long, currentMonth: YearMonth): String {
    val date = Instant.ofEpochMilli(epochMillis).atZone(CARD_BALANCE_ZONE)
    val pattern = if (date.year != currentMonth.year) "yyyy-MM-dd HH:mm" else "MM-dd HH:mm"
    return DateTimeFormatter.ofPattern(pattern, Locale.CHINA).format(date)
}

private fun sampleAxisLabel(epochMillis: Long): String =
    DateTimeFormatter.ofPattern("MM-dd", Locale.CHINA)
        .withZone(CARD_BALANCE_ZONE)
        .format(Instant.ofEpochMilli(epochMillis))

private fun formatCardTimestamp(epochMillis: Long, currentMonth: YearMonth): String {
    val date = Instant.ofEpochMilli(epochMillis).atZone(CARD_BALANCE_ZONE)
    val pattern = if (date.year != currentMonth.year) "yyyy-MM-dd HH:mm" else "MM-dd HH:mm"
    return DateTimeFormatter.ofPattern(pattern, Locale.CHINA).format(date)
}

private fun cardBindingStatusText(status: CardBindingAvailability): String = when (status) {
    CardBindingAvailability.LOADING -> "正在读取学校账号"
    CardBindingAvailability.NO_ACCOUNT -> "尚未设置学校账号"
    CardBindingAvailability.NEEDS_RECONFIGURATION -> "请重新保存学校账号"
    CardBindingAvailability.CLEANING -> "正在清理旧账号"
    CardBindingAvailability.STUDENT_ID_UNAVAILABLE -> "当前账号不是可查询学号"
    CardBindingAvailability.READY -> "尚未查询"
}

private fun monthlyUnavailableHint(
    summary: CardMonthlySummary?,
    canSync: Boolean,
    accountReady: Boolean,
): String = when {
    summary != null -> "暂无流水服务"
    !accountReady -> "设置学校账号后可同步"
    !canSync -> "流水服务暂不可用"
    else -> "尚未同步"
}

private fun syncProgressLabel(progress: Pair<Int, Int>?): String =
    progress?.let { it.first.toString() + "/" + it.second + " 个月" } ?: "准备中"

private fun cardHistoryFailureMessage(reason: CardHistoryFailure): String = when (reason) {
    CardHistoryFailure.NETWORK -> "学校服务暂时无法连接，请稍后重试。"
    CardHistoryFailure.PROTOCOL -> "学校返回的数据暂不可用，已保留已有汇总。"
    CardHistoryFailure.IDENTITY_MISMATCH -> "学校返回的学号与当前账号不一致，请核对学校账号。"
    CardHistoryFailure.AUTHENTICATION,
    CardHistoryFailure.INVALID_CREDENTIALS -> "学校账号未通过校验，请检查学校账号。"
    CardHistoryFailure.LOGIN_REQUIRED -> "学校会话已过期，请再点同步重试。"
    CardHistoryFailure.ACCESS_DENIED -> CardEditionMessages.queryDenied
    CardHistoryFailure.UPSTREAM -> "学校服务暂不可用，请稍后重试。"
    CardHistoryFailure.INTERACTION_REQUIRED -> "校园卡登录未完成，可尝试学校网页登录。"
    CardHistoryFailure.ACCOUNT_CHANGED,
    CardHistoryFailure.ACCOUNT_UNAVAILABLE -> "学校账号已变化，请确认当前账号后重试。"
}

private fun <T> CardCacheRead<T>.readyValueOrNull(): T? = when (this) {
    CardCacheRead.NoBinding,
    CardCacheRead.ClearPending,
    CardCacheRead.ReadError -> null
    is CardCacheRead.Ready -> value
}

private fun isCurrentCardCacheOperation(
    service: CardBalanceService,
    binding: CardBalanceBinding,
    expectedBusinessEpoch: Long,
): Boolean {
    val statusBefore = service.bindingStatus()
    if (statusBefore.availability != CardBindingAvailability.READY || statusBefore.binding != binding) {
        return false
    }
    val revision = runCatching { service.revisionNow() }.getOrNull() ?: return false
    val statusAfter = service.bindingStatus()
    val expectedToken = cardBindingGenerationKey(binding)
    val latestRevision = runCatching { service.revisionNow() }.getOrNull() ?: return false
    return statusAfter == statusBefore &&
        revision.availability == CardBindingAvailability.READY &&
        revision.bindingToken == expectedToken &&
        revision.businessEpoch == expectedBusinessEpoch &&
        latestRevision.businessEpoch == expectedBusinessEpoch
}

private fun cardBindingGenerationKey(binding: CardBalanceBinding): String =
    "${binding.accountId.value}:${binding.credentialGeneration.value}"
