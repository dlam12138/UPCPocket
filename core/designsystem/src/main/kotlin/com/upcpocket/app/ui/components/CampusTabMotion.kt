package com.upcpocket.app.ui.components

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal fun campusTabDurationMillis(desktop: Boolean, keyboardOrMouse: Boolean): Int =
    if (desktop || keyboardOrMouse) 280 else 420

class CampusTabInput internal constructor(private val desktop: Boolean) {
    private var fastInputTime: Long? = null

    val durationMillis: Int
        get() = campusTabDurationMillis(
            desktop,
            fastInputTime?.let { SystemClock.uptimeMillis() - it < 1_000L } == true,
        )

    internal fun recordInput(keyboardOrMouse: Boolean) {
        // Selection can arrive via an asynchronous preference update after the input event.
        fastInputTime = if (keyboardOrMouse) SystemClock.uptimeMillis() else null
    }
}

@Composable
fun rememberCampusTabInput(): CampusTabInput {
    val configuration = LocalConfiguration.current
    val desktop = (configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK ||
        configuration.touchscreen == Configuration.TOUCHSCREEN_NOTOUCH
    return remember(desktop) { CampusTabInput(desktop) }
}

/** Observes activation without consuming the events used by the native selection controls. */
fun Modifier.campusTabInput(input: CampusTabInput): Modifier =
    onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyUp &&
            (event.key == Key.Enter || event.key == Key.NumPadEnter ||
                event.key == Key.Spacebar || event.key == Key.DirectionCenter)
        ) {
            input.recordInput(keyboardOrMouse = true)
        }
        false
    }.pointerInput(input) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            input.recordInput(keyboardOrMouse = down.type == PointerType.Mouse)
        }
    }

@Stable
class CampusTabLayout internal constructor() {
    private var host: LayoutCoordinates? = null
    private val children = mutableMapOf<Int, LayoutCoordinates>()
    private val bounds = mutableStateMapOf<Int, Rect>()

    fun bounds(index: Int): Rect? = bounds[index]

    internal fun placeHost(coordinates: LayoutCoordinates) {
        host = coordinates
        children.forEach(::recordBounds)
    }

    internal fun placeSlot(index: Int, coordinates: LayoutCoordinates) {
        children[index] = coordinates
        recordBounds(index, coordinates)
    }

    private fun recordBounds(index: Int, child: LayoutCoordinates) {
        val parent = host ?: return
        if (!parent.isAttached || !child.isAttached) {
            bounds.remove(index)
            return
        }
        val origin = parent.localPositionOf(child, Offset.Zero)
        bounds[index] = Rect(origin, Size(child.size.width.toFloat(), child.size.height.toFloat()))
    }
}

@Composable
fun rememberCampusTabLayout(): CampusTabLayout = remember { CampusTabLayout() }

fun Modifier.campusTabLayout(layout: CampusTabLayout): Modifier =
    onGloballyPositioned(layout::placeHost)

fun Modifier.campusTabSlot(layout: CampusTabLayout, index: Int): Modifier =
    onGloballyPositioned { layout.placeSlot(index, it) }

/** Measures the label-only Material FilterChip surface inside its larger touch target. */
fun campusFilterChipVisualBounds(bounds: Rect, density: Density, labelSize: IntSize): Rect {
    return with(density) {
        val contentWidth = labelSize.width + 2 * 8.dp.roundToPx()
        val height = maxOf(FilterChipDefaults.Height.roundToPx(), labelSize.height)
        centeredTabSurface(bounds, height, contentWidth.toFloat())
    }
}

internal fun centeredTabSurface(bounds: Rect, visualHeightPx: Int, visualWidthPx: Float = bounds.width): Rect {
    val width = visualWidthPx.coerceAtMost(bounds.width)
    val height = visualHeightPx.toFloat().coerceAtMost(bounds.height)
    val left = bounds.left + ((bounds.width - width) / 2f).roundToInt()
    val top = bounds.top + ((bounds.height - height) / 2f).roundToInt()
    return Rect(left, top, left + width, top + height)
}

private const val TRAVEL_COMPLETION = 0.84f
private const val MAX_SQUEEZE = 0.15f

