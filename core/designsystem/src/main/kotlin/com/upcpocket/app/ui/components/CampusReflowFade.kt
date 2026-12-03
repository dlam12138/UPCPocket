package com.upcpocket.app.ui.components

import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner

/** Fades a retained drawing on structural changes without retaining the old composition. */
@Composable
fun Modifier.campusReducedReflowFade(changeKey: Any?, resetKey: Any? = Unit): Modifier {
    if (!rememberCampusReducedMotion()) return this
    val view = LocalView.current
    val lifecycle = view.findViewTreeLifecycleOwner()?.lifecycle
    var started by remember(lifecycle) { mutableStateOf(lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            started = lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    if (!started) return this
    val graphics = LocalGraphicsContext.current
    val configuration = LocalConfiguration.current
    val transitionToken = remember(changeKey) { Any() }
    val frame = remember(graphics, lifecycle, resetKey, configuration.screenWidthDp,
        configuration.screenHeightDp, configuration.fontScale, LocalLayoutDirection.current) {
        ReflowFrames(graphics, transitionToken)
    }
    val progress = remember(frame) { Animatable(1f) }
    DisposableEffect(frame) { onDispose(frame::clear) }
    LaunchedEffect(frame, transitionToken) {
        if (!frame.isAnimationStarted(transitionToken)) {
            progress.snapTo(0f)
            frame.markAnimationStarted(transitionToken)
            CampusMotion.animateReducedAlphaTo(progress, 1f)
        }
    }
    return onPreviewKeyEvent { event ->
        val activation = event.key == Key.Enter || event.key == Key.NumPadEnter ||
            event.key == Key.Spacebar || event.key == Key.DirectionCenter
        val typing = view.context.getSystemService(InputMethodManager::class.java)?.isAcceptingText == true
        activation && !typing && frame.oldFrameDominates(transitionToken, progress.value)
    }.pointerInput(frame, transitionToken) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val blockClick = frame.oldFrameDominates(transitionToken, progress.value)
            var moved = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                if (!change.pressed) {
                    if (!moved && (blockClick || frame.oldFrameDominates(transitionToken, progress.value))) change.consume()
                    break
                }
            }
        }
    }.drawWithContent { frame.draw(this, transitionToken, progress.value) }
}

private class ReflowFrames(private val graphics: GraphicsContext, initialToken: Any) {
    private class Frame(val layer: GraphicsLayer) {
        var alpha = 1f
        var exitAlpha = 1f
    }

    private var animationToken: Any = initialToken
    private var drawnToken: Any = initialToken
    private var lastSize: Size? = null
    private var current: Frame? = null
    private val outgoing = mutableListOf<Frame>()

    fun isAnimationStarted(token: Any): Boolean = animationToken === token

    fun markAnimationStarted(token: Any) { animationToken = token }

    fun oldFrameDominates(token: Any, progress: Float): Boolean {
        val hasOld = if (drawnToken !== token) current != null || outgoing.isNotEmpty() else outgoing.isNotEmpty()
        return hasOld && (!isAnimationStarted(token) || progress < 0.5f)
    }

    fun draw(scope: ContentDrawScope, token: Any, progress: Float) = with(scope) {
        val previousSize = lastSize
        if (previousSize != null &&
            (previousSize.width != size.width || (previousSize.height != size.height && drawnToken === token))) clear()
        lastSize = size
        if (drawnToken !== token) {
            outgoing.forEach { it.exitAlpha = it.alpha }
            current?.let { it.exitAlpha = it.alpha; outgoing.add(it) }
            if (outgoing.size > 4) graphics.releaseGraphicsLayer(outgoing.removeAt(0).layer)
            current = null
            drawnToken = token
        }
        val live = current ?: Frame(graphics.createGraphicsLayer()).also { current = it }
        live.layer.record { scope.drawContent() }
        val p = if (outgoing.isEmpty()) 1f else if (isAnimationStarted(token)) progress.coerceIn(0f, 1f) else 0f
        clipRect {
            outgoing.forEach { old ->
                old.alpha = old.exitAlpha * (1f - p)
                old.layer.alpha = old.alpha
                drawLayer(old.layer)
            }
            live.alpha = p
            live.layer.alpha = p
            drawLayer(live.layer)
        }
        if (p >= 1f) releaseOutgoing()
    }

    fun clear() {
        releaseOutgoing()
        current?.let { graphics.releaseGraphicsLayer(it.layer) }
        current = null
        lastSize = null
    }

    private fun releaseOutgoing() {
        outgoing.forEach { graphics.releaseGraphicsLayer(it.layer) }
        outgoing.clear()
    }
}
