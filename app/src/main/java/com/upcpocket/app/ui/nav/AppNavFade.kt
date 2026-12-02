package com.upcpocket.app.ui.nav

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.IntSize
import com.upcpocket.app.ui.components.CampusMotion
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val LocalSceneDrawn = staticCompositionLocalOf<((Any?) -> Unit)?> { null }

@Composable
internal fun Modifier.appNavScene(scene: Any?): Modifier {
    val report = LocalSceneDrawn.current ?: return this
    return drawWithContent {
        report(scene)
        drawContent()
    }
}

@Composable
internal fun AppNavScene(scene: Any?, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().appNavScene(scene)) { content() }
}

/** A destination explicitly reports its draw before its frame can replace a retained one. */
@Composable
internal fun AppNavFade(
    scene: Any?,
    retainScene: Boolean,
    enabled: Boolean,
    securityKey: Any?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    var size by remember { mutableStateOf(IntSize.Zero) }
    var previousScene by remember { mutableStateOf(scene) }
    var previousRetain by remember { mutableStateOf(retainScene) }
    var previousBoundary by remember { mutableStateOf(securityKey to size) }
    val incomingAlpha = remember { Animatable(1f) }
    LaunchedEffect(scene, retainScene, securityKey, size, enabled) {
        val boundary = securityKey to size
        val canRetainBoth = previousRetain && retainScene
        val shouldFadeIn = enabled && previousScene != null && scene != null && previousScene != scene &&
            previousBoundary == boundary && !canRetainBoth
        previousScene = scene
        previousRetain = retainScene
        previousBoundary = boundary
        if (shouldFadeIn) {
            incomingAlpha.snapTo(0f)
            CampusMotion.animateReducedAlphaTo(incomingAlpha, 1f)
        } else {
            incomingAlpha.snapTo(1f)
        }
    }
    val frames = if (enabled && retainScene) {
        val graphics = LocalGraphicsContext.current
        key(size, securityKey, graphics) {
            val first = rememberGraphicsLayer()
            val second = rememberGraphicsLayer()
            remember(first, second, graphics) { NavFrames(first, second, graphics) }
        }
    } else null
    val outgoingAlpha = remember(frames) { Animatable(0f) }
    DisposableEffect(frames) {
        onDispose { frames?.dispose() }
    }
    val report: ((Any?) -> Unit)? = if (frames == null) null else { drawn ->
        if (drawn == scene) frames.destinationDrawn = true
    }
    val retain = if (frames == null) Modifier else Modifier.drawWithContent {
            val secure = activity?.window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE) != 0
            if (secure) {
                frames.clear(this)
                drawContent()
                return@drawWithContent
            }
            // Observe the animation on the frame that starts it as well as subsequent frames.
            var opacity = outgoingAlpha.value
            if (frames.awaitingFirstFrame) opacity = 1f
            val current = frames.current
            if (current == null || frames.scene != scene) {
                val next = frames.pending ?: frames.acquire().also { frames.pending = it }
                frames.destinationDrawn = false
                next.record { this@drawWithContent.drawContent() }
                if (frames.destinationDrawn) {
                    frames.job?.cancel()
                    frames.outgoing = if (current == null) null else frames.captureLastDraw(this, current, next)
                    frames.current = next
                    frames.scene = scene
                    frames.pending = null
                    if (frames.outgoing != null) {
                        opacity = 1f
                        frames.awaitingFirstFrame = true
                        frames.job = scope.launch {
                            outgoingAlpha.snapTo(1f)
                            frames.awaitingFirstFrame = false
                            CampusMotion.animateReducedAlphaTo(outgoingAlpha, 0f)
                        }
                    }
                } else {
                    if (current == null) {
                        drawLayer(next)
                        return@drawWithContent
                    }
                }
            } else {
                current.record { this@drawWithContent.drawContent() }
            }

            drawLayer(checkNotNull(frames.current))
            val outgoing = frames.outgoing
            if (outgoing != null && opacity > 0f) {
                outgoing.alpha = opacity
                drawLayer(outgoing)
                frames.lastDrawnAlpha = opacity
            } else if (outgoing != null) {
                frames.outgoing = null
                frames.releaseUnused(this, frames.current, frames.pending)
            }
    }
    val incoming = if (enabled) Modifier.graphicsLayer { alpha = incomingAlpha.value } else Modifier
    CompositionLocalProvider(LocalSceneDrawn provides report) {
        Box(modifier.onSizeChanged { size = it }.then(incoming).then(retain)) { content() }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.findActivity()
    else -> null
}