internal fun campusCapsuleRect(
    from: Rect,
    to: Rect,
    progress: Float,
    direction: LayoutDirection = LayoutDirection.Ltr,
    viewportWidth: Float = maxOf(from.right, to.right),
    squeeze: Boolean = true,
    anchorLeft: Boolean = false,
    anchorRight: Boolean = false,
    rebound: Boolean = true,
): Rect {
    if (progress <= 0f) return from
    if (progress >= 1f || from == to) return to
    if (rebound && progress > TRAVEL_COMPLETION) {
        val settle = (progress - TRAVEL_COMPLETION) / (1f - TRAVEL_COMPLETION)
        val distance = maxOf(abs(to.left - from.left), abs(to.right - from.right))
        val oscillation = sin(2f * PI.toFloat() * settle) * (1f - settle)
        val width = to.width + minOf(distance * 0.07f, to.width * 0.10f) * oscillation
        val rect = capsuleRect(to.center, width, to.height)
        val left = if (anchorLeft) minOf(rect.left, to.left) else rect.left
        val right = if (anchorRight) maxOf(rect.right, to.right) else rect.right
        return Rect(left, rect.top, right, rect.bottom)
    }

    val travel = if (rebound) progress / TRAVEL_COMPLETION else progress
    val acrossRows = from.bottom <= to.top || to.bottom <= from.top
    if (acrossRows) {
        val center = crossRowCenter(from, to, travel, direction, viewportWidth)
        return stretchCapsule(from, to, center, travel, viewportWidth, squeeze)
    }
    val position = CampusMotion.EaseDrawer.transform(travel)
    return stretchCapsule(from, to, lerp(from.center, to.center, position), position, viewportWidth, squeeze)
}

private fun crossRowCenter(
    from: Rect,
    to: Rect,
    progress: Float,
    direction: LayoutDirection,
    viewportWidth: Float,
): Offset {
    val halfWidth = maxOf(from.width, to.width) / 2f
    val towardEnd = to.center.y > from.center.y
    val rightEdge = towardEnd == (direction == LayoutDirection.Ltr)
    val edgeX = if (rightEdge) viewportWidth - halfWidth else halfWidth
    return when {
        progress < 1f / 3f -> lerp(
            from.center,
            Offset(edgeX, from.center.y),
            CampusMotion.EaseDrawer.transform(progress * 3f),
        )
        progress < 2f / 3f -> Offset(
            edgeX,
            lerp(from.center.y, to.center.y, CampusMotion.EaseDrawer.transform(progress * 3f - 1f)),
        )
        else -> lerp(
            Offset(edgeX, to.center.y),
            to.center,
            CampusMotion.EaseDrawer.transform((progress * 3f - 2f).coerceAtMost(1f)),
        )
    }
}

private fun stretchCapsule(
    from: Rect,
    to: Rect,
    center: Offset,
    progress: Float,
    viewportWidth: Float,
    squeeze: Boolean = true,
): Rect {
    if (progress <= 0f) return from
    if (progress >= 1f) return to
    val spread = sin(PI.toFloat() * progress)
    val distance = maxOf(abs(to.left - from.left), abs(to.right - from.right))
    val stretch = minOf(distance * 0.58f, maxOf(from.width, to.width) * 0.65f) * spread
    val width = lerp(from.width, to.width, progress)
    val room = (2f * minOf(center.x, viewportWidth - center.x) - width).coerceAtLeast(0f)
    val heightScale = if (squeeze) 1f - MAX_SQUEEZE * spread else 1f
    return capsuleRect(
        center,
        width + minOf(stretch, room),
        lerp(from.height, to.height, progress) * heightScale,
    )
}

private fun capsuleRect(center: Offset, width: Float, height: Float): Rect =
    Rect(center.x - width / 2f, center.y - height / 2f, center.x + width / 2f, center.y + height / 2f)

private fun lerp(from: Offset, to: Offset, fraction: Float): Offset =
    Offset(lerp(from.x, to.x, fraction), lerp(from.y, to.y, fraction))

