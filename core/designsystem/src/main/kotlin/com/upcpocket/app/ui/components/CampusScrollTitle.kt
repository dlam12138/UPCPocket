package com.upcpocket.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.min
import kotlin.math.roundToInt

/** Transient geometry and recorded title, scoped to one screen. */
class CampusScrollTitle internal constructor() {
    internal var offset: (() -> Int)? by mutableStateOf(null)
    internal var scrollState: ScrollableState? by mutableStateOf(null)
    internal var binding: Any? = null
    internal var hostBounds: Rect? by mutableStateOf(null)
    internal var sourceBounds: Rect? by mutableStateOf(null)
    internal var barBounds: Rect? by mutableStateOf(null)
    internal var toolbarBounds: Rect? by mutableStateOf(null)
    internal var actionBounds: Rect? by mutableStateOf(null)
    internal var targetBounds: Rect? by mutableStateOf(null)
    internal var sourceText: TextLayoutResult? by mutableStateOf(null)
    internal var targetText: TextLayoutResult? by mutableStateOf(null)
    internal var sourceContentColor by mutableStateOf(Color.Unspecified)
    internal var targetContentColor by mutableStateOf(Color.Unspecified)

    /** Attach to the real header Text's onTextLayout. */
    fun onSourceTextLayout(result: TextLayoutResult) {
        if (sourceText != result) frameReady = false
        sourceText = result
    }

    /** Attach to the real single-line ellipsized toolbar Text's onTextLayout. */
    fun onTargetTextLayout(result: TextLayoutResult) { targetText = result }
    internal var layer: GraphicsLayer? by mutableStateOf(null)
    internal var frameReady by mutableStateOf(false)
    internal var reduced by mutableStateOf(false)
    internal var fadeReady by mutableStateOf(false)
    internal var toolbarHasRestingTitle by mutableStateOf(false)
    internal var fade: Animatable<Float, AnimationVector1D>? by mutableStateOf(null)

    internal fun progress(): Float {
        val scroll = offset?.invoke()?.coerceAtLeast(0) ?: return 0f
        val source = sourceBounds ?: return 0f
        val bar = barBounds ?: return 0f
        val sourceBaseline = sourceText?.firstBaseline
        val targetBaseline = targetText?.firstBaseline
        val target = targetBounds
        val distance = if (sourceBaseline != null && targetBaseline != null && target != null)
            (source.top + sourceBaseline - target.top - targetBaseline).coerceAtLeast(1f)
        else (source.center.y - bar.center.y).coerceAtLeast(1f)
        return (scroll.toFloat() / distance).coerceIn(0f, 1f)
    }

    internal fun hasGeometry(): Boolean {
        val source = sourceBounds ?: return false
        val bar = barBounds ?: return false
        val host = hostBounds ?: return false
        val (left, right) = safeTitleEdges(bar, actionBounds)
        return offset != null && layer != null && targetBounds != null &&
            source.width > 0f && source.height > 0f && bar.width > 0f && bar.height > 0f &&
            host.width > 0f && host.height > 0f && bar.bottom > host.top && bar.top < host.bottom &&
            min(right, host.right) > maxOf(left, host.left)
    }
    internal fun clipFraction(): Float {
        val boundOffset = offset ?: return 0f
        if (barBounds == null) return 0f
        if (reduced) return if (reducedProgress() >= 1f) 1f else 0f
        val amount = if (hasGeometry()) progress() else if (boundOffset() > 0) 1f else 0f
        return ((amount - .5f) / .5f).coerceIn(0f, 1f)
    }
    internal fun hasActor(): Boolean = hasGeometry() && (reduced || frameReady)
    internal fun reducedProgress(): Float = if (fadeReady) fade?.value ?: 0f
        else if (hasActor() && progress() >= .5f || !hasActor() && (offset?.invoke() ?: 0) > 0) 1f else 0f
}

@Composable
fun rememberCampusScrollTitle(key: Any? = Unit): CampusScrollTitle = remember(key) { CampusScrollTitle() }

@Composable
fun CampusScrollTitle.bindScrollOffset(
    enabled: Boolean = true,
    scrollState: ScrollableState? = null,
    offset: () -> Int,
) {
    val latest by rememberUpdatedState(offset)
    val token = remember(this, enabled, scrollState) { Any() }
    DisposableEffect(this, enabled, scrollState, token) {
        if (enabled) {
            binding = token
            this@bindScrollOffset.scrollState = scrollState
            this@bindScrollOffset.offset = { latest() }
        }
        onDispose {
            if (binding === token) {
                binding = null
                this@bindScrollOffset.offset = null
                this@bindScrollOffset.scrollState = null
            }
        }
    }
}