private class NavFrames(
    private val first: GraphicsLayer,
    private val second: GraphicsLayer,
    private val graphics: GraphicsContext,
) {
    private val captured = linkedSetOf<GraphicsLayer>()
    var scene: Any? = null
    var current: GraphicsLayer? = null
    var pending: GraphicsLayer? = null
    var outgoing: GraphicsLayer? = null
    var destinationDrawn = false
    var awaitingFirstFrame = false
    var lastDrawnAlpha = 0f
    var job: Job? = null

    fun acquire(): GraphicsLayer = when {
        first !in captured -> first
        second !in captured -> second
        else -> graphics.createGraphicsLayer()
    }.also {
        it.alpha = 1f
        captured.add(it)
    }

    fun captureLastDraw(scope: DrawScope, current: GraphicsLayer, next: GraphicsLayer): GraphicsLayer {
        val prior = outgoing
        if (prior == null || lastDrawnAlpha == 0f) {
            releaseUnused(scope, current, next)
            return current
        }
        // Both children remain in use until this composite leaves the screen. Re-recording any
        // child in the meantime would change the previous frame during an interrupted transition.
        return acquire().apply {
            prior.alpha = lastDrawnAlpha
            record(scope, scope.layoutDirection, current.size) {
                drawLayer(current)
                drawLayer(prior)
            }
        }
    }

    fun releaseUnused(scope: DrawScope, firstKept: GraphicsLayer?, secondKept: GraphicsLayer?) {
        // The newest composites refer to older layers. Drop references in that order.
        for (layer in captured.toList().asReversed()) {
            if (layer == firstKept || layer == secondKept) continue
            layer.record(scope, scope.layoutDirection, layer.size) { }
            if (layer != first && layer != second) graphics.releaseGraphicsLayer(layer)
            captured.remove(layer)
        }
    }

    fun clear(scope: DrawScope) {
        job?.cancel()
        releaseUnused(scope, null, null)
        current = null
        pending = null
        outgoing = null
        awaitingFirstFrame = false
    }

    fun dispose() {
        job?.cancel()
        for (layer in captured.toList().asReversed()) {
            if (layer != first && layer != second) graphics.releaseGraphicsLayer(layer)
        }
        captured.clear()
    }
}

internal fun swipeTarget(page: Int, count: Int, delta: Float, threshold: Float, rtl: Boolean): Int {
    if (abs(delta) < threshold) return page
    val direction = if ((delta < 0f) != rtl) 1 else -1
    return (page + direction).coerceIn(0, count - 1)
}

@Composable
internal fun Modifier.reducedPagerGesture(
    enabled: Boolean,
    page: () -> Int,
    count: Int,
    rtl: Boolean,
    onSelect: (Int) -> Unit,
): Modifier {
    val currentPage by rememberUpdatedState(page)
    val currentOnSelect by rememberUpdatedState(onSelect)
    return if (!enabled) this else pointerInput(count, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var delta = 0f
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                delta += over
                change.consume()
            }
            if (start != null) {
                val completed = horizontalDrag(start.id) { change ->
                    delta += change.positionChange().x
                    change.consume()
                }
                if (completed) {
                    val current = currentPage()
                    val target = swipeTarget(current, count, delta, viewConfiguration.touchSlop, rtl)
                    if (target != current) currentOnSelect(target)
                }
            }
        }
    }
}

@Composable
internal fun rememberReducedSlotAlphas(selected: Int, count: Int): List<Animatable<Float, AnimationVector1D>> {
    val alphas = remember(count) { List(count) { Animatable(if (it == selected) 1f else 0f) } }
    alphas.forEachIndexed { index, alpha ->
        LaunchedEffect(selected, alpha) { CampusMotion.animateReducedAlphaTo(alpha, if (index == selected) 1f else 0f) }
    }
    return alphas
}