internal class CampusCapsuleMotion(initialIndex: Int) {
    private val progress = Animatable(1f)
    private var targetIndex by mutableIntStateOf(initialIndex)
    private var start: Rect? = null
    private var lastDrawn: Rect? = null
    private var lastViewport = IntSize.Zero
    private var lastDirection: LayoutDirection? = null
    private var lastTarget: Rect? = null
    private var lastTargetIndex = initialIndex

    suspend fun select(index: Int, durationMillis: Int) {
        if (index == targetIndex) return
        start = lastDrawn
        progress.snapTo(0f)
        targetIndex = index
        if (start != null) {
            progress.animateTo(1f, tween(durationMillis, easing = LinearEasing))
        }
    }

    fun frame(
        requestedIndex: Int,
        viewport: IntSize,
        direction: LayoutDirection,
        dragPosition: Float?,
        count: Int,
        slot: (Int) -> Rect?,
        squeeze: Boolean = true,
        trackBounds: Rect? = null,
        rebound: Boolean = true,
    ): Rect? {
        val target = slot(targetIndex) ?: slot(requestedIndex) ?: return null
        if (viewport != lastViewport || direction != lastDirection ||
            (lastTargetIndex == targetIndex && target != lastTarget)
        ) {
            start = null
            lastDrawn = target
        }
        lastViewport = viewport
        lastDirection = direction
        lastTarget = target
        lastTargetIndex = targetIndex
        val anchorLeft = trackBounds != null && abs(target.left - trackBounds.left) <= 1f
        val anchorRight = trackBounds != null && abs(target.right - trackBounds.right) <= 1f
        val frame = when {
            dragPosition != null -> {
                val position = dragPosition.coerceIn(0f, (count - 1).toFloat())
                val index = floor(position).toInt()
                val from = slot(index) ?: target
                val to = slot((index + 1).coerceAtMost(count - 1)) ?: from
                val fraction = position - index
                start = null
                stretchCapsule(from, to, lerp(from.center, to.center, fraction), fraction, viewport.width.toFloat(), squeeze)
            }
            requestedIndex != targetIndex -> lastDrawn ?: target
            else -> start?.let {
                campusCapsuleRect(
                    it, target, progress.value, direction, viewport.width.toFloat(),
                    squeeze = squeeze, anchorLeft = anchorLeft, anchorRight = anchorRight,
                    rebound = rebound,
                )
            }
                ?: target
        }
        lastDrawn = frame
        return frame
    }
}

@Composable
internal fun rememberCampusTabSlotAlphas(
    selectedIndex: Int,
    count: Int,
): List<Animatable<Float, AnimationVector1D>> {
    val alphas = remember(count) { List(count) { index -> Animatable(if (index == selectedIndex) 1f else 0f) } }
    LaunchedEffect(selectedIndex, alphas) {
        coroutineScope {
            alphas.forEachIndexed { index, alpha ->
                val target = if (index == selectedIndex) 1f else 0f
                if (alpha.value != target) launch { CampusMotion.animateReducedAlphaTo(alpha, target) }
            }
        }
    }
    return alphas
}

