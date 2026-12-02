package com.upcpocket.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Reads the live Compose duration scale, including changes while the UI is mounted. */
@Composable
fun rememberCampusReducedMotion(): Boolean =
    rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f

/** Retains the last payload only for a reduced-motion exit. */
@Composable
fun <T : Any> CampusRetainedWindow(value: T?, content: @Composable (T, Boolean) -> Unit) {
    val reduced = rememberCampusReducedMotion()
    var retained by remember { mutableStateOf(if (reduced) value else null) }
    val exiting = reduced && value == null && retained != null
    if (exiting) {
        val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) retained = null
            }
            lifecycle?.addObserver(observer)
            if (lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == false) retained = null
            onDispose { lifecycle?.removeObserver(observer) }
        }
    }
    val lifetime = remember { Animatable(1f) }
    SideEffect {
        if (!reduced || value != null) retained = if (reduced) value else null
    }
    LaunchedEffect(exiting) {
        if (exiting) {
            CampusMotion.animateReducedAlphaTo(lifetime, 0f)
            withFrameNanos { }
            retained = null
        } else {
            lifetime.snapTo(1f)
        }
    }
    val displayed = value ?: if (reduced) retained else null
    if (displayed != null) content(displayed, value != null)
}

/** Crossfades local content without spatial motion when system animations are disabled. */
@Composable
fun <T> CampusReducedCrossfade(
    targetState: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val reduced = rememberCampusReducedMotion()
    if (!reduced) {
        Crossfade(targetState = targetState, modifier = modifier, label = "Campus crossfade", content = content)
        return
    }
    val entries = remember { mutableStateListOf(CrossfadeEntry(targetState, 1f)) }
    LaunchedEffect(targetState) {
        if (entries.none { it.value == targetState }) entries.add(CrossfadeEntry(targetState, 0f))
        coroutineScope {
            entries.toList().forEach { entry ->
                launch { CampusMotion.animateReducedAlphaTo(entry.alpha, if (entry.value == targetState) 1f else 0f) }
            }
        }
        entries.removeAll { it.value != targetState }
    }
    Box(modifier) {
        entries.forEach { entry ->
            key(entry.value) {
                val exiting = entry.value != targetState
                Box(
                    Modifier.zIndex(if (exiting) 0f else 1f)
                        .graphicsLayer { alpha = entry.alpha.value }
                        .windowExitGuard(exiting),
                ) { content(entry.value) }
            }
        }
    }
}

/** Keeps the outgoing content drawable while removing its input and accessibility targets. */
internal fun Modifier.windowExitGuard(exiting: Boolean): Modifier {
    if (!exiting) return this
    return focusProperties { canFocus = false }
        .onPreviewKeyEvent { true }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
        .clearAndSetSemantics { hideFromAccessibility() }
}

private class CrossfadeEntry<T>(val value: T, initialAlpha: Float) {
    val alpha = Animatable(initialAlpha)
}
