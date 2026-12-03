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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.State
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import androidx.compose.ui.layout.LayoutCoordinates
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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.abs
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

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

data class CampusSummaryNavigation(
    val returnFocus: CampusBackFocus,
    val openFrom: (String, String, () -> Unit) -> Unit,
)

val LocalCampusSummaryNavigation = staticCompositionLocalOf<CampusSummaryNavigation?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun currentCampusSummarySourceId(): String? {
    val scene = LocalSharedScene.current ?: return null
    return scene.pair.itemId.takeIf { it in setOf("home:metric:balance", "home:metric:monthly_expense", "focus:timer-ring") }
}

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
    val plotSources = mutableStateMapOf<CampusSharedKey, SummaryPlot>()
    val plotTargets = mutableStateMapOf<CampusSharedKey, SummaryPlot>()
    val plotStates = mutableStateMapOf<Any, Pair<CampusSharedKey, SharedTransitionScope.SharedContentState>>()
    val plotProgress = mutableStateMapOf<Any, Pair<CampusSharedKey, State<Float>>>()
    fun targetPlotProgress(key: CampusSharedKey): State<Float>? =
        plotProgress.values.firstOrNull { it.first == key }?.second
    fun isPlotMatched(key: CampusSharedKey): Boolean = plotStates.values.any { it.first == key && it.second.isMatchFound }
}

private data class SummaryPlot(
    val points: List<Offset>, val color: Color, val breaks: Set<Int> = emptySet(),
    val strokeFraction: Float? = null, val accentFraction: Float = 0f, val accentColor: Color = color,
    val contours: List<List<Offset>> = emptyList(), val colors: List<Color> = emptyList(),
    val endColors: List<Color> = emptyList(),
    val ring: SummaryRing? = null,
)
private data class SummaryRing(val rx: Float, val ry: Float, val strokeX: Float, val strokeY: Float)

private fun fullyVisiblePlot(coordinates: LayoutCoordinates, windowWidth: Int, windowHeight: Int): Boolean {
    if (!coordinates.isAttached || windowWidth <= 0 || windowHeight <= 0) return false
    val clipped = coordinates.boundsInWindow()
    val original = coordinates.boundsInWindow(clipBounds = false)
    return original.width > 0f && original.height > 0f &&
        abs(clipped.width - original.width) <= 0.5f && abs(clipped.height - original.height) <= 0.5f &&
        original.left >= 0f && original.top >= 0f && original.right <= windowWidth && original.bottom <= windowHeight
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
        val summary = pair.itemId in setOf("home:metric:balance", "home:metric:monthly_expense", "focus:timer-ring")
        val duration = if (summary) if (wide) 350 else 520 else CampusSharedMotion.durationMillis(wide)
        val surface = with(scope) { rememberSharedContentState(pair to "surface") }
        val progress = visibility.transition.animateFloat(
            transitionSpec = {
                tween(
                    if (summary || matches.isMatched(pair)) duration else CampusMotion.REDUCED_FADE_MS,
                    easing = CampusMotion.EaseDrawer,
                )
            },
            label = "Campus shared scene lifetime",
        ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
        SharedScene(scope, visibility, pair, destination, duration, surface, progress, matches)
    } else null
    CompositionLocalProvider(LocalSharedScene provides scene, content = content)
}

private fun samplePolyline(points: List<Offset>, count: Int = 96): List<Offset> {
    if (points.size < 2) return emptyList()
    val cumulative = FloatArray(points.size)
    for (i in 1 until points.size) cumulative[i] = cumulative[i - 1] + (points[i] - points[i - 1]).getDistance()
    val length = cumulative.last()
    if (length <= 0f) return emptyList()
    return List(count) { index ->
        val distance = length * index / (count - 1)
        var segment = 1
        while (segment < cumulative.lastIndex && cumulative[segment] < distance) segment++
        val span = cumulative[segment] - cumulative[segment - 1]
        val t = if (span > 0f) (distance - cumulative[segment - 1]) / span else 0f
        points[segment - 1] + (points[segment] - points[segment - 1]) * t
    }
}