@Composable
fun Modifier.campusTabCapsule(
    selectedIndex: Int,
    count: Int,
    color: Color,
    input: CampusTabInput,
    dragPosition: (() -> Float?)? = null,
    shape: Shape = CircleShape,
    trackShape: Shape? = null,
    brush: Brush? = null,
    border: BorderStroke? = null,
    rebound: Boolean = true,
    drawOverlay: (DrawScope.(Rect?, ((Int) -> Float)?) -> Unit)? = null,
    slotBounds: (index: Int, size: IntSize, density: Density, direction: LayoutDirection) -> Rect?,
): Modifier {
    if (selectedIndex !in 0 until count) return this
    val reduced = rememberCampusReducedMotion()
    val layerPaint = remember { Paint() }
    val trackPath = remember { Path() }
    val alphas = if (reduced) rememberCampusTabSlotAlphas(selectedIndex, count) else null
    val motion = if (reduced) null else remember(count, input) { CampusCapsuleMotion(selectedIndex) }
    LaunchedEffect(selectedIndex, motion) { motion?.select(selectedIndex, input.durationMillis) }
    return drawWithContent {
        val viewport = IntSize(size.width.roundToInt(), size.height.roundToInt())
        fun slot(index: Int): Rect? = slotBounds(index, viewport, this, layoutDirection)
        val track = if (trackShape != null) {
            var left = Float.POSITIVE_INFINITY
            var top = Float.POSITIVE_INFINITY
            var right = Float.NEGATIVE_INFINITY
            var bottom = Float.NEGATIVE_INFINITY
            var any = false
            for (index in 0 until count) {
                val rect = slot(index) ?: continue
                any = true
                left = minOf(left, rect.left)
                top = minOf(top, rect.top)
                right = maxOf(right, rect.right)
                bottom = maxOf(bottom, rect.bottom)
            }
            if (any) Rect(left, top, right, bottom) else null
        } else null
        val movingBounds = if (alphas == null) {
            motion?.frame(
                selectedIndex, viewport, layoutDirection, dragPosition?.invoke(), count, ::slot,
                squeeze = trackShape == null, trackBounds = track, rebound = rebound,
            )
        } else null
        fun DrawScope.drawHighlightLayer() {
            if (alphas != null) {
                alphas.forEachIndexed { index, opacity ->
                    val alpha = opacity.value
                    if (alpha > 0f) slot(index)?.let {
                        drawTabHighlight(it, color, shape, alpha, brush, border, layerPaint)
                    }
                }
            } else if (movingBounds != null) {
                drawTabHighlight(movingBounds, color, shape, 1f, brush, border, layerPaint)
            }
            if (drawOverlay != null) {
                drawOverlay(this, movingBounds, alphas?.let { slots -> { index -> slots[index].value } })
            }
        }
        clipRect {
            if (trackShape != null && track != null) {
                trackPath.rewind()
                trackPath.addOutline(trackShape.createOutline(track.size, layoutDirection, this))
                trackPath.translate(track.topLeft)
                clipPath(trackPath) { drawHighlightLayer() }
            } else if (trackShape == null) {
                drawHighlightLayer()
            }
        }
        drawContent()
    }
}

private fun DrawScope.drawTabHighlight(
    bounds: Rect, color: Color, shape: Shape, alpha: Float,
    brush: Brush?, border: BorderStroke?, layerPaint: Paint,
) {
    if (brush != null && shape == CircleShape) {
        fun DrawScope.drawPill() {
            inset(bounds.left, bounds.top, size.width - bounds.right, size.height - bounds.bottom) {
                val radius = minOf(size.width, size.height) / 2f
                drawRoundRect(brush = brush, cornerRadius = CornerRadius(radius))
                if (border != null) {
                    val width = border.width.toPx().coerceAtMost(minOf(size.width, size.height))
                    val half = width / 2f
                    drawRoundRect(
                        brush = border.brush,
                        topLeft = Offset(half, half),
                        size = Size(size.width - width, size.height - width),
                        cornerRadius = CornerRadius((radius - half).coerceAtLeast(0f)),
                        style = Stroke(width),
                    )
                }
            }
        }
        if (alpha < 1f) {
            layerPaint.alpha = alpha
            drawContext.canvas.withSaveLayer(bounds, layerPaint) { drawPill() }
        } else drawPill()
    } else if (shape == CircleShape) {
        drawRoundRect(
            color,
            topLeft = bounds.topLeft,
            size = bounds.size,
            cornerRadius = CornerRadius(minOf(bounds.width, bounds.height) / 2f),
            alpha = alpha,
        )
    } else {
        translate(bounds.left, bounds.top) {
            drawOutline(shape.createOutline(bounds.size, layoutDirection, this), color = color, alpha = alpha)
        }
    }
}

@Stable
class CampusTabPaneMotion internal constructor(
    initialProgress: Float,
    private val direction: Int,
    internal val reduced: Boolean,
    private val durationMillis: Int,
) {
    internal val progress = Animatable(initialProgress)
    private val completeState = derivedStateOf(structuralEqualityPolicy()) { progress.value >= 1f }
    val isComplete: Boolean get() = completeState.value

    internal suspend fun enter() {
        if (progress.value == 1f) return
        if (reduced) CampusMotion.animateReducedAlphaTo(progress, 1f)
        else progress.animateTo(1f, tween(durationMillis, easing = CampusMotion.EaseDrawer))
    }

    internal fun alpha(): Float =
        if (reduced) progress.value else ((progress.value - 0.45f) / 0.55f).coerceIn(0f, 1f)

    internal fun translationDp(): Float {
        val distance = if (durationMillis == 280) 8f else 12f
        return if (reduced) 0f else distance * (1f - progress.value) * direction
    }
}

