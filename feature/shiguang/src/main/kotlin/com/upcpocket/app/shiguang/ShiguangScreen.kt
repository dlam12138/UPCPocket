package com.upcpocket.app.shiguang

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.HorizontalMetricBar
import com.upcpocket.app.ui.components.MetricTile
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.components.StatusPill
import com.upcpocket.app.ui.components.campusTabPaneItems
import com.upcpocket.app.ui.components.campusTabBodyTop
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import kotlinx.coroutines.launch
import java.math.BigDecimal
import com.upcpocket.app.ui.components.GlassSurface as Surface
import com.upcpocket.app.ui.components.GlassMaterialCard as Card
import com.upcpocket.app.ui.components.GlassButton as Button
import com.upcpocket.app.ui.components.GlassTextButton as TextButton
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import com.upcpocket.app.ui.components.GlassFilterChip as FilterChip
import com.upcpocket.app.ui.components.GlassTab as Tab
import com.upcpocket.app.ui.components.GlassTabRow as TabRow
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import com.upcpocket.app.ui.components.GlassTopAppBar as TopAppBar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShiguangScreen(service: ShiguangService, onBack: () -> Unit, onOpenAccountSettings: () -> Unit) =
    ShiguangScreenContent(service, onBack, onOpenAccountSettings)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ShiguangScreenContent(
    service: ShiguangService,
    onBack: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    syntheticResources: ShiguangWebResourceProvider? = null,
) {
    val state by service.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var keyword by rememberSaveable(state.accountEpoch) { mutableStateOf(state.keyword) }
    var filterName by rememberSaveable(state.accountEpoch) { mutableStateOf(ShiguangActivityFilter.ALL.name) }
    var hideEnded by rememberSaveable(state.accountEpoch) { mutableStateOf(true) }
    val activitiesScroll = rememberLazyListState()
    val mineScroll = rememberLazyListState()
    val detailScroll = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current

    DisposableEffect(service) {
        onDispose { service.state.value.interactiveAttempt?.let { service.cancelInteractiveLogin(it.id) } }
    }
    state.interactiveAttempt?.let { attempt ->
        ShiguangLoginDialog(
            service,
            attempt,
            syntheticResources,
            onSuccess = { },
            onFailure = { service.cancelInteractiveLogin(attempt.id) },
            onClose = { service.cancelInteractiveLogin(attempt.id) },
        )
    }

    val back = { if (state.selected != null) service.closeDetail() else onBack() }
    BackHandler(state.selected != null) { service.closeDetail() }
    LaunchedEffect(service, state.accountAvailable, state.accountEpoch) {
        if (state.accountAvailable && state.activities == null && state.error == null && !state.busy && state.interactiveAttempt == null) {
            service.activities()
        }
    }
    LaunchedEffect(state.accountEpoch) {
        activitiesScroll.scrollToItem(0)
        mineScroll.scrollToItem(0)
        detailScroll.scrollToItem(0)
    }
    LaunchedEffect(state.selected?.id, state.selected?.kind) {
        if (state.selected != null) detailScroll.scrollToItem(0)
    }

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = { Text(if (state.selected != null) "活动详情" else "石光") },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                actions = {
                    if (service.supportsInteractiveLogin && state.accountAvailable && state.selected == null) {
                        ShiguangInteractiveLoginAction(state, service::openInteractiveLogin)
                    }
                    IconButton(
                        enabled = state.accountAvailable && !state.busy && state.interactiveAttempt == null,
                        onClick = { scope.launch { service.refresh() } },
                    ) { Icon(Icons.Outlined.Refresh, "刷新") }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                !state.accountAvailable -> AccountRequiredContent(
                    modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                    onOpenAccountSettings = onOpenAccountSettings,
                )
                state.selected != null -> DetailContent(
                    state = state,
                    scroll = detailScroll,
                    supportsInteractiveLogin = service.supportsInteractiveLogin,
                    onInteractiveLogin = service::openInteractiveLogin,
                    onOpenAccountSettings = onOpenAccountSettings,
                    modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                )
                else -> BrowseContent(
                    state = state,
                    service = service,
                    scope = scope,
                    keyword = keyword,
                    onKeywordChange = { keyword = it },
                    activityFilter = ShiguangActivityFilter.entries.firstOrNull { it.name == filterName } ?: ShiguangActivityFilter.ALL,
                    onActivityFilterChange = { filterName = it.name },
                    hideEnded = hideEnded,
                    onHideEndedChange = { hideEnded = it },
                    activitiesScroll = activitiesScroll,
                    mineScroll = mineScroll,
                    keyboard = keyboard,
                    onOpenAccountSettings = onOpenAccountSettings,
                    modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BrowseContent(
    state: ShiguangState,
    service: ShiguangService,
    scope: kotlinx.coroutines.CoroutineScope,
    keyword: String,
    onKeywordChange: (String) -> Unit,
    activityFilter: ShiguangActivityFilter,
    onActivityFilterChange: (ShiguangActivityFilter) -> Unit,
    hideEnded: Boolean,
    onHideEndedChange: (Boolean) -> Unit,
    activitiesScroll: LazyListState,
    mineScroll: LazyListState,
    keyboard: androidx.compose.ui.platform.SoftwareKeyboardController?,
    onOpenAccountSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabInput = rememberCampusTabInput()
    val paneMotion = rememberCampusTabPaneMotion(state.tab.ordinal, tabInput)
    val isMine = state.tab == ShiguangTab.MINE
    val page = if (isMine) state.participations else state.activities
    val now = remember(page, hideEnded, activityFilter) { java.time.Clock.systemUTC().instant() }
    val filterResult = if (!isMine && page != null) page.filterActivities(activityFilter, hideEnded, now) else null
    val visibleActivities = filterResult?.visible.orEmpty()
    val hiddenEndedCount = filterResult?.hiddenEndedCount ?: 0
    val hasPreviousResults = if (isMine) state.participations != null || state.summary != null else state.activities != null
    val scroll = if (isMine) mineScroll else activitiesScroll
    val inputEnabled = !state.busy && state.interactiveAttempt == null

    val submitSearch: () -> Unit = {
        keyboard?.hide()
        scope.launch {
            activitiesScroll.scrollToItem(0)
            service.activities(keyword.trim())
        }
    }

    LazyColumn(
        state = scroll,
        modifier = modifier.campusTabViewport(
            paneMotion,
            retentionKey = (state.accountEpoch to state.identityVerified).takeIf { state.accountAvailable },
        ) { scroll.campusTabBodyTop(headerItemCount = 1) },
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "tabs") {
            com.upcpocket.app.ui.components.CampusSegmentedTabs(
                tabs = listOf("活动", "我的"),
                selectedIndex = state.tab.ordinal,
                onSelect = { index ->
                    val target = if (index == 0) ShiguangTab.ACTIVITIES else ShiguangTab.MINE
                    scope.launch { service.selectTab(target) }
                },
                enabled = inputEnabled,
                tabStyle = false,
                input = tabInput,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        with(campusTabPaneItems(paneMotion)) {
            if (state.busy) item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { reason ->
                item(key = "error") {
                    FailureCard(reason, hasPreviousResults, onOpenAccountSettings)
                }
            }

            if (!isMine) {
                item(key = "search") {
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { if (it.length <= 40) onKeywordChange(it) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = inputEnabled,
                        shape = RoundedCornerShape(14.dp),
                        label = { Text("搜索活动") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (keyword.isNotEmpty()) {
                                    IconButton(onClick = { onKeywordChange("") }, enabled = inputEnabled) {
                                        Icon(Icons.Outlined.Close, contentDescription = "清空搜索")
                                    }
                                }
                                if (keyword.trim() != state.keyword) {
                                    IconButton(onClick = submitSearch, enabled = inputEnabled) {
                                        Icon(Icons.Outlined.Search, contentDescription = "执行搜索")
                                    }
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                    )
                }
                item(key = "filters") {
                    ActivityFilters(
                        selected = activityFilter,
                        onSelected = onActivityFilterChange,
                        hideEnded = hideEnded,
                        onHideEndedChange = onHideEndedChange,
                        enabled = inputEnabled,
                    )
                }
            } else {
                state.summary?.let { summary ->
                    item(key = "hours-summary") { TotalHoursCard(summary) }
                    item(key = "modules-summary") { ModuleSummaryCard(summary) }
                }
                item(key = "participations-heading") {
                    SectionHeader(title = "参与记录", modifier = Modifier.padding(top = 4.dp))
                }
            }

            if (page != null && !isMine) {
                item(key = "applied-search", contentType = "status") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            when {
                                keyword.trim() != state.keyword -> "当前仍显示已查询结果 · 搜索后更新"
                                hideEnded && hiddenEndedCount > 0 -> "第 ${page.page} 页 · 显示 ${visibleActivities.size} 项 · 已筛除 $hiddenEndedCount 项已结束"
                                visibleActivities.size != page.items.size -> "第 ${page.page} 页 · 显示 ${visibleActivities.size} / ${page.items.size} 项"
                                else -> "第 ${page.page} 页 · 共 ${visibleActivities.size} 项"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (state.keyword.isNotBlank()) {
                            StatusPill(
                                text = state.keyword,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            if (page != null) {
                when {
                    page.items.isEmpty() && isMine -> item(key = "empty", contentType = "empty") { EmptyState("暂无参与记录") }
                    !isMine && page.items.isEmpty() -> item(key = "empty", contentType = "empty") {
                        EmptyState(if (state.keyword.isBlank()) "暂无活动" else "没有匹配的活动")
                    }
                    !isMine && visibleActivities.isEmpty() -> item(key = "filtered-empty", contentType = "empty") {
                        val allEndedOnPage = hideEnded && hiddenEndedCount > 0 && filterResult?.kindMatchedCount == hiddenEndedCount
                        FilteredEmptyCard(
                            title = if (allEndedOnPage) "本页 $hiddenEndedCount 项活动均已结束" else "本页没有符合分类的活动",
                            subtitle = if (allEndedOnPage) "已自动隐藏已结束活动，可临时查看或翻看其他页。" else null,
                            primaryLabel = if (allEndedOnPage) "显示已结束" else "查看全部",
                            onPrimary = {
                                if (allEndedOnPage) onHideEndedChange(false) else onActivityFilterChange(ShiguangActivityFilter.ALL)
                            },
                            secondaryLabel = if (allEndedOnPage && page.nextPage != null) "查看下一页" else null,
                            onSecondary = if (allEndedOnPage && page.nextPage != null) {
                                {
                                    scope.launch {
                                        scroll.scrollToItem(0)
                                        service.activities(state.keyword, page.page + 1)
                                    }
                                }
                            } else {
                                null
                            },
                            enabled = inputEnabled,
                        )
                    }
                }
                items(
                    items = if (isMine) page.items else visibleActivities,
                    key = { "${it.kind}-${it.id}" },
                    contentType = { "activity" },
                ) { activity ->
                    ActivityCard(
                        activity = activity,
                        enabled = inputEnabled,
                        isEnded = !isMine && !hideEnded && activity.hasExplicitlyEnded(now),
                        onClick = { scope.launch { service.detail(activity) } },
                    )
                }
                item(key = "pagination", contentType = "shiguang_pagination") {
                    Pagination(
                        page = page,
                        busy = !inputEnabled,
                        filterHint = when {
                            isMine || !hideEnded -> null
                            hiddenEndedCount > 0 -> "本页已筛除 $hiddenEndedCount 项已结束"
                            (page.totalPages ?: 0) > 1 -> "目录分页 · 已隐藏当前页已结束"
                            else -> null
                        },
                        onPrevious = {
                            scope.launch {
                                scroll.scrollToItem(0)
                                if (isMine) service.mine(page.page - 1) else service.activities(state.keyword, page.page - 1)
                            }
                        },
                        onNext = {
                            scope.launch {
                                scroll.scrollToItem(0)
                                if (isMine) service.mine(page.page + 1) else service.activities(state.keyword, page.page + 1)
                            }
                        },
                    )
                }
            } else if (!state.busy && state.error == null) {
                item(key = "not-loaded") {
                    EmptyState(if (isMine) "点击刷新查看" else "点击刷新查看活动")
                }
            }
        }
    }
}

@Composable
private fun AccountRequiredContent(modifier: Modifier, onOpenAccountSettings: () -> Unit) {
    Box(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = CircleShape) {
                    Icon(
                        Icons.Outlined.School,
                        contentDescription = null,
                        modifier = Modifier.padding(16.dp).size(30.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Text("石光第二课堂", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "保存学校账号后可只读查看活动目录与个人参与记录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                com.upcpocket.app.ui.components.CampusButton(
                    onClick = onOpenAccountSettings,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("学校账号") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityFilters(
    selected: ShiguangActivityFilter,
    onSelected: (ShiguangActivityFilter) -> Unit,
    hideEnded: Boolean,
    onHideEndedChange: (Boolean) -> Unit,
    enabled: Boolean,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        com.upcpocket.app.ui.components.CampusFilterChip(selected == ShiguangActivityFilter.ALL, { onSelected(ShiguangActivityFilter.ALL) }, enabled = enabled, label = { Text("全部") })
        com.upcpocket.app.ui.components.CampusFilterChip(selected == ShiguangActivityFilter.CAMPUS, { onSelected(ShiguangActivityFilter.CAMPUS) }, enabled = enabled, label = { Text("校园活动") })
        com.upcpocket.app.ui.components.CampusFilterChip(selected == ShiguangActivityFilter.SOCIAL_PRACTICE, { onSelected(ShiguangActivityFilter.SOCIAL_PRACTICE) }, enabled = enabled, label = { Text("社会实践") })
        com.upcpocket.app.ui.components.CampusFilterChip(hideEnded, { onHideEndedChange(!hideEnded) }, enabled = enabled, label = { Text("隐藏已结束") })
    }
}

@Composable
internal fun ShiguangInteractiveLoginAction(state: ShiguangState, onClick: () -> Unit) {
    com.upcpocket.app.ui.components.CampusTextButton(
        onClick = onClick,
        enabled = !state.busy && state.interactiveAttempt == null,
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Text(if (state.interactionRequired) "前往验证" else "网页登录")
    }
}

@Composable
private fun FailureCard(reason: ShiguangFailure, showingPreviousResults: Boolean, onOpenAccountSettings: () -> Unit) {
    com.upcpocket.app.ui.components.CampusPanel(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(reason.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
            if (showingPreviousResults) {
                Text("当前显示上次结果", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
            }
            if (reason in setOf(ShiguangFailure.INVALID_CREDENTIALS, ShiguangFailure.ACCOUNT_CHANGED, ShiguangFailure.IDENTITY_MISMATCH)) {
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = onOpenAccountSettings,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("检查账号") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityCard(
    activity: ShiguangActivity,
    enabled: Boolean,
    isEnded: Boolean = false,
    onClick: () -> Unit,
) {
    val category = activity.fields.firstValue("活动分类", "活动标签", "分类")
    val eventTime = activity.fields.firstValue("活动时间", "起止时间", "活动起止时间")
        ?: activity.fields.firstValue("报名截止时间")?.let { "报名截止 $it" }
    val place = activity.fields.firstValue("活动地点", "地点")
    val hours = activity.fields.firstValue("学时")
    val credits = activity.fields.firstValue("学分")
    val organizer = activity.fields.firstValue("归属组织", "活动院系")
    val isPractice = activity.kind == ShiguangKind.SOCIAL_PRACTICE
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        enabled = enabled,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    activity.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp).size(18.dp),
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusPill(
                    text = if (isPractice) "社会实践" else "校园活动",
                    containerColor = if (isPractice) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (isPractice) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                )
                category?.let {
                    StatusPill(
                        text = it,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                hours?.let {
                    ActivityMetricChip("学时 $it")
                }
                credits?.let {
                    ActivityMetricChip("学分 $it")
                }
                if (isEnded) {
                    StatusPill(
                        text = "已结束",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (eventTime != null || place != null || organizer != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    eventTime?.let { MetadataRow(Icons.Outlined.Event, it) }
                    place?.let { MetadataRow(Icons.Outlined.LocationOn, it) }
                    if (eventTime == null && place == null) {
                        organizer?.let { MetadataRow(Icons.Outlined.School, it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityMetricChip(value: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            value,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MetadataRow(icon: ImageVector, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.padding(top = 1.dp).size(15.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TotalHoursCard(summary: ShiguangSummary) {
    val totalCredits = remember(summary) {
        val creditValues = summary.modules.mapNotNull { it.credits }
        if (creditValues.isEmpty()) null else creditValues.fold(BigDecimal.ZERO) { acc, v -> acc + v }
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "第二课堂总览",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricTile(
                    label = "累计学时",
                    value = "${summary.totalHours.display()} 学时",
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                    nested = true,
                )
                MetricTile(
                    label = "累计学分",
                    value = "${totalCredits.display()} 学分",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                    nested = true,
                )
            }
        }
    }
}

@Composable
private fun ModuleSummaryCard(summary: ShiguangSummary) {
    val maxHours = remember(summary) {
        summary.modules.mapNotNull { it.hours?.toFloat() }.maxOrNull()?.coerceAtLeast(1f) ?: 1f
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "五模块学时分布",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            summary.modules.forEachIndexed { index, module ->
                val hoursValue = module.hours?.toFloat() ?: 0f
                val rankSubtitle = module.rank?.let { rank ->
                    val topPercent = if (rank.total > 0) {
                        ((rank.position.toFloat() / rank.total.toFloat()) * 100f)
                            .toInt()
                            .coerceIn(1, 100)
                    } else null
                    val pctText = topPercent?.let { " · 前 $it%" }.orEmpty()
                    "专业排名 ${rank.position} / ${rank.total}$pctText"
                }
                HorizontalMetricBar(
                    label = module.label,
                    valueText = "${module.hours.display()} 学时 · ${module.credits.display()} 学分",
                    fraction = (hoursValue / maxHours).coerceIn(0f, 1f),
                    subtitle = rankSubtitle,
                )
                if (index < summary.modules.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }
        }
    }
}

@Composable
private fun EmptyState(message: String) {
    EmptyStateCard(title = message, icon = Icons.Outlined.Event)
}

@Composable
private fun FilteredEmptyCard(
    title: String,
    subtitle: String?,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String?,
    onSecondary: (() -> Unit)?,
    enabled: Boolean,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Outlined.Event,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = onPrimary,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(primaryLabel) }
                if (secondaryLabel != null && onSecondary != null) {
                    com.upcpocket.app.ui.components.CampusButton(
                        onClick = onSecondary,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(secondaryLabel) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailContent(
    state: ShiguangState,
    scroll: LazyListState,
    supportsInteractiveLogin: Boolean,
    onInteractiveLogin: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mergedFields = remember(state.selected, state.detail) {
        mergeShiguangDetailFields(state.selected, state.detail)
    }
    val formatted = remember(state.detail?.description) {
        parseShiguangDetailDescription(state.detail?.description)
    }
    val timePlaceKeys = setOf("活动时间", "起止时间", "活动起止时间", "结束时间", "活动结束时间", "活动地点", "地点")
    val signupKeys = setOf("报名时间", "报名截止时间")
    val organizationKeys = setOf("归属组织", "活动院系", "活动年级", "组织形式", "培养目标", "能力指标", "活动标签", "活动分类", "分类")
    val heroMetricKeys = setOf("学时", "学分")
    val timePlace = mergedFields.filterKeys { it in timePlaceKeys }
    val signup = mergedFields.filterKeys { it in signupKeys }
    val organization = mergedFields.filterKeys { it in organizationKeys }
    val other = mergedFields.filterKeys {
        it !in timePlaceKeys && it !in signupKeys && it !in organizationKeys && it !in heroMetricKeys
    }
    val selectedKind = state.selected?.kind
    val isPractice = selectedKind == ShiguangKind.SOCIAL_PRACTICE
    val category = mergedFields.firstValue("活动分类", "活动标签", "分类")
    val hours = mergedFields.firstValue("学时")
    val credits = mergedFields.firstValue("学分")
    val isEnded = remember(state.selected, mergedFields) {
        state.selected?.copy(fields = mergedFields)?.hasExplicitlyEnded() == true
    }
    val showInlineAuthAction = supportsInteractiveLogin && (
        state.interactionRequired ||
            state.error == ShiguangFailure.AUTH_REQUIRED ||
            state.error == ShiguangFailure.IDENTITY_UNVERIFIED
        )

    LazyColumn(
        state = scroll,
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "title") {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        state.detail?.title ?: state.selected?.title.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (selectedKind != null || category != null || isEnded) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            selectedKind?.let {
                                StatusPill(
                                    text = if (isPractice) "社会实践" else "校园活动",
                                    containerColor = if (isPractice) {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    contentColor = if (isPractice) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                )
                            }
                            category?.let {
                                StatusPill(
                                    text = it,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (isEnded) {
                                StatusPill(
                                    text = "已结束",
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (hours != null || credits != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            hours?.let {
                                MetricTile(
                                    label = "学时",
                                    value = it,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f),
                                    nested = true,
                                )
                            }
                            credits?.let {
                                MetricTile(
                                    label = "学分",
                                    value = it,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f),
                                    nested = true,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (state.busy) item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        state.error?.let { reason -> item(key = "error") { FailureCard(reason, state.detail != null, onOpenAccountSettings) } }
        if (showInlineAuthAction) {
            item(key = "auth-action") {
                com.upcpocket.app.ui.components.CampusPanel(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            if (state.interactionRequired) "完成网页验证后可继续查看该活动详情。" else "当前会话需要重新验证。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        ShiguangInteractiveLoginAction(state, onInteractiveLogin)
                    }
                }
            }
        }
        if (formatted.quota != null || signup.isNotEmpty()) {
            item(key = "signup-quota") { DetailQuotaSignupCard(formatted.quota, signup) }
        }
        if (timePlace.isNotEmpty()) item(key = "time-place") { DetailGroup("时间与地点", timePlace, useTimePlaceIcons = true) }
        if (organization.isNotEmpty()) item(key = "organization") { DetailGroup("组织与对象", organization) }
        if (other.isNotEmpty()) item(key = "other") { DetailGroup("活动信息", other) }
        formatted.body?.let { description ->
            item(key = "description") { DetailDescription(description) }
        }
        if (mergedFields.isEmpty() && formatted.quota == null && formatted.body.isNullOrBlank() && !state.busy && state.error == null) {
            item(key = "empty") { EmptyState("暂无活动详情") }
        }
    }
}

@Composable
private fun DetailQuotaSignupCard(quota: ShiguangQuotaInfo?, signup: Map<String, String>) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "报名与名额",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                quota?.reviewNote?.let { note ->
                    StatusPill(
                        text = note,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            if (quota != null) {
                if (quota.total != null && quota.total > 0 && quota.signedUp != null) {
                    HorizontalMetricBar(
                        label = "报名名额",
                        valueText = "已报名 ${quota.signedUp} / ${quota.total} 人",
                        fraction = (quota.signedUp.toFloat() / quota.total.toFloat()).coerceIn(0f, 1f),
                        subtitle = quota.remaining?.let { if (it == 0) "名额已满" else "仅余 $it 名额" },
                    )
                    if (quota.extraNotes.isNotEmpty()) {
                        Text(
                            quota.extraNotes.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    val parts = buildList {
                        quota.total?.let { add("总名额 $it 人") }
                        quota.signedUp?.let { add("已报名 $it 人") }
                        quota.remaining?.let { add(if (it == 0) "名额已满" else "仅余 $it 名额") }
                        addAll(quota.extraNotes)
                    }
                    if (parts.isNotEmpty()) {
                        Text(
                            parts.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            if (quota != null && signup.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
            if (signup.isNotEmpty()) {
                DetailFieldRows(signup, useTimePlaceIcons = false)
            }
        }
    }
}

@Composable
private fun DetailGroup(title: String, fields: Map<String, String>, useTimePlaceIcons: Boolean = false) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            DetailFieldRows(fields, useTimePlaceIcons = useTimePlaceIcons)
        }
    }
}

@Composable
private fun DetailFieldRows(fields: Map<String, String>, useTimePlaceIcons: Boolean) {
    val entries = fields.entries.toList()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEachIndexed { index, (label, value) ->
            val icon = if (useTimePlaceIcons) {
                when (label) {
                    "活动地点", "地点" -> Icons.Outlined.LocationOn
                    else -> Icons.Outlined.Event
                }
            } else {
                null
            }
            val compact = value.length <= 28 && !value.contains('\n')
            if (compact) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    icon?.let {
                        Icon(
                            it,
                            contentDescription = null,
                            modifier = Modifier.padding(top = 2.dp).size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(84.dp),
                    )
                    Text(
                        value,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        icon?.let {
                            Icon(
                                it,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        value,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (index < entries.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun DetailDescription(description: String) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "活动介绍",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun Pagination(
    page: ShiguangPage,
    busy: Boolean,
    filterHint: String? = null,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            com.upcpocket.app.ui.components.CampusTextButton(
                onClick = onPrevious,
                enabled = !busy && page.page > 1,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("上一页")
            }
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    if (page.totalPages != null) "第 ${page.page} / ${page.totalPages} 页" else "第 ${page.page} 页",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                filterHint?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            com.upcpocket.app.ui.components.CampusTextButton(
                onClick = onNext,
                enabled = !busy && page.nextPage != null,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("下一页")
            }
        }
    }
}

private fun Map<String, String>.firstValue(vararg keys: String): String? =
    keys.firstNotNullOfOrNull { key -> get(key)?.takeIf(String::isNotBlank) }

private fun BigDecimal?.display(): String = this?.stripTrailingZeros()?.toPlainString() ?: "未知"