@Composable
internal fun CampusScrollTitleScene(
    title: CampusScrollTitle,
    modifier: Modifier,
    layer: GraphicsLayer,
    reduced: Boolean,
    direction: LayoutDirection,
    content: @Composable () -> Unit,
) {
    Box(modifier.onGloballyPositioned { title.hostBounds = it.unclippedBoundsInRoot() }) {
        content()
        Canvas(Modifier.matchParentSize()) {
            if (!reduced && title.hasActor()) {
                val progress = title.progress()
                val source = title.sourceBounds
                val bar = title.barBounds
                val host = title.hostBounds
                if (progress > 0f && progress < 1f && source != null && bar != null && host != null) {
                    val action = title.actionBounds
                    val (safeLeft, safeRight) = safeTitleEdges(bar, action)
                    val sourceText = title.sourceText
                    val targetText = title.targetText
                    val target = title.targetBounds
                    val compatible = sourceText != null && targetText != null && target != null &&
                        sourceText.layoutInput.text == targetText.layoutInput.text &&
                        sourceText.lineCount > 0 && targetText.lineCount > 0
                    val sourceLineHeight = if (sourceText != null && sourceText.lineCount > 0) sourceText.getLineBottom(0) else source.height
                    val targetLineHeight = if (compatible) targetText!!.getLineBottom(0) else bar.height
                    val endScale = min(1f, targetLineHeight / sourceLineHeight.coerceAtLeast(1f))
                    val currentScale = 1f + (endScale - 1f) * progress
                    val endX = if (compatible) target!!.left else (safeLeft + safeRight - source.width * endScale) / 2f
                    val startBaseline = if (compatible) sourceText!!.firstBaseline else source.height / 2f
                    val endBaseline = if (compatible) target!!.top + targetText!!.firstBaseline else bar.center.y
                    val baseline = source.top + startBaseline + (endBaseline - source.top - startBaseline) * progress
                    val x = source.left + (endX - source.left) * progress - host.left
                    val y = baseline - startBaseline * currentScale - host.top
                    val safeLocalLeft = (safeLeft - host.left).coerceIn(0f, size.width)
                    val safeLocalRight = (safeRight - host.left).coerceIn(safeLocalLeft, size.width)
                    val row = title.toolbarBounds ?: bar
                    val barTop = (row.top - host.top).coerceIn(0f, size.height)
                    val barBottom = (row.bottom - host.top).coerceIn(barTop, size.height)
                    val reveal = if (compatible) ((progress - .75f) / .25f).coerceIn(0f, 1f) else 0f
                    val boundary = if (direction == LayoutDirection.Ltr)
                        safeLocalLeft + (safeLocalRight - safeLocalLeft) * reveal
                    else safeLocalRight - (safeLocalRight - safeLocalLeft) * reveal
                    val remainingHeight = source.height + (sourceLineHeight - source.height) * (progress / .5f).coerceIn(0f, 1f)
                    val sourceStyleColor = sourceText?.layoutInput?.style?.color ?: Color.Unspecified
                    val targetStyleColor = targetText?.layoutInput?.style?.color ?: Color.Unspecified
                    val sourceColor = if (sourceStyleColor.isSpecified) sourceStyleColor else title.sourceContentColor
                    val targetColor = if (targetStyleColor.isSpecified) targetStyleColor else title.targetContentColor
                    if (!compatible && sourceText != null && targetText != null && target != null &&
                        sourceText.lineCount > 0 && targetText.lineCount > 0
                    ) {
                        val sourceAlpha = (1f - progress / .5f).coerceIn(0f, 1f)
                        val targetAlpha = ((progress - .5f) / .5f).coerceIn(0f, 1f)
                        if (sourceAlpha > 0f && barBottom < size.height) {
                            val scrollOffset = (title.offset?.invoke()?.coerceAtLeast(0) ?: 0).toFloat()
                            clipRect(top = barBottom) {
                                translate(source.left - host.left, source.top - scrollOffset - host.top) {
                                    if (sourceColor.isSpecified) drawText(sourceText, color = sourceColor, alpha = sourceAlpha)
                                    else drawText(sourceText, alpha = sourceAlpha)
                                }
                            }
                        }
                        if (targetAlpha > 0f && barBottom > barTop && safeLocalRight > safeLocalLeft) {
                            clipRect(left = safeLocalLeft, top = barTop, right = safeLocalRight, bottom = barBottom) {
                                translate(target.left - host.left, target.top - host.top) {
                                    if (targetColor.isSpecified) drawText(targetText, color = targetColor, alpha = targetAlpha)
                                    else drawText(targetText, alpha = targetAlpha)
                                }
                            }
                        }
                    } else {
                        val canRecolor = compatible && sourceColor.isSpecified && targetColor.isSpecified
                        fun drawActor(inToolbar: Boolean) {
                            clipRect(
                                left = if (direction == LayoutDirection.Ltr && reveal > 0f) boundary else 0f,
                                right = if (direction == LayoutDirection.Rtl && reveal > 0f) boundary else size.width,
                            ) {
                                translate(x, y) {
                                    scale(currentScale, currentScale, pivot = Offset.Zero) {
                                        clipRect(bottom = remainingHeight) {
                                            if (inToolbar && canRecolor) drawText(sourceText!!, color = targetColor)
                                            else drawLayer(layer)
                                        }
                                    }
                                }
                            }
                            if (compatible && reveal > 0f) {
                                clipRect(
                                    left = if (direction == LayoutDirection.Ltr) 0f else boundary,
                                    right = if (direction == LayoutDirection.Ltr) boundary else size.width,
                                ) {
                                    val targetScale = (sourceLineHeight / targetLineHeight.coerceAtLeast(1f)) * (1f - progress) + progress
                                    val targetY = baseline - targetText!!.firstBaseline * targetScale - host.top
                                    translate(x, targetY) {
                                        scale(targetScale, targetScale, pivot = Offset.Zero) {
                                            if (canRecolor && !inToolbar) drawText(targetText!!, color = sourceColor)
                                            else drawText(targetText!!)
                                        }
                                    }
                                }
                            }
                        }
                        if (barTop > 0f) clipRect(bottom = barTop) { drawActor(false) }
                        if (barBottom > barTop && safeLocalRight > safeLocalLeft) {
                            clipRect(left = safeLocalLeft, top = barTop, right = safeLocalRight, bottom = barBottom) { drawActor(true) }
                        }
                        if (barBottom < size.height) clipRect(top = barBottom) { drawActor(false) }
                    }
                }
            }
        }
    }
}