private class TabSelection(var index: Int)

@Composable
fun rememberCampusTabPaneMotion(selectedIndex: Int, input: CampusTabInput): CampusTabPaneMotion {
    val reduced = rememberCampusReducedMotion()
    val configuration = LocalConfiguration.current
    val layoutDirection = LocalLayoutDirection.current
    val previous = remember(
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        configuration.fontScale,
        layoutDirection,
        reduced,
    ) { TabSelection(selectedIndex) }
    val motion = remember(selectedIndex, previous) {
        val logicalDirection = selectedIndex.compareTo(previous.index)
        val direction = if (layoutDirection == LayoutDirection.Ltr) logicalDirection else -logicalDirection
        CampusTabPaneMotion(if (direction == 0) 1f else 0f, direction, reduced, input.durationMillis)
    }
    SideEffect { previous.index = selectedIndex }
    LaunchedEffect(motion) { motion.enter() }
    return motion
}

/** Places incoming controls and their hit testing on the same layer. */
@Composable
fun Modifier.campusTabPane(motion: CampusTabPaneMotion): Modifier =
    campusTabPane(motion, exiting = false, waitUntilOpaque = motion.reduced)

@Composable
private fun Modifier.campusTabPane(
    motion: CampusTabPaneMotion,
    exiting: Boolean,
    waitUntilOpaque: Boolean = false,
): Modifier {
    val blocked by remember(motion, waitUntilOpaque) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (waitUntilOpaque) motion.alpha() < 1f else motion.alpha() == 0f
        }
    }
    val interactive = windowExitGuard(exiting || blocked)
    if (motion.reduced) {
        // Paint opacity directly so the previous display list never refers to this pane's
        // reusable transform layer after a new tab replaces the content.
        return interactive.drawWithCache {
            val paint = Paint()
            val viewport = Rect(Offset.Zero, size)
            onDrawWithContent {
                when (val opacity = motion.alpha()) {
                    0f -> Unit
                    1f -> drawContent()
                    else -> {
                        paint.alpha = opacity
                        drawContext.canvas.withSaveLayer(viewport, paint) { this@onDrawWithContent.drawContent() }
                    }
                }
            }
        }
    }
    val moving by remember(motion) {
        derivedStateOf(structuralEqualityPolicy()) { motion.translationDp() != 0f }
    }
    return interactive
        .then(if (moving) Modifier.clipToBounds() else Modifier)
        .graphicsLayer {
            alpha = motion.alpha()
            translationX = motion.translationDp().dp.toPx()
        }
}

/**
 * Keeps the outgoing drawing visible during a reduced-motion tab change. The live content
 * remains composed just once, and only its own layout participates in input and semantics.
 * Pass a new retention key when the displayed data can no longer be shown.
 */
