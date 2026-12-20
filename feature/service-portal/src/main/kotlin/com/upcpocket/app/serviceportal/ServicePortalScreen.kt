package com.upcpocket.app.serviceportal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.upcpocket.app.ui.components.GlassOutlinedTextField as OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.upcpocket.app.ui.components.CampusPanel
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.SectionHeader
import com.upcpocket.app.ui.components.StatusPill
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicePortalScreen(
    service: ServicePortalService,
    onBack: () -> Unit,
    onOpenAccountSettings: () -> Unit,
) {
    val state by service.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    var keyword by rememberSaveable(state.accountEpoch) { mutableStateOf(state.keyword) }
    val servicesScroll = rememberLazyListState()
    val todosScroll = rememberLazyListState()
    val applicationsScroll = rememberLazyListState()
    val guideScroll = rememberScrollState()
    val error = state.error
    val tabInput = rememberCampusTabInput()
    val paneMotion = rememberCampusTabPaneMotion(state.tab.ordinal, tabInput)

    LaunchedEffect(service, state.accountEpoch) {
        if (state.catalog == null && !state.busy) service.search(state.keyword)
    }
    LaunchedEffect(state.accountEpoch) {
        servicesScroll.scrollToItem(0)
        todosScroll.scrollToItem(0)
        applicationsScroll.scrollToItem(0)
        guideScroll.scrollTo(0)
    }
    BackHandler(state.selected != null) { service.closeGuide() }

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CampusTopAppBar(
                title = { Text(state.selected?.let { "办事指南" } ?: "e站通") },
                navigationIcon = {
                    IconButton(onClick = { if (state.selected != null) service.closeGuide() else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        enabled = !state.busy,
                        onClick = {
                            when {
                                state.selected != null -> service.refreshGuide()
                                state.tab == ServicePortalTab.SERVICES -> service.search(keyword)
                                state.tab == ServicePortalTab.TODOS -> service.todos(state.todos?.page ?: 1, state.pageSize)
                                else -> service.applications(state.applications?.page ?: 1, state.pageSize)
                            }
                        },
                    ) { Icon(Icons.Outlined.Refresh, contentDescription = "刷新") }
                    IconButton(
                        enabled = !state.busy && !state.accountBlocked,
                        onClick = onOpenAccountSettings,
                    ) { Icon(Icons.Outlined.AccountCircle, contentDescription = "学校账号") }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = 900.dp).fillMaxSize()) {
                if (state.selected == null) {
                    com.upcpocket.app.ui.components.CampusSegmentedTabs(
                        tabs = ServicePortalTab.entries.map { it.label },
                        selectedIndex = state.tab.ordinal,
                        onSelect = { index -> service.selectTab(ServicePortalTab.entries[index]) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        tabStyle = true,
                        input = tabInput,
                    )
                }
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                ServicePortalStatusStrip(
                    state = state,
                    showPublicHint = state.selected == null &&
                        state.tab == ServicePortalTab.SERVICES &&
                        state.results?.scope == ServicePortalScope.PUBLIC &&
                        state.authenticationNotice == null,
                    onLogin = service::loginOrRetry,
                    onOpenAccountSettings = onOpenAccountSettings,
                )
                state.authenticationNotice?.let { reason ->
                    val canOpenAccountSettings = reason != ServicePortalFailure.INTERACTION_REQUIRED
                    NoticeCard(
                        text = when (reason) {
                            ServicePortalFailure.INTERACTION_REQUIRED -> "请在学校页面继续登录，当前显示公开内容。"
                            ServicePortalFailure.INVALID_CREDENTIALS -> "学校账号暂不可用，当前显示公开内容。"
                            ServicePortalFailure.ACCOUNT_UNAVAILABLE -> "当前显示公开内容，登录后可见事项可能更多。"
                            ServicePortalFailure.IDENTITY_MISMATCH -> "账号身份未确认，当前显示公开内容。"
                            else -> "当前显示公开内容，登录后可见事项可能更多。"
                        },
                        isError = false,
                        action = if (canOpenAccountSettings) "学校账号" else null,
                        onAction = if (canOpenAccountSettings) onOpenAccountSettings else null,
                    )
                }
                if (state.refreshFailed && error != null) {
                    NoticeCard("刷新失败：${error.label()}，仍显示上次结果。", isError = true)
                } else if (error != null) {
                    val canOpenAccountSettings = error in setOf(
                        ServicePortalFailure.ACCOUNT_UNAVAILABLE,
                        ServicePortalFailure.ACCOUNT_CHANGED,
                        ServicePortalFailure.INVALID_CREDENTIALS,
                        ServicePortalFailure.IDENTITY_MISMATCH,
                        ServicePortalFailure.AUTH_REQUIRED,
                    )
                    NoticeCard(
                        "${error.label()}。",
                        isError = true,
                        action = if (canOpenAccountSettings) "学校账号" else null,
                        onAction = if (canOpenAccountSettings) onOpenAccountSettings else null,
                    )
                }

                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .campusTabViewport(
                            paneMotion,
                            retentionKey = (state.accountEpoch to state.loginStatus).takeIf {
                                state.selected == null && !state.accountBlocked
                            },
                        )
                        .campusTabPane(paneMotion),
                ) {
                    when {
                        state.selected != null -> GuideContent(
                            state = state,
                            scroll = guideScroll,
                            onBack = service::closeGuide,
                        )
                        state.tab == ServicePortalTab.SERVICES -> ServiceListContent(
                            state = state,
                            keyword = keyword,
                            onKeywordChange = { keyword = it },
                            scroll = servicesScroll,
                            onSearch = {
                                keyboard?.hide()
                                service.search(keyword)
                            },
                            onClearSearch = {
                                keyword = ""
                                keyboard?.hide()
                                service.search("")
                            },
                            onPage = service::pageSearch,
                            onOpen = service::openGuide,
                        )
                        state.tab == ServicePortalTab.TODOS -> TodoListContent(
                            state = state,
                            scroll = todosScroll,
                            onPrevious = service::previousTodosPage,
                            onNext = service::nextTodosPage,
                            onFirst = { service.todos(1, state.pageSize) },
                            onRefresh = { service.todos(state.todos?.page ?: 1, state.pageSize) },
                        )
                        else -> ApplicationListContent(
                            state = state,
                            scroll = applicationsScroll,
                            onPrevious = service::previousApplicationsPage,
                            onNext = service::nextApplicationsPage,
                            onFirst = { service.applications(1, state.pageSize) },
                            onRefresh = { service.applications(state.applications?.page ?: 1, state.pageSize) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServicePortalStatusStrip(
    state: ServicePortalState,
    showPublicHint: Boolean,
    onLogin: () -> Unit,
    onOpenAccountSettings: () -> Unit,
) {
    val (label, container, content) = when {
        state.accountBlocked -> Triple(
            "账号正在切换",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        state.loginStatus == ServicePortalLoginStatus.WORKING -> Triple(
            "登录中…",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        state.loginStatus == ServicePortalLoginStatus.SUCCEEDED -> Triple(
            "已登录",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        state.loginStatus == ServicePortalLoginStatus.FAILED -> Triple(
            "登录失败",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        !state.accountAvailable -> Triple(
            "未登录",
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> Triple(
            "尚未登录",
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusPill(text = label, containerColor = container, contentColor = content)
        if (showPublicHint) {
            Text(
                "公开目录 · 登录后可见更多",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        }
        if (state.accountAvailable) {
            com.upcpocket.app.ui.components.CampusTextButton(
                enabled = !state.busy && !state.accountBlocked,
                onClick = onLogin,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.heightIn(min = 36.dp),
            ) {
                Text(if (state.loginStatus == ServicePortalLoginStatus.FAILED) "重试登录" else "登录")
            }
        } else if (showPublicHint) {
            com.upcpocket.app.ui.components.CampusTextButton(
                enabled = !state.busy && !state.accountBlocked,
                onClick = onOpenAccountSettings,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.heightIn(min = 36.dp),
            ) { Text("去设置") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceListContent(
    state: ServicePortalState,
    keyword: String,
    onKeywordChange: (String) -> Unit,
    scroll: LazyListState,
    onSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onPage: (Int) -> Unit,
    onOpen: (ServicePortalItem) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = keyword,
                onValueChange = onKeywordChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                label = { Text("事项名称或部门") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                trailingIcon = {
                    if (keyword.isNotEmpty()) {
                        IconButton(onClick = onClearSearch, enabled = !state.busy) {
                            Icon(Icons.Outlined.Close, contentDescription = "清空并搜索")
                        }
                    }
                },
            )
            com.upcpocket.app.ui.components.CampusButton(
                onClick = onSearch,
                enabled = !state.busy,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("搜索") }
        }
        val page = state.results
        when {
            page == null && state.busy -> LoadingState()
            page == null -> EmptyState("搜索事项")
            page.items.isEmpty() && !page.pageInRange -> ServiceSearchPageRecovery(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                onFirstPage = { onPage(1) },
            )
            page.items.isEmpty() -> EmptyState(if (page.total == 0) "没有匹配事项" else "此页暂无事项")
            else -> LazyColumn(
                state = scroll,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.busy) {
                    item(key = "updating", contentType = "status") {
                        Text(
                            "正在更新 · 保留上次结果",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item(key = "scope") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = if (page.scope == ServicePortalScope.ACCOUNT) "账号目录" else "公开目录",
                            containerColor = if (page.scope == ServicePortalScope.ACCOUNT) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (page.scope == ServicePortalScope.ACCOUNT) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            buildString {
                                append("第 ${page.page} 页 · ${page.total} 项")
                                if (state.keyword.isNotBlank()) append(" · ${state.keyword}")
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                items(page.items, key = ServicePortalItem::rowKey, contentType = { "service" }) { item ->
                    com.upcpocket.app.ui.components.GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onOpen(item) },
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    item.name,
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                AccessPill(item.access)
                                item.department?.takeIf { it.isNotBlank() }?.let { dept ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.Apartment,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            dept,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "pagination") {
                    PageControls(
                        page = page.page,
                        pageSize = page.pageSize,
                        total = page.total,
                        canPrevious = page.page > 1,
                        canNext = page.hasMore && page.page < MAX_PAGE,
                        onPrevious = { onPage(page.page - 1) },
                        onNext = { onPage(page.page + 1) },
                    )
                    if (page.hasMore && page.page == MAX_PAGE) {
                        Text(
                            "最多显示前 50 页，后续事项未加载。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccessPill(access: ServicePortalAccess) {
    val (container, content) = when (access) {
        ServicePortalAccess.NATIVE_FORM ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        ServicePortalAccess.GUIDE_ONLY ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ServicePortalAccess.EXTERNAL,
        ServicePortalAccess.MINI_PROGRAM,
        -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        ServicePortalAccess.FORM_UNKNOWN,
        ServicePortalAccess.UNKNOWN,
        -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    StatusPill(text = access.label(), containerColor = container, contentColor = content)
}

@Composable
internal fun ServiceSearchPageRecovery(
    modifier: Modifier = Modifier,
    onFirstPage: () -> Unit,
) {
    Box(
        modifier = modifier.padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        EmptyStateCard(
            title = "此页暂无事项",
            subtitle = "页码超出当前筛选结果范围，可返回第一页查看。",
            icon = Icons.Outlined.Description,
            actionLabel = "回到第一页",
            onAction = onFirstPage,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodoListContent(
    state: ServicePortalState,
    scroll: LazyListState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onFirst: () -> Unit,
    onRefresh: () -> Unit,
) {
    val page = state.todos
    when {
        page == null && state.busy -> LoadingState()
        page == null -> EmptyState("待处理事项尚未加载")
        !page.pageInRange -> OutOfRangePage(
            page = page.page,
            pageSize = page.pageSize,
            total = page.total,
            busy = state.busy,
            onPrevious = onPrevious,
            onFirst = onFirst,
            onRefresh = onRefresh,
        )
        page.total == 0 -> EmptyState("暂无待处理事项")
        else -> LazyColumn(
            state = scroll,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "todo-summary") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader(title = "本人待处理 ${page.total} 项 · 第 ${page.page} 页")
                    if (!page.completeForPage) {
                        Text("本页结果可能不完整。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!page.completeForScope) {
                        Text("仅显示当前页；其他页未加载。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(page.items, key = ServicePortalTodo::rowKey, contentType = { "todo" }) { item ->
                com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            item.title.ifBlank { "未命名事项" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (item.status != null || item.thirdParty) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                item.status?.let {
                                    StatusPill(
                                        text = it,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                if (item.thirdParty) {
                                    StatusPill(
                                        text = "第三方事项",
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                        }
                        item.currentNode?.let {
                            Text(
                                "当前节点：$it",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        item.createdAt?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item(key = "todo-pages") {
                PageControls(page.page, page.pageSize, page.total, page.page > 1, page.hasMore && page.page < MAX_PAGE, onPrevious, onNext)
                if (page.hasMore && page.page == MAX_PAGE) {
                    Text(
                        "最多查看 50 页，后续事项未加载。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApplicationListContent(
    state: ServicePortalState,
    scroll: LazyListState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onFirst: () -> Unit,
    onRefresh: () -> Unit,
) {
    val page = state.applications
    when {
        page == null && state.busy -> LoadingState()
        page == null -> EmptyState("在办申请尚未加载")
        !page.pageInRange -> OutOfRangePage(
            page = page.page,
            pageSize = page.pageSize,
            total = page.total,
            busy = state.busy,
            onPrevious = onPrevious,
            onFirst = onFirst,
            onRefresh = onRefresh,
        )
        page.total == 0 -> EmptyState("暂无在办申请")
        else -> LazyColumn(
            state = scroll,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "application-summary") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader(title = "本人在办 ${page.total} 项 · 第 ${page.page} 页")
                    if (!page.completeForPage) {
                        Text("本页结果可能不完整。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!page.completeForScope) {
                        Text("仅显示当前页；其他页未加载。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(page.items, key = ServicePortalApplication::rowKey, contentType = { "application" }) { item ->
                com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            item.title.ifBlank { "未命名申请" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (item.status != null || item.thirdParty || item.createdAt != null) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                item.status?.let {
                                    StatusPill(
                                        text = it,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                                if (item.thirdParty) {
                                    StatusPill(
                                        text = "第三方事项",
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                                item.createdAt?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        item.progress?.let { progress ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "进度 ${progress.percent}% · ${progress.nodeCount} 个节点",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                LinearProgressIndicator(
                                    progress = { (progress.percent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp)),
                                )
                            }
                        } ?: Text(
                            "进度未知 · 可能正在等待他人处理",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item(key = "application-pages") {
                PageControls(page.page, page.pageSize, page.total, page.page > 1, page.hasMore && page.page < MAX_PAGE, onPrevious, onNext)
                if (page.hasMore && page.page == MAX_PAGE) {
                    Text(
                        "最多查看 50 页，后续申请未加载。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OutOfRangePage(
    page: Int,
    pageSize: Int,
    total: Int,
    busy: Boolean,
    onPrevious: () -> Unit,
    onFirst: () -> Unit,
    onRefresh: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EmptyStateCard(
            title = "此页已超出当前范围。",
            icon = Icons.Outlined.Description,
            actionLabel = if (!busy && page > 1) "回到第一页" else null,
            onAction = if (!busy && page > 1) onFirst else null,
        )
        androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
        PageControls(
            page = page,
            pageSize = pageSize,
            total = total,
            canPrevious = page > 1,
            canNext = false,
            onPrevious = onPrevious,
            onNext = {},
        )
        com.upcpocket.app.ui.components.CampusTextButton(onClick = onRefresh, enabled = !busy) { Text("刷新") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuideContent(
    state: ServicePortalState,
    scroll: androidx.compose.foundation.ScrollState,
    onBack: () -> Unit,
) {
    val guide = state.guide
    if (guide == null) {
        if (state.busy) LoadingState() else EmptyState("指南暂不可用")
        return
    }
    val detailRows = listOfNotNull(
        guide.handlingPlace?.let { "办理地点" to it },
        guide.handlingTimes?.let { "办理时间" to it },
        guide.chargeType?.let { "收费" to it },
        guide.charge?.let { "费用" to it },
        guide.formCount?.let { "表单" to "$it 项" },
        guide.externalHost?.let { "外部入口" to it },
        guide.startNodes.takeIf { it.isNotEmpty() }?.joinToString("、")?.let { "流程节点" to it },
    )
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        com.upcpocket.app.ui.components.CampusTextButton(
            onClick = onBack,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        ) { Text("返回事项") }
        com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(guide.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                guide.department?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AccessPill(guide.access)
                    if (guide.scope == ServicePortalScope.PUBLIC) {
                        StatusPill(
                            text = "公开指南",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "办事指南不代表已申请或可申请。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (guide.selectionMayBeAmbiguous) {
            NoticeCard(
                "多个事项共用编号，当前指南名称可能与所选事项不同。",
                isError = false,
                padded = false,
            )
        }
        if (guide.description.isNotBlank()) {
            com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "办理说明",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        guide.description,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    )
                    if (guide.descriptionTruncated) {
                        Text(
                            "说明可能不完整。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (detailRows.isNotEmpty()) {
            com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "办理信息",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    detailRows.forEachIndexed { index, (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(84.dp),
                            )
                            Text(
                                value,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (index < detailRows.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        }
        com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "办理材料",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                when (guide.materialsState) {
                    ServicePortalMaterialsState.MISSING -> Text(
                        "材料信息未提供。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ServicePortalMaterialsState.EMPTY -> Text(
                        "暂无材料。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ServicePortalMaterialsState.AVAILABLE -> guide.materials.forEachIndexed { index, material ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(material.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            if (material.value.isNotBlank()) {
                                Text(material.value, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (material.truncated) {
                                Text(
                                    "此项内容可能不完整。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (index < guide.materials.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
                if (guide.materialsTruncated) {
                    Text(
                        "仅显示部分材料。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PageControls(
    page: Int,
    pageSize: Int,
    total: Int,
    canPrevious: Boolean,
    canNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    com.upcpocket.app.ui.components.GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            com.upcpocket.app.ui.components.CampusTextButton(
                enabled = canPrevious,
                onClick = onPrevious,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("上一页") }
            val pages = maxOf(1, ((total.toLong() + pageSize - 1) / pageSize).toInt())
            Text(
                "第 $page 页 / $pages 页",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            com.upcpocket.app.ui.components.CampusTextButton(
                enabled = canNext,
                onClick = onNext,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("下一页") }
        }
    }
}

@Composable
private fun NoticeCard(
    text: String,
    isError: Boolean = false,
    padded: Boolean = true,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val container = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val content = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    CampusPanel(
        modifier = Modifier.fillMaxWidth().then(
            if (padded) Modifier.padding(horizontal = 16.dp, vertical = 4.dp) else Modifier,
        ),
        containerColor = container,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = content)
            if (action != null && onAction != null) {
                com.upcpocket.app.ui.components.CampusTextButton(
                    onClick = onAction,
                    contentColor = content,
                ) { Text(action) }
            }
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        EmptyStateCard(title = text, icon = Icons.Outlined.Description)
    }
}

@Composable
private fun LoadingState() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp))
    }
}

private val ServicePortalTab.label: String
    get() = when (this) {
        ServicePortalTab.SERVICES -> "事项"
        ServicePortalTab.TODOS -> "待处理"
        ServicePortalTab.APPLICATIONS -> "在办"
    }

private fun ServicePortalAccess.label(): String = when (this) {
    ServicePortalAccess.NATIVE_FORM -> "在线表单"
    ServicePortalAccess.EXTERNAL -> "外部办理"
    ServicePortalAccess.MINI_PROGRAM -> "小程序办理"
    ServicePortalAccess.FORM_UNKNOWN -> "办理方式待确认"
    ServicePortalAccess.GUIDE_ONLY -> "办事指南"
    ServicePortalAccess.UNKNOWN -> "类型未知"
}

private fun ServicePortalFailure.label(): String = when (this) {
    ServicePortalFailure.INVALID_INPUT -> "关键词最多 40 个字"
    ServicePortalFailure.INTERACTION_REQUIRED -> "请在学校页面继续登录"
    ServicePortalFailure.INVALID_CREDENTIALS -> "账号或密码有误"
    ServicePortalFailure.NETWORK -> "网络连接失败"
    ServicePortalFailure.TLS -> "安全连接失败"
    ServicePortalFailure.UPSTREAM -> "学校服务暂不可用"
    ServicePortalFailure.PROTOCOL -> "学校数据格式发生变化"
    ServicePortalFailure.ACCOUNT_UNAVAILABLE -> "请先保存学校账号"
    ServicePortalFailure.ACCOUNT_CHANGED -> "账号已变化，请刷新"
    ServicePortalFailure.ACCESS_DENIED -> ServicePortalEdition.accessDenied
    ServicePortalFailure.IDENTITY_MISMATCH -> "登录身份与当前账号不符"
    ServicePortalFailure.AUTH_REQUIRED -> "登录已失效，请刷新"
    ServicePortalFailure.BUSY -> "认证正在进行，请稍后"
}

private const val MAX_PAGE = 50
