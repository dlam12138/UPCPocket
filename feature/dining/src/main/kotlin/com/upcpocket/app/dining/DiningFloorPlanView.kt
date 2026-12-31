package com.upcpocket.app.dining

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Plain non-snapshot coordinate registry populated during placement via [Modifier.onPlaced].
 * All queries happen on demand in event handlers or frame loops to avoid layout feedback loops.
 */
internal class DiningCoordinateRegistry {
    var stageCoords: LayoutCoordinates? = null
    var canvasCoords: LayoutCoordinates? = null
    var stageWidthPx: Float = 0f
    var stageHeightPx: Float = 0f
    var railSlideNormalPx: Float = 0f
    var railSlideHalalPx: Float = 0f
    val stallCoords = HashMap<String, LayoutCoordinates>()

    fun clearStalls() {
        stallCoords.clear()
    }

    fun cardRectInStage(stallId: String): Rect? {
        val st = stageCoords ?: return null
        val sc = stallCoords[stallId] ?: return null
        if (!st.isAttached || !sc.isAttached) return null
        return runCatching { st.localBoundingBoxOf(sc, clipBounds = false) }.getOrNull()
    }

    fun cardCenterYInScrollContent(stallId: String, currentScrollPx: Int): Float? {
        val st = stageCoords ?: return null
        val sc = stallCoords[stallId] ?: return null
        if (!st.isAttached || !sc.isAttached) return null
        val liveRect = runCatching { st.localBoundingBoxOf(sc, clipBounds = false) }.getOrNull() ?: return null
        return liveRect.center.y + currentScrollPx
    }

    fun targetScrollToCenter(stallId: String, currentScrollPx: Int, maxScrollPx: Int): Int? {
        if (stageHeightPx <= 0f) return null
        val centerInContent = cardCenterYInScrollContent(stallId, currentScrollPx) ?: return null
        val target = (centerInContent - stageHeightPx / 2f).roundToInt()
        return target.coerceIn(0, maxScrollPx.coerceAtLeast(0))
    }

    fun visibleStallsInViewport(candidates: List<DiningStall>, marginPx: Float): List<DiningStall> {
        if (stageHeightPx <= 0f) return emptyList()
        return candidates.filter { st ->
            val rect = cardRectInStage(st.id) ?: return@filter false
            rect.bottom > marginPx && rect.top < stageHeightPx - marginPx
        }
    }

    fun rectInCanvas(stallId: String): Rect? {
        val cv = canvasCoords ?: return null
        val sc = stallCoords[stallId] ?: return null
        if (!cv.isAttached || !sc.isAttached) return null
        return runCatching { cv.localBoundingBoxOf(sc, clipBounds = false) }.getOrNull()
    }
}

private fun Modifier.overviewLeftSwipeOpen(
    enabled: Boolean,
    stallId: String,
    coords: DiningCoordinateRegistry,
    onOpen: (Rect?) -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(stallId, enabled) {
        val swipeThresholdPx = 44.dp.toPx()
        val slopPx = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var totalDx = 0f
            var totalDy = 0f
            var lockedHorizontal = false
            var aborted = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (lockedHorizontal && totalDx < -swipeThresholdPx && abs(totalDx) > abs(totalDy) * 1.25f) {
                        change.consume()
                        onOpen(coords.cardRectInStage(stallId))
                    }
                    break
                }
                val step = change.position - change.previousPosition
                totalDx += step.x
                totalDy += step.y
                if (!lockedHorizontal) {
                    if (abs(totalDy) > slopPx && abs(totalDy) > abs(totalDx)) {
                        aborted = true
                        break
                    }
                    if (totalDx < -slopPx && abs(totalDx) > abs(totalDy) * 1.25f) {
                        lockedHorizontal = true
                        change.consume()
                    }
                } else {
                    change.consume()
                }
            }
            if (aborted) return@awaitEachGesture
        }
    }
}

/**
 * Layer 1 unified synced floor-plan faithfully matching PR #95 (`zhushan-dining-spatial-ui.html`).
 * Left dining hall and right wide stall cards scroll together inside one container; in focus mode
 * the stall column slides cleanly via layout-phase [Modifier.offset] so the 58dp right index rail
 * stays both visible and accurately clickable.
 */
