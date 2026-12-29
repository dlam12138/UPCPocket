package com.upcpocket.app.lostfound

import com.upcpocket.app.ui.icons.CampusIcons
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusAlertDialog
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusFloatingActionButton
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusMotion
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusReducedCrossfade
import com.upcpocket.app.ui.components.CampusSegmentedTabs
import com.upcpocket.app.ui.components.CampusSkeletonCardList
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.EmptyStateCard
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassModalBottomSheet
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.components.GlassSnackbarHost
import com.upcpocket.app.ui.components.StatusPill
import com.upcpocket.app.ui.components.campusSlideEnterTransition
import com.upcpocket.app.ui.components.campusSlideExitTransition
import com.upcpocket.app.ui.components.campusSlidePopEnterTransition
import com.upcpocket.app.ui.components.campusSlidePopExitTransition
import com.upcpocket.app.ui.components.campusTabBodyTop
import com.upcpocket.app.ui.components.campusTabPane
import com.upcpocket.app.ui.components.campusTabViewport
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.rememberCampusTabInput
import com.upcpocket.app.ui.components.rememberCampusTabPaneMotion
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LostFoundScreen(
    service: LostFoundService,
    imageLoader: LostFoundImageLoader,
    imageProcessor: LostFoundImageProcessor,
    onBack: () -> Unit,
) {
    val active = LocalPluginPageActive.current
    val state by service.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current

    var searchDraft by rememberSaveable { mutableStateOf("") }
    var showPublishSheet by remember { mutableStateOf(false) }
    var publishError by remember { mutableStateOf<String?>(null) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }
    var reportTargetId by remember { mutableStateOf<String?>(null) }
    var reportError by remember { mutableStateOf<String?>(null) }
    var confirmResolveId by remember { mutableStateOf<String?>(null) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    var credentialSaveFailedNotice by remember { mutableStateOf<String?>(null) }
    var confirmResetLocalStore by remember { mutableStateOf(false) }

    val colorScheme = MaterialTheme.colorScheme
    val reducedMotion = rememberCampusReducedMotion()
    val slideSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val feedScrollState = rememberLazyListState()
    val myPostsScrollState = rememberLazyListState()
    val typeTabInput = rememberCampusTabInput()
    val selectedTypeIdx = when (state.selectedType) {
        null -> 0
        LostFoundPostType.LOST -> 1
        LostFoundPostType.FOUND -> 2
    }
    val typePaneMotion = rememberCampusTabPaneMotion(selectedTypeIdx, typeTabInput)
    val nowSec = remember(state.items, state.myPosts, state.refreshing) {
        Instant.now().epochSecond
    }

    LaunchedEffect(active) {
        if (active) {
            service.openIfNeeded()
        }
    }

    BackHandler(enabled = state.showMyPosts) {
        scope.launch { service.setShowMyPosts(false) }
    }

    val canPublish = state.meta.serviceMode != LostFoundServiceMode.READ_ONLY
    val showModeBanner = state.metaLoaded && state.meta.serviceMode != LostFoundServiceMode.NORMAL
    val feedHeaderCount = 3 + if (showModeBanner) 1 else 0

    LodyGlassScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
        ),
        topBar = {
            CampusTopAppBar(
                title = {
                    CampusReducedCrossfade(state.showMyPosts) { showingMine ->
                        Text(
                            text = if (showingMine) "我发布的" else "失物招领",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    CampusIconButton(onClick = {
                        if (state.showMyPosts) {
                            scope.launch { service.setShowMyPosts(false) }
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    CampusIconButton(onClick = {
                        scope.launch { service.setShowMyPosts(!state.showMyPosts) }
                    }) {
                        Crossfade(
                            targetState = state.showMyPosts,
                            animationSpec = tween(
                                durationMillis = if (reducedMotion) CampusMotion.REDUCED_FADE_MS else CampusMotion.MICRO_MS,
                            ),
                            label = "lostfound_mode_icon",
                        ) { showingMine ->
                            Icon(
                                imageVector = if (showingMine) CampusIcons.Outlined.Inventory2 else CampusIcons.Outlined.PersonOutline,
                                contentDescription = if (showingMine) "返回失物招领广场" else "我发布的",
                            )
                        }
                    }
                    CampusIconButton(onClick = {
                        scope.launch { service.refresh() }
                    }) {
                        Icon(CampusIcons.Outlined.Refresh, contentDescription = "刷新")
                    }
                },
            )
        },
        snackbarHost = { GlassSnackbarHost(snackbar) },
        floatingActionButton = {
            if (canPublish) {
                CampusFloatingActionButton(onClick = {
                    publishError = null
                    showPublishSheet = true
                }) {
                    Icon(CampusIcons.Filled.Add, contentDescription = "发布信息")
                }
            }
        },
    ) { innerPadding ->
        val bodyContainerModifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(innerPadding)
            .clipToBounds()
        val listPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 92.dp,
        )
        val viewContent: @Composable (Boolean) -> Unit = { showingMine ->
            val exiting = showingMine != state.showMyPosts
            val paneGuard = if (exiting) LostFoundExitingPage else Modifier.fillMaxSize()
            if (showingMine) {
                LazyColumn(
                    state = myPostsScrollState,
                    modifier = paneGuard,
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (showModeBanner) {
                        item(key = "service_mode_banner", contentType = "banner") {
                            ServiceModeBanner(mode = state.meta.serviceMode)
                        }
                    }
                    item(key = "my_posts_hint", contentType = "hint") {
                        Text(
                            text = "本机保存的发布凭证独立于学校账号，信息自发布起 7 天后自动删除。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.unsavedMyPostIds.isNotEmpty()) {
                        item(key = "my_posts_unsaved_banner", contentType = "banner") {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "有 ${state.unsavedMyPostIds.size} 条发布凭证尚未保存至本机",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.error,
                                    )
                                    Text(
                                        text = state.localStoreError ?: "当前凭证仅暂存在内存中，退出应用前请重试保存或立即处理对应帖子。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CampusButton(onClick = {
                                            scope.launch {
                                                val ok = service.retryPersistUnsavedPosts()
                                                snackbar.showSnackbar(
                                                    if (ok) "管理凭证已加密保存至本机"
                                                    else "仍无法保存，请检查系统锁屏或稍后重试",
                                                )
                                            }
                                        }) { Text("重试保存凭证") }
                                        if (state.localStoreUnreadable) {
                                            CampusTextButton(onClick = { confirmResetLocalStore = true }) {
                                                Text("重置损坏凭证")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.syncingMyPosts && state.myPosts.isEmpty()) {
                        item(key = "my_posts_loading", contentType = "skeleton") {
                            Box(
                                modifier = if (reducedMotion) Modifier else Modifier.animateItem(
                                    fadeInSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                    placementSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                                    fadeOutSpec = tween(120),
                                ),
                            ) {
                                CampusSkeletonCardList(itemCount = 2)
                            }
                        }
                    } else if (state.localStoreUnreadable && state.myPosts.isEmpty()) {
                        item(key = "my_posts_unreadable", contentType = "error") {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "无法读取本机管理凭证",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colorScheme.error,
                                    )
                                    Text(
                                        text = state.localStoreError ?: "本机加密凭证文件暂时无法解密或读取，已保留原文件，避免误删管理权限。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CampusButton(onClick = {
                                            scope.launch {
                                                val ok = service.retryLoadMyPosts()
                                                snackbar.showSnackbar(
                                                    if (ok) "已恢复读取本机管理凭证" else "仍无法读取，已继续保留原文件",
                                                )
                                            }
                                        }) { Text("重试读取") }
                                        CampusTextButton(onClick = { confirmResetLocalStore = true }) {
                                            Text("重置损坏凭证")
                                        }
                                    }
                                }
                            }
                        }
                    } else if (state.myPosts.isEmpty()) {
                        item(key = "my_posts_empty", contentType = "empty") {
                            Box(
                                modifier = if (reducedMotion) Modifier else Modifier.animateItem(
                                    fadeInSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                    placementSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                                    fadeOutSpec = tween(120),
                                ),
                            ) {
                                EmptyStateCard(
                                    title = "暂无本机发布记录",
                                    subtitle = "在本机发布的寻物或招领信息会出现在这里，支持提前标记已找回或删除。",
                                    icon = CampusIcons.Outlined.PersonOutline,
                                    actionLabel = if (canPublish) "去发布" else null,
                                    onAction = if (canPublish) ({
                                        publishError = null
                                        showPublishSheet = true
                                    }) else null,
                                )
                            }
                        }
                    } else {
                        items(
                            items = state.myPosts,
                            key = { "mine:${it.id}" },
                            contentType = { "my_post_card" },
                        ) { rec ->
                            val busy = state.mutatingMyPostId == rec.id
                            MyPostCard(
                                record = rec,
                                nowSec = nowSec,
                                busy = busy,
                                unsaved = rec.id in state.unsavedMyPostIds,
                                primaryColor = colorScheme.primary,
                                mutedColor = colorScheme.onSurfaceVariant,
                                errorColor = colorScheme.error,
                                modifier = if (reducedMotion) Modifier else Modifier.animateItem(
                                    fadeInSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                    placementSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                                    fadeOutSpec = tween(120),
                                ),
                                onOpenDetail = if (rec.status == LostFoundPostStatus.PUBLISHED) {
                                    { scope.launch { service.openDetail(rec.id) } }
                                } else {
                                    null
                                },
                                onResolve = { confirmResolveId = rec.id },
                                onDelete = { confirmDeleteId = rec.id },
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = feedScrollState,
                    modifier = paneGuard.campusTabViewport(typePaneMotion) {
                        feedScrollState.campusTabBodyTop(headerItemCount = feedHeaderCount)
                    },
                    contentPadding = listPadding,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (showModeBanner) {
                        item(key = "service_mode_banner", contentType = "banner") {
                            ServiceModeBanner(mode = state.meta.serviceMode)
                        }
                    }
                    item(key = "type_tabs", contentType = "filters") {
                        CampusSegmentedTabs(
                            tabs = listOf("全部", "寻物", "招领"),
                            selectedIndex = selectedTypeIdx,
                            onSelect = { idx ->
                                val next = when (idx) {
                                    1 -> LostFoundPostType.LOST
                                    2 -> LostFoundPostType.FOUND
                                    else -> null
                                }
                                scope.launch { service.setTypeFilter(next) }
                            },
                            showSelectedIcon = false,
                            input = typeTabInput,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    item(key = "campus_and_category_filters", contentType = "filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                CampusFilterChip(
                                    selected = state.selectedCampus == null,
                                    onClick = { scope.launch { service.setCampusFilter(null) } },
                                    label = { Text("全部校区") },
                                )
                                LostFoundCampus.entries.forEach { campus ->
                                    CampusFilterChip(
                                        selected = state.selectedCampus == campus,
                                        onClick = { scope.launch { service.setCampusFilter(campus) } },
                                        label = { Text(campus.label) },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CampusFilterChip(
                                    selected = state.selectedCategory == null,
                                    onClick = { scope.launch { service.setCategoryFilter(null) } },
                                    label = { Text("全部分类") },
                                )
                                LostFoundCategory.entries.forEach { category ->
                                    CampusFilterChip(
                                        selected = state.selectedCategory == category,
                                        onClick = { scope.launch { service.setCategoryFilter(category) } },
                                        label = { Text(category.label) },
                                    )
                                }
                            }
                        }
                    }

                    item(key = "search_bar", contentType = "search") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlassOutlinedTextField(
                                value = searchDraft,
                                onValueChange = { if (it.length <= 32) searchDraft = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("搜索物品或地点") },
                                leadingIcon = { Icon(CampusIcons.Outlined.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (searchDraft.isNotEmpty()) {
                                        CampusIconButton(onClick = {
                                            searchDraft = ""
                                            scope.launch { service.applySearchQuery("") }
                                        }) {
                                            Icon(CampusIcons.Outlined.Close, contentDescription = "清空搜索")
                                        }
                                    }
                                },
                            )
                            CampusOutlinedButton(
                                onClick = { scope.launch { service.applySearchQuery(searchDraft) } },
                            ) {
                                Text("搜索")
                            }
                        }
                    }

                    when (state.feedState) {
                        LostFoundFeedState.IDLE, LostFoundFeedState.LOADING -> {
                            item(key = "feed_loading", contentType = "skeleton") {
                                Box(
                                    modifier = Modifier
                                        .then(
                                            if (reducedMotion) Modifier else Modifier.animateItem(
                                                fadeInSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                                placementSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                                                fadeOutSpec = tween(120),
                                            ),
                                        )
                                        .campusTabPane(typePaneMotion),
                                ) {
                                    CampusSkeletonCardList(itemCount = 4)
                                }
                            }
                        }
                        LostFoundFeedState.ERROR -> {
                            item(key = "feed_error", contentType = "error") {
                                Box(
                                    modifier = Modifier
                                        .then(
                                            if (reducedMotion) Modifier else Modifier.animateItem(
                                                fadeInSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                                placementSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                                                fadeOutSpec = tween(120),
                                            ),
                                        )
                                        .campusTabPane(typePaneMotion),
                                ) {
                                    EmptyStateCard(
                                        title = "暂时无法加载失物招领",
                                        subtitle = state.feedError ?: "请检查网络连接后重试。",
                                        icon = CampusIcons.Outlined.Inventory2,
                                        actionLabel = "重试",
                                        onAction = { scope.launch { service.refresh() } },
                                    )
                                }
                            }
                        }
                        LostFoundFeedState.READY -> {
                            if (state.items.isEmpty()) {
                                item(key = "feed_empty", contentType = "empty") {
                                    Box(
                                        modifier = Modifier
                                            .then(
                                                if (reducedMotion) Modifier else Modifier.animateItem(
                                                    fadeInSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                                    placementSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                                                    fadeOutSpec = tween(120),
                                                ),
                                            )
                                            .campusTabPane(typePaneMotion),
                                    ) {
                                        EmptyStateCard(
                                            title = "暂无符合条件的信息",
                                            subtitle = "内容仅保留 7 天，可尝试切换校区、分类或清空搜索。",
                                            icon = CampusIcons.Outlined.Inventory2,
                                            actionLabel = if (state.searchQuery.isNotBlank() || state.selectedCategory != null) "重置筛选" else null,
                                            onAction = if (state.searchQuery.isNotBlank() || state.selectedCategory != null) {
                                                {
                                                    searchDraft = ""
                                                    scope.launch {
                                                        service.setCategoryFilter(null)
                                                        service.applySearchQuery("")
                                                    }
                                                }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                            } else {
                                items(
                                    items = state.items,
                                    key = { it.id },
                                    contentType = { "post_summary" },
                                ) { item ->
                                    PostSummaryCard(
                                        item = item,
                                        nowSec = nowSec,
                                        imageLoader = imageLoader,
                                        mutedColor = colorScheme.onSurfaceVariant,
                                        foundContainer = colorScheme.tertiaryContainer,
                                        foundContent = colorScheme.onTertiaryContainer,
                                        lostContainer = colorScheme.secondaryContainer,
                                        lostContent = colorScheme.onSecondaryContainer,
                                        thumbPlaceholderColor = colorScheme.surfaceContainerHighest,
                                        modifier = Modifier
                                            .then(
                                                if (reducedMotion) Modifier else Modifier.animateItem(
                                                    fadeInSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                                    placementSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                                                    fadeOutSpec = tween(120),
                                                ),
                                            )
                                            .campusTabPane(typePaneMotion),
                                        onClick = { scope.launch { service.openDetail(item.id) } },
                                    )
                                }
                                if (state.nextCursor.isNotBlank()) {
                                    item(key = "load_more", contentType = "footer") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp)
                                                .then(
                                                    if (reducedMotion) Modifier else Modifier.animateItem(
                                                        fadeInSpec = tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong),
                                                        placementSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
                                                        fadeOutSpec = tween(120),
                                                    ),
                                                )
                                                .campusTabPane(typePaneMotion),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CampusOutlinedButton(
                                                enabled = !state.loadingMore,
                                                onClick = { scope.launch { service.loadMore() } },
                                            ) {
                                                Text(if (state.loadingMore) "加载中…" else "加载更多")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (reducedMotion) {
            CampusReducedCrossfade(
                targetState = state.showMyPosts,
                modifier = bodyContainerModifier,
                content = viewContent,
            )
        } else {
            AnimatedContent(
                targetState = state.showMyPosts,
                modifier = bodyContainerModifier,
                transitionSpec = {
                    val transform = if (targetState) {
                        campusSlideEnterTransition(slideSign) togetherWith campusSlideExitTransition(slideSign)
                    } else {
                        campusSlidePopEnterTransition(slideSign) togetherWith campusSlidePopExitTransition(slideSign)
                    }
                    transform using null
                },
                label = "lostfound_view_switch",
            ) { showingMine ->
                viewContent(showingMine)
            }
        }
    }

    // Detail sheet
    if (state.selectedDetailPostId != null) {
        val ownRecord = state.selectedDetailPostId?.let { service.ownRecordFor(it) }
        GlassModalBottomSheet(
            onDismissRequest = { service.closeDetail() },
            skipPartiallyExpanded = true,
        ) {
            DetailSheetContent(
                loading = state.detailLoading,
                error = state.detailError,
                detail = state.selectedDetail,
                nowSec = nowSec,
                imageLoader = imageLoader,
                isOwner = ownRecord != null,
                busy = state.mutatingMyPostId == state.selectedDetailPostId,
                onRetry = {
                    val id = state.selectedDetailPostId ?: return@DetailSheetContent
                    scope.launch { service.openDetail(id) }
                },
                onCopyContact = { contact ->
                    clipboard.setText(AnnotatedString(contact))
                },
                onPreviewImage = { path -> previewImagePath = path },
                onReport = {
                    reportError = null
                    reportTargetId = state.selectedDetail?.id
                },
                onResolve = {
                    confirmResolveId = state.selectedDetail?.id
                },
                onDelete = {
                    confirmDeleteId = state.selectedDetail?.id
                },
            )
        }
    }

    // Publish sheet
    if (showPublishSheet) {
        GlassModalBottomSheet(
            onDismissRequest = {
                if (!state.submittingPost) {
                    publishError = null
                    showPublishSheet = false
                }
            },
            skipPartiallyExpanded = true,
        ) {
            PublishSheetContent(
                defaultCampus = state.defaultPublishCampus,
                imagesAllowed = state.meta.imagesAllowed,
                maxImages = state.meta.maxImages.coerceIn(0, LOST_FOUND_MAX_IMAGES),
                submitting = state.submittingPost,
                errorMessage = publishError,
                imageProcessor = imageProcessor,
                onClearError = { publishError = null },
                onLocalError = { msg -> publishError = msg },
                onCancel = {
                    publishError = null
                    showPublishSheet = false
                },
                onSubmit = { draft ->
                    publishError = null
                    scope.launch {
                        when (val res = service.submitPost(draft)) {
                            is LostFoundSubmitOutcome.PublishedAndSaved -> {
                                publishError = null
                                showPublishSheet = false
                                snackbar.showSnackbar(
                                    res.response.notice.ifBlank { "发布成功，管理凭证已加密保存至本机（内容保留 7 天）" },
                                )
                            }
                            is LostFoundSubmitOutcome.PublishedCredentialSaveFailed -> {
                                publishError = null
                                showPublishSheet = false
                                credentialSaveFailedNotice = res.storageMessage
                            }
                            is LostFoundSubmitOutcome.ResultUnknown -> {
                                publishError = res.message
                            }
                            is LostFoundSubmitOutcome.Rejected -> {
                                publishError = res.message
                            }
                        }
                    }
                },
            )
        }
    }

    // Report dialog
    if (reportTargetId != null) {
        ReportDialog(
            submitting = state.submittingReport,
            errorMessage = reportError,
            onClearError = { reportError = null },
            onDismiss = {
                if (!state.submittingReport) {
                    reportError = null
                    reportTargetId = null
                }
            },
            onSubmit = { reason, note ->
                val targetId = reportTargetId ?: return@ReportDialog
                reportError = null
                scope.launch {
                    when (val res = service.submitReport(targetId, reason, note)) {
                        is LostFoundResult.Success -> {
                            reportError = null
                            reportTargetId = null
                            snackbar.showSnackbar(
                                if (res.value.folded) "已收到举报，该信息已暂时折叠待复核"
                                else "已提交举报，感谢反馈",
                            )
                        }
                        is LostFoundResult.Failure -> {
                            reportError = res.message
                        }
                    }
                }
            },
        )
    }

    // Resolve confirmation dialog
    if (confirmResolveId != null) {
        val targetId = confirmResolveId!!
        CampusAlertDialog(
            onDismissRequest = { confirmResolveId = null },
            title = { Text("确认标记已完成？") },
            text = { Text("标记「已找回 / 已归还」后，该信息将立即从失物招领广场下架。") },
            confirmButton = {
                CampusButton(onClick = {
                    confirmResolveId = null
                    scope.launch {
                        when (val res = service.resolveMyPost(targetId)) {
                            is LostFoundResult.Success -> snackbar.showSnackbar("已下架并标记为已完成")
                            is LostFoundResult.Failure -> snackbar.showSnackbar(res.message)
                        }
                    }
                }) { Text("确认下架") }
            },
            dismissButton = {
                CampusTextButton(onClick = { confirmResolveId = null }) { Text("取消") }
            },
        )
    }

    // Delete confirmation dialog
    if (confirmDeleteId != null) {
        val targetId = confirmDeleteId!!
        CampusAlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = { Text("确认删除这条信息？") },
            text = { Text("删除后正文与关联图片将立即清除，且无法恢复。") },
            confirmButton = {
                CampusButton(onClick = {
                    confirmDeleteId = null
                    scope.launch {
                        when (val res = service.deleteMyPost(targetId)) {
                            is LostFoundResult.Success -> snackbar.showSnackbar("已删除")
                            is LostFoundResult.Failure -> snackbar.showSnackbar(res.message)
                        }
                    }
                }) { Text("删除") }
            },
            dismissButton = {
                CampusTextButton(onClick = { confirmDeleteId = null }) { Text("取消") }
            },
        )
    }

    // Credential save failed warning dialog after post was already published
    if (credentialSaveFailedNotice != null) {
        val storageDetail = credentialSaveFailedNotice!!
        CampusAlertDialog(
            onDismissRequest = { credentialSaveFailedNotice = null },
            title = { Text("帖子已发布，但管理凭证保存失败") },
            text = {
                Text(
                    "信息已成功发布，但本机加密保存管理凭证失败（$storageDetail）。" +
                        "当前会话内凭证暂存在内存中，你可以重试保存，或立即前往「我发布的」标记完成/删除；" +
                        "若在保存成功前退出应用，将无法再自主撤回该帖子。",
                )
            },
            confirmButton = {
                CampusButton(onClick = {
                    scope.launch {
                        val ok = service.retryPersistUnsavedPosts()
                        if (ok) {
                            credentialSaveFailedNotice = null
                            snackbar.showSnackbar("管理凭证已加密保存至本机")
                        } else {
                            snackbar.showSnackbar("仍无法保存，请前往「我发布的」处理")
                        }
                    }
                }) { Text("重试保存凭证") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CampusTextButton(onClick = {
                        credentialSaveFailedNotice = null
                        scope.launch { service.setShowMyPosts(true) }
                    }) { Text("前往我发布的") }
                    CampusTextButton(onClick = { credentialSaveFailedNotice = null }) { Text("知道了") }
                }
            },
        )
    }

    // Explicit reset confirmation for unreadable local manageToken file
    if (confirmResetLocalStore) {
        CampusAlertDialog(
            onDismissRequest = { confirmResetLocalStore = false },
            title = { Text("确认重置损坏的凭证文件？") },
            text = {
                Text("此操作仅清除本机无法读取的加密凭证文件，不会删除服务端已发布的帖子。重置后若仍有待保存的内存凭证，将立即重新加密写入。")
            },
            confirmButton = {
                CampusButton(onClick = {
                    confirmResetLocalStore = false
                    scope.launch {
                        val ok = service.resetUnreadableLocalStore()
                        snackbar.showSnackbar(if (ok) "已完成本机凭证重置" else "重置失败，请稍后重试")
                    }
                }) { Text("确认重置") }
            },
            dismissButton = {
                CampusTextButton(onClick = { confirmResetLocalStore = false }) { Text("取消") }
            },
        )
    }

    // Full-screen edge-to-edge image preview dialog
    if (previewImagePath != null) {
        FullScreenImageDialog(
            relativePath = previewImagePath!!,
            imageLoader = imageLoader,
            onDismiss = { previewImagePath = null },
        )
    }
}

@Composable
private fun ServiceModeBanner(mode: LostFoundServiceMode) {
    val text = when (mode) {
        LostFoundServiceMode.PRE_REVIEW_ALL -> "当前处于全量先审模式，新发布内容经审核通过后展示。"
        LostFoundServiceMode.TEXT_ONLY -> "当前暂不支持上传图片，仅保留纯文字发布与浏览。"
        LostFoundServiceMode.READ_ONLY -> "服务当前处于只读维护状态，暂不支持发布或举报。"
        LostFoundServiceMode.NORMAL -> return
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

private val LostFoundExitingPage = Modifier
    .fillMaxSize()
    .focusProperties { canFocus = false }
    .clearAndSetSemantics {}
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }

private sealed interface DetailSheetState {
    data object Loading : DetailSheetState
    data class Error(val message: String) : DetailSheetState
    data class Ready(val detail: LostFoundPostDetail) : DetailSheetState
    data object Empty : DetailSheetState
}

@Composable
private fun PostSummaryCard(
    item: LostFoundPostSummary,
    nowSec: Long,
    imageLoader: LostFoundImageLoader,
    mutedColor: Color,
    foundContainer: Color,
    foundContent: Color,
    lostContainer: Color,
    lostContent: Color,
    thumbPlaceholderColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    GlassCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        text = item.type.label,
                        containerColor = if (item.type == LostFoundPostType.FOUND) foundContainer else lostContainer,
                        contentColor = if (item.type == LostFoundPostType.FOUND) foundContent else lostContent,
                    )
                    Text(
                        text = "${item.campus.label} · ${item.category.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${if (item.type == LostFoundPostType.FOUND) "拾获：" else "遗失："}${item.location}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatShortTime(item.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                    )
                    Text(
                        text = formatRemainingDays(item.expiresAt, nowSec),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                    )
                    if (item.imageCount > 1) {
                        Text(
                            text = "${item.imageCount} 图",
                            style = MaterialTheme.typography.labelSmall,
                            color = mutedColor,
                        )
                    }
                }
            }
            if (item.thumbnailUrl.isNotBlank()) {
                LostFoundRemoteImage(
                    relativePath = item.thumbnailUrl,
                    imageLoader = imageLoader,
                    maxEdgePx = 360,
                    size = 76.dp,
                    placeholderColor = thumbPlaceholderColor,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)),
                )
            }
        }
    }
}

@Composable
private fun MyPostCard(
    record: LostFoundMyPostRecord,
    nowSec: Long,
    busy: Boolean,
    unsaved: Boolean = false,
    primaryColor: Color,
    mutedColor: Color,
    errorColor: Color,
    modifier: Modifier = Modifier,
    onOpenDetail: (() -> Unit)?,
    onResolve: () -> Unit,
    onDelete: () -> Unit,
) {
    GlassCard(modifier = modifier.fillMaxWidth(), onClick = onOpenDetail) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(text = record.status.label)
                if (unsaved) {
                    StatusPill(text = "凭证未落盘")
                }
                Text(
                    text = "${record.type.label} · ${record.campus.label} · ${record.category.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = record.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${formatShortTime(record.createdAt)} · ${formatRemainingDays(record.expiresAt, nowSec)}",
                style = MaterialTheme.typography.labelSmall,
                color = mutedColor,
            )
            if (record.status == LostFoundPostStatus.FOLDED_BY_REPORTS) {
                Text(
                    text = "该信息收到多次举报已暂时隐藏，等待管理员复核。",
                    style = MaterialTheme.typography.bodySmall,
                    color = errorColor,
                )
            }
            val canResolve = record.status == LostFoundPostStatus.PUBLISHED ||
                record.status == LostFoundPostStatus.FOLDED_BY_REPORTS
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canResolve) {
                    CampusOutlinedButton(enabled = !busy, onClick = onResolve) {
                        Text(
                            text = if (record.type == LostFoundPostType.FOUND) "已归还" else "已找回",
                            color = primaryColor,
                        )
                    }
                }
                CampusTextButton(enabled = !busy, onClick = onDelete, contentColor = errorColor) {
                    Text(if (busy) "处理中…" else "删除")
                }
            }
        }
    }
}

@Composable
private fun DetailSheetContent(
    loading: Boolean,
    error: String?,
    detail: LostFoundPostDetail?,
    nowSec: Long,
    imageLoader: LostFoundImageLoader,
    isOwner: Boolean,
    busy: Boolean,
    onRetry: () -> Unit,
    onCopyContact: (String) -> Unit,
    onPreviewImage: (String) -> Unit,
    onReport: () -> Unit,
    onResolve: () -> Unit,
    onDelete: () -> Unit,
) {
    val reducedMotion = rememberCampusReducedMotion()
    val detailState: DetailSheetState = when {
        loading -> DetailSheetState.Loading
        error != null -> DetailSheetState.Error(error)
        detail != null -> DetailSheetState.Ready(detail)
        else -> DetailSheetState.Empty
    }
    val renderDetailState: @Composable (DetailSheetState) -> Unit = { stage ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (stage) {
                DetailSheetState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }
                is DetailSheetState.Error -> {
                    EmptyStateCard(
                        title = "无法读取详情",
                        subtitle = stage.message,
                        actionLabel = "重试",
                        onAction = onRetry,
                    )
                }
                is DetailSheetState.Ready -> {
                    val detail = stage.detail
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(text = detail.type.label)
                        Text(
                            text = "${detail.campus.label} · ${detail.category.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = detail.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "发布于 ${formatShortTime(detail.createdAt)} · ${formatRemainingDays(detail.expiresAt, nowSec)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (detail.description.isNotBlank()) {
                        Text(text = detail.description, style = MaterialTheme.typography.bodyMedium)
                    }
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "${if (detail.type == LostFoundPostType.FOUND) "拾获地点" else "遗失地点"}：${detail.location}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (detail.occurredAt.isNotBlank()) {
                                Text(
                                    text = "大致时间：${detail.occurredAt}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            if (detail.pickupLocation.isNotBlank()) {
                                Text(
                                    text = "暂存/领取地点：${detail.pickupLocation}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            if (detail.contact.isNotBlank()) {
                                var copiedContact by remember(detail.id) { mutableStateOf(false) }
                                LaunchedEffect(copiedContact) {
                                    if (copiedContact) {
                                        delay(2000)
                                        copiedContact = false
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "联系方式：${detail.contact}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    CampusTextButton(onClick = {
                                        onCopyContact(detail.contact)
                                        copiedContact = true
                                    }) {
                                        Icon(
                                            CampusIcons.Outlined.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (copiedContact) "已复制" else "复制")
                                    }
                                }
                            }
                        }
                    }
                    if (detail.images.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            detail.images.forEach { img ->
                                LostFoundRemoteImage(
                                    relativePath = img.thumbUrl,
                                    imageLoader = imageLoader,
                                    maxEdgePx = 480,
                                    size = 112.dp,
                                    placeholderColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onPreviewImage(img.fullUrl) },
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isOwner) {
                            CampusButton(enabled = !busy, onClick = onResolve) {
                                Text(if (detail.type == LostFoundPostType.FOUND) "已归还" else "已找回")
                            }
                            CampusTextButton(
                                enabled = !busy,
                                onClick = onDelete,
                                contentColor = MaterialTheme.colorScheme.error,
                            ) {
                                Icon(CampusIcons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("删除")
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        CampusTextButton(onClick = onReport) {
                            Icon(CampusIcons.Outlined.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("举报")
                        }
                    }
                }
                DetailSheetState.Empty -> Unit
            }
        }
    }
    if (reducedMotion) {
        CampusReducedCrossfade(targetState = detailState, content = renderDetailState)
    } else {
        AnimatedContent(
            targetState = detailState,
            transitionSpec = {
                fadeIn(tween(CampusMotion.MICRO_MS, easing = CampusMotion.EaseOutStrong)) togetherWith
                    fadeOut(tween(120))
            },
            label = "lostfound_detail_state",
        ) { stage ->
            renderDetailState(stage)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PublishSheetContent(
    defaultCampus: LostFoundCampus,
    imagesAllowed: Boolean,
    maxImages: Int,
    submitting: Boolean,
    errorMessage: String?,
    imageProcessor: LostFoundImageProcessor,
    onClearError: () -> Unit,
    onLocalError: (String) -> Unit,
    onCancel: () -> Unit,
    onSubmit: (LostFoundCreateDraft) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberCampusReducedMotion()
    val publishTypeInput = rememberCampusTabInput()
    val fieldEnter = remember(reducedMotion) {
        if (reducedMotion) {
            fadeIn(tween(CampusMotion.REDUCED_FADE_MS))
        } else {
            fadeIn(tween(CampusMotion.MICRO_MS, delayMillis = 30, easing = CampusMotion.EaseOutStrong)) +
                expandVertically(tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong))
        }
    }
    val fieldExit = remember(reducedMotion) {
        if (reducedMotion) {
            fadeOut(tween(CampusMotion.REDUCED_FADE_MS))
        } else {
            fadeOut(tween(120)) +
                shrinkVertically(tween(CampusMotion.EXIT_MS, easing = CampusMotion.EaseOutStrong))
        }
    }
    var type by remember { mutableStateOf(LostFoundPostType.LOST) }
    var campus by remember(defaultCampus) { mutableStateOf(defaultCampus) }
    var category by remember { mutableStateOf(LostFoundCategory.CAMPUS_CARD) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var pickupLocation by remember { mutableStateOf("") }
    var occurredAt by remember { mutableStateOf("") }
    var images by remember { mutableStateOf<List<CompressedUploadImage>>(emptyList()) }
    var compressing by remember { mutableStateOf(false) }

    val pickerMaxItems = maxImages.coerceAtLeast(2)
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = pickerMaxItems),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val remaining = (maxImages - images.size).coerceAtLeast(0)
        val targets = uris.take(remaining)
        if (targets.isEmpty()) return@rememberLauncherForActivityResult
        onClearError()
        compressing = true
        scope.launch {
            val next = mutableListOf<CompressedUploadImage>()
            var lastErr: String? = null
            targets.forEachIndexed { idx, uri ->
                when (val res = imageProcessor.compressFromUri(uri, images.size + idx)) {
                    is ImageCompressResult.Success -> next += res.image
                    is ImageCompressResult.Failure -> lastErr = res.message
                }
            }
            images = (images + next).take(maxImages)
            compressing = false
            if (lastErr != null) onLocalError(lastErr)
        }
    }

    // Place imePadding() before verticalScroll() per edge-to-edge guidelines.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("发布失物招领", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

        CampusSegmentedTabs(
            tabs = listOf("寻物启事", "失物招领"),
            selectedIndex = if (type == LostFoundPostType.LOST) 0 else 1,
            onSelect = {
                type = if (it == 0) LostFoundPostType.LOST else LostFoundPostType.FOUND
                onClearError()
            },
            showSelectedIcon = false,
            input = publishTypeInput,
            modifier = Modifier.fillMaxWidth(),
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LostFoundCampus.entries.forEach { c ->
                CampusFilterChip(
                    selected = campus == c,
                    onClick = {
                        campus = c
                        onClearError()
                    },
                    label = { Text(c.label) },
                )
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LostFoundCategory.entries.forEach { cat ->
                CampusFilterChip(
                    selected = category == cat,
                    onClick = {
                        category = cat
                        onClearError()
                    },
                    label = { Text(cat.label) },
                )
            }
        }

        GlassOutlinedTextField(
            value = title,
            onValueChange = {
                if (it.length <= 60) {
                    title = it
                    onClearError()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("物品简述（必填，2–60 字）") },
        )
        GlassOutlinedTextField(
            value = location,
            onValueChange = {
                if (it.length <= 80) {
                    location = it
                    onClearError()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(if (type == LostFoundPostType.FOUND) "拾获地点（必填）" else "遗失地点（必填）") },
        )
        GlassOutlinedTextField(
            value = contact,
            onValueChange = {
                if (it.length <= 80) {
                    contact = it
                    onClearError()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = {
                Text(
                    if (type == LostFoundPostType.FOUND) "联系方式（与领取地点至少填一项）"
                    else "联系方式（必填，如微信/QQ/电话）",
                )
            },
        )
        AnimatedVisibility(
            visible = type == LostFoundPostType.FOUND,
            enter = fieldEnter,
            exit = fieldExit,
        ) {
            GlassOutlinedTextField(
                value = pickupLocation,
                onValueChange = {
                    if (it.length <= 80) {
                        pickupLocation = it
                        onClearError()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("暂存/领取地点（如门卫或服务台）") },
            )
        }
        GlassOutlinedTextField(
            value = occurredAt,
            onValueChange = {
                if (it.length <= 40) {
                    occurredAt = it
                    onClearError()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("大致时间（选填，如 今天上午 / 12-25）") },
        )
        GlassOutlinedTextField(
            value = description,
            onValueChange = {
                if (it.length <= 400) {
                    description = it
                    onClearError()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4,
            label = { Text("补充说明（选填，最多 400 字）") },
        )

        if (maxImages > 0) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CampusOutlinedButton(
                        enabled = imagesAllowed && !compressing && !submitting && images.size < maxImages,
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    ) {
                        Icon(CampusIcons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                !imagesAllowed -> "暂不支持上传图片"
                                compressing -> "压缩处理中…"
                                else -> "添加图片（${images.size}/$maxImages）"
                            },
                        )
                    }
                    if (!imagesAllowed) {
                        Text(
                            text = "当前仅保留纯文字发布",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                AnimatedVisibility(
                    visible = images.isNotEmpty(),
                    enter = fieldEnter,
                    exit = fieldExit,
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        images.forEach { img ->
                            CompressedImageThumbnail(
                                image = img,
                                enabled = !submitting,
                                onRemove = {
                                    images = images.filterNot { it.id == img.id }
                                    onClearError()
                                },
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "内容将公开展示并在 7 天后自动删除。请勿在文字或未打码照片中包含身份证号、银行卡号、完整学号或密码；图片会自动压缩并移除拍摄位置信息，删帖或下架后即时撤回但无法收回他人已保存的副本。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        AnimatedVisibility(
            visible = !errorMessage.isNullOrBlank(),
            enter = fieldEnter,
            exit = fieldExit,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = errorMessage.orEmpty(),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            CampusTextButton(enabled = !submitting, onClick = onCancel) { Text("取消") }
            Spacer(Modifier.width(8.dp))
            CampusButton(
                enabled = !submitting && !compressing,
                onClick = {
                    val draft = LostFoundCreateDraft(
                        type = type,
                        campus = campus,
                        category = category,
                        title = title,
                        description = description,
                        location = location,
                        contact = contact,
                        pickupLocation = pickupLocation,
                        occurredAt = occurredAt,
                        images = images,
                    )
                    val validationError = validateCreateDraft(draft)
                    if (validationError != null) {
                        onLocalError(validationError)
                    } else {
                        onSubmit(draft)
                    }
                },
            ) {
                Text(if (submitting) "提交中…" else "发布")
            }
        }
    }
}

@Composable
private fun CompressedImageThumbnail(
    image: CompressedUploadImage,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val preview by produceState<ImageBitmap?>(initialValue = null, key1 = image.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier = Modifier.size(76.dp)) {
        val bmp = preview
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "已选图片",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(CampusIcons.Outlined.Image, contentDescription = null)
            }
        }
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.6f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(22.dp)
                .clickable(enabled = enabled, onClick = onRemove),
        ) {
            Icon(
                CampusIcons.Outlined.Close,
                contentDescription = "移除图片",
                tint = Color.White,
                modifier = Modifier.padding(3.dp),
            )
        }
    }
}

@Composable
private fun LostFoundRemoteImage(
    relativePath: String,
    imageLoader: LostFoundImageLoader,
    maxEdgePx: Int,
    size: Dp,
    placeholderColor: Color,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = relativePath, key2 = maxEdgePx) {
        value = imageLoader.load(relativePath, maxEdgePx)?.asImageBitmap()
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = "物品图片",
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size),
        )
    } else {
        Box(
            modifier = modifier.size(size).background(placeholderColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CampusIcons.Outlined.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportDialog(
    submitting: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (LostFoundReportReason, String) -> Unit,
) {
    var reason by remember { mutableStateOf(LostFoundReportReason.SPAM) }
    var note by remember { mutableStateOf("") }
    CampusAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("举报这条信息") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LostFoundReportReason.entries.forEach { r ->
                        CampusFilterChip(
                            selected = reason == r,
                            onClick = {
                                reason = r
                                onClearError()
                            },
                            label = { Text(r.label) },
                        )
                    }
                }
                GlassOutlinedTextField(
                    value = note,
                    onValueChange = {
                        if (it.length <= 120) {
                            note = it
                            onClearError()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("补充说明（选填）") },
                    maxLines = 3,
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            CampusButton(
                enabled = !submitting,
                onClick = { onSubmit(reason, note) },
            ) {
                Text(if (submitting) "提交中…" else "提交举报")
            }
        },
        dismissButton = {
            CampusTextButton(enabled = !submitting, onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun FullScreenImageDialog(
    relativePath: String,
    imageLoader: LostFoundImageLoader,
    onDismiss: () -> Unit,
) {
    val reducedMotion = rememberCampusReducedMotion()
    val entryProgress = remember { Animatable(0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            CampusMotion.animateReducedAlphaTo(entryProgress, 1f)
        } else {
            entryProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(CampusMotion.TRANSITION_MS, easing = CampusMotion.EaseOutStrong),
            )
        }
    }
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = relativePath) {
        value = imageLoader.load(relativePath, 1440)?.asImageBitmap()
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = entryProgress.value }
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss),
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = "图片预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .graphicsLayer {
                            val scale = if (reducedMotion) 1f else 0.94f + 0.06f * entryProgress.value
                            scaleX = scale
                            scaleY = scale
                        },
                )
            } else {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            CampusIconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .safeDrawingPadding()
                    .padding(12.dp),
            ) {
                Icon(CampusIcons.Outlined.Close, contentDescription = "关闭预览", tint = Color.White)
            }
        }
    }
}
