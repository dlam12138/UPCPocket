/*
 * Copyright 2025 Kyant
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Source: Kyant0/AndroidLiquidGlass, tag 1.0.6 (896a94a3ade1cc1a940b92365f942a34971fecda).
 * https://github.com/Kyant0/AndroidLiquidGlass/blob/1.0.6/catalog/src/main/java/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt
 * Modified for UPC Pocket: relocated package; integration changes are recorded in NOTICE.md.
 */
package com.upcpocket.app.ui.nav.kyant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import com.upcpocket.app.ui.components.commaGlassPane
import com.upcpocket.app.ui.components.commaGlassLens
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.shapes.Capsule
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.nav.rememberReducedSlotAlphas
import com.upcpocket.app.ui.components.glassBorder
import com.upcpocket.app.ui.components.glassHighlight
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.roundToInt

private class LensGesture {
    var isTap = false
    var startsOnSelectedCapsule = false
    var crossedHorizontalSlop = false
    var dragPosition = 0f
    var hapticSlot = 0

    fun reset() {
        isTap = false
        startsOnSelectedCapsule = false
        crossedHorizontalSlop = false
    }
}

private val DockBarHeight = 56.dp
private val DockHorizontalPadding = 4.dp
private val DockIndicatorHeight = 40.dp
private val DockIndicatorMaxWidth = 56.dp
private val DockIndicatorMinWidth = 36.dp
private val DockIndicatorSlotClearance = 12.dp

/**
 * Kyant 1.0.6 bottom tabs adapted for UPC Pocket's lightweight glass mode.
 *
 * [selectedIndex] is the host's controlled selection. Taps use each tab's selectable action;
 * dragging reports [onTabSelected] once after starting on the selected capsule and crossing
 * horizontal touch slop. Host-driven changes animate the pill without emitting another navigation.
 * The entire capsule composites offscreen (`CompositingStrategy.Offscreen`) inside a strict
 * `shadow -> clip -> background -> border` chain so semi-transparent layers blend once with
 * the page below and the compact indicator stays strictly inside the outer rim.
 * Use [LiquidBottomTab] for each equal-width tab. The host owns API-level fallback and insets.
 */
