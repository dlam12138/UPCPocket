/*
 * Adapted from LodyAI/lody-android HomeBottomBar in ChatListScreen.kt
 * (commit ead28b8d33bd47b739afb109adb8090352d6f0d3, MIT).
 * See assets/third-party/lody-android/NOTICE.md.
 */
package com.upcpocket.app.ui.nav

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.lody.LodyTabLensGeometry
import com.upcpocket.app.ui.components.lody.LodyTabLensLayer
import com.upcpocket.app.ui.components.lody.LodyTabLensMetrics
import com.upcpocket.app.ui.components.lody.lodyFloatingCapsule
import com.upcpocket.app.ui.components.lody.lodyFloatingSelection
import com.upcpocket.app.ui.components.lody.lodyGlassActive
import com.upcpocket.app.ui.components.lody.rememberLodyTabLens
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val LodyDockHeight = 56.dp
private val LodyDockInset = 4.dp

/**
 * Floating capsule navigation dock for `UiStyle.LODY_GLASS`, matching Lody's `HomeBottomBar`:
 * samples [LocalLodyBackdrop] for optical refraction, renders the selected tab mark via
 * [lodyFloatingSelection], and lifts a dispersion lens ([LodyTabLensLayer]) on press-and-drag.
 */
@Composable
internal fun LodyBottomDock(
    destinations: List<Destination>,
    pagerState: PagerState,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (destinations.isEmpty()) return
    val selectedIndex by remember(pagerState) { derivedStateOf { pagerState.targetPage.coerceIn(0, destinations.lastIndex) } }
    val currentOnSelect by rememberUpdatedState(onSelect)
    val reducedMotion = rememberCampusReducedMotion()
    val lensOn = lodyGlassActive() && !reducedMotion
    val lens = rememberLodyTabLens()
    val barLayer = rememberGraphicsLayer()
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("floating_dock"),
    ) {
        val barWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val barHeightPx = with(density) { LodyDockHeight.toPx() }.coerceAtLeast(1f)
        val insetPx = with(density) { LodyDockInset.toPx() }
        val innerHeightPx = (barHeightPx - insetPx * 2f).coerceAtLeast(1f)
        val slotWidthPx = ((barWidthPx - insetPx * 2f) / destinations.size).coerceAtLeast(1f)

        val geometry = remember(barWidthPx, barHeightPx, insetPx, destinations.size, isRtl) {
            val centers = List(destinations.size) { index ->
                val logical = insetPx + slotWidthPx * (index + 0.5f)
                if (isRtl) barWidthPx - logical else logical
            }
            LodyTabLensGeometry(
                centers = centers,
                restWidth = slotWidthPx,
                restHeight = innerHeightPx,
            )
        }

        val nearestLogicalIndex: (Float) -> Int = { x ->
            val logicalX = if (isRtl) barWidthPx - x else x
            val raw = ((logicalX - insetPx) / slotWidthPx).toInt()
            raw.coerceIn(0, destinations.lastIndex)
        }
        val travelClampedX: (Float) -> Float = { x ->
            val minCenter = minOf(geometry.centers.first(), geometry.centers.last())
            val maxCenter = maxOf(geometry.centers.first(), geometry.centers.last())
            x.coerceIn(minCenter, maxCenter)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(LodyDockHeight)
                .graphicsLayer {
                    val grown = 1f + LodyTabLensMetrics.PRESS_GROWTH * lens.liftAmount.coerceIn(0f, 1f)
                    scaleX = grown
                    scaleY = grown
                },
        ) {
            Layout(
                content = {
                    destinations.forEachIndexed { index, destination ->
                        val isSelected = index == selectedIndex
                        val tint = if (isSelected) scheme.primary else scheme.onSurfaceVariant
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .then(
                                    if (isSelected) {
                                        val markLayerSize = if (lensOn) {
                                            androidx.compose.ui.unit.IntSize(
                                                ceil(geometry.restWidth).toInt().coerceAtLeast(1),
                                                ceil(geometry.restHeight).toInt().coerceAtLeast(1),
                                            )
                                        } else null
                                        Modifier.lodyFloatingSelection(layerSize = markLayerSize) {
                                            if (lens.up) 1f - lens.strength else 1f
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .selectable(
                                    selected = isSelected,
                                    interactionSource = null,
                                    indication = if (lensOn) null else LocalIndication.current,
                                    role = Role.Tab,
                                ) { currentOnSelect(index) }
                                .semantics { contentDescription = destination.label }
                                .testTag("tab_${destination.route}")
                                .graphicsLayer {
                                    if (lens.up) {
                                        val zoom = LodyTabLensMetrics.glyphZoom(
                                            reach = geometry.centers[index] - lens.centerX,
                                            lensWidth = LodyTabLensMetrics.lensWidth(
                                                geometry.restWidth,
                                                LodyTabLensMetrics.LIFT_GROW.toPx(),
                                                lens.liftAmount,
                                                0f,
                                            ),
                                            lift = lens.liftAmount,
                                            glyphHalf = LodyTabLensMetrics.GLYPH_HALF.toPx(),
                                        )
                                        scaleX = zoom
                                        scaleY = zoom
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isSelected) destination.icon else destination.outlinedIcon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(23.dp),
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        // Only record the dock into barLayer while the clear lens is lifted.
                        if (lensOn && lens.up) {
                            barLayer.record { this@drawWithContent.drawContent() }
                            drawLayer(barLayer)
                        } else {
                            drawContent()
                        }
                    }
                    .lodyFloatingCapsule(
                        pressAmount = remember(lens) { { if (lens.up) lens.liftAmount else 0f } },
                    )
                    .then(
                        if (lensOn) {
                            Modifier.pointerInput(geometry, selectedIndex, isRtl) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    lens.raise(geometry.centers[selectedIndex])
                                    lens.follow(travelClampedX(down.position.x))
                                    var dragging = false
                                    var ticked = selectedIndex
                                    var landed = false
                                    try {
                                        while (true) {
                                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                                .firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                change.consume()
                                                val target = nearestLogicalIndex(change.position.x)
                                                if (target != ticked) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                }
                                                lens.drop(geometry.centers[target])
                                                landed = true
                                                currentOnSelect(target)
                                                break
                                            }
                                            if (!dragging && abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                                dragging = true
                                            }
                                            if (dragging) {
                                                change.consume()
                                                lens.follow(travelClampedX(change.position.x))
                                                val over = nearestLogicalIndex(change.position.x)
                                                if (over != ticked) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                    ticked = over
                                                }
                                            }
                                        }
                                    } finally {
                                        if (!landed) lens.drop(geometry.centers[selectedIndex])
                                    }
                                }
                            }
                        } else {
                            Modifier
                        },
                    )
                    .selectableGroup(),
            ) { measurables, constraints ->
                val innerW = (constraints.maxWidth - (insetPx * 2f).roundToInt()).coerceAtLeast(0)
                val innerH = (constraints.maxHeight - (insetPx * 2f).roundToInt()).coerceAtLeast(0)
                val insetInt = insetPx.roundToInt()
                var cursorX = insetPx
                val placements = measurables.mapIndexed { index, measurable ->
                    val nextX = if (index == measurables.lastIndex) {
                        insetPx + innerW
                    } else {
                        cursorX + innerW.toFloat() / measurables.size
                    }
                    val slotW = (nextX - cursorX).roundToInt().coerceAtLeast(0)
                    val x = cursorX.roundToInt()
                    cursorX = nextX
                    x to measurable.measure(Constraints.fixed(slotW, innerH))
                }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    for ((x, placeable) in placements) {
                        placeable.placeRelative(x, insetInt)
                    }
                }
            }

            if (lensOn) {
                LodyTabLensLayer(
                    lens = lens,
                    bar = barLayer,
                    geometry = geometry,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}
