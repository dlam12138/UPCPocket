package com.upcpocket.app.ui.components

import android.os.Build
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Stable
class CampusBackTransition internal constructor(
    private val scope: CoroutineScope,
    internal val motionEnabled: Boolean,
    initialEnabled: Boolean = true,
) {
    internal var position by mutableFloatStateOf(0f)
        private set
    internal var direction by mutableFloatStateOf(1f)
        private set
    internal var foregroundAlpha by mutableFloatStateOf(1f)
        private set
    var enabled by mutableStateOf(initialEnabled)
        internal set
    val showPreview: Boolean by derivedStateOf {
        enabled && motionEnabled && (position > 0f || foregroundAlpha < 1f)
    }
    private var generation = 0
    private var job: Job? = null
    private var committed = false

    /** Clears the current frame and starts a new operation cycle. */
    fun interrupt() = interrupt(rebound = false)

    /** Starts a new operation cycle, optionally returning the current frame to rest. */
    fun interrupt(rebound: Boolean) {
        generation++
        val token = generation
        job?.cancel()
        job = null
        committed = false
        if (rebound && enabled && motionEnabled && (position > 0f || foregroundAlpha < 1f)) {
            animate(0f, token, 0f) { direction = 1f }
        } else {
            position = 0f
            direction = 1f
            foregroundAlpha = 1f
        }
    }

    private fun takeControl(): Int {
        generation++
        job?.cancel()
        job = null
        return generation
    }

    private suspend fun commit(token: Int, preview: Boolean, callback: suspend (Boolean) -> Unit) {
        if (generation != token || !enabled || committed) return
        // A subsequent stale gesture must not cancel a callback that has started.
        job = null
        committed = true
        callback(preview)
    }

    private fun animate(target: Float, token: Int, velocity: Float, done: suspend () -> Unit = {}) {
        val initialPosition = position
        val initialAlpha = foregroundAlpha
        val targetAlpha = if (target == 1f) 0f else 1f
        job = scope.launch {
            val fraction = Animatable(0f)
            val distance = kotlin.math.abs(target - initialPosition).coerceAtLeast(0.05f)
            val fractionVelocity = ((if (target > initialPosition) velocity else -velocity) / distance)
                .coerceIn(-4f, 4f)
            fraction.animateTo(
                1f,
                spring(stiffness = 500f, dampingRatio = 1f),
                initialVelocity = fractionVelocity,
            ) {
                if (generation == token) {
                    val amount = value.coerceIn(0f, 1f)
                    position = initialPosition + (target - initialPosition) * amount
                    foregroundAlpha = initialAlpha + (targetAlpha - initialAlpha) * amount
                }
            }
            if (generation == token && enabled) {
                position = target
                foregroundAlpha = targetAlpha
                done()
            }
        }
    }

    internal suspend fun <T> trackEvents(
        events: Flow<T>,
        progress: (T) -> Float,
        edge: (T) -> Int,
        onCommit: suspend (withPreview: Boolean) -> Unit,
    ) = trackCollected(progress, edge, onCommit) { onEvent ->
        events.collect { onEvent(it) }
    }

    suspend fun <T> trackCollected(
        progress: (T) -> Float,
        edge: (T) -> Int,
        onCommit: suspend (withPreview: Boolean) -> Unit,
        collectEvents: suspend ((T) -> Unit) -> Unit,
    ) {
        // Drain older handlers without disturbing an already-entered callback.
        val token = if (committed) generation else takeControl()
        val startedEnabled = enabled && !committed
        var sawEvent = false
        var firstProgress = 0f
        val startPosition = position
        val startDirection = direction
        val startAlpha = foregroundAlpha
        val samples = ArrayDeque<Pair<Long, Float>>()
        fun releaseVelocity(): Float {
            val now = System.nanoTime()
            while (samples.isNotEmpty() && now - samples.first().first > 120_000_000L) samples.removeFirst()
            if (samples.size < 2) return 0f
            val first = samples.first()
            val last = samples.last()
            val seconds = (last.first - first.first) / 1_000_000_000f
            return if (seconds > 0f) ((last.second - first.second) / seconds).coerceIn(-4f, 4f) else 0f
        }
        try {
            collectEvents { event ->
                if (!startedEnabled || generation != token || !enabled || committed || !motionEnabled) return@collectEvents
                val p = progress(event).coerceIn(0f, 1f)
                val targetDirection = edge(event).coerceIn(-1, 1).toFloat()
                if (!sawEvent) {
                    sawEvent = true
                    firstProgress = p
                    if (startPosition == 0f) direction = targetDirection
                }
                val delta = p - firstProgress
                position = if (startPosition > 0f || startAlpha < 1f) {
                    (startPosition + delta * (1f - startPosition)).coerceIn(0f, 1f)
                } else p
                val blend = (kotlin.math.abs(delta) / 0.25f).coerceIn(0f, 1f)
                if (startPosition > 0f || startAlpha < 1f) {
                    direction = startDirection + (targetDirection - startDirection) * blend
                    foregroundAlpha = startAlpha + (1f - startAlpha) * blend
                }
                val now = System.nanoTime()
                samples.addLast(now to position)
                while (samples.isNotEmpty() && now - samples.first().first > 120_000_000L) samples.removeFirst()
            }
            if (!startedEnabled || generation != token || !enabled || committed) return
            if (!sawEvent || !motionEnabled) {
                commit(token, false, onCommit)
            } else {
                animate(1f, token, releaseVelocity()) { commit(token, true, onCommit) }
            }
        } catch (cancelled: CancellationException) {
            if (startedEnabled && generation == token && enabled && sawEvent && !committed) {
                animate(0f, token, releaseVelocity())
            }
            throw cancelled
        }
    }

    fun press(onCommit: suspend (withPreview: Boolean) -> Unit) {
        if (!enabled || committed) return
        val token = takeControl()
        if (motionEnabled && (position > 0f || foregroundAlpha < 1f)) {
            animate(1f, token, 0f) { commit(token, true, onCommit) }
        } else {
            job = scope.launch { commit(token, false, onCommit) }
        }
    }
}

