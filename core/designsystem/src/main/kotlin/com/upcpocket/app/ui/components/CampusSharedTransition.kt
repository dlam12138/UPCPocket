package com.upcpocket.app.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.focusable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.State
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrain
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlinx.coroutines.flow.collectLatest

/** Identifies one navigation operation, including the specific originating entry. */
data class CampusSharedKey(val origin: String, val itemId: String, val destinationEntryId: String)

object CampusSharedMotion {
    fun durationMillis(wide: Boolean): Int = if (wide) 320 else 480
}

class CampusSharedOrigins internal constructor() {
    private val visible = mutableStateMapOf<Any, String>()
    fun isVisible(id: String): Boolean = visible.values.any { it == id }
    internal fun update(token: Any, id: String, shown: Boolean) {
        if (shown) visible[token] = id else visible.remove(token)
    }
    internal fun remove(token: Any) { visible.remove(token) }
}

@Composable fun rememberCampusSharedOrigins(): CampusSharedOrigins = remember { CampusSharedOrigins() }
val LocalCampusSharedOrigins = staticCompositionLocalOf<CampusSharedOrigins?> { null }

@Composable
fun Modifier.campusSharedOrigin(sourceId: String, active: Boolean): Modifier {
    val origins = LocalCampusSharedOrigins.current ?: return this
    val token = remember(origins, sourceId) { Any() }
    val view = LocalView.current
    DisposableEffect(origins, token) { onDispose { origins.remove(token) } }
    if (!active) {
        androidx.compose.runtime.SideEffect { origins.remove(token) }
    }
    return onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInWindow()
        origins.update(token, sourceId, active && coordinates.isAttached &&
            bounds.width > 0f && bounds.height > 0f && bounds.left >= 0f && bounds.top >= 0f &&
            bounds.right <= view.width && bounds.bottom <= view.height)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private data class SharedScene(
    val scope: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    val pair: CampusSharedKey,
    val destination: Boolean,
    val duration: Int,
    val surface: SharedTransitionScope.SharedContentState,
    val progress: State<Float>,
    val matches: CampusSharedMatches,
)

@OptIn(ExperimentalSharedTransitionApi::class)
private class CampusSharedMatches {
    private val endpoints = mutableStateMapOf<Any, Pair<CampusSharedKey, SharedTransitionScope.SharedContentState>>()
    fun add(token: Any, key: CampusSharedKey, state: SharedTransitionScope.SharedContentState) { endpoints[token] = key to state }
    fun remove(token: Any) { endpoints.remove(token) }
    fun isMatched(key: CampusSharedKey): Boolean = endpoints.values.any { it.first == key && it.second.isMatchFound }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalSharedScene = staticCompositionLocalOf<SharedScene?> { null }
private val LocalSharedLayoutSize = staticCompositionLocalOf<State<IntSize>?> { null }
@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalSharedMatches = staticCompositionLocalOf<CampusSharedMatches?> { null }
private data class CampusSharedEnvironment(val size: IntSize, val density: Float, val fontScale: Float, val direction: LayoutDirection)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun CampusSharedLayout(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val size = remember { mutableStateOf(IntSize.Zero) }
    val matches = remember { CampusSharedMatches() }
    SharedTransitionLayout(modifier.clipToBounds().onSizeChanged { size.value = it }) {
        CompositionLocalProvider(LocalSharedScope provides this, LocalSharedLayoutSize provides size, LocalSharedMatches provides matches, content = content)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun CampusSharedScene(pair: CampusSharedKey?, visibility: AnimatedVisibilityScope?, destination: Boolean, content: @Composable () -> Unit) {
    val scope = LocalSharedScope.current
    val matches = LocalSharedMatches.current
    val configurationWidth = LocalConfiguration.current.screenWidthDp
    val reduced = rememberCampusReducedMotion()
    val size = LocalSharedLayoutSize.current?.value ?: IntSize.Zero
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val wide = if (size.width > 0) with(density) { size.width.toDp().value >= 600f } else configurationWidth >= 600
    val environment = CampusSharedEnvironment(size, density.density, density.fontScale, direction)
    val initialEnvironment = remember(pair) { mutableStateOf<CampusSharedEnvironment?>(null) }
    val invalidated = remember(pair) { mutableStateOf(false) }
    val changed = initialEnvironment.value != null && environment != initialEnvironment.value
    SideEffect {
        if (initialEnvironment.value == null && size != IntSize.Zero) initialEnvironment.value = environment
        if (changed) invalidated.value = true
    }
    val scene = if (pair != null && scope != null && visibility != null && matches != null &&
        !reduced && !changed && !invalidated.value
    ) {
        val duration = CampusSharedMotion.durationMillis(wide)
        val surface = with(scope) { rememberSharedContentState(pair to "surface") }
        val progress = visibility.transition.animateFloat(
            transitionSpec = {
                tween(
                    if (matches.isMatched(pair)) duration else CampusMotion.REDUCED_FADE_MS,
                    easing = CampusMotion.EaseDrawer,
                )
            },
            label = "Campus shared scene lifetime",
        ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
        SharedScene(scope, visibility, pair, destination, duration, surface, progress, matches)
    } else null
    CompositionLocalProvider(LocalSharedScene provides scene, content = content)
}

@OptIn(ExperimentalSharedTransitionApi::class)
private fun SharedScene.matches(sourceId: String?): Boolean =
    if (destination) sourceId == null else sourceId == pair.itemId

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.campusSharedSurface(sourceId: String? = null): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (!scene.matches(sourceId)) return this
    val token = remember(scene.surface) { Any() }
    DisposableEffect(scene.matches, scene.pair, scene.surface, token) {
        scene.matches.add(token, scene.pair, scene.surface)
        onDispose { scene.matches.remove(token) }
    }
    val shape = MaterialTheme.shapes.large
    val background = MaterialTheme.colorScheme.surface.copy(alpha = 1f)
    val clip = remember(scene, shape) { CampusSharedClip(scene, shape) }
    return with(scene.scope) {
        sharedBounds(
            sharedContentState = scene.surface,
            animatedVisibilityScope = scene.visibility,
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            boundsTransform = BoundsTransform { _, _ -> tween(scene.duration, easing = CampusMotion.EaseDrawer) },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillBounds),
            placeholderSize = SharedTransitionScope.PlaceholderSize.ContentSize,
            clipInOverlayDuringTransition = clip,
            zIndexInOverlay = if (scene.visibility.transition.targetState == EnterExitState.Visible) 1f else 0f,
        ).graphicsLayer {
            if (scene.matches.isMatched(scene.pair) && scene.scope.isTransitionActive &&
                scene.visibility.transition.targetState == EnterExitState.Visible) {
                alpha = campusSharedEnterAlpha(scene.progress.value)
            }
        }.drawWithContent {
            if (scene.matches.isMatched(scene.pair) && scene.scope.isTransitionActive &&
                scene.visibility.transition.targetState != EnterExitState.Visible) drawRect(background)
            drawContent()
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.campusSharedTitle(text: String, sourceId: String? = null): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (!scene.matches(sourceId)) return this
    return with(scene.scope) {
        val title = rememberSharedContentState(Triple(scene.pair, "title", text))
        val measurement = remember(title) { CampusTitleMeasurement() }
        sharedElement(
            sharedContentState = title,
            animatedVisibilityScope = scene.visibility,
            boundsTransform = BoundsTransform { _, _ -> tween(scene.duration, easing = CampusMotion.EaseDrawer) },
            zIndexInOverlay = 2f,
        ).layout { measurable, constraints ->
            if (isLookingAhead) {
                measurement.constraints = constraints
                val child = measurable.measure(constraints)
                measurement.size = IntSize(child.width, child.height)
                layout(child.width, child.height) { child.placeRelative(0, 0) }
            } else if (!title.isMatchFound || measurement.constraints == null) {
                val child = measurable.measure(constraints)
                layout(child.width, child.height) { child.placeRelative(0, 0) }
            } else {
                val child = measurable.measure(measurement.constraints!!)
                val target = constraints.constrain(measurement.size)
                val scale = campusSharedTitleScale(child.width, child.height, target.width, target.height)
                val baselines = buildMap<AlignmentLine, Int> {
                    val first = child[FirstBaseline]
                    val last = child[LastBaseline]
                    if (first != AlignmentLine.Unspecified) put(FirstBaseline, (first * scale).roundToInt())
                    if (last != AlignmentLine.Unspecified) put(LastBaseline, (last * scale).roundToInt())
                }
                layout(target.width, target.height, baselines) {
                    val x = if (layoutDirection == LayoutDirection.Rtl) target.width - (child.width * scale).roundToInt() else 0
                    child.placeWithLayer(x, 0) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            }
        }.graphicsLayer {
            if (scene.matches.isMatched(scene.pair) && scene.scope.isTransitionActive && !title.isMatchFound) {
                val progress = scene.progress.value
                alpha = if (scene.visibility.transition.targetState == EnterExitState.Visible)
                    campusSharedEnterAlpha(progress) else campusSharedExitAlpha(progress)
            }
        }
    }
}

private class CampusTitleMeasurement {
    var constraints: Constraints? = null
    var size: IntSize = IntSize.Zero
}

internal fun campusSharedTitleScale(width: Int, height: Int, targetWidth: Int, targetHeight: Int): Float =
    if (width <= 0 || height <= 0) 1f else min(targetWidth.toFloat() / width, targetHeight.toFloat() / height)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.campusSharedContent(sourceId: String? = null): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (!scene.matches(sourceId)) return this
    return graphicsLayer {
        this.alpha = if (scene.matches.isMatched(scene.pair) && scene.scope.isTransitionActive) {
            val alpha = scene.progress.value
            if (scene.visibility.transition.targetState == EnterExitState.Visible)
                campusSharedEnterAlpha(alpha) else campusSharedExitAlpha(alpha)
        } else 1f
    }
}

internal fun campusSharedEnterAlpha(progress: Float): Float = ((progress - .5f) / .5f).coerceIn(0f, 1f)
internal fun campusSharedExitAlpha(progress: Float): Float = ((progress - .7f) / .3f).coerceIn(0f, 1f)
internal fun campusSharedSeekFraction(position: Float): Float {
    val desired = position.coerceIn(0f, 1f)
    var low = 0f
    var high = 1f
    repeat(20) {
        val middle = (low + high) / 2f
        if (CampusMotion.EaseDrawer.transform(middle) < desired) low = middle else high = middle
    }
    return (low + high) / 2f
}

@OptIn(ExperimentalSharedTransitionApi::class)
private class CampusSharedClip(
    private val scene: SharedScene,
    private val shape: androidx.compose.ui.graphics.Shape,
) : SharedTransitionScope.OverlayClip {
    private val path = Path()
    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        val outline = shape.createOutline(bounds.size, layoutDirection, density)
        val rounded = (outline as? Outline.Rounded)?.roundRect
        val factor = if (scene.destination) 1f - scene.progress.value else scene.progress.value
        fun scaled(radius: CornerRadius) = CornerRadius(radius.x * factor, radius.y * factor)
        path.reset()
        if (rounded == null) path.addRect(bounds) else path.addRoundRect(RoundRect(
            rect = bounds,
            topLeft = scaled(rounded.topLeftCornerRadius),
            topRight = scaled(rounded.topRightCornerRadius),
            bottomRight = scaled(rounded.bottomRightCornerRadius),
            bottomLeft = scaled(rounded.bottomLeftCornerRadius),
        ))
        return path
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.campusSharedTitleFocus(active: Boolean = true): Modifier {
    val scene = LocalSharedScene.current
    val requester = remember { FocusRequester() }
    var requested by rememberSaveable { mutableStateOf(false) }
    val visible = active && (scene == null ||
        (scene.destination && scene.visibility.transition.targetState == EnterExitState.Visible))
    LaunchedEffect(visible) {
        if (visible && !requested) requested = requester.requestFocus()
    }
    return focusRequester(requester).focusable(enabled = visible)
}

/** Drives local AnimatedContent from the same predictive-back fraction as its host. */
@Composable
fun <S> rememberCampusSharedStepTransition(
    current: S,
    previous: S?,
    back: CampusBackTransition,
    seekBack: Boolean,
    motionEnabled: Boolean,
): androidx.compose.animation.core.Transition<S> {
    val state = remember { androidx.compose.animation.core.SeekableTransitionState(current) }
    val transition = androidx.compose.animation.core.rememberTransition(state, label = "Campus shared step")
    val currentValue = rememberUpdatedState(current)
    val previousValue = rememberUpdatedState(previous)
    val seekingEnabled = rememberUpdatedState(seekBack && motionEnabled)
    val motion = rememberUpdatedState(motionEnabled)
    LaunchedEffect(state, back) {
        var wasSeeking = false
        androidx.compose.runtime.snapshotFlow {
            val preview = seekingEnabled.value && back.showPreview && previousValue.value != null
            CampusStepInput(currentValue.value, previousValue.value, preview,
                if (preview) back.position else 0f, motion.value)
        }.collectLatest { input ->
            if (input.preview && input.previous != null) {
                wasSeeking = true
                state.seekTo(fraction = campusSharedSeekFraction(input.fraction), targetState = input.previous)
            } else {
                val finishSeeking = wasSeeking
                wasSeeking = false
                if (finishSeeking || !input.motion || state.targetState == input.current) {
                    if (state.currentState != input.current || state.targetState != input.current || state.fraction != 0f)
                        state.snapTo(input.current)
                } else if (state.currentState != input.current || state.targetState != input.current) {
                    state.animateTo(input.current)
                }
            }
        }
    }
    return transition
}

private data class CampusStepInput<S>(val current: S, val previous: S?, val preview: Boolean, val fraction: Float, val motion: Boolean)