@Composable
fun LiquidBottomTabs(
    selectedIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
    commaGlass: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    if (tabsCount <= 0) return
    val reducedMotion = rememberCampusReducedMotion()
    val slotAlphas = if (reducedMotion) rememberReducedSlotAlphas(selectedIndex().coerceIn(0, tabsCount - 1), tabsCount) else emptyList()
    val isLightTheme = !darkTheme
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val lensGesture = remember { LensGesture() }
    val haptic by rememberUpdatedState(LocalHapticFeedback.current)
    val accentColor =
        if (commaGlass) MaterialTheme.colorScheme.onSurface
        else if (isLightTheme) Color(0xFF0088FF)
        else Color(0xFF0091FF)
    val panelShape = remember(commaGlass) { if (commaGlass) RoundedCornerShape(50) else Capsule() }
    val indicatorShape = remember { Capsule() }
    // Keep the frosted scrim readable over both the theme backdrop and the sampled page strip.
    val panelColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
        alpha = if (isLightTheme) 0.88f else 0.90f,
    )
    val indicatorRestAlpha = if (isLightTheme) 0.16f else 0.24f
    val panelBorder = glassBorder(0.85.dp)
    val panelElevation = if (isLightTheme) 4.dp else 2.dp
    val shadowColor = Color.Black.copy(alpha = if (isLightTheme) 0.12f else 0.28f)
    val accentFilter = remember(accentColor) { ColorFilter.tint(accentColor) }
    val selectedIconFilter = remember(accentFilter) { { accentFilter } }

    BoxWithConstraints(
        modifier.pointerInput(Unit) {
            // The tab's selectable action owns taps; record them before the drag handler's
            // Main-pass release so the parent gesture cannot navigate a second time.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                lensGesture.reset()
                var crossedTouchSlop = false
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: break
                    val delta = change.position - down.position
                    crossedTouchSlop = crossedTouchSlop || delta.getDistance() > viewConfiguration.touchSlop
                    lensGesture.crossedHorizontalSlop = lensGesture.crossedHorizontalSlop ||
                        (abs(delta.x) > viewConfiguration.touchSlop && abs(delta.x) > abs(delta.y))
                    if (!change.pressed) {
                        lensGesture.isTap = !crossedTouchSlop
                        break
                    }
                }
            }
        },
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val horizontalInsetPx = with(density) { DockHorizontalPadding.toPx() }
        val tabWidth = ((constraints.maxWidth.toFloat() - horizontalInsetPx * 2f) / tabsCount)
            .coerceAtLeast(1f)
        val indicatorWidth = with(density) {
            minOf(
                DockIndicatorMaxWidth.toPx(),
                (tabWidth - DockIndicatorSlotClearance.toPx()).coerceAtLeast(DockIndicatorMinWidth.toPx()),
            ).toDp()
        }
        val indicatorWidthPx = with(density) { indicatorWidth.toPx() }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, constraints.maxWidth) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth.coerceAtLeast(1))
                    .fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val animationScope = rememberCoroutineScope()
        val liftAnimation = remember { Animatable(0f) }
        val liftJob = remember { arrayOfNulls<Job>(1) }
        val setLensLift: (Float) -> Unit = { target ->
            liftJob[0]?.cancel()
            liftJob[0] = animationScope.launch { liftAnimation.animateTo(target, tween(100)) }
        }
        LaunchedEffect(commaGlass, reducedMotion) {
            if (!commaGlass || reducedMotion) {
                liftJob[0]?.cancel()
                liftAnimation.snapTo(0f)
            }
        }
        var currentIndex by remember(tabsCount) {
            mutableIntStateOf(selectedIndex().coerceIn(0, tabsCount - 1))
        }
        val dampedDragAnimation = remember(animationScope, tabsCount, tabWidth, isLtr, commaGlass, reducedMotion) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedIndex().coerceIn(0, tabsCount - 1).toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                // Keep press expansion compact so the 40dp indicator stays well clear of the 56dp rim.
                pressedScale = 1.08f,
                onDragStarted = { position ->
                    val centerFromStart = horizontalInsetPx + (value + 0.5f) * tabWidth
                    val centerX = if (isLtr) {
                        centerFromStart
                    } else {
                        constraints.maxWidth.toFloat() - centerFromStart
                    }
                    val centerY = with(density) { DockBarHeight.toPx() / 2f }
                    val halfHeight = with(density) { DockIndicatorHeight.toPx() / 2f }
                    lensGesture.startsOnSelectedCapsule =
                        abs(position.x - centerX) <= indicatorWidthPx / 2f &&
                            abs(position.y - centerY) <= halfHeight
                    lensGesture.dragPosition = value.coerceIn(0f, (tabsCount - 1).toFloat())
                    lensGesture.hapticSlot = lensGesture.dragPosition.fastRoundToInt()
                    if (commaGlass && !reducedMotion && lensGesture.startsOnSelectedCapsule) setLensLift(1f)
                },
                onDragStopped = {
                    if (commaGlass && !reducedMotion) setLensLift(0f)
                    val shouldCommit = !lensGesture.isTap &&
                        lensGesture.startsOnSelectedCapsule &&
                        lensGesture.crossedHorizontalSlop
                    if (shouldCommit) {
                        val targetIndex = (if (commaGlass) lensGesture.dragPosition else targetValue)
                            .fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                        currentIndex = targetIndex
                        val targetFloat = targetIndex.toFloat()
                        if (commaGlass || abs(value - targetFloat) > 0.001f || abs(velocity) > 0.001f) {
                            animateToValue(targetFloat)
                        }
                        if (targetIndex != currentSelectedIndex().coerceIn(0, tabsCount - 1)) {
                            currentOnTabSelected(targetIndex)
                        }
                    }
                    lensGesture.reset()
                    animationScope.launch {
                        offsetAnimation.animateTo(
                            0f,
                            spring(1f, 300f, 0.5f)
                        )
                    }
                },
                onDragCancelled = {
                    if (commaGlass && !reducedMotion) setLensLift(0f)
                    val shouldSettle = lensGesture.startsOnSelectedCapsule &&
                        lensGesture.crossedHorizontalSlop
                    lensGesture.reset()
                    if (shouldSettle) {
                        val selected = currentSelectedIndex().coerceIn(0, tabsCount - 1)
                        currentIndex = selected
                        animateToValue(selected.toFloat())
                    }
                    animationScope.launch {
                        offsetAnimation.animateTo(
                            0f,
                            spring(1f, 300f, 0.5f)
                        )
                    }
                },
                onDrag = { _, dragAmount ->
                    if (lensGesture.startsOnSelectedCapsule &&
                        lensGesture.crossedHorizontalSlop &&
                        dragAmount.x != 0f
                    ) {
                        val delta = dragAmount.x / tabWidth * if (isLtr) 1f else -1f
                        if (commaGlass) {
                            lensGesture.dragPosition = (lensGesture.dragPosition + delta)
                                .coerceIn(0f, (tabsCount - 1).toFloat())
                            val slot = lensGesture.dragPosition.fastRoundToInt()
                            if (slot != lensGesture.hapticSlot) {
                                val crossedSlots = abs(slot - lensGesture.hapticSlot).coerceAtMost(tabsCount - 1)
                                lensGesture.hapticSlot = slot
                                repeat(crossedSlots) {
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                }
                            }
                        }
                        updateValue(
                            if (commaGlass) lensGesture.dragPosition
                            else (targetValue + delta).fastCoerceIn(0f, (tabsCount - 1).toFloat())
                        )
                        animationScope.launch {
                            offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                        }
                    }
                }
            )
        }
        LaunchedEffect(dampedDragAnimation, tabsCount) {
            snapshotFlow { currentSelectedIndex().coerceIn(0, tabsCount - 1) }
                .collectLatest { index ->
                    // A Pager-driven selection is an input, not another navigation event.
                    // Re-emitting it would cancel/restart the host's active page animation.
                    if (index != currentIndex) {
                        currentIndex = index
                        dampedDragAnimation.animateToValue(index.toFloat())
                    }
                }
        }

        val opticalActive by remember(dampedDragAnimation) {
            derivedStateOf {
                dampedDragAnimation.pressProgress > 0.001f ||
                    abs(dampedDragAnimation.value - dampedDragAnimation.targetValue) > 0.001f ||
                    abs(dampedDragAnimation.scaleX - 1f) > 0.001f ||
                    abs(dampedDragAnimation.scaleY - 1f) > 0.001f ||
                    abs(dampedDragAnimation.velocity) > 0.001f
            }
        }

        val interactiveHighlight = if (!commaGlass && !reducedMotion) remember(animationScope, dampedDragAnimation, isLtr, tabWidth, horizontalInsetPx) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        if (isLtr) horizontalInsetPx + (dampedDragAnimation.value + 0.5f) * tabWidth
                        else size.width - horizontalInsetPx - (dampedDragAnimation.value + 0.5f) * tabWidth,
                        size.height / 2f
                    )
                }
            )
        } else null

        val indicatorMaterial = Modifier
            .drawWithContent {
                if (opticalActive) {
                    drawContent()
                } else {
                    val radius = size.minDimension / 2f
                    drawRoundRect(
                        color = accentColor.copy(alpha = indicatorRestAlpha),
                        cornerRadius = CornerRadius(radius, radius)
                    )
                }
            }
            .drawBackdrop(
                backdrop = backdrop,
                shape = { indicatorShape },
                effects = {
                    val progress = dampedDragAnimation.pressProgress
                    lens(
                        6f.dp.toPx() * progress,
                        10f.dp.toPx() * progress,
                        chromaticAberration = false
                    )
                },
                highlight = {
                    val progress = dampedDragAnimation.pressProgress
                    Highlight.Default.copy(alpha = 0.35f * progress)
                },
                shadow = null,
                innerShadow = null,
                layerBlock = {
                    scaleX = dampedDragAnimation.scaleX
                    scaleY = dampedDragAnimation.scaleY
                    val velocity = dampedDragAnimation.velocity / 10f
                    scaleX /= 1f - (velocity * 0.45f).fastCoerceIn(-0.10f, 0.10f)
                    scaleY *= 1f - (velocity * 0.18f).fastCoerceIn(-0.08f, 0.08f)
                },
                onDrawSurface = {
                    val progress = dampedDragAnimation.pressProgress
                    drawRect(accentColor.copy(alpha = indicatorRestAlpha + 0.08f * progress))
                }
            )

        // Record only the small dock and only while the separate lens is lifted.
        val dockLayer = if (commaGlass && !reducedMotion) {
            rememberLayerBackdrop(onDraw = remember(liftAnimation) {
                { if (liftAnimation.value > 0.001f) drawContent() }
            })
        } else null
        val lensBackdrop = if (dockLayer != null) rememberCombinedBackdrop(backdrop, dockLayer) else null
        val lensShape = remember { RoundedCornerShape(50) }
        val lensLift = remember(liftAnimation) { { liftAnimation.value } }

        // Single clipped offscreen capsule: shadow -> offscreen -> clip -> background -> border.
        Box(
            Modifier
                .fillMaxWidth()
                .height(DockBarHeight)
                .then(if (dockLayer != null) Modifier.layerBackdrop(dockLayer) else Modifier)
                .graphicsLayer {
                    translationX = if (reducedMotion || commaGlass) 0f else panelOffset
                    val progress = if (reducedMotion || commaGlass) 0f else dampedDragAnimation.pressProgress
                    val scale = 1f + (6f.dp.toPx() / size.width.coerceAtLeast(1f)) * progress
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(
                    elevation = panelElevation,
                    shape = panelShape,
                    clip = false,
                    ambientColor = shadowColor,
                    spotColor = shadowColor,
                )
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .then(if (commaGlass) Modifier.commaGlassPane(panelShape, panelColor, backdrop) else Modifier
                    .clip(panelShape)
                    .background(panelColor, panelShape)
                    .glassHighlight(panelShape))
                .then(interactiveHighlight?.modifier ?: Modifier)
                .then(if (commaGlass) Modifier else Modifier.border(panelBorder, panelShape))
                .then(interactiveHighlight?.gestureModifier ?: Modifier)
                .then(dampedDragAnimation.modifier),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Compact indicator drawn behind icons with 8dp vertical inset (matching Material 3).
            if (!reducedMotion) Box(
                Modifier
                    .graphicsLayer {
                        val offsetFromStart =
                            horizontalInsetPx + (dampedDragAnimation.value + 0.5f) * tabWidth - indicatorWidthPx / 2f
                        translationX = if (isLtr) offsetFromStart else -offsetFromStart
                    }
                    .then(if (commaGlass) Modifier
                        .drawWithContent { if (liftAnimation.value <= 0.001f) drawContent() }
                        .background(accentColor.copy(alpha = indicatorRestAlpha), lensShape)
                    else indicatorMaterial)
                    .height(DockIndicatorHeight)
                    .width(indicatorWidth)
            )

            if (reducedMotion) {
                repeat(tabsCount) { index ->
                    Box(Modifier.graphicsLayer {
                        val offsetFromStart = horizontalInsetPx + (index + 0.5f) * tabWidth - indicatorWidthPx / 2f
                        translationX = if (isLtr) offsetFromStart else -offsetFromStart
                        alpha = slotAlphas[index].value
                    }.height(DockIndicatorHeight).width(indicatorWidth)
                        .background(accentColor.copy(alpha = indicatorRestAlpha), indicatorShape))
                }
            }

            CompositionLocalProvider(
                LocalLiquidBottomTabSelectedColorFilter provides selectedIconFilter
            ) {
                Row(
                    Modifier
                        .selectableGroup()
                        .fillMaxWidth()
                        .height(DockBarHeight)
                        .padding(horizontal = DockHorizontalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content
                )
            }
        }
        if (lensBackdrop != null) {
            Box(
                Modifier
                    .offset {
                        val offsetFromStart = horizontalInsetPx +
                            (dampedDragAnimation.value + 0.5f) * tabWidth - indicatorWidthPx / 2f
                        IntOffset(offsetFromStart.roundToInt(), 0)
                    }
                    .drawWithContent { if (liftAnimation.value > 0.001f) drawContent() }
                    .commaGlassLens(lensShape, lensBackdrop, lensLift)
                    .height(DockIndicatorHeight)
                    .width(indicatorWidth),
            )
        }
    }
}
