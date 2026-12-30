package com.upcpocket.app.dining

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.communityauth.CommunityAuthDialog
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.icons.CampusIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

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
    val palette = rememberDiningSpatialPalette()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val coords = remember { DiningCoordinateRegistry() }
    val floorScrollState = rememberScrollState()

    val safeInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    val safePadding = safeInsets.asPaddingValues()
    val bottomClearance = dockClearance + safePadding.calculateBottomPadding() + 8.dp

    var showAuthDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var composingStall by remember { mutableStateOf<DiningStall?>(null) }
    var editingReview by remember { mutableStateOf<DiningReview?>(null) }
    var composerInitialDraft by remember { mutableStateOf("") }
    var pendingDraftAfterAuth by remember { mutableStateOf<Pair<DiningStall, String>?>(null) }

    var openFromRect by remember { mutableStateOf<Rect?>(null) }
    var swipeDirToken by remember { mutableIntStateOf(0) }
    var searchFocused by remember { mutableStateOf(false) }

    // Slot machine state.
    var slotBusy by remember { mutableStateOf(false) }
    var slotFrameVisible by remember { mutableStateOf(false) }
    var slotWin by remember { mutableStateOf(false) }
    var slotBadgeText by remember { mutableStateOf("🎰 吃什么？") }
    var slotLitStallId by remember { mutableStateOf<String?>(null) }
    var slotJob by remember { mutableStateOf<Job?>(null) }
    val slotTargetY = remember { Animatable(0f) }

    // Top floating toast state (matching PR #95 `.toast`).
    var toastText by remember { mutableStateOf<String?>(null) }
    var toastVisible by remember { mutableStateOf(false) }
    var toastJob by remember { mutableStateOf<Job?>(null) }

    fun showToast(msg: String) {
        if (msg.isBlank()) return
        toastJob?.cancel()
        toastText = msg
        toastVisible = true
        toastJob = scope.launch {
            delay(1900L)
            toastVisible = false
        }
    }

    fun cancelSlot() {
        slotJob?.cancel()
        slotJob = null
        slotBusy = false
        slotFrameVisible = false
        slotWin = false
        slotLitStallId = null
    }

    DisposableEffect(Unit) {
        onDispose {
            slotJob?.cancel()
            toastJob?.cancel()
        }
    }

    LaunchedEffect(active, sessionUser?.id) {
        if (active && sessionUser != null) service.onAuthSuccessRefresh()
    }

    LaunchedEffect(state.infoMessage) {
        val msg = state.infoMessage ?: return@LaunchedEffect
        showToast(msg)
        service.clearMessages()
    }

    LaunchedEffect(authState.statusNotice) {
        val msg = authState.statusNotice ?: return@LaunchedEffect
        showToast(msg)
        service.communityAuth.clearStatusNotice()
    }

    val catalog = state.catalog
    val floors = catalog?.floors.orEmpty().sortedBy { it.sortOrder }
    val activeFloor = floors.firstOrNull { it.id == state.selectedFloorId } ?: floors.firstOrNull()
    val allStalls = catalog?.stalls.orEmpty()
    val floorStalls = remember(activeFloor?.id, allStalls, activeFloor?.layout) {
        activeFloor?.let { orderedFloorStalls(it, allStalls) }.orEmpty()
    }
    val floorFavCount = remember(floorStalls, state.favoriteStallIds) {
        floorStalls.count { it.id in state.favoriteStallIds }
    }
    val searchHits = remember(floors, allStalls, state.searchQuery) {
        filterSearchStalls(floors, allStalls, state.searchQuery, limit = 10)
    }

    val activeStall = state.activeStallId?.let { id -> floorStalls.firstOrNull { it.id == id } ?: allStalls.firstOrNull { it.id == id } }
    val navPool = remember(floorStalls, state.favoriteStallIds, state.favoritesOnly) {
        navigationPool(floorStalls, state.favoriteStallIds, state.favoritesOnly)
    }
    val activePoolIdx = activeStall?.let { st -> navPool.indexOfFirst { it.id == st.id } } ?: -1
    val prevStall = if (navPool.size > 1 && activePoolIdx != -1) {
        navPool[(activePoolIdx - 1 + navPool.size) % navPool.size]
    } else null
    val nextStall = if (navPool.size > 1 && activePoolIdx != -1) {
        navPool[(activePoolIdx + 1) % navPool.size]
    } else null

    val isFocused = activeStall != null
    val focusProgress by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = DiningSpatialEase),
        label = "DiningFocusProgress",
    )

    val toastAlpha by animateFloatAsState(
        targetValue = if (toastVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = DiningSpatialEase),
        label = "DiningToastAlpha",
    )
    val toastShiftDp by animateFloatAsState(
        targetValue = if (toastVisible) 0f else -26f,
        animationSpec = tween(durationMillis = 240, easing = DiningSpatialEase),
        label = "DiningToastShift",
    )

    fun collapseFocus() {
        openFromRect = null
        swipeDirToken = 0
        service.closeStall()
    }

    fun openStallAnimated(stall: DiningStall, fromRect: Rect?, dir: Int = 0) {
        val wasClosed = state.activeStallId == null
        openFromRect = if (wasClosed) fromRect else null
        swipeDirToken = if (wasClosed) 0 else dir
        scope.launch {
            service.openStall(stall.id)
        }
        // Vertically center the selected stall slot on the right index rail.
        scope.launch {
            delay(16L)
            val targetScroll = coords.targetScrollToCenter(stall.id, floorScrollState.value, floorScrollState.maxValue)
            if (targetScroll != null) {
                floorScrollState.animateScrollTo(targetScroll, tween(280, easing = DiningSpatialEase))
            }
        }
    }

    fun runSlotReel() {
        if (slotBusy || activeFloor == null) return
        if (isFocused) collapseFocus()
        val candidates = slotCandidatePool(floorStalls, state.favoriteStallIds, state.favoritesOnly)
        if (candidates.isEmpty()) {
            showToast("当前没有营业中的候选档口")
            return
        }
        cancelSlot()
        slotBusy = true
        slotWin = false
        slotFrameVisible = true
        slotBadgeText = "🎰 吃什么？"

        slotJob = scope.launch {
            try {
                val winner = candidates[Random.nextInt(candidates.size)]
                val maxScroll = floorScrollState.maxValue.coerceAtLeast(1)
                val halfH = (coords.stageHeightPx / 2f).coerceAtLeast(120f)
                slotTargetY.snapTo(halfH)

                val candidateMidY = HashMap<String, Float>(candidates.size)
                candidates.forEach { st ->
                    coords.cardCenterYInScrollContent(st.id, floorScrollState.value)?.let {
                        candidateMidY[st.id] = it
                    }
                }
                val winnerMid = candidateMidY[winner.id]
                val targetScroll = if (winnerMid != null) {
                    (winnerMid - halfH).roundToInt().coerceIn(0, maxScroll)
                } else {
                    0
                }

                val startScroll = floorScrollState.value.toFloat()
                val wrappedDelta = ((targetScroll - startScroll) % maxScroll + maxScroll) % maxScroll
                val totalDist = maxScroll * 2f + wrappedDelta
                val durationNanos = 2_000_000_000L
                val t0 = withFrameNanos { it }
                var lastLitId: String? = null

                while (true) {
                    val now = withFrameNanos { it }
                    val p = ((now - t0).toFloat() / durationNanos.toFloat()).coerceIn(0f, 1f)
                    val ease = 1f - (1f - p).toDouble().pow(3.6).toFloat()
                    val scrollTarget = if (p < 1f) {
                        ((startScroll + totalDist * ease) % maxScroll).roundToInt()
                    } else {
                        targetScroll
                    }
                    floorScrollState.scrollTo(scrollTarget)

                    val viewportMid = scrollTarget + halfH
                    var closest: DiningStall? = null
                    var bestDist = Float.MAX_VALUE
                    for (c in candidates) {
                        val mid = candidateMidY[c.id] ?: continue
                        val d = abs(mid - viewportMid)
                        if (d < bestDist) {
                            bestDist = d
                            closest = c
                        }
                    }
                    if (closest != null && closest.id != lastLitId) {
                        slotLitStallId = closest.id
                        lastLitId = closest.id
                        slotBadgeText = "🎰 ${closest.code} ${closest.shortName}"
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    if (p >= 1f) break
                }

                slotLitStallId = winner.id
                slotWin = true
                slotBadgeText = "🎯 就吃这家：${winner.code} ${winner.shortName}"
                val finalWinnerRect = coords.cardRectInStage(winner.id)
                val finalWinY = finalWinnerRect?.center?.y ?: halfH
                slotTargetY.animateTo(finalWinY, tween(180, easing = DiningSpatialEase))
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                delay(460L)
                slotFrameVisible = false
                slotWin = false
                slotLitStallId = null
                slotBusy = false
                showToast("🎯 今天吃：${winner.code} ${winner.shortName}！")
                openStallAnimated(winner, coords.cardRectInStage(winner.id))
            } catch (ce: CancellationException) {
                slotBusy = false
                slotFrameVisible = false
                slotWin = false
                slotLitStallId = null
                throw ce
            }
        }
    }

    BackHandler(enabled = active && isFocused) {
        collapseFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ===== TOP HEADER (PR #95 exact two-row compact chrome) =====
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.glass)
                        .drawBehind {
                            val y = size.height - 0.5.dp.toPx()
                            drawLine(palette.line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                        }
                        .padding(
                            top = safePadding.calculateTopPadding() + 8.dp,
                            start = safePadding.calculateLeftPadding(layoutDirection) + 12.dp,
                            end = safePadding.calculateRightPadding(layoutDirection) + 12.dp,
                            bottom = 8.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    // Row 1: optional back + Brand title + tag | 2F/3F segmented switch + account + refresh.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (onBack != null) {
                                Box(
                                    modifier = Modifier
                                        .size(29.dp)
                                        .clip(CircleShape)
                                        .background(palette.surface2)
                                        .border(1.dp, palette.line, CircleShape)
                                        .clickable(onClick = onBack),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = CampusIcons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "返回",
                                        tint = palette.inkSub,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Text(
                                text = activeFloor?.title?.ifBlank { "珠山餐厅 · ${activeFloor.code}" } ?: "珠山餐厅",
                                color = palette.ink,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val tagLabel = when {
                                state.meta.serviceMode.equals("READ_ONLY", ignoreCase = true) -> "只读"
                                state.isUsingCachedCatalog -> "离线"
                                else -> null
                            }
                            if (tagLabel != null) {
                                Text(
                                    text = tagLabel,
                                    color = palette.accent,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(palette.accentSoft)
                                        .padding(horizontal = 5.5.dp, vertical = 1.5.dp),
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (floors.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.surface2)
                                        .border(1.dp, palette.line, RoundedCornerShape(8.dp))
                                        .padding(2.dp),
                                ) {
                                    floors.forEach { fl ->
                                        val selected = activeFloor?.id == fl.id
                                        Text(
                                            text = fl.code,
                                            color = if (selected) palette.surface else palette.inkSub,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (selected) palette.ink else Color.Transparent)
                                                .clickable {
                                                    if (!selected) {
                                                        cancelSlot()
                                                        collapseFocus()
                                                        coords.clearStalls()
                                                        service.selectFloor(fl.id)
                                                        scope.launch { floorScrollState.scrollTo(0) }
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 3.5.dp),
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 72.dp)
                                    .height(29.dp)
                                    .clip(CircleShape)
                                    .background(palette.surface2)
                                    .border(1.dp, palette.line, CircleShape)
                                    .clickable {
                                        if (sessionUser == null) showAuthDialog = true else showAccountDialog = true
                                    }
                                    .padding(horizontal = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = sessionUser?.nickname ?: "登录",
                                    color = palette.inkSub,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(29.dp)
                                    .clip(CircleShape)
                                    .background(palette.surface2)
                                    .border(1.dp, palette.line, CircleShape)
                                    .clickable { scope.launch { service.activate(forceRefresh = true) } },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = CampusIcons.Outlined.Refresh,
                                    contentDescription = "刷新",
                                    tint = palette.inkSub,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }

                    // Row 2: search bar + favorite pill + "🎰 吃什么？" slot pill.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(33.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(palette.surface2)
                                .border(
                                    width = 1.dp,
                                    color = if (searchFocused) palette.accent else palette.line,
                                    shape = RoundedCornerShape(9.dp),
                                )
                                .padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = CampusIcons.Filled.Search,
                                contentDescription = null,
                                tint = palette.inkMuted,
                                modifier = Modifier.size(14.dp),
                            )
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (state.searchQuery.isEmpty()) {
                                    Text(
                                        text = "搜窗口号、档口名或菜品…",
                                        color = palette.inkMuted,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = state.searchQuery,
                                    onValueChange = { service.updateSearchQuery(it) },
                                    singleLine = true,
                                    textStyle = TextStyle(color = palette.ink, fontSize = 12.5.sp),
                                    cursorBrush = SolidColor(palette.accent),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { searchFocused = it.isFocused },
                                )
                            }
                            if (state.searchQuery.isNotEmpty()) {
                                Text(
                                    text = "✕",
                                    color = palette.inkMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .clickable {
                                            service.updateSearchQuery("")
                                            searchFocused = false
                                            focusManager.clearFocus()
                                        }
                                        .padding(horizontal = 3.dp, vertical = 2.dp),
                                )
                            }
                        }

                        // Favorite filter pill.
                        Row(
                            modifier = Modifier
                                .height(33.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (state.favoritesOnly) palette.brassBg else palette.surface2)
                                .border(1.dp, if (state.favoritesOnly) palette.brass else palette.line, RoundedCornerShape(9.dp))
                                .clickable {
                                    service.toggleFavoritesOnly()
                                    val nextFavOnly = !state.favoritesOnly
                                    showToast(if (nextFavOnly) "已高亮本层收藏窗口 ★" else "已显示本层全部窗口")
                                }
                                .padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "★ $floorFavCount",
                                color = if (state.favoritesOnly) palette.brass else palette.inkSub,
                                fontSize = 11.5.sp,
                                fontWeight = if (state.favoritesOnly) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }

                        // Slot machine pill.
                        Row(
                            modifier = Modifier
                                .height(33.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (slotBusy) palette.accent else palette.accentSoft)
                                .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(9.dp))
                                .clickable(enabled = !slotBusy) { runSlotReel() }
                                .padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (slotBusy) "🎰 挑选中…" else "🎰 吃什么？",
                                color = if (slotBusy) Color.White else palette.accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Sub-strip hint.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .drawBehind {
                        val y = size.height - 0.5.dp.toPx()
                        drawLine(palette.line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    text = if (isFocused) {
                        "← 左右切窗 · 下滑标题/顶缘关闭 ↓"
                    } else {
                        "点选或左滑窗口展开 · 座位同步滚动 · 右上角点「吃什么？」随机选窗"
                    },
                    color = palette.inkMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (state.loadingCatalog) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = palette.accent,
                    trackColor = palette.line,
                )
            }

            if (authState.localClearFailed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.closedBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "本机社区登录文件未能确认删除",
                        color = palette.red,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { scope.launch { service.communityAuth.retryLocalClear() } },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text("重试清理", color = palette.red, fontSize = 11.sp)
                    }
                }
            }

            if (state.errorMessage != null || state.isUsingCachedCatalog) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (state.errorMessage != null) palette.closedBg else palette.surface2)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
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
                        color = if (state.errorMessage != null) palette.red else palette.inkSub,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { scope.launch { service.refreshCatalog() } },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text("重试", color = palette.accent, fontSize = 11.sp)
                    }
                }
            }

            // ===== 3-LAYER STAGE =====
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onPlaced { coords.stageCoords = it }
                    .onSizeChanged {
                        coords.stageWidthPx = it.width.toFloat()
                        coords.stageHeightPx = it.height.toFloat()
                    },
            ) {
                if (catalog == null && !state.loadingCatalog) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    ) {
                        Text(
                            text = if (state.errorMessage != null) "暂未加载到食堂目录" else "暂无食堂数据",
                            color = palette.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Button(
                            onClick = { scope.launch { service.refreshCatalog() } },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        ) {
                            Text("重新加载", color = Color.White)
                        }
                    }
                } else if (activeFloor != null) {
                    // Layer 1: Unified synced floor-plan scroller.
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(floorScrollState, enabled = !slotBusy)
                            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottomClearance + 16.dp),
                    ) {
                        DiningSpatialFloorPlan(
                            floor = activeFloor,
                            floorStalls = floorStalls,
                            favorites = state.favoriteStallIds,
                            favoritesOnly = state.favoritesOnly,
                            focused = isFocused,
                            activeStallId = activeStall?.id,
                            slotLitStallId = slotLitStallId,
                            focusProgress = { focusProgress },
                            palette = palette,
                            coords = coords,
                            onStallTap = { st, rect ->
                                if (slotBusy) return@DiningSpatialFloorPlan
                                if (isFocused && activeStall.id == st.id) {
                                    collapseFocus()
                                } else {
                                    openStallAnimated(st, rect)
                                }
                            },
                            onQuickToggleFavorite = { st ->
                                val willFav = st.id !in state.favoriteStallIds
                                scope.launch {
                                    service.toggleFavorite(st.id, session)
                                    showToast(if (willFav) "已收藏 ${st.code} ${st.shortName} ★" else "已取消收藏 ${st.code} ${st.shortName}")
                                }
                            },
                        )
                    }
                }

                // Layer 2: Slot center target frame overlay.
                SlotTargetFrameOverlay(
                    visible = slotFrameVisible,
                    isWin = slotWin,
                    badgeText = slotBadgeText,
                    targetCenterYProvider = { slotTargetY.value },
                    palette = palette,
                )

                // Layer 3: Enlarged hall detail panel (leaves right 58dp index rail exposed).
                if (activeStall != null) {
                    DiningSpatialDetailPanel(
                        stall = activeStall,
                        floorCode = activeFloor?.code.orEmpty(),
                        activeIndex = activePoolIdx,
                        poolSize = navPool.size,
                        prevStall = prevStall,
                        nextStall = nextStall,
                        openFromRect = openFromRect,
                        swipeDirToken = swipeDirToken,
                        detail = state.activeDetail,
                        detailLoading = state.detailLoading,
                        reviews = state.reviews,
                        reviewsLoading = state.reviewsLoading,
                        hasMoreReviews = state.reviewsCursor.isNotBlank(),
                        reviewSort = state.reviewSort,
                        isFavorite = activeStall.id in state.favoriteStallIds,
                        currentUser = sessionUser,
                        imageLoader = imageLoader,
                        palette = palette,
                        coords = coords,
                        bottomClearance = bottomClearance,
                        onCollapse = ::collapseFocus,
                        onStepStall = { delta ->
                            val next = stepPoolStall(navPool, activeStall.id, delta) ?: return@DiningSpatialDetailPanel
                            if (next.id != activeStall.id) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                openStallAnimated(next, fromRect = null, dir = if (delta > 0) 1 else -1)
                            }
                        },
                        onToggleFavorite = {
                            val willFav = activeStall.id !in state.favoriteStallIds
                            scope.launch {
                                service.toggleFavorite(activeStall.id, session)
                                showToast(if (willFav) "已收藏 ${activeStall.code} ${activeStall.shortName} ★" else "已取消收藏 ${activeStall.code} ${activeStall.shortName}")
                            }
                        },
                        onSortChange = { s -> scope.launch { service.switchReviewSort(s) } },
                        onLoadMoreReviews = { scope.launch { service.loadMoreReviews() } },
                        onOpenComposer = { draft ->
                            if (sessionUser == null) {
                                pendingDraftAfterAuth = activeStall to draft
                                showAuthDialog = true
                            } else {
                                editingReview = null
                                composerInitialDraft = draft
                                composingStall = activeStall
                            }
                        },
                        onEditReview = { rev ->
                            if (sessionUser == null) {
                                showAuthDialog = true
                            } else {
                                editingReview = rev
                                composerInitialDraft = ""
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
                                        is DiningResult.Success -> if (!res.value.folded) showToast("已提交举报")
                                        is DiningResult.Failure -> showToast(res.error.message)
                                    }
                                }
                            }
                        },
                    )
                }

                // Floating cross-floor search dropdown anchored directly under header.
                if (state.searchQuery.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .shadow(12.dp, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surface)
                            .border(1.dp, palette.line, RoundedCornerShape(12.dp))
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(5.dp),
                    ) {
                        if (searchHits.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("未找到匹配档口或菜品", color = palette.inkMuted, fontSize = 12.sp)
                            }
                        } else {
                            searchHits.forEach { hit ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            focusManager.clearFocus()
                                            searchFocused = false
                                            service.updateSearchQuery("")
                                            val switchingFloor = hit.floor.id != activeFloor?.id
                                            if (switchingFloor) {
                                                coords.clearStalls()
                                                service.selectFloor(hit.floor.id)
                                            }
                                            scope.launch {
                                                if (switchingFloor) delay(48L)
                                                val targetScroll = coords.targetScrollToCenter(
                                                    hit.stall.id,
                                                    floorScrollState.value,
                                                    floorScrollState.maxValue,
                                                )
                                                if (targetScroll != null) {
                                                    floorScrollState.scrollTo(targetScroll)
                                                }
                                                delay(16L)
                                                openStallAnimated(hit.stall, coords.cardRectInStage(hit.stall.id))
                                            }
                                        }
                                        .padding(horizontal = 9.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = hit.stall.code,
                                            color = palette.accent,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(palette.accentSoft)
                                                .padding(horizontal = 5.5.dp, vertical = 1.5.dp),
                                        )
                                        Text(
                                            text = hit.stall.fullName.ifBlank { hit.stall.shortName },
                                            color = palette.ink,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = "${hit.floor.code} · ${formatCompactScore(hit.stall)}",
                                        color = palette.inkMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top floating pill toast (matching PR #95 `.toast`).
        val currentToast = toastText
        if (currentToast != null && toastAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = safePadding.calculateTopPadding() + 14.dp)
                    .graphicsLayer {
                        alpha = toastAlpha
                        translationY = with(density) { toastShiftDp.dp.toPx() }
                    }
                    .clip(CircleShape)
                    .background(Color(0xEB161618))
                    .padding(horizontal = 14.dp, vertical = 7.5.dp),
            ) {
                Text(
                    text = currentToast,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (showAuthDialog) {
        CommunityAuthDialog(
            repository = service.communityAuth,
            onDismiss = {
                showAuthDialog = false
                pendingDraftAfterAuth = null
            },
            onSuccess = {
                showAuthDialog = false
                val pending = pendingDraftAfterAuth
                pendingDraftAfterAuth = null
                scope.launch {
                    service.onAuthSuccessRefresh()
                    showToast("登录成功")
                    if (pending != null) {
                        editingReview = null
                        composerInitialDraft = pending.second
                        composingStall = pending.first
                    }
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
            onOpenStall = { stallId ->
                val target = allStalls.firstOrNull { it.id == stallId }
                if (target != null) {
                    val switching = target.floorId != activeFloor?.id
                    if (switching) {
                        coords.clearStalls()
                        service.selectFloor(target.floorId)
                    }
                    openStallAnimated(target, fromRect = null)
                } else {
                    scope.launch { service.openStall(stallId) }
                }
            },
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
            onDismiss = {
                composingStall = null
                editingReview = null
                composerInitialDraft = ""
            },
            onSubmitted = {
                composingStall = null
                editingReview = null
                composerInitialDraft = ""
            },
            initialDraftContent = composerInitialDraft,
        )
    }
}
