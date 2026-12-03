package com.upcpocket.app.ui.components

import android.content.res.Configuration
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import kotlinx.coroutines.launch

data class CampusSheetOrigin internal constructor(
    internal val bounds: Rect,
    internal val color: Color,
    internal val radius: Dp,
    internal val viewportWidth: Int,
    internal val viewportHeight: Int,
    internal val title: String?,
    internal val source: CampusSheetSource,
    internal val returnFallback: CampusSheetOrigin? = null,
) {
    internal fun restoreFocus() {
        if (!source.restoreFocus()) returnFallback?.restoreFocus()
    }
}

fun CampusSheetOrigin.withReturnTo(fallback: CampusSheetOrigin?): CampusSheetOrigin = CampusSheetOrigin(
    bounds, color, radius, viewportWidth, viewportHeight, title, source, fallback,
)

class CampusSheetSource internal constructor(
    private val view: View, private val color: Color, private val radius: Dp, private val title: String?,
) {
    internal var coordinates: LayoutCoordinates? = null
    internal val focusRequester = FocusRequester()

    internal fun restoreFocus(): Boolean = coordinates?.isAttached == true &&
        runCatching { focusRequester.requestFocus() }.getOrDefault(false)

    fun capture(): CampusSheetOrigin? {
        val layout = coordinates?.takeIf { it.isAttached } ?: return null
        val position = layout.positionOnScreen()
        if (!position.x.isFinite() || !position.y.isFinite()) return null
        val bounds = Rect(position, Size(layout.size.width.toFloat(), layout.size.height.toFloat()))
        val root = view.rootView
        if (bounds.width <= 0f || bounds.height <= 0f || root.width <= 0 || root.height <= 0) return null
        return CampusSheetOrigin(bounds, color, radius, root.width, root.height, title, this)
    }
}

@Composable
fun rememberCampusSheetSource(color: Color = Color.Unspecified, cornerRadius: Dp = 12.dp, title: String? = null): CampusSheetSource {
    val view = LocalView.current
    return remember(view, color, cornerRadius, title) { CampusSheetSource(view, color, cornerRadius, title) }
}

fun Modifier.campusSheetSource(source: CampusSheetSource): Modifier =
    focusRequester(source.focusRequester).onGloballyPositioned { source.coordinates = it }

internal class AnchoredSheetMotion(val origin: CampusSheetOrigin, val reduced: Boolean, val desktop: Boolean) {
    val progress = Animatable(0f)
    var valid by mutableStateOf(true)
    var exitVelocity = 0f
}

internal val LocalAnchoredSheet = staticCompositionLocalOf<AnchoredSheetMotion?> { null }
private val LocalSheetInputMotion = staticCompositionLocalOf<AnchoredSheetMotion?> { null }
internal fun anchoredSheetInputReady(motion: AnchoredSheetMotion): Boolean =
    !motion.valid || (motion.progress.value > 0.01f && (motion.reduced || motion.progress.value >= 0.5f))

@Composable
fun rememberCampusSheetInputReady(): Boolean {
    val motion = LocalSheetInputMotion.current ?: return true
    return remember(motion) { derivedStateOf { anchoredSheetInputReady(motion) } }.value
}
private class SheetUnderlay { var motion by mutableStateOf<AnchoredSheetMotion?>(null) }
private val LocalSheetUnderlay = staticCompositionLocalOf<SheetUnderlay?> { null }

@Composable
fun CampusSheetMotionHost(content: @Composable (Modifier) -> Unit) {
    val host = remember { SheetUnderlay() }
    CompositionLocalProvider(LocalSheetUnderlay provides host) {
        content(Modifier.graphicsLayer {
            val sheet = host.motion
            val p = if (sheet == null || !sheet.valid || sheet.desktop || sheet.reduced) 0f else sheet.progress.value
            transformOrigin = TransformOrigin(0.5f, 0f)
            scaleX = 1f - 0.06f * p
            scaleY = 1f - 0.06f * p
        })
    }
}

@Composable
fun <T : Any> CampusRetainedSheet(value: T?, origin: CampusSheetOrigin?, content: @Composable (T, Boolean) -> Unit) {
    var retained by remember { mutableStateOf(value) }
    var captured by remember { mutableStateOf(origin) }
    val scope = rememberCoroutineScope()
    val latestValue by rememberUpdatedState(value)
    SideEffect {
        if (value != null) {
            retained = value
            captured = origin
        }
    }
    val effectiveOrigin = if (value != null) origin else captured
    val reduced = rememberCampusReducedMotion()
    val config = LocalConfiguration.current
    val desktop = (config.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK ||
        config.touchscreen == Configuration.TOUCHSCREEN_NOTOUCH
    val view = LocalView.current
    val lifecycle = view.findViewTreeLifecycleOwner()?.lifecycle
    val rootView = view.rootView
    var viewport by remember(rootView) { mutableStateOf(IntSize(rootView.width, rootView.height)) }
    DisposableEffect(rootView) {
        val listener = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            viewport = IntSize(right - left, bottom - top)
        }
        rootView.addOnLayoutChangeListener(listener)
        onDispose { rootView.removeOnLayoutChangeListener(listener) }
    }
    val host = LocalSheetUnderlay.current
    val motion = remember(effectiveOrigin, reduced, desktop) {
        effectiveOrigin?.let { AnchoredSheetMotion(it, reduced, desktop) }
    }
    val fallbackLifetime = remember { Animatable(1f) }
    DisposableEffect(host, motion) {
        if (motion != null) host?.motion = motion
        onDispose { if (motion != null) host?.let { if (it.motion === motion) it.motion = null } }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { retained = null; captured = null }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(config.screenWidthDp, config.screenHeightDp, config.fontScale, viewport, motion) {
        if (motion != null && effectiveOrigin != null &&
            (viewport.width != effectiveOrigin.viewportWidth || viewport.height != effectiveOrigin.viewportHeight)) {
            motion.valid = false
            motion.progress.snapTo(if (value != null) 1f else 0f)
        }
    }
    LaunchedEffect(value != null, motion, reduced) {
        if (motion == null) {
            if (value != null) fallbackLifetime.snapTo(1f)
            else {
                if (reduced && retained != null) CampusMotion.animateReducedAlphaTo(fallbackLifetime, 0f)
                retained = null
                captured = null
            }
            return@LaunchedEffect
        }
        if (value != null) motion.exitVelocity = 0f
        val target = if (value != null) 1f else 0f
        val baseDuration = if (desktop) 320 else 480
        val exitDuration = (baseDuration * (1f - (motion.exitVelocity / 4000f).coerceIn(0f, 0.6f))).toInt().coerceAtLeast(120)
        if (!motion.valid) motion.progress.snapTo(target)
        else if (reduced) CampusMotion.animateReducedAlphaTo(motion.progress, target)
        else motion.progress.animateTo(target, tween(if (value == null) exitDuration else baseDuration, easing = CampusMotion.EaseDrawer))
        if (value == null) {
            retained = null
            captured = null
            scope.launch {
                withFrameNanos { }
                if (latestValue == null && lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false) {
                    motion.origin.restoreFocus()
                }
            }
        }
    }
    val displayed = value ?: if (motion != null || reduced) retained else null
    CompositionLocalProvider(LocalAnchoredSheet provides motion, LocalSheetInputMotion provides motion) {
        if (displayed != null) content(displayed, value != null)
    }
}
