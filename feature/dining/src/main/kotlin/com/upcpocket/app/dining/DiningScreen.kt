package com.upcpocket.app.dining

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.communityauth.CommunityAuthDialog
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.icons.CampusIcons
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiningScreen(
    service: DiningService,
    imageLoader: DiningImageLoader,
    imageProcessor: DiningImageProcessor,
) {
    val active = LocalPluginPageActive.current
    // Gate all startup network activity behind LocalPluginPageActive.
    LaunchedEffect(active) {
        if (active) service.activate()
    }

    val state by service.state.collectAsStateWithLifecycle()
    key(state.sessionKey) {
        DiningSessionContent(service, imageLoader, imageProcessor, state)
    }
}

private fun isDiningSessionSnapshotCurrent(
    service: DiningService,
    session: com.upcpocket.app.communityauth.CommunitySession,
    state: DiningUiState,
): Boolean =
    session === service.communityAuth.session &&
        state.sessionKey === service.state.value.sessionKey

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DiningSessionContent(
    service: DiningService,
    imageLoader: DiningImageLoader,
    imageProcessor: DiningImageProcessor,
    state: DiningUiState,
) {
    val session = remember { service.communityAuth.session }
    val active = LocalPluginPageActive.current
    val onBack = LocalDiningPageBack.current
    val dockClearance = if (onBack == null) LocalDockClearance.current else 0.dp
    val authState by service.authState.collectAsStateWithLifecycle()
    // The two lifecycle-aware collectors may deliver the session change in different frames.
    if (!isDiningSessionSnapshotCurrent(service, session, state)) return
    val sessionUser = authState.user
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var showAuthDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var composingStall by remember { mutableStateOf<DiningStall?>(null) }
    var editingReview by remember { mutableStateOf<DiningReview?>(null) }

    LaunchedEffect(active, sessionUser?.id) {
        if (active && sessionUser != null) service.onAuthSuccessRefresh()
    }

    LaunchedEffect(state.infoMessage) {
        val msg = state.infoMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        service.clearMessages()
    }

    LaunchedEffect(authState.statusNotice) {
        val msg = authState.statusNotice ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        service.communityAuth.clearStatusNotice()
    }

    val catalog = state.catalog
    val floors = catalog?.floors.orEmpty()
    val activeFloor = floors.firstOrNull { it.id == state.selectedFloorId } ?: floors.firstOrNull()
    val allStalls = catalog?.stalls.orEmpty()
    val query = state.searchQuery.trim().lowercase()

    val filteredStalls = remember(allStalls, activeFloor?.id, state.viewMode, state.selectedCategory, query, state.favoritesOnly, state.favoriteStallIds) {
        allStalls.filter { stall ->
            val matchesFloor = if (query.isNotEmpty()) true else stall.floorId == activeFloor?.id
            val matchesFav = !state.favoritesOnly || stall.id in state.favoriteStallIds
            val matchesCat = state.selectedCategory == null || stall.category.equals(state.selectedCategory, ignoreCase = true)
            val matchesQuery = if (query.isEmpty()) {
                true
            } else {
                stall.shortName.lowercase().contains(query) ||
                    stall.fullName.lowercase().contains(query) ||
                    stall.code.lowercase().contains(query) ||
                    stall.zone.lowercase().contains(query) ||
                    stall.dishes.any { it.name.lowercase().contains(query) }
            }
            matchesFloor && matchesFav && matchesCat && matchesQuery
        }
    }

    val categories = remember(allStalls) {
        allStalls.map { it.category.uppercase() }.distinct().filter { it != "CLOSED" && it != "EMPTY" }
    }

    val activeStall = state.activeStallId?.let { id -> allStalls.firstOrNull { it.id == id } }
    val activeIdx = activeStall?.let { st -> filteredStalls.indexOfFirst { it.id == st.id } } ?: -1

    LodyGlassScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
        ),
        topBar = {
            CampusTopAppBar(
                title = {
                    Column {
                        Text("食堂评价", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        catalog?.canteens?.firstOrNull()?.name?.let { name ->
                            Text(
                                text = name + (activeFloor?.let { " · ${it.code}" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (onBack != null) {
                        CampusIconButton(onClick = onBack) {
                            Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                actions = {
                    TextButton(onClick = {
                        if (sessionUser == null) showAuthDialog = true else showAccountDialog = true
                    }) {
                        Text(
                            text = sessionUser?.nickname ?: "登录",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CampusIconButton(onClick = { scope.launch { service.activate(forceRefresh = true) } }) {
                        Icon(CampusIcons.Outlined.Refresh, contentDescription = "刷新")
                    }
                },
            )
        },
        snackbarHost = {
            GlassSnackbarHost(
                hostState = snackbar,
                modifier = Modifier.padding(bottom = dockClearance),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + dockClearance + 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.loadingCatalog) {
                item(key = "loading_bar", contentType = "loading") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (authState.localClearFailed) {
                item(key = "local_clear_failed_banner", contentType = "banner") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "本机社区登录文件未能确认删除",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { scope.launch { service.communityAuth.retryLocalClear() } }) {
                                Text("重试清理")
                            }
                        }
                    }
                }
            }

            if (state.errorMessage != null || state.isUsingCachedCatalog) {
                item(key = "status_banner", contentType = "banner") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = when {
                                    state.errorMessage != null && state.isUsingCachedCatalog ->
                                        "网络不可用，当前显示离线目录缓存：${state.errorMessage}"
                                    state.errorMessage != null -> state.errorMessage.orEmpty()
                                    else -> "正在使用离线目录缓存"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { scope.launch { service.refreshCatalog() } }) {
                                Text("重试")
                            }
                        }
                    }
                }
            }

            // Floor switch + Dual View switch.
            item(key = "controls_top", contentType = "controls") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        floors.forEach { fl ->
                            CampusFilterChip(
                                selected = activeFloor?.id == fl.id && query.isEmpty(),
                                onClick = {
                                    service.selectFloor(fl.id)
                                    if (query.isNotEmpty()) service.updateSearchQuery("")
                                },
                                label = { Text(fl.code) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CampusFilterChip(
                            selected = state.viewMode == DiningViewMode.FLOOR_PLAN,
                            onClick = { service.selectViewMode(DiningViewMode.FLOOR_PLAN) },
                            leadingIcon = { Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("地形") },
                        )
                        CampusFilterChip(
                            selected = state.viewMode == DiningViewMode.LIST,
                            onClick = { service.selectViewMode(DiningViewMode.LIST) },
                            leadingIcon = { Icon(Icons.Rounded.GridView, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("列表") },
                        )
                    }
                }
            }

            // Search + favorites + category filters.
            item(key = "controls_filter", contentType = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassOutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = service::updateSearchQuery,
                        placeholder = { Text("搜索档口、窗口号或菜品（跨楼层）") },
                        leadingIcon = { Icon(CampusIcons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                CampusIconButton(onClick = { service.updateSearchQuery("") }) {
                                    Icon(CampusIcons.Filled.Clear, contentDescription = "清空搜索")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CampusFilterChip(
                            selected = state.favoritesOnly,
                            onClick = service::toggleFavoritesOnly,
                            label = { Text("只看收藏") },
                        )
                        CampusFilterChip(
                            selected = state.selectedCategory == null,
                            onClick = { service.selectCategory(null) },
                            label = { Text("全部") },
                        )
                        categories.forEach { cat ->
                            CampusFilterChip(
                                selected = state.selectedCategory == cat,
                                onClick = { service.selectCategory(cat) },
                                label = { Text(diningCategoryLabel(cat)) },
                            )
                        }
                    }
                }
            }

            if (catalog == null && !state.loadingCatalog) {
                item(key = "empty_catalog", contentType = "empty") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (state.errorMessage != null) "暂未加载到食堂目录" else "暂无食堂数据",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Button(onClick = { scope.launch { service.refreshCatalog() } }) {
                            Text("重新加载")
                        }
                    }
                }
            } else if (filteredStalls.isEmpty()) {
                item(key = "empty_filter", contentType = "empty") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "没有符合当前筛选条件的档口",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (state.viewMode == DiningViewMode.FLOOR_PLAN && query.isEmpty() && activeFloor != null && !state.favoritesOnly && state.selectedCategory == null) {
                item(key = "floor_${activeFloor.id}", contentType = "floor_plan") {
                    DiningFloorPlanView(
                        floor = activeFloor,
                        stalls = filteredStalls,
                        favorites = state.favoriteStallIds,
                        onStallClick = { st -> scope.launch { service.openStall(st.id) } },
                        onToggleFavorite = { id -> scope.launch { service.toggleFavorite(id, session) } },
                    )
                }
            } else {
                items(
                    items = filteredStalls,
                    key = { it.id },
                    contentType = { "stall_card" },
                ) { stall ->
                    DiningListStallRow(
                        stall = stall,
                        isFavorite = stall.id in state.favoriteStallIds,
                        imageLoader = imageLoader,
                        onClick = { scope.launch { service.openStall(stall.id) } },
                        onToggleFavorite = { scope.launch { service.toggleFavorite(stall.id, session) } },
                    )
                }
            }
        }
    }

    if (activeStall != null) {
        DiningStallDetailDialog(
            stall = activeStall,
            detail = state.activeDetail,
            detailLoading = state.detailLoading,
            reviews = state.reviews,
            reviewsLoading = state.reviewsLoading,
            hasMoreReviews = state.reviewsCursor.isNotBlank(),
            reviewSort = state.reviewSort,
            isFavorite = activeStall.id in state.favoriteStallIds,
            currentUser = sessionUser,
            imageLoader = imageLoader,
            onDismiss = service::closeStall,
            onPrevStall = if (activeIdx > 0) {
                { scope.launch { service.openStall(filteredStalls[activeIdx - 1].id) } }
            } else null,
            onNextStall = if (activeIdx in 0 until filteredStalls.lastIndex) {
                { scope.launch { service.openStall(filteredStalls[activeIdx + 1].id) } }
            } else null,
            onToggleFavorite = { scope.launch { service.toggleFavorite(activeStall.id, session) } },
            onSortChange = { s -> scope.launch { service.switchReviewSort(s) } },
            onLoadMoreReviews = { scope.launch { service.loadMoreReviews() } },
            onWriteReview = {
                if (sessionUser == null) {
                    showAuthDialog = true
                } else {
                    editingReview = null
                    composingStall = activeStall
                }
            },
            onEditReview = { rev ->
                if (sessionUser == null) {
                    showAuthDialog = true
                } else {
                    editingReview = rev
                    composingStall = activeStall
                }
            },
            onDeleteReview = { rev ->
                scope.launch { service.deleteReview(rev.id, activeStall.id, session) }
            },
            onToggleLike = { rev ->
                if (sessionUser == null) {
                    showAuthDialog = true
                } else {
                    scope.launch { service.toggleLike(rev.id, rev.likedByMe, session) }
                }
            },
            onReportReview = { rev, reason, note ->
                if (sessionUser == null) {
                    showAuthDialog = true
                } else {
                    scope.launch {
                        when (val res = service.reportReview(rev.id, reason, note, session)) {
                            is DiningResult.Success -> if (!res.value.folded) snackbar.showSnackbar("已提交举报")
                            is DiningResult.Failure -> snackbar.showSnackbar(res.error.message)
                        }
                    }
                }
            },
        )
    }

    if (showAuthDialog) {
        CommunityAuthDialog(
            repository = service.communityAuth,
            onDismiss = { showAuthDialog = false },
            onSuccess = {
                showAuthDialog = false
                scope.launch {
                    service.onAuthSuccessRefresh()
                    snackbar.showSnackbar("登录成功")
                }
            },
        )
    }

    if (showAccountDialog && sessionUser != null) {
        DiningAccountSheetDialog(
            user = sessionUser,
            myReviews = state.myReviews,
            loading = state.myReviewsLoading,
            service = service,
            onDismiss = { showAccountDialog = false },
            onOpenStall = { stallId -> scope.launch { service.openStall(stallId) } },
            onSignedOutOrDeleted = { showAccountDialog = false },
        )
    }

    composingStall?.let { st ->
        DiningReviewComposerDialog(
            session = session,
            stall = st,
            editingReview = editingReview,
            maxImages = state.meta.maxImages,
            imagesAllowed = state.meta.imagesAllowed,
            service = service,
            imageProcessor = imageProcessor,
            imageLoader = imageLoader,
            onDismiss = { composingStall = null; editingReview = null },
            onSubmitted = { composingStall = null; editingReview = null },
        )
    }
}

@Composable
private fun DiningListStallRow(
    stall: DiningStall,
    isFavorite: Boolean,
    imageLoader: DiningImageLoader,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val accent = categoryAccentColor(stall.category)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DiningRemoteImage(
                relativePath = stall.coverPhotoUrl,
                imageLoader = imageLoader,
                maxEdgePx = 320,
                contentDescription = stall.shortName,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stall.code,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(accent.copy(alpha = 0.12f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                    Text(
                        text = stall.shortName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stall.subtitle.ifBlank { stall.zone },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (stall.refPrice > 0) {
                        Text(
                            text = "约 ¥${stall.refPrice}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = formatRatingBadge(stall),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (stall.reviewCount > 0) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FavoriteStarButton(isFavorite = isFavorite, onClick = onToggleFavorite)
        }
    }
}