@Composable
internal fun DiningSpatialFloorPlan(
    floor: DiningFloor,
    floorStalls: List<DiningStall>,
    favorites: Set<String>,
    favoritesOnly: Boolean,
    focused: Boolean,
    activeStallId: String?,
    slotLitStallId: String?,
    focusProgress: () -> Float,
    palette: DiningSpatialPalette,
    coords: DiningCoordinateRegistry,
    onStallTap: (DiningStall, Rect?) -> Unit,
    onQuickToggleFavorite: (DiningStall) -> Unit,
    modifier: Modifier = Modifier,
) {
    val topStalls = floorStalls.filter { it.isTop }.sortedBy { it.sortOrder }
    val hallSectionId = floor.layout.hallSectionId
    val hallStalls = if (hallSectionId.isNotBlank()) {
        floorStalls.filter { !it.isTop && it.sectionId == hallSectionId }.sortedBy { it.sortOrder }
    } else {
        emptyList()
    }
    val regularStalls = floorStalls.filter { !it.isTop && (hallSectionId.isBlank() || it.sectionId != hallSectionId) }

    val swLeftText = when {
        floor.layout.noElevator && floor.code == "1F" -> "↙ 西南主入口 & 楼梯（无电梯）"
        floor.layout.noElevator -> "↙ 西南主楼梯入口（无电梯）"
        floor.code == "1F" -> "↙ 西南入口 & 客梯主楼梯"
        else -> "↙ 西南客梯 & 主楼梯入口"
    }
    val swRightText = when {
        floor.layout.noElevator && floor.code == "3F" -> "整排开放式自助自选长台"
        floor.layout.noElevator && floor.code == "2F" -> "楼梯旁库迪咖啡 · 单排档口 03~18"
        floor.layout.noElevator -> "单排窗口一字排开 · 无西侧排"
        floor.code == "1F" -> "西侧经济快餐 1-1~1-6 · 直行进大厅"
        else -> "洗手池（7盆）· 左转进档口"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(palette.surface)
            .border(1.dp, palette.line, RoundedCornerShape(15.dp))
            .padding(8.dp)
            .onPlaced { coords.canvasCoords = it },
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        // Top zone (sw-bar + 2F self-service / 3F row4 / 1F row5 / none).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = 1f - 0.78f * focusProgress() },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.surface2)
                    .border(1.dp, palette.line, RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 5.5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = swLeftText,
                    color = palette.blue,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    text = swRightText,
                    color = palette.inkSub,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (topStalls.isNotEmpty() && !floor.topType.equals("none", ignoreCase = true)) {
                if (floor.topType.equals("self", ignoreCase = true)) {
                    val s = topStalls.first()
                    SelfServiceSpatialCard(
                        stall = s,
                        isFav = s.id in favorites,
                        isDimmed = favoritesOnly && s.id !in favorites,
                        isSlotLit = slotLitStallId == s.id,
                        focused = focused,
                        palette = palette,
                        coords = coords,
                        onTap = { rect -> if (!focused) onStallTap(s, rect) },
                    )
                } else {
                    val isRow5 = floor.topType.equals("row5", ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (isRow5) 4.dp else 5.dp),
                    ) {
                        topStalls.forEach { s ->
                            TopMiniSpatialCard(
                                stall = s,
                                compact = isRow5,
                                isFav = s.id in favorites,
                                isDimmed = favoritesOnly && s.id !in favorites,
                                isSlotLit = slotLitStallId == s.id,
                                focused = focused,
                                palette = palette,
                                coords = coords,
                                onTap = { rect -> if (!focused) onStallTap(s, rect) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Architectural hallway + right stall columns per section.
        floor.layout.sections.forEachIndexed { secIndex, section ->
            val sectionStalls = regularStalls.filter { it.sectionId == section.id }
            if (sectionStalls.isEmpty()) return@forEachIndexed

            val totalCount = sectionStalls.size
            val sectionHallStalls = if (secIndex == 0 && !section.halal) hallStalls else emptyList()
            val sectionContent: @Composable () -> Unit = {
                ZoneGridLayout(
                    halal = section.halal,
                    coords = coords,
                    modifier = if (section.halal) {
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 5.dp, end = 5.dp, bottom = 5.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    },
                ) {
                    ArchitecturalHallColumn(
                        floorCode = floor.code,
                        section = section,
                        totalStalls = totalCount,
                        noElevator = floor.layout.noElevator,
                        hasMidDoor = floor.layout.hasMidDoor,
                        hallStalls = sectionHallStalls,
                        favorites = favorites,
                        favoritesOnly = favoritesOnly,
                        focused = focused,
                        activeStallId = activeStallId,
                        slotLitStallId = slotLitStallId,
                        focusProgress = focusProgress,
                        palette = palette,
                        coords = coords,
                        onStallTap = onStallTap,
                    )
                    Column(
                        modifier = Modifier
                            .offset {
                                val slidePx = if (section.halal) coords.railSlideHalalPx else coords.railSlideNormalPx
                                IntOffset((slidePx * focusProgress()).roundToInt(), 0)
                            },
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        section.groups.forEach { group ->
                            val groupStalls = sectionStalls
                                .filter { it.groupIndex == group.index }
                                .sortedBy { it.sortOrder }
                            if (groupStalls.isEmpty()) return@forEach

                            if (!group.divider.isNullOrBlank()) {
                                AisleChipDivider(
                                    label = group.divider,
                                    palette = palette,
                                    focusProgress = focusProgress,
                                )
                            }

                            groupStalls.forEach { stall ->
                                SpatialStallCard(
                                    stall = stall,
                                    isFav = stall.id in favorites,
                                    isDimmed = favoritesOnly && stall.id !in favorites,
                                    isActive = focused && activeStallId == stall.id,
                                    focused = focused,
                                    isSlotLit = slotLitStallId == stall.id,
                                    focusProgress = focusProgress,
                                    palette = palette,
                                    coords = coords,
                                    onTap = { rect -> onStallTap(stall, rect) },
                                    onQuickToggleFavorite = { onQuickToggleFavorite(stall) },
                                )
                            }
                        }
                    }
                }
            }

            if (section.halal) {
                val green = palette.green
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 13.dp, bottomEnd = 13.dp))
                        .background(palette.greenSoft)
                        .drawWithCache {
                            val strokeW = 2.dp.toPx()
                            val half = strokeW / 2f
                            val r = 13.dp.toPx() - half
                            val path = Path().apply {
                                moveTo(half, 0f)
                                lineTo(half, size.height - half - r)
                                quadraticTo(half, size.height - half, half + r, size.height - half)
                                lineTo(size.width - half - r, size.height - half)
                                quadraticTo(size.width - half, size.height - half, size.width - half, size.height - half - r)
                                lineTo(size.width - half, 0f)
                            }
                            onDrawBehind {
                                drawPath(path, color = green, style = Stroke(width = strokeW))
                            }
                        },
                ) {
                    HalalCadPartitionWall(palette = palette, focusProgress = focusProgress)
                    sectionContent()
                }
            } else {
                sectionContent()
            }
        }

        // Southeast footer.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(palette.surface2)
                .border(1.dp, palette.line, RoundedCornerShape(9.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "↘ 东南主楼梯 · 东侧落地窗",
                color = palette.inkMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
            )
            Text(
                text = "共 ${floorStalls.size} 档 · 座位同步滚动",
                color = palette.inkMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SelfServiceSpatialCard(
    stall: DiningStall,
    isFav: Boolean,
    isDimmed: Boolean,
    isSlotLit: Boolean,
    focused: Boolean,
    palette: DiningSpatialPalette,
    coords: DiningCoordinateRegistry,
    onTap: (Rect?) -> Unit,
) {
    val bgBrush = when {
        isSlotLit -> Brush.linearGradient(listOf(palette.blue, palette.blue))
        isFav -> Brush.linearGradient(listOf(palette.brassBg, palette.surface))
        else -> Brush.linearGradient(listOf(palette.blueSoft, palette.surface))
    }
    val borderColor = when {
        isSlotLit -> palette.blue
        isFav -> palette.brass
        else -> palette.blue.copy(alpha = 0.30f)
    }
    val borderWidth = if (isFav && !isSlotLit) 1.5.dp else 1.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { coords.stallCoords[stall.id] = it }
            .graphicsLayer { alpha = if (isDimmed && !isSlotLit) 0.24f else 1f }
            .clip(RoundedCornerShape(11.dp))
            .background(bgBrush)
            .border(borderWidth, borderColor, RoundedCornerShape(11.dp))
            .overviewLeftSwipeOpen(!focused, stall.id, coords, onTap)
            .clickable(enabled = !focused) { onTap(coords.cardRectInStage(stall.id)) }
            .padding(horizontal = 11.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stall.code,
                    color = if (isSlotLit) Color.White else palette.blue,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isSlotLit) Color.White.copy(alpha = 0.22f) else palette.blueSoft)
                        .padding(horizontal = 6.dp, vertical = 1.5.dp),
                )
                Text(
                    text = stall.shortName,
                    color = if (isSlotLit) Color.White else palette.ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isFav && !isSlotLit) {
                    Text(
                        text = "★ 收藏",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.brass)
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = stall.subtitle.ifBlank { stall.summary },
                color = if (isSlotLit) Color.White.copy(alpha = 0.90f) else palette.inkMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatCompactScore(stall),
                color = if (isSlotLit) Color.White else if (stall.reviewCount > 0) palette.brass else palette.inkMuted,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            if (stall.refPrice > 0) {
                Text(
                    text = "¥${stall.refPrice}",
                    color = if (isSlotLit) Color.White else palette.inkSub,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun TopMiniSpatialCard(
    stall: DiningStall,
    compact: Boolean,
    isFav: Boolean,
    isDimmed: Boolean,
    isSlotLit: Boolean,
    focused: Boolean,
    palette: DiningSpatialPalette,
    coords: DiningCoordinateRegistry,
    onTap: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stColor = categoryAccentColor(stall.category)
    val bg = when {
        isSlotLit -> stColor
        isFav -> palette.brassBg
        else -> palette.surface2
    }
    val borderColor = when {
        isSlotLit -> stColor
        isFav -> palette.brass
        else -> palette.line
    }

    Box(
        modifier = modifier
            .onPlaced { coords.stallCoords[stall.id] = it }
            .graphicsLayer { alpha = if (isDimmed && !isSlotLit) 0.24f else 1f }
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(if (isFav && !isSlotLit) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(9.dp))
            .overviewLeftSwipeOpen(!focused, stall.id, coords, onTap)
            .clickable(enabled = !focused) { onTap(coords.cardRectInStage(stall.id)) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (compact) 4.dp else 6.dp,
                    end = if (compact) 4.dp else 6.dp,
                    top = if (compact) 5.dp else 6.dp,
                    bottom = if (compact) 7.dp else 8.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = if (isFav) "${stall.code} ★" else stall.code,
                color = if (isSlotLit) Color.White else stColor,
                fontFamily = FontFamily.Monospace,
                fontSize = if (compact) 8.5.sp else 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stall.shortName,
                color = if (isSlotLit) Color.White else palette.ink,
                fontSize = if (compact) 10.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildString {
                append(formatCompactScore(stall))
                if (stall.refPrice > 0) append(" ¥${stall.refPrice}")
            }
            Text(
                text = meta,
                color = if (isSlotLit) Color.White else if (stall.reviewCount > 0) palette.brass else palette.inkMuted,
                fontFamily = FontFamily.Monospace,
                fontSize = if (compact) 8.5.sp else 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (isSlotLit) Color.White.copy(alpha = 0.8f) else stColor),
        )
    }
}

/**
 * Custom 2-child Layout implementing PR #95 `.zone-grid`:
 * `grid-template-columns: 31% minmax(0, 1fr); gap: 8px; align-items: stretch;`
 * Also updates the plain coordinate registry's rail slide distances without triggering recomposition.
 */
@Composable
private fun ZoneGridLayout(
    halal: Boolean,
    coords: DiningCoordinateRegistry,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        require(measurables.size == 2) { "ZoneGridLayout expects exactly 2 children (hall, stalls)" }
        val totalW = constraints.maxWidth
        val gapPx = 8.dp.roundToPx()
        val hallW = (totalW * 0.31f).roundToInt().coerceAtLeast(1)
        val stallsW = (totalW - hallW - gapPx).coerceAtLeast(1)

        val stallsPlaceable = measurables[1].measure(
            Constraints(minWidth = stallsW, maxWidth = stallsW, minHeight = 0, maxHeight = Constraints.Infinity),
        )
        val minHallH = 180.dp.roundToPx()
        val hallH = maxOf(stallsPlaceable.height, minHallH)
        val hallPlaceable = measurables[0].measure(
            Constraints.fixed(width = hallW, height = hallH),
        )

        val indexWPx = 58.dp.toPx()
        val minSlidePx = 40.dp.toPx()
        if (halal) {
            val hPad = 5.dp.toPx()
            val slide = computeRailSlidePx(
                canvasInnerWidthPx = totalW + hPad * 2f,
                colLeftInCanvasInnerPx = hPad + hallW + gapPx,
                indexWidthPx = indexWPx,
                minSlidePx = minSlidePx,
            )
            coords.railSlideHalalPx = slide
        } else {
            val slide = computeRailSlidePx(
                canvasInnerWidthPx = totalW.toFloat(),
                colLeftInCanvasInnerPx = (hallW + gapPx).toFloat(),
                indexWidthPx = indexWPx,
                minSlidePx = minSlidePx,
            )
            coords.railSlideNormalPx = slide
        }

        val layoutH = maxOf(hallPlaceable.height, stallsPlaceable.height)
        layout(totalW, layoutH) {
            hallPlaceable.placeRelative(0, 0)
            stallsPlaceable.placeRelative(hallW + gapPx, 0)
        }
    }
}

@Composable
private fun HalalCadPartitionWall(
    palette: DiningSpatialPalette,
    focusProgress: () -> Float,
) {
    val green = palette.green
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 7.dp)
            .height(46.dp)
            .graphicsLayer { alpha = 1f - 0.78f * focusProgress() }
            .drawWithCache {
                val sx = size.width / 480f
                val sy = size.height / 46f
                val hatchPath = Path().apply {
                    // Clipping ranges match rect (0..54, 15..25) and (142..480, 15..25) in 480x46 viewBox.
                    val step = 8.5f
                    var u = -12f
                    while (u < 66f) {
                        val x0 = u.coerceIn(0f, 54f)
                        val x1 = (u + 10f).coerceIn(0f, 54f)
                        if (x1 > x0) {
                            moveTo(x0 * sx, (25f - (x0 - u)) * sy)
                            lineTo(x1 * sx, (25f - (x1 - u)) * sy)
                        }
                        u += step
                    }
                    u = 130f
                    while (u < 492f) {
                        val x0 = u.coerceIn(142f, 480f)
                        val x1 = (u + 10f).coerceIn(142f, 480f)
                        if (x1 > x0) {
                            moveTo(x0 * sx, (25f - (x0 - u)) * sy)
                            lineTo(x1 * sx, (25f - (x1 - u)) * sy)
                        }
                        u += step
                    }
                }
                val dashThreshold = PathEffect.dashPathEffect(floatArrayOf(4f * sx, 3f * sx), 0f)
                val dashArc = PathEffect.dashPathEffect(floatArrayOf(3f * sx, 2f * sx), 0f)
                val arcLeft = Path().apply {
                    moveTo(56f * sx, 42f * sy)
                    quadraticTo(82f * sx, 40f * sy, 99f * sx, 20f * sy)
                }
                val arcRight = Path().apply {
                    moveTo(142f * sx, 42f * sy)
                    quadraticTo(116f * sx, 40f * sy, 99f * sx, 20f * sy)
                }
                onDrawBehind {
                    // Left & right solid wall blocks.
                    drawRect(green, Offset(0f, 15f * sy), Size(54f * sx, 10f * sy))
                    drawRect(green, Offset(142f * sx, 15f * sy), Size(338f * sx, 10f * sy))
                    // Diagonal white CAD hatch overlay.
                    drawPath(
                        hatchPath,
                        color = Color.White.copy(alpha = 0.45f),
                        style = Stroke(width = 1.6f * sy),
                    )
                    // Threshold dashed line.
                    drawLine(
                        color = green.copy(alpha = 0.55f),
                        start = Offset(56f * sx, 20f * sy),
                        end = Offset(142f * sx, 20f * sy),
                        strokeWidth = 1.2f * sy,
                        pathEffect = dashThreshold,
                    )
                    // Double door leaves.
                    drawLine(
                        color = green,
                        start = Offset(56f * sx, 20f * sy),
                        end = Offset(56f * sx, 42f * sy),
                        strokeWidth = 2f * sx.coerceAtLeast(1.2f),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = green,
                        start = Offset(142f * sx, 20f * sy),
                        end = Offset(142f * sx, 42f * sy),
                        strokeWidth = 2f * sx.coerceAtLeast(1.2f),
                        cap = StrokeCap.Round,
                    )
                    // Swing arcs meeting at center (99, 20).
                    drawPath(arcLeft, green.copy(alpha = 0.75f), style = Stroke(1.2f, pathEffect = dashArc))
                    drawPath(arcRight, green.copy(alpha = 0.75f), style = Stroke(1.2f, pathEffect = dashArc))
                }
            },
    ) {
        // Entrance label centered over x=99/480.
        Text(
            text = "民族餐厅入口 ↓",
            color = green,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(0.42f)
                .padding(top = 0.dp),
            textAlign = TextAlign.Center,
        )
        // Partition pill centered in right region (242..440/480).
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 1.dp)
                .clip(CircleShape)
                .background(palette.surface)
                .border(1.dp, green, CircleShape)
                .padding(horizontal = 8.dp, vertical = 1.5.dp),
        ) {
            Text(
                text = "实体隔断墙 · 需从左侧门洞进入",
                color = green,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ArchitecturalHallColumn(
    floorCode: String,
    section: DiningFloorSection,
    totalStalls: Int,
    noElevator: Boolean,
    hasMidDoor: Boolean,
    hallStalls: List<DiningStall>,
    favorites: Set<String>,
    favoritesOnly: Boolean,
    focused: Boolean,
    activeStallId: String?,
    slotLitStallId: String?,
    focusProgress: () -> Float,
    palette: DiningSpatialPalette,
    coords: DiningCoordinateRegistry,
    onStallTap: (DiningStall, Rect?) -> Unit,
) {
    val bg = if (section.halal) palette.greenSoft else palette.hallBg
    val borderColor = if (section.halal) palette.green.copy(alpha = 0.34f) else palette.hallLine
    val tableFill = if (section.halal) palette.green.copy(alpha = 0.13f) else palette.tableFill
    val tableStroke = if (section.halal) palette.green.copy(alpha = 0.24f) else palette.hallLine
    val chairColor = palette.inkMuted.copy(alpha = 0.24f)
    val pillarColor = if (section.halal) palette.green.copy(alpha = 0.55f) else palette.inkMuted.copy(alpha = 0.35f)
    val wmBg = if (section.halal) palette.halalHallWmBg else palette.hallWmBg
    val wmColor = if (section.halal) palette.green else palette.inkSub
    val wmEnColor = if (section.halal) palette.green else palette.inkMuted

    val tableRows = (totalStalls * 0.95f).roundToInt().coerceIn(3, 14)
    val pillarCount = (totalStalls / 3f).roundToInt().coerceAtLeast(2)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - 0.90f * focusProgress() },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(bg)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .drawWithCache {
                    val insetX = 7.dp.toPx()
                    val insetY = 34.dp.toPx()
                    val gapX = 6.dp.toPx()
                    val tableH = 17.dp.toPx()
                    val tableR = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    val chairH = 2.5.dp.toPx()
                    val chairR = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    val pillarSz = 5.dp.toPx()
                    val innerW = (size.width - insetX * 2f - gapX).coerceAtLeast(8f)
                    val unitW = innerW / 2f
                    val availH = (size.height - insetY * 2f).coerceAtLeast(tableH)
                    val stepY = availH / tableRows.toFloat()
                    onDrawBehind {
                        for (r in 0 until tableRows) {
                            val y = insetY + r * stepY + (stepY - tableH) / 2f
                            if (y < insetY - 2f || y + tableH > size.height - insetY + 2f) continue
                            for (c in 0..1) {
                                val x = insetX + c * (unitW + gapX)
                                drawRoundRect(tableFill, Offset(x, y), Size(unitW, tableH), tableR)
                                drawRoundRect(tableStroke, Offset(x, y), Size(unitW, tableH), tableR, style = Stroke(0.75.dp.toPx()))
                                val cx = x + unitW * 0.22f
                                val cw = unitW * 0.56f
                                drawRoundRect(chairColor, Offset(cx, y - 4.dp.toPx()), Size(cw, chairH), chairR)
                                drawRoundRect(chairColor, Offset(cx, y + tableH + 1.5.dp.toPx()), Size(cw, chairH), chairR)
                            }
                        }
                        for (i in 0 until pillarCount) {
                            val py = size.height * ((i + 0.5f) / pillarCount.toFloat())
                            drawRoundRect(
                                color = pillarColor,
                                topLeft = Offset(size.width - 3.dp.toPx() - pillarSz, py - pillarSz / 2f),
                                size = Size(pillarSz, pillarSz),
                                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                            )
                        }
                    }
                }
                .padding(horizontal = 6.dp, vertical = 9.dp),
        ) {
            // Top badge.
            Text(
                text = when {
                    section.halal -> "☪ 独立清真厅"
                    !noElevator && floorCode == "1F" -> "南侧正门入口"
                    else -> "南侧落地窗"
                },
                color = palette.inkSub,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(5.dp))
                    .background(palette.glass)
                    .border(1.dp, palette.line, RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.5.dp, vertical = 2.dp),
            )

            // In-hall standalone stall cards (e.g., Lingshanwan 1F 水韵情澜水吧).
            if (hallStalls.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(top = 27.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    hallStalls.forEach { hs ->
                        val isFav = hs.id in favorites
                        val isDimmed = favoritesOnly && !isFav
                        val isLitOrAct = slotLitStallId == hs.id || (focused && activeStallId == hs.id)
                        val cardBg = when {
                            isLitOrAct -> palette.blue
                            isFav -> palette.brassBg
                            else -> palette.surface
                        }
                        val cardBorder = when {
                            isLitOrAct -> palette.blue
                            isFav -> palette.brass
                            else -> palette.blue.copy(alpha = 0.42f)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onPlaced { coords.stallCoords[hs.id] = it }
                                .graphicsLayer { alpha = if (isDimmed && !isLitOrAct) 0.24f else 1f }
                                .clip(RoundedCornerShape(10.dp))
                                .background(cardBg)
                                .border(1.5.dp, cardBorder, RoundedCornerShape(10.dp))
                                .overviewLeftSwipeOpen(!focused, hs.id, coords) { rect -> if (!focused) onStallTap(hs, rect) }
                                .clickable(enabled = !focused) { onStallTap(hs, coords.cardRectInStage(hs.id)) }
                                .padding(7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "🥤 ${hs.code}",
                                    color = if (isLitOrAct) Color.White else palette.blue,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (isLitOrAct) Color.White.copy(alpha = 0.22f) else palette.blueSoft)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                                if (isFav) {
                                    Text(
                                        text = "★",
                                        color = if (isLitOrAct) Color.White else palette.brass,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                            Text(
                                text = hs.shortName,
                                color = if (isLitOrAct) Color.White else palette.ink,
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = hs.subtitle.ifBlank { hs.summary }
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    color = if (isLitOrAct) Color.White.copy(alpha = 0.9f) else palette.inkMuted,
                                    fontSize = 9.5.sp,
                                    lineHeight = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Center watermark pill.
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(7.dp))
                    .background(wmBg)
                    .padding(horizontal = 5.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (section.en.isNotBlank()) {
                    Text(
                        text = section.en,
                        color = wmEnColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        textAlign = TextAlign.Center,
                    )
                }
                if (section.label.isNotBlank()) {
                    Text(
                        text = section.label,
                        color = wmColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Bottom badge.
            Text(
                text = when {
                    section.halal -> "← 东南楼梯"
                    floorCode == "2F" -> "回收 · 餐具"
                    else -> "东南楼梯 ↘"
                },
                color = palette.blue,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .clip(RoundedCornerShape(5.dp))
                    .background(palette.glass)
                    .border(1.dp, palette.blue.copy(alpha = 0.32f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.5.dp, vertical = 2.dp),
            )
        }

        // South-side middle door notch (Lingshanwan 1F-3F).
        if (hasMidDoor) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = (-2).dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(44.dp)
                        .background(palette.surface)
                        .drawBehind {
                            val sw = 2.5.dp.toPx()
                            drawLine(palette.blue, Offset(0f, sw / 2f), Offset(size.width, sw / 2f), sw)
                            drawLine(palette.blue, Offset(0f, size.height - sw / 2f), Offset(size.width, size.height - sw / 2f), sw)
                        },
                )
                Text(
                    text = "← 中间门",
                    color = palette.blue,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.blue.copy(alpha = 0.36f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 5.dp, vertical = 2.5.dp),
                )
            }
        }
    }
}

@Composable
private fun AisleChipDivider(
    label: String,
    palette: DiningSpatialPalette,
    focusProgress: () -> Float,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = 1f - 0.78f * focusProgress() }
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(palette.line))
        Text(
            text = label,
            color = palette.inkMuted,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Box(Modifier.weight(1f).height(1.dp).background(palette.line))
    }
}

@Composable
private fun SpatialStallCard(
    stall: DiningStall,
    isFav: Boolean,
    isDimmed: Boolean,
    isActive: Boolean,
    focused: Boolean,
    isSlotLit: Boolean,
    focusProgress: () -> Float,
    palette: DiningSpatialPalette,
    coords: DiningCoordinateRegistry,
    onTap: (Rect?) -> Unit,
    onQuickToggleFavorite: () -> Unit,
) {
    val stColor = categoryAccentColor(stall.category)
    val isEmpty = stall.status.equals("EMPTY", ignoreCase = true)
    val isClosed = stall.status.equals("CLOSED", ignoreCase = true)
    val isHalal = stall.category.equals("HALAL", ignoreCase = true)
    val minHeight: Dp = when (stall.spanHint) {
        "tall" -> 76.dp
        "mid" -> 70.dp
        else -> 64.dp
    }

    val borderColor = when {
        isSlotLit || isActive -> stColor
        isFav -> palette.brass
        isClosed -> palette.closedBorder
        isHalal -> palette.green.copy(alpha = 0.32f)
        else -> palette.line
    }
    val borderWidth = when {
        isSlotLit -> 2.dp
        isFav && !isActive -> 1.5.dp
        else -> 1.dp
    }

    val bgBrush = when {
        isFav && !isSlotLit -> Brush.horizontalGradient(listOf(palette.brassBg, palette.surface))
        isEmpty -> Brush.linearGradient(listOf(palette.surface2, palette.surface2))
        isClosed -> Brush.linearGradient(listOf(palette.closedBg, palette.closedBg))
        else -> Brush.linearGradient(listOf(palette.surface, palette.surface))
    }

    val indexBg = when {
        isSlotLit -> stColor
        isFav && !isActive -> palette.brassBg
        else -> palette.surface2
    }
    val indexDividerColor = when {
        isActive -> stColor
        isFav -> palette.brass.copy(alpha = 0.28f)
        else -> palette.sep
    }
    val accentBarColor = when {
        isSlotLit -> Color.White.copy(alpha = 0.85f)
        isFav -> palette.brass
        else -> stColor
    }
    val accentBarW = if (isFav && !isSlotLit) 5.dp else 4.dp

    val subText = if (isClosed) {
        "目前玻璃贴膜暂停营业"
    } else {
        stall.subtitle.ifBlank { stall.summary }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight)
            .height(IntrinsicSize.Min)
            .onPlaced { coords.stallCoords[stall.id] = it }
            .graphicsLayer {
                alpha = when {
                    isSlotLit -> 1f
                    isActive -> 1f
                    focused -> 0.65f
                    isDimmed -> 0.24f
                    isEmpty -> 0.72f
                    else -> 1f
                }
            }
            .clip(RoundedCornerShape(11.dp))
            .background(bgBrush)
            .then(
                if (isEmpty && !isSlotLit && !isActive) {
                    Modifier.drawWithCache {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()), 0f)
                        val r = CornerRadius(11.dp.toPx(), 11.dp.toPx())
                        val sw = 1.dp.toPx()
                        onDrawBehind {
                            drawRoundRect(
                                color = borderColor,
                                topLeft = Offset(sw / 2f, sw / 2f),
                                size = Size(size.width - sw, size.height - sw),
                                cornerRadius = r,
                                style = Stroke(width = sw, pathEffect = dash),
                            )
                        }
                    }
                } else {
                    Modifier.border(borderWidth, borderColor, RoundedCornerShape(11.dp))
                },
            )
            .overviewLeftSwipeOpen(!focused, stall.id, coords, onTap)
            .clickable { onTap(coords.cardRectInStage(stall.id)) },
    ) {
        // Left 58dp Index Column (Code ONLY + bright gold pill if favorited).
        Box(
            modifier = Modifier
                .width(58.dp)
                .fillMaxHeight()
                .background(indexBg)
                .then(
                    if (isActive && !isSlotLit) {
                        val hatchColor = if (isHalal) palette.green.copy(alpha = 0.18f) else palette.accent.copy(alpha = 0.14f)
                        Modifier.drawWithCache {
                            val hatch = Path()
                            val step = 8.dp.toPx()
                            var x = -size.height
                            while (x < size.width + size.height) {
                                hatch.moveTo(x, size.height)
                                hatch.lineTo(x + size.height, 0f)
                                x += step
                            }
                            onDrawBehind {
                                drawPath(hatch, color = hatchColor, style = Stroke(width = 4.dp.toPx()))
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .drawBehind {
                    drawLine(
                        color = indexDividerColor,
                        start = Offset(size.width - 0.5.dp.toPx(), 0f),
                        end = Offset(size.width - 0.5.dp.toPx(), size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(vertical = 5.dp)
                    .width(accentBarW)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(accentBarColor),
            )
            Column(
                modifier = Modifier.padding(start = 7.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = stall.code,
                    color = if (isSlotLit) Color.White else stColor,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
                if (isFav) {
                    Text(
                        text = "★ 藏",
                        color = Color.White,
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.brass)
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
        }

        // Right Info Column (Full name + single honest score + price + star + 2-line subtitle).
        Column(
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { alpha = 1f - 0.92f * focusProgress() }
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = stall.shortName,
                    color = palette.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatCompactScore(stall),
                        color = when {
                            isEmpty || stall.reviewCount == 0 -> palette.inkMuted
                            else -> palette.brass
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = if (isEmpty || stall.reviewCount == 0) 10.sp else 11.sp,
                        fontWeight = if (stall.reviewCount > 0) FontWeight.Bold else FontWeight.Medium,
                    )
                    if (stall.refPrice > 0) {
                        Text(
                            text = "¥${stall.refPrice}",
                            color = palette.inkSub,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (!isEmpty) {
                        FavoriteStarButton(
                            isFavorite = isFav,
                            palette = palette,
                            onClick = { if (!focused) onQuickToggleFavorite() },
                            modifier = Modifier.size(22.dp),
                            iconSize = 15.dp,
                        )
                    }
                }
            }
            if (subText.isNotBlank()) {
                Text(
                    text = subText,
                    color = if (isFav) palette.inkSub else palette.inkMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.2.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Layer 2 slot-machine center target frame with darkened cutout scrim,
 * animated vertical alignment on win, inward triangle pointers, and pill badge.
 */
@Composable
internal fun SlotTargetFrameOverlay(
    visible: Boolean,
    isWin: Boolean,
    badgeText: String,
    targetCenterYProvider: () -> Float,
    palette: DiningSpatialPalette,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val frameColor = if (isWin) palette.brass else palette.accent
    val scrimColor = Color(0xFF161618).copy(alpha = if (isWin) 0.18f else 0.12f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val frameH = 76.dp.toPx()
                val frameL = size.width * 0.33f
                val frameR = (size.width - 12.dp.toPx()).coerceAtLeast(frameL + 40.dp.toPx())
                val centerY = targetCenterYProvider().coerceIn(frameH / 2f + 16.dp.toPx(), size.height - frameH / 2f - 8.dp.toPx())
                val frameT = centerY - frameH / 2f
                val frameB = centerY + frameH / 2f
                val r = 13.dp.toPx()

                clipRect(frameL, frameT, frameR, frameB, clipOp = ClipOp.Difference) {
                    drawRect(scrimColor)
                }

                drawRoundRect(
                    color = palette.accent.copy(alpha = if (isWin) 0.08f else 0.06f),
                    topLeft = Offset(frameL, frameT),
                    size = Size(frameR - frameL, frameH),
                    cornerRadius = CornerRadius(r, r),
                )
                drawRoundRect(
                    color = frameColor,
                    topLeft = Offset(frameL, frameT),
                    size = Size(frameR - frameL, frameH),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 2.5.dp.toPx()),
                )

                // Left & right inward triangle pointers.
                val triH = 6.dp.toPx()
                val triW = 8.dp.toPx()
                val leftTri = Path().apply {
                    moveTo(frameL - 9.dp.toPx(), centerY - triH)
                    lineTo(frameL - 9.dp.toPx() + triW, centerY)
                    lineTo(frameL - 9.dp.toPx(), centerY + triH)
                    close()
                }
                val rightTri = Path().apply {
                    moveTo(frameR + 9.dp.toPx(), centerY - triH)
                    lineTo(frameR + 9.dp.toPx() - triW, centerY)
                    lineTo(frameR + 9.dp.toPx(), centerY + triH)
                    close()
                }
                drawPath(leftTri, frameColor)
                drawPath(rightTri, frameColor)
            },
    ) {
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val frameH = 76.dp.toPx()
                    val frameL = constraints.maxWidth * 0.33f
                    val centerY = targetCenterYProvider().coerceIn(
                        frameH / 2f + 16.dp.toPx(),
                        (constraints.maxHeight - frameH / 2f - 8.dp.toPx()).coerceAtLeast(frameH / 2f + 16.dp.toPx()),
                    )
                    val badgeX = (frameL + 10.dp.toPx()).roundToInt()
                        .coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                    val badgeY = (centerY - frameH / 2f - 12.dp.toPx()).roundToInt()
                        .coerceIn(0, (constraints.maxHeight - placeable.height).coerceAtLeast(0))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.placeRelative(badgeX, badgeY)
                    }
                }
                .clip(CircleShape)
                .background(frameColor)
                .padding(horizontal = 9.dp, vertical = 2.dp),
        ) {
            Text(
                text = badgeText,
                color = Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun FavoriteStarButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    palette: DiningSpatialPalette = rememberDiningSpatialPalette(),
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
            contentDescription = if (isFavorite) "取消收藏" else "收藏档口",
            tint = if (isFavorite) palette.brass else palette.inkMuted,
            modifier = Modifier.size(iconSize),
        )
    }
}