private fun sampleContours(contours: List<List<Offset>>, color: Color): SummaryPlot? {
    val usable = contours.filter { it.size >= 2 && samplePolyline(it, 2).isNotEmpty() }
    if (usable.isEmpty() || usable.size > 32) return null
    val counts = IntArray(usable.size) { 2 }
    repeat(96 - usable.size * 2) { counts[it % usable.size]++ }
    val points = mutableListOf<Offset>()
    val breaks = mutableSetOf<Int>()
    usable.forEachIndexed { index, path ->
        if (index > 0) breaks += points.size
        points += samplePolyline(path, counts[index])
    }
    return SummaryPlot(points, color, breaks, contours = usable)
}

private fun iconOutline(icon: ImageVector, color: Color): SummaryPlot? {
    val root = icon.root
    if (root.rotation != 0f || root.scaleX != 1f || root.scaleY != 1f ||
        root.translationX != 0f || root.translationY != 0f || root.clipPathData.isNotEmpty()) return null
    if (icon.viewportWidth <= 0f || icon.viewportHeight <= 0f) return null
    val contours = mutableListOf<List<Offset>>()
    for (node in root) {
        val path = node as? VectorPath ?: return null
        val measure = android.graphics.PathMeasure(PathParser().addPathNodes(path.pathData).toPath().asAndroidPath(), false)
        do {
            val length = measure.length
            if (length > 0f) {
                val pos = FloatArray(2)
                contours += List(256) { index ->
                    measure.getPosTan(length * index / 255f, pos, null)
                    Offset(pos[0] / icon.viewportWidth, pos[1] / icon.viewportHeight)
                }
            }
        } while (measure.nextContour())
    }
    return sampleContours(contours, color)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.summaryPlot(scene: SharedScene, source: Boolean, plot: SummaryPlot): Modifier {
    val registry = if (source) scene.matches.plotSources else scene.matches.plotTargets
    DisposableEffect(registry, scene.pair, plot) {
        registry[scene.pair] = plot
        onDispose { if (registry[scene.pair] == plot) registry.remove(scene.pair) }
    }
    val from = scene.matches.plotSources[scene.pair]
    val to = scene.matches.plotTargets[scene.pair]
    if (from == null || to == null || from.points.size != to.points.size || from.points.isEmpty()) return this
    val state = with(scene.scope) { rememberSharedContentState(scene.pair to "summary-plot") }
    val token = remember(state) { Any() }
    val plotProgress = scene.visibility.transition.animateFloat(
        transitionSpec = { tween(scene.duration, easing = CampusMotion.EaseDrawer) },
        label = "Campus summary plot",
    ) { visibility -> if (visibility == EnterExitState.Visible) 1f else 0f }
    DisposableEffect(scene.matches, token, state, plotProgress) {
        scene.matches.plotStates[token] = scene.pair to state
        if (!source) scene.matches.plotProgress[token] = scene.pair to plotProgress
        onDispose {
            scene.matches.plotStates.remove(token)
            scene.matches.plotProgress.remove(token)
        }
    }
    val count = maxOf(from.contours.size, to.contours.size)
    val sampleCount = if (from.ring != null) 128 else 512
    val prepared = remember(from, to) {
        fun centroid(points: List<Offset>): Offset =
            if (points.isEmpty()) Offset(0.5f, 0.5f) else
                Offset(points.sumOf { it.x.toDouble() }.toFloat() / points.size,
                    points.sumOf { it.y.toDouble() }.toFloat() / points.size)
        List(count) { index ->
            val a = from.contours.getOrNull(index)
            val b = to.contours.getOrNull(index)
            val sourcePoints = a?.let { samplePolyline(it, sampleCount) }
                ?: List(sampleCount) { centroid(b.orEmpty()) }
            val targetPoints = b?.let { samplePolyline(it, sampleCount) }
                ?: List(sampleCount) { centroid(a.orEmpty()) }
            sourcePoints to targetPoints
        }
    }
    return with(scene.scope) {
        sharedElement(state, scene.visibility,
            boundsTransform = BoundsTransform { _, _ -> tween(scene.duration, easing = CampusMotion.EaseDrawer) },
            zIndexInOverlay = 3f,
        ).drawWithContent {
            if (!state.isMatchFound || !scene.scope.isTransitionActive) {
                drawContent()
            } else {
                val progress = scene.matches.targetPlotProgress(scene.pair)?.value
                    ?: if (scene.destination) plotProgress.value else 1f - plotProgress.value
                if (source && progress <= 0f) {
                    drawContent()
                } else if (from.ring != null && to.contours.isNotEmpty()) {
                    val ring = from.ring
                    val segments = to.contours.size
                    to.contours.forEachIndexed { index, contour ->
                        val target = prepared[index].second
                        if (target.size == 128) {
                            fun ringPoint(point: Int): Offset {
                                val outer = point < 64
                                val fraction = if (outer) point / 63.0 else (127 - point) / 63.0
                                val angle = -PI / 2 + 2 * PI * (index + fraction) / segments
                                val xRadius = ring.rx + if (outer) ring.strokeX / 2 else -ring.strokeX / 2
                                val yRadius = ring.ry + if (outer) ring.strokeY / 2 else -ring.strokeY / 2
                                return Offset(0.5f + xRadius * cos(angle).toFloat(), 0.5f + yRadius * sin(angle).toFloat())
                            }
                            fun mixed(point: Int): Offset {
                                val a = ringPoint(point)
                                val b = target[point]
                                return Offset((a.x + (b.x - a.x) * progress) * size.width,
                                    (a.y + (b.y - a.y) * progress) * size.height)
                            }
                            fun band(fraction: Float): Path {
                                val path = Path()
                                val cut = fraction.coerceIn(0f, 1f) * 63f
                                val last = cut.toInt()
                                fun between(a: Offset, b: Offset, t: Float) = a + (b - a) * t
                                for (i in 0..last) {
                                    val point = mixed(i)
                                    if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                                }
                                if (last < 63) {
                                    val point = between(mixed(last), mixed(last + 1), cut - last)
                                    path.lineTo(point.x, point.y)
                                    val inner = between(mixed(127 - last), mixed(126 - last), cut - last)
                                    path.lineTo(inner.x, inner.y)
                                }
                                for (i in last downTo 0) {
                                    val point = mixed(127 - i)
                                    path.lineTo(point.x, point.y)
                                }
                                path.close()
                                return path
                            }
                            val dest = to.colors.getOrNull(index) ?: to.color
                            val destEnd = to.endColors.getOrNull(index) ?: dest
                            val top = contour.minOf { it.y } * size.height
                            val bottom = contour.maxOf { it.y } * size.height
                            fun fill(path: Path, color: Color) {
                                val startColor = androidx.compose.ui.graphics.lerp(color, dest, progress)
                                val endColor = androidx.compose.ui.graphics.lerp(color, destEnd, progress)
                                if (bottom > top) drawPath(path, Brush.verticalGradient(listOf(startColor, endColor), top, bottom))
                                else drawPath(path, startColor)
                            }
                            fill(band(1f), from.color)
                            val accent = (from.accentFraction * segments - index).coerceIn(0f, 1f)
                            if (accent > 0f) fill(band(accent), from.accentColor)
                        }
                    }
                    if (from.accentFraction > 0f && from.accentFraction < 1f && progress < 1f) {
                        val radius = ring.strokeX * size.width / 2f * (1f - progress)
                        listOf(0f, from.accentFraction).forEach { fraction ->
                            val angle = -PI / 2 + 2 * PI * fraction
                            val center = Offset(
                                (0.5f + ring.rx * cos(angle).toFloat()) * size.width,
                                (0.5f + ring.ry * sin(angle).toFloat()) * size.height,
                            )
                            drawCircle(from.accentColor, radius = radius, center = center, alpha = 1f - progress)
                        }
                    }
                } else {
                    val path = Path()
                    prepared.forEach { (a, b) ->
                        if (a.size == sampleCount && b.size == sampleCount) {
                            a.indices.forEach { index ->
                                val x = (a[index].x + (b[index].x - a[index].x) * progress) * size.width
                                val y = (a[index].y + (b[index].y - a[index].y) * progress) * size.height
                                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            path.close()
                        }
                    }
                    if (to.colors.isEmpty()) {
                        drawPath(path, androidx.compose.ui.graphics.lerp(from.color, to.color, progress))
                    } else {
                        drawPath(path, androidx.compose.ui.graphics.lerp(from.color, to.color, progress), alpha = 1f - progress)
                        prepared.forEachIndexed { index, (a, b) ->
                            if (a.size == sampleCount && b.size == sampleCount && index < to.contours.size) {
                                val bar = Path()
                                a.indices.forEach { point ->
                                    val x = (a[point].x + (b[point].x - a[point].x) * progress) * size.width
                                    val y = (a[point].y + (b[point].y - a[point].y) * progress) * size.height
                                    if (point == 0) bar.moveTo(x, y) else bar.lineTo(x, y)
                                }
                                bar.close()
                                val start = to.colors.getOrNull(index) ?: to.color
                                val end = to.endColors.getOrNull(index) ?: start
                                val top = to.contours[index].minOf { it.y } * size.height
                                val bottom = to.contours[index].maxOf { it.y } * size.height
                                val c1 = androidx.compose.ui.graphics.lerp(from.color, start, progress)
                                val c2 = androidx.compose.ui.graphics.lerp(from.color, end, progress)
                                if (bottom > top) drawPath(bar, Brush.verticalGradient(listOf(c1, c2), top, bottom), alpha = progress)
                                else drawPath(bar, c1, alpha = progress)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.campusSummaryIcon(sourceId: String?, icon: ImageVector, color: Color): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (scene.destination || sourceId != scene.pair.itemId) return this
    val view = LocalView.current
    var visible by remember(scene.pair, sourceId) { mutableStateOf<Boolean?>(null) }
    val capture = onGloballyPositioned { if (visible != false) visible = fullyVisiblePlot(it, view.width, view.height) }
    val plot = remember(icon, color) { runCatching { iconOutline(icon, color) }.getOrNull() } ?: return this
    return if (visible == true) capture.summaryPlot(scene, true, plot) else capture
}

private fun strokedPlot(points: List<Offset>, size: IntSize, strokePx: Float, color: Color): SummaryPlot? {
    if (size.width <= 0 || size.height <= 0 || points.size < 2) return null
    val line = android.graphics.Path()
    points.forEachIndexed { index, point ->
        val x = point.x * size.width
        val y = point.y * size.height
        if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
    }
    val fill = android.graphics.Path()
    val paint = android.graphics.Paint().apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.MITER
    }
    if (!paint.getFillPath(line, fill)) return null
    val measure = android.graphics.PathMeasure(fill, false)
    val contours = mutableListOf<List<Offset>>()
    do {
        val length = measure.length
        if (length > 0f) {
            val position = FloatArray(2)
            contours += List(256) { index ->
                measure.getPosTan(length * index / 255f, position, null)
                Offset(position[0] / size.width, position[1] / size.height)
            }
        }
    } while (measure.nextContour())
    return sampleContours(contours, color)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun rememberSummaryAdmission(scene: SharedScene): Boolean {
    var rejected by remember(scene.pair) { mutableStateOf(false) }
    LaunchedEffect(scene.pair, scene.visibility) {
        val (matched, _) = snapshotFlow {
            scene.matches.isPlotMatched(scene.pair) to (scene.visibility.transition.currentState == EnterExitState.Visible)
        }.first { (matched, settled) -> matched || settled }
        rejected = !matched
    }
    return !rejected
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.campusSummaryPlotTarget(enabled: Boolean, points: List<Offset>, color: Color): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (!scene.destination || currentCampusSummarySourceId() == null) return this
    val admitted = rememberSummaryAdmission(scene)
    if (!enabled || !admitted) return this
    val view = LocalView.current
    var visible by remember(scene.pair) { mutableStateOf<Boolean?>(null) }
    var plotSize by remember(scene.pair) { mutableStateOf(IntSize.Zero) }
    val strokePx = with(LocalDensity.current) { 2.dp.toPx() }
    val capture = onSizeChanged { plotSize = it }.onGloballyPositioned {
        if (visible != false) visible = fullyVisiblePlot(it, view.width, view.height)
    }
    val plot = remember(points, color, plotSize, strokePx) { strokedPlot(points, plotSize, strokePx, color) } ?: return capture
    return if (visible == true) capture.summaryPlot(scene, false, plot) else capture
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.campusSummaryBarsTarget(enabled: Boolean, contours: List<List<Offset>>, color: Color, colors: List<Color> = emptyList(), endColors: List<Color> = emptyList()): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (!scene.destination || currentCampusSummarySourceId() == null) return this
    val admitted = rememberSummaryAdmission(scene)
    if (!enabled || !admitted) return this
    val view = LocalView.current
    var visible by remember(scene.pair) { mutableStateOf<Boolean?>(null) }
    val capture = onGloballyPositioned { if (visible != false) visible = fullyVisiblePlot(it, view.width, view.height) }
    val plot = remember(contours, color, colors, endColors) { sampleContours(contours, color)?.copy(colors = colors, endColors = endColors) } ?: return capture
    return if (visible == true) capture.summaryPlot(scene, false, plot) else capture
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun campusSummaryChromeAlpha(enabled: Boolean): () -> Float {
    val scene = LocalSharedScene.current
    return remember(scene, enabled) {
        {
            if (enabled && scene != null && scene.destination &&
                scene.matches.isPlotMatched(scene.pair) && scene.scope.isTransitionActive
            ) campusSharedEnterAlpha(scene.matches.targetPlotProgress(scene.pair)?.value ?: 0f) else 1f
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun campusSummaryOriginalAlpha(enabled: Boolean): () -> Float {
    val scene = LocalSharedScene.current
    return remember(scene, enabled) {
        {
            if (enabled && scene != null && scene.destination &&
                scene.matches.isPlotMatched(scene.pair) && scene.scope.isTransitionActive
            ) 0f else 1f
        }
    }
}

@Composable
internal fun Modifier.campusSummaryChrome(enabled: Boolean): Modifier {
    val alpha = campusSummaryChromeAlpha(enabled)
    return graphicsLayer { this.alpha = alpha() }
}

@Composable
internal fun Modifier.campusSummaryOriginal(enabled: Boolean): Modifier {
    val alpha = campusSummaryOriginalAlpha(enabled)
    return graphicsLayer { this.alpha = alpha() }
}

internal fun campusSummaryBarContour(bar: Rect, chart: Rect, topRadius: Float, bottomRadius: Float): List<Offset> {
    if (bar.width <= 0f || bar.height <= 0f || chart.width <= 0f || chart.height <= 0f) return emptyList()
    val maxRadius = min(bar.width, bar.height) / 2f
    val top = topRadius.coerceIn(0f, maxRadius)
    val bottom = bottomRadius.coerceIn(0f, maxRadius)
    val corners = listOf(
        Triple(Offset(bar.left + top, bar.top + top), top, PI),
        Triple(Offset(bar.right - top, bar.top + top), top, PI * 1.5),
        Triple(Offset(bar.right - bottom, bar.bottom - bottom), bottom, 0.0),
        Triple(Offset(bar.left + bottom, bar.bottom - bottom), bottom, PI * 0.5),
    )
    val outline = corners.flatMap { (center, radius, start) ->
        List(7) { index ->
            val angle = start + PI * 0.5 * index / 6
            Offset((center.x + radius * cos(angle).toFloat() - chart.left) / chart.width,
                (center.y + radius * sin(angle).toFloat() - chart.top) / chart.height)
        }
    }
    return outline + outline.first()
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.campusSharedTimerRing(sourceId: String, progress: Float, trackColor: Color, progressColor: Color, strokeWidth: Dp): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (scene.destination || scene.pair.itemId != sourceId || !progress.isFinite()) return this
    var ringSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val view = LocalView.current
    var visible by remember(scene.pair, sourceId) { mutableStateOf<Boolean?>(null) }
    val capture = onSizeChanged { ringSize = it }.onGloballyPositioned {
        if (visible != false) visible = fullyVisiblePlot(it, view.width, view.height)
    }
    if (ringSize.width <= 0 || ringSize.height <= 0 || visible != true) return capture
    val strokePx = with(density) { strokeWidth.toPx() }
    val rx = ((ringSize.width - strokePx) / (2f * ringSize.width)).coerceAtLeast(0f)
    val ry = ((ringSize.height - strokePx) / (2f * ringSize.height)).coerceAtLeast(0f)
    val points = remember(rx, ry) { List(96) { i ->
        val angle = -PI / 2 + 2 * PI * i / 95
        Offset(0.5f + rx * cos(angle).toFloat(), 0.5f + ry * sin(angle).toFloat())
    } }
    return capture.summaryPlot(scene, true, SummaryPlot(points, trackColor,
        strokeFraction = strokePx / ringSize.width, accentFraction = progress.coerceIn(0f, 1f), accentColor = progressColor,
        ring = SummaryRing(rx, ry, strokePx / ringSize.width, strokePx / ringSize.height)))
}

@OptIn(ExperimentalSharedTransitionApi::class)
private fun SharedScene.matches(sourceId: String?): Boolean =
    if (destination) sourceId == null else sourceId == pair.itemId

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.campusSharedSurface(sourceId: String? = null, guardInput: Boolean = false): Modifier {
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
    val hidden by remember(scene, guardInput) {
        derivedStateOf {
            guardInput && scene.destination && scene.matches.isMatched(scene.pair) && scene.scope.isTransitionActive &&
                scene.visibility.transition.targetState == EnterExitState.Visible && campusSharedEnterAlpha(scene.progress.value) == 0f
        }
    }
    return with(scene.scope) {
        campusSharedInputGuard(hidden).sharedBounds(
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
fun Modifier.campusSharedTitle(text: String, sourceId: String? = null, sharedIdentity: String = text): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (!scene.matches(sourceId)) return this
    return with(scene.scope) {
        val title = rememberSharedContentState(Triple(scene.pair, "title", sharedIdentity))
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
fun Modifier.campusSharedContent(sourceId: String? = null, guardInput: Boolean = false): Modifier {
    val scene = LocalSharedScene.current ?: return this
    if (!scene.matches(sourceId)) return this
    fun contentAlpha(): Float = if (scene.matches.isMatched(scene.pair) && scene.scope.isTransitionActive) {
        val progress = scene.progress.value
        if (scene.visibility.transition.targetState == EnterExitState.Visible)
            campusSharedEnterAlpha(progress) else campusSharedExitAlpha(progress)
    } else 1f
    val hidden by remember(scene, guardInput) { derivedStateOf { guardInput && contentAlpha() <= 0f } }
    return campusSharedInputGuard(hidden).graphicsLayer { alpha = contentAlpha() }
}

private fun Modifier.campusSharedInputGuard(hidden: Boolean): Modifier {
    if (!hidden) return this
    return focusProperties { canFocus = false }
        .onPreviewKeyEvent { event -> event.key != Key.Back && event.key != Key.Escape }
        .clearAndSetSemantics { }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                }
            }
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