@Composable
fun Modifier.campusTabViewport(
    motion: CampusTabPaneMotion,
    retentionKey: Any? = Unit,
    bodyTop: () -> Float = { 0f },
): Modifier {
    if (!motion.reduced || retentionKey == null) return this
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    var started by remember(lifecycle) { mutableStateOf(lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            started = lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    if (!started) return this
    val configuration = LocalConfiguration.current
    val graphics = LocalGraphicsContext.current
    val fade = remember(
        graphics, retentionKey, lifecycle, configuration.screenWidthDp,
        configuration.screenHeightDp, configuration.fontScale, LocalLayoutDirection.current,
    ) { CampusTabViewportFade(graphics) }
    DisposableEffect(fade) { onDispose(fade::clear) }
    return drawWithContent { fade.draw(this, motion, bodyTop()) }
}

private class CampusTabViewportFade(private val graphics: GraphicsContext) {
    private class Frame(val layer: GraphicsLayer) {
        var clipTop = 0f
        var alpha = 1f
        var exitAlpha = 1f
    }

    private var current: Frame? = null
    private var currentMotion: CampusTabPaneMotion? = null
    private var viewportWidth = 0f
    private val outgoing = mutableListOf<Frame>()

    fun draw(scope: ContentDrawScope, motion: CampusTabPaneMotion, bodyTop: Float) = with(scope) {
        if (viewportWidth != size.width) clear()
        viewportWidth = size.width
        val live = if (currentMotion === motion) checkNotNull(current) else {
            // Retain the previous composition of layers at its last opacity during a rapid retarget.
            outgoing.forEach { it.exitAlpha = it.alpha }
            current?.let { outgoing.add(it) }
            if (outgoing.size > 4) graphics.releaseGraphicsLayer(outgoing.removeAt(0).layer)
            Frame(graphics.createGraphicsLayer()).also {
                current = it
                currentMotion = motion
            }
        }
        live.clipTop = bodyTop
        live.layer.record { scope.drawContent() }
        drawLayer(live.layer)
        val opacity = 1f - motion.progress.value
        if (opacity > 0f) {
            for (index in outgoing.lastIndex downTo 0) {
                val frame = outgoing[index]
                val visibleTop = maxOf(frame.clipTop, bodyTop)
                frame.alpha = frame.exitAlpha * opacity
                if (visibleTop < size.height) {
                    frame.layer.alpha = frame.alpha
                    clipRect(top = visibleTop) { drawLayer(frame.layer) }
                }
            }
        } else {
            releaseOutgoing()
        }
    }

    fun clear() {
        releaseOutgoing()
        current?.let { graphics.releaseGraphicsLayer(it.layer) }
        current = null
        currentMotion = null
    }

    private fun releaseOutgoing() {
        outgoing.forEach { graphics.releaseGraphicsLayer(it.layer) }
        outgoing.clear()
    }
}

/** The first visible pixel of the changing items, after the persistent headers. */
fun LazyListState.campusTabBodyTop(headerItemCount: Int): Float {
    val viewport = layoutInfo
    val lastHeader = viewport.visibleItemsInfo.firstOrNull { it.index == headerItemCount - 1 }
    if (lastHeader != null) {
        val bottom = lastHeader.offset + lastHeader.size + viewport.mainAxisItemSpacing
        return (bottom - viewport.viewportStartOffset).coerceAtLeast(0).toFloat()
    }
    return if (viewport.visibleItemsInfo.any { it.index >= headerItemCount }) 0f else Float.POSITIVE_INFINITY
}

/** Paints each changing item without changing the lazy list's keys, ordering, or viewport. */
fun LazyListScope.campusTabPaneItems(motion: CampusTabPaneMotion): LazyListScope {
    val list = this
    return object : LazyListScope by list {
        override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
            list.item(key, contentType) { Box(Modifier.campusTabPane(motion)) { content() } }
        }

        override fun items(
            count: Int,
            key: ((Int) -> Any)?,
            contentType: (Int) -> Any?,
            itemContent: @Composable LazyItemScope.(Int) -> Unit,
        ) {
            list.items(count, key, contentType) { index ->
                Box(Modifier.campusTabPane(motion)) { itemContent(index) }
            }
        }
    }
}

/** Use for a local view with presentation-only content and an externally owned selection. */
@Composable
fun <T> CampusTabContent(
    targetState: T,
    index: (T) -> Int,
    input: CampusTabInput,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val motion = rememberCampusTabPaneMotion(index(targetState), input)
    if (motion.reduced) {
        Box(modifier.campusTabViewport(motion).campusTabPane(motion)) {
            key(targetState) { content(targetState) }
        }
    } else {
        AnimatedContent(
            targetState = targetState,
            modifier = modifier,
            transitionSpec = {
                EnterTransition.None togetherWith fadeOut(tween((input.durationMillis * 0.30f).roundToInt())) using null
            },
            label = "Campus tab content",
        ) { value ->
            val paneMotion = remember { motion }
            Box(Modifier.campusTabPane(paneMotion, exiting = value != targetState)) {
                content(value)
            }
        }
    }
}