suspend fun <T> CampusBackTransition.track(events: Flow<T>, progress: (T) -> Float, edge: (T) -> Int, onCommit: suspend (withPreview: Boolean) -> Unit) =
    trackEvents(events, progress, edge, onCommit)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun rememberCampusBackTransition(sceneKey: Any?, enabled: Boolean): CampusBackTransition {
    val scope = rememberCoroutineScope()
    val reduced = rememberCampusReducedMotion()
    val ime = WindowInsets.isImeVisible
    val active = enabled && !ime
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    val started = lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false
    val transition = remember(sceneKey, reduced) {
        CampusBackTransition(scope, Build.VERSION.SDK_INT >= 34 && !reduced, active && started)
    }
    SideEffect {
        val effective = active && (lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false)
        if (transition.enabled && !effective) transition.interrupt()
        transition.enabled = effective
    }
    val currentActive by rememberUpdatedState(active)
    DisposableEffect(transition, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                transition.interrupt()
                transition.enabled = false
            }
            if (event == Lifecycle.Event.ON_START) transition.enabled = currentActive
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            transition.interrupt()
            transition.enabled = false
        }
    }
    return transition
}

internal data class BackGeometry(val scale: Float, val translation: Float)
internal data class BackSafeArea(val left: Float, val top: Float, val right: Float, val bottom: Float)

internal fun backSafeArea(width: Float, height: Float, left: Float, top: Float, right: Float, bottom: Float): BackSafeArea {
    val safeLeft = left.coerceIn(0f, width.coerceAtLeast(0f))
    val safeTop = top.coerceIn(0f, height.coerceAtLeast(0f))
    return BackSafeArea(
        safeLeft,
        safeTop,
        (width - right.coerceAtLeast(0f)).coerceIn(safeLeft, width.coerceAtLeast(0f)),
        (height - bottom.coerceAtLeast(0f)).coerceIn(safeTop, height.coerceAtLeast(0f)),
    )
}
internal fun backGeometry(progress: Float, direction: Float, width: Float, wide: Boolean, left: Float, right: Float): BackGeometry {
    val p = progress.coerceIn(0f, 1f)
    val scale = 1f - (if (wide) 0.10f else 0.16f) * p
    val room = ((width * (1f - scale) / 2f) - if (direction >= 0) right else left).coerceAtLeast(0f)
    return BackGeometry(scale, direction * room)
}

@Composable
fun Modifier.campusBackForeground(transition: CampusBackTransition, wide: Boolean, insets: WindowInsets? = null): Modifier {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val left = insets?.getLeft(density, layoutDirection)?.toFloat() ?: 0f
    val right = insets?.getRight(density, layoutDirection)?.toFloat() ?: 0f
    val top = insets?.getTop(density)?.toFloat() ?: 0f
    val bottom = insets?.getBottom(density)?.toFloat() ?: 0f
    var previousSize by remember(transition) { mutableStateOf<androidx.compose.ui.unit.IntSize?>(null) }
    return onSizeChanged { currentSize ->
        val oldSize = previousSize
        if (oldSize != null && oldSize != currentSize) transition.interrupt()
        previousSize = currentSize
    }.drawWithContent {
        if (insets != null && transition.showPreview) {
            val safe = backSafeArea(size.width, size.height, left, top, right, bottom)
            clipRect(safe.left, safe.top, safe.right, safe.bottom) { this@drawWithContent.drawContent() }
        } else drawContent()
    }.graphicsLayer {
        val safe = backSafeArea(size.width, size.height, left, top, right, bottom)
        val geometry = backGeometry(
            if (transition.showPreview) transition.position else 0f,
            transition.direction,
            size.width,
            wide,
            safe.left,
            size.width - safe.right,
        )
        alpha = if (transition.showPreview) transition.foregroundAlpha else 1f
        scaleX = geometry.scale
        scaleY = geometry.scale
        translationX = geometry.translation
    }
}

@Composable
fun CampusBackPreview(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.windowExitGuard(true)) { content() }
}

@Stable
class CampusBackFocus {
    internal var pending by mutableStateOf<Any?>(null)
    fun request(key: Any) { pending = key }
    fun clear() { pending = null }
}