private fun safeTitleEdges(bar: Rect, action: Rect?): Pair<Float, Float> {
    val inset = if (action == null || action.right <= bar.left || action.left >= bar.right ||
        action.bottom <= bar.top || action.top >= bar.bottom) 0f
    else if (action.center.x < bar.center.x) (action.right - bar.left).coerceAtLeast(0f)
    else (bar.right - action.left).coerceAtLeast(0f)
    val bounded = inset.coerceAtMost(bar.width / 2f)
    return (bar.left + bounded) to (bar.right - bounded)
}

internal fun LayoutCoordinates.unclippedBoundsInRoot(): Rect {
    val origin = positionInRoot()
    return Rect(origin, Size(size.width.toFloat(), size.height.toFloat()))
}

@Composable
fun Modifier.campusScrollTitleSource(title: CampusScrollTitle): Modifier {
    val contentColor = LocalContentColor.current
    SideEffect { title.sourceContentColor = contentColor }
    val moved by remember(title) { derivedStateOf {
        title.hasActor() && (if (title.toolbarHasRestingTitle) title.progress() > 0f
            else title.progress() >= if (title.reduced) .5f else 1f)
    } }
    val semantics = if (moved) Modifier.clearAndSetSemantics { } else Modifier
    return this.onGloballyPositioned {
        val bounds = it.unclippedBoundsInRoot()
        val offset = title.offset?.invoke()?.coerceAtLeast(0) ?: 0
        if (offset != Int.MAX_VALUE) {
            val resting = bounds.translate(Offset(0f, offset.toFloat()))
            if (title.sourceBounds != resting) title.sourceBounds = resting
        }
    }.then(semantics).graphicsLayer {
        alpha = if (title.reduced && title.hasActor()) 1f - title.reducedProgress() else 1f
    }.drawWithContent {
        val layer = title.layer
        val progress = title.progress()
        if (!title.reduced && progress > 0f && title.hasGeometry() && layer != null) {
            layer.record { this@drawWithContent.drawContent() }
            title.frameReady = true
        }
        if (title.reduced || !title.hasActor() || progress <= 0f) drawContent()
    }
}

@Composable
fun Modifier.campusScrollTitleBar(title: CampusScrollTitle): Modifier =
    onGloballyPositioned { val bounds = it.unclippedBoundsInRoot(); if (title.barBounds != bounds) title.barBounds = bounds }

/** Capture the complete toolbar row when it extends beyond the title slot. */
@Composable
fun Modifier.campusScrollTitleToolbar(title: CampusScrollTitle): Modifier {
    DisposableEffect(title) { onDispose { title.toolbarBounds = null } }
    return onGloballyPositioned {
        val bounds = it.unclippedBoundsInRoot()
        if (title.toolbarBounds != bounds) title.toolbarBounds = bounds
    }
}

private data class CampusScrollViewportShape(val top: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, top.coerceIn(0f, size.height), size.width, size.height))
}

