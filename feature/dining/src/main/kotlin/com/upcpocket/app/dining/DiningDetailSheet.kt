package com.upcpocket.app.dining

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.upcpocket.app.communityauth.CommunityUser
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.icons.CampusIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

@Composable
fun DiningRemoteImage(
    relativePath: String,
    imageLoader: DiningImageLoader,
    maxEdgePx: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, relativePath, maxEdgePx) {
        value = if (relativePath.isBlank()) null else imageLoader.load(relativePath, maxEdgePx)
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = CampusIcons.Outlined.Utensils,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

private class HeaderFlipRef {
    var headerCoords: LayoutCoordinates? = null
    var lastOpenId: String? = null
    var lastSwipeDir: Int = 0
}

/**
 * Layer 3 enlarged dining hall detail panel faithfully implementing PR #95:
 * - Leaves right 78dp exposed so the 58dp stall index strip stays visible & interactive.
 * - Single-header FLIP transition from tapped card straight to top of enlarged hall, followed by body scaleY unfold.
 * - Horizontal swipe switches stalls with rubber-band drag preview & crisp slide-in.
 * - Pull-down from header or top of scroll shows damped cue pill and dismisses past 62dp.
 * - Exclusively wired to real DiningService backend data (zero mock ratings or reviews).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiningSpatialDetailPanel(
    stall: DiningStall,
    canteenShortName: String,
    floorCode: String,
    activeIndex: Int,
    poolSize: Int,
    prevStall: DiningStall?,
    nextStall: DiningStall?,
    openFromRect: Rect?,
    swipeDirToken: Int,
    detail: DiningStallDetail?,
    detailLoading: Boolean,
    reviews: List<DiningReview>,
    reviewsLoading: Boolean,
    hasMoreReviews: Boolean,
    reviewSort: DiningReviewSort,
    isFavorite: Boolean,
    currentUser: CommunityUser?,
    imageLoader: DiningImageLoader,
    palette: DiningSpatialPalette,
    coords: DiningCoordinateRegistry,
    bottomClearance: Dp,
    onCollapse: () -> Unit,
    onStepStall: (delta: Int) -> Unit,
    onToggleFavorite: () -> Unit,
    onSortChange: (DiningReviewSort) -> Unit,
    onLoadMoreReviews: () -> Unit,
    onOpenComposer: (draftText: String) -> Unit,
    onEditReview: (DiningReview) -> Unit,
    onDeleteReview: (DiningReview) -> Unit,
    onToggleLike: (DiningReview) -> Unit,
    onReportReview: (DiningReview, DiningReportReason, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val cardScrollState = rememberScrollState()
    val flipRef = remember { HeaderFlipRef() }

    val flipProgress = remember { Animatable(1f) }
    val bodyUnfold = remember { Animatable(0f) }
    val panelPullRawPx = remember { Animatable(0f) }
    val swipeDragPx = remember { Animatable(0f) }
    val cardEnterPx = remember { Animatable(0f) }
    val cardEnterAlpha = remember { Animatable(1f) }

    var startDxPx by remember { mutableFloatStateOf(0f) }
    var startDyPx by remember { mutableFloatStateOf(0f) }
    var startSx by remember { mutableFloatStateOf(1f) }
    var startSy by remember { mutableFloatStateOf(1f) }
    var wasPullReady by remember { mutableStateOf(false) }

    var quickDraft by remember(stall.id) { mutableStateOf("") }
    var previewPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }
    var reportingReview by remember { mutableStateOf<DiningReview?>(null) }
    var deletingReview by remember { mutableStateOf<DiningReview?>(null) }

    val currentOnCollapse by rememberUpdatedState(onCollapse)
    val currentOnStep by rememberUpdatedState(onStepStall)

    val pullCloseThresholdPx = with(density) { 62.dp.toPx() }
    val maxPullPx = with(density) { 130.dp.toPx() }
    val swipeThresholdPx = with(density) { 44.dp.toPx() }
    val maxSwipePreviewPx = with(density) { 72.dp.toPx() }
    val enterShiftPx = with(density) { 32.dp.toPx() }

    // Orchestrate closed->open FLIP vs stall-to-stall horizontal transition.
    LaunchedEffect(stall.id, swipeDirToken) {
        val isInitialOpen = flipRef.lastOpenId == null
        flipRef.lastOpenId = stall.id
        cardScrollState.scrollTo(0)
        panelPullRawPx.snapTo(0f)
        swipeDragPx.snapTo(0f)
        wasPullReady = false

        if (isInitialOpen) {
            bodyUnfold.snapTo(0f)
            val hc = flipRef.headerCoords
            val st = coords.stageCoords
            val toRect = if (hc != null && st != null && hc.isAttached && st.isAttached) {
                runCatching { st.localBoundingBoxOf(hc, clipBounds = false) }.getOrNull()
            } else {
                null
            }
            if (openFromRect != null && toRect != null && openFromRect.width > 0f && toRect.width > 0f) {
                startDxPx = openFromRect.left - toRect.left
                startDyPx = openFromRect.top - toRect.top
                startSx = (openFromRect.width / toRect.width).coerceIn(0.45f, 1.05f)
                startSy = (openFromRect.height / toRect.height).coerceIn(0.55f, 1.05f)
                flipProgress.snapTo(0f)
                launch {
                    flipProgress.animateTo(1f, tween(durationMillis = 230, easing = DiningSpatialEase))
                }
                delay(150L)
                bodyUnfold.animateTo(1f, tween(durationMillis = 250, easing = DiningSpatialEase))
            } else {
                flipProgress.snapTo(1f)
                bodyUnfold.animateTo(1f, tween(durationMillis = 250, easing = DiningSpatialEase))
            }
        } else {
            flipProgress.snapTo(1f)
            bodyUnfold.snapTo(1f)
            val dir = swipeDirToken.coerceIn(-1, 1)
            if (dir != 0) {
                cardEnterPx.snapTo(if (dir > 0) enterShiftPx else -enterShiftPx)
                cardEnterAlpha.snapTo(0.35f)
                launch {
                    cardEnterPx.animateTo(0f, tween(durationMillis = 210, easing = DiningSpatialEase))
                }
                launch {
                    cardEnterAlpha.animateTo(1f, tween(durationMillis = 170, easing = DiningSpatialEase))
                }
            } else {
                cardEnterPx.snapTo(0f)
                cardEnterAlpha.snapTo(1f)
            }
        }
    }

    val pullNestedScroll = remember(pullCloseThresholdPx, density) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0f && panelPullRawPx.value > 0f) {
                    val consumed = available.y.coerceAtLeast(-panelPullRawPx.value)
                    val next = (panelPullRawPx.value + consumed).coerceAtLeast(0f)
                    scope.launch { panelPullRawPx.snapTo(next) }
                    val ready = next >= pullCloseThresholdPx
                    if (ready && !wasPullReady) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    wasPullReady = ready
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && cardScrollState.value == 0) {
                    val next = (panelPullRawPx.value + available.y).coerceAtLeast(0f)
                    scope.launch { panelPullRawPx.snapTo(next) }
                    val ready = next >= pullCloseThresholdPx
                    if (ready && !wasPullReady) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    wasPullReady = ready
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (panelPullRawPx.value > 0f) {
                    val raw = panelPullRawPx.value
                    wasPullReady = false
                    if (raw >= pullCloseThresholdPx) {
                        panelPullRawPx.snapTo(0f)
                        currentOnCollapse()
                    } else {
                        panelPullRawPx.animateTo(0f, tween(durationMillis = 240, easing = DiningSpatialEase))
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val activeColor = categoryAccentColor(stall.category)
    val isHalal = stall.category.equals("HALAL", ignoreCase = true)
    val isEmpty = stall.status.equals("EMPTY", ignoreCase = true)
    val isClosed = stall.status.equals("CLOSED", ignoreCase = true)

    val coverUrl = detail?.coverPhotoUrl?.ifBlank { stall.coverPhotoUrl } ?: stall.coverPhotoUrl
    val fullName = detail?.fullName?.ifBlank { stall.fullName.ifBlank { stall.shortName } }
        ?: stall.fullName.ifBlank { stall.shortName }
    val dishes = detail?.dishes?.ifEmpty { stall.dishes } ?: stall.dishes
    val avgScore = detail?.avgScore ?: stall.avgScore
    val avgTaste = detail?.avgTaste ?: stall.avgTaste
    val avgValue = detail?.avgValue ?: stall.avgValue
    val avgSpeed = detail?.avgSpeed ?: stall.avgSpeed
    val reviewCount = detail?.reviewCount ?: stall.reviewCount
    val summary = detail?.summary?.ifBlank { stall.summary } ?: stall.summary
    val zoneLabel = stall.zone.ifBlank { diningCategoryLabel(stall.category) }
    val myActiveReview = reviews.firstOrNull { it.isMine }

    Box(modifier = modifier.fillMaxSize()) {
        // Pull-close floating pill cue.
        PullCloseCuePill(
            pullRawPx = { panelPullRawPx.value },
            thresholdPx = pullCloseThresholdPx,
            palette = palette,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp),
        )

        // Enlarged hall panel (right 78dp leaves 58dp stall index rail exposed).
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 8.dp, end = 78.dp, top = 8.dp, bottom = bottomClearance)
                .graphicsLayer {
                    val pull = (panelPullRawPx.value * 0.55f).coerceIn(0f, maxPullPx)
                    translationY = pull
                    val s = (1f - pull / with(density) { 1600.dp.toPx() }).coerceAtLeast(0.93f)
                    scaleX = s
                    scaleY = s
                    alpha = (1f - pull / with(density) { 260.dp.toPx() }).coerceAtLeast(0.55f)
                }
                .clip(RoundedCornerShape(14.dp))
                .background(if (isHalal) palette.greenSoft else palette.hallBg)
                .border(
                    width = 1.dp,
                    color = if (isHalal) palette.green.copy(alpha = 0.36f) else palette.hallLine,
                    shape = RoundedCornerShape(14.dp),
                )
                .drawWithCache {
                    val dotColor = palette.hallLine.copy(alpha = 0.55f)
                    val step = 16.dp.toPx()
                    val r = 1.2.dp.toPx()
                    onDrawBehind {
                        var y = step / 2f
                        while (y < size.height) {
                            var x = step / 2f
                            while (x < size.width) {
                                drawCircle(dotColor, radius = r, center = Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                    }
                }
                .padding(7.dp),
        ) {
            // REAL DOCKED HEADER — direct FLIP animation.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onPlaced { flipRef.headerCoords = it }
                    .graphicsLayer {
                        val t = flipProgress.value
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = startDxPx * (1f - t)
                        translationY = startDyPx * (1f - t)
                        scaleX = startSx + (1f - startSx) * t
                        scaleY = startSy + (1f - startSy) * t
                    }
                    .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp))
                    .background(activeColor)
                    .pointerInput(stall.id) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var dx = 0f
                            var dy = 0f
                            var mode: Char? = null
                            while (true) {
                                val event = awaitPointerEvent()
                                val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) {
                                    when (mode) {
                                        'x' -> {
                                            if (abs(dx) >= swipeThresholdPx) {
                                                scope.launch { swipeDragPx.snapTo(0f) }
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                currentOnStep(if (dx < 0f) 1 else -1)
                                            } else {
                                                scope.launch {
                                                    swipeDragPx.animateTo(0f, tween(210, easing = DiningSpatialEase))
                                                }
                                            }
                                        }
                                        'y' -> {
                                            wasPullReady = false
                                            if (dy >= pullCloseThresholdPx) {
                                                scope.launch { panelPullRawPx.snapTo(0f) }
                                                currentOnCollapse()
                                            } else {
                                                scope.launch {
                                                    panelPullRawPx.animateTo(0f, tween(240, easing = DiningSpatialEase))
                                                }
                                            }
                                        }
                                    }
                                    break
                                }
                                val step = ch.position - ch.previousPosition
                                dx += step.x
                                dy += step.y
                                if (mode == null) {
                                    if (abs(dx) > slop && abs(dx) > abs(dy) * 1.15f) {
                                        mode = 'x'
                                    } else if (dy > slop && dy > abs(dx) * 1.15f) {
                                        mode = 'y'
                                    }
                                }
                                when (mode) {
                                    'x' -> {
                                        ch.consume()
                                        val clamped = (dx * 0.45f).coerceIn(-maxSwipePreviewPx, maxSwipePreviewPx)
                                        scope.launch { swipeDragPx.snapTo(clamped) }
                                    }
                                    'y' -> {
                                        ch.consume()
                                        val raw = dy.coerceAtLeast(0f)
                                        scope.launch { panelPullRawPx.snapTo(raw) }
                                        val ready = raw >= pullCloseThresholdPx
                                        if (ready && !wasPullReady) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        wasPullReady = ready
                                    }
                                }
                            }
                        }
                    }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 6.dp)
                        .width(30.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.42f)),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(bottom = 3.dp),
                        ) {
                            Text(
                                text = stall.code,
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White.copy(alpha = 0.22f))
                                    .padding(horizontal = 6.dp, vertical = 1.5.dp),
                            )
                            Text(
                                text = zoneLabel,
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 1.5.dp),
                            )
                            if (poolSize > 0) {
                                Text(
                                    text = "${(activeIndex + 1).coerceAtLeast(1)}/$poolSize",
                                    color = Color.White.copy(alpha = 0.80f),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                        Text(
                            text = fullName,
                            color = Color.White,
                            fontSize = 15.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(
                            modifier = Modifier
                                .size(27.dp)
                                .clip(CircleShape)
                                .background(if (isFavorite) Color(0x4DFFE169) else Color.White.copy(alpha = 0.18f))
                                .clickable(onClick = onToggleFavorite),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "★",
                                color = if (isFavorite) Color(0xFFFFE169) else Color.White,
                                fontSize = 13.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(27.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.18f))
                                .clickable(onClick = onCollapse),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("✕", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(top = 6.dp, bottom = 5.dp),
                    color = Color.White.copy(alpha = 0.18f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "← 左右滑切窗 · 标题下滑收起 ↓",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "收起",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.16f))
                            .clickable(onClick = onCollapse)
                            .padding(horizontal = 7.5.dp, vertical = 2.dp),
                    )
                }
            }

            // Unfoldable Card Body.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val u = bodyUnfold.value
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleY = 0.04f + 0.96f * u
                        alpha = u
                    }
                    .clip(RoundedCornerShape(bottomStart = 11.dp, bottomEnd = 11.dp))
                    .background(palette.surface)
                    .drawBehind {
                        val sw = 1.dp.toPx()
                        drawLine(palette.line, Offset(sw / 2f, 0f), Offset(sw / 2f, size.height), sw)
                        drawLine(palette.line, Offset(size.width - sw / 2f, 0f), Offset(size.width - sw / 2f, size.height), sw)
                        drawLine(palette.line, Offset(0f, size.height - sw / 2f), Offset(size.width, size.height - sw / 2f), sw)
                    },
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .nestedScroll(pullNestedScroll)
                        .pointerInput(stall.id) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Final)
                                    if (ev.changes.none { it.pressed }) {
                                        if (panelPullRawPx.value > 0f) {
                                            val raw = panelPullRawPx.value
                                            wasPullReady = false
                                            if (raw >= pullCloseThresholdPx) {
                                                scope.launch { panelPullRawPx.snapTo(0f) }
                                                currentOnCollapse()
                                            } else {
                                                scope.launch {
                                                    panelPullRawPx.animateTo(0f, tween(240, easing = DiningSpatialEase))
                                                }
                                            }
                                        }
                                        break
                                    }
                                }
                            }
                        }
                        .pointerInput(stall.id) {
                            val slop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var dx = 0f
                                var dy = 0f
                                var lockedX = false
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) {
                                        if (lockedX) {
                                            if (abs(dx) >= swipeThresholdPx) {
                                                scope.launch { swipeDragPx.snapTo(0f) }
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                currentOnStep(if (dx < 0f) 1 else -1)
                                            } else {
                                                scope.launch {
                                                    swipeDragPx.animateTo(0f, tween(210, easing = DiningSpatialEase))
                                                }
                                            }
                                        }
                                        break
                                    }
                                    val step = ch.position - ch.previousPosition
                                    dx += step.x
                                    dy += step.y
                                    if (!lockedX) {
                                        if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                            break
                                        }
                                        if (abs(dx) > slop && abs(dx) > abs(dy) * 1.15f) {
                                            lockedX = true
                                            ch.consume()
                                        }
                                    } else {
                                        ch.consume()
                                    }
                                    if (lockedX) {
                                        val clamped = (dx * 0.45f).coerceIn(-maxSwipePreviewPx, maxSwipePreviewPx)
                                        scope.launch { swipeDragPx.snapTo(clamped) }
                                    }
                                }
                            }
                        }
                        .graphicsLayer {
                            val drag = swipeDragPx.value
                            translationX = drag + cardEnterPx.value
                            val dragAlpha = (1f - abs(drag) / with(density) { 240.dp.toPx() }).coerceAtLeast(0.65f)
                            alpha = dragAlpha * cardEnterAlpha.value
                        }
                        .verticalScroll(cardScrollState)
                        .padding(start = 11.dp, end = 11.dp, top = 10.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    // Editorial stats bar.
                    if (isEmpty) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    val sw = 1.dp.toPx()
                                    drawLine(palette.line, Offset(0f, 0f), Offset(size.width, 0f), sw)
                                    drawLine(palette.line, Offset(0f, size.height), Offset(size.width, size.height), sw)
                                }
                                .padding(vertical = 7.dp, horizontal = 6.dp),
                        ) {
                            Text("暂空", color = palette.ink, fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text("公益宣传板", color = palette.inkMuted, fontSize = 9.5.sp)
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    val sw = 1.dp.toPx()
                                    drawLine(palette.line, Offset(0f, 0f), Offset(size.width, 0f), sw)
                                    drawLine(palette.line, Offset(0f, size.height), Offset(size.width, size.height), sw)
                                }
                                .padding(vertical = 7.dp),
                        ) {
                            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                Text(
                                    text = if (avgScore != null && reviewCount > 0) {
                                        String.format(Locale.US, "★ %.1f", avgScore)
                                    } else {
                                        "暂无评分"
                                    },
                                    color = if (reviewCount > 0) palette.brass else palette.inkMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = if (reviewCount > 0) 13.5.sp else 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                                Text("$reviewCount 条食评", color = palette.inkMuted, fontSize = 9.5.sp)
                            }
                            Box(Modifier.width(1.dp).height(30.dp).background(palette.line))
                            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                Text(
                                    text = if (stall.refPrice > 0) "¥${stall.refPrice}" else "-",
                                    color = palette.ink,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                                Text("学生人均", color = palette.inkMuted, fontSize = 9.5.sp)
                            }
                            Box(Modifier.width(1.dp).height(30.dp).background(palette.line))
                            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                Text(
                                    text = if (isClosed) "暂闭" else "营业中",
                                    color = if (isClosed) palette.red else palette.ink,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                                Text(zoneLabel, color = palette.inkMuted, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    // Hero photo.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9.5f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.surfaceStone)
                            .border(1.dp, palette.line, RoundedCornerShape(9.dp))
                            .clickable(enabled = coverUrl.isNotBlank()) {
                                previewPhoto = coverUrl to "${stall.code} · $fullName"
                            },
                    ) {
                        DiningRemoteImage(
                            relativePath = coverUrl,
                            imageLoader = imageLoader,
                            maxEdgePx = 1080,
                            contentDescription = fullName,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Text(
                            text = "现场实拍 · ${stall.code}",
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(7.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xB8161618))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                        if (coverUrl.isNotBlank()) {
                            Text(
                                text = "放大 ↗",
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 9.5.sp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(7.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0x94161618))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    if (detailLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = activeColor,
                            trackColor = palette.line,
                        )
                    }

                    // Quote box.
                    if (summary.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(topEnd = 7.dp, bottomEnd = 7.dp))
                                .background(palette.surface2)
                                .drawBehind {
                                    drawRect(activeColor, Offset.Zero, androidx.compose.ui.geometry.Size(2.5.dp.toPx(), size.height))
                                }
                                .padding(start = 11.dp, end = 9.dp, top = 7.dp, bottom = 7.dp),
                        ) {
                            Text(
                                text = "口碑速览  $summary",
                                color = palette.inkSub,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }

                    // Dishes list (hairline rows).
                    if (dishes.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Text("招牌菜品与参考价", color = palette.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("实拍采集", color = palette.inkMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .drawBehind {
                                        drawLine(palette.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                                    },
                            ) {
                                dishes.forEach { d ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .drawBehind {
                                                val y = size.height - 0.5.dp.toPx()
                                                drawLine(palette.line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                                            }
                                            .padding(vertical = 7.5.dp, horizontal = 1.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(d.name, color = palette.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            if (d.note.isNotBlank()) {
                                                Text(d.note, color = palette.inkMuted, fontSize = 10.sp)
                                            }
                                        }
                                        if (d.priceText.isNotBlank()) {
                                            Text(
                                                text = d.priceText,
                                                color = activeColor,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3-dimension rating card (real backend scores only).
                    if (!isEmpty) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surface2)
                                .border(1.dp, palette.line, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("多维口碑", color = palette.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (avgScore != null && reviewCount > 0) {
                                        String.format(Locale.US, "%.1f / 5.0", avgScore)
                                    } else {
                                        "暂无评分"
                                    },
                                    color = if (reviewCount > 0) palette.brass else palette.inkMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            SpatialDimensionBar("口味口碑", avgTaste, activeColor, palette)
                            SpatialDimensionBar("性价比", avgValue, activeColor, palette)
                            SpatialDimensionBar("出餐速度", avgSpeed, activeColor, palette)
                        }
                    }

                    // Reviews header + sort pills.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("同学真实食评", color = palette.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("共 ${reviews.size} 条已加载", color = palette.inkMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            DiningReviewSort.entries.forEach { s ->
                                val selected = reviewSort == s
                                Text(
                                    text = s.label,
                                    color = if (selected) Color.White else palette.inkSub,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (selected) palette.ink else palette.surface2)
                                        .border(1.dp, if (selected) palette.ink else palette.line, CircleShape)
                                        .clickable { onSortChange(s) }
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    // Quick tags & inline quick composer.
                    if (!isEmpty) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            DINING_QUICK_TAGS.forEach { tag ->
                                Text(
                                    text = "+ $tag",
                                    color = palette.inkSub,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(palette.surface)
                                        .border(1.dp, palette.line, CircleShape)
                                        .clickable { quickDraft = appendDiningQuickTag(quickDraft, tag) }
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.surface2)
                            .border(1.dp, palette.line, RoundedCornerShape(9.dp))
                            .padding(start = 8.dp, end = 5.5.dp, top = 5.5.dp, bottom = 5.5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (quickDraft.isEmpty()) {
                                Text(
                                    text = when {
                                        currentUser == null -> "登录后分享真实体验…"
                                        myActiveReview != null -> "点击编辑你的评价…"
                                        else -> "吃过这家？写一句评价试试…"
                                    },
                                    color = palette.inkMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = quickDraft,
                                onValueChange = { if (it.length <= 500) quickDraft = it },
                                singleLine = true,
                                enabled = myActiveReview == null,
                                textStyle = TextStyle(color = palette.ink, fontSize = 11.5.sp),
                                cursorBrush = SolidColor(activeColor),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { onOpenComposer(quickDraft) }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Text(
                            text = when {
                                currentUser == null -> "登录"
                                myActiveReview != null -> "编辑"
                                else -> "发布"
                            },
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(activeColor)
                                .clickable {
                                    if (myActiveReview != null) {
                                        onEditReview(myActiveReview)
                                    } else {
                                        onOpenComposer(quickDraft)
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }

                    // Reviews list.
                    if (reviews.isEmpty() && !reviewsLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(topEnd = 7.dp, bottomEnd = 7.dp))
                                .background(palette.surface2)
                                .drawBehind {
                                    drawRect(activeColor, Offset.Zero, androidx.compose.ui.geometry.Size(2.5.dp.toPx(), size.height))
                                }
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = if (isEmpty) {
                                    "该档口暂空，暂无学生评价。"
                                } else {
                                    "还没有已发布的评价，来分享第一份真实体验吧。"
                                },
                                color = palette.inkSub,
                                fontSize = 11.5.sp,
                            )
                        }
                    } else {
                        reviews.forEach { review ->
                            SpatialReviewCard(
                                review = review,
                                canteenShortName = canteenShortName,
                                floorCode = floorCode,
                                stallCode = stall.code,
                                imageLoader = imageLoader,
                                palette = palette,
                                onImageClick = { url -> previewPhoto = url to "${stall.code} · 同学实拍" },
                                onToggleLike = { onToggleLike(review) },
                                onEdit = { onEditReview(review) },
                                onDelete = { deletingReview = review },
                                onReport = { reportingReview = review },
                            )
                        }
                    }

                    if (reviewsLoading) {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = activeColor)
                        }
                    } else if (hasMoreReviews) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.surface2)
                                .border(1.dp, palette.line, RoundedCornerShape(8.dp))
                                .clickable(onClick = onLoadMoreReviews)
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("加载更多评价", color = palette.inkSub, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Bottom Prev / Next bar.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface2)
                        .drawBehind {
                            drawLine(palette.line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val prevLabel = prevStall?.let { "← ${it.code} ${it.shortName}" } ?: "← 上一窗"
                    val nextLabel = nextStall?.let { "${it.code} ${it.shortName} →" } ?: "下一窗 →"
                    StepFooterButton(
                        text = prevLabel,
                        enabled = prevStall != null && poolSize > 1,
                        palette = palette,
                        onClick = { onStepStall(-1) },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    StepFooterButton(
                        text = nextLabel,
                        enabled = nextStall != null && poolSize > 1,
                        palette = palette,
                        onClick = { onStepStall(1) },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }

    previewPhoto?.let { (url, cap) ->
        FullscreenImageDialog(
            relativePath = url,
            caption = cap,
            imageLoader = imageLoader,
            onDismiss = { previewPhoto = null },
        )
    }

    reportingReview?.let { target ->
        ReportReviewDialog(
            onDismiss = { reportingReview = null },
            onSubmit = { reason, note ->
                reportingReview = null
                onReportReview(target, reason, note)
            },
        )
    }

    deletingReview?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingReview = null },
            title = { Text("删除这条评价？") },
            text = { Text("删除后评价与图片会立即撤下，之后仍可重新评价该档口。") },
            confirmButton = {
                TextButton(onClick = {
                    deletingReview = null
                    onDeleteReview(target)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingReview = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun PullCloseCuePill(
    pullRawPx: () -> Float,
    thresholdPx: Float,
    palette: DiningSpatialPalette,
    modifier: Modifier = Modifier,
) {
    val raw = pullRawPx()
    val show = raw > 8f
    val ready = raw >= thresholdPx
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = if (show) 1f else 0f
                translationY = if (show) 0f else -10.dp.toPx()
            }
            .clip(CircleShape)
            .background(if (ready) palette.accent else Color(0xE0161618))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Text(
            text = if (ready) "✓ 松手关闭窗口" else "↓ 继续下滑关闭窗口",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun StepFooterButton(
    text: String,
    enabled: Boolean,
    palette: DiningSpatialPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(palette.surface)
            .border(1.dp, palette.line, RoundedCornerShape(7.dp))
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            color = palette.ink,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SpatialDimensionBar(
    label: String,
    value: Double?,
    barColor: Color,
    palette: DiningSpatialPalette,
) {
    val ratio = ((value ?: 0.0) / 5.0).toFloat().coerceIn(0f, 1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(
            text = label,
            color = palette.inkSub,
            fontSize = 10.5.sp,
            modifier = Modifier.width(50.dp),
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(5.dp)
                .clip(CircleShape)
                .background(palette.line),
        ) {
            if (ratio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(barColor),
                )
            }
        }
        Text(
            text = value?.let { String.format(Locale.US, "%.1f", it) } ?: "-",
            color = palette.ink,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(25.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpatialReviewCard(
    review: DiningReview,
    canteenShortName: String,
    floorCode: String,
    stallCode: String,
    imageLoader: DiningImageLoader,
    palette: DiningSpatialPalette,
    onImageClick: (String) -> Unit,
    onToggleLike: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
) {
    val timeText = formatDiningRelativeTime(review.createdAt)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(palette.surface2)
            .border(1.dp, palette.line, RoundedCornerShape(9.dp))
            .padding(horizontal = 9.5.dp, vertical = 8.5.dp),
        verticalArrangement = Arrangement.spacedBy(4.5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = review.authorNickname.ifBlank { "校园食客" },
                    color = palette.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (timeText.isNotBlank()) {
                    Text(timeText, color = palette.inkMuted, fontSize = 9.5.sp, maxLines = 1)
                }
            }
            Text(
                text = String.format(Locale.US, "%.1f ★", review.overallScore),
                color = palette.brass,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = buildString {
                append("口味 ${review.tasteScore} · 性价比 ${review.valueScore} · 速度 ${review.speedScore}")
                if (review.spentYuan != null) append(" · 人均 ¥${review.spentYuan}")
                if (review.recommendedDish.isNotBlank()) append(" · 推荐 ${review.recommendedDish}")
            },
            color = palette.inkMuted,
            fontSize = 9.5.sp,
        )
        Text(
            text = review.content,
            color = palette.inkSub,
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
        )
        if (review.images.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                review.images.forEach { img ->
                    DiningRemoteImage(
                        relativePath = img.thumbUrl,
                        imageLoader = imageLoader,
                        maxEdgePx = 420,
                        contentDescription = "评价实拍图",
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onImageClick(img.fullUrl) },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$canteenShortName $floorCode · $stallCode",
                color = palette.inkMuted,
                fontSize = 10.sp,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (review.isMine) {
                    Text(
                        text = "编辑",
                        color = palette.inkSub,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onEdit).padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                    Text(
                        text = "删除",
                        color = palette.red,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onDelete).padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                } else {
                    Text(
                        text = "举报",
                        color = palette.inkMuted,
                        fontSize = 10.sp,
                        modifier = Modifier.clickable(onClick = onReport).padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = "👍 ${review.likeCount}",
                    color = if (review.likedByMe) palette.accent else palette.inkMuted,
                    fontSize = 10.5.sp,
                    fontWeight = if (review.likedByMe) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (review.likedByMe) palette.accentSoft else Color.Transparent)
                        .clickable(onClick = onToggleLike)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun FullscreenImageDialog(
    relativePath: String,
    caption: String = "",
    imageLoader: DiningImageLoader,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF00C0C0E))
                .clickable(onClick = onDismiss)
                .safeDrawingPadding()
                .padding(20.dp),
        ) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DiningRemoteImage(
                    relativePath = relativePath,
                    imageLoader = imageLoader,
                    maxEdgePx = 1440,
                    contentDescription = "放大图片",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Transparent),
                )
                if (caption.isNotBlank()) {
                    Text(
                        text = caption,
                        color = Color.White.copy(alpha = 0.86f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Icon(CampusIcons.Filled.Close, contentDescription = "关闭预览", tint = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportReviewDialog(
    onDismiss: () -> Unit,
    onSubmit: (DiningReportReason, String) -> Unit,
) {
    var reason by remember { mutableStateOf(DiningReportReason.SPAM) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("举报评价") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DiningReportReason.entries.forEach { r ->
                        CampusFilterChip(
                            selected = reason == r,
                            onClick = { reason = r },
                            label = { Text(r.label) },
                        )
                    }
                }
                GlassOutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 200) note = it },
                    label = { Text("补充说明（选填）") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(reason, note) }) { Text("提交举报") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