@Composable fun rememberCampusBackFocus(): CampusBackFocus = remember { CampusBackFocus() }

@Composable
fun Modifier.campusBackFocus(focus: CampusBackFocus, key: Any, enabled: Boolean = true): Modifier {
    val requester = remember { FocusRequester() }
    var laidOut by remember { mutableStateOf(false) }
    LaunchedEffect(focus.pending, key, enabled, laidOut) {
        if (enabled && laidOut && focus.pending == key) {
            if (requester.requestFocus()) focus.clear()
        }
    }
    return focusRequester(requester).onGloballyPositioned { laidOut = true }
}

/** Coordinates focus tracking when drilling from a hub screen into a detail route. */
data class CampusFocusNavigation(
    val returnFocus: CampusBackFocus,
    val openFrom: (focusKey: String, go: () -> Unit) -> Unit,
)

val LocalCampusFocusNavigation = staticCompositionLocalOf<CampusFocusNavigation?> { null }

/** Requests focus on the destination heading once it becomes active and visible. */
@Composable
fun Modifier.campusTitleFocus(active: Boolean = true): Modifier {
    val requester = remember { FocusRequester() }
    var requested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active && !requested) requested = requester.requestFocus()
    }
    return focusRequester(requester).focusable(enabled = active)
}

internal fun campusBackSeekFraction(position: Float): Float {
    val desired = position.coerceIn(0f, 1f)
    var low = 0f
    var high = 1f
    repeat(20) {
        val middle = (low + high) / 2f
        if (CampusMotion.EaseDrawer.transform(middle) < desired) low = middle else high = middle
    }
    return (low + high) / 2f
}

/** Drives local AnimatedContent from the same predictive-back fraction as its host. */
@Composable
fun <S> rememberCampusStepTransition(
    current: S,
    previous: S?,
    back: CampusBackTransition,
    seekBack: Boolean,
    motionEnabled: Boolean,
): Transition<S> {
    val state = remember { SeekableTransitionState(current) }
    val transition = rememberTransition(state, label = "Campus step")
    val currentValue = rememberUpdatedState(current)
    val previousValue = rememberUpdatedState(previous)
    val seekingEnabled = rememberUpdatedState(seekBack && motionEnabled)
    val motion = rememberUpdatedState(motionEnabled)
    LaunchedEffect(state, back) {
        var wasSeeking = false
        snapshotFlow {
            val preview = seekingEnabled.value && back.showPreview && previousValue.value != null
            CampusStepInput(
                current = currentValue.value,
                previous = previousValue.value,
                preview = preview,
                fraction = if (preview) back.position else 0f,
                motion = motion.value,
            )
        }.collectLatest { input ->
            if (input.preview && input.previous != null) {
                wasSeeking = true
                state.seekTo(fraction = campusBackSeekFraction(input.fraction), targetState = input.previous)
            } else {
                val finishSeeking = wasSeeking
                wasSeeking = false
                if (finishSeeking || !input.motion || state.targetState == input.current) {
                    if (state.currentState != input.current || state.targetState != input.current || state.fraction != 0f) {
                        state.snapTo(input.current)
                    }
                } else if (state.currentState != input.current || state.targetState != input.current) {
                    state.animateTo(input.current)
                }
            }
        }
    }
    return transition
}

private data class CampusStepInput<S>(
    val current: S,
    val previous: S?,
    val preview: Boolean,
    val fraction: Float,
    val motion: Boolean,
)

/** Unified GPU-light native slide + light parallax + fade transitions for secondary screens. */
fun campusSlideEnterTransition(slideSign: Int = 1): EnterTransition =
    fadeIn(
        animationSpec = tween(
            durationMillis = CampusMotion.TRANSITION_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
    ) + slideInHorizontally(
        animationSpec = tween(
            durationMillis = CampusMotion.TRANSITION_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
        initialOffsetX = { width -> slideSign * (width / 5) },
    )

fun campusSlideExitTransition(slideSign: Int = 1): ExitTransition =
    fadeOut(
        animationSpec = tween(
            durationMillis = CampusMotion.EXIT_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
    ) + slideOutHorizontally(
        animationSpec = tween(
            durationMillis = CampusMotion.TRANSITION_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
        targetOffsetX = { width -> -slideSign * (width / 12) },
    )

fun campusSlidePopEnterTransition(slideSign: Int = 1): EnterTransition =
    fadeIn(
        animationSpec = tween(
            durationMillis = CampusMotion.TRANSITION_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
    ) + slideInHorizontally(
        animationSpec = tween(
            durationMillis = CampusMotion.TRANSITION_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
        initialOffsetX = { width -> -slideSign * (width / 12) },
    )

fun campusSlidePopExitTransition(slideSign: Int = 1): ExitTransition =
    fadeOut(
        animationSpec = tween(
            durationMillis = CampusMotion.EXIT_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
    ) + slideOutHorizontally(
        animationSpec = tween(
            durationMillis = CampusMotion.TRANSITION_MS,
            easing = CampusMotion.EaseOutStrong,
        ),
        targetOffsetX = { width -> slideSign * (width / 5) },
    )