/** Clips the viewport, or its scrolling content when placed after verticalScroll. */
@Composable
fun Modifier.campusScrollTitleViewport(title: CampusScrollTitle, insideScroll: Boolean = false): Modifier {
    var viewport by remember(title) { mutableStateOf<Rect?>(null) }
    return onGloballyPositioned {
        val bounds = it.unclippedBoundsInRoot()
        if (viewport != bounds) viewport = bounds
    }.graphicsLayer {
        val bounds = viewport
        val bar = title.toolbarBounds ?: title.barBounds
        val offset = title.offset
        val fraction = if (bounds == null || bar == null) 0f else title.clipFraction()
        val top = if (fraction > 0f && bounds != null && bar != null) {
            if (insideScroll) {
                val scroll = (offset?.invoke() ?: 0).coerceAtLeast(0).toFloat()
                val viewportTop = bounds.top + scroll
                (scroll + (bar.bottom - viewportTop).coerceAtLeast(0f) * fraction).coerceIn(0f, size.height)
            } else {
                (bar.bottom - bounds.top).coerceIn(0f, size.height) * fraction
            }
        } else 0f
        clip = fraction > 0f
        if (clip) shape = CampusScrollViewportShape(top)
    }
}

/** Restores vertical drag handling in the clipped top of a lazy scrolling viewport. */
@Composable
fun CampusScrollTitleScrollArea(title: CampusScrollTitle, modifier: Modifier = Modifier) {
    val state = title.scrollState
    Box(
        modifier.layout { measurable, constraints ->
            val width = if (constraints.maxWidth == Constraints.Infinity) constraints.minWidth else constraints.maxWidth
            val height = if (state == null) 0 else
                ((title.barBounds?.height ?: 0f) * title.clipFraction()).roundToInt()
                    .coerceIn(0, constraints.maxHeight)
            val child = measurable.measure(Constraints.fixed(width, height))
            layout(width, height) { child.place(0, 0) }
        }.clearAndSetSemantics { }.then(
            if (state != null) Modifier.scrollable(state, Orientation.Vertical, reverseDirection = true)
            else Modifier,
        ),
    )
}

@Composable
fun Modifier.campusScrollTitleAction(title: CampusScrollTitle): Modifier =
    onGloballyPositioned { val bounds = it.unclippedBoundsInRoot(); if (title.actionBounds != bounds) title.actionBounds = bounds }

@Composable
fun Modifier.campusScrollSubtitle(title: CampusScrollTitle): Modifier = graphicsLayer {
    alpha = if (title.reduced) 1f - title.reducedProgress() else (1f - title.progress() / .35f).coerceIn(0f, 1f)
}

@Composable
fun Modifier.campusScrollRestingBarTitle(
    title: CampusScrollTitle,
    showAtStart: Boolean = true,
    centerAtStart: Boolean = false,
): Modifier {
    val contentColor = LocalContentColor.current
    SideEffect { title.targetContentColor = contentColor }
    DisposableEffect(title, showAtStart) {
        title.toolbarHasRestingTitle = showAtStart
        onDispose { title.toolbarHasRestingTitle = false }
    }
    val visible by remember(title, showAtStart) { derivedStateOf {
        showAtStart || (!title.hasActor() && (title.offset?.invoke() ?: 0) > 0) ||
            (title.hasActor() && title.reduced && (showAtStart || title.progress() >= .5f)) ||
            (title.hasActor() && !title.reduced && (title.progress() >= 1f || (showAtStart && title.progress() <= 0f)))
    } }
    val semantics = if (visible) Modifier else Modifier.clearAndSetSemantics { }
    return layout { measurable, constraints ->
        val bar = title.barBounds
        val safe = bar?.let { safeTitleEdges(it, title.actionBounds) }
        val safeWidth = safe?.let { (it.second - it.first).toInt().coerceAtLeast(0) } ?: constraints.maxWidth
        val childMaxWidth = min(constraints.maxWidth, safeWidth)
        val child = measurable.measure(constraints.copy(minWidth = 0, maxWidth = childMaxWidth))
        val width = if (constraints.maxWidth == Constraints.Infinity) child.width else constraints.maxWidth
        layout(width, child.height) {
            val atStart = showAtStart && !centerAtStart && (title.reduced || (title.offset?.invoke() ?: 0) <= 0)
            val x = if (atStart) 0 else ((width - child.width) / 2).coerceAtLeast(0)
            child.placeRelative(x, 0)
        }
    }.onGloballyPositioned {
        val bounds = it.unclippedBoundsInRoot()
        if (title.targetBounds != bounds) title.targetBounds = bounds
    }.then(semantics).graphicsLayer {
        alpha = if (!title.hasActor()) { if (showAtStart || (title.offset?.invoke() ?: 0) > 0) 1f else 0f }
        else if (title.reduced) { if (showAtStart) 1f else title.reducedProgress() }
        else if (title.progress() >= 1f || (title.progress() <= 0f && showAtStart)) 1f else 0f
    }
}
